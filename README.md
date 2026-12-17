<p align="center">
  <img src="docs/assets/img/icon.svg" width="84" height="84" alt="">
</p>

<h1 align="center">TV Mirror</h1>

<p align="center">
  <strong>Mirror your iPhone or Mac to your Android TV.</strong><br>
  Screen mirroring, music and YouTube videos on Android TV, Google TV and Fire TV.<br>
  Free and open source: no account, no ads, no cloud.
</p>

<p align="center">
  <a href="https://github.com/RonakShishangia/tv-mirror/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/RonakShishangia/tv-mirror?label=release&color=1a73e8"></a>
  <a href="https://github.com/RonakShishangia/tv-mirror/actions/workflows/build.yml"><img alt="Build and test" src="https://github.com/RonakShishangia/tv-mirror/actions/workflows/build.yml/badge.svg"></a>
  <img alt="Android 7.1 and newer" src="https://img.shields.io/badge/Android-7.1%2B-3ddc84">
  <a href="LICENSE"><img alt="Licence: GPL-3.0" src="https://img.shields.io/badge/licence-GPL--3.0-blue"></a>
</p>

<p align="center">
  <a href="https://github.com/RonakShishangia/tv-mirror/releases/latest"><strong>Download the APK</strong></a>
  &nbsp;&nbsp;|&nbsp;&nbsp;
  <a href="https://ronakshishangia.github.io/tv-mirror/">Website</a>
  &nbsp;&nbsp;|&nbsp;&nbsp;
  <a href="#quick-start">Quick start</a>
  &nbsp;&nbsp;|&nbsp;&nbsp;
  <a href="CHANGELOG.md">What's new</a>
</p>

<p align="center">
  <img src="docs/assets/img/readme-hero.jpg" width="880" alt="An iPhone and a MacBook sending the same lake photo to a TV">
</p>

<p align="center">
  <sub>Made by Ronak Shishangia, built on <a href="https://github.com/FDH2/UxPlay">UxPlay</a>.
  TV Mirror is not made, certified or endorsed by Apple.</sub>
</p>

## What it does

Open **Screen Mirroring** on your iPhone, iPad or Mac, pick your TV, and your screen is on the big one, with
sound, at up to 60 frames a second. The picture turns when the device turns, and the TV follows its volume.

<table>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/assets/img/now-playing.png" alt="Now playing on the TV: album cover, title, artist, album and a progress bar">
      <h3>Music</h3>
      Tap AirPlay in Apple Music, Spotify or any audio app. It plays in Apple Lossless at CD quality, with the
      cover, title, artist and progress on screen, and the TV remote plays, pauses and skips.
    </td>
    <td width="50%" valign="top">
      <img src="docs/assets/img/video.jpg" alt="A video playing on the TV, paused, with its progress bar">
      <h3>YouTube videos</h3>
      Tap AirPlay in the YouTube app. The TV streams the video itself, in up to 1080p, so your phone is free
      while it plays.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/assets/img/code.png" alt="The TV showing the 4-digit code a new iPhone or Mac types once">
      <h3>A code for each new device</h3>
      The first time a device connects, it types the 4-digit code the TV shows. After that it's remembered.
      Devices that never typed the code can't take over your TV.
    </td>
    <td width="50%" valign="top">
      <img src="docs/assets/img/ready.png" alt="TV Mirror's own screen: ready in the background, with its settings">
      <h3>Always ready</h3>
      It starts with the TV and waits in the background, so there's nothing to open before you mirror. While it
      waits it uses about 7 MB of memory and no processor time.
    </td>
  </tr>
</table>

It decodes the picture with the TV's own video chip (H.264, up to 1080p). While mirroring 1080p it used about 11%
of the processor and 14 MB of memory on a Hisense A4 (Android 9). It runs on Android 7.1 and newer, on ARM and
Intel processors, 32-bit and 64-bit.

## Quick start

**1. Download** the APK for your TV's processor from the
[latest release](https://github.com/RonakShishangia/tv-mirror/releases/latest):

| File | For |
|---|---|
| `TV-Mirror-…-armeabi-v7a.apk` | Most TVs and Fire TV sticks (32-bit ARM) |
| `TV-Mirror-…-arm64-v8a.apk` | Newer TVs and boxes (64-bit ARM) |
| `TV-Mirror-…-x86_64.apk`, `…-x86.apk` | Intel boxes and emulators |
| `TV-Mirror-…-universal.apk` | Any of these, if you're not sure (larger) |

`SHA256SUMS.txt` in the release lets you check the download: `shasum -a 256 -c SHA256SUMS.txt`. Or
[build it yourself](#build-from-source).

**2. Install it** from your computer. On the TV, turn on Developer options: go to Settings → Device Preferences →
About (or System → About) and select the build number seven times. Turn on **USB debugging** there, and find the
TV's IP address under Settings → Network. Then, with [adb](https://developer.android.com/tools/releases/platform-tools):

```bash
adb connect 192.168.1.20
adb install TV-Mirror-0.2-armeabi-v7a.apk
```

The TV asks to allow your computer the first time. Turn USB debugging off again when it's installed. From a copy
of this repository, `TV_HOST=192.168.1.20 scripts/install.sh TV-Mirror-0.2-armeabi-v7a.apk` does both steps and
starts the receiver straight away.

On a **Fire TV** you can skip the computer: turn on Settings → My Fire TV → Developer options → **Apps from
Unknown Sources**, and install the APK with the Downloader app.

> [!NOTE]
> **Updating from 0.1?** Its app ID was different, so remove it first: `adb uninstall local.tvmirror`
> (`scripts/install.sh` does this for you). Each iPhone, iPad and Mac then types the code once more.

**3. Open TV Mirror once** from the TV's apps. Android doesn't start a newly installed app at boot until it has
been opened. On Android 10 and newer, also press **Let mirroring open by itself** and allow it: without that
permission ("Display over other apps"), Android won't let the player open while you're in another app.

**4. Mirror.** On your device, open Control Center, choose **Screen Mirroring** and then your TV, and type the
code the TV shows. That's the only time you'll need it.

## Using it

### Mirror your screen

1. On an iPhone or iPad, open **Control Center** and tap **Screen Mirroring**. On a Mac, open Control Center and
   click **Screen Mirroring**.
2. Pick your TV. It's listed under the TV's own name (TV Settings → Device Preferences → About → Device name).
3. The first time only: type the 4-digit code shown on the TV. It shows even when the TV is in another app, and
   stops working after 2 minutes if nobody types it.
4. To stop, tap **Stop Mirroring** on the device, or press **Back** or **Home** on the remote.

One device mirrors at a time: if another device you allowed starts mirroring, it takes over the TV.

### Play music or a YouTube video

In the app, tap the AirPlay icon and pick your TV. On a Mac, the Music app has the same button, and System
Settings → Sound → Output sends all of the Mac's sound to the TV. Video links come from the YouTube app.

### The TV remote

| Button | Mirroring | Music | YouTube video |
|---|---|---|---|
| **OK** or play/pause | | Play or pause | Pause or play |
| **Right**, **left** (or next, previous) | | Next or previous track | Jump 10 seconds |
| **Up**, **down** | | | Show how far in you are |
| **Back** | Stop | Stop | Stop |
| **Home** | Stop | Keeps playing | Stop |

If a music app doesn't let the TV control it, the TV says so: use your device instead. If a video can't play on
the TV, it says so too: mirror the screen for that one.

### Settings

Open TV Mirror on the TV:

| Setting | What it does |
|---|---|
| **New devices need a code** (on) | Off lets anyone on the Wi-Fi mirror without a code. |
| **Forget allowed devices** | Every device needs the code again, for example after selling a phone. |
| **Smooth motion (60 fps)** (on) | Off caps mirroring at 30 frames a second, for slower TVs. |
| **Video links (YouTube)** (on) | Off makes the YouTube app mirror instead of sending its video to the TV. |
| **Allow new devices now** | Only shown while pairing is paused after too many unused codes. It takes the remote, so no one on the network can lift the pause. |
| **Let mirroring open by itself** | Android 10 and newer. Only shown until it's allowed. |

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

## Privacy and security

Mirroring and music stay on your home network. TV Mirror has no account, no ads and no analytics. The only
time the TV goes online is to play a YouTube video you sent it: it then streams that video from YouTube's
servers, as the YouTube app would. Turn **Video links** off to prevent that.

It keeps two things in its private storage on the TV: its own pairing key, and the public keys and names of
the devices you allowed in. Uninstalling the app deletes both.

Devices that never typed the code are refused, and so are their video links. Guessing is cut off too: after 5
codes in a row that nobody types, new devices can't pair for 1 minute, then 2, 4 and so on, up to an hour.

Found a security problem? Please report it privately, as [SECURITY.md](SECURITY.md) explains.

## How it works

```mermaid
flowchart LR
    device["iPhone, iPad or Mac"]
    remoteKeys(["TV remote"])
    subgraph tv["TV Mirror, on the TV"]
        uxplay["UxPlay<br/>AirPlay, pairing, encryption"]
        videoDec["VideoDecoder<br/>the TV's video chip"]
        audioOut["AudioPlayer<br/>AAC, Apple Lossless"]
        linkPlayer["VideoLinkPlayer<br/>MediaPlayer"]
        dacp["DacpClient"]
    end
    device -- "Wi-Fi" --> uxplay
    uxplay -- "picture" --> videoDec
    uxplay -- "sound and music" --> audioOut
    uxplay -- "YouTube link" --> linkPlayer
    linkPlayer -- "HTTPS" --> ytServers[("YouTube")]
    remoteKeys --> dacp
    dacp -- "play, pause, skip" --> musicApp["Music app<br/>on the device"]
```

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

<details>
<summary><strong>Release signing</strong></summary>

<br>

Android only updates an app from a build signed with the same key, so every release needs your one release
key. Create it once with the JDK's `keytool` and keep it (and a backup) out of git:

```bash
keytool -genkeypair -v -keystore ~/keys/tv-mirror-release.jks -alias tv-mirror -keyalg RSA -keysize 4096 -validity 10000
```

On a Mac without a system-wide Java, run the JDK's own copy, `$JAVA_HOME/bin/keytool`. Then create
`keystore.properties` next to `settings.gradle` (git ignores it):

```properties
storeFile=/Users/you/keys/tv-mirror-release.jks
storePassword=...
keyAlias=tv-mirror
keyPassword=...
```

Without that file, release builds are signed with your machine's debug key: fine for your own TV, not for
publishing. `scripts/release.sh` builds the APKs for a GitHub release (one per processor type and a universal
one), checks they're all signed with your key and writes their checksums; `scripts/release.sh --draft` also
creates a draft release on GitHub for you to check and publish. Tag the commit and push the tag first: `--draft`
checks the tag is on the commit it builds, so the APKs match the tagged source. [CONTRIBUTING.md](CONTRIBUTING.md#make-a-release-maintainer)
has the full release steps.

**App ID.** `io.github.ronakshishangia.tvmirror`. If you publish your own build, set your own with
`./gradlew assembleRelease -PappId=com.example.tvmirror`. Google Play never lets an app change its ID or
signing key after the first upload.

</details>

<details>
<summary><strong>Development: tests, logs, test triggers, updating UxPlay</strong></summary>

<br>

- **Tests:** `./gradlew testDebugUnitTest` (Java: track details, cover art, progress, remote commands, H.264
  parsing) and `scripts/test-native.sh` (Apple Lossless: Apple's encoder and TV Mirror's decoder must agree, bit
  for bit, and hostile or fuzzed packets must never get past a buffer, checked with AddressSanitizer; and which
  video links the TV may fetch). GitHub Actions runs both, with lint and a build, on every push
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

</details>

## Licence

TV Mirror is free software under the [GNU General Public License v3.0](LICENSE), because UxPlay is GPL-3.0. It
comes with no warranty. The parts it's built from and their licences, and the credit for the lake photo, are
listed in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

Apple, AirPlay, Apple Music, iPhone, iPad and Mac are trademarks of Apple Inc. Android, Android TV, Google TV
and YouTube are trademarks of Google LLC. Fire TV is a trademark of Amazon.com, Inc. Spotify is a trademark of
Spotify AB. TV Mirror is an independent project and is not affiliated with any of these companies.
