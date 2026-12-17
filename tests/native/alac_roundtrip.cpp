/*
 * Checks TV Mirror's Apple Lossless setup (app/src/main/cpp/alac_glue.cpp) on the computer. Run by
 * scripts/test-native.sh, with AddressSanitizer, so any read or write outside a buffer fails the test.
 * 1. Round trip: Apple's own encoder, set up as AirPlay senders are (352-sample packets, 16-bit stereo, 44.1 kHz),
 *    encodes a test signal; the glue decodes it; every sample must come back exactly.
 * 2. Hostile packets: a "partial frame" claiming far more samples than a frame, and packets that are too long,
 *    must be refused.
 * 3. Fuzzing: random packets and valid packets with random bit flips must never get past a buffer.
 */
#include <initializer_list>
#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "ALACAudioTypes.h"
#include "ALACEncoder.h"
#include "EndianPortable.h"

extern "C" {
void *tvm_alac_open(uint32_t frame_length, uint32_t sample_rate);
int tvm_alac_decode(void *decoder, const uint8_t *in, uint32_t len, int16_t *out, uint32_t max_samples);
void tvm_alac_close(void *decoder);
}

static const uint32_t SPF = 352;

/* Writes bits most significant first, as the decoder reads them. */
struct Bits {
    uint8_t data[1024] = {};
    uint32_t pos = 0;
    void put(uint32_t value, int count) {
        for (int i = count - 1; i >= 0; i--, pos++)
            if ((value >> i) & 1) data[pos / 8] |= (uint8_t) (0x80 >> (pos % 8));
    }
    uint32_t size() const { return (pos + 7) / 8; }
};
static const int PACKETS = 400;   // about 3 s

/* Sine sweep, then noise, silence and a full-scale square wave (the encoder's "escape" path). */
static int16_t sample(int i, int channel) {
    double t = i / 44100.0;
    if (i < 44100) return (int16_t) (12000 * sin(2 * M_PI * (220 + 400 * t) * t + channel));
    if (i < 88200) return (int16_t) ((rand() % 20001) - 10000);
    if (i < 100000) return 0;
    return ((i / 50) % 2) ? 32767 : -32768;
}

int main() {
    AudioFormatDescription pcm = {};
    pcm.mSampleRate = 44100;
    pcm.mFormatID = kALACFormatLinearPCM;
    pcm.mFormatFlags = kALACFormatFlagIsSignedInteger | kALACFormatFlagIsPacked;
    pcm.mBytesPerPacket = 4;
    pcm.mFramesPerPacket = 1;
    pcm.mBytesPerFrame = 4;
    pcm.mChannelsPerFrame = 2;
    pcm.mBitsPerChannel = 16;

    AudioFormatDescription alac = {};
    alac.mSampleRate = 44100;
    alac.mFormatID = kALACFormatAppleLossless;
    alac.mFormatFlags = 1;   // 16-bit source
    alac.mFramesPerPacket = SPF;
    alac.mChannelsPerFrame = 2;

    ALACEncoder encoder;
    encoder.SetFrameSize(SPF);
    if (encoder.InitializeEncoder(alac) != 0) { fprintf(stderr, "encoder init failed\n"); return 1; }

    // The settings TV Mirror assumes (alac_glue.cpp) must be the ones the encoder uses (big-endian, as in a cookie).
    ALACSpecificConfig c;
    encoder.GetConfig(c);
    c.frameLength = Swap32BtoN(c.frameLength);
    c.maxRun = Swap16BtoN(c.maxRun);
    if (c.frameLength != SPF || c.bitDepth != 16 || c.pb != 40 || c.mb != 10 || c.kb != 14 || c.numChannels != 2 ||
        c.maxRun != 255) {
        fprintf(stderr, "encoder config differs: frame %u depth %u pb %u mb %u kb %u ch %u maxRun %u\n",
                c.frameLength, c.bitDepth, c.pb, c.mb, c.kb, c.numChannels, c.maxRun);
        return 1;
    }

    void *decoder = tvm_alac_open(SPF, 44100);
    if (!decoder) { fprintf(stderr, "tvm_alac_open failed\n"); return 1; }

    int16_t in[SPF * 2], out[SPF * 2];
    unsigned char packet[SPF * 4 * 2 + 64];
    long bytes_in = 0, bytes_out = 0;
    for (int p = 0; p < PACKETS; p++) {
        for (uint32_t s = 0; s < SPF; s++) {
            in[2 * s] = sample(p * SPF + s, 0);
            in[2 * s + 1] = sample(p * SPF + s, 1);
        }
        int32_t n = sizeof(in);
        if (encoder.Encode(pcm, alac, (unsigned char *) in, packet, &n) != 0) {
            fprintf(stderr, "encode failed at packet %d\n", p);
            return 1;
        }
        memset(out, 0x55, sizeof(out));
        int got = tvm_alac_decode(decoder, packet, (uint32_t) n, out, SPF);
        if (got != (int) SPF) { fprintf(stderr, "packet %d: decoded %d samples\n", p, got); return 1; }
        if (memcmp(in, out, sizeof(in)) != 0) { fprintf(stderr, "packet %d: samples differ\n", p); return 1; }
        bytes_in += sizeof(in);
        bytes_out += n;
    }
    printf("alac round trip OK: %d packets of %u samples, bit-exact (%.0f%% of PCM size)\n", PACKETS, SPF,
           100.0 * bytes_out / bytes_in);

    // 2. A channel pair, uncompressed ("escape"), whose partial-frame header claims 0x7fffffff samples.
    static int16_t big[4096 * 2];
    for (uint32_t claim : {0x7fffffffu, SPF + 1, 4096u}) {
        Bits w;
        w.put(1, 3);        // ID_CPE
        w.put(0, 4);        // element instance
        w.put(0, 12);       // unused
        w.put(0x9, 4);      // partial frame, no shift, escape
        w.put(claim >> 16, 16);
        w.put(claim & 0xffff, 16);
        for (int i = 0; i < 64; i++) w.put(0x5555, 16);
        int got = tvm_alac_decode(decoder, w.data, w.size(), big, 4096);
        if (got != -1) { fprintf(stderr, "partial frame of %u samples accepted (%d)\n", claim, got); return 1; }
    }
    // A partial frame within the frame is fine.
    {
        Bits w;
        w.put(1, 3); w.put(0, 4); w.put(0, 12); w.put(0x9, 4);
        w.put(0, 16); w.put(100, 16);
        for (int i = 0; i < 100 * 2; i++) w.put(i, 16);
        w.put(7, 3);        // ID_END
        int got = tvm_alac_decode(decoder, w.data, w.size(), big, 4096);
        if (got != 100) { fprintf(stderr, "short partial frame: %d samples\n", got); return 1; }
    }
    static uint8_t huge[8192];
    if (tvm_alac_decode(decoder, huge, sizeof(huge), big, 4096) != -1) { fprintf(stderr, "huge packet accepted\n"); return 1; }
    if (tvm_alac_decode(decoder, packet, 100, big, SPF - 1) != -1) { fprintf(stderr, "small buffer accepted\n"); return 1; }
    if (tvm_alac_open(0, 44100) || tvm_alac_open(4097, 44100)) { fprintf(stderr, "bad frame length accepted\n"); return 1; }
    printf("alac hostile packets refused\n");

    // 3. Fuzzing: random bytes, and the last valid packet with random bits flipped.
    srand(1234);
    int decoded = 0;
    for (int round = 0; round < 200000; round++) {
        uint8_t buf[SPF * 4 + 64];
        uint32_t len;
        if (round & 1) {
            len = 1 + rand() % sizeof(buf);
            for (uint32_t i = 0; i < len; i++) buf[i] = (uint8_t) rand();
        } else {
            int32_t n = sizeof(in);
            encoder.Encode(pcm, alac, (unsigned char *) in, buf, &n);
            len = (uint32_t) n;
            for (int f = 1 + rand() % 4; f > 0; f--) buf[rand() % len] ^= (uint8_t) (1u << (rand() % 8));
        }
        int got = tvm_alac_decode(decoder, buf, len, big, 4096);
        if (got > (int) SPF) { fprintf(stderr, "fuzz: %d samples from one packet\n", got); return 1; }
        if (got > 0) decoded++;
    }
    tvm_alac_close(decoder);
    printf("alac fuzzing OK: 200000 packets, %d decoded, no buffer overrun\n", decoded);
    return 0;
}
