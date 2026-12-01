package com.xanyme.app.data

/**
 * Source update detection (1.1.4), Aniyomi-style: when the repo index
 * is loaded, every installed extension's version is compared against
 * the version the index now carries for its package.
 *
 * The comparison, in order:
 *  1. NUMERIC versionCodes, when both sides have one. The repo side
 *     is the index's `code` field; the installed side is the code
 *     recorded in the DB at install/update time, or — for installs
 *     made before the code was recorded — the extension APK's own
 *     manifest versionCode read from the file in private storage.
 *     Both were verified to be the same numbering (a real extension
 *     APK's versionCode equals its index `code` exactly).
 *  2. Version NAMES, only when a code is missing on either side:
 *     dotted segments compared numerically segment by segment
 *     ("16.12" > "16.5"), so the fallback is still a real ordering,
 *     never a raw string compare.
 */
object SourceUpdates {

    /** True when the repo's version of an extension is newer than
     *  the installed one. */
    fun isUpdateAvailable(
        installedVersion: String,
        installedCode: Int,
        repoVersion: String,
        repoCode: Int
    ): Boolean {
        if (installedCode > 0 && repoCode > 0) {
            return repoCode > installedCode
        }
        return compareVersionNames(repoVersion, installedVersion) > 0
    }

    /**
     * Segment-wise compare of dotted version names. Numeric segments
     * compare as numbers; a missing segment counts as 0; a segment
     * that isn't a number falls back to plain text order for that
     * segment only.
     */
    fun compareVersionNames(a: String, b: String): Int {
        val pa = a.trim().split('.', '-', '_')
        val pb = b.trim().split('.', '-', '_')
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val sa = pa.getOrNull(i) ?: "0"
            val sb = pb.getOrNull(i) ?: "0"
            val na = sa.toIntOrNull()
            val nb = sb.toIntOrNull()
            val c = if (na != null && nb != null) {
                na.compareTo(nb)
            } else {
                sa.compareTo(sb)
            }
            if (c != 0) return c
        }
        return 0
    }
}
