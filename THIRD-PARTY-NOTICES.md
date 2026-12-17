# Third-party notices

TV Mirror is licensed under the GNU General Public License v3.0 ([LICENSE](LICENSE)). It is built from the
projects below. Their sources are not kept in this repository: `scripts/fetch-sources.sh` downloads the exact
versions listed here into `third_party/`.

| Project | Version | Licence | Used for |
|---|---|---|---|
| [UxPlay](https://github.com/FDH2/UxPlay) `lib/` | commit `90adc43` (2026-12-15), modified by `patches/uxplay-*.patch` | GPL-3.0 | The screen-mirroring protocol, pairing and encryption |
| ↳ playfair (in UxPlay) | same | GPL-3.0 | The FairPlay handshake used by mirroring |
| ↳ RPiPlay / shairplay code (in UxPlay) | same | LGPL-2.1-or-later | The original receiver code UxPlay grew from |
| ↳ mdnsd, fairplay_v2 (in UxPlay) | same | LGPL-2.1-or-later | Announcing the TV on the network, FairPlay |
| ↳ llhttp (in UxPlay) | same | MIT | Parsing HTTP requests |
| [OpenSSL](https://www.openssl.org/) libcrypto | 3.5.10 | Apache-2.0 | Encryption |
| [libplist](https://github.com/libimobiledevice/libplist) | 2.8.1 | LGPL-2.1-or-later | Reading and writing Apple property lists |
| [Apple Lossless (ALAC)](https://github.com/macosforge/alac) `codec/` decoder | commit `c38887c` (2016), modified by `patches/alac-*.patch` | Apache-2.0 | Decoding music sent with AirPlay |

Each project's full licence text is in its source tree after `scripts/fetch-sources.sh` runs (for example
`third_party/uxplay/LICENSE`, `third_party/openssl-3.5.10/LICENSE.txt`, `third_party/libplist-2.8.1/COPYING.LESSER`,
`third_party/alac/LICENSE`). The APKs contain these projects as compiled code, and carry each licence text in
`assets/licenses/`.

The website in `docs/` uses [GSAP](https://gsap.com/) (loaded from jsDelivr, under GSAP's standard
no-charge licence) and a photo by Ales Krivec ("Passo Falzarego, Italy",
[Unsplash](https://unsplash.com/photos/OmelL9tVVno), CC0 1.0 / Unsplash License).
