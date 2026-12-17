#!/bin/sh
# Native checks that run on the computer (no TV or emulator): Apple Lossless decoding through TV Mirror's glue.
# Usage: scripts/test-native.sh      (after scripts/fetch-sources.sh; run from the airplay-receiver folder)
set -eu
cd "$(dirname "$0")/.."
ALAC=third_party/alac/codec
OUT=build/native-tests
mkdir -p "$OUT"
CC=${CC:-cc}
CXX=${CXX:-c++}
for f in ALACBitUtilities EndianPortable ag_dec dp_dec matrix_dec ag_enc dp_enc matrix_enc; do
  $CC -O1 -w -DTARGET_RT_LITTLE_ENDIAN=1 -I"$ALAC" -c "$ALAC/$f.c" -o "$OUT/$f.o"
done
$CXX -O1 -w -DTARGET_RT_LITTLE_ENDIAN=1 -I"$ALAC" \
  tests/native/alac_roundtrip.cpp app/src/main/cpp/alac_glue.cpp "$ALAC/ALACDecoder.cpp" "$ALAC/ALACEncoder.cpp" \
  "$OUT"/*.o -o "$OUT/alac_roundtrip"
"$OUT/alac_roundtrip"
