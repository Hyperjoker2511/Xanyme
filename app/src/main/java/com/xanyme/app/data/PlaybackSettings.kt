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
