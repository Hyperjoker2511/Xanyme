package com.xanyme.app.data

import android.content.Context
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import java.io.File

/**
 * The playback disk cache (1.15.0, spec C-B8): a [SimpleCache] at
 * `cacheDir/playback-cache`, capped at 256 MB with a
 * least-recently-used evictor, shared by every player instance.
 *
 * The player wraps the DataSource factory it already builds (the
 * DefaultDataSource.Factory over the shared OkHttp factory, with
 * the link's own headers/cookies as its default request
 * properties) in a [CacheDataSource] via [factory] — the wrap is
 * at the factory level, so per-source headers ride through the
 * upstream factory untouched and only the bytes are cached.
 * [CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR] is the read-only
 * cache posture media3 recommends for playback: a cache error
 * falls back to the network instead of failing the stream.
 *
 * [sizeBytes] / [clear] back Worker F's Settings → Playback
 * "Playback cache" row (current size + Clear action).
 */
object PlaybackCache {

    const val MAX_BYTES: Long = 256L * 1024 * 1024

    private const val DIR_NAME = "playback-cache"

    @Volatile
    private var cache: SimpleCache? = null

    private fun cacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, DIR_NAME)

    /** The one shared [SimpleCache], built on first use. */
    @Synchronized
    fun simpleCache(context: Context): SimpleCache {
        cache?.let { return it }
        val built = SimpleCache(
            cacheDir(context),
            LeastRecentlyUsedCacheEvictor(MAX_BYTES),
            StandaloneDatabaseProvider(context.applicationContext)
        )
        cache = built
        return built
    }

    /**
     * A [CacheDataSource.Factory] over [upstream] — the factory
     * the player already uses for the playing link — backed by
     * the shared playback cache.
     */
    fun factory(context: Context, upstream: DataSource.Factory): CacheDataSource.Factory =
        CacheDataSource.Factory()
            .setCache(simpleCache(context))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** Current on-disk size of the playback cache, in bytes. */
    fun sizeBytes(context: Context): Long {
        cache?.let { runCatching { return it.cacheSpace } }
        val dir = cacheDir(context)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /** Drop the whole playback cache (Settings' Clear action). */
    @Synchronized
    fun clear(context: Context) {
        runCatching { cache?.release() }
        cache = null
        runCatching { cacheDir(context).deleteRecursively() }
    }
}
