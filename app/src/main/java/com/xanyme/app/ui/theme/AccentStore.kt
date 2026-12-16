package com.xanyme.app.ui.theme

import android.content.Context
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
        AccentPreset("Monochrome", Color(0xFFB8B8BE))
    )

    /** The default — White (owner ruling, 2026-12-02). */
    val defaultPreset: AccentPreset = presets.first()

    private var picked: AccentPreset by mutableStateOf(defaultPreset)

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
            if (AppearanceStore.darkActive) return picked
            return when (picked.name) {
                "White" -> picked.copy(color = Color(0xFF141419))
                "Monochrome" -> picked.copy(color = Color(0xFF5A5A62))
                else -> picked
            }
        }
        set(value) {
            picked = value
        }

    /** Readable text/icon colour on the current accent
     *  (1.22.6): every preset is light, so near-black; the
     *  luminance check keeps it honest if a dark preset joins. */
    val onColor: Color
        get() {
            val c = current.color
            val lum = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
            return if (lum > 0.55f) Color(0xFF0B0B10) else Color.White
        }

    /** Load the persisted choice. Call before composition. */
    fun init(context: Context) {
        @Suppress("DEPRECATION")
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val name = prefs.getString(KEY, null)
        current = presets.firstOrNull { it.name == name } ?: defaultPreset
    }

    /** Persist + publish a new choice; the app recomposes live. */
    fun select(context: Context, preset: AccentPreset) {
        current = preset
        @Suppress("DEPRECATION")
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit().putString(KEY, preset.name).apply()
    }
}
