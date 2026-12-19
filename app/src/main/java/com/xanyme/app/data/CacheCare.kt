package com.xanyme.app.data

import android.content.Context

/**
 * Automatic cache care (verified limits, 1.22.37).
 *
 * Triggers: every app start (MainActivity onCreate, IO)
 * and onTrimMemory at RUNNING_LOW or worse. Automatic —
 * no manual tap needed; Settings Clear is only an extra.
 *
 * Managed caches are size-capped by their owners and are
 * NOT file-deleted here (deleting under a live cache
 * index can corrupt it):
 *  - playback-cache: 256 MB LRU (PlaybackCache)
 *  - image_cache: 256 MB disk + 24 MB memory (Coil)
 *  - http_cache: 10 MB (OkHttp)
 *  - dns_cache: 1 MB (OkHttp DoH)
 * Unmanaged cache files (temp, external-player subtitle
 * downloads, source scratch in cache dirs) are cleaned
 * here: older than 7 days go (external-subs: 2 days),
 * and the unmanaged total is capped at 128 MB, oldest
 * first.
 *
 * Safety: only cacheDir / externalCacheDir are touched.
 * Library, downloads, login, settings and installed
 * extensions live in filesDir / preferences / database
 * and are never touched by this.
 */
object CacheCare {
    const val UNMANAGED_CAP_BYTES: Long = 128L * 1024 * 1024
    const val MAX_AGE_DAYS: Long = 7
    const val EXTERNAL_SUBS_MAX_AGE_DAYS: Long = 2

    private val MANAGED = setOf(
        "playback-cache", "image_cache", "http_cache", "dns_cache"
    )

    /** "deleted N cache files, freed X bytes" for
     *  Diagnostics, or null when nothing was cleaned. */
    fun clean(context: Context): String? {
        var deleted = 0
        var freed = 0L
        runCatching {
            val roots = listOfNotNull(
                context.cacheDir, context.externalCacheDir
            )
            val now = System.currentTimeMillis()
            val dayMs = 24L * 60 * 60 * 1000
            for (root in roots) {
                val files = root.walkTopDown()
                    .onEnter { it.name !in MANAGED }
                    .filter { it.isFile }.toList()
                for (f in files) {
                    val ageDays = if (
                        f.path.contains("external-subs")
                    ) {
                        EXTERNAL_SUBS_MAX_AGE_DAYS
                    } else {
                        MAX_AGE_DAYS
                    }
                    val cutoff = now - ageDays * dayMs
                    if (f.lastModified() in 1 until cutoff) {
                        val len = f.length()
                        if (runCatching { f.delete() }
                                .getOrDefault(false)
                        ) {
                            deleted++; freed += len
                        }
                    }
                }
                var total = files.filter { it.exists() }
                    .sumOf { it.length() }
                if (total > UNMANAGED_CAP_BYTES) {
                    for (f in files.filter { it.exists() }
                        .sortedBy { it.lastModified() }) {
                        if (total <= UNMANAGED_CAP_BYTES) break
                        val len = f.length()
                        if (runCatching { f.delete() }
                                .getOrDefault(false)
                        ) {
                            total -= len; deleted++; freed += len
                        }
                    }
                }
            }
        }
        return if (deleted > 0) {
            "deleted $deleted cache files, freed $freed bytes"
        } else {
            null
        }
    }
}
