#!/bin/sh
# Download the pinned third-party sources TV Mirror is built from, into third_party/.
# Usage: scripts/fetch-sources.sh        (run from the airplay-receiver folder; safe to re-run)
#
# UxPlay   - the AirPlay protocol library (lib/), GPL-3.0, pinned to one commit, with patches/uxplay-*.patch applied.
# OpenSSL  - crypto used by UxPlay's lib (only libcrypto is built), Apache-2.0, checked against its .sha256.
# libplist - Apple property-list parsing used by UxPlay's lib, LGPL-2.1.
set -eu

UXPLAY_COMMIT=90adc43ffe041434cc14a4591c9758771b1c2da1   # FDH2/UxPlay master, 2026-12-15
OPENSSL_VERSION=3.5.10                                     # LTS line, released 2026-12-01
LIBPLIST_VERSION=2.8.1                                     # released 2026-11-06

cd "$(dirname "$0")/.."
mkdir -p third_party
cd third_party

if [ ! -d uxplay/.git ]; then
  git init -q uxplay
  git -C uxplay remote add origin https://github.com/FDH2/UxPlay.git
fi
git -C uxplay fetch -q --depth 1 origin "$UXPLAY_COMMIT"
git -C uxplay checkout -q --detach "$UXPLAY_COMMIT"
# Back to the pinned files (this drops local edits in third_party/uxplay), then apply TV Mirror's changes to UxPlay.
git -C uxplay checkout -q -- .
for p in ../patches/uxplay-*.patch; do
  [ -e "$p" ] || continue
  git -C uxplay apply "$PWD/$p"
  echo "applied $(basename "$p")"
done
echo "uxplay at $(git -C uxplay rev-parse --short HEAD)"

if [ ! -d "openssl-$OPENSSL_VERSION" ]; then
  mkdir -p dl
  base="https://github.com/openssl/openssl/releases/download/openssl-$OPENSSL_VERSION/openssl-$OPENSSL_VERSION.tar.gz"
  curl -fsSL -o "dl/openssl-$OPENSSL_VERSION.tar.gz" "$base"
  curl -fsSL -o "dl/openssl-$OPENSSL_VERSION.tar.gz.sha256" "$base.sha256"
  want=$(awk '{print $1}' "dl/openssl-$OPENSSL_VERSION.tar.gz.sha256")
  have=$(shasum -a 256 "dl/openssl-$OPENSSL_VERSION.tar.gz" | awk '{print $1}')
  [ "$want" = "$have" ] || { echo "openssl checksum mismatch" >&2; exit 1; }
  tar -xzf "dl/openssl-$OPENSSL_VERSION.tar.gz"
fi
echo "openssl $OPENSSL_VERSION ready (sha256 checked)"

if [ ! -d "libplist-$LIBPLIST_VERSION" ]; then
  mkdir -p dl
  curl -fsSL -o "dl/libplist-$LIBPLIST_VERSION.tar.bz2" \
    "https://github.com/libimobiledevice/libplist/releases/download/$LIBPLIST_VERSION/libplist-$LIBPLIST_VERSION.tar.bz2"
  tar -xjf "dl/libplist-$LIBPLIST_VERSION.tar.bz2"
fi
echo "libplist $LIBPLIST_VERSION ready"
