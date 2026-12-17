#!/bin/sh
# Install (or update) TV Mirror on an Android TV over Wi-Fi with adb, then start its receiver.
# Usage: TV_HOST=192.168.1.20 scripts/install.sh [path/to.apk]
#
# Needs adb (Android SDK platform-tools) and, on the TV, Developer options > USB debugging (or Network
# debugging) turned on. The TV asks you to allow this computer the first time. Turn debugging off afterwards.
set -eu

cd "$(dirname "$0")/.."
APK=${1:-app/build/outputs/apk/release/app-release.apk}
: "${TV_HOST:?set TV_HOST to the IP address of the TV (TV Settings > Network)}"
ADB=${ADB:-$(command -v adb || echo "$HOME/Library/Android/sdk/platform-tools/adb")}
APP_ID=${APP_ID:-$(sed -n "s/.*applicationId project.findProperty('appId') ?: '\(.*\)'.*/\1/p" app/build.gradle)}

[ -f "$APK" ] || { echo "no APK at $APK: build first (./gradlew assembleRelease)" >&2; exit 1; }
[ -x "$ADB" ] || { echo "adb not found: install Android SDK platform-tools or set ADB=/path/to/adb" >&2; exit 1; }

"$ADB" connect "$TV_HOST:5555"
"$ADB" -s "$TV_HOST:5555" wait-for-device
"$ADB" -s "$TV_HOST:5555" install -r "$APK"
# The receiver normally starts at boot. Start it now through the app's own boot receiver.
"$ADB" -s "$TV_HOST:5555" shell am broadcast -a local.tvmirror.START -n "$APP_ID/local.tvmirror.BootReceiver" >/dev/null
"$ADB" disconnect "$TV_HOST:5555" >/dev/null
echo "TV Mirror installed and started. Open it once from the TV's apps, then turn debugging off."
