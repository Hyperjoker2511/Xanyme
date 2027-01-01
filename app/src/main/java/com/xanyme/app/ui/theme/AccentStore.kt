package com.xanyme.app.ui.theme

import android.content.Context
import android.os.Build
import android.preference.PreferenceManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * One accent preset: the name the Settings row shows and the
 * colour the whole theme's primary/secondary roles take.
 */
data class AccentPreset(val name: String, val color: Color)

/**
 * The viewer's accent choice (1.6.0, Settings workstream S).
 *
 * The selection is a Compose snapshot state: MainActivity reads
 * [current] inside its setContent composition and hands the
 * colour to XanymeTheme, so picking a swatch in Settings
 * recomposes the whole app in the new accent live — no restart.
 *
 * Persisted as the preset NAME under [KEY] in the DEFAULT
 * SharedPreferences (the same store Settings already opens for
 * the preferred track languages, and the store BackupStore
 * round-trips wholesale via `prefs.all`, so the choice rides
 * backups for free). Storing the name, not a raw hex, keeps old
 * backups valid if a preset's hex is ever retuned.
 *
 * Every preset is checked for the app's on-accent text
 * (near-black #0B0B10, [AccentDarkText]): all seven are bright,
 * mid-to-light colours whose luminance keeps near-black text
 * comfortably readable.
 *
 * DEFAULT = WHITE (owner ruling, 2026-12-02 ~21:58 IST: "Make
 * it white not purple color default like zangetsu it's very
 * good for my eyes it's easy and beautiful"). The primary CTA
 * renders as a white fill with black on-accent text (Zangetsu's
 * Play pill); active tab, progress and focus take white. The
 * Full Bleed violet stays as a selectable preset, no longer
 * the default.
 */
object AccentStore {

    const val KEY = "accent_color"

    val presets: List<AccentPreset> = listOf(
        AccentPreset("White", Color(0xFFFFFFFF)),
        AccentPreset("Violet", Color(0xFF8B5CF6)),
        AccentPreset("Blue", Color(0xFF5B9BFF)),
        AccentPreset("Teal", Color(0xFF2DD4BF)),
        AccentPreset("Green", Color(0xFF4ADE80)),
        AccentPreset("Amber", Color(0xFFFBBF24)),
        AccentPreset("Rose", Color(0xFFFB7185)),
        // Monochrome (1.22.7): grey accent, no colour cast.
        AccentPreset("Monochrome", Color(0xFFB8B8BE)),
        // Patch F1 palette: twelve circles in all. Every
        // addition keeps near-black on-accent text readable
        // (same luminance rule as the shipped seven).
        AccentPreset("Orange", Color(0xFFF59E0B)),
        AccentPreset("Cyan", Color(0xFF22D3EE)),
        AccentPreset("Indigo", Color(0xFF818CF8)),
        AccentPreset("Lime", Color(0xFFA3E635))
    )

    /** The default — White (owner ruling, 2026-12-02). */
    val defaultPreset: AccentPreset = presets.first()

    private var picked: AccentPreset by mutableStateOf(defaultPreset)

    /**
     * Material You dynamic accent (Patch F4): the
     * wallpaper-derived primary for dark and light,
     * resolved by [refreshDynamic] when the row is on
     * (Android 12+). Null = off or unavailable, and the
     * picked preset rules exactly as shipped.
     */
    private var dynamicDark: Color? by mutableStateOf(null)
    private var dynamicLight: Color? by mutableStateOf(null)

    /** Whether Material You can work on this device. */
    val materialYouAvailable: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /**
     * Resolve (or clear) the dynamic accent from the
     * current Material You flag. Called at startup and
     * in the Settings toggle's own tap — never during
     * composition.
     */
    @android.annotation.SuppressLint("NewApi")
    fun refreshDynamic(context: Context) {
        if (!AppearanceStore.materialYou ||
            !materialYouAvailable
        ) {
            dynamicDark = null
            dynamicLight = null
            return
        }
        // dynamic*ColorScheme needs API 31; the guard
        // above is the same fact the Settings row hides
        // behind, so this never runs below Android 12.
        dynamicDark = androidx.compose.material3
            .dynamicDarkColorScheme(context).primary
        dynamicLight = androidx.compose.material3
            .dynamicLightColorScheme(context).primary
    }

    /**
     * Patch D animated accent: XanymeTheme crossfades the
     * picked colour over 250 ms and publishes each frame
     * here, so direct [current] readers recolour with the
     * Material scheme instead of snapping. Null until the
     * theme first composes (exact picked colour then).
     */
    private var animatedColor: Color? by mutableStateOf(null)

    fun noteAnimatedColor(color: Color) {
        if (animatedColor != color) animatedColor = color
    }

    /** The picked colour with no animation applied — what
     *  MainActivity hands the theme as its target. Reading
     *  [current] there would feed the animated value back
     *  as the target and the crossfade would never land. */
    val targetColor: Color
        get() = rawCurrent.color

    private val rawCurrent: AccentPreset
        get() {
            if (AppearanceStore.materialYou) {
                val dynamic = if (AppearanceStore.darkActive) {
                    dynamicDark
                } else {
                    dynamicLight
                }
                if (dynamic != null) {
                    return AccentPreset("Material You", dynamic)
                }
            }
            if (AppearanceStore.darkActive) return picked
            return when (picked.name) {
                "White" -> picked.copy(color = Color(0xFF141419))
                "Monochrome" -> picked.copy(color = Color(0xFF5A5A62))
                else -> picked
            }
        }

    /** The accent exactly as it reads on a forced-dark
     *  surface (player settings/chrome): the light-theme
     *  remap above is skipped, so White stays white and
     *  Monochrome stays pale on the dark sheet even
     *  while the app theme is Light. Material You reads
     *  its DARK colour here for the same reason. */
    private val rawCurrentOnDark: AccentPreset
        get() {
            if (AppearanceStore.materialYou) {
                dynamicDark?.let {
                    return AccentPreset("Material You", it)
                }
            }
            return picked
        }

    /**
     * The effective preset. In Light theme the pale presets
     * (White default, Monochrome) would vanish on light
     * surfaces — white buttons on a white page (doubt review).
     * They darken to near-black / mid-grey while light is
     * active; the picked NAME never changes, and Dark restores
     * the exact shipped colour (switch-back).
     */
    var current: AccentPreset
        get() {
            val raw = rawCurrent
            val animated = animatedColor
            return if (animated != null) {
                raw.copy(color = animated)
            } else {
                raw
            }
        }
        set(value) {
            picked = value
            // A new pick must not keep reporting the old
            // preset's animated colour under the new name
            // until the theme's next frame publishes the
            // crossfade (CI round 2: Teal name, Blue colour).
            // The theme still animates from its own held
            // value and republishes intermediates.
            animatedColor = null
        }

    /**
     * [current] for forced-dark player surfaces: same
     * pick, no light remap. While Dark is active this
     * is [current] itself (animated crossfade included);
     * in Light the animated value is the remapped
     * near-black, so the exact picked colour reads
     * instead — a white accent stays white on the
     * dark player sheet.
     */
    val currentOnDark: AccentPreset
        get() = if (AppearanceStore.darkActive) {
            current
        } else {
            rawCurrentOnDark
        }

    /** Readable text/icon colour on the current accent
     *  (1.22.6): every preset is light, so near-black; the
     *  luminance check keeps it honest if a dark preset joins. */
    val onColor: Color
        get() {
            val c = targetColor
            val lum = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
            return if (lum > 0.55f) Color(0xFF0B0B10) else Color.White
        }

    /** [onColor] for [currentOnDark]: near-black on the
     *  pale presets, white only if a dark accent joins. */
    val onColorOnDark: Color
        get() {
            val c = currentOnDark.color
            val lum = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
            return if (lum > 0.55f) Color(0xFF0B0B10) else Color.White
        }

    /** Load the persisted choice. Call before composition.
     *  AppearanceStore.init must run first when Material
     *  You resolution is wanted at startup (MainActivity
     *  calls refreshDynamic after both inits). */
    fun init(context: Context) {
        @Suppress("DEPRECATION")
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val name = prefs.getString(KEY, null)
        picked = presets.firstOrNull { it.name == name } ?: defaultPreset
        animatedColor = null
    }

    /** Persist + publish a new choice; the app recomposes
     *  live. Picking a colour while Material You is on
     *  turns Material You off — otherwise the pick would
     *  look dead behind the wallpaper colour. */
    fun select(context: Context, preset: AccentPreset) {
        if (AppearanceStore.materialYou) {
            AppearanceStore.setMaterialYou(context, false)
        }
        picked = preset
        animatedColor = null
        @Suppress("DEPRECATION")
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit().putString(KEY, preset.name).apply()
    }
}
