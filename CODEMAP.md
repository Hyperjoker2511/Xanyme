# Xanyme code map

One page to find anything. Xanyme is an Android TV + phone anime app
(Kotlin, Jetpack Compose, Media3). It ships **zero built-in sources**:
episodes come from sources the user installs (repositories, a sources
pack, or a single-source file). AniList/MyAnimeList provide catalogue
and tracking; sources provide episodes and streams.

## Where things live

All app code is under `app/src/main/java/com/xanyme/app/`.

### Screens — `ui/screens/`
| File | Owns |
|---|---|
| `HomeScreen.kt` | Home hero, rows, browse/search entry |
| `DetailsScreen.kt` | Anime Details (poster left, story right, five tabs) — design protected, change carefully |
| `PlayerScreen.kt` | Player entry doors + `PlayerCore` playback engine wiring |
| `PlayerLogic.kt` | Pure player helpers, `VideoResolver`, `PlayerPrefs`, subtitle/audio typing, Quality rows |
| `PlayerPanels.kt` | Player settings panel, external-player dialogs, TV/phone chrome, episodes/sources panels |
| `SourcesScreen.kt` | Sources door + Manage Sources (tabs, repositories, add repo/from files) |
| `SourcesHelpers.kt` | Source language/repo names, Manage pills, pull-to-refresh |
| `SourcesRows.kt` | Installed source row + uninstall-everywhere cleanup |
| `SourceSettingsPanel.kt` | Per-source settings incl. Beta domain/mirror/clone page |
| `SourceDetailsScreen.kt` | Premium source-side Details |
| `SettingsScreen.kt` / `SettingsComponents.kt` / `SettingsTv.kt` | Phone Settings, shared rows/tracker doors, TV Settings hub |
| `SearchScreen.kt`, `LibraryScreen.kt`, `HistoryScreen.kt`, `DownloadsScreen.kt` | Search, library, history, downloads |
| `InstalledSourcesScreen.kt` | Installed-from-storage source list |

### Data and engine — `data/`
| File | Owns |
|---|---|
| `ExtensionLoader.kt` | Downloading/storing/loading Aniyomi-style extension APKs (DexClassLoader, private storage) |
| `LoadedExtensions.kt` | Registry of loaded copies, twin active-copy state |
| `TwinSwitch.kt` | Parking/restoring a source's own settings when the active twin changes |
| `SourceRateGate.kt` | HTTP 429 breaker + plain failure types (rate limit, Cloudflare challenge) |
| `ExtensionBridge.kt` | The one choke point every source call passes through (dispatcher, deadlines) |
| `Sources.kt` | Source identity, provenance labels, twin grouping |
| `CacheCare.kt` / `Diagnostics.kt` | Automatic daily cache clean (cache dirs only, never during playback, never library/history/downloads/logins/sources) + recent-only diagnosis retention (latest report always kept) |
| `SourceDomain.kt` | Beta domain profile: test/save mirror/set main/clone/remove/restore |
| `LearnedSite.kt` + `LearnedSource.kt` + `LearnedCapture.kt` + `LearnedSynthesis.kt` + `LearnedTiers.kt` + `LearnedPostShape.kt` | Add site (Beta): learned profile/parsers, interpreter, six-leg learner (legs independent, capture seed proposes, re-derivation proves); capture evidence store (entry/record counters, shapes with host lineage, server labels — observer must never touch the WebView off the UI thread); synthesis brain (seed ids, template ranking + skip evidence, POST-per-leg naming, anti-loop verdict, profile merge); per-leg tiers Native/Assisted/Portal/Terminal (assisted never plain Working, Tier-2 exact-episode assisted resolve tears WebView down before Media3); guarded POST shape recorder (exact-origin, pull-only at Done, no JS bridge, secrets refused, one fresh replay proves); 1.22.65 factory discipline: never-downgrade best-of merge + persisted seed identity (title/exact AniList id/poster/hosts/flags), cold replay gate (recipe-only, second binding, assisted ticks only on real play), assisted hosters always beside embeds with embed-failure fallthrough, AniList portal entries resolve assisted, empty address on fresh open |
| `AddSiteScreen.kt` | Add site page: paste, Learn, Unlock/Open/Repair/report, advanced domain |
| `CallLedger.kt` | Per-call evidence ring (hosts/status/UA/cookies, old-host annotation) armed only on browse/domain Test/self-test or failure; copyable report on empty/failed states |
| `SourcePackImport.kt` | Installing source packs and single-source files |
| `ExternalPlayer.kt`, `ExternalStreamProxy.kt` | External player handoff and stream proxying |
| `AniListApi.kt`, `MalApi.kt` | Tracker APIs and sync |
| Seanime files (`Seanime*.kt`) | Seanime JS source runtime (QuickJS), TypeScript stripper, posters |

### Extension host API — `eu/kanade/tachiyomi/…`, `keiyoushi/…`
The Aniyomi extensions-lib v17 host contract. Installed extensions link
against these classes and against pinned library versions (Kotlin
stdlib, coroutines, OkHttp, jsoup, Media3). **Do not upgrade those
libraries past the contract without a dedicated spike** — every source
can break at once. See `CONTRIBUTING.md`.

### Other
- `ui/components/` shared Compose pieces, `ui/tv/` TV focus helpers,
  `ui/theme/` colours and appearance.
- `MainActivity.kt` navigation doors and startup migrations.
- Tests: `app/src/test/` (pure JVM contract tests).

## Rules that protect users

1. **Playback first.** Previous fast, direct playback is the invariant.
   No change may make all sources slow or broken because of the app.
2. **No dead buttons.** Every row/button works or says plainly why not.
3. **Phone and TV both.** A fix covers both faces unless it is named
   for one. TV is D-pad only; focus order is part of the feature.
4. **Easy to understand and beautiful.** Labelled doors, big visible
   buttons, plain words, no clutter. Compact never means small.
5. **Honest states.** Never claim a source/domain/stream works when it
   was not proved. HTTP 429 is rate limiting, never "Unlock".
6. **No R8/minification, ARM only** (arm64-v8a + armeabi-v7a), minSdk 26.
7. **Zero built-in sources** in every build; never commit keystores,
   passwords, tokens, or private source APKs.

## Build

```sh
./gradlew assembleDebug
# Release builds need an explicit mode (zero built-ins either way):
./gradlew assembleRelease -Pxanyme.proofBuild=true
```

Requirements: JDK 17, Android SDK platform 36 / build-tools 36.1.0.
See `CONTRIBUTING.md` for the full developer guide.

Proof build 1.22.64 (code 118): assisted/portal browse seed+AniList first (no native walk/search guesses), user words (no Beta/testing/debug telling, Copy report collapsed), merged register, Home retry once, learn deadline + bounded client, Cancel truly stops + TV Back, episodes deadline/cache, learned play direct no wrong-source failover. Proof only, no release; stable 1.22.18 untouched.
