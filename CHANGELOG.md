# Changelog

## 0.2 (2026-12-17)

First release with downloadable APKs.

- **Music.** The AirPlay button in Apple Music, Spotify and other audio apps now lists the TV. Music plays in
  Apple Lossless, with a now-playing screen: cover, title, artist, album and progress. The TV remote's OK,
  left and right play, pause and skip tracks on the phone. Home leaves the music playing.
- **YouTube videos.** The AirPlay button in the YouTube app sends the video to the TV, which streams it by
  itself (up to 1080p). OK pauses, left and right jump 10 seconds. Turn it off with **Video links (YouTube)**.
- **60 frames a second** for screen mirroring, on by default. **Smooth motion (60 fps): Off** caps it at 30.
- **More devices:** Android 7.1 and newer (was 8.0), Fire TV, Intel (x86 and x86_64) boxes, phones and tablets.
- **Downloads:** each release has an APK per processor type, a universal one, and SHA-256 checksums.
- **New app ID:** `io.github.ronakshishangia.tvmirror` (was `local.tvmirror`). Version 0.1 must be removed
  first (`scripts/install.sh` does it); each iPhone, iPad and Mac then types the code once more.
- Pairing codes are now limited. After 5 codes in a row that no device types, new devices can't pair for 1 minute,
  then 2, 4 and so on, up to an hour. The TV says so once, with an **Allow new devices now** button. Devices already
  allowed in (iPhone, iPad or Mac) still connect as usual. This stops a script on the network from guessing codes.
- A newer code replaces the previous one in the pop-up message, instead of queueing behind it.
- Fixed: a device that had paired with the TV before (for example after **Forget allowed devices**) couldn't pair
  again. It first sends a wrong guess by itself, and that used up the code before the person could type it. Each
  code now takes up to 3 tries (`patches/uxplay-pin-tries.patch`).
- A pairing code nobody types now stops working after 2 minutes, when it leaves the TV screen.
- Tests: unit tests, an Apple Lossless round trip against Apple's own encoder, and GitHub Actions running them
  with lint and a build on every push. The libplist download is now checked against a pinned SHA-256.
- The licence texts of TV Mirror and the projects built into it are now inside the APK (`assets/licenses/`).
- Hardened against a misbehaving sender: music packets are bounds-checked (`patches/alac-partial-frame.patch`,
  tested with AddressSanitizer and fuzzing), oversized cover art is shrunk or ignored, and the TV only follows
  video links to its own playlist server or to HTTPS addresses by name.
- Video links need the code too: UxPlay accepted a video connection from any device on the network, even when
  the TV asks new devices for a code, and it stopped mirroring in progress. Now only the device the TV let in
  can send one (`patches/uxplay-video-admit.patch`).

## 0.1 (2026-12-17)

First public source release.

- Screen mirroring with sound from iPhone, iPad and Mac, decoded with the TV's hardware video decoder.
- Always ready: starts at boot and waits in the background (about 7 MB of memory, no processor time).
- A 4-digit code on the TV for each new device; allowed devices are remembered. On by default.
- Settings on the app's screen: code on or off, forget allowed devices, let mirroring open by itself.
- Android 10 and newer: asks for "Display over other apps" so the player can open while another app is in use.
- 32-bit and 64-bit ARM; the 64-bit library is aligned for 16 KB memory pages.
- Back or Home on the remote stops mirroring; late video frames no longer reopen the player.
