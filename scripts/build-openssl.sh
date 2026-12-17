#!/bin/sh
# Build OpenSSL's libcrypto as a static library for Android 7.1+ (API 25), for every ABI the app ships:
# armeabi-v7a (older TVs such as the Hisense A4, Fire TV sticks), arm64-v8a (newer TVs; Google Play requires it),
# x86 and x86_64 (Intel TV boxes, Chromebooks, emulators).
# Usage: scripts/build-openssl.sh      (after scripts/fetch-sources.sh; run from the airplay-receiver folder)
#        ABIS="arm64-v8a" scripts/build-openssl.sh     (only some ABIs)
# Output: third_party/prefix/<abi>/{include,lib/libcrypto.a}
set -eu

OPENSSL_VERSION=3.5.10
API=25   # keep in step with minSdk in app/build.gradle
NDK_VERSION=29.0.14206865
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
NDK="${ANDROID_NDK_ROOT:-$SDK/ndk/$NDK_VERSION}"
ABIS="${ABIS:-armeabi-v7a arm64-v8a x86 x86_64}"

cd "$(dirname "$0")/.."
ROOT=$(pwd)
SRC="$ROOT/third_party/openssl-$OPENSSL_VERSION"

case "$(uname -s)" in
  Darwin) HOST_TAG=darwin-x86_64; JOBS=$(sysctl -n hw.ncpu) ;;   # the NDK's macOS tools are universal binaries
  *)      HOST_TAG=linux-x86_64;  JOBS=$(nproc) ;;
esac
export ANDROID_NDK_ROOT="$NDK"
export PATH="$NDK/toolchains/llvm/prebuilt/$HOST_TAG/bin:$PATH"

for ABI in $ABIS; do
  case "$ABI" in
    armeabi-v7a) TARGET=android-arm ;;
    arm64-v8a)   TARGET=android-arm64 ;;
    x86)         TARGET=android-x86 ;;
    x86_64)      TARGET=android-x86_64 ;;
    *) echo "unknown ABI $ABI" >&2; exit 1 ;;
  esac
  PREFIX="$ROOT/third_party/prefix/$ABI"
  # Built before, for the same Android version: nothing to do.
  if [ -f "$PREFIX/lib/libcrypto.a" ] && [ "$(cat "$PREFIX/.api" 2>/dev/null)" = "$API" ]; then
    echo "libcrypto.a already built for API $API: $PREFIX/lib/libcrypto.a"
    continue
  fi
  rm -rf "$PREFIX"
  cd "$SRC"
  [ -f Makefile ] && make clean >/dev/null 2>&1 || true
  ./Configure "$TARGET" -D__ANDROID_API__=$API \
    no-shared no-tests no-apps no-docs no-dso no-engine no-ui-console no-comp \
    --prefix="$PREFIX" --openssldir="$PREFIX/ssl" --libdir=lib
  make -j"$JOBS" build_libs
  make install_dev
  echo "$API" > "$PREFIX/.api"
  echo "built: $PREFIX/lib/libcrypto.a"
done
