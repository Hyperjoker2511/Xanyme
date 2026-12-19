package com.xanyme.app.data

import android.content.Context
import java.io.File

/** Automatic cache care: only cache dirs, never library,
 * downloads, login or settings. Old/oversize files go. */
object CacheCare {
    fun clean(context: Context) {
        runCatching {
            val roots = listOfNotNull(context.cacheDir, context.externalCacheDir)
            val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
            for (root in roots) {
                val files = root.walkTopDown().onEnter { it.name !in setOf("playback-cache", "image_cache", "http_cache", "dns_cache") }.filter { it.isFile }.toList()
                files.filter { it.lastModified() in 1 until cutoff }
                    .forEach { runCatching { it.delete() } }
                var total = files.filter { it.exists() }.sumOf { it.length() }
                val cap = 512L * 1024 * 1024
                if (total > cap) {
                    for (f in files.sortedBy { it.lastModified() }) {
                        if (total <= cap) break
                        val len = f.length()
                        if (runCatching { f.delete() }.getOrDefault(false)) total -= len
                    }
                }
            }
        }
    }
}
