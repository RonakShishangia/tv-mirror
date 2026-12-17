# Changelog

## 0.1 (2026-12-17)

First public source release.

- Screen mirroring with sound from iPhone, iPad and Mac, decoded with the TV's hardware video decoder.
- Always ready: starts at boot and waits in the background (about 7 MB of memory, no processor time).
- A 4-digit code on the TV for each new device; allowed devices are remembered. On by default.
- Settings on the app's screen: code on or off, forget allowed devices, let mirroring open by itself.
- Android 10 and newer: asks for "Display over other apps" so the player can open while another app is in use.
- 32-bit and 64-bit ARM; the 64-bit library is aligned for 16 KB memory pages.
- Back or Home on the remote stops mirroring; late video frames no longer reopen the player.
