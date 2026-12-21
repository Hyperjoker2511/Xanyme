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
 *  - WHICH name must be fresh (patch6 reviewer P2): if
 *    cf_clearance was present before the session OR is
 *    present now, this is a Cloudflare gate and only a
 *    FRESH cf_clearance counts — a fresh DDoS-Guard
 *    cookie beside a still-stale cf_clearance must not
 *    auto-pass into another catalog 403. Only when no
 *    cf_clearance has ever been seen (a pure
 *    DDoS-Guard-style gate) does any fresh clearance
 *    name count.
 *  - A fresh clearance must then stay present, with the
 *    same value, on a loaded non-check page for
 *    [STABLE_MS] before the session may finish by
 *    itself. A check page reappearing (the verification
 *    loop), the fresh clearance vanishing, or its value
 *    ROTATING restarts that stability clock (patch6:
 *    a value seen for an instant has not held). A site
 *    that keeps rotating on a settled page still passes
 *    after [CONFIRMING_CAP_MS] of continuous confirming,
 *    so rotation can delay the pass, never deny it.
 *  - Watch-session earned (1.22.53 Patch 2): some
 *    sites save a watch session in the page's own
 *    storage only after an episode plays / its check
 *    passes there (AniChan shape: localStorage
 *    anichan_ws_n). The panel probes that storage and
 *    feeds [observe]'s sessionEarned. Since Patch 4
 *    it is an ADDITIONAL signal, never the sole pass:
 *    a session key standing in storage while the
 *    app's own road still gets the check is exactly
 *    the false pass the replay exists to catch.
 *  - Exact-target probe (patch 3): when the panel opened
 *    the exact failing embed/catalog page (not a
 *    homepage), that page itself loading clean — same
 *    host/path, no check page, no refusal status, held
 *    for the same stability window — counts beside
 *    the replay. The caller judges the probe shape
 *    (UnlockHostMarker.exactTargetProbePassed); a
 *    homepage with no check and no clearance still
 *    never passes.
 *  - True-pass replay (Patch 4, Phase B): when the
 *    exact failing request can be replayed safely
 *    ([observe]'s replayRequired), auto-pass needs
 *    the replay itself to have answered non-challenge
 *    through OkHttp with the captured cookies + exact
 *    UA (UnlockReplay judges). Page-finished and
 *    challenge-text-gone are not a pass. On a session
 *    door the earned session must ALSO stand (the
 *    replay alone cannot prove a storage session);
 *    on the homepage road fresh clearance or an
 *    earned session must stand beside the replay (a
 *    clean homepage alone proves nothing). Only the
 *    signed/single-use road (replayRequired false —
 *    replaying could burn the link) falls back to
 *    clearance / exact-probe, and even there a
 *    session alone never passes.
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

    private var stableFingerprints: Map<String, Set<Int>> =
        emptyMap()
    private var stableSinceMs: Long? = null
    private var confirmingSinceMs: Long? = null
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

    /** True when the last observation carried an
     *  eligible fresh clearance (the panel's cue to
     *  start the true-pass replay: the cookies that
     *  would be captured just changed). */
    var clearanceEligibleNow: Boolean = false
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
        pageLoaded: Boolean,
        exactTargetProbePassed: Boolean = false,
        sessionEarned: Boolean = false,
        // Patch 4 replay matrix (class doc): the panel
        // always passes these; the defaults keep the
        // signed-road fallback shape for older callers.
        replayPassed: Boolean = false,
        replayRequired: Boolean = false,
        replayExact: Boolean = false,
        sessionRequired: Boolean = false
    ): Phase {
        if (passed) return Phase.PASSED
        if (elapsedMs >= TIMEOUT_MS) timedOut = true
        // Fresh values per name (stale twins beside a
        // fresh value do not count, and their coming or
        // going is not a rotation).
        val freshFingerprints = clearanceFingerprints
            .mapValues { (name, values) ->
                values - staleFingerprints[name].orEmpty()
            }
            .filterValues { it.isNotEmpty() }
        // Cloudflare gate? cf_clearance seen stale or
        // current means only a fresh cf_clearance counts.
        val cfSeen = CF_CLEARANCE in staleFingerprints ||
            CF_CLEARANCE in clearanceFingerprints
        val clearanceEligible = if (cfSeen) {
            CF_CLEARANCE in freshFingerprints
        } else {
            freshFingerprints.isNotEmpty()
        }
        clearanceEligibleNow = clearanceEligible
        // Eligibility matrix (Patch 4):
        //  - Replay required: the replay's non-challenge
        //    answer is the pass proof. A session door
        //    also needs its earned session; the
        //    homepage road (replay not exact) also
        //    needs fresh clearance or an earned
        //    session beside the clean homepage.
        //  - Replay not required (signed/single-use
        //    exact link, never replayed): fresh
        //    clearance or the exact page probing clean,
        //    through the same stability window. A
        //    session alone still never passes — it
        //    needs clearance beside it.
        val eligible = if (replayRequired) {
            replayPassed &&
                (!sessionRequired || sessionEarned) &&
                (replayExact || clearanceEligible ||
                    sessionEarned)
        } else {
            clearanceEligible || exactTargetProbePassed ||
                (sessionEarned && clearanceEligible)
        }
        if (eligible && !challengePage && pageLoaded) {
            if (confirmingSinceMs == null) {
                confirmingSinceMs = elapsedMs
            }
            // Rotation restarts the stability clock: the
            // fresh fingerprint set must hold unchanged.
            if (stableSinceMs == null ||
                freshFingerprints != stableFingerprints
            ) {
                stableSinceMs = elapsedMs
                stableFingerprints = freshFingerprints
            }
            confirming = true
            val stableFor = elapsedMs - (stableSinceMs ?: elapsedMs)
            val confirmingFor =
                elapsedMs - (confirmingSinceMs ?: elapsedMs)
            if (stableFor >= STABLE_MS ||
                confirmingFor >= CONFIRMING_CAP_MS
            ) {
                passed = true
                return Phase.PASSED
            }
        } else {
            // Check page back (verification loop), fresh
            // clearance gone, stale-only, the wrong name
            // fresh on a Cloudflare gate, or page still
            // loading: whatever looked settled is not.
            stableFingerprints = emptyMap()
            stableSinceMs = null
            confirmingSinceMs = null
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
        stableFingerprints = emptyMap()
        stableSinceMs = null
        confirmingSinceMs = null
        confirming = false
    }

    companion object {
        /** Fresh clearance must hold this long on a loaded
         *  non-check page before auto-finish. */
        const val STABLE_MS = 5_000L

        /** Continuous confirming cap: fresh clearance on
         *  a loaded non-check page for this long passes
         *  even if its value kept rotating and the
         *  stability clock kept restarting. */
        const val CONFIRMING_CAP_MS = 20_000L

        private const val CF_CLEARANCE = "cf_clearance"

        /** Bounded generous wait for a looping check
         *  (owner's browser loop ran ~40 s): past this the
         *  panel says "still not passed" and leaves the
         *  choice to the viewer — no auto-close, no reload. */
        const val TIMEOUT_MS = 90_000L
    }
}
