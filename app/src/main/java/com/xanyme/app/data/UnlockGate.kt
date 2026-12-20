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
 * Rules now:
 *  - Clearance that was already there before this session
 *    started ([staleFingerprints], captured before the
 *    stale cookies are cleared) never counts as a pass,
 *    even if clearing it lags or misses a domain spelling.
 *    Only a clearance whose value CHANGED this session —
 *    freshly earned — counts.
 *  - A fresh clearance must then stay present, unchanged,
 *    on a loaded non-check page for [STABLE_MS] before
 *    the session may finish by itself. A check page
 *    reappearing (the verification loop), the clearance
 *    vanishing, or its value rotating all restart that
 *    stability window — capture happens only after true,
 *    settled success, never early.
 *  - No clearance ever appears (a gate with no known
 *    cookie, or a site that never challenges the WebView):
 *    the gate never auto-passes. After [TIMEOUT_MS] it
 *    reports [Phase.TIMED_OUT] so the panel can say so
 *    plainly; it still does not close or reload anything
 *    by itself (no hammering), and a late pass still wins.
 *  - Done before a pass is a two-step: first tap warns,
 *    second tap finishes anyway, honestly labelled. Done
 *    after a pass finishes at once.
 *
 * Fingerprints are hashes of cookie name=value pairs; the
 * values themselves never enter this class, a log, or a
 * diagnostic.
 */
class UnlockGate(
    private val staleFingerprints: Set<Int> = emptySet()
) {
    enum class Phase { VERIFYING, PASSED, TIMED_OUT }

    enum class DoneDecision { WARN, FINISH, FINISH_ANYWAY }

    private var stableFingerprint: Int? = null
    private var stableSinceMs: Long? = null
    private var passed = false
    private var warned = false

    /** True once a fresh clearance is being stability-
     *  checked (panel wording: "confirming it stays
     *  passed"), false while still plainly verifying. */
    var confirming: Boolean = false
        private set

    /**
     * One poll tick. [elapsedMs] is session age;
     * [clearanceFingerprint] hashes the clearance cookies
     * currently visible (null = none); [challengePage] is
     * the check page showing; [pageLoaded] is a page
     * finished loading and not currently loading.
     */
    fun observe(
        elapsedMs: Long,
        clearanceFingerprint: Int?,
        challengePage: Boolean,
        pageLoaded: Boolean
    ): Phase {
        if (passed) return Phase.PASSED
        val fresh = clearanceFingerprint != null &&
            clearanceFingerprint !in staleFingerprints
        if (fresh && !challengePage && pageLoaded) {
            if (stableFingerprint != clearanceFingerprint ||
                stableSinceMs == null
            ) {
                stableFingerprint = clearanceFingerprint
                stableSinceMs = elapsedMs
            }
            confirming = true
            if (elapsedMs - (stableSinceMs ?: elapsedMs) >= STABLE_MS) {
                passed = true
                return Phase.PASSED
            }
        } else {
            // Check page back (verification loop), clearance
            // gone or stale-only, or page still loading:
            // whatever looked settled is not settled.
            stableFingerprint = null
            stableSinceMs = null
            confirming = false
        }
        return if (elapsedMs >= TIMEOUT_MS) {
            Phase.TIMED_OUT
        } else {
            Phase.VERIFYING
        }
    }

    /** The viewer's Done tap, judged against the gate. */
    fun doneDecision(): DoneDecision = when {
        passed -> DoneDecision.FINISH
        !warned -> {
            warned = true
            DoneDecision.WARN
        }
        else -> DoneDecision.FINISH_ANYWAY
    }

    /** A manual Reload restarts the stability window (the
     *  page must settle again) but not the session clock
     *  or the stale set. */
    fun resetStability() {
        if (passed) return
        stableFingerprint = null
        stableSinceMs = null
        confirming = false
    }

    companion object {
        /** Fresh clearance must hold this long, unchanged,
         *  on a loaded non-check page before auto-finish. */
        const val STABLE_MS = 5_000L

        /** Bounded generous wait for a looping check
         *  (owner's browser loop ran ~40 s): past this the
         *  panel says "still not passed" and leaves the
         *  choice to the viewer — no auto-close, no reload. */
        const val TIMEOUT_MS = 90_000L
    }
}
