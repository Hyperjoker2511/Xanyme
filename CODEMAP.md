# Xanyme code map

This page should help you find anything in the code. Xanyme is an
anime app for Android TV and phone, written in Kotlin with Jetpack
Compose and Media3. It ships **zero built-in sources**. Episodes
come from sources the user installs, whether from repositories, a
sources pack, or a single-source file. AniList and MyAnimeList
provide the catalogue and tracking; sources provide episodes and
streams.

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
| `WebUnlockPanel.kt` | Unlock site / Unlock video server WebView (clearance, watch-session and view roads; true-pass gate) |

### Data and engine — `data/`
| File | Owns |
|---|---|
| `ExtensionLoader.kt` | Downloading/storing/loading Aniyomi-style extension APKs (DexClassLoader, private storage) |
| `LoadedExtensions.kt` | Registry of loaded copies, twin active-copy state |
| `TwinSwitch.kt` | Parking/restoring a source's own settings when the active twin changes |
| `SourceRateGate.kt` | HTTP 429 breaker + plain failure types (rate limit, Cloudflare challenge) |
| `ExtensionBridge.kt` | The one choke point every source call passes through (dispatcher, deadlines); walk scheduler + pending-server store + live pending rows for the loading screen |
| `StreamWalkPolicy.kt` | Pure server-walk policy: parallel lanes/caps, hedge, timeout/abandon rules, budgets (no Android, unit-tested) |
| `NetworkIsolation.kt` (extension host) | Pure network-isolation rules: API-subdomain, read-only catalog POST, cookie-drop, host-family clear |
| `Sources.kt` | Source identity, provenance labels, twin grouping |
| `CacheCare.kt` / `Diagnostics.kt` | Automatic daily cache clean (cache dirs only, never during playback, never library/history/downloads/logins/sources) + recent-only diagnosis retention (latest report always kept) |
| `SourceDomain.kt` | Beta domain profile: test/save mirror/set main/clone/remove/restore |
| `SourceWebUnlock.kt` + `UnlockGate.kt` + `UnlockReplay.kt` + `UnlockHostMarker.kt` | Unlock doors, exact-page true-pass replay, 429 never Unlock |
| `CallLedger.kt` | Per-call evidence ring (hosts/status/UA/cookies, old-host annotation) armed only on browse/domain Test/self-test or failure; copyable report on empty/failed states |
| `SourcePackImport.kt` | Installing source packs and single-source files |
| `ExternalPlayer.kt`, `ExternalStreamProxy.kt` | External player handoff and stream proxying |
| `PlaybackHeaderRouting.kt` | Borrowed-subtitle header routing: donor Referer/Origin/UA on subtitle files only, stream keeps its own stated headers |
| `AniListApi.kt`, `MalApi.kt` | Tracker APIs and sync |
| Seanime files (`Seanime*.kt`) | Seanime JS source runtime (QuickJS), TypeScript stripper, posters |

### Extension host API — `eu/kanade/tachiyomi/…`, `keiyoushi/…`
This is the Aniyomi extensions-lib v17 host contract. Installed
extensions link against these classes and against pinned library
versions: Kotlin stdlib, coroutines, OkHttp, jsoup and Media3. **Do
not upgrade those libraries past the contract without a dedicated
spike**, because every source can break at once. See
`CONTRIBUTING.md`.

### Other
- `ui/components/` holds shared Compose pieces, `ui/tv/` the TV
  focus helpers, and `ui/theme/` colours and appearance.
  `ui/theme/Motion.kt` is the one motion token system (Patch D):
  every transition reads it, nothing invents durations.
- `MainActivity.kt` has the navigation doors and startup migrations.
- Tests live in `app/src/test/` and are pure JVM contract tests.

## Rules that protect users

1. **Playback first.** Fast, direct playback, the way it worked
   before, is the thing we protect. No change should make all
   sources slow or broken because of the app.
2. **No dead buttons.** Every row and button works, or says plainly
   why it does not.
3. **Phone and TV both.** A fix covers both faces unless it is named
   for one. TV is D-pad only, so focus order is part of the feature.
4. **Easy to understand and beautiful.** Labelled doors, big visible
   buttons, plain words and no clutter. Compact never means small.
5. **Honest states.** Never claim a source, domain or stream works
   when it was not proved. HTTP 429 is rate limiting, never
   "Unlock".
6. **No R8/minification, ARM only** (arm64-v8a and armeabi-v7a),
   minSdk 26.
7. **Zero built-in sources** in every build. Never commit keystores,
   passwords, tokens, or private source APKs.

## Build

```sh
./gradlew assembleDebug
# Release builds need an explicit mode (zero built-ins either way):
./gradlew assembleRelease -Pxanyme.proofBuild=true
```

You need JDK 17 and Android SDK platform 36 with build-tools 36.1.0.
`CONTRIBUTING.md` has the full developer guide.

1.23.0 (code 129) adds the TV arrival-focus law (focus lands
shortly after a tab settles or the rail stays in the viewer's
control), Home hero auto-advance without nav/hero focus, a
spatial page transition instead of a straight line wipe, and
the update-available sheet with Download & Install. Playback,
Resume, subtitles and Quality roads are unchanged.

Proof build 1.22.68 (code 122) is the final-week update: clean
loading with no server names, playback optimisation, easier mobile
player taps and gestures, Black/Ambient/Poster player background,
Hard subtitle style low with a small controls lift, a working card
glow, and the full appearance/player customisation pages. In the
previous proof, 1.22.67 (code 121), borrowed-subtitle headers went
on subtitle files only, never on the stream (the Anistream
Nero/Yuki referer fix). In 1.22.66 (code 120),
the Add-site feature was removed, since extensions are the future
road. The domain changer (Test, Save mirror, Set main, Clone,
Restore) and Unlock site / Unlock video server stayed. Rows from
the removed feature are dropped on upgrade, while library, history
and downloads stay. All were proof builds only, with no release.
Stable 1.22.18 is untouched.
