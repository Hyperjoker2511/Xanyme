package com.xanyme.app.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Automatic cache + diagnosis care (owner request,
 * 1.22.55 Patch 2; limits first verified 1.22.37).
 *
 * When: once a day at most, deferred ~20 s after app
 * start on IO (never the first frame, never in front
 * of extension loading), plus under real memory
 * pressure (onTrimMemory). Manual Settings Clear is
 * only an extra and speaks its result.
 *
 * NEVER during playback: the player core registers
 * itself ([enterPlayback]/[exitPlayback], a counter
 * so next-episode overlap is safe) and every clean —
 * automatic, pressure or manual-unmanaged — stands
 * down while a core is alive. External-player
 * subtitle files also get a grace window (below).
 *
 * Managed caches are size-capped by their owners and
 * are NOT file-deleted here (deleting under a live
 * cache index can corrupt it):
 *  - playback-cache: 256 MB LRU (PlaybackCache)
 *  - image_cache: 256 MB disk + 24 MB memory (Coil
 *    posters/banners — the poster cache)
 *  - http_cache: 10 MB (OkHttp)
 *  - dns_cache: 1 MB (OkHttp DoH)
 * Seanime's poster-title cache is in-memory only,
 * TTL 10 min, clears itself past 512 entries; its JS
 * runtime keeps no disk cache. WebView storage
 * (app_webview / WebView) is NEVER touched: unlock
 * and sign-in cookies live beside it, and losing
 * them would break sources and logins for a few MB.
 *
 * Unmanaged cache files (temp, external-player
 * subtitle downloads, source scratch in cache dirs)
 * are cleaned here: older than 3 days go
 * (external-subs: 2 days), the unmanaged total is
 * capped at 64 MB oldest-first, and cap eviction
 * never takes a file touched in the last 24 h, so a
 * file a source or the external player just wrote
 * cannot vanish under it. Empty unmanaged folders
 * left behind are pruned.
 *
 * Safety: only cacheDir / externalCacheDir are
 * touched, symlinked folders are never entered, and
 * anything named like a cookie/session/token/login
 * store is protected wherever it sits. Library,
 * history, downloads, logins, settings, domain
 * profiles and installed sources live in filesDir /
 * preferences / database and are never touched.
 *
 * Diagnosis retention lives with its owners:
 * [Diagnostics] keeps the newest 100 entries / 14
 * days and ALWAYS the latest report, however old;
 * LastCrash is one ≤8 KB record, overwritten, never
 * auto-deleted; source health is one row per source
 * (deleting it would erase a Working verdict).
 */
object CacheCare {
    const val UNMANAGED_CAP_BYTES: Long = 64L * 1024 * 1024
    const val MAX_AGE_DAYS: Long = 3
    const val EXTERNAL_SUBS_MAX_AGE_DAYS: Long = 2
    const val MIN_INTERVAL_MS: Long = 24L * 60 * 60 * 1000
    const val CAP_GRACE_MS: Long = 24L * 60 * 60 * 1000
    const val START_DELAY_MS: Long = 20_000L

    private const val PREFS = "cache_care"
    private const val KEY_LAST_CLEAN = "last_clean_at"
    private const val KEY_LAST_FREED = "last_freed_bytes"

    private val MANAGED = setOf(
        "playback-cache", "image_cache", "http_cache",
        "dns_cache"
    )

    /** Never entered, never deleted: WebView/session
     *  storage and anything credential-shaped. Pure
     *  name check so the contract test can pin it. */
    fun isProtectedName(name: String): Boolean {
        val n = name.lowercase()
        return n in MANAGED ||
            n == "app_webview" || n == "webview" ||
            "cookie" in n || "session" in n ||
            "token" in n || "login" in n ||
            "credential" in n || "auth" in n
    }

    private val playbackCores = AtomicInteger(0)

    /** Player core composed (phone + TV). */
    fun enterPlayback() {
        playbackCores.incrementAndGet()
    }

    /** Player core disposed. Never below zero. */
    fun exitPlayback() {
        playbackCores.updateAndGet { maxOf(0, it - 1) }
    }

    fun playbackActive(): Boolean = playbackCores.get() > 0

    /** The throttle decision, pure: playback always
     *  wins; a forced clean (memory pressure / manual)
     *  bypasses the daily throttle only. */
    fun shouldClean(
        nowMs: Long,
        lastCleanMs: Long,
        force: Boolean,
        playback: Boolean
    ): Boolean = when {
        playback -> false
        force -> true
        lastCleanMs <= 0L -> true
        else -> nowMs - lastCleanMs >= MIN_INTERVAL_MS
    }

    /** One unmanaged cache file, for eviction picks. */
    data class CacheFileInfo(
        val path: String,
        val sizeBytes: Long,
        val modifiedMs: Long,
        val maxAgeDays: Long
    )

    /**
     * Which files go, pure: everything past its age
     * limit, then — if the survivors still exceed
     * [capBytes] — oldest first until under the cap,
     * skipping files touched within [CAP_GRACE_MS].
     * A file with no usable timestamp (≤0) is kept:
     * unknown age is not proof of staleness.
     */
    fun pickEvictions(
        files: List<CacheFileInfo>,
        nowMs: Long,
        capBytes: Long = UNMANAGED_CAP_BYTES
    ): List<CacheFileInfo> {
        val dayMs = 24L * 60 * 60 * 1000
        val aged = files.filter {
            it.modifiedMs in 1 until
                (nowMs - it.maxAgeDays * dayMs)
        }
        val agedPaths = aged.mapTo(HashSet()) { it.path }
        var total = files
            .filter { it.path !in agedPaths }
            .sumOf { it.sizeBytes }
        if (total <= capBytes) return aged
        val capped = mutableListOf<CacheFileInfo>()
        for (f in files
            .filter { it.path !in agedPaths }
            .sortedBy { it.modifiedMs }) {
            if (total <= capBytes) break
            if (nowMs - f.modifiedMs < CAP_GRACE_MS) continue
            capped += f
            total -= f.sizeBytes
        }
        return aged + capped
    }

    fun lastCleanAt(context: Context): Long =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_CLEAN, 0L)

    /** Plain Settings status, e.g. "Cleans itself
     *  daily · last cleaned 21 Dec". */
    fun statusLine(context: Context): String {
        val last = lastCleanAt(context)
        if (last <= 0L) return "Cleans itself daily"
        val day = SimpleDateFormat("d MMM", Locale.ENGLISH)
            .format(Date(last))
        return "Cleans itself daily · last cleaned $day"
    }

    /**
     * Run one clean if due (or [force]d). Call off the
     * main thread. Returns "deleted N cache files,
     * freed X bytes", or null when throttled, stood
     * down for playback, or nothing needed deleting.
     * The last-clean stamp moves on every real run,
     * even a nothing-to-delete one, so the daily
     * throttle and the Settings line stay honest.
     */
    @Synchronized
    fun clean(context: Context, force: Boolean = false): String? {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(
            PREFS, Context.MODE_PRIVATE
        )
        val now = System.currentTimeMillis()
        if (!shouldClean(
                now,
                prefs.getLong(KEY_LAST_CLEAN, 0L),
                force,
                playbackActive()
            )
        ) {
            return null
        }
        var deleted = 0
        var freed = 0L
        var interrupted = false
        runCatching {
            val roots = listOfNotNull(
                app.cacheDir, app.externalCacheDir
            )
            for (root in roots) {
                val dirs = mutableListOf<File>()
                val files = root.walkTopDown()
                    .onEnter { dir ->
                        // Root itself always entered;
                        // below it, managed/protected and
                        // symlinked folders never are.
                        val enter = dir == root ||
                            (!isProtectedName(dir.name) &&
                                !isSymlink(dir))
                        if (enter && dir != root) dirs += dir
                        enter
                    }
                    .filter {
                        it.isFile && !isProtectedName(it.name)
                    }
                    .toList()
                val byPath = files.associateBy { it.path }
                val picks = pickEvictions(
                    files.map { f ->
                        CacheFileInfo(
                            path = f.path,
                            sizeBytes = f.length(),
                            modifiedMs = f.lastModified(),
                            maxAgeDays = if (
                                f.path.contains("external-subs")
                            ) {
                                EXTERNAL_SUBS_MAX_AGE_DAYS
                            } else {
                                MAX_AGE_DAYS
                            }
                        )
                    },
                    now
                )
                for (pick in picks) {
                    val f = byPath[pick.path] ?: continue
                    // Re-check at delete time: playback
                    // may have started during the walk.
                    if (playbackActive()) {
                        interrupted = true
                        break
                    }
                    if (runCatching { f.delete() }
                            .getOrDefault(false)
                    ) {
                        deleted++; freed += pick.sizeBytes
                    }
                }
                // Prune folders the clean emptied
                // (deepest first); delete() on a
                // non-empty folder simply fails.
                for (dir in dirs.sortedByDescending {
                    it.path.length
                }) {
                    runCatching { dir.delete() }
                }
            }
        }
        // Reviewer fix: a clean playback interrupted
        // (or that failed outright) does not move the
        // daily stamp — the next start retries instead
        // of waiting a day on a half-done sweep.
        if (!interrupted) {
            prefs.edit()
                .putLong(KEY_LAST_CLEAN, now)
                .putLong(KEY_LAST_FREED, freed)
                .apply()
        }
        return if (deleted > 0) {
            "deleted $deleted cache files, freed $freed bytes"
        } else {
            null
        }
    }

    private fun isSymlink(file: File): Boolean =
        runCatching {
            file.canonicalPath != file.absolutePath
        }.getOrDefault(true)
}
