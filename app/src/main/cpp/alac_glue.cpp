/*
 * TV Mirror: a small C interface to Apple's Apple Lossless (ALAC) decoder (third_party/alac/codec, Apache-2.0),
 * for music-only AirPlay. Android has no ALAC decoder of its own. GPL-3.0, like the rest of TV Mirror.
 */
#include <new>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "ALACDecoder.h"
#include "ALACBitUtilities.h"

/*
 * Packets come from the network, so nothing in them is trusted:
 * - patches/alac-partial-frame.patch stops a packet from claiming more samples than a frame;
 * - the decoder checks for the end of the packet only between elements, so within one it may read past the end.
 *   Each packet is copied into a zero-filled buffer with room for the most one element can read (escape mode:
 *   2 channels x 32 bits per sample, plus the shift bits), so those reads stay inside the buffer;
 * - a packet longer than an uncompressed frame is refused.
 */
#define TVM_ALAC_MAX_FRAME 4096                          /* samples per channel; AirPlay uses 352 */

struct tvm_alac {
    ALACDecoder decoder;
    uint32_t frame_length;
    uint32_t max_packet;                                 /* bytes */
    uint8_t *scratch;                                    /* max_packet + overread, zero after each packet */
    uint32_t scratch_size;
};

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
    if (frame_length == 0 || frame_length > TVM_ALAC_MAX_FRAME || sample_rate == 0) return nullptr;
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
    tvm_alac *a = new (std::nothrow) tvm_alac();
    if (!a) return nullptr;
    a->frame_length = frame_length;
    a->max_packet = frame_length * 2 * 2 + 64;               /* an uncompressed 16-bit stereo frame + headers */
    uint32_t overread = frame_length * 2 * 6 + 256;          /* 32 + 16 bits per sample and channel, + headers */
    a->scratch_size = a->max_packet + overread;
    a->scratch = static_cast<uint8_t *>(calloc(a->scratch_size, 1));
    if (!a->scratch || a->decoder.Init(cookie, sizeof(cookie)) != 0) {
        free(a->scratch);
        delete a;
        return nullptr;
    }
    return a;
}

/*
 * Decodes one packet into interleaved 16-bit stereo samples. out must hold max_samples samples per channel, at
 * least a frame. Returns the samples per channel, or -1.
 */
int tvm_alac_decode(void *decoder, const uint8_t *in, uint32_t len, int16_t *out, uint32_t max_samples) {
    tvm_alac *a = static_cast<tvm_alac *>(decoder);
    if (!a || !in || !out || len == 0 || len > a->max_packet || max_samples < a->frame_length) return -1;
    memcpy(a->scratch, in, len);
    BitBuffer bits;
    BitBufferInit(&bits, a->scratch, len);
    uint32_t got = 0;
    int32_t status = a->decoder.Decode(&bits, reinterpret_cast<uint8_t *>(out), a->frame_length, 2, &got);
    memset(a->scratch, 0, len);
    return status == 0 && got <= a->frame_length ? (int) got : -1;
}

void tvm_alac_close(void *decoder) {
    tvm_alac *a = static_cast<tvm_alac *>(decoder);
    if (!a) return;
    free(a->scratch);
    delete a;
}

}  // extern "C"
