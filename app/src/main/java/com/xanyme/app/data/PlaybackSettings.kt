package com.xanyme.app.data

import android.app.ActivityManager
import android.content.Context
import android.preference.PreferenceManager
import androidx.media3.common.C
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator

/**
 * Playback buffer settings (1.15.0, spec C-B8) — the viewer's
 * buffer preset, persisted in the DEFAULT SharedPreferences under
 * [KEY], the AccentStore pattern (same store Backup round-trips
 * wholesale). The player reads the preset at build time and builds
 * its ExoPlayer with the matching [DefaultLoadControl]; changing
 * the preset in Settings → Playback (Worker F's rows) takes effect
 * on the next player build, never mid-stream.
 *
 * Durations (Gemini full version, sifted): Light
 * (15/30/1.5/2.5 s, back 5 s), Standard (20/50/1.5/3 s,
 * back 8 s), Generous (30/90/1.5/3 s, back 12 s), as
 * minBuffer / maxBuffer / bufferForPlayback /
 * bufferForPlaybackAfterRebuffer / backBuffer. A RAM-tiered
 * byte cap rides beside the durations (see
 * [resolveTargetBufferBytes]): time thresholds alone let a
 * high-bitrate stream balloon memory on a weak box, and a
 * byte cap alone starves a low-bitrate stream of time —
 * both bounds apply, size wins
 * (setPrioritizeTimeOverSizeThresholds(false)).
 */
object PlaybackSettings {

    const val KEY = "buffer_preset"

    enum class BufferPreset(
        val minBufferMs: Int,
        val maxBufferMs: Int,
        val bufferForPlaybackMs: Int,
        val bufferForPlaybackAfterRebufferMs: Int,
        val backBufferMs: Int
    ) {
        LIGHT(15_000, 30_000, 1_500, 2_500, 5_000),
        STANDARD(20_000, 50_000, 1_500, 3_000, 8_000),
        GENEROUS(30_000, 90_000, 1_500, 3_000, 12_000)
    }

    /** RAM tier for the byte cap: weak = low-RAM device
     *  or <= 3200 MiB total, high = >= 7500 MiB, else mid. */
    enum class RamTier { WEAK, MID, HIGH }

    fun ramTier(totalMemBytes: Long, lowRam: Boolean): RamTier =
        when {
            lowRam || totalMemBytes <= 3_200L * 1024L * 1024L ->
                RamTier.WEAK
            totalMemBytes >= 7_500L * 1024L * 1024L ->
                RamTier.HIGH
            else -> RamTier.MID
        }

    /** Byte cap for one preset on one RAM tier, in bytes:
     *  LIGHT 24/36/48 MiB, STANDARD 32/48/64 MiB,
     *  GENEROUS 40/64/80 MiB (weak/mid/high). Pure. */
    fun targetBufferBytes(
        preset: BufferPreset,
        tier: RamTier
    ): Int {
        val mib = when (preset) {
            BufferPreset.LIGHT -> when (tier) {
                RamTier.WEAK -> 24
                RamTier.MID -> 36
                RamTier.HIGH -> 48
            }
            BufferPreset.STANDARD -> when (tier) {
                RamTier.WEAK -> 32
                RamTier.MID -> 48
                RamTier.HIGH -> 64
            }
            BufferPreset.GENEROUS -> when (tier) {
                RamTier.WEAK -> 40
                RamTier.MID -> 64
                RamTier.HIGH -> 80
            }
        }
        return mib * 1024 * 1024
    }

    /** Testable byte-cap resolution from raw RAM facts. */
    fun resolveTargetBufferBytes(
        preset: BufferPreset,
        totalMemBytes: Long,
        lowRam: Boolean
    ): Int = targetBufferBytes(
        preset, ramTier(totalMemBytes, lowRam)
    )

    /** Byte cap for [preset] on THIS device. An unreadable
     *  ActivityManager reads weak — the safe cap, never
     *  the generous one, on an unknown box. */
    fun resolveTargetBufferBytes(
        context: Context,
        preset: BufferPreset
    ): Int {
        val am = context.getSystemService(
            Context.ACTIVITY_SERVICE
        ) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        return resolveTargetBufferBytes(
            preset,
            totalMemBytes = info.totalMem,
            lowRam = am?.isLowRamDevice ?: true
        )
    }

    /** One allocator shared by every player build:
     *  segment pool survives a player rebuild (switch /
     *  next episode) instead of re-allocating, and
     *  trim-on-reset hands memory back when a player
     *  releases. */
    private val sharedAllocator = DefaultAllocator(
        true, C.DEFAULT_BUFFER_SEGMENT_SIZE
    )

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

    // Preferred quality (AniZen behaviour target, own
    // implementation): 1080p default, ranking variants
    // INSIDE their server group only — never a global
    // re-sort across servers/types. A per-show manual
    // Quality pick (PlaybackIntent.resolution) wins.
    const val KEY_PREFERRED_QUALITY = "preferred_quality"
    const val DEFAULT_QUALITY = 1080
    val QUALITY_CHOICES = listOf(360, 480, 720, 1080, 1440, 2160)

    /** Last-read preferred quality for context-free
     *  roads (the bridge's representative pick):
     *  warmed at app start and on every read/write,
     *  so the auto-pick honours the setting there
     *  too instead of a hardcoded 1080. */
    @Volatile var cachedPreferredQuality: Int =
        DEFAULT_QUALITY
        private set

    fun preferredQuality(context: Context): Int {
        @Suppress("DEPRECATION")
        val prefs =
            PreferenceManager.getDefaultSharedPreferences(context)
        val value = prefs.getInt(
            KEY_PREFERRED_QUALITY, DEFAULT_QUALITY
        )
        val resolved = if (value in QUALITY_CHOICES) {
            value
        } else {
            DEFAULT_QUALITY
        }
        cachedPreferredQuality = resolved
        return resolved
    }

    fun setPreferredQuality(context: Context, quality: Int) {
        if (quality !in QUALITY_CHOICES) return
        cachedPreferredQuality = quality
        @Suppress("DEPRECATION")
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit().putInt(KEY_PREFERRED_QUALITY, quality)
            .apply()
    }

    /** The [DefaultLoadControl] for the persisted preset
     *  on this device's RAM tier. */
    fun loadControl(context: Context): DefaultLoadControl =
        loadControl(context, preset(context))

    /** The [DefaultLoadControl] for one preset on this
     *  device's RAM tier: durations + byte cap + trimmed
     *  back buffer, size thresholds win over time. */
    fun loadControl(
        context: Context,
        preset: BufferPreset
    ): DefaultLoadControl = loadControl(
        preset, resolveTargetBufferBytes(context, preset)
    )

    /** The [DefaultLoadControl] for one preset with no
     *  device facts: the mid-tier byte cap (callers with
     *  a Context should use the RAM-tiered road above). */
    fun loadControl(preset: BufferPreset): DefaultLoadControl =
        loadControl(
            preset,
            targetBufferBytes(preset, RamTier.MID)
        )

    private fun loadControl(
        preset: BufferPreset,
        targetBufferBytes: Int
    ): DefaultLoadControl =
        DefaultLoadControl.Builder()
            .setAllocator(sharedAllocator)
            .setBufferDurationsMs(
                preset.minBufferMs,
                preset.maxBufferMs,
                preset.bufferForPlaybackMs,
                preset.bufferForPlaybackAfterRebufferMs
            )
            .setTargetBufferBytes(targetBufferBytes)
            .setPrioritizeTimeOverSizeThresholds(false)
            // Back buffer trimmed to the preset's
            // seconds and NOT retained from keyframe:
            // rewind room without holding decoded
            // segments past the trim point.
            .setBackBuffer(preset.backBufferMs, false)
            .build()
}
