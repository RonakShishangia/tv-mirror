# Changelog

## Unreleased

- Pairing codes are now limited. After 5 codes in a row that no device types, new devices can't pair for 1 minute,
  then 2, 4 and so on, up to an hour. The TV says so once, with an **Allow new devices now** button. Devices already
  allowed in (iPhone, iPad or Mac) still connect as usual. This stops a script on the network from guessing codes.
- A newer code replaces the previous one in the pop-up message, instead of queueing behind it.

## 0.1 (2026-12-17)

First public source release.

- Screen mirroring with sound from iPhone, iPad and Mac, decoded with the TV's hardware video decoder.
- Always ready: starts at boot and waits in the background (about 7 MB of memory, no processor time).
- A 4-digit code on the TV for each new device; allowed devices are remembered. On by default.
- Settings on the app's screen: code on or off, forget allowed devices, let mirroring open by itself.
- Android 10 and newer: asks for "Display over other apps" so the player can open while another app is in use.
- 32-bit and 64-bit ARM; the 64-bit library is aligned for 16 KB memory pages.
- Back or Home on the remote stops mirroring; late video frames no longer reopen the player.
