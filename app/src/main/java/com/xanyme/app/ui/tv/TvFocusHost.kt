package com.xanyme.app.ui.tv

import android.os.SystemClock
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.trackFocusGate
import kotlinx.coroutines.delay

/**
 * The two-ways invariant, as machinery (1.17.10 — the
 * nav-trap round; design: SIFT-GEMINI-NAVTRAP-2026-12-10).
 *
 * The owner's standard, in his words: "It should be easy
 * two ways, not stuck" — rail → any section and section →
 * rail, at cold start and after any return, never stuck.
 * Three independent failures aligned into the trap this
 * replaces: entry claims waited on a Boolean attach flag
 * that overlapping placements could switch off under the
 * live node (now the counted [FocusGate]); when a claim
 * failed, the only road from the rail into a page was the
 * framework's GEOMETRIC search, which the focused rail
 * item — expanded into its labelled pill, its right edge
 * level with Home Play's — could disqualify outright; and
 * pressing OK on the already-selected rail item was a
 * genuine no-op, so the rail had no "enter the page"
 * action at all.
 *
 * The invariant's shape, one mechanism per direction:
 *  - Every TV tab page is wrapped in a [TvPageFocusHost]:
 *    a focusGroup whose ENTER is wired (never geometric)
 *    to the page's own choice — the control the viewer
 *    last used there, else the page's entry target, else
 *    its always-composed fallback anchor — and whose EXIT
 *    Left is wired to the rail item for the current route.
 *  - The rail's Right is wired to the active page's host
 *    gate through [TvShellFocusCoordinator], attach-aware
 *    ([FocusGate.requesterOrDefault]) like every link in
 *    the app since 1.17.7, so it can never name an
 *    unattached requester.
 *  - Each page entry runs ONE bounded, user-cancelable
 *    entry claim (see [TvPageFocusHost]): it stands down
 *    the moment the viewer touches the rail, and reports
 *    its OBSERVED outcome — the page's Diagnostics witness.
 *  - Re-selecting the rail item of the page already showing
 *    re-runs that page's claim (a fresh entry token), so
 *    the rail always has a working "enter the page" press.
 */

/** Which rung of the host's ladder a delivered claim landed on. */
enum class TvClaimTargetKind { PREFERRED, LAST_FOCUSED, FALLBACK, HOST }

/**
 * Why focus is entering a page. RESTORE is the stable
 * rule (Right from the rail, a tab return, recovery):
 * same row, same item. FRESH_TOP is the owner's OK-on-
 * Home rule: pressing Centre on the Home door always
 * lands on the hero / page top, never the deep row the
 * viewer left — Right is the restore road, OK is fresh.
 */
enum class TvEnterIntent { RESTORE, FRESH_TOP }

/** How long one ladder rung may be tried without focus
 *  landing before it is spent for this token and the
 *  ladder falls through to the next rung. An attached
 *  but unlandable gate (canFocus off, a Cancel link, a
 *  disabled/clipped stop) used to hold the ladder until
 *  the whole claim deadline — preferred/fallback were
 *  never tried, focus stayed nowhere, and only going
 *  to another page reset it. */
private const val TV_RUNG_BUDGET_MS = TV_CLAIM_RUNG_BUDGET_MS

/** A claim running this long with focus still nowhere
 *  is spent: recovery preempts it instead of standing
 *  down behind it (see tvShouldRecoverFocus). */
private const val TV_CLAIM_SPENT_MS = 900L

/** How a page's entry claim ended — always an observation, never an intention. */
enum class TvClaimOutcomeKind { DELIVERED, TIMEOUT, CANCELLED }

data class TvClaimOutcome(
    val kind: TvClaimOutcomeKind,
    val target: TvClaimTargetKind?,
    /** The gate the delivered claim landed on (null unless DELIVERED). */
    val targetGate: FocusGate? = null
)

/**
 * The shell's focus coordinator: one counted gate per rail
 * item, the host registrations by route, the monotonic
 * entry token, and the deduped Diagnostics probe sink.
 * Held by TvShell and provided to the tab pages through
 * [LocalTvShellFocus]. Route is truth and rail keys are
 * explicit — see TvNavLogic for the state machine and
 * the root cause it replaces.
 *
 * The token discipline: a token is minted on every route
 * change and on re-selecting the active rail item. A page's
 * entry claim runs for the token current at its entry; any
 * D-pad press ON THE RAIL marks that token user-cancelled,
 * and the claim stands down at its next check — the claim
 * can never fight the viewer for focus, and there is no
 * background process re-stealing it later.
 */
class TvShellFocusCoordinator {

    /** (stage, summary, detail) — wired by TvShell to Diagnostics. */
    var probeSink: (String, String, String) -> Unit = { _, _, _ -> }

    private val railGates: Map<String, FocusGate> =
        TV_RAIL_ITEMS.associate { it.route to FocusGate() }

    /** The rail item's gate for [route] (Home's for an unknown route). */
    fun railGateFor(route: String): FocusGate =
        railGates[route] ?: railGates.getValue("home")

    fun railGateAt(index: Int): FocusGate =
        railGates.getValue(TV_RAIL_ITEMS[index].route)

    /** Bumped on every route change and every re-select of the active item. */
    var entryToken: Int by mutableStateOf(0)
        private set

    /** When [entryToken] was minted (duplicate-enter
     *  grace: a claim effect that has not started yet
     *  still counts as the same entry). */
    var tokenMintedAtMs: Long = SystemClock.uptimeMillis()
        private set

    private var userRailToken: Int = -1

    // The token whose grace/restore waits a viewer's
    // press has forced to the fallback/host rung (see
    // tvForceFallbackOnPress). Token-scoped: a fresh
    // mint never inherits a previous entry's force.
    private var forceFallbackToken: Int = -1

    fun isForceFallback(token: Int): Boolean =
        forceFallbackToken == token && token > 0

    /** Force [route]'s running claim to its fallback
     *  now (shell recovery press / focus-loss): same
     *  token, same deadline, no fresh grace. */
    fun forceFallback(route: String) {
        if (entryIntentRoute == route && entryToken > 0 &&
            !activePageHasFocus
        ) {
            forceFallbackToken = entryToken
        }
    }

    // Host registrations by route (see registerActivePage):
    // the CURRENT route's registration is the active host;
    // any other route's registration is inert however it
    // arrived. Declared here, filled below.
    private class HostRegistration(val gate: FocusGate, val seq: Int)
    // A STACK per route, not a single slot: a same-route
    // host swap (empty/body) can compose the new host
    // before the old disposes, and if the new one then
    // leaves first, the still-composed old host must
    // become active again — with a single slot its
    // registration was overwritten and never re-ran,
    // leaving the route hostless (Right/recovery dead)
    // until another page reset things. The active host
    // is the stack's top.
    private val hostByRoute =
        mutableMapOf<String, MutableList<HostRegistration>>()

    /** The showing route, when its host is registered. */
    val activeRoute: String?
        get() = currentRoute?.takeIf { hostRegisteredFor(it) }

    /** Whether [route]'s host is registered (recovery input). */
    fun hostRegisteredFor(route: String): Boolean =
        hostByRoute[route]?.isNotEmpty() == true

    private fun activeHost(route: String): HostRegistration? =
        hostByRoute[route]?.lastOrNull()

    /** Whether an entry claim is running for [route]. */
    fun claimInFlight(route: String): Boolean =
        claimInFlightFor(route)

    // Enter intent (owner: OK Home = hero/top fresh,
    // Right = restore same row/item). [pendingFreshRoute]
    // is armed by Centre on a door for ANOTHER page
    // (no token minted yet — minting while the old page
    // still shows would re-run ITS claim and steal focus
    // back off the rail before navigation lands); the
    // route change consumes it. Same-route Centre and
    // Right mint immediately through [requestEnter].
    var entryIntent: TvEnterIntent by mutableStateOf(TvEnterIntent.RESTORE)
        private set
    /** How the current token was minted (arrival law). */
    var entryOrigin: TvClaimOrigin by
        mutableStateOf(TvClaimOrigin.ARRIVAL)
        private set
    private var entryIntentRoute: String? = null
    private var pendingFreshRoute: String? = null

    fun intentFor(route: String): TvEnterIntent =
        if (entryIntentRoute == route) entryIntent else TvEnterIntent.RESTORE

    /** Centre on another page's door that must open fresh (Home). */
    fun armFreshTop(route: String) {
        pendingFreshRoute = route
    }

    // Claim-in-flight witness (reviewer P1: OK-Home fresh
    // race / idempotent token). One claim loop runs per
    // token; a duplicate enter for the SAME route+intent
    // while that loop is running (fast double OK, Right
    // re-press, shell effect re-run) must not mint a new
    // token — minting reset the deadline, the fresh-top
    // once-guard and the delivered/cancelled witnesses
    // under the running claim, so the two claims raced
    // and the later one could steal back off the rail.
    // The run id makes begin/end safe across effect
    // restarts: a cancelled loop's finally can never clear
    // its replacement's witness.
    private var claimRunSeq: Int = 0
    private var claimInFlightRun: Int = 0
    private var claimInFlightRoute: String? = null
    private var claimInFlightToken: Int = -1
    private var claimStartedAtMs: Long = 0L
    // The spent clock's own record (see beginClaim):
    // survives endClaim so an effect restart under the
    // same token keeps the claim's original start.
    private var claimClockRoute: String? = null
    private var claimClockToken: Int = -1
    private var claimClockStartedAtMs: Long = 0L

    internal fun beginClaim(route: String, token: Int): Int {
        val run = ++claimRunSeq
        // An effect restart under the SAME route+token
        // (gate-identity churn: Home's hero rotation,
        // data republishes, first-row entry re-report)
        // is the same claim, not a new one — its spent
        // clock must NOT restart with it. Resetting it
        // per restart kept a stuck claim "live" forever
        // in spent terms, so shell key recovery and a
        // rail re-press both stood down behind it
        // indefinitely on exactly the page that churns
        // most. Only a genuinely new token starts a
        // fresh clock.
        // The clock lives beside the in-flight witness,
        // not inside it: a restart's old finally can
        // clear the witness before the new run begins,
        // and the clock must survive that ordering too.
        if (claimClockRoute != route ||
            claimClockToken != token ||
            claimClockStartedAtMs == 0L
        ) {
            claimClockRoute = route
            claimClockToken = token
            claimClockStartedAtMs =
                SystemClock.uptimeMillis()
        }
        claimInFlightRun = run
        claimInFlightRoute = route
        claimInFlightToken = token
        claimStartedAtMs = claimClockStartedAtMs
        return run
    }

    internal fun endClaim(run: Int) {
        if (claimInFlightRun == run) {
            claimInFlightRun = 0
            claimInFlightRoute = null
            claimInFlightToken = -1
            claimStartedAtMs = 0L
        }
    }

    /** Whether [route]'s running claim has outlived its
     *  spent threshold — recovery may preempt it. The
     *  clock is the token's original claim start: an
     *  effect restart on gate churn does not restart
     *  it (see beginClaim), so churn cannot keep a
     *  stuck claim "live" past the threshold. */
    fun claimSpent(route: String): Boolean =
        claimInFlightFor(route) && claimStartedAtMs != 0L &&
            SystemClock.uptimeMillis() - claimStartedAtMs >
            TV_CLAIM_SPENT_MS

    private fun claimInFlightFor(route: String): Boolean =
        claimInFlightRoute == route &&
            claimInFlightToken == entryToken

    /** Same route+intent, undelivered, uncancelled, and
     *  either still claiming or minted a beat ago (the
     *  claim effect has not started yet): a duplicate
     *  enter is the same entry, not a new one. */
    private fun isDuplicateEnter(
        route: String,
        intent: TvEnterIntent
    ): Boolean = tvIsDuplicateEnter(
        entryToken = entryToken,
        entryRoute = entryIntentRoute,
        entryIntent = entryIntent,
        route = route,
        intent = intent,
        delivered = claimDeliveredFor(route, entryToken),
        cancelledByUser = wasCancelledByUserRailInput(entryToken),
        claimInFlight = claimInFlightFor(route),
        tokenAgeMs = SystemClock.uptimeMillis() - tokenMintedAtMs
    )

    /** Mint an entry token for [route] with [intent]
     *  (idempotent for a duplicate enter — see above; a
     *  press after the claim settled or timed out mints
     *  afresh, so re-entering from the rail always works). */
    fun requestEnter(route: String, intent: TvEnterIntent) {
        // Re-press forces, never re-mints (1.23.13
        // Home freeze): a duplicate enter behind a
        // live/spent claim ends that claim's grace and
        // restore-pending waits at once — the fallback
        // (or host Default onto attached rows) lands
        // this frame through the enter lambda / claim
        // loop, on the SAME token and deadline. The
        // old roads spent the press (duplicate-suppress
        // behind a live claim) or minted a fresh long
        // grace (preempt), so pressing again never
        // shortened the freeze. An attached preferred
        // rung still wins; focus in the page is left
        // exactly where it is.
        if (isDuplicateEnter(route, intent)) {
            // First explicit press behind an ARRIVAL
            // claim is not a re-press: the viewer never
            // asked for the arrival's short grace, so
            // honour/upgrade the running claim to
            // explicit — same token, same mint/deadline,
            // same restore/same-place target — instead
            // of forcing the fallback past the place
            // they asked to return to. A further press
            // (now behind an explicit claim), a spent
            // claim, or an already-forced one still
            // forces below.
            if (tvUpgradeArrivalOnExplicitPress(
                    origin = entryOrigin,
                    duplicateEnter = true,
                    claimSpent = claimSpent(route),
                    forceFallbackAlready =
                        isForceFallback(entryToken)
                )
            ) {
                entryOrigin = TvClaimOrigin.EXPLICIT
                pendingFreshRoute = null
                pendingSuppressRoute = null
                return
            }
            if (tvForceFallbackOnPress(
                    duplicateEnter = true,
                    claimInFlight = claimInFlightFor(route),
                    pageFocusObserved = activePageHasFocus
                )
            ) {
                forceFallbackToken = entryToken
            }
            pendingFreshRoute = null
            return
        }
        entryIntentRoute = route
        entryIntent = intent
        entryOrigin = TvClaimOrigin.EXPLICIT
        pendingFreshRoute = null
        // Any mint consumes a pending rail-suppress
        // (review P1): an explicit enter is the viewer's
        // latest word, and a suppress left armed would
        // cancel a later, unrelated arrival.
        pendingSuppressRoute = null
        entryToken++
        tokenMintedAtMs = SystemClock.uptimeMillis()
    }

    /**
     * Recovery entry: focus is NOWHERE (neither rail nor
     * page), so mint afresh even when a claim is already
     * in flight for this route+intent — that claim is
     * spent, and the duplicate-enter guard must not let
     * it spend the recovery too. Minting changes the
     * token, which cancels the spent claim's effect; its
     * run-guarded endClaim cannot clear the new claim's
     * witness. If focus is in fact somewhere (a stale
     * recovery event), this is an ordinary enter and
     * the duplicate guard applies as usual.
     */
    fun requestRecoveryEnter(route: String) {
        if (railFocused || activePageHasFocus) {
            requestEnter(route, TvEnterIntent.RESTORE)
            return
        }
        // A claim already running IS the recovery road:
        // force its fallback now instead of minting a
        // fresh token with a fresh long grace behind
        // it (press after press restarting the wait).
        // Only with no claim running does recovery mint
        // — and a capped page bounds that mint too.
        if (claimInFlightFor(route) &&
            entryIntentRoute == route
        ) {
            forceFallback(route)
            return
        }
        entryIntentRoute = route
        entryIntent = TvEnterIntent.RESTORE
        entryOrigin = TvClaimOrigin.RECOVERY
        pendingFreshRoute = null
        pendingSuppressRoute = null
        entryToken++
        tokenMintedAtMs = SystemClock.uptimeMillis()
    }

    /**
     * Timeout/cancel landing: a claim that ended
     * without landing and left focus NOWHERE puts
     * focus on the showing route's rail door at once
     * — never ownerless, never an auto-retry mint
     * with another grace. The viewer's next Right is
     * a fresh bounded explicit entry. False when
     * focus already has an owner (rail/page/outside
     * control/overlay) or the route moved on.
     */
    fun landRailAfterTimeout(
        route: String,
        token: Int,
        externalFocusHeld: Boolean = false
    ): Boolean {
        if (currentRoute != route || token != entryToken) {
            return false
        }
        if (tvTimeoutLanding(
                railFocused = railFocused,
                pageFocused = activePageHasFocus,
                externalFocusHeld = externalFocusHeld ||
                    this.externalFocusHeld,
                overlayOpen = overlayOpen
            ) != TvTimeoutLanding.RAIL
        ) {
            return false
        }
        return railGateFor(route).tryRequestFocus()
    }

    /** Rail-driving press with focus nowhere: cancel
     *  the running claim and land the rail door, so
     *  Up/Down/Left always has an owner to move from
     *  instead of minting a recovery grace. */
    fun cancelClaimAndLandRail(
        route: String,
        railRoute: String = route
    ): Boolean {
        markUserRailInput()
        if (railFocused || activePageHasFocus ||
            externalFocusHeld || overlayOpen
        ) {
            return false
        }
        return railGateFor(railRoute).tryRequestFocus()
    }

    // No rail-open flag (1.22.21 root-cause round): the
    // rail's doors are always focusable and every rail
    // key is explicit (TvNavLogic), while the page
    // host's exit intercepts every boundary direction
    // (Left to the current door, the rest stay) — so
    // content focus can never geometrically jump to a
    // rail door, and no remembered open/closed flag
    // can stick and trap the viewer off the rail.

    // A same-window overlay over the active page (Home's
    // poster-actions / trailer): the entry claim must
    // not steal behind it. Dialog-window overlays are
    // already covered by the window-focus guard. The
    // flag is cleared on route change away from its
    // route and on host unregister, so it can never
    // stick and block recovery (the old trap).
    var overlayOpen: Boolean by mutableStateOf(false)
        private set
    private var overlayRoute: String? = null

    fun noteOverlay(route: String, open: Boolean) {
        if (open) {
            overlayRoute = route
            overlayOpen = true
        } else if (overlayRoute == route) {
            overlayRoute = null
            overlayOpen = false
        }
    }

    // Deliberate outside control holding focus (a
    // page's pill/sibling control): the shell's
    // focus-nowhere press road and the timeout rail
    // landing must treat it as an owner, never steal
    // from it. Cleared on route change away and on
    // host unregister, like the overlay flag.
    var externalFocusHeld: Boolean by mutableStateOf(false)
        private set
    private var externalFocusRoute: String? = null

    fun noteExternalFocus(route: String, held: Boolean) {
        if (held) {
            externalFocusRoute = route
            externalFocusHeld = true
        } else if (externalFocusRoute == route) {
            externalFocusRoute = null
            externalFocusHeld = false
        }
    }

    /**
     * The bounds of the rail item that most recently held
     * focus, in window px — the Rank-1 witness: on a claim
     * timeout the Diagnostics line records this rect beside
     * the claim's target state, so the box itself shows
     * whether the expanded pill's right edge stood past the
     * page control the claim was reaching for.
     */
    var lastFocusedRailBounds: Rect? = null
        private set

    fun noteRailItemFocused(bounds: Rect) {
        lastFocusedRailBounds = bounds
    }

    /**
     * The route actually showing — the shell's truth
     * (1.22.21 root-cause round). Set by the shell on
     * every recomposition ([noteCurrentRoute]) and on
     * every route change ([onRouteChanged]); host
     * registrations, entry claims and recovery all
     * answer to it, never to whichever host registered
     * last. Null only before the shell first composes.
     */
    var currentRoute: String? = null
        private set

    /** Idempotent route witness (no token minted): the
     *  shell calls this after every composition so the
     *  coordinator's truth never lags an effect order.
     *  Leaving an overlay's route clears its flag. */
    fun noteCurrentRoute(route: String) {
        if (currentRoute == route) return
        currentRoute = route
        if (overlayRoute != null && overlayRoute != route) {
            overlayRoute = null
            overlayOpen = false
        }
        if (externalFocusRoute != null &&
            externalFocusRoute != route
        ) {
            externalFocusRoute = null
            externalFocusHeld = false
        }
    }

    fun onRouteChanged(route: String) {
        noteCurrentRoute(route)
        // Idempotent (reviewer P1): the shell effect can
        // re-run for the route already showing (shell
        // recreate, duplicate destination emission) while
        // its entry claim is still in flight. Minting
        // again overwrote a pending FRESH_TOP intent with
        // RESTORE (the armed fresh was already consumed)
        // and reset every witness under the running claim
        // — the OK-Home fresh race. The same route with a
        // live claim is the same entry; a route change
        // away and back mints through the other route's
        // token, so returns still claim.
        if (pendingFreshRoute == null &&
            isDuplicateEnter(route, entryIntent)
        ) {
            // No mint here, so a suppress armed for a
            // DIFFERENT route still belongs to that
            // route's coming arrival — keep it. One
            // armed for THIS route cancels the claim
            // already in flight.
            if (pendingSuppressRoute == route) {
                pendingSuppressRoute = null
                userRailToken = entryToken
            }
            return
        }
        // Any arrival mint consumes the pending
        // suppress (review P1): only a match cancels
        // this token; a stale suppress for another
        // route must not survive to cancel that
        // route's next, unrelated arrival.
        val suppressThisArrival =
            pendingSuppressRoute == route
        pendingSuppressRoute = null
        if (suppressThisArrival) {
            // The viewer kept driving the rail during
            // the switch: this arrival token is born
            // user-cancelled, focus stays on the rail.
            userRailToken = entryToken + 1
        }
        entryIntent = if (pendingFreshRoute == route) {
            TvEnterIntent.FRESH_TOP
        } else {
            TvEnterIntent.RESTORE
        }
        entryIntentRoute = route
        entryOrigin = TvClaimOrigin.ARRIVAL
        pendingFreshRoute = null
        entryToken++
        tokenMintedAtMs = SystemClock.uptimeMillis()
    }

    /**
     * Right from the rail, explicit (never geometry, never
     * only the focusProperties link): mint a RESTORE entry
     * token AND try the active host same-frame. The token
     * is the registration-race guard — if the page host
     * has not registered yet (mid-transition, the old
     * page's host already gone), the claim runs when it
     * registers under this token; if the host enter
     * Cancelled because every named gate is detached
     * (Home scrolled deep: hero and first row both out of
     * composition), the claim ladder scroll-restores the
     * last row instead of stranding the viewer on the
     * rail. Right never marks the token user-cancelled.
     */
    fun enterActivePageFromRail(currentRoute: String) {
        // Actual current route only (1.22.21): a stale host
        // registration from the previous page must never
        // mint/claim for its old door while another page
        // shows (History/Search, Downloads/Home mismatch).
        requestEnter(currentRoute, TvEnterIntent.RESTORE)
        activeHost(currentRoute)?.gate?.tryRequestFocus()
    }

    /** Same-frame enter attempt, only for [route]'s own host. */
    fun tryEnterActivePage(route: String): Boolean =
        activeHost(route)?.gate?.tryRequestFocus() ?: false

    /** Any D-pad press on the rail cancels the current token's pending claim. */
    fun markUserRailInput() {
        userRailToken = entryToken
    }

    // Pending-cancel (1.22.73, TV audit P0-1): rail
    // Up/Down/Left DURING a tab curtain/veil means
    // "keep driving the rail" — but the arrival token
    // is only minted at settle, after that press, so
    // cancelling the current token missed it and the
    // claim yanked focus off the rail mid-drive.
    private var pendingSuppressRoute: String? = null

    fun suppressNextArrival(route: String) {
        pendingSuppressRoute = route
    }

    fun clearSuppressArrival(route: String) {
        if (pendingSuppressRoute == route) {
            pendingSuppressRoute = null
        }
    }

    fun wasCancelledByUserRailInput(token: Int): Boolean =
        userRailToken == token

    // Host registration, route-truth shape (1.22.21
    // root-cause round): registrations live in a map
    // BY ROUTE, each with a generation. The active host
    // is by definition the showing route's registration
    // — a leaving page registering late, a same-route
    // empty/body host swap, or a stale host surviving a
    // transition can never overwrite or clear the live
    // host, because it writes only its own route's slot
    // and unregisters only its own generation. The old
    // single active-host slot was last-writer-wins:
    // whichever host registered last owned Right/claim/
    // recovery for every door, which is the
    // History-shows-Search / Downloads-shows-Home class.
    private var registrationSeq: Int = 0
    // Snapshot state: hosts read this in composition, so
    // a registration change recomposes them and the
    // claim effect's isActive key flips — a host that
    // stood down as inactive claims the moment it
    // becomes its route's registered host.
    private var registrationTick: Int by mutableStateOf(0)

    /** Whether the showing page's host observes focus
     *  inside it — derived from the host gate's own
     *  focused flag (cleared on detach), arbitrated
     *  against the rail gates' own flags: one focus,
     *  and a rail door observably holding it outranks
     *  a host Boolean gone stale when its focused
     *  node was disposed under it (the Home trap —
     *  see tvPageFocusObserved). */
    val activePageHasFocus: Boolean
        get() = tvPageFocusObserved(
            pageHasFocus = false,
            hostGateFocused = currentRoute?.let {
                activeHost(it)?.gate?.isFocused
            } == true,
            railFocused = railFocused
        )

    internal fun registerActivePage(route: String, gate: FocusGate): Int {
        val seq = ++registrationSeq
        hostByRoute.getOrPut(route) { mutableListOf() } +=
            HostRegistration(gate, seq)
        registrationTick++
        // Stale-gate prune (idle/time degradation): a
        // last-focused gate from a previous visit that is
        // detached with no live restore can never land —
        // it only held the ladder in grace/restore waits.
        // The page's identity memory (Home's row/poster
        // record) is the cross-visit return path.
        val last = lastFocusedByRoute[route]
        if (last != null && !last.isAttached && !last.hasLiveRestore) {
            lastFocusedByRoute.remove(route)
        }
        return seq
    }

    internal fun unregisterActivePage(route: String, gate: FocusGate, seq: Int) {
        val stack = hostByRoute[route]
        if (stack != null &&
            stack.removeAll { it.seq == seq && it.gate === gate }
        ) {
            if (stack.isEmpty()) hostByRoute.remove(route)
            registrationTick++
        }
        if (overlayRoute == route) noteOverlay(route, false)
        if (externalFocusRoute == route) {
            noteExternalFocus(route, false)
        }
    }

    internal fun isActiveHost(route: String, gate: FocusGate, seq: Int): Boolean {
        // Read the tick so composition subscribes to
        // registration changes (see above).
        registrationTick
        val current = activeHost(route)
        return current != null && current.seq == seq &&
            current.gate === gate
    }

    // ── Place memory (1.22.15, owner: "all pages suddenly
    // goes to nav bar, forgets page/place"). The host's
    // last-focused gate used to live in the host's own
    // remember(route): navigating to another tab disposed
    // the host and the place with it, and the claim ladder
    // preferred the page's entry target over the last
    // control anyway. The coordinator (shell-lifetime)
    // now holds each route's last-focused gate, which
    // token's claim already delivered there, and whether
    // the rail currently holds focus — the three facts the
    // host needs to return to the same place and to never
    // steal focus back from a viewer driving the rail.
    private val lastFocusedByRoute = mutableMapOf<String, FocusGate>()
    private val deliveredTokenByRoute = mutableMapOf<String, Int>()

    fun noteLastFocused(route: String, gate: FocusGate) {
        lastFocusedByRoute[route] = gate
    }

    fun lastFocusedFor(route: String): FocusGate? =
        lastFocusedByRoute[route]

    fun noteClaimDelivered(route: String, token: Int) {
        deliveredTokenByRoute[route] = token
        // A delivered fresh-top entry is spent: later
        // effect re-runs / recovery for this route restore
        // the place the viewer is now actually at.
        if (entryIntentRoute == route &&
            entryIntent == TvEnterIntent.FRESH_TOP
        ) {
            entryIntent = TvEnterIntent.RESTORE
        }
    }

    fun clearLastFocused(route: String) {
        lastFocusedByRoute.remove(route)
    }

    /** Clear [route]'s place memory only if it still
     *  names [gate] — the poisoned-rung clear: a
     *  last-focused gate that proved unlandable must
     *  not be re-tried by the next claim, but a newer
     *  place the viewer reached meanwhile stands. */
    fun clearLastFocusedIf(route: String, gate: FocusGate) {
        if (lastFocusedByRoute[route] === gate) {
            lastFocusedByRoute.remove(route)
        }
    }

    fun claimDeliveredFor(route: String, token: Int): Boolean =
        deliveredTokenByRoute[route] == token

    // ── Claim window (reviewer P1: deadline must not
    // extend on churn). The deadline/grace for a token
    // are computed ONCE, on its claim's first run, and
    // stored here; gate-identity churn restarting the
    // claim effect (data republishes, hero rotation)
    // reads the stored window back instead of pushing
    // effectStart+600/900 further out every restart —
    // frequent churn used to keep a stale claim alive
    // (and the fallback blocked) indefinitely. The one
    // allowed change is a single upgrade: a preferred /
    // fresh target that only appears mid-token earns the
    // long window once; toggling gates after that
    // changes nothing.
    private class ClaimWindow(
        val token: Int,
        var deadlineMs: Long,
        var graceDeadlineMs: Long,
        var longWindow: Boolean
    )

    private val claimWindows = mutableMapOf<String, ClaimWindow>()

    /** (deadline, preferred-grace deadline) for [token]
     *  on [route], fixed at the token's first claim run. */
    internal fun claimWindowFor(
        route: String,
        token: Int,
        hasPreferred: Boolean
    ): Pair<Long, Long> {
        val now = SystemClock.uptimeMillis()
        val existing = claimWindows[route]
        if (existing == null || existing.token != token) {
            val claimStart = minOf(now, tokenMintedAtMs)
            val window = ClaimWindow(
                token = token,
                deadlineMs = maxOf(
                    claimStart + if (hasPreferred) 2_600L else 600L,
                    now + 600L
                ),
                graceDeadlineMs = maxOf(
                    claimStart + 2_500L, now + 900L
                ),
                longWindow = hasPreferred
            )
            claimWindows[route] = window
            return window.deadlineMs to window.graceDeadlineMs
        }
        if (hasPreferred && !existing.longWindow) {
            existing.longWindow = true
            existing.deadlineMs = maxOf(
                existing.deadlineMs,
                tokenMintedAtMs + 2_600L,
                now + 600L
            )
            existing.graceDeadlineMs = maxOf(
                existing.graceDeadlineMs,
                tokenMintedAtMs + 2_500L,
                now + 900L
            )
        }
        return existing.deadlineMs to existing.graceDeadlineMs
    }

    /**
     * Bumped on every rail item focus GAIN. A row restore
     * captures it when invoked and only claims focus if it
     * is unchanged when the row lands — the viewer pressing
     * Up/Down on the rail meanwhile (a new item gains
     * focus) cancels the steal; Right (enter, focus stays)
     * does not.
     */
    var railFocusGeneration: Int = 0
        private set

    // The gates' own focused flags are the ONLY witness
    // (1.22.18, hardened): a count leaks upward every
    // time a focused rail node is disposed without its
    // focus-loss callback (route to Details/player, idle
    // recreate), and any count-based reading eventually
    // sticks. A detached gate reports not-focused, so
    // this can neither stick true nor leak.
    val railFocused: Boolean
        get() = railGates.values.any { it.isFocused }

    fun noteRailFocusChanged(focused: Boolean) {
        // Generation only (the row-restore steal guard).
        // No count, no open flag: railFocused derives
        // from the gates themselves, and the doors are
        // always focusable with explicit keys.
        if (focused) railFocusGeneration++
    }

    // ── Diagnostics probes (deduped: the same key inside its
    // window is recorded once, so a probe can never flood
    // the store while the viewer is driving the app).
    private val probeTimes = mutableMapOf<String, Long>()

    fun probeDeduped(
        key: String,
        stage: String,
        summary: String,
        detail: String,
        windowMs: Long = 10_000L
    ) {
        val now = System.currentTimeMillis()
        val last = probeTimes[key]
        if (last != null && now - last < windowMs) return
        if (probeTimes.size > 64) probeTimes.clear()
        probeTimes[key] = now
        probeSink(stage, summary, detail)
    }
}

/** The coordinator for the composition (TV tab pages read it; null off the TV shell). */
val LocalTvShellFocus = compositionLocalOf<TvShellFocusCoordinator?> { null }

/**
 * The focus-gain reporter a [TvPageFocusHost] hands its
 * content: a page's main controls call it with their gate
 * when they gain focus, and the host remembers the gate as
 * the page's last-focused control (the first rung of its
 * enter ladder). Provided as a local so deeply-nested
 * controls can report without threading a callback through
 * every signature; the host's content lambda receives the
 * same reporter for direct use.
 */
val LocalTvFocusReporter = compositionLocalOf<((FocusGate) -> Unit)?> { null }

/**
 * One TV tab page, wrapped (1.17.10). The host is a
 * focusGroup Box around the page's content:
 *
 *  - ENTER (focus arriving from outside the group — the
 *    rail's wired Right, or the group's own requester being
 *    claimed): last-focused gate → [preferredTargetGate] →
 *    [fallbackAnchorGate] → the framework default inside
 *    the group, each rung attach-aware.
 *  - EXIT Left (directional search inside the page reaches
 *    its left boundary): the rail item for [route]. Other
 *    directions keep the framework default.
 *  - THE ENTRY CLAIM: on entry (and on every fresh token
 *    for this route — a re-select), one bounded loop
 *    (frame-paced; ~600 ms, or up to ~2.6 s while a named
 *    preferred target is still composing — the fallback
 *    anchor is never claimed ahead of content that is
 *    merely late) tries the ladder's rungs in
 *    order — preferred, last-focused, fallback, the host
 *    gate itself — until the page OBSERVES focus inside
 *    itself (the group's own hasFocus). It stands down
 *    untouched if the window is unfocused, the page already
 *    holds focus, or the viewer used the rail for this
 *    token. Its outcome is reported through [onClaimOutcome]
 *    and the coordinator's Diagnostics probe — observed
 *    only: delivered (and on which rung), timed out, or
 *    cancelled by the viewer.
 *
 * [preferredTargetGate] is the page's natural entry control
 * (Home's remembered poster or Play, Search's field, a
 * list's first item); [fallbackAnchorGate] must be ALWAYS
 * COMPOSED and VISIBLE on the page (a chip, a hub row, a
 * real button on an empty page) — a page whose data has
 * not arrived, or which is empty, still has somewhere real
 * for focus to land.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvPageFocusHost(
    route: String,
    coordinator: TvShellFocusCoordinator,
    preferredTargetGate: FocusGate?,
    fallbackAnchorGate: FocusGate?,
    modifier: Modifier = Modifier,
    // 1.22.5 doubt-review: pages whose first focusable is a
    // deliberate-only control must never receive focus
    // through a SAME-FRAME framework Default enter — with
    // no explicit content gate attached, enter STAYS
    // (Cancel) and the entry claim's ladder does the
    // landing. The claim's host last-resort rung is the
    // one exception, and only after every named rung is
    // spent or detached past grace (Home's pill is gone
    // since 1.22.11; its stay now only keeps a same-frame
    // Right/OK from Default-jumping deep before the
    // restore/fresh ladder has had its chance).
    enterFallbackStay: Boolean = false,
    // While false the entry claim stands down entirely
    // (Home's pill switch claim is in flight; the host
    // claim must not race it onto content). Flipping back
    // to true re-runs the claim, which then stands down
    // if focus already landed in the page.
    claimEnabled: Boolean = true,
    // Focus held by a deliberate control OUTSIDE the host
    // group (Home's Anime/Source pill is a root overlay
    // sibling, 1.22.9 fresh review): it counts as page
    // focus, so the claim stands down while the pill is
    // focused — the switch-back claim finishing
    // (claimEnabled flipping true) and the hero loading
    // (preferred gate arriving) both re-run this effect,
    // and both used to yank focus off the pill onto
    // content. Read through rememberUpdatedState, NOT a
    // LaunchedEffect key: the pill LOSING focus (Left to
    // the rail) must not re-run the claim and steal it
    // back from the rail.
    externalFocusHeld: Boolean = false,
    // FRESH_TOP entry (OK on the Home door): the page-top
    // target (hero Play / first row / error Retry) and the
    // scroll-to-top + identity-clear the page runs once
    // per fresh token. The fresh ladder never touches the
    // last-focused/restore rungs — OK is fresh, Right is
    // restore, and the two roads never blur.
    freshTopTargetGate: FocusGate? = null,
    onFreshTopEnter: () -> Unit = {},
    // A page may cap the preferred grace for every
    // entry (Home, 1.23.13 freeze): the cap binds
    // ARRIVAL, EXPLICIT and RECOVERY alike, pending
    // return and focus-nowhere included, and the
    // claim's hard deadline is cap + one rung budget
    // from token mint — no floor, extension or churn
    // restart may push past it. Null keeps the stored
    // long grace exactly (every other page).
    preferredGraceCapMs: Long? = null,
    // A same-window overlay over this page (Home's
    // poster-actions / trailer): the entry claim stands
    // down behind it and re-runs when it closes.
    overlayOpen: Boolean = false,
    onClaimOutcome: (TvClaimOutcome) -> Unit = {},
    content: @Composable (onChildFocused: (FocusGate) -> Unit) -> Unit
) {
    val hostGate = remember(route) { FocusGate() }
    // Seeded from the coordinator's place memory (1.22.15):
    // a return to this tab starts from the control the
    // viewer last used here, not from a blank slate. The
    // gate may be detached (its page was disposed); the
    // ladders below only claim it attached or via a LIVE
    // restore, and otherwise fall through in order.
    val lastFocusedGate = remember(route) {
        mutableStateOf(coordinator.lastFocusedFor(route))
    }
    var pageHasFocus by remember(route) { mutableStateOf(false) }
    var hostBounds by remember(route) { mutableStateOf<Rect?>(null) }
    val windowInfo = LocalWindowInfo.current
    val token = coordinator.entryToken
    val intent = coordinator.intentFor(route)
    val externalFocusHeldNow by rememberUpdatedState(externalFocusHeld)
    val overlayOpenNow by rememberUpdatedState(overlayOpen)
    // False while a tab/drill transition blocks focus
    // entry: claim pauses, rung clock starts at reveal.
    val stageInteractive =
        com.xanyme.app.ui.theme.LocalTabStageInteractive.current
    val onFreshTopEnterNow by rememberUpdatedState(onFreshTopEnter)
    val preferredGraceCapNow by rememberUpdatedState(preferredGraceCapMs)
    // Registration generation (see coordinator): captured
    // once, every witness/unregister is generation-guarded.
    val registrationSeq = remember(route, hostGate) {
        intArrayOf(0)
    }
    // Fresh-top side effect runs once per fresh token,
    // however often the claim effect restarts on gate
    // identity churn.
    val freshInvokedToken = remember(route) { intArrayOf(-1) }
    // Per-token claim run state that must survive effect
    // restarts (gate churn): restore invocation time,
    // first-try time and whether focus was seen in the
    // page — resetting any of them per restart extended
    // deadlines / re-invoked restores / lost the
    // viewer-took-the-rail witness (reviewer P1).
    val claimRunState = remember(route) { ClaimRunState() }
    // Active-host witness read in composition (the
    // coordinator's registration seq is snapshot state):
    // becoming active flips this and re-runs the claim
    // effect below; going inactive stands it down.
    val isActiveHost = coordinator.isActiveHost(
        route, hostGate, registrationSeq[0]
    )
    // Observed focus, arbitrated (see
    // tvPageFocusObserved): the host's hasFocus
    // Boolean can go stale-true when the focused node
    // is disposed under it (Home data republish, hero
    // rotation, idle recycle) — and a stale true made
    // every entry claim settle "already in page"
    // while the viewer sat on the rail, until leaving
    // the page disposed this host. A rail door
    // observably holding focus outranks it, here and
    // for the deliberate outside control alike. Read
    // through functions so every claim-loop check
    // samples the current witnesses, never a captured
    // Boolean.
    fun pageFocusObserved(): Boolean = tvPageFocusObserved(
        pageHasFocus = pageHasFocus,
        hostGateFocused = hostGate.isFocused,
        railFocused = coordinator.railFocused
    )
    fun externalFocusObserved(): Boolean =
        externalFocusHeldNow && !coordinator.railFocused
    // The host last-resort rung's arm (see
    // tvShouldClaimHostLastResort): the claim loop
    // arms Default enter for THIS token only once
    // every named rung is exhausted; the enter lambda
    // below honours it only while the coordinator's
    // token still matches, so a fresh entry's
    // same-frame enter can never inherit a previous
    // entry's last resort and Default-jump deep.
    val hostLastResortArmedToken = remember(route) {
        intArrayOf(-1)
    }

    DisposableEffect(route, hostGate) {
        registrationSeq[0] = coordinator.registerActivePage(route, hostGate)
        onDispose {
            pageHasFocus = false
            coordinator.unregisterActivePage(route, hostGate, registrationSeq[0])
        }
    }
    LaunchedEffect(route, overlayOpen) {
        coordinator.noteOverlay(route, overlayOpen)
    }
    LaunchedEffect(route, externalFocusHeld) {
        coordinator.noteExternalFocus(route, externalFocusHeld)
    }

    // Preferred/fallback identity are keys too: a preferred
    // gate that only appears once data lands (Home's
    // remembered poster) re-runs the claim under the same
    // token — still user-cancelable via the rail, so it
    // can never steal focus from a viewer already driving.
    LaunchedEffect(
        route, token, intent, windowInfo.isWindowFocused,
        preferredTargetGate, fallbackAnchorGate, freshTopTargetGate,
        claimEnabled, overlayOpen, isActiveHost,
        stageInteractive
    ) {
        if (!stageInteractive) return@LaunchedEffect
        if (!claimEnabled) return@LaunchedEffect
        if (overlayOpen) return@LaunchedEffect
        if (!windowInfo.isWindowFocused) return@LaunchedEffect
        // Route is truth: only the SHOWING route's
        // registered host claims. A leaving page still
        // composed beside the entering one, or a stale
        // host for another door, stands down instead of
        // fighting for focus.
        if (coordinator.currentRoute != null &&
            coordinator.currentRoute != route
        ) {
            return@LaunchedEffect
        }
        if (!coordinator.isActiveHost(route, hostGate, registrationSeq[0])) {
            return@LaunchedEffect
        }
        // Settled token: gate churn (hero rotation, data
        // republish, a late poster gate) re-running this
        // effect must never re-claim under a token whose
        // outcome already landed — that late steal, long
        // past the deadline, was part of the Home freeze
        // shape. The next press/route mints afresh.
        if (claimRunState.settledToken == token) {
            return@LaunchedEffect
        }
        val freshTop = intent == TvEnterIntent.FRESH_TOP
        // Cancelled BEFORE the fresh-top side effect
        // (P1-3): a viewer driving the rail during the
        // switch must not get the page scrolled to top
        // (or its place memory cleared) behind the
        // rail. The next OK mints a fresh token and
        // runs the side effect then.
        if (coordinator.wasCancelledByUserRailInput(token)) {
            val outcome = TvClaimOutcome(TvClaimOutcomeKind.CANCELLED, null, null)
            claimRunState.settledToken = token
            // Cancelled with focus nowhere still lands
            // the rail — never ownerless.
            coordinator.landRailAfterTimeout(
                route, token, externalFocusObserved()
            )
            coordinator.probeDeduped(
                "claim:$route:cancelled", "Focus claim",
                "Focus claim on $route: stood down — the viewer used the rail",
                "The entry claim for token $token on $route was cancelled by the " +
                    "viewer's own rail input before it delivered."
            )
            onClaimOutcome(outcome)
            return@LaunchedEffect
        }
        // Same law for a late-running effect: past the
        // arrival deadline on the rail, the fresh-top
        // side effect stands down too (unmarked, so a
        // later explicit OK still runs it).
        if (freshTop && freshInvokedToken[0] != token &&
            tvArrivalWindowOpen(
                coordinator.entryOrigin,
                coordinator.railFocused,
                SystemClock.uptimeMillis(),
                coordinator.tokenMintedAtMs,
                preferredGraceCapNow
            )
        ) {
            freshInvokedToken[0] = token
            lastFocusedGate.value = null
            coordinator.clearLastFocused(route)
            runCatching { onFreshTopEnterNow() }
        }
        // Focus already inside the page (a re-select while
        // steering the page, a token minted by a route change
        // this page survived) — or on the page's deliberate
        // outside control (Home's pill): no claim runs.
        // The token is marked DELIVERED (reviewer P1,
        // return claim no-steal): without the mark, a
        // later gate-churn re-run after the viewer took
        // the rail (Left) saw an undelivered token and
        // stole focus back into the page. FRESH_TOP is
        // the exception: OK Home means land on the top
        // target, so deep page focus does not settle it —
        // only focus on the fresh target (or, with no
        // fresh target, the fallback/preferred top rung)
        // does; otherwise the loop below claims the top.
        val freshLandedGate = when {
            !freshTop -> null
            freshTopTargetGate?.isFocused == true ->
                freshTopTargetGate
            freshTopTargetGate == null &&
                fallbackAnchorGate?.isFocused == true ->
                fallbackAnchorGate
            freshTopTargetGate == null &&
                preferredTargetGate?.isFocused == true ->
                preferredTargetGate
            else -> null
        }
        // Early-delivered still REPORTS its outcome once
        // (fresh review): Home resolves its pending return
        // only from onClaimOutcome, so a return whose
        // focus was already in the page left returnResolved
        // false and a stale return-poster gate stayed the
        // preferred rung, grace-blocking later entries.
        // Already-delivered tokens reported on their first
        // settle; churn re-runs must not report again.
        fun reportEarlyDelivered(gate: FocusGate?) {
            if (coordinator.claimDeliveredFor(route, token)) {
                return
            }
            coordinator.noteClaimDelivered(route, token)
            claimRunState.settledToken = token
            onClaimOutcome(
                TvClaimOutcome(
                    TvClaimOutcomeKind.DELIVERED,
                    when (gate) {
                        null -> null
                        preferredTargetGate,
                        freshTopTargetGate ->
                            TvClaimTargetKind.PREFERRED
                        fallbackAnchorGate ->
                            TvClaimTargetKind.FALLBACK
                        lastFocusedGate.value ->
                            TvClaimTargetKind.LAST_FOCUSED
                        else -> TvClaimTargetKind.HOST
                    },
                    gate
                )
            )
        }
        if (freshTop && freshLandedGate != null &&
            !coordinator.railFocused
        ) {
            reportEarlyDelivered(freshLandedGate)
            return@LaunchedEffect
        }
        if (!freshTop && (pageFocusObserved() ||
                externalFocusObserved())
        ) {
            reportEarlyDelivered(
                listOf(
                    preferredTargetGate,
                    freshTopTargetGate,
                    fallbackAnchorGate,
                    lastFocusedGate.value
                ).firstOrNull { it?.isFocused == true }
            )
            return@LaunchedEffect
        }
        if (freshTop && externalFocusObserved() &&
            !pageFocusObserved()
        ) {
            reportEarlyDelivered(null)
            return@LaunchedEffect
        }
        // 1.22.15: this token's claim already delivered once
        // and the viewer has since taken the rail (Left from
        // the page's first item): a re-run of this effect
        // (preferred/fallback gate identity churn as data
        // republishes) must never steal focus back off the
        // rail. A FRESH token (route change, re-select) is
        // not delivered yet, so entry still claims from the
        // rail exactly as before; and if focus is nowhere
        // (not page, not rail — a focused node was disposed
        // under the viewer), the recovery claim still runs
        // and returns to the last place.
        if (coordinator.claimDeliveredFor(route, token) &&
            coordinator.railFocused
        ) {
            return@LaunchedEffect
        }

        if (claimRunState.token != token) {
            claimRunState.reset(token)
        }
        // Capture the page cap once per token; later
        // readings may only shorten it (see
        // ClaimRunState.capMs), never extend it.
        if (claimRunState.capMs < 0L) {
            claimRunState.capMs =
                preferredGraceCapNow ?: Long.MAX_VALUE
        } else {
            preferredGraceCapNow?.let { capNow ->
                claimRunState.capMs = minOf(
                    claimRunState.capMs, capNow
                )
            }
        }
        val claimCapMs: Long? =
            claimRunState.capMs.takeIf { it != Long.MAX_VALUE }
        val hardDeadlineMs: Long? = claimCapMs?.let {
            tvClaimHardDeadlineMs(
                coordinator.tokenMintedAtMs, it
            )
        }
        // The attach wait lives inside the cap too: a
        // late host cannot hold the claim past it.
        val attachWaitMs = hardDeadlineMs?.let {
            minOf(
                500L,
                (it - SystemClock.uptimeMillis())
                    .coerceAtLeast(0L)
            )
        } ?: 500L
        hostGate.awaitAttached(attachWaitMs)
        // The claim window is fixed ONCE per token in the
        // coordinator (reviewer P1: no deadline extension
        // on churn). Preferred grace: when the page HAS a
        // preferred content target that has not composed
        // yet (Home's hero Play while the first lists
        // load), WAIT for it instead of instantly claiming
        // the fallback anchor — the fallback is only for a
        // page whose preferred target genuinely never
        // appears (error / empty), so it waits out the
        // grace. A late-registering host still gets a fair
        // window from its first run; restarts after that
        // read the same stored deadlines back.
        val (windowDeadline, preferredGraceDeadline) =
            coordinator.claimWindowFor(
                route, token,
                hasPreferred = preferredTargetGate != null ||
                    freshTopTargetGate != null
            )
        // Var: invoking a deep-row restore extends the
        // deadline past its pending window — computed
        // from the restore's ORIGINAL invocation time
        // (claimRunState), so restarts extend nothing.
        var deadline = hardDeadlineMs?.let {
            minOf(windowDeadline, it)
        } ?: windowDeadline
        // Var, upgraded live in the loop: a first
        // explicit press behind this arrival claim
        // flips the coordinator's origin to EXPLICIT
        // on the same token (requestEnter), and the
        // running loop must honour that upgrade —
        // arrival grace/deadline stand-downs no longer
        // apply — without a re-mint or a new deadline.
        var claimOrigin = coordinator.entryOrigin
        var triedKind: TvClaimTargetKind? = null
        var triedGate: FocusGate? = null
        var outcome: TvClaimOutcome? = null
        if (claimRunState.firstRunAt == 0L) {
            claimRunState.firstRunAt =
                SystemClock.uptimeMillis()
        }
        if (pageFocusObserved()) {
            claimRunState.sawPageFocus = true
        }
        // In-flight witness for the coordinator's
        // idempotent-enter guard; finally clears it on
        // every exit, including effect cancellation.
        val claimRun = coordinator.beginClaim(route, token)
        try {
        while (outcome == null) {
            // Arrival -> explicit upgrade only (see
            // claimOrigin above); never a downgrade —
            // a fresh arrival mints a new token and
            // cancels this effect.
            if (claimOrigin == TvClaimOrigin.ARRIVAL &&
                coordinator.entryOrigin ==
                TvClaimOrigin.EXPLICIT
            ) {
                claimOrigin = TvClaimOrigin.EXPLICIT
            }
            if (coordinator.wasCancelledByUserRailInput(token)) {
                outcome = TvClaimOutcome(TvClaimOutcomeKind.CANCELLED, null, null)
                break
            }
            // Overlay opened / another host took over
            // mid-claim: stand down silently, never steal
            // behind a sheet or into a leaving page.
            if (overlayOpenNow ||
                (coordinator.currentRoute != null &&
                    coordinator.currentRoute != route) ||
                !coordinator.isActiveHost(route, hostGate, registrationSeq[0])
            ) {
                return@LaunchedEffect
            }
            // The viewer took the pill mid-claim: stand down
            // silently, exactly as if focus were in the page.
            if (externalFocusObserved() &&
                !pageFocusObserved()
            ) {
                return@LaunchedEffect
            }
            if (pageFocusObserved()) {
                claimRunState.sawPageFocus = true
            }
            // Delivered = focus in the page — except
            // FRESH_TOP, where deep page focus is not the
            // landing OK asked for: only the fresh target
            // (or the top fallback/preferred when there is
            // no fresh target) settles it.
            val landedGate = when {
                // The tried rung's OWN focus report: a
                // landing the pageHasFocus composition
                // state has not caught up with yet must
                // settle the claim, never be spent as
                // unlandable by the fallthrough below.
                triedGate?.isFocused == true -> triedGate
                freshTop && freshTopTargetGate?.isFocused == true ->
                    freshTopTargetGate
                freshTop && freshTopTargetGate == null &&
                    fallbackAnchorGate?.isFocused == true ->
                    fallbackAnchorGate
                freshTop && freshTopTargetGate == null &&
                    preferredTargetGate?.isFocused == true ->
                    preferredTargetGate
                freshTop -> triedGate?.takeIf { it.isFocused }
                pageFocusObserved() ->
                    triedGate ?: hostGate.takeIf { it.isFocused }
                else -> null
            }
            if ((landedGate != null &&
                    !coordinator.railFocused) ||
                (!freshTop && pageFocusObserved())
            ) {
                if (triedGate == null && landedGate != null) {
                    triedGate = landedGate
                    triedKind = when (landedGate) {
                        preferredTargetGate, freshTopTargetGate ->
                            TvClaimTargetKind.PREFERRED
                        fallbackAnchorGate ->
                            TvClaimTargetKind.FALLBACK
                        lastFocusedGate.value ->
                            TvClaimTargetKind.LAST_FOCUSED
                        else -> TvClaimTargetKind.HOST
                    }
                }
                outcome = TvClaimOutcome(TvClaimOutcomeKind.DELIVERED, triedKind, triedGate)
                break
            }
            // The viewer took the rail back (focus was seen
            // in the page, now the rail holds it; or this
            // token already delivered once): stand down
            // instead of re-requesting every frame and
            // yanking focus off the rail (the idle
            // steal-back / return-claim steal). Entry from
            // the rail is NOT this case — focus was never
            // in the page yet, so the claim keeps trying
            // until its deadline. A restore still in flight
            // is exempt — Right-from-rail waits on it.
            // Live cap: a shortening reading (detached
            // hero + attached rows appearing mid-claim)
            // binds this running loop at once; a
            // lengthening reading never extends it.
            val liveCapMs: Long? = listOfNotNull(
                claimCapMs, preferredGraceCapNow
            ).minOrNull()
            if (liveCapMs != null) {
                claimRunState.capMs = minOf(
                    claimRunState.capMs, liveCapMs
                )
            }
            val liveHardDeadlineMs: Long? =
                liveCapMs?.let {
                    tvClaimHardDeadlineMs(
                        coordinator.tokenMintedAtMs, it
                    )
                }
            // Past the hard deadline (late claim start,
            // cap shortened mid-claim, or the deadline
            // itself): one immediate fallback/host try,
            // then the timeout rail landing — never
            // another wait, never ownerless.
            val pastHardDeadline =
                liveHardDeadlineMs != null &&
                    SystemClock.uptimeMillis() >
                    liveHardDeadlineMs
            val forceFallback =
                coordinator.isForceFallback(token) ||
                    pastHardDeadline
            val restoreInFlight = !forceFallback &&
                lastFocusedGate.value.let { lg ->
                    lg != null && !lg.isAttached &&
                        lg.hasLiveRestore &&
                        claimRunState.restoreInvokedAt != 0L &&
                        SystemClock.uptimeMillis() -
                        claimRunState.restoreInvokedAt <
                        tvRestorePendingMs(
                            claimOrigin, liveCapMs
                        )
                }
            if (coordinator.railFocused &&
                !restoreInFlight &&
                (claimRunState.sawPageFocus ||
                    coordinator.claimDeliveredFor(route, token)) &&
                claimRunState.firstTryAt != 0L &&
                SystemClock.uptimeMillis() -
                claimRunState.firstTryAt > 400L
            ) {
                outcome = TvClaimOutcome(TvClaimOutcomeKind.CANCELLED, null, null)
                break
            }
            // Arrival deadline at the TOP (P2): checked
            // before the rung fallthrough, the restore
            // invocation and every rung try — not only
            // after a try at the loop bottom, where a
            // frame/delay overshoot could still land a
            // late steal. Delivered focus above wins;
            // past the deadline on the rail the claim
            // stands down and Right/OK mints explicit.
            if (!tvArrivalWindowOpen(
                    claimOrigin,
                    coordinator.railFocused,
                    SystemClock.uptimeMillis(),
                    coordinator.tokenMintedAtMs,
                    liveCapMs
                ) &&
                // Past the hard deadline gets ONE
                // fallback/host try this frame, then the
                // timeout rail landing below — it lands
                // something at once, never reopens a
                // grace wait.
                !(liveCapMs != null &&
                    !claimRunState.forcedTryDone)
            ) {
                outcome = TvClaimOutcome(
                    TvClaimOutcomeKind.TIMEOUT, triedKind, null
                )
                break
            }
            // Rung fallthrough: a rung tried for the
            // whole budget without landing is SPENT for
            // this token — attached but unlandable. The
            // ladder falls through to the next rung in
            // this same iteration instead of re-trying
            // it until the deadline (the stuck-nav
            // shape: poisoned last-focused held every
            // road, another page was the only fix). A
            // spent last-focused gate is poison: clear
            // the place memory so no later claim re-tries
            // it. The deadline extends just enough for
            // the next rung's own budget — progress, not
            // churn, and bounded by the rung count.
            val rungNowMs = SystemClock.uptimeMillis()
            val currentRung = claimRunState.rungGate
            if (currentRung != null &&
                currentRung !== hostGate &&
                // A rung that detached into a LIVE restore
                // is not poison (fresh review): spending
                // it cleared the place memory and abandoned
                // the scroll-back mid-flight. The restore
                // window below bounds the wait instead.
                !(currentRung.hasLiveRestore &&
                    !currentRung.isAttached) &&
                currentRung !in claimRunState.spentGates &&
                claimRunState.rungFirstTryAt != 0L &&
                rungNowMs - claimRunState.rungFirstTryAt >=
                    TV_RUNG_BUDGET_MS &&
                !currentRung.isFocused
            ) {
                claimRunState.spentGates += currentRung
                if (lastFocusedGate.value === currentRung) {
                    lastFocusedGate.value = null
                    coordinator.clearLastFocusedIf(
                        route, currentRung
                    )
                }
                claimRunState.rungGate = null
                claimRunState.rungFirstTryAt = 0L
                deadline = maxOf(
                    deadline, rungNowMs + TV_RUNG_BUDGET_MS + 150L
                )
                if (liveHardDeadlineMs != null) {
                    deadline = minOf(deadline, liveHardDeadlineMs)
                }
                coordinator.probeDeduped(
                    "claim:$route:rung-spent", "Focus claim",
                    "Focus claim on $route: a ladder rung " +
                        "did not land — falling through",
                    "A rung gate stayed attached but focus " +
                        "never landed on it within " +
                        "${TV_RUNG_BUDGET_MS} ms; it is spent " +
                        "for this token (and cleared from " +
                        "place memory if it was the " +
                        "last-focused gate) and the ladder " +
                        "tries the next rung."
                )
            }
            val lastGate = if (freshTop) null else lastFocusedGate.value
            // LIVE restore only (1.22.15): a gate whose page
            // was disposed scrolls nothing, so it must not
            // hold the ladder in restore-pending while the
            // preferred entry waits — the page's own identity
            // memory (Home's row/poster record) is the return
            // path then.
            val restorable = lastGate != null && !lastGate.isAttached &&
                lastGate.hasLiveRestore
            // Invoke the restore ONCE per token+gate
            // (claimRunState survives effect restarts, so
            // churn neither re-scrolls nor re-extends).
            if (restorable &&
                (claimRunState.restoreGate !== lastGate ||
                    claimRunState.restoreInvokedAt == 0L)
            ) {
                claimRunState.restoreGate = lastGate
                claimRunState.restoreInvokedAt =
                    SystemClock.uptimeMillis()
                runCatching { lastGate?.restoreAction?.invoke() }
            }
            if (claimRunState.restoreInvokedAt != 0L &&
                liveHardDeadlineMs == null
            ) {
                deadline = maxOf(
                    deadline,
                    claimRunState.restoreInvokedAt +
                        if (claimOrigin ==
                            TvClaimOrigin.ARRIVAL
                        ) {
                            TV_ARRIVAL_RESTORE_PENDING_MS +
                                TV_RUNG_BUDGET_MS
                        } else {
                            2_200L
                        }
                )
            }
            // No fallback stealing while a restore is in
            // flight (row 129): the pending window covers a
            // column scroll + row scroll + recomposition on
            // the 2 GB box; only after it expires may the
            // preferred/fallback rungs claim.
            val restorePending = restorable &&
                !forceFallback &&
                SystemClock.uptimeMillis() -
                claimRunState.restoreInvokedAt <
                    tvRestorePendingMs(
                        claimOrigin, liveCapMs
                    )
            // Recovery is not entry (reviewer P0/P1): the
            // preferred grace exists so a viewer whose
            // focus is VISIBLE on the rail waits for the
            // preferred target instead of landing on the
            // fallback anchor. When focus is NOWHERE
            // (focused node disposed, return from a full
            // screen, cold start) and the fallback is
            // already attached while the preferred is
            // detached, holding the grace left the screen
            // focus-dead for the full ~2.5 s — claim the
            // attached fallback now. Rail-focused entry
            // keeps the grace exactly as before.
            // Arrival law (1.23.0): the stored long
            // grace is capped per observed fact — a
            // rail-focused arrival waits ~400 ms for
            // the preferred rung when a fallback is
            // attached (~700 ms when nothing is), then
            // lands or stands down inside the arrival
            // deadline. Explicit/recovery keep the
            // stored window exactly.
            val fallbackAttached =
                fallbackAnchorGate?.let {
                    it.isAttached &&
                        it !in claimRunState.spentGates
                } == true
            // Capped page (Home): grace from token mint
            // for EVERY origin — arrival, explicit,
            // recovery, focus nowhere, pending return —
            // with no first-run floor extending it. A
            // late-starting claim goes straight to the
            // fallback/host/rail instead of reopening
            // the wait. Uncapped pages keep the stored
            // window (arrival rail cap as before).
            val effectiveGraceDeadline = when {
                liveCapMs != null -> minOf(
                    preferredGraceDeadline,
                    coordinator.tokenMintedAtMs +
                        tvPreferredGraceMs(
                            claimOrigin,
                            coordinator.railFocused,
                            fallbackAttached,
                            liveCapMs
                        )
                )
                claimOrigin == TvClaimOrigin.ARRIVAL ->
                    minOf(
                        preferredGraceDeadline,
                        coordinator.tokenMintedAtMs +
                            tvPreferredGraceMs(
                                claimOrigin,
                                coordinator.railFocused,
                                fallbackAttached
                            )
                    )
                else -> preferredGraceDeadline
            }
            // Uncapped: the host rung keeps the long
            // grace while a live restore is in flight.
            // Capped: restore-pending itself blocks the
            // host rung inside the cap, so the grace
            // deadline stands for every rung.
            val hostGraceDeadline =
                if (liveCapMs == null &&
                    claimRunState.restoreInvokedAt != 0L
                ) {
                    preferredGraceDeadline
                } else {
                    effectiveGraceDeadline
                }
            val claimFallbackNow = fallbackAttached &&
                !pageFocusObserved() &&
                (forceFallback ||
                    if (liveCapMs != null) {
                        // Capped: the preferred rung gets
                        // its bounded chance (same-place
                        // poster composing) even with
                        // focus nowhere, then the
                        // fallback lands — never the long
                        // grace, never instant stealing
                        // from a composing return.
                        SystemClock.uptimeMillis() >=
                            effectiveGraceDeadline
                    } else {
                        !coordinator.railFocused ||
                            (claimOrigin ==
                                TvClaimOrigin.ARRIVAL &&
                                SystemClock.uptimeMillis() >=
                                effectiveGraceDeadline)
                    })
            // The host last-resort rung (see
            // tvShouldClaimHostLastResort): Home's named
            // rungs can all name the one hero Play gate,
            // so a poisoned/scrolled-out Play left the
            // ladder nowhere distinct to fall through
            // to. Distinct gates only — the same gate
            // named three times is one rung, spent once.
            val namedRungGates = if (freshTop) {
                listOfNotNull(
                    freshTopTargetGate, fallbackAnchorGate,
                    preferredTargetGate
                )
            } else {
                listOfNotNull(
                    lastGate, preferredTargetGate,
                    fallbackAnchorGate
                )
            }.distinct()
            val hostLastResort = hostGate.isAttached &&
                tvShouldClaimHostLastResort(
                    overlayOpen = overlayOpenNow,
                    externalFocusHeld =
                        externalFocusObserved(),
                    cancelledByUser = coordinator
                        .wasCancelledByUserRailInput(token),
                    restorePending = restorePending,
                    namedRungAvailable =
                        namedRungGates.any {
                            it.isAttached &&
                                it !in claimRunState.spentGates
                        },
                    // Empty is NOT spent (fresh review):
                    // all{} on no named rungs read true and
                    // the host Default-jumped at once —
                    // Home loading, hero not yet named,
                    // focus landed on a late row's poster
                    // and the hero entry never happened.
                    // No named rung waits out the grace
                    // like a detached one; a target that
                    // composes meanwhile is named and wins.
                    allNamedRungsSpentOrAbsent =
                        namedRungGates.isNotEmpty() &&
                            namedRungGates.all {
                                it in claimRunState.spentGates
                            },
                    graceExpired = forceFallback ||
                        SystemClock.uptimeMillis() >=
                            hostGraceDeadline,
                    origin = claimOrigin,
                    railFocused = coordinator.railFocused,
                    arrivalWindowOpen = tvArrivalWindowOpen(
                        claimOrigin,
                        coordinator.railFocused,
                        SystemClock.uptimeMillis(),
                        coordinator.tokenMintedAtMs
                    ),
                    claimWindowOpen = forceFallback ||
                        tvArrivalWindowOpen(
                            claimOrigin,
                            coordinator.railFocused,
                            SystemClock.uptimeMillis(),
                            coordinator.tokenMintedAtMs,
                            liveCapMs
                        )
                )
            if (namedRungGates.isEmpty() && !overlayOpenNow &&
                !externalFocusObserved() &&
                !coordinator.wasCancelledByUserRailInput(token)
            ) {
                // Keep the claim alive to the grace it is
                // waiting out (the no-preferred window is
                // shorter than the grace, so the host rung
                // could otherwise never be reached).
                deadline = maxOf(
                    deadline,
                    effectiveGraceDeadline +
                        TV_RUNG_BUDGET_MS + 150L
                )
                if (liveHardDeadlineMs != null) {
                    deadline = minOf(deadline, liveHardDeadlineMs)
                }
            }
            val rungGate: FocusGate? = when {
                // FRESH_TOP (OK Home): page-top target only,
                // waiting out the grace while the scroll-to-
                // top recomposes it; the fallback (same top
                // family on Home) only after grace. Never
                // last-focused, never a deep restore.
                freshTop && freshTopTargetGate?.let {
                    it.isAttached &&
                        it !in claimRunState.spentGates
                } == true ->
                    freshTopTargetGate
                freshTop && freshTopTargetGate != null &&
                    freshTopTargetGate !in claimRunState.spentGates &&
                    !claimFallbackNow && !forceFallback &&
                    SystemClock.uptimeMillis() < effectiveGraceDeadline ->
                    null
                freshTop && fallbackAnchorGate?.let {
                    it.isAttached &&
                        it !in claimRunState.spentGates
                } == true ->
                    fallbackAnchorGate
                freshTop && preferredTargetGate?.let {
                    it.isAttached &&
                        it !in claimRunState.spentGates
                } == true ->
                    preferredTargetGate
                // Fresh named rungs exhausted (hero gate
                // poisoned, or still detached past the
                // grace): the host last resort lands on
                // whatever Home has composed instead of
                // timing out on the rail — recovery after
                // the grace, never the fresh road itself.
                freshTop && hostLastResort -> hostGate
                freshTop -> null
                // The last place FIRST (1.22.15 — the ladder
                // used to claim the preferred entry ahead of
                // an attached last-focused control that had
                // no restoreAction, so re-entering a page
                // forgot where the viewer was): returning
                // lands back on the control the viewer left,
                // deep row or not.
                lastGate?.let {
                    it.isAttached &&
                        it !in claimRunState.spentGates
                } == true -> lastGate
                restorePending -> null
                preferredTargetGate?.let {
                    it.isAttached &&
                        it !in claimRunState.spentGates
                } == true ->
                    preferredTargetGate
                // Preferred named but not composed yet:
                // claim nothing this frame (see the grace
                // note above) — never the fallback, never
                // the host group ahead of a merely-late
                // preferred target. The one exception is
                // recovery above: focus nowhere + fallback
                // attached claims the fallback at once
                // instead of sitting dead out the grace.
                preferredTargetGate != null &&
                    preferredTargetGate !in claimRunState.spentGates &&
                    !claimFallbackNow && !forceFallback &&
                    claimRunState.restoreInvokedAt == 0L &&
                    SystemClock.uptimeMillis() < effectiveGraceDeadline ->
                    null
                fallbackAnchorGate?.let {
                    it.isAttached &&
                        it !in claimRunState.spentGates
                } == true ->
                    fallbackAnchorGate
                // The host group is the LAST rung for
                // every page, stay-enter included: its
                // Default enter lands on the first
                // focusable actually composed. Stay-enter
                // still governs the SAME-FRAME enter (no
                // geometric jump before restore/fresh has
                // had its chance — see the enter lambda);
                // it no longer makes the claim itself
                // terminal when every named rung is
                // spent or detached past grace, which
                // was Home's stuck-nav shape.
                hostLastResort -> hostGate
                else -> null
            }
            if (rungGate != null) {
                triedKind = when (rungGate) {
                    preferredTargetGate -> TvClaimTargetKind.PREFERRED
                    lastFocusedGate.value -> TvClaimTargetKind.LAST_FOCUSED
                    fallbackAnchorGate -> TvClaimTargetKind.FALLBACK
                    else -> TvClaimTargetKind.HOST
                }
                triedGate = rungGate
                if (rungGate === hostGate) {
                    // Arm Default enter for this token
                    // only (the enter lambda checks the
                    // token, the route and the overlay),
                    // and give the last rung its own
                    // budget past the grace expiry that
                    // unlocked it.
                    if (hostLastResortArmedToken[0] != token) {
                        hostLastResortArmedToken[0] = token
                        deadline = maxOf(
                            deadline,
                            SystemClock.uptimeMillis() +
                                TV_RUNG_BUDGET_MS + 150L
                        )
                        if (liveHardDeadlineMs != null) {
                            deadline = minOf(
                                deadline, liveHardDeadlineMs
                            )
                        }
                        coordinator.probeDeduped(
                            "claim:$route:host-last-resort",
                            "Focus claim",
                            "Focus claim on $route: named " +
                                "rungs exhausted — host " +
                                "last resort",
                            "Every named ladder rung was " +
                                "spent or detached past the " +
                                "preferred grace; claiming " +
                                "the host group so focus " +
                                "lands on the page's first " +
                                "composed focusable instead " +
                                "of stranding on the rail."
                        )
                    }
                }
                if (claimRunState.firstTryAt == 0L) {
                    claimRunState.firstTryAt =
                        SystemClock.uptimeMillis()
                }
                if (claimRunState.rungGate !== rungGate) {
                    claimRunState.rungGate = rungGate
                    claimRunState.rungFirstTryAt =
                        SystemClock.uptimeMillis()
                }
                // The Boolean is honoured by observation:
                // false (refused) or true-but-never-landed
                // both spend the rung after its budget
                // and fall through — neither settles the
                // claim as delivered.
                rungGate.tryRequestFocus()
                if (forceFallback &&
                    liveHardDeadlineMs != null &&
                    SystemClock.uptimeMillis() >
                    liveHardDeadlineMs
                ) {
                    claimRunState.forcedTryDone = true
                }
            }
            if (externalFocusObserved() &&
                !pageFocusObserved()
            ) {
                return@LaunchedEffect
            }
            if (pageFocusObserved()) {
                claimRunState.sawPageFocus = true
            }
            // Same delivered test as the loop top (fresh
            // needs its top target, restore needs page
            // focus) — checked again here so a same-frame
            // landing settles without another frame wait.
            val landedNow = !coordinator.railFocused &&
                if (freshTop) {
                    freshTopTargetGate?.isFocused == true ||
                        (freshTopTargetGate == null &&
                            (fallbackAnchorGate?.isFocused == true ||
                                preferredTargetGate?.isFocused == true)) ||
                        triedGate?.isFocused == true
                } else {
                    pageFocusObserved() ||
                        triedGate?.isFocused == true
                }
            if (landedNow) {
                outcome = TvClaimOutcome(TvClaimOutcomeKind.DELIVERED, triedKind, triedGate)
                break
            }
            // Deadline = stand down, not jump: a
            // rail-focused arrival claim never runs
            // past the arrival deadline, however the
            // rung/restore extensions above read. The
            // viewer keeps the rail; Right/OK mints a
            // fresh explicit entry.
            if (claimOrigin == TvClaimOrigin.ARRIVAL &&
                coordinator.railFocused
            ) {
                deadline = minOf(
                    deadline,
                    coordinator.tokenMintedAtMs +
                        TV_ARRIVAL_DEADLINE_MS
                )
            }
            if (liveHardDeadlineMs != null) {
                deadline = minOf(
                    deadline, liveHardDeadlineMs
                )
            }
            if (SystemClock.uptimeMillis() >= deadline) {
                outcome = TvClaimOutcome(TvClaimOutcomeKind.TIMEOUT, triedKind, null)
                break
            }
            withFrameNanos { }
            delay(40L)
        }
        val settled = outcome ?: TvClaimOutcome(TvClaimOutcomeKind.TIMEOUT, triedKind, null)
        when (settled.kind) {
            TvClaimOutcomeKind.DELIVERED -> {
                coordinator.noteClaimDelivered(route, token)
                coordinator.probeDeduped(
                    "claim:$route:delivered:${settled.target}", "Focus claim",
                    "Focus claim on $route: focus landed in the page (${settled.target})",
                    "The entry claim for token $token on $route delivered in " +
                        "${SystemClock.uptimeMillis() - coordinator.tokenMintedAtMs} ms " +
                        "(${claimOrigin.name.lowercase()}); the page " +
                        "observed focus inside itself, on the ${settled.target} rung."
                )
            }
            TvClaimOutcomeKind.TIMEOUT -> {
                val rail = coordinator.lastFocusedRailBounds
                val railText = if (rail != null) {
                    "the focused rail item spans x ${rail.left.toInt()}..${rail.right.toInt()} px"
                } else {
                    "no rail item bounds were recorded"
                }
                coordinator.probeDeduped(
                    "claim:$route:timeout", "Focus claim",
                    "Focus claim on $route: focus did not land in the page",
                    "The entry claim for token $token on $route timed out after " +
                        "${SystemClock.uptimeMillis() - coordinator.tokenMintedAtMs} ms " +
                        "(${claimOrigin.name.lowercase()}): " +
                        "preferred attached=${preferredTargetGate?.isAttached}, " +
                        "fallback attached=${fallbackAnchorGate?.isAttached}, " +
                        "host bounds=${hostBounds?.let { "x ${it.left.toInt()}..${it.right.toInt()} px" } ?: "unmeasured"}; " +
                        "$railText (the Rank-1 witness: if the pill's right edge " +
                        "stands past the page control's right edge, geometric " +
                        "Right was dead and only this wired claim could enter)."
                )
            }
            TvClaimOutcomeKind.CANCELLED -> coordinator.probeDeduped(
                "claim:$route:cancelled", "Focus claim",
                "Focus claim on $route: stood down — the viewer used the rail",
                "The entry claim for token $token on $route was cancelled by the " +
                    "viewer's own rail input while it was running."
            )
        }
        claimRunState.settledToken = token
        // Timeout/cancel with focus nowhere lands the
        // rail at once — never ownerless, and never an
        // auto-retry mint reopening a grace wait. The
        // viewer's next Right is a fresh bounded entry;
        // a pending Home return stays pending for it
        // (Home's outcome handler keeps it unresolved
        // when its poster never composed).
        if (settled.kind != TvClaimOutcomeKind.DELIVERED &&
            coordinator.landRailAfterTimeout(
                route, token, externalFocusObserved()
            )
        ) {
            coordinator.probeDeduped(
                "claim:$route:timeout-rail", "Focus claim",
                "Focus claim on $route: ended with focus " +
                    "nowhere — rail landed",
                "The entry claim for token $token on " +
                    "$route ended ${settled.kind} with " +
                    "focus held by neither page nor rail; " +
                    "the rail door took focus so the next " +
                    "press always has an owner."
            )
        }
        onClaimOutcome(settled)
        } finally {
            coordinator.endClaim(claimRun)
        }
    }

    // Event-driven focus recovery (1.22.21 root-cause
    // round; replaces the periodic watchdog). The old
    // 900 ms loop was itself a trap source: its guard
    // flags (overlay, page/rail witnesses, token age)
    // were the same sticky witnesses that could stick,
    // so recovery silently never fired — or, on a
    // witness false-negative, it stole focus off the
    // rail/page on a timer. Recovery now happens only
    // on events, each re-running the one entry claim:
    //  - this effect: the page HAD focus and lost it to
    //    nowhere (focused node disposed by data
    //    republish / row recycling / sheet close) —
    //    after a short grace for an in-flight focus
    //    move, if focus is still nowhere, mint RESTORE;
    //  - a remote key press while focus is nowhere
    //    (TvShell's preview, tvShouldRecoverFocus);
    //  - window-focus regain, overlay close, host
    //    registration and route change, which already
    //    re-run the claim effect above.
    // Idle with focus intact needs nothing; idle focus
    // death is caught by the next key press. Nothing
    // steals on a timer, and no guard flag can trap:
    // every input below is observed at the event.
    var pageHadFocus by remember(route) { mutableStateOf(false) }
    LaunchedEffect(pageHasFocus) {
        if (pageHasFocus) pageHadFocus = true
    }
    LaunchedEffect(
        route, pageHasFocus, pageHadFocus, claimEnabled,
        overlayOpen, windowInfo.isWindowFocused, isActiveHost
    ) {
        if (pageHasFocus || !pageHadFocus) return@LaunchedEffect
        if (!claimEnabled || overlayOpen ||
            !windowInfo.isWindowFocused
        ) {
            return@LaunchedEffect
        }
        // Short grace for a focus move still in flight
        // (old node lost, new node not yet reported)
        // and for a dialog's framework focus return —
        // bounded, so focus-nowhere never sits ownerless
        // behind a multi-second wait.
        delay(400L)
        if (pageFocusObserved() ||
            externalFocusObserved() || overlayOpenNow ||
            coordinator.railFocused ||
            !windowInfo.isWindowFocused ||
            coordinator.currentRoute != route
        ) {
            return@LaunchedEffect
        }
        // A claim already in flight is forced to its
        // fallback now (same token/deadline); only with
        // no claim running does recovery mint — bounded
        // by the page cap where one is supplied. No
        // waiting out a stuck claim, no fresh long
        // grace behind it.
        if (coordinator.claimInFlight(route)) {
            coordinator.forceFallback(route)
            coordinator.tryEnterActivePage(route)
            return@LaunchedEffect
        }
        if (!tvShouldRecoverFocus(
                isTabRoute = coordinator.currentRoute == route,
                railFocused = coordinator.railFocused,
                pageFocused = pageFocusObserved(),
                hostRegisteredForRoute =
                    coordinator.hostRegisteredFor(route),
                claimInFlight = false,
                claimSpent = false
            )
        ) {
            return@LaunchedEffect
        }
        coordinator.probeDeduped(
            "claim:$route:focus-loss-recovery", "Focus claim",
            "Focus claim on $route: focus-loss recovery — " +
                "focus was nowhere",
            "The page held focus and lost it to neither " +
                "page nor rail (disposed node / sheet " +
                "close); minting a RESTORE entry token to " +
                "return to the same place."
        )
        coordinator.requestRecoveryEnter(route)
    }

    // Enter-restore state (fresh review; time-windowed
    // 1.22.15): the first enter on a detached restorable
    // row scrolls + stays, and enters inside the restore's
    // pending window keep staying — the old attempt count
    // let a fast second Right fall through to the fallback
    // (the row above / page top) while the scroll was
    // still in flight. Only an enter AFTER the window,
    // with the row still detached, reaches the fallback
    // ladder instead of Cancel every time. Plain holder,
    // not snapshot state: enter runs inside the framework's
    // focus search, and writing state there recomposed the
    // page mid-search.
    val restoreEnter = remember(route) { RestoreEnterState() }
    val reporter: (FocusGate) -> Unit = remember(route, coordinator) {
        { gate ->
            lastFocusedGate.value = gate
            coordinator.noteLastFocused(route, gate)
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { hostBounds = it.boundsInWindow() }
            .onFocusChanged {
                pageHasFocus = it.hasFocus
            }
            .focusRequester(hostGate.requester)
            .focusProperties {
                enter = {
                    // Detached but LIVE-restorable last row:
                    // scroll it back (its restore claims focus
                    // once attached, guarded so it cannot steal
                    // from a viewer who drove the rail on);
                    // stay this frame, never trap. Enters
                    // inside the pending window stay too — no
                    // fallback stealing while the scroll is in
                    // flight (row 129); the fallback below is
                    // reached only by an enter after the window
                    // with the row still detached.
                    // FRESH_TOP pending (OK Home): enter goes
                    // to the page-top target or stays for the
                    // claim's scroll-to-top — never the deep
                    // last row the viewer explicitly left.
                    // With NO fresh target named (hero not
                    // published yet) the top fallback /
                    // preferred rungs answer — the old code
                    // fell through to the restore ladder
                    // then, so a same-frame OK could land on
                    // the deep last row before the claim's
                    // scroll-to-top ran (reviewer P1).
                    // Cap for this enter: the claim's
                    // captured cap and the page's current
                    // reading, whichever is shorter — an
                    // enter can never outrun the claim
                    // budget it belongs to.
                    val enterCapMs: Long? = listOfNotNull(
                        preferredGraceCapNow,
                        claimRunState.capMs.takeIf {
                            it in 0L until Long.MAX_VALUE
                        }
                    ).minOrNull()
                    val forceEnter = coordinator
                        .isForceFallback(
                            coordinator.entryToken
                        )
                    if (coordinator
                            .wasCancelledByUserRailInput(
                                coordinator.entryToken
                            )
                    ) {
                        // Viewer driving the rail (P1-3):
                        // a geometric enter must not land
                        // in the page. Right/OK mints a
                        // fresh explicit token first, so
                        // the real enter road is untouched.
                        FocusRequester.Cancel
                    } else if (forceEnter &&
                        coordinator.currentRoute == route &&
                        !overlayOpenNow &&
                        !externalFocusObserved()
                    ) {
                        // Forcing press: attached same-place
                        // / preferred rung still wins,
                        // otherwise the fallback — or host
                        // Default onto the attached rows
                        // when every named gate is detached
                        // (detached hero never blocks rows).
                        // Same token, no grace reopened,
                        // even past the hard deadline: the
                        // press itself is the bound.
                        val freshEnter = coordinator
                            .intentFor(route) ==
                            TvEnterIntent.FRESH_TOP
                        val forcedGate = if (freshEnter) {
                            freshTopTargetGate
                                ?.takeIf { it.isAttached }
                                ?: fallbackAnchorGate
                                    ?.takeIf { it.isAttached }
                                ?: preferredTargetGate
                                    ?.takeIf { it.isAttached }
                        } else {
                            lastFocusedGate.value
                                ?.takeIf { it.isAttached }
                                ?: preferredTargetGate
                                    ?.takeIf { it.isAttached }
                                ?: fallbackAnchorGate
                                    ?.takeIf { it.isAttached }
                        }
                        forcedGate?.requesterOrDefault()
                            ?: FocusRequester.Default
                    } else if (hostLastResortArmedToken[0] != -1 &&
                        hostLastResortArmedToken[0] ==
                        coordinator.entryToken &&
                        coordinator.currentRoute == route &&
                        !overlayOpenNow &&
                        !externalFocusObserved() &&
                        // An armed last resort dies with
                        // the arrival window (P1-3): no
                        // Default jump seconds after
                        // settle while on the rail.
                        tvArrivalWindowOpen(
                            coordinator.entryOrigin,
                            coordinator.railFocused,
                            SystemClock.uptimeMillis(),
                            coordinator.tokenMintedAtMs,
                            enterCapMs
                        )
                    ) {
                        // The claim's last resort, armed
                        // for this token after every named
                        // rung was spent/detached past
                        // grace: Default lands on the
                        // first focusable actually
                        // composed. Never behind an
                        // overlay, never on the deliberate
                        // outside control, never for a
                        // stale token or another route
                        // (details/player have no host).
                        FocusRequester.Default
                    } else if (!tvArrivalWindowOpen(
                            coordinator.entryOrigin,
                            coordinator.railFocused,
                            SystemClock.uptimeMillis(),
                            coordinator.tokenMintedAtMs,
                            enterCapMs
                        )
                    ) {
                        // Arrival stood down on the rail
                        // (P1-3): no enter road — fresh,
                        // restore or fallback — may jump
                        // into the page past the deadline.
                        // Right/OK mints explicit first.
                        FocusRequester.Cancel
                    } else if (coordinator.intentFor(route) ==
                        TvEnterIntent.FRESH_TOP
                    ) {
                        freshTopTargetGate
                            ?.takeIf { it.isAttached }
                            ?.requesterOrDefault()
                            ?: if (freshTopTargetGate == null) {
                                fallbackAnchorGate
                                    ?.takeIf { it.isAttached }
                                    ?.requesterOrDefault()
                                    ?: preferredTargetGate
                                        ?.takeIf { it.isAttached }
                                        ?.requesterOrDefault()
                                    ?: FocusRequester.Cancel
                            } else {
                                FocusRequester.Cancel
                            }
                    } else {
                    val last = lastFocusedGate.value
                    val now = SystemClock.uptimeMillis()
                    // Origin-aware window (P1-3): an
                    // arrival restore holds enter for
                    // ~800 ms, an explicit Right for the
                    // full same-place ~1.6 s — the old
                    // flat 1.6 s let an arrival enter
                    // stay (and its restore claim) well
                    // past the arrival deadline.
                    val restorePending = last != null &&
                        !last.isAttached && last.hasLiveRestore &&
                        restoreEnter.gate === last &&
                        now - restoreEnter.invokedAtMs <
                        tvRestorePendingMs(
                            coordinator.entryOrigin,
                            enterCapMs
                        ) &&
                        tvArrivalWindowOpen(
                            coordinator.entryOrigin,
                            coordinator.railFocused,
                            now,
                            coordinator.tokenMintedAtMs,
                            enterCapMs
                        )
                    if (last != null && !last.isAttached &&
                        last.hasLiveRestore &&
                        (restoreEnter.gate !== last || restorePending)
                    ) {
                        if (restoreEnter.gate !== last) {
                            restoreEnter.gate = last
                            restoreEnter.invokedAtMs = now
                            runCatching { last.restoreAction?.invoke() }
                        }
                        FocusRequester.Cancel
                    } else {
                    if (last == null || last.isAttached) {
                        restoreEnter.gate = null
                        restoreEnter.invokedAtMs = 0L
                    }
                    // Same place first, then the page's entry,
                    // then its anchor — the stable rule on
                    // every screen (1.22.15).
                    lastFocusedGate.value?.takeIf { it.isAttached }?.requesterOrDefault()
                        ?: preferredTargetGate?.takeIf { it.isAttached }?.requesterOrDefault()
                        ?: fallbackAnchorGate?.takeIf { it.isAttached }?.requesterOrDefault()
                        ?: if (enterFallbackStay) {
                            // Stay-enter pages (Home): with no
                            // named gate attached, enter STAYS
                            // on the rail instead of geometric
                            // search landing anywhere (1.22.15 —
                            // this branch used to return Default
                            // despite its name, one of the
                            // sudden-jump paths). Left/Right and
                            // the entry claim remain the roads
                            // in; the claim's ladder claims the
                            // first gate that attaches, and its
                            // host last-resort rung (armed
                            // above, after grace/spent) is the
                            // recovery when none ever does.
                            FocusRequester.Cancel
                        } else {
                            // 1.22.10 anti-trap audit: every
                            // named gate detached (scrolled
                            // lazy content) must never strand
                            // the viewer on the rail — the
                            // framework default inside the
                            // page is the last resort. The
                            // explicit ladder above still wins
                            // whenever a gate is attached, so
                            // deliberate-only controls are only
                            // reached when nothing else exists.
                            FocusRequester.Default
                        }
                    }
                    }
                }
                exit = { direction ->
                    when (direction) {
                        // Left from the page's boundary is the
                        // ONE road to the nav bar, wired to
                        // this route's rail item.
                        FocusDirection.Left ->
                            coordinator.railGateFor(route)
                                .requesterOrDefault()
                        // Enter/Exit are the framework's own
                        // redirect directions (focus() re-enter
                        // rides Enter — cancelling it killed
                        // Left-to-rail in 1.22.13); never cancel.
                        FocusDirection.Enter,
                        FocusDirection.Exit -> FocusRequester.Default
                        // Up/Down/Right at the page boundary
                        // STAY (1.22.15, the stable rule every
                        // screen): geometric exit used to find
                        // the rail items below-left of a deep
                        // poster and jump to the nav bar
                        // mid-scroll. The host wraps the whole
                        // page body, so nothing focusable the
                        // viewer needs lives beyond these
                        // edges except the rail — reached by
                        // Left, as ruled.
                        else -> FocusRequester.Cancel
                    }
                }
            }
            .focusGroup()
            .trackFocusGate(hostGate)
    ) {
        CompositionLocalProvider(LocalTvFocusReporter provides reporter) {
            content(reporter)
        }
    }
}

/** Enter-restore bookkeeping for [TvPageFocusHost] (plain
 *  holder — written inside the framework's focus search). */
private class RestoreEnterState {
    var gate: FocusGate? = null
    var invokedAtMs: Long = 0L
}

/** Per-token claim run state for [TvPageFocusHost]: lives
 *  in a remember(route) holder so gate-churn effect
 *  restarts under the same token keep the original
 *  restore/first-try times and the saw-page-focus
 *  witness instead of resetting them (deadline churn /
 *  steal-back). Reset when the token changes. */
private class ClaimRunState {
    var token: Int = -1
    var restoreGate: FocusGate? = null
    var restoreInvokedAt: Long = 0L
    var firstTryAt: Long = 0L
    var firstRunAt: Long = 0L
    // The page's grace cap captured at this token's
    // first claim run (-1 = uncapped page). Later cap
    // changes may only SHORTEN it (detached hero +
    // attached rows appearing mid-claim), never
    // extend the deadline past the captured cap.
    var capMs: Long = -1L
    // Token whose outcome already settled: gate churn
    // re-running the effect under it must never
    // re-claim (a late gate appearance stealing focus
    // seconds after the timeout landed the rail).
    var settledToken: Int = -1
    // A forcing press past the hard deadline gets ONE
    // fallback/host try, then the rail landing.
    var forcedTryDone: Boolean = false
    var sawPageFocus: Boolean = false
    // Rung fallthrough: the rung currently being tried,
    // since when, and the gates already spent (attached
    // but unlandable) under this token. Identity set —
    // FocusGate has no equals, so membership is by node.
    var rungGate: FocusGate? = null
    var rungFirstTryAt: Long = 0L
    val spentGates = mutableSetOf<FocusGate>()

    fun reset(newToken: Int) {
        token = newToken
        restoreGate = null
        restoreInvokedAt = 0L
        firstTryAt = 0L
        firstRunAt = 0L
        capMs = -1L
        forcedTryDone = false
        sawPageFocus = false
        rungGate = null
        rungFirstTryAt = 0L
        spentGates.clear()
    }
}
