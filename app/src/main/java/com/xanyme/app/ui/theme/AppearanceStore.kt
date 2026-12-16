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
 * amoled -> theme scheme + canvas tokens; cardScore/cardTitle/
 * cardEpisodes/cardRoundnessDp -> PosterCard + TvMediaPosterCell
 * + Library rows; themeMode/darkActive -> MainActivity theme +
 * Theme/Pack/TvColors tokens; reduceAnimations -> TvMotion +
 * phone springs; heroChips -> HeroBanner; glassIntensity ->
 * NavGlass; libraryView/librarySort -> LibraryScreen;
 * subtitleColorName/subtitleBg -> player CaptionStyle + previews.
 * Defaults = the shipped look.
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

    var amoled by mutableStateOf(false)
        private set
    var cardScore by mutableStateOf(true)
        private set
    /** "dark" (shipped default) / "light" / "system". */
    var themeMode by mutableStateOf("dark")
        private set
    /** Effective dark, resolved by MainActivity; tokens read it. */
    var darkActive by mutableStateOf(true)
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
}
