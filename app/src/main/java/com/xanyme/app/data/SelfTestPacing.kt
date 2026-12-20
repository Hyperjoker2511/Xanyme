package com.xanyme.app.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex

/**
 * Background self-test pacing (row 307, 2026-12-20).
 *
 * The diagnosis (DIAG-NAV-LAG-GHOSTING-1.22.46): right after
 * an install/upgrade the four-leg probes ran 2-wide on the
 * phone while the viewer navigated — network + possible
 * WebView clearance work inside an extension competing with
 * composition and the Liquid-glass blur for the frame
 * budget. Mobile lag pre-existed 1.22.46; the install burst
 * just made it impossible to miss.
 *
 * Rules for BACKGROUND checks only (startup sweep, install /
 * pack / update checks). A manual "Test again" / "Check all"
 * tap is the viewer's own order and is never paced:
 *  - 1-wide globally: one background probe at a time across
 *    every caller (startup + install bursts cannot stack),
 *    phone and TV alike.
 *  - Idle first: a probe starts only after navigation has
 *    been quiet for [NAV_IDLE_MS] and any install quiet
 *    window ([INSTALL_QUIET_MS] from the install landing)
 *    has passed. Process start counts as an install-quiet
 *    window too, so the startup sweep waits for first
 *    frames instead of racing them.
 *  - Paused on drill/player pages: while Details, a source
 *    page or the player is in front, no new background
 *    probe starts (so no extension WebView-clearance work
 *    begins mid-navigation or mid-playback). A probe already
 *    running is not killed — its network legs cannot be
 *    paused safely — but the NEXT source waits for a tab /
 *    management page. Source-management pages (installed /
 *    sources / settings) are where checks belong and never
 *    pause them.
 *
 * The wait is cancellable; nothing is left in "Testing"
 * by pacing itself — that state is set by the probe when
 * it actually starts, and background callers never
 * pre-set it (patch6: a pre-set queued row stranded in
 * Checking… when its screen scope was cancelled).
 */
object SelfTestPacing {

    /** Navigation must be quiet this long before a probe. */
    const val NAV_IDLE_MS = 1_500L

    /** Quiet window after an install lands (and after
     *  process start) before the first background probe. */
    const val INSTALL_QUIET_MS = 3_000L

    private const val POLL_MS = 250L

    /** Route bases that pause background probes: content
     *  drill-ins and every player shape. Tab and
     *  source-management routes are absent on purpose. */
    private val PAUSE_ROUTES = setOf(
        "details", "sdetails", "source",
        "player", "playerx", "playerlocal"
    )

    @Volatile
    private var currentRouteBase: String = "home"

    @Volatile
    private var lastNavigationAtMs: Long = 0L

    @Volatile
    private var quietUntilMs: Long =
        System.currentTimeMillis() + INSTALL_QUIET_MS

    /** The 1-wide background gate, shared by every caller. */
    private val backgroundGate = Mutex()

    /** Pure route rule, pinned by the contract test. */
    fun pausesOn(routeBase: String): Boolean =
        routeBase.substringBefore('?').substringBefore('/') in
            PAUSE_ROUTES

    /** MainActivity reports every route change here. */
    fun noteNavigation(routeBase: String) {
        currentRouteBase = routeBase
        lastNavigationAtMs = System.currentTimeMillis()
    }

    /** An install/update/pack batch just landed: give the
     *  viewer a quiet window before probes start. */
    fun noteInstall() {
        val until = System.currentTimeMillis() + INSTALL_QUIET_MS
        if (until > quietUntilMs) quietUntilMs = until
    }

    /** Pure wait decision for one instant, pinned by the
     *  contract test: true when a background probe may
     *  start now. */
    fun mayStart(
        nowMs: Long,
        routeBase: String,
        lastNavigationAtMs: Long,
        quietUntilMs: Long
    ): Boolean =
        !pausesOn(routeBase) &&
            nowMs >= quietUntilMs &&
            nowMs - lastNavigationAtMs >= NAV_IDLE_MS

    /** Test-only: clear the process-start quiet window so
     *  the pacing contract runs without real waiting. */
    internal fun resetForTest() {
        currentRouteBase = "home"
        lastNavigationAtMs = 0L
        quietUntilMs = 0L
    }

    private fun mayStartNow(): Boolean = mayStart(
        System.currentTimeMillis(),
        currentRouteBase,
        lastNavigationAtMs,
        quietUntilMs
    )

    /**
     * Run one background check under the pacing rules:
     * wait for idle, then hold the 1-wide gate for the
     * whole probe. The idle wait re-checks after acquiring
     * the gate too — the viewer may have drilled in while
     * this source queued behind the previous probe — but
     * a probe that finds itself parked RELEASES the gate
     * while it waits (patch5 reviewer): holding it parked
     * on Details/player blocked every other background
     * check behind a wait that could last a whole viewing
     * session, even after the viewer returned to a page
     * where checks belong.
     */
    suspend fun <T> runBackground(block: suspend () -> T): T {
        while (true) {
            while (!mayStartNow()) delay(POLL_MS)
            if (backgroundGate.tryLock()) {
                try {
                    if (mayStartNow()) return block()
                } finally {
                    backgroundGate.unlock()
                }
            }
            delay(POLL_MS)
        }
    }
}
