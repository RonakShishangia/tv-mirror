/*
 * Checks TV Mirror's Apple Lossless setup (app/src/main/cpp/alac_glue.cpp) on the computer: Apple's own encoder,
 * set up as AirPlay senders are (352-sample packets, 16-bit stereo, 44.1 kHz), encodes a test signal; the glue
 * decodes it; every sample must come back exactly. Run by scripts/test-native.sh.
 */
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
    tvm_alac_close(decoder);
    printf("alac round trip OK: %d packets of %u samples, bit-exact (%.0f%% of PCM size)\n", PACKETS, SPF,
           100.0 * bytes_out / bytes_in);
    return 0;
}
