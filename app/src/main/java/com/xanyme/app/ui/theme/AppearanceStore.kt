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
 * heroEnabled/homeRow* -> both Home faces AND the loader
 * (hidden rows are not fetched — Continue Watching's
 * per-card lookups run only while its row shows, the TV
 * hero's local fallback aside; hero keeps trending+airing);
 * cardGlow -> tvFloatFocus + PosterCard/source/CW/list shadows
 * (phone every poster card, TV the focused one, labelled —
 * rows that are not poster cards, e.g. History/Downloads,
 * do not glow); dynamicPosterColor -> hero Play/eyebrow +
 * poster glow colour from AniList coverImage.color where
 * the card carries it (Home/Library-grid/Search-AniList/
 * Schedule/Details-related/CW; source cards and library
 * rows store no poster colour and keep the accent,
 * labelled); appSizePercent -> MainActivity's root
 * LocalDensity override (density scaled, fontScale pinned
 * to 1, so the SYSTEM text size — extra-large included —
 * never inflates the app; the in-app App size choice is
 * the only size lever, both faces, player included).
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
    const val KEY_DYNAMIC_POSTER = "appearance_dynamic_poster_color"
    const val KEY_SUB_EDGE = "appearance_subtitle_edge"
    const val KEY_CONTROLS_AUTOHIDE = "appearance_controls_autohide_sec"
    const val KEY_APP_SIZE = "appearance_app_size_percent"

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
    var reduceAnimations by mutableStateOf(false)
        private set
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
    /** "" = face default (phone list, TV grid) / "grid" / "list". */
    var libraryView by mutableStateOf("")
        private set
    /** "recent" (shipped) / "az" / "score". */
    var librarySort by mutableStateOf("recent")
        private set
    var subtitleColorName by mutableStateOf("White")
        private set
    /** 0 none / 1 soft (shipped) / 2 strong caption backing. */
    var subtitleBg by mutableStateOf(1)
        private set
    /** Home hero on/off, both faces (AnymeX-style, 1.22.11). */
    var heroEnabled by mutableStateOf(true)
        private set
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
    /** Hero accent from the poster's AniList colour (default off). */
    var dynamicPosterColor by mutableStateOf(false)
        private set
    /** Subtitle edge: 0 outline (shipped) / 1 none / 2 shadow. */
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
        key == "airing" -> homeRowAiring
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

    fun subtitleBgAlpha(): Int = when (subtitleBg) {
        0 -> 0
        2 -> 210
        else -> 140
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
        reduceAnimations = p.getBoolean(KEY_REDUCE_ANIM, false)
        cardRoundnessDp = p.getInt(KEY_CARD_ROUNDNESS, 18)
            .takeIf { it in listOf(8, 18, 28) } ?: 18
        cardTitle = p.getBoolean(KEY_CARD_TITLE, true)
        cardEpisodes = p.getBoolean(KEY_CARD_EPISODES, true)
        heroChips = p.getBoolean(KEY_HERO_CHIPS, true)
        glassIntensity = p.getInt(KEY_GLASS, 1).coerceIn(0, 2)
        libraryView = p.getString(KEY_LIBRARY_VIEW, "")
            ?.takeIf { it in listOf("", "grid", "list") } ?: ""
        librarySort = p.getString(KEY_LIBRARY_SORT, "recent")
            ?.takeIf { it in listOf("recent", "az", "score") } ?: "recent"
        subtitleColorName = p.getString(KEY_SUB_COLOR, "White")
            ?.takeIf { name -> subtitleColorOptions.any { it.first == name } }
            ?: "White"
        subtitleBg = p.getInt(KEY_SUB_BG, 1).coerceIn(0, 2)
        heroEnabled = p.getBoolean(KEY_HERO, true)
        homeRowContinue = p.getBoolean(KEY_ROW_CONTINUE, true)
        homeRowTrending = p.getBoolean(KEY_ROW_TRENDING, true)
        homeRowAiring = p.getBoolean(KEY_ROW_AIRING, true)
        homeRowSeason = p.getBoolean(KEY_ROW_SEASON, true)
        homeRowUpcoming = p.getBoolean(KEY_ROW_UPCOMING, true)
        homeRowRecommendations = p.getBoolean(KEY_ROW_RECOMMEND, true)
        homeRowGenre = p.getBoolean(KEY_ROW_GENRE, true)
        cardGlow = p.getBoolean(KEY_CARD_GLOW, false)
        dynamicPosterColor = p.getBoolean(KEY_DYNAMIC_POSTER, false)
        subtitleEdge = p.getInt(KEY_SUB_EDGE, 0).coerceIn(0, 2)
        controlsAutoHideSec = p.getInt(KEY_CONTROLS_AUTOHIDE, 5)
            .takeIf { it in listOf(3, 5, 8) } ?: 5
        appSizePercent = p.getInt(KEY_APP_SIZE, 100)
            .takeIf { it in APP_SIZE_OPTIONS } ?: 100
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

    fun setReduceAnimations(context: Context, value: Boolean) {
        reduceAnimations = value
        prefs(context).edit().putBoolean(KEY_REDUCE_ANIM, value).apply()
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
        libraryView = value
        prefs(context).edit().putString(KEY_LIBRARY_VIEW, value).apply()
    }

    fun setLibrarySort(context: Context, value: String) {
        librarySort = value
        prefs(context).edit().putString(KEY_LIBRARY_SORT, value).apply()
    }

    fun setSubtitleColorName(context: Context, value: String) {
        subtitleColorName = value
        prefs(context).edit().putString(KEY_SUB_COLOR, value).apply()
    }

    fun setSubtitleBg(context: Context, value: Int) {
        subtitleBg = value.coerceIn(0, 2)
        prefs(context).edit().putInt(KEY_SUB_BG, subtitleBg).apply()
    }

    fun setHeroEnabled(context: Context, value: Boolean) {
        heroEnabled = value
        prefs(context).edit().putBoolean(KEY_HERO, value).apply()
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

    fun setCardGlow(context: Context, value: Boolean) {
        cardGlow = value
        prefs(context).edit().putBoolean(KEY_CARD_GLOW, value).apply()
    }

    fun setDynamicPosterColor(context: Context, value: Boolean) {
        dynamicPosterColor = value
        prefs(context).edit().putBoolean(KEY_DYNAMIC_POSTER, value).apply()
    }

    fun setSubtitleEdge(context: Context, value: Int) {
        subtitleEdge = value.coerceIn(0, 2)
        prefs(context).edit().putInt(KEY_SUB_EDGE, subtitleEdge).apply()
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
