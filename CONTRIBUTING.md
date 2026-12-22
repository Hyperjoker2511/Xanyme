# Contributing to Xanyme

Thanks for taking a look at Xanyme. This page covers what you need
to build it, where the code lives, how to run the tests, and what we
ask of a pull request.

Start with [`CODEMAP.md`](CODEMAP.md). It is one page that says where
playback, the resolver, sources, Details and Settings live.

## Requirements

- JDK 17
- Android SDK: platform 36, build-tools 36.1.0
- A recent stable Android Studio, or just the command line. The
  Gradle wrapper (8.11.1) is in the repo.
- A phone or Android TV device or emulator running Android 8.0
  (API 26) or newer. ARM only: arm64-v8a and armeabi-v7a. x86 is not
  supported.

## Build from source

```sh
git clone https://github.com/Hyperjoker2511/Xanyme.git
cd Xanyme
./gradlew assembleDebug
```

Release builds refuse to run unless you pick a mode explicitly.
That is there so nobody ships a build with built-in sources by
accident. Xanyme ships zero built-in sources in every build:

```sh
./gradlew assembleRelease -Pxanyme.proofBuild=true      # proof build
./gradlew assembleRelease -Pxanyme.publicRelease=true   # public build
```

There is no signing config in the repo, so `assembleRelease`
produces an unsigned APK. Sign it with your own keystore if you want
to install it, or add a local signing config of your own. Either
way, never commit it. The same goes for any keystore, password,
token or private source APK. `.gitignore` and review should stop
that from happening, and a leaked key means rotating the signing
key.

## Project structure

- `app/src/main/java/com/xanyme/app/ui/screens/` holds the screens.
  The big ones are split by section. The player is `PlayerScreen`
  (entry and core), `PlayerLogic` (resolver, prefs and track typing)
  and `PlayerPanels` (settings and chrome). Sources are
  `SourcesScreen`, `SourcesHelpers` and `SourcesRows`. Settings are
  `SettingsScreen`, `SettingsComponents` and `SettingsTv`.
- `app/src/main/java/com/xanyme/app/data/` is the engine. Extension
  loading lives in `ExtensionLoader`, `LoadedExtensions`,
  `TwinSwitch`, `SourceRateGate` and `ExtensionBridge`. Source
  identity and provenance are in `Sources.kt`, Beta domain profiles
  in `SourceDomain.kt`, and the tracker APIs, external player and
  Seanime JS runtime are here too.
- `app/src/main/java/eu/kanade/tachiyomi/…` and `keiyoushi/…` hold
  the Aniyomi extensions-lib v17 host API that installed extensions
  link against. Treat that as a contract, not app code.
- `app/src/test/` has pure JVM contract tests.
- `CODEMAP.md` is the map. If you move code, update it in the same PR.

Every split file has a header banner after its imports saying what
it owns and what it must never break. Please keep that habit for new
files. When you comment, explain why the code does something rather
than restating what a line obviously does.

## The extension contract (read before upgrading libraries)

Xanyme hosts Aniyomi-style extensions. Those extensions are compiled
against pinned versions of the Kotlin stdlib, coroutines, OkHttp,
jsoup and Media3, and they link against the host API above. If we
upgrade those libraries past the contract, **all** sources can break
at once.

- Do not bump Kotlin/Compose/Media3/coroutines/OkHttp/jsoup in a
  feature PR.
- A toolchain upgrade gets its own PR, one step at a time, with
  proof that representative sources still catalogue, list episodes
  and play on phone and TV.
- No R8/minification, because it crashed the app on launch in 1.18.0
  through Injekt reflection. No x86 either. Both are deliberate.

## Adding a feature

1. For anything users will see, open an issue first so we can agree
   on the design for phone and TV before you write code.
2. Find the section that owns it in `CODEMAP.md` and keep the change
   there. New pure logic gets a contract test in `app/src/test/`.
3. Phone and TV both, unless the feature is named for one face. TV
   is D-pad only, so every control has to be reachable, the focus
   order has to make sense, and Back has to return focus to the same
   place.
4. No dead buttons. Every row and button either works or shows a
   plain message explaining why not. Failures should not be silent,
   and a swallowed error should never be presented as success.
5. Use plain words in the UI. Easy to understand comes first,
   beautiful second, and clutter does not belong at all. Compact
   never means small.
6. Protect playback. The selected source plays directly and fast,
   failover is bounded and named on screen, Quality shows every
   server and quality option the source states, and subtitle and
   audio languages are honest: one row per language, with hard, soft
   and dub clearly separated.

## Adding or fixing a source

Xanyme ships no sources. Users add repositories (Aniyomi-format
indexes) or Seanime JS providers, or they install source files from
inside the app. If you want to build your own source APK, it is a
normal Aniyomi-style extension: a manifest declaring
`tachiyomi.animeextension.class`, which Xanyme loads from private
storage. Before a source is shared, it has to catalogue, list
episodes **and play**. A source you can browse but cannot play does
not count. Check the existing repositories first, so you do not
rebuild a source that already exists.

## Testing and proof

```sh
./gradlew testDebugUnitTest
```

- Add or extend a contract test for the pure logic you touch.
- Anything user-visible needs a test on a real phone **and** a TV,
  or a TV emulator with a D-pad. In the PR, say what you actually
  tested and what is unproven. Saying "unproven on TV" is fine.
  Claiming it works when you did not check is not.
- Check that previous behaviour still works: direct play speed,
  Quality options, the external player return position, the Details
  layout, and the Sources and Manage focus walks.
- Go easy on source sites while testing. Make few requests, stop on
  HTTP 429, and respect rate limits.

## Pull requests

- Keep each PR to one topic. Small PRs are much easier to review
  than big ones that mix several changes.
- If a refactor is meant to preserve behaviour (moves, splits,
  comments), do not slip a behaviour change into it. Name any
  behaviour change separately.
- Update `CODEMAP.md` when files move, and update this guide when
  the workflow changes.
- Say what changed, why, how you tested it (phone and TV), and
  anything you deferred or left unproven.
- No secrets, keystores, private source APKs, or copied code from
  GPL/AGPL projects. Xanyme is MIT. Ideas from other apps are
  welcome in your own code; their code is not.

## Reporting bugs

Use GitHub Issues or the Telegram group (see the README). For a
source problem, include the app version, the source name and where
it came from (repository, pack or file), the anime and episode, the
server and quality you chose, and what happened compared with what
you expected. A short screen recording with visible taps helps a
lot.

## Licence

MIT. See [`LICENSE`](LICENSE). Fork freely and keep the licence
notice.
