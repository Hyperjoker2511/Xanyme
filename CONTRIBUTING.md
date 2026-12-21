# Contributing to Xanyme

Thank you for looking at Xanyme. This guide makes forking and
contributing easy: what you need, where things live, how to build and
test, and the rules a pull request must follow.

Start with [`CODEMAP.md`](CODEMAP.md) — one page that says where
playback, the resolver, sources, Details and Settings live.

## Requirements

- JDK 17
- Android SDK: platform 36, build-tools 36.1.0
- Android Studio (recent stable) or just the command line — the Gradle
  wrapper (8.11.1) is in the repo
- A phone or Android TV device/emulator running Android 8.0 (API 26)+.
  ARM only: arm64-v8a and armeabi-v7a. x86 is not supported.

## Build from source

```sh
git clone https://github.com/Hyperjoker2511/Xanyme.git
cd Xanyme
./gradlew assembleDebug
```

Release builds refuse to run without an explicit mode, so nobody ships
a build with built-in sources by accident (Xanyme ships zero built-in
sources in every build):

```sh
./gradlew assembleRelease -Pxanyme.proofBuild=true      # proof build
./gradlew assembleRelease -Pxanyme.publicRelease=true   # public build
```

No signing config is wired in the repo, so `assembleRelease`
produces an unsigned APK; sign it with your own keystore for
installing, or add your own local signing config (never commit it). Never commit a keystore,
password, token or private source APK — `.gitignore` and review will
stop it, and a leaked key means rotating the signing key.

## Project structure

- `app/src/main/java/com/xanyme/app/ui/screens/` — screens. Big screens
  are split by section: `PlayerScreen` (entry + core), `PlayerLogic`
  (resolver/prefs/track typing), `PlayerPanels` (settings/chrome);
  `SourcesScreen` + `SourcesHelpers` + `SourcesRows`;
  `SettingsScreen` + `SettingsComponents` + `SettingsTv`.
- `app/src/main/java/com/xanyme/app/data/` — engine: extension loading
  (`ExtensionLoader`, `LoadedExtensions`, `TwinSwitch`,
  `SourceRateGate`, `ExtensionBridge`), source identity/provenance
  (`Sources.kt`), Beta domain profiles (`SourceDomain.kt`), tracker
  APIs, external player, Seanime JS runtime.
- `app/src/main/java/eu/kanade/tachiyomi/…` and `keiyoushi/…` — the
  Aniyomi extensions-lib v17 host API that installed extensions link
  against. Treat it as a contract, not app code.
- `app/src/test/` — pure JVM contract tests.
- `CODEMAP.md` — the map. Update it in the same PR when you move code.

Every split file carries a header banner after its imports: what it
owns and what it must never break. Keep that habit for new files, and comment *why*,
not obvious lines.

## The extension contract (read before upgrading libraries)

Xanyme is a host for Aniyomi-style extensions. Extensions are compiled
against pinned versions of the Kotlin stdlib, coroutines, OkHttp,
jsoup and Media3, and link against the host API above. Upgrading those
libraries past the contract can break **all** sources at once.

- Do not bump Kotlin/Compose/Media3/coroutines/OkHttp/jsoup in a
  feature PR.
- A toolchain upgrade is its own PR, one step at a time, with proof
  that representative sources still catalogue, list episodes and play
  on phone and TV.
- No R8/minification (it crashed the app on launch in 1.18.0 through
  Injekt reflection) and no x86. Both are deliberate.

## Adding a feature

1. Open an issue first for anything user-visible, so the design (phone
   and TV) is agreed before code.
2. Find the owning section in `CODEMAP.md`; keep the change in that
   section. New logic that is pure goes with a contract test in
   `app/src/test/`.
3. Phone and TV both, unless the feature is named for one face. TV is
   D-pad only: every control must be reachable, focus order must be
   sane, and Back must return focus to the same place.
4. No dead buttons: every row/button works or shows a plain message.
   No silent failures, no swallowed errors presented as success.
5. Plain words in the UI. Easy to understand first, beautiful second,
   clutter never. Compact never means small.
6. Playback is protected: the selected source plays directly and fast;
   failover is bounded and named on screen; Quality shows every server
   and quality option the source states; subtitle/audio languages are
   honest (one row per language, hard/soft/dub clearly separated).

## Adding or fixing a source

Xanyme ships no sources. Users add repositories (Aniyomi-format
indexes), Seanime JS providers, or install source files from inside
the app. If you want to build your own source APK, it is a normal
Aniyomi-style extension: a manifest declaring
`tachiyomi.animeextension.class`, loaded by Xanyme from private
storage. A source must catalogue, list episodes **and play** before it
is shared — no browse-but-cannot-play sources. Check existing
repositories first so you do not rebuild a source that already exists.

## Testing and proof

```sh
./gradlew testDebugUnitTest
```

- Add/extend a contract test for pure logic you touch.
- Test on a real phone **and** a TV (or TV emulator with D-pad) for
  anything user-visible; say in the PR what you actually tested and
  what is unproven. Honest "unproven on TV" beats a false claim.
- Check previous behaviour still works: direct play speed, Quality
  options, external player return position, Details layout, Sources/
  Manage focus walks.
- Never hammer a source site while testing: few requests, stop on
  HTTP 429, respect rate limits.

## Pull requests

- One topic per PR; small and reviewable beats big and mixed.
- Behaviour-preserving refactors (moves, splits, comments) must not
  smuggle in behaviour changes — name any behaviour change separately.
- Update `CODEMAP.md` when files move; update this guide when the
  workflow changes.
- Describe: what changed, why, how you tested (phone/TV), and anything
  deferred or unproven.
- No secrets, keystores, private source APKs, or copied code from
  GPL/AGPL projects. Xanyme is MIT; ideas from other apps are welcome
  in your own code, their code is not.

## Reporting bugs

Use GitHub Issues or the Telegram group (see README). For a source
problem, include: app version, source name and where it came from
(repository/pack/file), anime and episode, server/quality chosen, and
what happened versus what you expected. A short screen recording with
visible taps helps a lot.

## Licence

MIT — see [`LICENSE`](LICENSE). Fork freely; keep the licence notice.
