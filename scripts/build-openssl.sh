#!/bin/sh
# Build OpenSSL's libcrypto as a static library for Android 8.0+ (API 26), for both ARM ABIs: 32-bit
# (armeabi-v7a, older TVs such as the Hisense A4) and 64-bit (arm64-v8a, newer TVs; Google Play requires it).
# Usage: scripts/build-openssl.sh      (after scripts/fetch-sources.sh; run from the airplay-receiver folder)
# Output: third_party/prefix/<abi>/{include,lib/libcrypto.a}
set -eu

OPENSSL_VERSION=3.5.10
API=26
NDK="${ANDROID_NDK_ROOT:-$HOME/Library/Android/sdk/ndk/29.0.14206865}"

cd "$(dirname "$0")/.."
ROOT=$(pwd)
SRC="$ROOT/third_party/openssl-$OPENSSL_VERSION"

HOST_TAG=darwin-x86_64
export ANDROID_NDK_ROOT="$NDK"
export PATH="$NDK/toolchains/llvm/prebuilt/$HOST_TAG/bin:$PATH"

for pair in armeabi-v7a:android-arm arm64-v8a:android-arm64; do
  ABI=${pair%%:*}
  TARGET=${pair#*:}
  PREFIX="$ROOT/third_party/prefix/$ABI"
  if [ -f "$PREFIX/lib/libcrypto.a" ]; then
    echo "libcrypto.a already built: $PREFIX/lib/libcrypto.a"
    continue
  fi
  cd "$SRC"
  [ -f Makefile ] && make clean >/dev/null 2>&1 || true
  ./Configure "$TARGET" -D__ANDROID_API__=$API \
    no-shared no-tests no-apps no-docs no-dso no-engine no-ui-console no-comp \
    --prefix="$PREFIX" --openssldir="$PREFIX/ssl" --libdir=lib
  make -j"$(sysctl -n hw.ncpu)" build_libs
  make install_dev
  echo "built: $PREFIX/lib/libcrypto.a"
done
