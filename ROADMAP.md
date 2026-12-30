# Xanyme Roadmap — 1 Phase = 1 GitHub Release APK

## Shipped — Pre-Phase 1 (`64e9e1a` → `cc6be8a`)
- Extension compatibility & bidirectional OkHttp ↔ WebView `CookieManager` sync
- Unlock site fixes (`SESSION` clearance capture, localized/Turnstile/DDoS-Guard detection, HTTP/3 note)
- Change domain fixes (`hostMappings` + mirror-only rewrites, expanded pref scoring, `Clear cookies` + live readout)
- Player fixes (progressive audio MIME guard, `effectiveSubType` mislabeled hard-sub fix, distinct audio variants, deduplicated server rows, stream info pill, unsupported track External player handoff)
- Unified TV + mobile dark palette (`#050507` / `#101014` / `#14141A` / `#1B1B22` / `#A7A3B8`) + `SemanticColors` + `PlayerOverlayColors`
- Shared components (`XanymeStatusBanner`, `XanymeBadgePill`, `XanymeSectionHeader`)
- Theme Presets (`High Contrast`, `Cozy Rounded`), Home row reordering, Grid density picker, color-coded OP/ED seekbar ticks
- GitHub Actions release APK signing via repo keystore secrets

## Phase 1 — Smoother Player & Sharper UI *(Current — Ready for TV Testing)*
- **Player Settings server/quality scroll lag fix** (`remember(...)` memoization of `untriedPendingServers`, `ordered`, `groupCounts`, `serverCounts`, `qualityEntries`)
- **TV Home scroll smoothness** (memoized `distinctBy`, `artShape`, `glowColor`, decode bucket, `artUrls`)
- **TV Details scroll smoothness** (O(1) `downloadsByEp` map lookup instead of O(N×M) scan, `contentType`, memoized `aniZipAirDateText`)
- **TV `rowKeys` focus-restore sync** with custom `homeRowOrder`
- **Home hero readability** (deepened feathered dark bottom scrim behind title, meta, genre chips, and buttons)
- **Compact Details episode bar** (single-row `Ep #` / `Go` / `Search episodes` / `Find` layout)
- **TV consistency polish** (`TvDetailsEmptyState` radius unified to `du(12f)`, 2dp watch-progress bar under compact TV episode rows)
- **Glass performance tip** under Glass intensity on both mobile and TV
- **Audio Boost / Night mode quick pills** (`Off`, `+3 dB`, `+6 dB`, `+9 dB`) right in the Audio sheet (reusing existing `LoudnessEnhancer` / `boostMb`)
- **Quick Subtitle Sync pills** (`-0.5s`, `+0.5s`, `Reset`, live offset readout) right in the Subtitles sheet
- **Live Stats for Nerds HUD** toggleable overlay (resolution, codecs, FPS, bitrate, buffer ahead, dropped frames, decoder, host)

## Phase 2 — Download Engine v2 *(Dedicated Separate Update)*
- `DownloadState.PAUSED` + real HTTP `Range` / HLS segment checkpoint resume
- `pause(id)`, `resume(id)`, `pauseAll()`, `resumeAll()`, `cancel(id)` / `cancelAll()`, `retry(id)` / `retryFailed()`
- Queue reorder (`Move up` / `Move down` / `Download next`) + configurable concurrency (`1` / `2` / `3`)
- Live speed (`MB/s`), ETA, bytes downloaded/total, HLS segment count
- Foreground download service + notification with Pause / Resume / Cancel actions
- Wi-Fi only toggle (auto-pause on metered, auto-resume on Wi-Fi)
- Pre-download free-space check, storage cap warning, batch download by range (`Ep 1–12`), auto-download next episode, Delete watched / Delete all
- Grouped Downloads UI redesign (TV + mobile)

## Phase 3 — Instant Playback & Offline Tracking
- Next-episode stream prefetch (at ≥ 85% watched or ≤ 90 s remaining)
- Zero-permission SAF local video (`.mp4`/`.mkv`/`.webm`) & subtitle (`.srt`/`.ass`/`.vtt`) picker
- External subtitle search (e.g., OpenSubtitles)
- Offline-queued AniList / MAL writes (auto-flush on next sync/launch)
- Cache inspector & 1-tap clear (image, playback, metadata)
- Next-episode thumbnail preview card on autoplay countdown (TV + mobile)
- Mobile frame screenshot button + `XanymeSkeleton` shimmer placeholders

## Phase 4 — Profiles, Customization & Deep Polish
- Local watch profiles (up to 6, no cloud login; Kids profile locks `hideAdult`)
- Season-aware sequel continuation prompt on final episode
- Per-show server/audio/sub/codec pinning
- Per-tracker write toggles (AniList vs MAL independently)
- Optional `All-Time Popular` & `Top Rated` Home rows
- Mobile launcher icon quick shortcuts (Search / Downloads / Library)
- Custom font family & subtitle font picker, granular card badge toggles, card title language toggle (`English` / `Romaji` / `Native`), seekbar style picker, TV focus scale slider, expanded live Settings preview, carousel edge fade indicators

## Deferred Future Updates *(Not Scheduled Yet)*
- SIMKL / Trakt.tv / MDBList sync (OAuth PKCE & TV PIN)
- Jellyfin server source
- Opt-in ad/tracker domain blocker
- WebView-assisted / Cronet HTTP/3 (QUIC)-safe Cloudflare fallback (`anikku#375`)
- Cast to TV (DLNA / Chromecast)
- Shared `XanymeCard` & `XanymeSheet` deep refactor + sticky TV D-pad focus-return memory across tabs
