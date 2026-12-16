package com.xanyme.app.data

import android.content.Context
import android.preference.PreferenceManager
import androidx.media3.exoplayer.DefaultLoadControl

/**
 * Playback buffer settings (1.15.0, spec C-B8) — the viewer's
 * buffer preset, persisted in the DEFAULT SharedPreferences under
 * [KEY], the AccentStore pattern (same store Backup round-trips
 * wholesale). The player reads the preset at build time and builds
 * its ExoPlayer with the matching [DefaultLoadControl]; changing
 * the preset in Settings → Playback (Worker F's rows) takes effect
 * on the next player build, never mid-stream.
 *
 * The triples are the spec's, verbatim: Light (15/45/1.5/3 s),
 * Standard (30/90/2.5/5 s — also C-B8's named defaults),
 * Generous (60/180/2.5/5 s), as
 * minBuffer / maxBuffer / bufferForPlayback /
 * bufferForPlaybackAfterRebuffer.
 */
object PlaybackSettings {

    const val KEY = "buffer_preset"

    enum class BufferPreset(
        val minBufferMs: Int,
        val maxBufferMs: Int,
        val bufferForPlaybackMs: Int,
        val bufferForPlaybackAfterRebufferMs: Int
    ) {
        LIGHT(15_000, 45_000, 1_500, 3_000),
        STANDARD(30_000, 90_000, 2_500, 5_000),
        GENEROUS(60_000, 180_000, 2_500, 5_000)
    }

    val defaultPreset: BufferPreset = BufferPreset.STANDARD

    /** The persisted preset; [defaultPreset] when unset or unknown. */
    fun preset(context: Context): BufferPreset {
        @Suppress("DEPRECATION")
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val name = prefs.getString(KEY, null) ?: return defaultPreset
        return BufferPreset.entries.firstOrNull { it.name == name } ?: defaultPreset
    }

    /** Persist a new preset (Settings → Playback's Buffer picker). */
    fun setPreset(context: Context, preset: BufferPreset) {
        @Suppress("DEPRECATION")
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit().putString(KEY, preset.name).apply()
    }

    // Preferred server sub-type (1.22.9, owner: hard-subs by
    // default, Soft/Dub as options): which server type a new
    // episode tries FIRST — "hard" (default), "soft" or "dub".
    // Same default SharedPreferences store as the buffer preset;
    // Settings (both faces) writes it, the player's link ranking
    // (toLinks) reads it on every resolve, both faces alike.
    // A server the viewer picks by hand in the player always
    // wins over this — it only orders the starting list.
    const val KEY_PREFERRED_SUB_TYPE = "preferred_sub_type"
    const val DEFAULT_SUB_TYPE = "hard"
    val SUB_TYPE_CHOICES = listOf("hard", "soft", "dub")

    /** The persisted preferred sub-type; [DEFAULT_SUB_TYPE]
     *  (hard-sub first) when unset or unknown. */
    fun preferredSubType(context: Context): String {
        @Suppress("DEPRECATION")
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val value = prefs.getString(KEY_PREFERRED_SUB_TYPE, null)
        return if (value in SUB_TYPE_CHOICES) value!! else DEFAULT_SUB_TYPE
    }

    /** Persist a new preferred sub-type (Settings → Playback). */
    fun setPreferredSubType(context: Context, subType: String) {
        if (subType !in SUB_TYPE_CHOICES) return
        @Suppress("DEPRECATION")
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit().putString(KEY_PREFERRED_SUB_TYPE, subType).apply()
    }

    /** The [DefaultLoadControl] for the persisted preset. */
    fun loadControl(context: Context): DefaultLoadControl =
        loadControl(preset(context))

    /** The [DefaultLoadControl] for one preset (pure builder). */
    fun loadControl(preset: BufferPreset): DefaultLoadControl =
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                preset.minBufferMs,
                preset.maxBufferMs,
                preset.bufferForPlaybackMs,
                preset.bufferForPlaybackAfterRebufferMs
            )
            .build()
}
