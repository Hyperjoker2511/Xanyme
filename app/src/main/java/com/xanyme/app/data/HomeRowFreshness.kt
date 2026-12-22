package com.xanyme.app.data

/**
 * Per-row Home freshness (Patch B): one failed alias used
 * to poison the whole Home cache — deferredComplete went
 * false, so EVERY return reloaded every row and the phone
 * replayed its skeleton over rows it already held. Freshness
 * is now per row: a row is fresh only when it last SUCCEEDED
 * inside the window; a failed row retries on the next return
 * while its neighbours stand down, and its cached posters
 * stay on screen meanwhile (stale-while-revalidate).
 * Pure, so the contract tests drive it directly.
 */
object HomeRowFreshness {
    /** Rows that must (re)load: never succeeded, last attempt
     *  failed, or the success is older than [windowMs]. */
    fun staleRows(
        wanted: Set<String>,
        succeededAtMs: Map<String, Long>,
        failed: Set<String>,
        nowMs: Long,
        windowMs: Long
    ): Set<String> = wanted.filter { key ->
        val at = succeededAtMs[key]
        // A future stamp (clock skew / restored backup)
        // is stale, never fresh-forever: now-at negative
        // used to pass the window check indefinitely.
        key in failed || at == null || at <= 0L ||
            at > nowMs || nowMs - at >= windowMs
    }.toSet()

    fun isFresh(
        wanted: Set<String>,
        succeededAtMs: Map<String, Long>,
        failed: Set<String>,
        nowMs: Long,
        windowMs: Long
    ): Boolean =
        staleRows(wanted, succeededAtMs, failed, nowMs, windowMs)
            .isEmpty()
}
