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
 * item, the active tab page's host gate (the rail Right
 * link's target), the monotonic entry token, and the
 * deduped Diagnostics probe sink. Held by TvShell and
 * provided to the tab pages through [LocalTvShellFocus].
 *
 * The token discipline (the sift's correction of a
 * background watchdog): a token is minted on every route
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

    /** When [entryToken] was minted (idle-degradation
     *  witness: recovery only fires for a settled token,
     *  never while a fresh entry claim is still loading). */
    var tokenMintedAtMs: Long = SystemClock.uptimeMillis()
        private set

    private var userRailToken: Int = -1

    private var activePageHostGate: FocusGate? = null
    private var activePageRoute: String? = null

    /** The route whose host is registered active, if any. */
    val activeRoute: String? get() = activePageRoute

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

    internal fun beginClaim(route: String, token: Int): Int {
        val run = ++claimRunSeq
        claimInFlightRun = run
        claimInFlightRoute = route
        claimInFlightToken = token
        return run
    }

    internal fun endClaim(run: Int) {
        if (claimInFlightRun == run) {
            claimInFlightRun = 0
            claimInFlightRoute = null
            claimInFlightToken = -1
        }
    }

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
    ): Boolean =
        entryToken > 0 && entryIntentRoute == route &&
            entryIntent == intent &&
            !claimDeliveredFor(route, entryToken) &&
            !wasCancelledByUserRailInput(entryToken) &&
            (claimInFlightFor(route) ||
                SystemClock.uptimeMillis() - tokenMintedAtMs < 350L)

    /** Mint an entry token for [route] with [intent]
     *  (idempotent for a duplicate enter — see above; a
     *  press after the claim settled or timed out mints
     *  afresh, so re-entering from the rail always works). */
    fun requestEnter(route: String, intent: TvEnterIntent) {
        if (isDuplicateEnter(route, intent)) {
            pendingFreshRoute = null
            return
        }
        entryIntentRoute = route
        entryIntent = intent
        pendingFreshRoute = null
        entryToken++
        tokenMintedAtMs = SystemClock.uptimeMillis()
    }

    // Rail open state for canFocus (see TvRail): the rail
    // is "open" while the viewer drives it. Page focus
    // gain / a delivered claim closes it, so geometric
    // search from inside a page can only ever reach the
    // current door (the Left-exit target, always
    // focusable — the anti-trap floor), never a random
    // rail item. Snapshot state: TvRail recomposes on it.
    var railOpen: Boolean by mutableStateOf(false)
        private set

    // A same-window overlay over the active page (Home's
    // poster-actions / trailer): the watchdog must not
    // steal behind it and the rail must not be a focus
    // candidate under it. Dialog-window overlays are
    // already covered by the window-focus guard.
    var overlayOpen: Boolean by mutableStateOf(false)
        private set
    private var overlayRoute: String? = null

    fun noteOverlay(route: String, open: Boolean) {
        if (open) {
            overlayRoute = route
            overlayOpen = true
            // The rail is not a candidate under an overlay;
            // closing here means it cannot reopen stale
            // (every item canFocus) when the overlay lifts
            // over a page that already holds focus.
            railOpen = false
        } else if (overlayRoute == route) {
            overlayRoute = null
            overlayOpen = false
        }
    }

    /** Last D-pad/Centre key anywhere in the shell (event-recovery witness). */
    var lastKeyAtMs: Long = 0L
        private set

    fun noteKeyInput() {
        lastKeyAtMs = SystemClock.uptimeMillis()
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

    fun onRouteChanged(route: String) {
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
            return
        }
        entryIntent = if (pendingFreshRoute == route) {
            TvEnterIntent.FRESH_TOP
        } else {
            TvEnterIntent.RESTORE
        }
        entryIntentRoute = route
        pendingFreshRoute = null
        entryToken++
        tokenMintedAtMs = SystemClock.uptimeMillis()
    }

    /** Re-selecting the showing page's rail item: enter the page (restore). */
    fun requestEnterCurrentPage() {
        requestEnter(activePageRoute ?: "home", TvEnterIntent.RESTORE)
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
    fun enterActivePageFromRail() {
        requestEnter(activePageRoute ?: "home", TvEnterIntent.RESTORE)
        activePageHostGate?.tryRequestFocus()
    }

    /** Same-frame enter attempt on the active host (Centre re-select). */
    fun tryEnterActivePage(): Boolean =
        activePageHostGate?.tryRequestFocus() ?: false

    /** A rail item for another page was pressed; the route change mints its own token. */
    fun beginTabNavigation() {
        // The token is minted by onRouteChanged when the
        // destination actually changes; nothing else to do —
        // the call exists so the rail's press is one explicit
        // sequence (probe, then navigate).
    }

    /** Any D-pad press on the rail cancels the current token's pending claim. */
    fun markUserRailInput() {
        userRailToken = entryToken
    }

    fun wasCancelledByUserRailInput(token: Int): Boolean =
        userRailToken == token

    // Host registration race guard: every registration
    // takes a generation; only the CURRENT generation
    // may unregister or report page focus. Overlapping
    // hosts (NavHost transition keeps the leaving page
    // composed beside the entering one, same-route hosts
    // swap on empty/non-empty) can therefore never clear
    // the live host's registration or witness — the
    // "sometimes works, sometimes not" class where Right
    // read a stale/null host and Cancelled forever.
    private var registrationSeq: Int = 0
    // Snapshot state (reviewer P1: inactive host claim
    // must re-run when it becomes active): hosts read
    // this in composition, so a registration change
    // recomposes them and the claim effect's isActive key
    // flips — a host that stood down as inactive claims
    // the moment it becomes the active one, instead of
    // waiting for the watchdog/key recovery.
    private var activeRegistrationSeq: Int by mutableStateOf(0)

    /** Whether the active page's host currently observes focus inside it. */
    var activePageHasFocus: Boolean = false
        private set

    internal fun registerActivePage(route: String, gate: FocusGate): Int {
        val seq = ++registrationSeq
        activeRegistrationSeq = seq
        activePageRoute = route
        activePageHostGate = gate
        activePageHasFocus = gate.isFocused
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
        if (activeRegistrationSeq == seq && activePageHostGate === gate) {
            activePageHostGate = null
            activePageRoute = null
            activePageHasFocus = false
        }
        if (overlayRoute == route) noteOverlay(route, false)
    }

    internal fun isActiveHost(route: String, gate: FocusGate, seq: Int): Boolean =
        activeRegistrationSeq == seq && activePageHostGate === gate &&
            activePageRoute == route

    internal fun notePageFocus(route: String, gate: FocusGate, seq: Int, focused: Boolean) {
        if (!isActiveHost(route, gate, seq)) return
        activePageHasFocus = focused
        if (focused) railOpen = false
    }

    /**
     * The rail Right link's target: the active page's host
     * gate, attach-aware. 1.22.15: with no page registered
     * (mid-transition) this is Cancel — stay on the rail —
     * never Default, whose geometric search could land on
     * any focusable on screen (the "suddenly goes to nav /
     * forgets place" class). The page's entry claim enters
     * the page when it registers; Right works from then on.
     */
    @OptIn(ExperimentalComposeUiApi::class)
    fun activePageHostGateOrDefault(): FocusRequester =
        activePageHostGate?.requesterOrDefault() ?: FocusRequester.Cancel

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
        // A page control gained focus: the rail closes
        // (only the current door stays a candidate), even
        // if the host's hasFocus witness missed the gain.
        railOpen = false
    }

    fun lastFocusedFor(route: String): FocusGate? =
        lastFocusedByRoute[route]

    fun noteClaimDelivered(route: String, token: Int) {
        deliveredTokenByRoute[route] = token
        railOpen = false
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

    private var railFocusCount: Int = 0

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
        if (focused) {
            railFocusCount++
            railFocusGeneration++
            railOpen = true
        } else {
            railFocusCount = (railFocusCount - 1).coerceAtLeast(0)
            // Deliberately NOT closing railOpen here
            // (reviewer P1: rail canFocus vs fast Up/Down).
            // Focus loss of the old item can be reported
            // before the new item's gain (and before the
            // recomposition that reopens canFocus), so
            // closing on loss made every non-selected item
            // unfocusable for the next fast press — the
            // walk stuck or jumped. The rail closes on the
            // events that actually end rail driving: page
            // focus gain (notePageFocus / noteLastFocused),
            // a delivered claim, an overlay, or the rail
            // disposing. While focus is nowhere the open
            // rail is harmless: no node holds focus to
            // search from, and recovery closes it on land.
        }
    }

    /** Rail disposed (full-screen route): drop leaked counts/open state. */
    fun noteRailDisposed() {
        railFocusCount = 0
        if (!railFocused) railOpen = false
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
    // deliberate-only control (Home's Anime/Source pill)
    // must never receive focus through the framework
    // Default enter — with no explicit content gate
    // attached, enter STAYS (Cancel) and the entry claim
    // never claims the host group itself.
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
    // A same-window overlay over this page (Home's
    // poster-actions / trailer): claim and watchdog stand
    // down behind it, and the rail leaves the focus
    // candidate set while it is up.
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
    val onFreshTopEnterNow by rememberUpdatedState(onFreshTopEnter)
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

    // Preferred/fallback identity are keys too: a preferred
    // gate that only appears once data lands (Home's
    // remembered poster) re-runs the claim under the same
    // token — still user-cancelable via the rail, so it
    // can never steal focus from a viewer already driving.
    LaunchedEffect(
        route, token, intent, windowInfo.isWindowFocused,
        preferredTargetGate, fallbackAnchorGate, freshTopTargetGate,
        claimEnabled, overlayOpen, isActiveHost
    ) {
        if (!claimEnabled) return@LaunchedEffect
        if (overlayOpen) return@LaunchedEffect
        if (!windowInfo.isWindowFocused) return@LaunchedEffect
        // Tab-aware: only the registered active host claims.
        // A leaving page still composed beside the entering
        // one stands down instead of fighting for focus.
        if (!coordinator.isActiveHost(route, hostGate, registrationSeq[0])) {
            return@LaunchedEffect
        }
        val freshTop = intent == TvEnterIntent.FRESH_TOP
        if (freshTop && freshInvokedToken[0] != token) {
            freshInvokedToken[0] = token
            lastFocusedGate.value = null
            coordinator.clearLastFocused(route)
            runCatching { onFreshTopEnterNow() }
        }
        if (coordinator.wasCancelledByUserRailInput(token)) {
            val outcome = TvClaimOutcome(TvClaimOutcomeKind.CANCELLED, null, null)
            coordinator.probeDeduped(
                "claim:$route:cancelled", "Focus claim",
                "Focus claim on $route: stood down — the viewer used the rail",
                "The entry claim for token $token on $route was cancelled by the " +
                    "viewer's own rail input before it delivered."
            )
            onClaimOutcome(outcome)
            return@LaunchedEffect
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
        if (freshTop && freshLandedGate != null) {
            coordinator.noteClaimDelivered(route, token)
            return@LaunchedEffect
        }
        if (!freshTop && (pageHasFocus || hostGate.isFocused ||
                externalFocusHeldNow)
        ) {
            coordinator.noteClaimDelivered(route, token)
            return@LaunchedEffect
        }
        if (freshTop && externalFocusHeldNow && !pageHasFocus) {
            coordinator.noteClaimDelivered(route, token)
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

        hostGate.awaitAttached(500L)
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
        var deadline = windowDeadline
        var triedKind: TvClaimTargetKind? = null
        var triedGate: FocusGate? = null
        var outcome: TvClaimOutcome? = null
        if (claimRunState.token != token) {
            claimRunState.reset(token)
        }
        if (pageHasFocus || hostGate.isFocused) {
            claimRunState.sawPageFocus = true
        }
        // In-flight witness for the coordinator's
        // idempotent-enter guard; finally clears it on
        // every exit, including effect cancellation.
        val claimRun = coordinator.beginClaim(route, token)
        try {
        while (outcome == null) {
            if (coordinator.wasCancelledByUserRailInput(token)) {
                outcome = TvClaimOutcome(TvClaimOutcomeKind.CANCELLED, null, null)
                break
            }
            // Overlay opened / another host took over
            // mid-claim: stand down silently, never steal
            // behind a sheet or into a leaving page.
            if (overlayOpenNow ||
                !coordinator.isActiveHost(route, hostGate, registrationSeq[0])
            ) {
                return@LaunchedEffect
            }
            // The viewer took the pill mid-claim: stand down
            // silently, exactly as if focus were in the page.
            if (externalFocusHeldNow && !pageHasFocus) {
                return@LaunchedEffect
            }
            if (pageHasFocus || hostGate.isFocused) {
                claimRunState.sawPageFocus = true
            }
            // Delivered = focus in the page — except
            // FRESH_TOP, where deep page focus is not the
            // landing OK asked for: only the fresh target
            // (or the top fallback/preferred when there is
            // no fresh target) settles it.
            val landedGate = when {
                freshTop && freshTopTargetGate?.isFocused == true ->
                    freshTopTargetGate
                freshTop && freshTopTargetGate == null &&
                    fallbackAnchorGate?.isFocused == true ->
                    fallbackAnchorGate
                freshTop && freshTopTargetGate == null &&
                    preferredTargetGate?.isFocused == true ->
                    preferredTargetGate
                freshTop -> triedGate?.takeIf { it.isFocused }
                pageHasFocus || hostGate.isFocused ->
                    triedGate ?: hostGate.takeIf { it.isFocused }
                else -> null
            }
            if (landedGate != null ||
                (!freshTop && (pageHasFocus || hostGate.isFocused))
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
            val restoreInFlight = lastFocusedGate.value.let { lg ->
                lg != null && !lg.isAttached && lg.hasLiveRestore &&
                    claimRunState.restoreInvokedAt != 0L &&
                    SystemClock.uptimeMillis() -
                    claimRunState.restoreInvokedAt < 1_600L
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
            if (claimRunState.restoreInvokedAt != 0L) {
                deadline = maxOf(
                    deadline,
                    claimRunState.restoreInvokedAt + 2_200L
                )
            }
            // No fallback stealing while a restore is in
            // flight (row 129): the pending window covers a
            // column scroll + row scroll + recomposition on
            // the 2 GB box; only after it expires may the
            // preferred/fallback rungs claim.
            val restorePending = restorable &&
                SystemClock.uptimeMillis() -
                claimRunState.restoreInvokedAt < 1_600L
            val rungGate: FocusGate? = when {
                // FRESH_TOP (OK Home): page-top target only,
                // waiting out the grace while the scroll-to-
                // top recomposes it; the fallback (same top
                // family on Home) only after grace. Never
                // last-focused, never a deep restore.
                freshTop && freshTopTargetGate?.isAttached == true ->
                    freshTopTargetGate
                freshTop && freshTopTargetGate != null &&
                    SystemClock.uptimeMillis() < preferredGraceDeadline ->
                    null
                freshTop && fallbackAnchorGate?.isAttached == true ->
                    fallbackAnchorGate
                freshTop && preferredTargetGate?.isAttached == true ->
                    preferredTargetGate
                freshTop -> null
                // The last place FIRST (1.22.15 — the ladder
                // used to claim the preferred entry ahead of
                // an attached last-focused control that had
                // no restoreAction, so re-entering a page
                // forgot where the viewer was): returning
                // lands back on the control the viewer left,
                // deep row or not.
                lastGate?.isAttached == true -> lastGate
                restorePending -> null
                preferredTargetGate?.isAttached == true ->
                    preferredTargetGate
                // Preferred named but not composed yet:
                // claim nothing this frame (see the grace
                // note above) — never the fallback, never
                // the host group (whose Default enter is
                // the page's first focusable, on Home the
                // switch pill again).
                preferredTargetGate != null &&
                    claimRunState.restoreInvokedAt == 0L &&
                    SystemClock.uptimeMillis() < preferredGraceDeadline ->
                    null
                fallbackAnchorGate?.isAttached == true ->
                    fallbackAnchorGate
                // Stay-enter pages never claim the host
                // group: its Default enter is the page's
                // first focusable (Home's pill).
                enterFallbackStay -> null
                hostGate.isAttached -> hostGate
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
                if (claimRunState.firstTryAt == 0L) {
                    claimRunState.firstTryAt =
                        SystemClock.uptimeMillis()
                }
                rungGate.tryRequestFocus()
            }
            if (externalFocusHeldNow && !pageHasFocus) {
                return@LaunchedEffect
            }
            if (pageHasFocus || hostGate.isFocused) {
                claimRunState.sawPageFocus = true
            }
            // Same delivered test as the loop top (fresh
            // needs its top target, restore needs page
            // focus) — checked again here so a same-frame
            // landing settles without another frame wait.
            val landedNow = if (freshTop) {
                freshTopTargetGate?.isFocused == true ||
                    (freshTopTargetGate == null &&
                        (fallbackAnchorGate?.isFocused == true ||
                            preferredTargetGate?.isFocused == true)) ||
                    triedGate?.isFocused == true
            } else {
                pageHasFocus || hostGate.isFocused
            }
            if (landedNow) {
                outcome = TvClaimOutcome(TvClaimOutcomeKind.DELIVERED, triedKind, triedGate)
                break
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
                    "The entry claim for token $token on $route delivered; the page " +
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
                    "The entry claim for token $token on $route timed out (~600 ms): " +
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
        onClaimOutcome(settled)
        } finally {
            coordinator.endClaim(claimRun)
        }
    }

    // Idle / time-degradation recovery (1.22.18, hardened
    // into a periodic watchdog): the focused node can die
    // while the app sits idle (hero rotation, data
    // republish, row recycling) or the window loses and
    // regains focus (chat app in front), leaving focus
    // NOWHERE — Left never reaches the rail because no
    // node holds focus to move from, and it gets worse
    // the longer the app sits. Reopening worked because
    // every witness was fresh; this loop is the in-place
    // equivalent. Every ~900 ms, only while this host is
    // the registered active tab page, the window is
    // focused, no overlay is up and claims are enabled:
    // if focus is in neither page nor rail nor the
    // deliberate outside control for two consecutive
    // checks AND the entry token has settled (delivered,
    // user-cancelled on the rail, or older than 4 s — a
    // fresh entry still loading is never restarted), mint
    // a RESTORE token: the ladder returns to the same
    // row/item and Left-to-rail works again. Cooldown
    // 3 s between recoveries; the probe is deduped, so a
    // permanently-detached page retries quietly instead
    // of flooding. Dialog-window overlays keep the main
    // window unfocused (guard above); same-window
    // overlays report through [overlayOpen]; sheets
    // inside the host keep pageHasFocus true. The shell
    // adds the event-driven twin: a D-pad press while
    // focus is nowhere recovers immediately (TvShell).
    LaunchedEffect(
        route, claimEnabled, overlayOpen, windowInfo.isWindowFocused
    ) {
        if (!claimEnabled || overlayOpen ||
            !windowInfo.isWindowFocused
        ) {
            return@LaunchedEffect
        }
        var nowhereTicks = 0
        var lastRecoveryAt = 0L
        while (true) {
            delay(900L)
            val settled = coordinator.claimDeliveredFor(
                route, coordinator.entryToken
            ) || coordinator.wasCancelledByUserRailInput(
                coordinator.entryToken
            ) || SystemClock.uptimeMillis() -
                coordinator.tokenMintedAtMs > 4_000L
            if (!settled || pageHasFocus || hostGate.isFocused ||
                externalFocusHeldNow || overlayOpenNow ||
                coordinator.railFocused ||
                !windowInfo.isWindowFocused ||
                !coordinator.isActiveHost(
                    route, hostGate, registrationSeq[0]
                )
            ) {
                nowhereTicks = 0
                continue
            }
            nowhereTicks++
            val now = SystemClock.uptimeMillis()
            if (nowhereTicks >= 2 && now - lastRecoveryAt > 3_000L) {
                nowhereTicks = 0
                lastRecoveryAt = now
                coordinator.probeDeduped(
                    "claim:$route:idle-recovery", "Focus claim",
                    "Focus claim on $route: idle recovery — focus was nowhere",
                    "Focus held by neither page nor rail after " +
                        "idle/window return; minting a RESTORE " +
                        "entry token to return to the same place " +
                        "so nav is reachable again."
                )
                coordinator.requestEnter(route, TvEnterIntent.RESTORE)
            }
        }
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
                coordinator.notePageFocus(
                    route, hostGate, registrationSeq[0], it.hasFocus
                )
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
                    if (coordinator.intentFor(route) ==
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
                    val restorePending = last != null &&
                        !last.isAttached && last.hasLiveRestore &&
                        restoreEnter.gate === last &&
                        now - restoreEnter.invokedAtMs < 1_600L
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
                            // first gate that attaches.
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
    var sawPageFocus: Boolean = false

    fun reset(newToken: Int) {
        token = newToken
        restoreGate = null
        restoreInvokedAt = 0L
        firstTryAt = 0L
        sawPageFocus = false
    }
}
