# TV Mirror

Screen mirroring from iPhone, iPad and Mac to an Android TV or Google TV. Free and open source: no account,
no ads, no cloud.

**Website:** [ronakshishangia.github.io/tv-mirror](https://ronakshishangia.github.io/tv-mirror/)

![TV Mirror on Google TV, showing the 4-digit code a new iPhone or Mac types once](docs/assets/img/code.png)

Made by Ronak Shishangia, built on [UxPlay](https://github.com/FDH2/UxPlay). TV Mirror is not made,
certified or endorsed by Apple.

## What it does

- **Receives screen mirroring** from iPhone, iPad and Mac over your home Wi-Fi, with sound. The picture follows
  the device when it turns sideways, and the TV follows the device's volume.
- **Always ready.** It starts with the TV and waits in the background, so there's nothing to open before you
  mirror. While waiting it uses about 7 MB of memory and no processor time.
- **A code for each new device.** The first time a device connects, the TV shows a 4-digit code and the device
  asks for it. After that the device is remembered. Devices that never typed the code are refused, so no one
  else on the Wi-Fi can take over the TV. Guessing is cut off too: after 5 codes in a row that nobody types, new
  devices can't pair for 1 minute, then 2, 4 and so on, up to an hour.
- **Uses the TV's video chip** to decode the picture (H.264, up to 1080p). While mirroring 1080p, it used
  about 11% of the processor and 14 MB of memory on a Hisense A4 (Android 9).
- **Back or Home** on the TV remote stops mirroring.

## What it doesn't do

- **AirPlay sound only and AirPlay video.** The AirPlay button in Music, Spotify or YouTube doesn't list the
  TV. Mirror the whole screen instead, or use the app's own casting.
- **Protected video.** Many streaming apps block their videos from screen mirroring; you'll see a black picture.
- **Zero delay.** There's a short delay, as with every mirroring receiver: fine for photos, apps and video,
  noticeable in fast games.
- **Guaranteed future iOS support.** Apple doesn't document this protocol. An iOS update can break mirroring
  until UxPlay and TV Mirror are updated.
- **Google Play.** Not there yet. For now, build it from source (below).

## Requirements

- **TV:** Android TV or Google TV with Android 8.0 or newer, on ARM (32-bit or 64-bit). Tested on a Hisense A4
  (Android 9, 32-bit) and the Android 14 Google TV emulator (64-bit).
- **Sending device:** an iPhone, iPad or Mac with Screen Mirroring in Control Center.
- **Network:** the TV and the device on the same Wi-Fi. Guest networks and routers with "client isolation" (or
  "AP isolation") stop devices from finding each other.

## Install

### 1. Build

You need JDK 17, the Android SDK (platform 34, build-tools 34), NDK 29.0.14206865 and CMake 3.31.6, on macOS
or Linux. The scripts also use `git`, `curl`, `tar`, `make` and `perl`.

```bash
scripts/fetch-sources.sh       # once: UxPlay, OpenSSL and libplist at pinned versions, into third_party/
scripts/build-openssl.sh       # once: libcrypto for 32-bit and 64-bit ARM
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk
./gradlew bundleRelease        # App Bundle, for Google Play
```

`fetch-sources.sh` checks OpenSSL's download against its published SHA-256, pins UxPlay to one commit and
applies TV Mirror's changes to it from `patches/`.

**Signing.** Release builds use your key from `keystore.properties` (next to `settings.gradle`; never commit
it):

```properties
storeFile=/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Without that file, release builds are signed with your machine's debug key: fine for your own TV, not for
publishing.

**App ID.** The default, `local.tvmirror`, is a placeholder. Set your own with
`./gradlew assembleRelease -PappId=com.example.tvmirror`. Google Play never lets an app change its ID or
signing key after the first upload, so decide both first.

### 2. Install on the TV

On the TV, turn on Developer options: Settings → Device Preferences (or System) → About, then select the
build number seven times. Then turn on **USB debugging** in Developer options. Find the TV's IP address under Settings → Network. Then:

```bash
TV_HOST=192.168.1.20 scripts/install.sh
```

The TV asks to allow your computer the first time. When the install is done, turn USB debugging off again.

### 3. Open it once

Open **TV Mirror** from the TV's apps once. Android doesn't start a newly installed app at boot until it has
been opened. On Android 10 and newer, press **Let mirroring open by itself** and allow it: without that
permission ("Display over other apps"), Android won't let the player open while you're in another app.

## Use

1. On the iPhone or iPad, open **Control Center** and tap **Screen Mirroring**. On a Mac, open Control Center
   and click **Screen Mirroring**.
2. Pick your TV. It's listed under the TV's own name (TV Settings → Device Preferences → About → Device name).
3. The first time only: type the 4-digit code shown on the TV.
4. The TV switches to your screen. To stop, tap **Stop Mirroring** on the device, or press **Back** on the
   remote.

### Settings

Open TV Mirror on the TV:

- **New devices need a code: On / Off.** Off lets anyone on the Wi-Fi mirror without a code.
- **Forget allowed devices.** Every device needs the code again, for example after selling a phone.
- **Allow new devices now.** Only shown while pairing is paused after too many unused codes. It takes the remote,
  so no one on the network can lift the pause.
- **Let mirroring open by itself** (Android 10+). Only shown until it's allowed.

## Privacy

TV Mirror works only on your home network. It has no account, no ads, no analytics and no internet
connection of its own. It keeps two things in its private storage on the TV: its own pairing key, and the
public keys and names of the devices you allowed in. Uninstalling the app deletes both.

## How it works

- `app/src/main/cpp/`: [UxPlay](https://github.com/FDH2/UxPlay)'s `lib/` (the screen-mirroring protocol, its
  pairing and encryption, and its own mDNS announcer), built with libplist and OpenSSL's libcrypto as static
  libraries. `tvmirror_jni.c` hands the decrypted H.264 video and AAC audio to Java and keeps the list of
  allowed devices.
- `MirrorService`: the always-ready foreground service. It starts at boot, holds a Wi-Fi multicast lock for
  the announcement, and restarts the listener when the network changes.
- `MirrorEngine`, `VideoDecoder`, `AudioPlayer`: open the player screen when a device starts mirroring, then
  decode with the TV's hardware video decoder (`MediaCodec`) and play the sound with `AudioTrack`.
- `MirrorActivity`: the player and settings screen. Back or Home ends the mirroring.

## Development

- **Logs:** `adb logcat -s TVMirror TVMirror/uxplay TVMirror/video TVMirror/audio`.
- **Testing without an iPhone:** debug builds (`./gradlew assembleDebug`) have a test trigger that acts as if a
  new device asked to pair, to check the code screen and the "open by itself" behaviour on an emulator:
  `adb shell am broadcast -a local.tvmirror.debug.SHOW_CODE -n local.tvmirror/.DebugReceiver --es code 4827`.
- **Updating UxPlay** (for example after an iOS update breaks mirroring): change the pinned commit in
  `scripts/fetch-sources.sh`, delete `third_party/uxplay`, and run the script again. It applies
  `patches/uxplay-*.patch`; if one no longer applies, update it from `git -C third_party/uxplay diff`.
- **UxPlay changes** (`patches/`): `uxplay-pin-tries.patch` lets a pairing code take up to 3 tries instead of 1. A
  device that paired with the TV before sends a wrong guess by itself first, which otherwise used up the code.
- **The website** is in `docs/` and is served by GitHub Pages.

## Licence

TV Mirror is free software under the [GNU General Public License v3.0](LICENSE), because UxPlay is GPL-3.0. It
comes with no warranty. The parts it's built from and their licences are listed in
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

Apple, AirPlay, iPhone, iPad and Mac are trademarks of Apple Inc. Android, Android TV and Google TV are
trademarks of Google LLC. TV Mirror is an independent project and is not affiliated with either company.
