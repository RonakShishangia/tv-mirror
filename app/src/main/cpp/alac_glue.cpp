/*
 * TV Mirror: a small C interface to Apple's Apple Lossless (ALAC) decoder (third_party/alac/codec, Apache-2.0),
 * for music-only AirPlay. Android has no ALAC decoder of its own. GPL-3.0, like the rest of TV Mirror.
 */
#include <stdint.h>
#include <string.h>

#include "ALACDecoder.h"
#include "ALACBitUtilities.h"

static void put32(uint8_t *p, uint32_t v) {
    p[0] = (uint8_t) (v >> 24);
    p[1] = (uint8_t) (v >> 16);
    p[2] = (uint8_t) (v >> 8);
    p[3] = (uint8_t) v;
}

extern "C" {

/*
 * A decoder for AirPlay's ALAC stream: 16-bit stereo, frame_length samples per packet (352 from iPhones and Macs).
 * The rest of the "magic cookie" (ALACSpecificConfig, big-endian) is what AirPlay senders use, as in UxPlay's
 * GStreamer caps: history mult 40, initial history 10, Rice limit 14, max run 255.
 */
void *tvm_alac_open(uint32_t frame_length, uint32_t sample_rate) {
    uint8_t cookie[24];
    memset(cookie, 0, sizeof(cookie));
    put32(cookie, frame_length);     // frameLength
    cookie[4] = 0;                   // compatibleVersion
    cookie[5] = 16;                  // bitDepth
    cookie[6] = 40;                  // pb
    cookie[7] = 10;                  // mb
    cookie[8] = 14;                  // kb
    cookie[9] = 2;                   // numChannels
    cookie[10] = 0x00;               // maxRun (16 bits)
    cookie[11] = 0xff;
    put32(cookie + 12, 0);           // maxFrameBytes
    put32(cookie + 16, 0);           // avgBitRate
    put32(cookie + 20, sample_rate); // sampleRate
    ALACDecoder *d = new ALACDecoder();
    if (d->Init(cookie, sizeof(cookie)) != 0) {
        delete d;
        return nullptr;
    }
    return d;
}

/* Decodes one packet into interleaved 16-bit stereo samples. Returns the samples per channel, or -1. */
int tvm_alac_decode(void *decoder, const uint8_t *in, uint32_t len, int16_t *out, uint32_t max_samples) {
    if (!decoder || !in || len == 0) return -1;
    BitBuffer bits;
    BitBufferInit(&bits, const_cast<uint8_t *>(in), len);
    uint32_t got = 0;
    int32_t status = static_cast<ALACDecoder *>(decoder)->Decode(&bits, reinterpret_cast<uint8_t *>(out),
                                                                 max_samples, 2, &got);
    return status == 0 ? (int) got : -1;
}

void tvm_alac_close(void *decoder) {
    delete static_cast<ALACDecoder *>(decoder);
}

}  // extern "C"
