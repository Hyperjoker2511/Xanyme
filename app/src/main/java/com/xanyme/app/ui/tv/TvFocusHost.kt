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

    private var userRailToken: Int = -1

    private var activePageHostGate: FocusGate? = null
    private var activePageRoute: String? = null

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

    fun onRouteChanged() {
        entryToken++
    }

    /** Re-selecting the showing page's rail item: enter the page. */
    fun requestEnterCurrentPage() {
        entryToken++
    }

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

    internal fun registerActivePage(route: String, gate: FocusGate) {
        activePageRoute = route
        activePageHostGate = gate
    }

    internal fun unregisterActivePage(route: String, gate: FocusGate) {
        if (activePageHostGate === gate) {
            activePageHostGate = null
            activePageRoute = null
        }
    }

    /** The rail Right link's target: the active page's host gate, attach-aware. */
    fun activePageHostGateOrDefault(): FocusRequester =
        activePageHostGate?.requesterOrDefault() ?: FocusRequester.Default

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
    onClaimOutcome: (TvClaimOutcome) -> Unit = {},
    content: @Composable (onChildFocused: (FocusGate) -> Unit) -> Unit
) {
    val hostGate = remember(route) { FocusGate() }
    val lastFocusedGate = remember(route) { mutableStateOf<FocusGate?>(null) }
    var pageHasFocus by remember(route) { mutableStateOf(false) }
    var hostBounds by remember(route) { mutableStateOf<Rect?>(null) }
    val windowInfo = LocalWindowInfo.current
    val token = coordinator.entryToken
    val externalFocusHeldNow by rememberUpdatedState(externalFocusHeld)

    DisposableEffect(route, hostGate) {
        coordinator.registerActivePage(route, hostGate)
        onDispose { coordinator.unregisterActivePage(route, hostGate) }
    }

    // Preferred/fallback identity are keys too: a preferred
    // gate that only appears once data lands (Home's
    // remembered poster) re-runs the claim under the same
    // token — still user-cancelable via the rail, so it
    // can never steal focus from a viewer already driving.
    LaunchedEffect(
        route, token, windowInfo.isWindowFocused,
        preferredTargetGate, fallbackAnchorGate, claimEnabled
    ) {
        if (!claimEnabled) return@LaunchedEffect
        if (!windowInfo.isWindowFocused) return@LaunchedEffect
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
        // outside control (Home's pill): no claim runs,
        // nothing to report.
        if (pageHasFocus || externalFocusHeldNow) return@LaunchedEffect

        hostGate.awaitAttached(500L)
        val claimStart = SystemClock.uptimeMillis()
        // Preferred grace: when the page HAS a preferred
        // content target that has not composed yet (Home's
        // hero Play while the first lists load), WAIT for
        // it instead of instantly claiming the fallback
        // anchor. The old ladder claimed the fallback on
        // the first frame — on Home that is the Anime /
        // Source switch pill — so the app opened on the
        // pill (or, once the viewer pressed Right from the
        // rail, side-jumped to it), pageHasFocus then read
        // true, and Play never got its claim when it
        // arrived. The fallback is only for a page whose
        // preferred target genuinely never appears
        // (error / empty), so it waits out this grace.
        val preferredGraceDeadline = claimStart + 2_500L
        val deadline = claimStart +
            if (preferredTargetGate != null) 2_600L else 600L
        var triedKind: TvClaimTargetKind? = null
        var triedGate: FocusGate? = null
        var outcome: TvClaimOutcome? = null
        // 1.22.10 scroll-then-claim: a last-focused lazy row
        // that scrolled out of composition carries a restore
        // action (scroll back to it). Invoke once, wait for
        // it to attach, then claim it; if it never attaches,
        // fall through to the always-composed fallback —
        // never Cancel/stay on the rail.
        var restoreInvokedAt = 0L
        while (outcome == null) {
            if (coordinator.wasCancelledByUserRailInput(token)) {
                outcome = TvClaimOutcome(TvClaimOutcomeKind.CANCELLED, null, null)
                break
            }
            // The viewer took the pill mid-claim: stand down
            // silently, exactly as if focus were in the page.
            if (externalFocusHeldNow && !pageHasFocus) {
                return@LaunchedEffect
            }
            if (pageHasFocus) {
                outcome = TvClaimOutcome(TvClaimOutcomeKind.DELIVERED, triedKind, triedGate)
                break
            }
            val lastGate = lastFocusedGate.value
            val restorable = lastGate != null && !lastGate.isAttached &&
                lastGate.restoreAction != null
            if (restorable && restoreInvokedAt == 0L) {
                restoreInvokedAt = SystemClock.uptimeMillis()
                runCatching { lastGate?.restoreAction?.invoke() }
            }
            val restorePending = restorable &&
                SystemClock.uptimeMillis() - restoreInvokedAt < 1_200L
            val rungGate: FocusGate? = when {
                // A restorable last-focused row outranks the
                // preferred entry: returning from the rail
                // lands back on the row the viewer left.
                lastGate?.isAttached == true &&
                    lastGate.restoreAction != null -> lastGate
                restorePending -> null
                preferredTargetGate?.isAttached == true ->
                    preferredTargetGate
                lastFocusedGate.value?.isAttached == true ->
                    lastFocusedGate.value
                // Preferred named but not composed yet:
                // claim nothing this frame (see the grace
                // note above) — never the fallback, never
                // the host group (whose Default enter is
                // the page's first focusable, on Home the
                // switch pill again).
                preferredTargetGate != null &&
                    restoreInvokedAt == 0L &&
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
                rungGate.tryRequestFocus()
            }
            if (externalFocusHeldNow && !pageHasFocus) {
                return@LaunchedEffect
            }
            if (pageHasFocus) {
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
            TvClaimOutcomeKind.DELIVERED -> coordinator.probeDeduped(
                "claim:$route:delivered:${settled.target}", "Focus claim",
                "Focus claim on $route: focus landed in the page (${settled.target})",
                "The entry claim for token $token on $route delivered; the page " +
                    "observed focus inside itself, on the ${settled.target} rung."
            )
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
    }

    // Enter-restore attempts (fresh review): the first
    // enter on a detached restorable row scrolls + stays;
    // a SECOND enter must reach the fallback ladder
    // (Refresh/preferred) instead of Cancel every time.
    var restoreEnterGate by remember(route) { mutableStateOf<FocusGate?>(null) }
    var restoreEnterAttempts by remember(route) { mutableStateOf(0) }
    val reporter: (FocusGate) -> Unit = remember(route) {
        { gate -> lastFocusedGate.value = gate }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { hostBounds = it.boundsInWindow() }
            .onFocusChanged { pageHasFocus = it.hasFocus }
            .focusRequester(hostGate.requester)
            .focusProperties {
                enter = {
                    // Detached but restorable last row: scroll
                    // it back (its restore claims focus once
                    // attached); stay this frame, never trap —
                    // the fallback below is reached on the
                    // next enter if the row never returns.
                    val last = lastFocusedGate.value
                    if (last != null && !last.isAttached &&
                        last.restoreAction != null &&
                        !(restoreEnterGate === last &&
                            restoreEnterAttempts >= 1)
                    ) {
                        if (restoreEnterGate !== last) {
                            restoreEnterGate = last
                            restoreEnterAttempts = 0
                        }
                        restoreEnterAttempts += 1
                        runCatching { last.restoreAction?.invoke() }
                        FocusRequester.Cancel
                    } else {
                    if (last == null || last.isAttached) {
                        restoreEnterGate = null
                        restoreEnterAttempts = 0
                    }
                    lastFocusedGate.value?.takeIf { it.isAttached }?.requesterOrDefault()
                        ?: preferredTargetGate?.takeIf { it.isAttached }?.requesterOrDefault()
                        ?: fallbackAnchorGate?.takeIf { it.isAttached }?.requesterOrDefault()
                        ?: if (enterFallbackStay) {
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
                        } else {
                            FocusRequester.Default
                        }
                    }
                }
                exit = { direction ->
                    if (direction == FocusDirection.Left) {
                        coordinator.railGateFor(route).requesterOrDefault()
                    } else {
                        FocusRequester.Default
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
