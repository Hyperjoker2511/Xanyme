# Xanyme Roadmap (Future Updates)

Items deferred from the current release (`1.23.10+`) so the shipped pass stays focused on playback reliability, unlock/domain fixes, core UI consistency, and the recommended customization bundle.

## Already Shipped in Current Pass
- Extension compatibility & bidirectional OkHttp ↔ WebView `CookieManager` sync (`OkHttp.kt`, `AniSource.kt`, `AndroidCookieJar.kt`, `NetworkHelper.kt`)
- Unlock site fixes (SESSION clearance cookie capture, visited-URL clearance check, Turnstile/DDoS-Guard/localized Cloudflare titles, `/cdn-cgi/l/chk_`, HTTP/3 QUIC timeout note)
- Change domain fixes (`hostMappings` + mirror-only rewrites, expanded domain pref scoring, `onPreferenceChangeListener`, cookie/UA clear on host switch, live cookie/clearance status)
- Player fixes & info (progressive audio MIME guard, `effectiveSubType` mislabeled hard-sub fix, audio variant preservation, deduplicated `DIDN'T ANSWER` / `NOT TRIED YET`, stream info pill, unsupported track notice + 1-tap External player handoff)
- Shared reusable UI components (`XanymeStatusBanner`, `XanymeBadgePill`, `XanymeSectionHeader`)
- Unified TV + mobile dark palette (`#050507` / `#101014` / `#14141A` / `#1B1B22` / `#A7A3B8`) + `SemanticColors` + dark-locked `PlayerOverlayColors`
- UI customization bundle (TV + mobile):
  - Extra Theme Presets (`High Contrast`, `Cozy Rounded`)
  - Home row reordering (`Move up` + `Reset Home row order`)
  - Grid density picker (`Auto` / `Compact` / `Normal` / `Large`)
  - Toggleable color-coded OP/ED seekbar markers (amber OP / blue ED)

## Saved for Future Updates — Features
1. **External subtitle search & local file picker** (OpenSubtitles + `.srt`/`.ass`/`.vtt` import)
2. **Audio boost / Night mode** (`LoudnessEnhancer` / dynamic range compression for quiet anime streams on phone and TV)
3. **WebView-assisted stream/HTTP fallback (Cronet / QUIC-safe)** for strict Cloudflare sites binding `cf_clearance` to HTTP/3 (QUIC)
4. **Live Stats for Nerds HUD** (bitrate, buffer health, dropped frames, HW/SW decoder, active server host)
5. **Quick subtitle sync offset pill** (`-0.5s` / `+0.5s` directly on the player overlay)
6. **Smart download queue** (auto-download next episode, Wi-Fi-only toggle, storage cap)
7. **Additional trackers** (SIMKL / Kitsu alongside AniList and MAL)
8. **Cast to TV (DLNA / Chromecast)** from phone to Android TV / smart TV
9. **Next-episode thumbnail preview card** on autoplay countdown (TV + mobile) & **frame screenshot** button (mobile)
10. **Per-show server/audio/sub/codec pinning** across episodes

## Saved for Future Updates — UI Customization & Components
1. **Custom font family + subtitle font picker** (app-wide + `Bold Sans` / `Anime Classic` / `Mono` captions)
2. **Granular card badge toggles** (individual `SUB/DUB`, `Filler`, `Airing day`, `Progress bar`)
3. **TV focus scale & animation speed slider** (`1.0×` / `1.04×` / `1.08×`)
4. **Player seekbar style picker** (thin line / chunky bar / glowing pill)
5. **Card title language preference** (`English` / `Romaji` / `Native`) consistently across all screens
6. **Expanded live Settings preview card** (reflecting roundness, badges, title language, focus style, and subtitle font)
7. **Additional shared components**: `XanymeCard`, `XanymeSheet` / `XanymeDialog`, `XanymeSkeleton`
8. **Horizontal carousel scroll-edge fade indicators** & **episode progress bars** across Details and Player Episodes drawer
9. **Consistent empty/error/loading retry cards** across every remaining screen
10. **Sticky TV D-pad focus-return memory** across tab switches and dialogs
