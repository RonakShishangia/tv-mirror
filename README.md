# TV Mirror

Screen mirroring, music and YouTube videos from iPhone, iPad and Mac to an Android TV, Google TV or Fire TV.
Free and open source: no account, no ads, no cloud.

**Website:** [ronakshishangia.github.io/tv-mirror](https://ronakshishangia.github.io/tv-mirror/) ·
**Download:** [latest release](https://github.com/RonakShishangia/tv-mirror/releases/latest)

![TV Mirror on Google TV, showing the 4-digit code a new iPhone or Mac types once](docs/assets/img/code.png)

Made by Ronak Shishangia, built on [UxPlay](https://github.com/FDH2/UxPlay). TV Mirror is not made,
certified or endorsed by Apple.

## What it does

- **Screen mirroring** from iPhone, iPad and Mac over your home Wi-Fi, with sound, at up to 60 frames a second.
  The picture follows the device when it turns sideways, and the TV follows the device's volume.
- **Music.** Tap AirPlay in Apple Music, Spotify or any audio app and pick the TV. On a Mac you can also send
  all of its sound: System Settings → Sound → Output → the TV. The sound arrives as Apple Lossless at CD quality,
  and the TV shows the cover, title, artist and a progress bar. The TV remote controls it: **OK** (or play/pause)
  plays or pauses, **right** and **left** (or next/previous) skip tracks. Home leaves the music playing; Back stops
  it. If the app doesn't let the TV control it, the TV says so.
- **YouTube videos.** Tap AirPlay in the YouTube app and pick the TV. The TV streams the video itself, in up to
  1080p, so you can use your phone meanwhile. **OK** pauses, **left** and **right** jump 10 seconds, **up** or
  **down** shows how far in you are, **Back** or **Home** stops. If a video can't play on the TV, the TV says so;
  mirror the screen for that one.
- **Always ready.** It starts with the TV and waits in the background, so there's nothing to open first. While
  waiting it uses about 7 MB of memory and no processor time.
- **A code for each new device.** The first time a device connects, the TV shows a 4-digit code and the device
  asks for it. After that the device is remembered. The code shows even when the TV is in another app, and stops
  working after 2 minutes if nobody types it. Devices that never typed the code are refused, so no one
  else on the Wi-Fi can take over the TV. Guessing is cut off too: after 5 codes in a row that nobody types, new
  devices can't pair for 1 minute, then 2, 4 and so on, up to an hour.
- **Uses the TV's video chip** to decode the picture (H.264, up to 1080p). While mirroring 1080p, it used
  about 11% of the processor and 14 MB of memory on a Hisense A4 (Android 9).

## What it doesn't do

- **Video links from other apps.** Only the YouTube app sends a video link the TV can play by itself (a limit
  of UxPlay). For other apps, mirror the screen instead.
- **Photos sent with AirPlay.** Sharing a photo to the TV from the Photos app isn't supported; mirror the
  screen to show photos and slideshows.
- **Protected video.** Many streaming apps block their videos from screen mirroring; you'll see a black picture.
- **Multi-room audio.** The TV can't join an AirPlay 2 group with HomePods or other speakers.
- **Zero delay.** There's a short delay, as with every mirroring receiver: fine for photos, apps and video,
  noticeable in fast games. (Music and YouTube videos aren't affected: they're buffered.)
- **Guaranteed future iOS support.** Apple doesn't document these protocols. An iOS update can break them
  until UxPlay and TV Mirror are updated.
- **Google Play.** Not there yet. Download the APK from Releases or build it from source (below).

## Requirements

- **TV or box:** Android 7.1 or newer: Android TV, Google TV, Fire TV (Fire OS 6 and newer) and Android TV
  boxes, with ARM or Intel processors. It also runs on Android phones and tablets. Tested on a Hisense A4
  (Android 9, 32-bit ARM) and the Android 14 Google TV emulator (64-bit ARM); not yet on a Fire TV.
- **Sending device:** an iPhone, iPad or Mac with Screen Mirroring in Control Center.
- **Network:** the TV and the device on the same Wi-Fi. Guest networks and routers with "client isolation" (or
  "AP isolation") stop devices from finding each other. YouTube videos need the TV's internet connection.

## Install

### 1. Get the APK

Download it from the [latest release](https://github.com/RonakShishangia/tv-mirror/releases/latest). Pick the
file for your TV's processor:

| File | For |
|---|---|
| `TV-Mirror-…-armeabi-v7a.apk` | Most TVs and Fire TV sticks (32-bit ARM) |
| `TV-Mirror-…-arm64-v8a.apk` | Newer TVs and boxes (64-bit ARM) |
| `TV-Mirror-…-x86_64.apk`, `…-x86.apk` | Intel boxes and emulators |
| `TV-Mirror-…-universal.apk` | Any of these, if you're not sure (larger) |

`SHA256SUMS.txt` in the release lets you check the download: `shasum -a 256 -c SHA256SUMS.txt`.

Or build it yourself, see [Build from source](#build-from-source).

### 2. Install on the TV

On the TV, turn on Developer options: Settings → Device Preferences (or System) → About, then select the
build number seven times. Then turn on **USB debugging** in Developer options. Find the TV's IP address under
Settings → Network. Then, on your computer:

```bash
TV_HOST=192.168.1.20 scripts/install.sh TV-Mirror-0.2-armeabi-v7a.apk
```

The TV asks to allow your computer the first time. When the install is done, turn USB debugging off again.

**Updating from 0.1:** the script removes 0.1 first (its app ID was different), and each iPhone, iPad and Mac
types the code once more.

On a **Fire TV**, you can instead turn on Settings → My Fire TV → Developer options → **Apps from Unknown
Sources** and install the APK with the Downloader app.

### 3. Open it once

Open **TV Mirror** from the TV's apps once. Android doesn't start a newly installed app at boot until it has
been opened. On Android 10 and newer, press **Let mirroring open by itself** and allow it: without that
permission ("Display over other apps"), Android won't let the player open while you're in another app.

## Use

**Mirror the screen**

1. On the iPhone or iPad, open **Control Center** and tap **Screen Mirroring**. On a Mac, open Control Center
   and click **Screen Mirroring**.
2. Pick your TV. It's listed under the TV's own name (TV Settings → Device Preferences → About → Device name).
3. The first time only: type the 4-digit code shown on the TV.
4. The TV switches to your screen. To stop, tap **Stop Mirroring** on the device, or press **Back** or
   **Home** on the remote.

One device mirrors at a time: if another device you allowed starts mirroring, it takes over the TV.

**Play music or a YouTube video:** in the app, tap the AirPlay icon and pick your TV. On a Mac, the Music app has
the same button, and System Settings → Sound → Output sends all of the Mac's sound to the TV.

### Settings

Open TV Mirror on the TV:

- **New devices need a code: On / Off.** Off lets anyone on the Wi-Fi mirror without a code.
- **Forget allowed devices.** Every device needs the code again, for example after selling a phone.
- **Smooth motion (60 fps): On / Off.** Off caps mirroring at 30 frames a second, for slower TVs.
- **Video links (YouTube): On / Off.** Off makes the YouTube app mirror instead of sending its video to the TV.
- **Allow new devices now.** Only shown while pairing is paused after too many unused codes. It takes the remote,
  so no one on the network can lift the pause.
- **Let mirroring open by itself** (Android 10+). Only shown until it's allowed.

## Privacy

Mirroring and music stay on your home network. TV Mirror has no account, no ads and no analytics. The only
time the TV goes online is to play a YouTube video you sent it: it then streams that video from YouTube's
servers, as the YouTube app would. Turn **Video links** off to prevent that.

It keeps two things in its private storage on the TV: its own pairing key, and the public keys and names of
the devices you allowed in. Uninstalling the app deletes both.

## How it works

- `app/src/main/cpp/`: [UxPlay](https://github.com/FDH2/UxPlay)'s `lib/` (the AirPlay protocol, its pairing and
  encryption, and its own mDNS announcer), built with libplist and OpenSSL's libcrypto as static libraries, and
  Apple's [ALAC](https://github.com/macosforge/alac) decoder for music. `tvmirror_jni.c` hands the video, sound,
  track details and video links to Java and keeps the list of allowed devices.
- `MirrorService`: the always-ready foreground service. It starts at boot, holds a Wi-Fi multicast lock for
  the announcement, and restarts the listener when the network changes.
- `MirrorEngine`: opens the player screen when a device starts mirroring, music or a video, and feeds it.
  `VideoDecoder` and `AudioPlayer` decode with the TV's hardware (`MediaCodec`) and play with `AudioTrack`.
  `VideoLinkPlayer` plays YouTube's HLS stream with `MediaPlayer`, from the playlist UxPlay serves on
  `localhost`. `DacpClient` sends the remote's play, pause and skip back to the music app.
- `MirrorActivity`: the player, now-playing and settings screen.

## Build from source

You need JDK 17, the Android SDK (platform 34, build-tools 34), NDK 29.0.14206865 and CMake 3.31.6, on macOS
or Linux. The scripts also use `git`, `curl`, `tar`, `make` and `perl`.

```bash
scripts/fetch-sources.sh       # once: UxPlay, OpenSSL, libplist and ALAC at pinned versions, into third_party/
scripts/build-openssl.sh       # once: libcrypto for the four processor types
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk, for every processor type
./gradlew assembleRelease -Pabis=armeabi-v7a   # just one, smaller and faster to build
./gradlew bundleRelease        # App Bundle, for Google Play
```

`fetch-sources.sh` checks the OpenSSL and libplist downloads against their SHA-256, pins UxPlay and ALAC to one
commit each, and applies TV Mirror's changes to UxPlay from `patches/`.

### Release signing

Android only updates an app from a build signed with the same key, so every release needs your one release
key. Create it once and keep it (and a backup) out of git:

```bash
keytool -genkeypair -v -keystore ~/keys/tv-mirror-release.jks -alias tv-mirror -keyalg RSA -keysize 4096 -validity 10000
```

Then create `keystore.properties` next to `settings.gradle` (git ignores it):

```properties
storeFile=/Users/you/keys/tv-mirror-release.jks
storePassword=...
keyAlias=tv-mirror
keyPassword=...
```

Without that file, release builds are signed with your machine's debug key: fine for your own TV, not for
publishing. `scripts/release.sh` builds the APKs for a GitHub release (one per processor type and a universal
one), checks they're all signed with your key and writes their checksums; `scripts/release.sh --draft` also
creates a draft release on GitHub for you to check and publish.

**App ID.** `io.github.ronakshishangia.tvmirror`. If you publish your own build, set your own with
`./gradlew assembleRelease -PappId=com.example.tvmirror`. Google Play never lets an app change its ID or
signing key after the first upload.

## Development

- **Tests:** `./gradlew testDebugUnitTest` (Java: track details, progress, remote commands, H.264 parsing) and
  `scripts/test-native.sh` (Apple Lossless: Apple's encoder and TV Mirror's decoder must agree, bit for bit, and
  hostile or fuzzed packets must never get past a buffer, checked with AddressSanitizer; and which video links
  the TV may fetch).
  GitHub Actions runs both, with lint and a build, on every push
  ([`.github/workflows/build.yml`](.github/workflows/build.yml)).
- **Logs:** `adb logcat -s TVMirror TVMirror/uxplay TVMirror/video TVMirror/audio`.
- **Testing without an iPhone:** debug builds (`./gradlew assembleDebug`) have test triggers that act as the
  AirPlay server would, for the emulator:
  `adb shell am broadcast -n io.github.ronakshishangia.tvmirror/local.tvmirror.DebugReceiver -a <action>`, where
  `<action>` is `local.tvmirror.debug.SHOW_CODE` (a new device pairs; `--es code 4827`),
  `local.tvmirror.debug.MUSIC` (a song, with a cover), `local.tvmirror.debug.LINK --es url <HLS playlist>` (a
  video link) or `local.tvmirror.debug.END`.
- **Updating UxPlay** (for example after an iOS update breaks mirroring): change the pinned commit in
  `scripts/fetch-sources.sh`, delete `third_party/uxplay`, and run the script again. It applies
  `patches/uxplay-*.patch`; if one no longer applies, update it from `git -C third_party/uxplay diff`.
- **Changes to UxPlay and ALAC** (`patches/`): `uxplay-pin-tries.patch` lets a pairing code take up to 3 tries
  instead of 1, and withdraws a code nobody types after 2 minutes. A device that paired with the TV before sends a
  wrong guess by itself first, which otherwise used up the code. `uxplay-video-admit.patch` accepts video-link
  connections only from the device the TV let in (UxPlay accepted them from anyone, without the code).
  `alac-partial-frame.patch` stops a malformed music packet from claiming more samples than the decoder's
  buffers hold.
- **The website** is in `docs/` and is served by GitHub Pages.

## Licence

TV Mirror is free software under the [GNU General Public License v3.0](LICENSE), because UxPlay is GPL-3.0. It
comes with no warranty. The parts it's built from and their licences are listed in
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

Apple, AirPlay, Apple Music, iPhone, iPad and Mac are trademarks of Apple Inc. Android, Android TV, Google TV
and YouTube are trademarks of Google LLC. Fire TV is a trademark of Amazon.com, Inc. Spotify is a trademark of
Spotify AB. TV Mirror is an independent project and is not affiliated with any of these companies.
