#!/bin/sh
# Build the APKs for a GitHub release: one per processor type plus a universal one, signed with your release key,
# with SHA-256 checksums. Nothing is published unless you add --draft, which makes a draft release (visible only
# to you) for you to check and publish on GitHub.
#
# Usage: scripts/release.sh [--draft]      (after scripts/fetch-sources.sh and scripts/build-openssl.sh)
#
# Needs keystore.properties (see README, "Release signing"): every release must be signed with the same key, or
# Android refuses to update the app. Never commit the key or its passwords.
set -eu

cd "$(dirname "$0")/.."
[ -f keystore.properties ] || {
  echo "keystore.properties not found: create your release key first (README, \"Release signing\")." >&2
  exit 1
}
VERSION=$(sed -n "s/^ *versionName '\(.*\)'/\1/p" app/build.gradle)
TAG="v$VERSION"
OUT="build/release/$TAG"
if [ "${1:-}" = "--draft" ]; then
  # The APKs on a release must be built from its tagged commit: check that before the long build.
  git diff --quiet HEAD || { echo "uncommitted changes: commit them before making a release" >&2; exit 1; }
  [ "$(git rev-parse -q --verify "refs/tags/$TAG^{commit}")" = "$(git rev-parse HEAD)" ] || {
    echo "tag $TAG must point at this commit: git tag -a $TAG -m \"TV Mirror $VERSION\" && git push origin $TAG" >&2
    exit 1
  }
fi
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
APKSIGNER=$(ls -d "$SDK"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1)
[ -n "$APKSIGNER" ] || { echo "apksigner not found: install Android SDK build-tools" >&2; exit 1; }

scripts/test-native.sh
./gradlew --no-daemon -q clean testDebugUnitTest lintRelease assembleRelease -PabiSplits

rm -rf "$OUT"
mkdir -p "$OUT"
for abi in universal armeabi-v7a arm64-v8a x86 x86_64; do
  src="app/build/outputs/apk/release/app-$abi-release.apk"
  [ -f "$src" ] || { echo "missing $src" >&2; exit 1; }
  cp "$src" "$OUT/TV-Mirror-$VERSION-$abi.apk"
done

# All signed with the same release key (not this computer's debug key).
cert=""
for apk in "$OUT"/*.apk; do
  digest=$("$APKSIGNER" verify --print-certs "$apk" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
  [ -n "$digest" ] || { echo "$apk is not signed" >&2; exit 1; }
  [ -z "$cert" ] || [ "$cert" = "$digest" ] || { echo "$apk has a different signer" >&2; exit 1; }
  cert=$digest
done
if "$APKSIGNER" verify --print-certs "$OUT/TV-Mirror-$VERSION-universal.apk" | grep -q "CN=Android Debug"; then
  echo "signed with a debug key: check keystore.properties" >&2
  exit 1
fi

(cd "$OUT" && shasum -a 256 *.apk > SHA256SUMS.txt)

# Release notes: this version's section of CHANGELOG.md, then the checksums and the signing certificate.
{
  awk -v v="$VERSION" '$0 ~ "^## " v "( |$)" {on=1; next} on && /^## / {exit} on {print}' CHANGELOG.md
  echo
  echo "**Which file?** Most TVs and Fire TV sticks: \`armeabi-v7a\`. Newer TVs: \`arm64-v8a\`. Intel boxes and"
  echo "emulators: \`x86_64\` or \`x86\`. Not sure: \`universal\` works everywhere (it is larger)."
  echo
  echo "Signing certificate SHA-256: \`$cert\`"
  echo
  echo '```'
  cat "$OUT/SHA256SUMS.txt"
  echo '```'
} > "$OUT/NOTES.md"

echo "Built $TAG in $OUT:"
ls -l "$OUT"
if [ "${1:-}" = "--draft" ]; then
  gh release create "$TAG" --draft --verify-tag --title "TV Mirror $VERSION" --notes-file "$OUT/NOTES.md" \
    "$OUT"/*.apk "$OUT/SHA256SUMS.txt"
  echo "Draft release $TAG created: check it on GitHub, then publish it there."
else
  echo "To make a draft release on GitHub (only you see it until you publish): scripts/release.sh --draft"
fi
