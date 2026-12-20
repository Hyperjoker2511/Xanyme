package com.xanyme.app.data

/**
 * The pass/fail decision for one WebView unlock session
 * (row 304, 2026-12-20). Pure logic, no Android: the panel
 * feeds it one observation per poll tick and obeys the
 * phase it returns.
 *
 * Why this exists: the old panel auto-closed the moment a
 * clearance cookie was merely PRESENT on a non-check page.
 * A stale clearance seeded from the jar (or left in
 * CookieManager by an earlier session) satisfied that on
 * the first 900 ms poll — the panel closed itself before
 * Cloudflare's real verification loop (owner's browser
 * evidence: success, then verifying again, ~40 s total)
 * had earned anything fresh, and the catalog replayed the
 * dead cookie into another HTTP 403.
 *
 * Freshness is PER COOKIE NAME (patch5 reviewer P1): the
 * old combined fingerprint hashed every clearance cookie
 * together, so a stale SUBSET (the jar held cf+ddg, only
 * the stale cf survived clearing) hashed differently and
 * read as fresh, and the panel's first-variant probe let
 * a stale www copy mask a fresh bare-host twin. Now the
 * panel merges every URL variant's cookies into
 * name -> value-fingerprints, and a name counts fresh
 * only when one of its current values differs from every
 * stale value seen for THAT name before the session.
 *
 * Rules:
 *  - Clearance that was already there before this session
 *    started ([staleFingerprints], captured before the
 *    stale cookies are cleared) never counts as a pass,
 *    even if clearing it lags or misses a domain spelling.
 *    Only a clearance value CHANGED this session — freshly
 *    earned — counts, judged name by name.
 *  - A fresh clearance must then stay present on a loaded
 *    non-check page for [STABLE_MS] before the session may
 *    finish by itself. A check page reappearing (the
 *    verification loop) or the fresh clearance vanishing
 *    restarts that stability window. Its value ROTATING
 *    does not: rotation is the site re-issuing what was
 *    already earned, capture reads the current value, and
 *    clearing the earned window for it only re-waits.
 *  - No clearance ever appears (a gate with no known
 *    cookie, or a site that never challenges the WebView):
 *    the gate never auto-passes. After [TIMEOUT_MS] it
 *    reports [Phase.TIMED_OUT] so the panel can say so
 *    plainly; it still does not close or reload anything
 *    by itself (no hammering), and a late pass still wins.
 *  - Done before a pass is a two-step: first tap warns,
 *    second tap finishes anyway, honestly labelled. Done
 *    after a pass finishes at once, and Done after the
 *    timeout ALSO finishes in one tap — the panel's
 *    timeout wording already told the viewer that tap
 *    tries anyway, so warning again would contradict it.
 *
 * Fingerprints are hashes of cookie name=value pairs; the
 * values themselves never enter this class, a log, or a
 * diagnostic.
 */
class UnlockGate(
    private val staleFingerprints: Map<String, Set<Int>> = emptyMap()
) {
    enum class Phase { VERIFYING, PASSED, TIMED_OUT }

    enum class DoneDecision { WARN, FINISH, FINISH_ANYWAY }

    private var stableNames: Set<String> = emptySet()
    private var stableSinceMs: Long? = null
    private var passed = false
    private var warned = false

    /** True once the bounded wait ran out without a pass;
     *  Done then finishes in one tap (see class doc). */
    var timedOut: Boolean = false
        private set

    /** True once a fresh clearance is being stability-
     *  checked (panel wording: "confirming it stays
     *  passed"), false while still plainly verifying. */
    var confirming: Boolean = false
        private set

    /**
     * One poll tick. [elapsedMs] is session age;
     * [clearanceFingerprints] maps each clearance cookie
     * name currently visible (merged across every URL
     * variant probed) to the fingerprints of its values;
     * [challengePage] is the check page showing;
     * [pageLoaded] is a page finished loading and not
     * currently loading.
     */
    fun observe(
        elapsedMs: Long,
        clearanceFingerprints: Map<String, Set<Int>>,
        challengePage: Boolean,
        pageLoaded: Boolean
    ): Phase {
        if (passed) return Phase.PASSED
        if (elapsedMs >= TIMEOUT_MS) timedOut = true
        val freshNames = clearanceFingerprints.entries
            .filter { (name, values) ->
                values.any { it !in staleFingerprints[name].orEmpty() }
            }
            .map { it.key }
            .toSet()
        if (freshNames.isNotEmpty() && !challengePage && pageLoaded) {
            // Rotation keeps the earned window: as long as
            // a name that was fresh stays fresh (whatever
            // value it now carries), the window that name
            // started keeps running.
            if (stableSinceMs == null ||
                freshNames.intersect(stableNames).isEmpty()
            ) {
                stableSinceMs = elapsedMs
            }
            stableNames = freshNames
            confirming = true
            if (elapsedMs - (stableSinceMs ?: elapsedMs) >= STABLE_MS) {
                passed = true
                return Phase.PASSED
            }
        } else {
            // Check page back (verification loop), fresh
            // clearance gone or stale-only, or page still
            // loading: whatever looked settled is not settled.
            stableNames = emptySet()
            stableSinceMs = null
            confirming = false
        }
        return if (timedOut) Phase.TIMED_OUT else Phase.VERIFYING
    }

    /** The viewer's Done tap, judged against the gate. */
    fun doneDecision(): DoneDecision = when {
        passed -> DoneDecision.FINISH
        timedOut || warned -> DoneDecision.FINISH_ANYWAY
        else -> {
            warned = true
            DoneDecision.WARN
        }
    }

    /** A manual Reload restarts the stability window (the
     *  page must settle again) but not the session clock
     *  or the stale set. */
    fun resetStability() {
        if (passed) return
        stableNames = emptySet()
        stableSinceMs = null
        confirming = false
    }

    companion object {
        /** Fresh clearance must hold this long on a loaded
         *  non-check page before auto-finish. */
        const val STABLE_MS = 5_000L

        /** Bounded generous wait for a looping check
         *  (owner's browser loop ran ~40 s): past this the
         *  panel says "still not passed" and leaves the
         *  choice to the viewer — no auto-close, no reload. */
        const val TIMEOUT_MS = 90_000L
    }
}
