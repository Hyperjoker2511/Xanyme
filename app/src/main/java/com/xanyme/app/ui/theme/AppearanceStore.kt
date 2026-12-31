package com.xanyme.app.ui.theme

import android.content.Context
import android.preference.PreferenceManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * Appearance + customization options. Snapshot state like
 * AccentStore, so a Settings pick applies live on both faces.
 * Every value has a named consumer (1.22.7 audit rule: a row
 * with no consumer is removed, never shipped fake):
 * amoled -> theme scheme + canvas tokens (Dark only, labelled);
 * cardScore/cardTitle/cardEpisodes/cardRoundnessDp -> PosterCard
 * + TvPosterCard + TvMediaPosterCell + source cards + Library
 * rows + CW cards (score/episodes only where data is known,
 * labelled); themeMode/darkActive -> MainActivity theme +
 * Theme/Pack/TvColors tokens; reduceAnimations -> TvMotion
 * (system OR toggle, both faces) + phone nav/press springs +
 * hero auto-advance off; heroChips -> both heroes;
 * glassIntensity -> NavGlass only (labelled); libraryView/
 * librarySort -> LibraryScreen both faces; subtitle* -> player
 * CaptionStyle + previews (hard subs unaffected, labelled);
 * subtitlePreset -> player caption preset (Patch D: Hard
 * default / Boxed / Shadow, colour stays the viewer's);
 * playerBackground -> player sides + loading backdrop
 * (Patch D: Black default / Ambient / Poster, both faces);
 * heroEnabled/homeRow* -> both Home faces AND the loader
 * (hidden rows are not fetched — Continue Watching's
 * per-card lookups run only while its row shows, the TV
 * hero's local fallback aside; hero keeps trending+airing);
 * cardGlow -> tvFloatFocus + PosterCard/source/CW/list shadows
 * (phone every poster card, TV the focused one, labelled —
 * rows that are not poster cards, e.g. History/Downloads,
 * do not glow); cardGlowRing -> the same cards' coloured
 * ring (Patch E, default off, works with or without the
 * glow shadow so the toggle alone is never a dead row);
 * glowRoom (glow or ring) -> the glow-conditional padding/
 * spacing on Home/Search/SourceBrowse/Browse/Library, so
 * the focused TV card's scale + shadow/ring is never
 * clipped by its row/grid viewport; dynamicPosterColor -> hero Play/eyebrow +
 * poster glow colour from AniList coverImage.color where
 * the card carries it (Home/Library-grid/Search-AniList/
 * Schedule/Details-related/CW; source cards and library
 * rows store no poster colour and keep the accent,
 * labelled); appSizePercent -> MainActivity's root
 * LocalDensity override (density scaled, fontScale pinned
 * to 1, so the SYSTEM text size — extra-large included —
 * never inflates the app; the in-app App size choice is
 * the only size lever, both faces, player included).
 * Patch F (final-week customization): lookPreset is
 * DERIVED from the six bundled rows (amoled/glass/glow/
 * ring/radius/cardStyle) — Clean is today's shipped
 * look exactly, so an update changes nobody's screen;
 * any bundle that matches no preset reads Custom.
 * cardStyle -> PosterCard/TvPosterCard/TvMediaPosterCell/
 * source cards (below / on poster / compact spacing,
 * text never shrinks); detailsBackground/detailsBlur ->
 * Details backdrop wash both faces (poster/layout
 * untouched); animationMode -> reduceAnimations derived
 * (Reduced/Off) + Off also kills focus/press scaling;
 * heroStyle -> heroEnabled derived + phone portrait
 * poster row (TV keeps Big/No hero — its hero focus
 * chain is not rebuilt for a style row, named deferred);
 * hideWatchedRecommendations -> Home + Details
 * recommendation lists; hideAdult -> AniList/MAL query
 * filters + recommendation filter (source browse is the
 * viewer's own sources, untouched, labelled);
 * episodeStyle -> Details episode rows both faces;
 * navStyle -> phone floating/solid bar (TV rail
 * untouched); materialYou -> AccentStore dynamic accent
 * (Android 12+, phone row only); tvFocusStyle -> TV
 * poster cards + tvFocus buttons (rows/pills keep their
 * proven ring); showEpisodes/Settings/SourceButton ->
 * optional player doors (essentials can never hide).
 * Deferred named, no fake rows: font family (TV/Android
 * 9 proof owed), home-row reorder (TV focus risk),
 * seek thumbnails (no source provides storyboards),
 * negative subtitle delay (player hands over no future
 * cues), JSON themes/custom colour editor/liquid
 * wallpaper (the plan's named deferred list).
 * Defaults/keys unchanged, so
 * switching back restores the previous screen.
 */
object AppearanceStore {
    const val KEY_AMOLED = "appearance_amoled"
    const val KEY_CARD_SCORE = "appearance_card_score"
    const val KEY_THEME_MODE = "appearance_theme_mode"
    const val KEY_REDUCE_ANIM = "appearance_reduce_animations"
    const val KEY_CARD_ROUNDNESS = "appearance_card_roundness_dp"
    const val KEY_CARD_TITLE = "appearance_card_title"
    const val KEY_CARD_EPISODES = "appearance_card_episodes"
    const val KEY_HERO_CHIPS = "appearance_hero_chips"
    const val KEY_GLASS = "appearance_glass_intensity"
    const val KEY_LIBRARY_VIEW = "appearance_library_view"
    // One-time L1 migration flag: poster grid becomes the
    // Library default for existing installs too (see init).
    const val KEY_LIBRARY_VIEW_GRID_DEFAULT_V1 =
        "appearance_library_view_grid_default_v1"
    const val LIBRARY_VIEW_GRID = "grid"
    const val LIBRARY_VIEW_LIST = "list"
    const val KEY_LIBRARY_SORT = "appearance_library_sort"
    const val KEY_SUB_COLOR = "appearance_subtitle_color"
    const val KEY_SUB_BG = "appearance_subtitle_bg"
    const val KEY_HERO = "appearance_home_hero"
    const val KEY_ROW_CONTINUE = "appearance_home_row_continue"
    const val KEY_ROW_TRENDING = "appearance_home_row_trending"
    const val KEY_ROW_AIRING = "appearance_home_row_airing"
    const val KEY_ROW_SEASON = "appearance_home_row_season"
    const val KEY_ROW_UPCOMING = "appearance_home_row_upcoming"
    const val KEY_ROW_RECOMMEND = "appearance_home_row_recommendations"
    const val KEY_ROW_GENRE = "appearance_home_row_genre"
    const val KEY_CARD_GLOW = "appearance_card_glow"
    const val KEY_CARD_GLOW_RING = "appearance_card_glow_ring"
    const val KEY_DYNAMIC_POSTER = "appearance_dynamic_poster_color"
    const val KEY_SUB_EDGE = "appearance_subtitle_edge"
    const val KEY_SUB_PRESET = "appearance_subtitle_preset"
    const val KEY_PLAYER_BACKGROUND = "appearance_player_background"

    /** Subtitle presets (Patch D): 0 Hard (default) /
     *  1 Boxed / 2 Shadow. Hard = bold, black outline,
     *  no box; Boxed = bold on a dark box, no outline;
     *  Shadow = bold, drop shadow, no box. The chosen
     *  subtitle colour rides every preset unchanged. */
    const val SUBTITLE_PRESET_HARD = 0
    const val SUBTITLE_PRESET_BOXED = 1
    const val SUBTITLE_PRESET_SHADOW = 2
    val SUBTITLE_PRESET_LABELS = listOf("Hard", "Boxed", "Shadow")

    /** Player background (Patch D): 0 Black (default) /
     *  1 Ambient (static poster colour wash, darkened) /
     *  2 Poster (poster art, darkened). Applies to the
     *  playing sides and the loading screen together;
     *  no poster art falls back to black in every mode. */
    const val PLAYER_BG_BLACK = 0
    const val PLAYER_BG_AMBIENT = 1
    const val PLAYER_BG_POSTER = 2
    val PLAYER_BG_LABELS = listOf("Black", "Ambient", "Poster")

    /** Look presets (Patch F1): one tap sets amoled +
     *  glass + glow + ring + radius + card style together.
     *  Clean is the shipped look exactly (defaults), so
     *  nobody's app changes under them on update. The
     *  preset row is derived: a bundle matching none of
     *  these reads Custom (see [lookPreset]). */
    const val LOOK_CLEAN = 0
    const val LOOK_PREMIUM_GLASS = 1
    const val LOOK_AMOLED_PURE = 2
    const val LOOK_CUSTOM = 3
    const val LOOK_HIGH_CONTRAST_TV = 4
    const val LOOK_COZY_ROUNDED = 5
    val LOOK_LABELS = listOf(
        "Clean", "Premium Glass", "AMOLED Pure", "Custom",
        "High Contrast", "Cozy Rounded"
    )

    /** Card style (Patch F1): 0 title below (shipped) /
     *  1 title on poster / 2 compact rows (tighter title
     *  spacing, text size never shrinks). */
    const val CARD_STYLE_BELOW = 0
    const val CARD_STYLE_ON_POSTER = 1
    const val CARD_STYLE_COMPACT = 2
    val CARD_STYLE_LABELS = listOf(
        "Title below", "Title on poster", "Compact rows"
    )

    /** Details background (Patch F1): 0 blurred poster
     *  (shipped) / 1 poster colour fade / 2 plain.
     *  Background only — poster size/layout protected. */
    const val DETAILS_BG_BLURRED = 0
    const val DETAILS_BG_COLOUR = 1
    const val DETAILS_BG_PLAIN = 2
    val DETAILS_BG_LABELS = listOf(
        "Blurred poster", "Poster colour fade", "Plain"
    )

    /** Details blur (Patch F1, Blurred poster only):
     *  0 soft / 1 strong (shipped tiny decode) / 2 off. */
    const val DETAILS_BLUR_SOFT = 0
    const val DETAILS_BLUR_STRONG = 1
    const val DETAILS_BLUR_OFF = 2
    val DETAILS_BLUR_LABELS = listOf("Soft", "Strong", "Off")

    /** Animations (Patch F1): 0 on (shipped springs) /
     *  1 reduced (springs snap, hero stands still) /
     *  2 off (reduced + no focus/press scaling at all). */
    const val ANIMATIONS_ON = 0
    const val ANIMATIONS_REDUCED = 1
    const val ANIMATIONS_OFF = 2
    const val ANIMATIONS_AUTO = 3
    val ANIMATION_LABELS = listOf("On", "Reduced", "Off", "Auto")
    val ANIMATION_OPTIONS = listOf(
        ANIMATIONS_AUTO.toString() to "Auto",
        ANIMATIONS_ON.toString() to "On",
        ANIMATIONS_REDUCED.toString() to "Reduced",
        ANIMATIONS_OFF.toString() to "Off"
    )
    fun animationLabel(mode: Int): String =
        ANIMATION_LABELS.getOrElse(mode) { "Auto" }

    /** Home hero (Patch F2): 0 big card (shipped) /
     *  1 portrait posters (phone) / 2 no hero. */
    const val HERO_BIG = 0
    const val HERO_PORTRAIT = 1
    const val HERO_NONE = 2
    val HERO_LABELS = listOf(
        "Big card", "Portrait posters", "No hero"
    )

    /** Episode style (Patch F2): 0 cards (shipped) /
     *  1 compact list (no thumbnail/synopsis, same
     *  focus stops and doors). */
    const val EPISODE_CARDS = 0
    const val EPISODE_COMPACT = 1
    val EPISODE_LABELS = listOf("Cards", "Compact list")

    /** Phone nav (Patch F4): 0 floating glass (shipped
     *  shape B) / 1 solid bar. Six doors unchanged. */
    const val NAV_FLOATING = 0
    const val NAV_SOLID = 1
    val NAV_LABELS = listOf("Floating glass", "Solid bar")

    /** TV focus (Patch F5): 0 border + glow / 1 border
     *  only / 2 scale up. Poster cards + tvFocus buttons;
     *  rows and pills keep their proven ring. */
    const val TV_FOCUS_BORDER_GLOW = 0
    const val TV_FOCUS_BORDER_ONLY = 1
    const val TV_FOCUS_SCALE_UP = 2
    val TV_FOCUS_LABELS = listOf(
        "Border + glow", "Border only", "Scale up"
    )
    const val KEY_CARD_STYLE = "appearance_card_style"
    const val KEY_DETAILS_BACKGROUND = "appearance_details_background"
    const val KEY_DETAILS_BLUR = "appearance_details_blur"
    const val KEY_ANIMATION_MODE = "appearance_animation_mode"
    const val KEY_HERO_STYLE = "appearance_hero_style"
    const val KEY_HIDE_WATCHED_RECS = "appearance_hide_watched_recommendations"
    const val KEY_HIDE_ADULT = "appearance_hide_adult"
    const val KEY_EPISODE_STYLE = "appearance_episode_style"
    const val KEY_NAV_STYLE = "appearance_nav_style"
    const val KEY_MATERIAL_YOU = "appearance_material_you"
    const val KEY_TV_FOCUS_STYLE = "appearance_tv_focus_style"
    const val KEY_SHOW_EPISODES_BUTTON = "appearance_show_episodes_button"
    const val KEY_SHOW_SETTINGS_BUTTON = "appearance_show_settings_button"
    const val KEY_SHOW_SOURCE_BUTTON = "appearance_show_source_button"
    const val KEY_CONTROLS_AUTOHIDE = "appearance_controls_autohide_sec"
    const val KEY_APP_SIZE = "appearance_app_size_percent"
    const val KEY_HERO_AUTO_ADVANCE = "appearance_hero_auto_advance"
    const val KEY_PLAYER_CONTROLS_SIZE = "appearance_player_controls_size"
    const val KEY_NAV_LABEL_MODE = "appearance_nav_label_mode"
    const val KEY_GRID_DENSITY = "appearance_grid_density"
    const val KEY_HOME_ROW_ORDER = "appearance_home_row_order"
    const val KEY_SEEKBAR_MARKERS = "appearance_seekbar_markers"

    /** Grid density (both faces): Auto (shipped sizing),
     *  Compact (more posters per row), Normal (balanced),
     *  or Large (bigger posters per row). */
    const val GRID_AUTO = 0
    const val GRID_COMPACT = 1
    const val GRID_NORMAL = 2
    const val GRID_LARGE = 3
    val GRID_DENSITY_LABELS = listOf("Auto", "Compact", "Normal", "Large")
    val GRID_DENSITY_OPTIONS = listOf(
        GRID_AUTO.toString() to "Auto",
        GRID_COMPACT.toString() to "Compact",
        GRID_NORMAL.toString() to "Normal",
        GRID_LARGE.toString() to "Large"
    )
    fun gridDensityLabel(mode: Int): String =
        GRID_DENSITY_LABELS.getOrElse(mode) { "Auto" }

    /** Reorderable Home rows (keys match HomeLoads / HomeScreen). */
    val DEFAULT_HOME_ROW_ORDER = listOf(
        "airingToday", "trending", "airing", "season", "recommend", "upcoming"
    )
    fun homeRowLabel(key: String): String = when (key) {
        "airingToday" -> "Airing today"
        "trending" -> "Trending"
        "airing" -> "Top Airing"
        "season" -> "Popular This Season"
        "recommend" -> "Recommended"
        "upcoming" -> "Upcoming"
        else -> key
    }

    /** Player-controls size (Aperture adapt): Small /
     *  Normal / Zoomed; -1 = unset (Normal, shipped
     *  size protected). A manual pick always wins. */
    const val CONTROLS_SMALL = 0
    const val CONTROLS_NORMAL = 1
    const val CONTROLS_ZOOMED = 2
    val CONTROLS_SIZE_LABELS = listOf("Small", "Normal", "Zoomed")
    /** Nav labels (phone): selected door only (shipped)
     *  or every door labelled. */
    const val NAV_LABEL_SELECTED = 0
    const val NAV_LABEL_ALWAYS = 1
    val NAV_LABEL_MODE_LABELS = listOf("Selected only", "Always")

    /** App size choices (percent of normal), both faces. */
    val APP_SIZE_OPTIONS = listOf(90, 100, 115, 130)

    var amoled by mutableStateOf(false)
        private set
    var cardScore by mutableStateOf(true)
        private set
    /** "dark" (shipped default) / "light" / "system". */
    var themeMode by mutableStateOf("dark")
        private set
    /**
     * Effective dark; every colour token reads it.
     *
     * 1.22.15 (row 124): this is NEVER written during
     * composition. It used to be — MainActivity assigned it
     * inside setContent while Pack/Theme/TvColors getters
     * read it in other scopes, so one frame could mix
     * dark-scheme text on a light background (the owner's
     * faint near-white titles on a white page). It is now
     * resolved only at points outside composition: [init]
     * and [resolveDarkActive] before setContent,
     * [setThemeMode] in the Settings click handler, and
     * [noteSystemDark] from a SideEffect. Writes are
     * change-guarded so a same-value resolve never
     * recomposes the app.
     */
    var darkActive by mutableStateOf(true)
        private set

    /** Last system dark fact MainActivity reported. */
    private var systemDark: Boolean = true

    /**
     * Resolve the effective dark state from [themeMode] and
     * the system's current state. Call before setContent
     * (first frame already consistent) — never in
     * composition.
     */
    fun resolveDarkActive(systemIsDark: Boolean) {
        systemDark = systemIsDark
        val resolved = when (themeMode) {
            "light" -> false
            "system" -> systemIsDark
            else -> true
        }
        if (darkActive != resolved) darkActive = resolved
    }

    /**
     * The system dark fact changed under a running
     * composition (SideEffect only): re-resolve, which is a
     * no-op unless the mode is "system" and the value
     * actually flipped.
     */
    fun noteSystemDark(systemIsDark: Boolean) {
        if (systemDark == systemIsDark && themeMode != "system") return
        resolveDarkActive(systemIsDark)
    }
    /** Animations mode (Patch F1); see ANIMATION_*. */
    var animationMode by mutableStateOf(ANIMATIONS_AUTO)
        private set

    /** Reduced or Off — every pre-F consumer reads this
     *  exactly as it read the old toggle. */
    val reduceAnimations: Boolean
        get() = animationMode == ANIMATIONS_REDUCED || animationMode == ANIMATIONS_OFF || (animationMode == ANIMATIONS_AUTO && DeviceTier.weak)

    /** Off only: no focus/press scaling anywhere. */
    val animationsOff: Boolean
        get() = animationMode == ANIMATIONS_OFF
    /** Poster-card corner radius: 8 / 18 (shipped) / 28 dp. */
    var cardRoundnessDp by mutableStateOf(18)
        private set
    var cardTitle by mutableStateOf(true)
        private set
    var cardEpisodes by mutableStateOf(true)
        private set
    var heroChips by mutableStateOf(true)
        private set
    /** 0 soft / 1 standard (shipped) / 2 strong glass. */
    var glassIntensity by mutableStateOf(1)
        private set
    /** "grid" (default, both faces) / "list" (explicit pick
     *  only) / "" = Default, which is the poster grid.
     *  Pre-init state is grid too, so no frame can paint
     *  the old phone list before init runs. */
    var libraryView by mutableStateOf(LIBRARY_VIEW_GRID)
        private set
    /** The one Library-layout decision both faces read:
     *  poster grid unless the viewer explicitly picked
     *  List. "" (Default) and any unknown value are grid,
     *  matching the TV face's long-standing rule — the
     *  phone face used to invert this (`== "grid"`), so
     *  every default/existing phone install saw the list
     *  (the L1 grid only appeared after a manual Grid
     *  pick in Settings). */
    val libraryGrid: Boolean
        get() = libraryView != LIBRARY_VIEW_LIST

    /** "recent" (shipped) / "az" / "score". */
    var librarySort by mutableStateOf("recent")
        private set
    var subtitleColorName by mutableStateOf("White")
        private set
    /** Legacy caption backing (pre-Patch-D): 0 none /
     *  1 soft / 2 strong. Kept only so a deliberate old
     *  pick can migrate to its nearest preset and a
     *  preset pick can mirror back for a downgrade;
     *  no row writes it directly any more. */
    var subtitleBg by mutableStateOf(1)
        private set
    /** Subtitle preset (Patch D): Hard default. */
    var subtitlePreset by mutableStateOf(SUBTITLE_PRESET_HARD)
        private set
    /** Player background (Patch D): Black default. */
    var playerBackground by mutableStateOf(PLAYER_BG_BLACK)
        private set
    /** Home hero style (Patch F2); see HERO_*. */
    var heroStyle by mutableStateOf(HERO_BIG)
        private set

    /** Hero on/off for every pre-F consumer (loader,
     *  TV hero chain): Big and Portrait both count. */
    val heroEnabled: Boolean
        get() = heroStyle != HERO_NONE
    var homeRowContinue by mutableStateOf(true)
        private set
    var homeRowTrending by mutableStateOf(true)
        private set
    var homeRowAiring by mutableStateOf(true)
        private set
    var homeRowSeason by mutableStateOf(true)
        private set
    var homeRowUpcoming by mutableStateOf(true)
        private set
    var homeRowRecommendations by mutableStateOf(true)
        private set
    /** All genre rows together (Action leads them on TV). */
    var homeRowGenre by mutableStateOf(true)
        private set
    /** Accent/poster glow shadow on cards (default off = shipped). */
    var cardGlow by mutableStateOf(false)
        private set
    /** Coloured ring on poster cards (Patch E, default off).
     *  Independent of [cardGlow]: ring alone still rings. */
    var cardGlowRing by mutableStateOf(false)
        private set

    /** Whether card surfaces reserve glow room (Patch E):
     *  the shadow needs it, and on TV the ring's focused
     *  scale needs the same headroom. Both off = the
     *  shipped layout pixel-identical. */
    val glowRoom: Boolean get() = cardGlowRing || (cardGlow && !DeviceTier.weak)
    /** Hero accent from the poster's AniList colour (default off). */
    var dynamicPosterColor by mutableStateOf(false)
        private set
    /** Legacy subtitle edge: 0 outline / 1 none / 2 shadow
     *  (migration + downgrade mirror only, as subtitleBg). */
    var subtitleEdge by mutableStateOf(0)
        private set
    /** Player controls auto-hide seconds: 3 / 5 (shipped) / 8. */
    var controlsAutoHideSec by mutableStateOf(5)
        private set
    /**
     * App size: 90 smaller / 100 normal (default) / 115
     * large / 130 extra large. This REPLACES the system
     * text size inside Xanyme (owner, 2026-12-18: system
     * extra-large text made the whole app big) — the root
     * density override in MainActivity pins fontScale to
     * 1 and scales density by [appScale], so dp and sp
     * grow together exactly once and only when the viewer
     * picks it here.
     */
    var appSizePercent by mutableStateOf(100)
        private set

    /** Card style (Patch F1); see CARD_STYLE_*. */
    var cardStyle by mutableStateOf(CARD_STYLE_BELOW)
        private set
    /** Details background (Patch F1); see DETAILS_BG_*. */
    var detailsBackground by mutableStateOf(DETAILS_BG_BLURRED)
        private set
    /** Details blur (Patch F1); Strong = shipped look. */
    var detailsBlur by mutableStateOf(DETAILS_BLUR_STRONG)
        private set
    /** Hide watched/completed from recommendations
     *  (Patch F2, on by default — plan-locked). */
    var hideWatchedRecommendations by mutableStateOf(true)
        private set
    /** Hide adult titles in AniList/MAL lists + search
     *  (Patch F2, on by default — the shipped rule). */
    var hideAdult by mutableStateOf(true)
        private set
    /** Episode style (Patch F2); see EPISODE_*. */
    var episodeStyle by mutableStateOf(EPISODE_CARDS)
        private set
    /** Phone nav style (Patch F4); see NAV_*. */
    var navStyle by mutableStateOf(NAV_FLOATING)
        private set
    /** Material You dynamic accent (Patch F4, Android
     *  12+; off by default, phone row only). */
    var materialYou by mutableStateOf(false)
        private set
    /** TV focus style (Patch F5); see TV_FOCUS_*. */
    var tvFocusStyle by mutableStateOf(TV_FOCUS_BORDER_GLOW)
        private set
    /** Optional player doors (Patch F3 checklist).
     *  Essentials (Lock/Speed/Fit/Prev/Next/Audio/
     *  Subtitles/Quality/External/PiP) have no flag and
     *  can never be hidden. */
    var showEpisodesButton by mutableStateOf(true)
        private set
    var showSettingsButton by mutableStateOf(true)
        private set
    var showSourceButton by mutableStateOf(true)
        private set
    /** Hero auto-advance on/off (Aperture customization
     *  gap); motion mode still gates the interval. */
    var heroAutoAdvance by mutableStateOf(true)
        private set
    var playerControlsSize by mutableStateOf(-1)
        private set
    var navLabelMode by mutableStateOf(NAV_LABEL_SELECTED)
        private set
    var gridDensity by mutableStateOf(GRID_AUTO)
        private set
    var homeRowOrder by mutableStateOf<List<String>>(emptyList())
        private set
    val effectiveHomeRowOrder: List<String>
        get() = if (homeRowOrder.isEmpty()) DEFAULT_HOME_ROW_ORDER else homeRowOrder
    var seekbarMarkers by mutableStateOf(true)
        private set

    /** Sorts any Home row list by the user's [homeRowOrder] while
     *  leaving the shipped face-native order untouched when the
     *  viewer has not reordered anything yet. */
    fun <T> orderHomeRows(rows: List<T>, keyOf: (T) -> String): List<T> {
        if (homeRowOrder.isEmpty()) return rows
        val rank = homeRowOrder.withIndex().associate { (idx, key) -> key to idx }
        return rows.withIndex().sortedWith(
            compareBy<IndexedValue<T>> { rank[keyOf(it.value)] ?: Int.MAX_VALUE }
                .thenBy { it.index }
        ).map { it.value }
    }

    fun effectiveControlsSize(isTv: Boolean): Int =
        if (playerControlsSize in 0..2) {
            playerControlsSize
        } else {
            // Unset = Normal both faces: the shipped
            // player size is protected until the viewer
            // picks Small/Zoomed (manual wins).
            CONTROLS_NORMAL
        }

    /** Controls scale for the player chrome. */
    fun controlsScale(isTv: Boolean): Float =
        when (effectiveControlsSize(isTv)) {
            CONTROLS_SMALL -> 0.85f
            CONTROLS_ZOOMED -> 1.18f
            else -> 1f
        }

    /**
     * The look preset the current bundle matches, or
     * [LOOK_CUSTOM]. Derived, never stored: changing any
     * bundled row after picking a preset reads Custom,
     * and hand-setting every row back to a preset's
     * values reads as that preset again.
     */
    val lookPreset: Int
        get() = lookPresetFor(
            amoled = amoled,
            glassIntensity = glassIntensity,
            cardGlow = cardGlow,
            cardGlowRing = cardGlowRing,
            cardRoundnessDp = cardRoundnessDp,
            cardStyle = cardStyle
        )

    /** [appSizePercent] as the root density multiplier. */
    val appScale: Float get() = appSizePercent / 100f

    fun appSizeLabel(percent: Int = appSizePercent): String =
        when (percent) {
            90 -> "Smaller"
            115 -> "Large"
            130 -> "Extra large"
            else -> "Normal"
        }

    /**
     * Whether a Home row key shows. Keys are the loaders' own
     * ("cw", "trending", "airing", "season", "upcoming",
     * "recommend", "genre:<name>"); unknown keys show, so a new
     * row can never be silently hidden by an old toggle set.
     */
    fun homeRowVisible(key: String): Boolean = when {
        key == "cw" -> homeRowContinue
        key == "trending" -> homeRowTrending
        key == "airing" || key == "airingToday" -> homeRowAiring
        key == "season" -> homeRowSeason
        key == "upcoming" -> homeRowUpcoming
        key == "recommend" -> homeRowRecommendations
        key.startsWith("genre:") -> homeRowGenre
        else -> true
    }

    val subtitleColorOptions: List<Pair<String, Color>> = listOf(
        "White" to Color.White,
        "Yellow" to Color(0xFFFFE14D),
        "Cyan" to Color(0xFF5BE3FF),
        "Green" to Color(0xFF7DFF8A),
        "Pink" to Color(0xFFFF9AD5)
    )

    fun subtitleColor(): Color =
        subtitleColorOptions.firstOrNull { it.first == subtitleColorName }?.second
            ?: Color.White

    /** Caption box alpha for a preset — the ONE value the
     *  real cue and every preview both read, so the
     *  preview can never promise a box the cue does not
     *  wear (Patch D). Boxed is the Netflix-style 70%
     *  black box; Hard and Shadow wear no box at all. */
    fun subtitlePresetBgAlpha(
        preset: Int = subtitlePreset
    ): Int = when (preset) {
        SUBTITLE_PRESET_BOXED -> 179
        else -> 0
    }

    @Suppress("DEPRECATION")
    private fun prefs(context: Context) =
        PreferenceManager.getDefaultSharedPreferences(context)

    fun init(context: Context) {
        val p = prefs(context)
        amoled = p.getBoolean(KEY_AMOLED, false)
        cardScore = p.getBoolean(KEY_CARD_SCORE, true)
        themeMode = p.getString(KEY_THEME_MODE, "dark")
            ?.takeIf { it in listOf("dark", "light", "system") } ?: "dark"
        // Resolve what init can know (light/dark) right
        // here, before any composition; MainActivity
        // re-resolves with the real system fact before
        // setContent, covering "system" (1.22.15, row 124).
        resolveDarkActive(systemDark)
        // Animations mode (Patch F1): a stored mode wins;
        // without one the old Reduce toggle seeds Reduced,
        // so an existing pick survives the update exactly.
        animationMode = if (p.contains(KEY_ANIMATION_MODE)) {
            p.getInt(KEY_ANIMATION_MODE, ANIMATIONS_AUTO).coerceIn(0, 3)
        } else if (p.getBoolean(KEY_REDUCE_ANIM, false)) {
            ANIMATIONS_REDUCED
        } else {
            // New default: Auto lowers itself on weak
            // devices, full motion on strong ones.
            ANIMATIONS_AUTO
        }
        cardRoundnessDp = p.getInt(KEY_CARD_ROUNDNESS, 18)
            .takeIf { it in listOf(8, 18, 28) } ?: 18
        cardTitle = p.getBoolean(KEY_CARD_TITLE, true)
        cardEpisodes = p.getBoolean(KEY_CARD_EPISODES, true)
        heroChips = p.getBoolean(KEY_HERO_CHIPS, true)
        glassIntensity = p.getInt(KEY_GLASS, 1).coerceIn(0, 2)
        // L1 grid-default migration, once: the poster grid
        // is the Library default on BOTH faces, existing
        // installs included. Before this, "" meant phone
        // list / TV grid, so existing phone users never
        // saw the claimed L1 grid. The first init under
        // this build writes "grid" + the flag together,
        // whatever was stored before (unset, "", or even
        // a stored "list" from the old default era); after
        // that, an explicit List pick in Settings is
        // stored with the flag already set and sticks
        // across restarts exactly as picked.
        val gridDefaultApplied =
            p.getBoolean(KEY_LIBRARY_VIEW_GRID_DEFAULT_V1, false)
        libraryView = migrateLibraryView(
            stored = p.getString(KEY_LIBRARY_VIEW, null),
            gridDefaultApplied = gridDefaultApplied
        )
        if (!gridDefaultApplied) {
            p.edit()
                .putString(KEY_LIBRARY_VIEW, libraryView)
                .putBoolean(KEY_LIBRARY_VIEW_GRID_DEFAULT_V1, true)
                .apply()
        }
        librarySort = p.getString(KEY_LIBRARY_SORT, "recent")
            ?.takeIf { it in listOf("recent", "az", "score") } ?: "recent"
        subtitleColorName = p.getString(KEY_SUB_COLOR, "White")
            ?.takeIf { name -> subtitleColorOptions.any { it.first == name } }
            ?: "White"
        subtitleBg = p.getInt(KEY_SUB_BG, 1).coerceIn(0, 2)
        // Patch D preset migration, once: a stored preset
        // wins as-is. Without one, a deliberate old
        // background/outline pick (either legacy key
        // present) migrates to its nearest preset; a
        // viewer who never touched either (fresh install
        // included) gets Hard. The migrated preset is
        // written back so the choice is stable, and the
        // legacy keys are left untouched, so rolling back
        // to the old build restores the old look exactly.
        // Colour is never read or written here — it stays.
        subtitlePreset = if (p.contains(KEY_SUB_PRESET)) {
            p.getInt(KEY_SUB_PRESET, SUBTITLE_PRESET_HARD)
                .coerceIn(0, 2)
        } else {
            migrateSubtitlePreset(
                bgPresent = p.contains(KEY_SUB_BG),
                bg = subtitleBg,
                edgePresent = p.contains(KEY_SUB_EDGE),
                edge = p.getInt(KEY_SUB_EDGE, 0).coerceIn(0, 2)
            ).also { migrated ->
                p.edit().putInt(KEY_SUB_PRESET, migrated).apply()
            }
        }
        playerBackground = p.getInt(
            KEY_PLAYER_BACKGROUND, PLAYER_BG_BLACK
        ).coerceIn(0, 2)
        // Hero style (Patch F2): a stored style wins;
        // without one the old hero toggle seeds Big/No
        // hero, preserving the shipped choice on update.
        heroStyle = if (p.contains(KEY_HERO_STYLE)) {
            p.getInt(KEY_HERO_STYLE, HERO_BIG).coerceIn(0, 2)
        } else if (p.getBoolean(KEY_HERO, true)) {
            HERO_BIG
        } else {
            HERO_NONE
        }
        homeRowContinue = p.getBoolean(KEY_ROW_CONTINUE, true)
        homeRowTrending = p.getBoolean(KEY_ROW_TRENDING, true)
        homeRowAiring = p.getBoolean(KEY_ROW_AIRING, true)
        homeRowSeason = p.getBoolean(KEY_ROW_SEASON, true)
        homeRowUpcoming = p.getBoolean(KEY_ROW_UPCOMING, true)
        homeRowRecommendations = p.getBoolean(KEY_ROW_RECOMMEND, true)
        homeRowGenre = p.getBoolean(KEY_ROW_GENRE, true)
        cardGlow = p.getBoolean(KEY_CARD_GLOW, false)
        cardGlowRing = p.getBoolean(KEY_CARD_GLOW_RING, false)
        dynamicPosterColor = p.getBoolean(KEY_DYNAMIC_POSTER, false)
        subtitleEdge = p.getInt(KEY_SUB_EDGE, 0).coerceIn(0, 2)
        controlsAutoHideSec = p.getInt(KEY_CONTROLS_AUTOHIDE, 5)
            .takeIf { it in listOf(3, 5, 8) } ?: 5
        appSizePercent = p.getInt(KEY_APP_SIZE, 100)
            .takeIf { it in APP_SIZE_OPTIONS } ?: 100
        cardStyle = p.getInt(KEY_CARD_STYLE, CARD_STYLE_BELOW)
            .coerceIn(0, 2)
        detailsBackground = p.getInt(
            KEY_DETAILS_BACKGROUND, DETAILS_BG_BLURRED
        ).coerceIn(0, 2)
        detailsBlur = p.getInt(KEY_DETAILS_BLUR, DETAILS_BLUR_STRONG)
            .coerceIn(0, 2)
        hideWatchedRecommendations =
            p.getBoolean(KEY_HIDE_WATCHED_RECS, true)
        hideAdult = p.getBoolean(KEY_HIDE_ADULT, true)
        episodeStyle = p.getInt(KEY_EPISODE_STYLE, EPISODE_CARDS)
            .coerceIn(0, 1)
        navStyle = p.getInt(KEY_NAV_STYLE, NAV_FLOATING)
            .coerceIn(0, 1)
        materialYou = p.getBoolean(KEY_MATERIAL_YOU, false)
        tvFocusStyle = p.getInt(
            KEY_TV_FOCUS_STYLE, TV_FOCUS_BORDER_GLOW
        ).coerceIn(0, 2)
        showEpisodesButton =
            p.getBoolean(KEY_SHOW_EPISODES_BUTTON, true)
        showSettingsButton =
            p.getBoolean(KEY_SHOW_SETTINGS_BUTTON, true)
        showSourceButton =
            p.getBoolean(KEY_SHOW_SOURCE_BUTTON, true)
        heroAutoAdvance =
            p.getBoolean(KEY_HERO_AUTO_ADVANCE, true)
        playerControlsSize =
            p.getInt(KEY_PLAYER_CONTROLS_SIZE, -1)
                .takeIf { it in -1..2 } ?: -1
        navLabelMode = p.getInt(
            KEY_NAV_LABEL_MODE, NAV_LABEL_SELECTED
        ).coerceIn(0, 1)
        gridDensity = p.getInt(
            KEY_GRID_DENSITY, GRID_AUTO
        ).coerceIn(0, 3)
        homeRowOrder = p.getString(KEY_HOME_ROW_ORDER, null)
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it in DEFAULT_HOME_ROW_ORDER }
            ?.distinct()
            ?.takeIf { it.isNotEmpty() }
            ?.let { saved ->
                saved + DEFAULT_HOME_ROW_ORDER.filterNot { it in saved }
            }
            ?: emptyList()
        seekbarMarkers = p.getBoolean(KEY_SEEKBAR_MARKERS, true)
    }

    /** Step 6 customization: one-tap back to the
     *  perfect defaults. Clears only appearance_* keys
     *  (accent colour, accounts, library, sources and
     *  playback choices stay), then re-reads defaults
     *  live so every row shows the reset at once. */
    fun resetAppearance(context: Context) {
        val p = prefs(context)
        val editor = p.edit()
        p.all.keys
            .filter { it.startsWith("appearance_") }
            .forEach { editor.remove(it) }
        editor.apply()
        init(context)
    }

    fun setAmoled(context: Context, value: Boolean) {
        amoled = value
        prefs(context).edit().putBoolean(KEY_AMOLED, value).apply()
    }

    fun setCardScore(context: Context, value: Boolean) {
        cardScore = value
        prefs(context).edit().putBoolean(KEY_CARD_SCORE, value).apply()
    }

    fun setThemeMode(context: Context, value: String) {
        themeMode = value
        // Synchronous with the pick (a click handler, never
        // composition): tokens and the Material scheme flip
        // in the same recomposition (1.22.15, row 124).
        resolveDarkActive(systemDark)
        prefs(context).edit().putString(KEY_THEME_MODE, value).apply()
    }

    fun setAnimationMode(context: Context, value: Int) {
        animationMode = value.coerceIn(0, 3)
        // Mirror the legacy toggle so a downgrade keeps
        // the calmer behaviour instead of full springs.
        prefs(context).edit()
            .putInt(KEY_ANIMATION_MODE, animationMode)
            .putBoolean(KEY_REDUCE_ANIM, reduceAnimations)
            .apply()
    }

    /** Legacy toggle road, kept for callers that still
     *  speak boolean: on = Reduced, off = On. */
    fun setReduceAnimations(context: Context, value: Boolean) {
        setAnimationMode(
            context,
            if (value) ANIMATIONS_REDUCED else ANIMATIONS_ON
        )
    }

    fun setCardRoundnessDp(context: Context, value: Int) {
        cardRoundnessDp = value
        prefs(context).edit().putInt(KEY_CARD_ROUNDNESS, value).apply()
    }

    fun setCardTitle(context: Context, value: Boolean) {
        cardTitle = value
        prefs(context).edit().putBoolean(KEY_CARD_TITLE, value).apply()
    }

    fun setCardEpisodes(context: Context, value: Boolean) {
        cardEpisodes = value
        prefs(context).edit().putBoolean(KEY_CARD_EPISODES, value).apply()
    }

    fun setHeroChips(context: Context, value: Boolean) {
        heroChips = value
        prefs(context).edit().putBoolean(KEY_HERO_CHIPS, value).apply()
    }

    fun setGlassIntensity(context: Context, value: Int) {
        glassIntensity = value.coerceIn(0, 2)
        prefs(context).edit().putInt(KEY_GLASS, glassIntensity).apply()
    }

    fun setLibraryView(context: Context, value: String) {
        // Only grid / list / "" (Default = grid) are real
        // picks; anything else lands on the grid default
        // instead of a value no face understands. The
        // migration flag rides every explicit pick, so a
        // List chosen after the migration can never be
        // force-migrated back to grid on a later init.
        libraryView = value.takeIf {
            it in listOf("", LIBRARY_VIEW_GRID, LIBRARY_VIEW_LIST)
        } ?: LIBRARY_VIEW_GRID
        prefs(context).edit()
            .putString(KEY_LIBRARY_VIEW, libraryView)
            .putBoolean(KEY_LIBRARY_VIEW_GRID_DEFAULT_V1, true)
            .apply()
    }

    fun setLibrarySort(context: Context, value: String) {
        librarySort = value
        prefs(context).edit().putString(KEY_LIBRARY_SORT, value).apply()
    }

    fun setSubtitleColorName(context: Context, value: String) {
        subtitleColorName = value
        prefs(context).edit().putString(KEY_SUB_COLOR, value).apply()
    }

    /**
     * Pick a subtitle preset (Patch D). The legacy
     * background/edge keys mirror the pick's nearest old
     * equivalent, so a downgrade to the pre-preset build
     * keeps a close look instead of resurrecting a stale
     * combination. Colour is untouched.
     */
    fun setSubtitlePreset(context: Context, value: Int) {
        subtitlePreset = value.coerceIn(0, 2)
        val (bg, edge) = when (subtitlePreset) {
            SUBTITLE_PRESET_BOXED -> 2 to 1
            SUBTITLE_PRESET_SHADOW -> 0 to 2
            else -> 0 to 0
        }
        subtitleBg = bg
        subtitleEdge = edge
        prefs(context).edit()
            .putInt(KEY_SUB_PRESET, subtitlePreset)
            .putInt(KEY_SUB_BG, bg)
            .putInt(KEY_SUB_EDGE, edge)
            .apply()
    }

    fun setPlayerBackground(context: Context, value: Int) {
        playerBackground = value.coerceIn(0, 2)
        prefs(context).edit()
            .putInt(KEY_PLAYER_BACKGROUND, playerBackground)
            .apply()
    }

    fun setHeroStyle(context: Context, value: Int) {
        heroStyle = value.coerceIn(0, 2)
        // Mirror the legacy toggle for a downgrade.
        prefs(context).edit()
            .putInt(KEY_HERO_STYLE, heroStyle)
            .putBoolean(KEY_HERO, heroEnabled)
            .apply()
    }

    /** Legacy toggle road: on = Big card, off = No hero. */
    fun setHeroEnabled(context: Context, value: Boolean) {
        setHeroStyle(context, if (value) HERO_BIG else HERO_NONE)
    }

    fun setHomeRowContinue(context: Context, value: Boolean) {
        homeRowContinue = value
        prefs(context).edit().putBoolean(KEY_ROW_CONTINUE, value).apply()
    }

    fun setHomeRowTrending(context: Context, value: Boolean) {
        homeRowTrending = value
        prefs(context).edit().putBoolean(KEY_ROW_TRENDING, value).apply()
    }

    fun setHomeRowAiring(context: Context, value: Boolean) {
        homeRowAiring = value
        prefs(context).edit().putBoolean(KEY_ROW_AIRING, value).apply()
    }

    fun setHomeRowSeason(context: Context, value: Boolean) {
        homeRowSeason = value
        prefs(context).edit().putBoolean(KEY_ROW_SEASON, value).apply()
    }

    fun setHomeRowUpcoming(context: Context, value: Boolean) {
        homeRowUpcoming = value
        prefs(context).edit().putBoolean(KEY_ROW_UPCOMING, value).apply()
    }

    fun setHomeRowRecommendations(context: Context, value: Boolean) {
        homeRowRecommendations = value
        prefs(context).edit().putBoolean(KEY_ROW_RECOMMEND, value).apply()
    }

    fun setHomeRowGenre(context: Context, value: Boolean) {
        homeRowGenre = value
        prefs(context).edit().putBoolean(KEY_ROW_GENRE, value).apply()
    }

    fun setGridDensity(context: Context, value: Int) {
        val clamped = value.coerceIn(GRID_AUTO, GRID_LARGE)
        gridDensity = clamped
        prefs(context).edit().putInt(KEY_GRID_DENSITY, clamped).apply()
    }

    fun moveHomeRowUp(context: Context, key: String) {
        val list = effectiveHomeRowOrder.toMutableList()
        val idx = list.indexOf(key)
        if (idx > 0) {
            val tmp = list[idx - 1]
            list[idx - 1] = list[idx]
            list[idx] = tmp
            homeRowOrder = list
            prefs(context).edit()
                .putString(KEY_HOME_ROW_ORDER, list.joinToString(","))
                .apply()
        }
    }

    fun moveHomeRowDown(context: Context, key: String) {
        val list = effectiveHomeRowOrder.toMutableList()
        val idx = list.indexOf(key)
        if (idx >= 0 && idx < list.lastIndex) {
            val tmp = list[idx + 1]
            list[idx + 1] = list[idx]
            list[idx] = tmp
            homeRowOrder = list
            prefs(context).edit()
                .putString(KEY_HOME_ROW_ORDER, list.joinToString(","))
                .apply()
        }
    }

    fun resetHomeRowOrder(context: Context) {
        homeRowOrder = emptyList()
        prefs(context).edit().remove(KEY_HOME_ROW_ORDER).apply()
    }

    fun setSeekbarMarkers(context: Context, value: Boolean) {
        seekbarMarkers = value
        prefs(context).edit().putBoolean(KEY_SEEKBAR_MARKERS, value).apply()
    }

    fun setCardGlow(context: Context, value: Boolean) {
        cardGlow = value
        prefs(context).edit().putBoolean(KEY_CARD_GLOW, value).apply()
    }

    fun setCardGlowRing(context: Context, value: Boolean) {
        cardGlowRing = value
        prefs(context).edit()
            .putBoolean(KEY_CARD_GLOW_RING, value).apply()
    }

    fun setDynamicPosterColor(context: Context, value: Boolean) {
        dynamicPosterColor = value
        prefs(context).edit().putBoolean(KEY_DYNAMIC_POSTER, value).apply()
    }

    fun setControlsAutoHideSec(context: Context, value: Int) {
        controlsAutoHideSec =
            value.takeIf { it in listOf(3, 5, 8) } ?: 5
        prefs(context).edit()
            .putInt(KEY_CONTROLS_AUTOHIDE, controlsAutoHideSec).apply()
    }

    fun setAppSizePercent(context: Context, value: Int) {
        appSizePercent =
            value.takeIf { it in APP_SIZE_OPTIONS } ?: 100
        prefs(context).edit()
            .putInt(KEY_APP_SIZE, appSizePercent).apply()
    }

    fun setCardStyle(context: Context, value: Int) {
        cardStyle = value.coerceIn(0, 2)
        prefs(context).edit()
            .putInt(KEY_CARD_STYLE, cardStyle).apply()
    }

    fun setDetailsBackground(context: Context, value: Int) {
        detailsBackground = value.coerceIn(0, 2)
        prefs(context).edit()
            .putInt(KEY_DETAILS_BACKGROUND, detailsBackground)
            .apply()
    }

    fun setDetailsBlur(context: Context, value: Int) {
        detailsBlur = value.coerceIn(0, 2)
        prefs(context).edit()
            .putInt(KEY_DETAILS_BLUR, detailsBlur).apply()
    }

    fun setHideWatchedRecommendations(
        context: Context, value: Boolean
    ) {
        hideWatchedRecommendations = value
        prefs(context).edit()
            .putBoolean(KEY_HIDE_WATCHED_RECS, value).apply()
    }

    fun setHideAdult(context: Context, value: Boolean) {
        if (hideAdult == value) return
        hideAdult = value
        prefs(context).edit()
            .putBoolean(KEY_HIDE_ADULT, value).apply()
        // Fresh review P1-2: Home rows fetched under the
        // OLD filter stayed "fresh" and kept painting —
        // adult titles after hiding them, or a filtered
        // catalogue after unhiding. The process cache and
        // the disk snapshot both clear, so the next Home
        // entry refetches under the new filter. Continue
        // Watching / scroll / focus place are the viewer's
        // own and survive (clearCatalogueRows keeps them).
        com.xanyme.app.ui.screens.HomeStateCache
            .clearCatalogueRows()
        com.xanyme.app.data.HomeSnapshotStore.clear(context)
    }

    fun setEpisodeStyle(context: Context, value: Int) {
        episodeStyle = value.coerceIn(0, 1)
        prefs(context).edit()
            .putInt(KEY_EPISODE_STYLE, episodeStyle).apply()
    }

    fun setHeroAutoAdvance(context: Context, value: Boolean) {
        heroAutoAdvance = value
        prefs(context).edit()
            .putBoolean(KEY_HERO_AUTO_ADVANCE, value).apply()
    }

    fun setPlayerControlsSize(context: Context, value: Int) {
        playerControlsSize = value.coerceIn(0, 2)
        prefs(context).edit()
            .putInt(KEY_PLAYER_CONTROLS_SIZE, playerControlsSize)
            .apply()
    }

    fun setNavLabelMode(context: Context, value: Int) {
        navLabelMode = value.coerceIn(0, 1)
        prefs(context).edit()
            .putInt(KEY_NAV_LABEL_MODE, navLabelMode).apply()
    }

    fun setNavStyle(context: Context, value: Int) {
        navStyle = value.coerceIn(0, 1)
        prefs(context).edit()
            .putInt(KEY_NAV_STYLE, navStyle).apply()
    }

    fun setMaterialYou(context: Context, value: Boolean) {
        materialYou = value
        prefs(context).edit()
            .putBoolean(KEY_MATERIAL_YOU, value).apply()
        // The dynamic accent resolves (or clears) in the
        // same tap, so the row is never a dead promise.
        AccentStore.refreshDynamic(context)
    }

    fun setTvFocusStyle(context: Context, value: Int) {
        tvFocusStyle = value.coerceIn(0, 2)
        prefs(context).edit()
            .putInt(KEY_TV_FOCUS_STYLE, tvFocusStyle).apply()
    }

    fun setShowEpisodesButton(context: Context, value: Boolean) {
        showEpisodesButton = value
        prefs(context).edit()
            .putBoolean(KEY_SHOW_EPISODES_BUTTON, value).apply()
    }

    fun setShowSettingsButton(context: Context, value: Boolean) {
        showSettingsButton = value
        prefs(context).edit()
            .putBoolean(KEY_SHOW_SETTINGS_BUTTON, value).apply()
    }

    fun setShowSourceButton(context: Context, value: Boolean) {
        showSourceButton = value
        prefs(context).edit()
            .putBoolean(KEY_SHOW_SOURCE_BUTTON, value).apply()
    }

    /**
     * Apply a look preset (Patch F1): the six bundled
     * rows move together in one write. Custom is not
     * applyable — it is what the row reads when the
     * bundle matches no preset. Accent, theme and every
     * other row are untouched: a preset is a look, not
     * a reset of the viewer's other choices.
     */
    fun applyLookPreset(context: Context, preset: Int) {
        val bundle = lookPresetBundle(preset) ?: return
        amoled = bundle.amoled
        glassIntensity = bundle.glassIntensity
        cardGlow = bundle.cardGlow
        cardGlowRing = bundle.cardGlowRing
        cardRoundnessDp = bundle.cardRoundnessDp
        cardStyle = bundle.cardStyle
        prefs(context).edit()
            .putBoolean(KEY_AMOLED, amoled)
            .putInt(KEY_GLASS, glassIntensity)
            .putBoolean(KEY_CARD_GLOW, cardGlow)
            .putBoolean(KEY_CARD_GLOW_RING, cardGlowRing)
            .putInt(KEY_CARD_ROUNDNESS, cardRoundnessDp)
            .putInt(KEY_CARD_STYLE, cardStyle)
            .apply()
    }
}

/** One look preset's bundled rows (Patch F1). */
internal data class LookPresetBundle(
    val amoled: Boolean,
    val glassIntensity: Int,
    val cardGlow: Boolean,
    val cardGlowRing: Boolean,
    val cardRoundnessDp: Int,
    val cardStyle: Int
)

/**
 * The preset bundles, pure for the contract test.
 * Clean = every shipped default (the update changes
 * nobody's screen). Premium Glass = strong nav glass,
 * soft card glow, rounder corners, title on poster.
 * AMOLED Pure = pure black, soft glass, glow + ring,
 * sharp corners, compact rows. Custom has no bundle.
 */
internal fun lookPresetBundle(preset: Int): LookPresetBundle? =
    when (preset) {
        AppearanceStore.LOOK_CLEAN -> LookPresetBundle(
            amoled = false, glassIntensity = 1,
            cardGlow = false, cardGlowRing = false,
            cardRoundnessDp = 18,
            cardStyle = AppearanceStore.CARD_STYLE_BELOW
        )
        AppearanceStore.LOOK_PREMIUM_GLASS -> LookPresetBundle(
            amoled = false, glassIntensity = 2,
            cardGlow = true, cardGlowRing = false,
            cardRoundnessDp = 28,
            cardStyle = AppearanceStore.CARD_STYLE_ON_POSTER
        )
        AppearanceStore.LOOK_AMOLED_PURE -> LookPresetBundle(
            amoled = true, glassIntensity = 0,
            cardGlow = true, cardGlowRing = true,
            cardRoundnessDp = 8,
            cardStyle = AppearanceStore.CARD_STYLE_COMPACT
        )
        AppearanceStore.LOOK_HIGH_CONTRAST_TV -> LookPresetBundle(
            amoled = true, glassIntensity = 0,
            cardGlow = false, cardGlowRing = true,
            cardRoundnessDp = 8,
            cardStyle = AppearanceStore.CARD_STYLE_BELOW
        )
        AppearanceStore.LOOK_COZY_ROUNDED -> LookPresetBundle(
            amoled = false, glassIntensity = 1,
            cardGlow = true, cardGlowRing = false,
            cardRoundnessDp = 28,
            cardStyle = AppearanceStore.CARD_STYLE_BELOW
        )
        else -> null
    }

/** Which preset a bundle matches, or Custom. Pure. */
internal fun lookPresetFor(
    amoled: Boolean,
    glassIntensity: Int,
    cardGlow: Boolean,
    cardGlowRing: Boolean,
    cardRoundnessDp: Int,
    cardStyle: Int
): Int {
    val current = LookPresetBundle(
        amoled, glassIntensity, cardGlow, cardGlowRing,
        cardRoundnessDp, cardStyle
    )
    return listOf(
        AppearanceStore.LOOK_CLEAN,
        AppearanceStore.LOOK_PREMIUM_GLASS,
        AppearanceStore.LOOK_AMOLED_PURE,
        AppearanceStore.LOOK_HIGH_CONTRAST_TV,
        AppearanceStore.LOOK_COZY_ROUNDED
    ).firstOrNull { lookPresetBundle(it) == current }
        ?: AppearanceStore.LOOK_CUSTOM
}

/**
 * Whether a library row counts as watched/completed
 * for Hide-watched recommendations (Patch F2):
 * completed, rewatching, or watching with at least one
 * episode watched. Planning and untouched rows stay.
 * Pure, for the contract test.
 */
internal fun isWatchedForRecommendations(
    status: String?,
    watchedEpisode: Int
): Boolean = when (status) {
    "COMPLETED", "REPEATING" -> true
    "WATCHING" -> watchedEpisode > 0
    else -> false
}

/**
 * L1 Library-view migration decision, pure for the
 * contract test. Until the one-time grid-default
 * migration has run, EVERY stored value (unset, "",
 * "grid", "list", garbage) resolves to the poster
 * grid, so existing installs visibly get the new
 * default on first launch. Once it has run, a stored
 * explicit pick wins as-is ("list" stays list, ""
 * stays Default); unset/garbage still resolve to grid,
 * never to the old phone list.
 */
internal fun migrateLibraryView(
    stored: String?,
    gridDefaultApplied: Boolean
): String = when {
    !gridDefaultApplied -> AppearanceStore.LIBRARY_VIEW_GRID
    stored == AppearanceStore.LIBRARY_VIEW_LIST ->
        AppearanceStore.LIBRARY_VIEW_LIST
    stored == "" -> ""
    else -> AppearanceStore.LIBRARY_VIEW_GRID
}

/**
 * Nearest Patch D preset for a pre-preset caption pick.
 * Neither legacy key present means the viewer never
 * chose a background or an outline — fresh installs
 * included — and gets Hard, the owner-locked default.
 * Otherwise the effective old combination decides (an
 * untouched half keeps its old default: soft box /
 * outline), preserving the most visible half of the
 * pick: a shadow edge with no strong box stays Shadow,
 * any real box stays Boxed, and no box at all is Hard
 * (its outline is the nearest readable edge). Pure,
 * for the contract test.
 */
internal fun migrateSubtitlePreset(
    bgPresent: Boolean,
    bg: Int,
    edgePresent: Boolean,
    edge: Int
): Int {
    if (!bgPresent && !edgePresent) {
        return AppearanceStore.SUBTITLE_PRESET_HARD
    }
    val effectiveBg = if (bgPresent) bg.coerceIn(0, 2) else 1
    val effectiveEdge = if (edgePresent) edge.coerceIn(0, 2) else 0
    return when {
        effectiveEdge == 2 && effectiveBg < 2 ->
            AppearanceStore.SUBTITLE_PRESET_SHADOW
        effectiveBg > 0 ->
            AppearanceStore.SUBTITLE_PRESET_BOXED
        else -> AppearanceStore.SUBTITLE_PRESET_HARD
    }
}

/**
 * AniList coverImage.color ("#RRGGBB") as a usable accent, or
 * null when absent/malformed — callers fall back to the picked
 * accent, never to a guessed colour. Near-black poster colours
 * are lifted toward white and near-white ones pulled down, so
 * the hero Play pill stays readable on dark art in both cases;
 * the hue itself is the poster's own. Pure, for the contract test.
 */
fun dynamicPosterColor(hex: String?): Color? {
    val clean = hex?.trim()?.removePrefix("#") ?: return null
    if (clean.length != 6) return null
    val value = clean.toLongOrNull(16) ?: return null
    var r = ((value shr 16) and 0xFF).toFloat() / 255f
    var g = ((value shr 8) and 0xFF).toFloat() / 255f
    var b = (value and 0xFF).toFloat() / 255f
    val lum = 0.299f * r + 0.587f * g + 0.114f * b
    when {
        lum < 0.12f -> {
            // Lift: mix 45% white in, hue preserved.
            r += (1f - r) * 0.45f
            g += (1f - g) * 0.45f
            b += (1f - b) * 0.45f
        }
        lum > 0.90f -> {
            r *= 0.72f; g *= 0.72f; b *= 0.72f
        }
    }
    return Color(r, g, b)
}

/** Readable ink on [color] — same rule as AccentStore.onColor. */
fun onColorFor(color: Color): Color {
    val lum = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
    return if (lum > 0.55f) Color(0xFF0B0B10) else Color.White
}

/**
 * The hero accent for a poster: its AniList colour when the
 * dynamic option is on and the colour exists, else the picked
 * accent exactly as shipped (switch-back).
 */
fun heroAccentColor(posterColorHex: String?): Color =
    if (AppearanceStore.dynamicPosterColor) {
        dynamicPosterColor(posterColorHex) ?: AccentStore.current.color
    } else {
        AccentStore.current.color
    }
