#!/bin/sh
# Native checks that run on the computer (no TV or emulator): Apple Lossless decoding through TV Mirror's glue,
# including hostile and fuzzed packets, under AddressSanitizer.
# Usage: scripts/test-native.sh      (after scripts/fetch-sources.sh; run from the airplay-receiver folder)
set -eu
cd "$(dirname "$0")/.."
ALAC=third_party/alac/codec
OUT=build/native-tests
mkdir -p "$OUT"
CC=${CC:-cc}
CXX=${CXX:-c++}
SAN="-g -fno-omit-frame-pointer -fsanitize=address"   # any out-of-bounds read or write stops the test
for f in ALACBitUtilities EndianPortable ag_dec dp_dec matrix_dec ag_enc dp_enc matrix_enc; do
  $CC -O1 -w $SAN -DTARGET_RT_LITTLE_ENDIAN=1 -I"$ALAC" -c "$ALAC/$f.c" -o "$OUT/$f.o"
done
$CXX -std=c++17 -O1 -w $SAN -DTARGET_RT_LITTLE_ENDIAN=1 -I"$ALAC" \
  tests/native/alac_roundtrip.cpp app/src/main/cpp/alac_glue.cpp "$ALAC/ALACDecoder.cpp" "$ALAC/ALACEncoder.cpp" \
  "$OUT"/*.o -o "$OUT/alac_roundtrip"
"$OUT/alac_roundtrip"
$CC -O1 $SAN -Wall -Wextra -Werror tests/native/link_check_test.c app/src/main/cpp/link_check.c -o "$OUT/link_check_test"
"$OUT/link_check_test"
