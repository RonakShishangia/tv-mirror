# Contributing to TV Mirror

Thanks for helping. TV Mirror is a small project with one maintainer, so small, focused changes are the
quickest to review and merge.

## Report a bug

Open a [bug report](https://github.com/RonakShishangia/tv-mirror/issues/new?template=bug_report.yml). Before
you do, check [What it doesn't do](README.md#what-it-doesnt-do) and the website's
[FAQ](https://ronakshishangia.github.io/tv-mirror/#faq): some limits come from AirPlay or UxPlay, not from a bug.

A **security problem** goes privately through the **Security** tab, never in a public issue: see
[SECURITY.md](SECURITY.md).

Logs and screenshots show your devices' names (such as "Alex's iPhone") and their IP addresses. Replace them
before you post.

## Suggest a feature

Open a [feature request](https://github.com/RonakShishangia/tv-mirror/issues/new?template=feature_request.yml)
and describe what you want to do and what stops you today. TV Mirror keeps a few promises that shape what fits:

- **Light on the TV.** It waits in the background on TVs with little memory, so it stays small and does nothing
  until a device connects.
- **No account, no cloud, no analytics.** Everything stays on the home network, except YouTube videos you send.
- **Few dependencies.** The app uses only Android's own APIs, UxPlay, OpenSSL, libplist and ALAC.

## Change the code

1. For anything bigger than a fix, open an issue first, so we can agree on the approach before you spend time.
2. Set up the build as [Build from source](README.md#build-from-source) explains.
3. Keep to the style around your change: Java for the app (no Kotlin, no new libraries without discussing it
   first), C for the native bridge, 4-space indents. `.editorconfig` sets the basics for most editors.
4. Changes to UxPlay or ALAC go in a patch in `patches/`, never in `third_party/` (git ignores it, and
   `scripts/fetch-sources.sh` rebuilds it). The README's development section explains each patch.
5. Run the tests: `./gradlew testDebugUnitTest lintDebug`, and `scripts/test-native.sh` if you changed native
   code or a patch. A bug fix should come with a test where one is practical.
6. If people will see or hear the change, try it on a TV or the Android TV emulator, and say in the pull request
   what you tried.
7. Add a line to `CHANGELOG.md` for anything people will notice, under a `## Unreleased` heading at the top.
8. Write commit messages as a short summary of what changed, like the ones in `git log`, for example
   `Fix re-pairing: let a pairing code take 3 tries`.

Never commit signing keys, `keystore.properties`, `local.properties`, built APKs or `third_party/`.
`.gitignore` covers these, but check `git status` before you commit.

### Licence

TV Mirror is licensed under the [GPL-3.0](LICENSE). By sending a pull request, you agree that your contribution
is licensed under it too, and that you have the right to contribute it.

## Make a release (maintainer)

1. Raise `versionCode` and `versionName` in `app/build.gradle`. In `CHANGELOG.md`, rename `## Unreleased` to
   `## <version> (<date>)`. Commit.
2. Tag that commit and push the tag:

   ```bash
   git tag -a v0.3 -m "TV Mirror 0.3"
   git push origin v0.3
   ```

3. Build, test and create a draft release. This needs the release key (README, "Release signing") and
   `JAVA_HOME` set to JDK 17:

   ```bash
   scripts/release.sh --draft
   ```

   It refuses to run if there are uncommitted changes or the tag isn't on the current commit, so the APKs always
   match the tagged source. It also checks every APK is signed with the release key, and takes the release notes
   from this version's `CHANGELOG.md` section.
4. On GitHub, check the draft: the notes, five APKs and `SHA256SUMS.txt`. Install the `armeabi-v7a` APK on a TV,
   mirror once, then **Publish release**.
5. Push `main`. The website's Download button always opens the latest release.

Keep the release key and its password backed up in two places. Android only installs an update signed with the
same key: without it, every user would have to uninstall TV Mirror and pair their devices again.
