package com.xanyme.app.ui.tv

/**
 * The TV nav state machine, as pure decisions
 * (1.22.21 nav root-cause round).
 *
 * Root cause of "nav stuck again, regressing each
 * update": focus truth was distributed across a dozen
 * mutable witnesses (rail-open flag, overlay flag,
 * active-host registration, page/rail focus counts,
 * delivered/cancelled token marks) with no single
 * owner. Any one witness stuck after idle / dispose /
 * recreate blocked every recovery road at once, and
 * reopening the app reset them all — which is why it
 * always worked again after a reopen and got worse
 * the longer the app sat. Each fix added another
 * witness, so each update regressed differently.
 *
 * The deterministic shape that replaces it:
 *  - ROUTE IS TRUTH. The shell's current route decides
 *    which door is selected, which page host may claim,
 *    and where Right/Centre enter. A host registered
 *    for any other route is inert, however it arrived.
 *  - RAIL KEYS ARE EXPLICIT. Up/Down focus the
 *    neighbouring door by name, Left stays, Right
 *    enters the showing page (restore), Centre enters
 *    the showing page (Home fresh, others restore) or
 *    navigates. No geometric search ever leaves the
 *    rail, and no focusProperties link names a gate
 *    captured at composition time (the stale-gate
 *    class: the link could name the previous page's
 *    host, or a detached requester).
 *  - RECOVERY IS EVENT-DRIVEN. A key press that finds
 *    focus nowhere, a window-focus regain, an overlay
 *    closing, a host becoming the current route's host,
 *    or the page losing focus to nowhere each re-run
 *    the one entry claim. There is no periodic
 *    watchdog: nothing steals focus on a timer, and
 *    nothing can be trapped by a timer's guard flags.
 *  - ENTRY IS IDEMPOTENT AND ALWAYS RECOVERABLE. A
 *    duplicate enter while the same entry is still
 *    claiming is the same entry; any enter after the
 *    claim settled, timed out or was cancelled by the
 *    viewer's own rail input mints afresh.
 *
 * These functions are the decisions; TvRail, TvShell
 * and TvShellFocusCoordinator only execute them.
 * Pure, so the contract tests drive every door/key
 * combination directly.
 */

/** How an entry claim was minted. ARRIVAL is the
 *  automatic claim at tab settle; EXPLICIT is the
 *  viewer's own Right/Centre enter; RECOVERY is focus
 *  found nowhere. The arrival law (1.23.0) binds only
 *  ARRIVAL: focus lands shortly after settle or the
 *  rail stays in the viewer's control — never a
 *  seconds-late steal. An explicit enter keeps the
 *  longer same-place restore window, because the
 *  viewer asked to go back to that exact place. */
enum class TvClaimOrigin { ARRIVAL, EXPLICIT, RECOVERY }

const val TV_ARRIVAL_PREFERRED_GRACE_MS = 400L
const val TV_ARRIVAL_NO_FALLBACK_GRACE_MS = 700L
const val TV_ARRIVAL_DEADLINE_MS = 1_000L
const val TV_ARRIVAL_RESTORE_PENDING_MS = 800L
const val TV_EXPLICIT_RESTORE_PENDING_MS = 1_600L
const val TV_LONG_PREFERRED_GRACE_MS = 2_500L

/** Home's hard preferred-grace cap, every origin
 *  (1.23.13 Home freeze): a pending Details return,
 *  an explicit Right and focus-nowhere recovery all
 *  wait at most this long for the preferred rung —
 *  the long grace survives only on pages that do
 *  not supply a cap. The claim's hard deadline is
 *  the cap plus one rung budget (below), so the
 *  fallback/host rung unlocked at grace expiry
 *  still gets its landing window inside the cap. */
const val TV_HOME_CLAIM_CAP_MS = 700L
const val TV_CLAIM_RUNG_BUDGET_MS = 300L

/** Hard claim deadline offset from token mint for a
 *  capped claim: grace cap + one rung budget. Pure. */
fun tvClaimHardDeadlineMs(
    tokenMintedAtMs: Long,
    capMs: Long
): Long = tokenMintedAtMs + capMs +
    TV_CLAIM_RUNG_BUDGET_MS

/** Preferred grace for one claim, from observed facts.
 *  Rail-focused arrival with an attached fallback waits
 *  only ~400 ms for the preferred rung, then the
 *  fallback lands. Rail-focused arrival with nothing
 *  attached waits ~700 ms for a rung to compose, then
 *  the host rung / stand-down decides inside the
 *  arrival deadline. The long grace survives only
 *  where nobody is visibly waiting on the rail
 *  (focus nowhere, cold start) or the viewer
 *  explicitly entered. Pure. */
fun tvPreferredGraceMs(
    origin: TvClaimOrigin,
    railFocused: Boolean,
    fallbackAttached: Boolean,
    capMs: Long? = null
): Long {
    val base = when {
        origin == TvClaimOrigin.ARRIVAL && railFocused &&
            fallbackAttached ->
            TV_ARRIVAL_PREFERRED_GRACE_MS
        origin == TvClaimOrigin.ARRIVAL && railFocused ->
            TV_ARRIVAL_NO_FALLBACK_GRACE_MS
        else -> TV_LONG_PREFERRED_GRACE_MS
    }
    if (capMs == null) return base
    // Capped page (Home): the cap binds EVERY origin
    // and every focus state — arrival, explicit
    // Right, recovery, focus nowhere, pending
    // return. Arrival on the rail keeps its shorter
    // beat; explicit/recovery get the full cap so a
    // same-place poster composing inside it wins
    // over the attached fallback. A cap of 0
    // (detached hero, attached rows, nothing to
    // restore) yields at once so the hero never
    // blocks the rows.
    return minOf(base, capMs).coerceAtLeast(0L)
}

/** How long a detached last-focused gate's live
 *  restore may block the preferred rung. Arrival is
 *  capped at ~800 ms; an explicit Right keeps the
 *  full same-place window. Pure. */
fun tvRestorePendingMs(
    origin: TvClaimOrigin,
    capMs: Long? = null
): Long {
    val base = if (origin == TvClaimOrigin.ARRIVAL) {
        TV_ARRIVAL_RESTORE_PENDING_MS
    } else {
        TV_EXPLICIT_RESTORE_PENDING_MS
    }
    // A capped page's same-place restore lives inside
    // the same budget as its grace: the scroll starts
    // at mint, so the poster composes inside the cap
    // or the fallback lands — never a 1.6 s hold.
    return if (capMs == null) base else minOf(base, capMs)
}

/** Whether an ARRIVAL claim/restore may still land:
 *  while the viewer sits on the rail, nothing from an
 *  automatic arrival may claim focus (or scroll the
 *  page) past the arrival deadline — the rail stays
 *  in the viewer's control and Right/OK mints a fresh
 *  explicit entry. Explicit/recovery entries and
 *  focus-nowhere recovery are not bound by it. Every
 *  restore coroutine checks this before every claim,
 *  not only the host loop (NO-GO P1-3). Pure. */
fun tvArrivalWindowOpen(
    origin: TvClaimOrigin,
    railFocused: Boolean,
    nowMs: Long,
    tokenMintedAtMs: Long,
    capMs: Long? = null
): Boolean {
    // Capped page: the window closes at the hard
    // deadline for every origin and focus state —
    // no restore, scroll or host jump may land past
    // it, whoever minted the token.
    if (capMs != null) {
        return nowMs <= tvClaimHardDeadlineMs(
            tokenMintedAtMs, capMs
        )
    }
    return !(origin == TvClaimOrigin.ARRIVAL &&
        railFocused &&
        nowMs > tokenMintedAtMs + TV_ARRIVAL_DEADLINE_MS)
}

/** Whether an entry scroll (return row, fresh top)
 *  may move the page: never while the viewer is
 *  driving the rail (token cancelled by rail input,
 *  or an arrival already past its deadline standing
 *  down on the rail) — the page must not yank behind
 *  the expanded rail. Pure. */
fun tvEntryScrollAllowed(
    origin: TvClaimOrigin,
    railFocused: Boolean,
    cancelledByUser: Boolean,
    nowMs: Long,
    tokenMintedAtMs: Long,
    capMs: Long? = null
): Boolean {
    // A viewer-cancelled token never scrolls the page,
    // focus on the rail or nowhere: the press that
    // cancelled it owns the screen now.
    if (cancelledByUser) return false
    // Capped page: entry scrolls (return row, fresh
    // top, restore column/row) run only inside the
    // claim window, every origin — a late data
    // publish cannot yank the column seconds after
    // the claim stood down on the rail.
    if (capMs != null) {
        return tvArrivalWindowOpen(
            origin, railFocused, nowMs,
            tokenMintedAtMs, capMs
        )
    }
    return !railFocused || tvArrivalWindowOpen(
        origin, railFocused, nowMs, tokenMintedAtMs
    )
}

/** A remote key pressed while a rail door holds focus. */
enum class TvRailKey { UP, DOWN, LEFT, RIGHT, CENTRE }

/** What the rail does with one key press. */
sealed interface TvRailAction {
    /** Focus the rail door at [index] (explicit, by name). */
    data class FocusRail(val index: Int) : TvRailAction

    /** Stay on the focused door; consume the key. */
    data object Stay : TvRailAction

    /** Enter the page already showing, with [intent]. */
    data class EnterPage(
        val route: String,
        val intent: TvEnterIntent
    ) : TvRailAction

    /** Navigate to another door's page. [armFreshTop]
     *  is the OK-Home rule: arriving Home lands on the
     *  hero/top, never the deep row left behind. */
    data class Navigate(
        val route: String,
        val armFreshTop: Boolean
    ) : TvRailAction
}

/**
 * One rail key press, decided. [routes] is the rail
 * order, [currentRoute] the route actually showing
 * (the shell's truth, never a host registration),
 * [focusedIndex] the door holding focus.
 */
fun tvRailAction(
    routes: List<String>,
    currentRoute: String,
    focusedIndex: Int,
    key: TvRailKey
): TvRailAction {
    if (routes.isEmpty() || focusedIndex !in routes.indices) {
        return TvRailAction.Stay
    }
    val focusedRoute = routes[focusedIndex]
    return when (key) {
        TvRailKey.UP ->
            if (focusedIndex == 0) {
                TvRailAction.Stay
            } else {
                TvRailAction.FocusRail(focusedIndex - 1)
            }
        TvRailKey.DOWN ->
            if (focusedIndex == routes.lastIndex) {
                TvRailAction.Stay
            } else {
                TvRailAction.FocusRail(focusedIndex + 1)
            }
        // Left from the rail goes nowhere: the rail is
        // the leftmost surface. Consumed, never a
        // geometric search that could land anywhere.
        TvRailKey.LEFT -> TvRailAction.Stay
        // Right enters the SHOWING page at the same
        // place, whichever door holds focus — the page
        // on screen is the destination, never the
        // focused door's page and never a stale host's.
        TvRailKey.RIGHT -> TvRailAction.EnterPage(
            route = currentRoute,
            intent = TvEnterIntent.RESTORE
        )
        TvRailKey.CENTRE ->
            if (focusedRoute == currentRoute) {
                // Patch B (owner TV: nav stuck on Home,
                // Home can't go): OK on the showing page's
                // door ENTERS that page at the same place —
                // Home included. The old Home-only Stay was
                // a dead press: focus sat on the Home door
                // and OK did nothing, while every other
                // page entered. The leaked-press guards
                // (TvRailPressGuard + Home entry window)
                // still stop this press activating hero
                // Play; the NEXT OK is the viewer's own.
                TvRailAction.EnterPage(
                    route = currentRoute,
                    intent = TvEnterIntent.RESTORE
                )
            } else {
                TvRailAction.Navigate(
                    route = focusedRoute,
                    armFreshTop = false
                )
            }
    }
}

/**
 * Whether an event that found focus nowhere should
 * mint a recovery entry for the showing page. Every
 * input is an observed fact at the event, not a
 * remembered flag: the route is a tab route, neither
 * rail nor page holds focus, the showing route has a
 * registered host to claim into, and no LIVE entry
 * claim is already running for it (that claim IS the
 * recovery; a duplicate mint would restart it). A
 * claim that has run past its spent threshold with
 * focus still nowhere is not live recovery any more —
 * it is the stuck state itself (a ladder waiting on
 * an unlandable rung, a grace that will not land) —
 * so recovery PREEMPTS it with a fresh token instead
 * of standing down and being spent by it, press after
 * press, until another page happened to reset things.
 * Overlay state is deliberately NOT an input: a
 * dialog-window overlay never delivers its keys to
 * the shell, and a same-window overlay's claim stands
 * down inside the host until it closes — gating
 * recovery on an overlay flag is what turned one
 * stuck flag into a permanent trap.
 */
fun tvShouldRecoverFocus(
    isTabRoute: Boolean,
    railFocused: Boolean,
    pageFocused: Boolean,
    hostRegisteredForRoute: Boolean,
    claimInFlight: Boolean,
    claimSpent: Boolean = false
): Boolean =
    isTabRoute && !railFocused && !pageFocused &&
        hostRegisteredForRoute &&
        (!claimInFlight || claimSpent)

/**
 * Whether an enter request is the SAME entry as the
 * one already minted (idempotent: do not mint again)
 * or a new entry (mint afresh, always recoverable).
 * Same route + same intent, not yet delivered, not
 * cancelled by the viewer's rail input, and either
 * still claiming or minted a beat ago (the claim
 * effect has not started yet) is the same entry.
 * Anything settled, timed out, cancelled, or for a
 * different route/intent is a new entry.
 */
/**
 * Whether the page OBSERVABLY holds focus. The page
 * host's hasFocus Boolean and the rail gates' focused
 * flags are two witnesses to the ONE focus; when they
 * contradict (host says page, a rail door says rail —
 * the host Boolean went stale when its focused node
 * was disposed by a data republish / hero rotation /
 * idle recycle and the loss callback never arrived),
 * the rail door's own node observation wins. The
 * stale-true host Boolean was the Home-only trap:
 * every entry claim read "focus already in page",
 * marked its token delivered and never claimed, press
 * after press, until leaving Home disposed the host
 * and its Boolean with it — going to another page and
 * back was the only fix. Biasing to "not in page"
 * here is safe: the claim then re-requests the rung
 * the viewer is entering to, which is the press's
 * whole intent.
 */
fun tvPageFocusObserved(
    pageHasFocus: Boolean,
    hostGateFocused: Boolean,
    railFocused: Boolean
): Boolean =
    (pageHasFocus || hostGateFocused) && !railFocused

/**
 * Whether a RE-PRESS of Right/Centre on the rail
 * preempts the entry claim already running instead
 * of being duplicate-suppressed behind it. A live
 * claim is the same entry (duplicate, stand down);
 * a SPENT claim (running past its threshold with
 * focus still not observed in the page — waiting on
 * a detached hero gate, a grace that will not land)
 * is the stuck state itself, and the viewer's fresh
 * press is the explicit recovery event: mint afresh
 * and try the host same-frame again, rather than
 * spending press after press until the claim's own
 * deadline or another page resets things. Focus
 * observed in the page never preempts — the entry
 * already landed.
 */
fun tvShouldPreemptEnterOnRepress(
    duplicateEnter: Boolean,
    claimSpent: Boolean,
    pageFocusObserved: Boolean,
    origin: TvClaimOrigin = TvClaimOrigin.EXPLICIT
): Boolean =
    duplicateEnter && !pageFocusObserved &&
        (claimSpent || origin == TvClaimOrigin.ARRIVAL)

/**
 * Whether the entry claim may fall through to its
 * LAST rung: the host group itself, whose Default
 * enter lands on whatever focusable the page actually
 * has composed. Home is the only page whose named
 * rungs can all name ONE gate (preferred = fallback
 * = fresh-top = hero Play, and its same-frame enter
 * stays by design), so a poisoned or scrolled-out
 * Play gate left the ladder with nowhere distinct to
 * fall through to — every other page reaches the
 * host rung, Home timed out and retried the same
 * gate. The host rung is recovery only, never the
 * entry road: it waits until no named rung is
 * available (attached and unspent) AND either the
 * preferred grace has expired (a late-composing
 * target had its chance) or every named rung is
 * already spent/absent, and it never runs behind an
 * overlay, on the page's deliberate outside control,
 * after the viewer's rail cancel, or while a
 * deep-row restore is still in flight (that landing
 * is the place the viewer asked to return to).
 */
fun tvShouldClaimHostLastResort(
    overlayOpen: Boolean,
    externalFocusHeld: Boolean,
    cancelledByUser: Boolean,
    restorePending: Boolean,
    namedRungAvailable: Boolean,
    allNamedRungsSpentOrAbsent: Boolean,
    graceExpired: Boolean,
    origin: TvClaimOrigin = TvClaimOrigin.EXPLICIT,
    railFocused: Boolean = false,
    arrivalWindowOpen: Boolean = true,
    claimWindowOpen: Boolean = true
): Boolean =
    !overlayOpen && !externalFocusHeld &&
        !cancelledByUser && !restorePending &&
        !namedRungAvailable &&
        (allNamedRungsSpentOrAbsent || graceExpired) &&
        // Capped page: no host jump past the hard
        // deadline, any origin, focus anywhere. A
        // viewer's forcing press is the one road past
        // it, and it lands the fallback/host at once
        // through the enter lambda, not this rung.
        claimWindowOpen &&
        // Arrival law: no host last-resort jump seconds
        // after settle while the viewer sits on the
        // rail. Inside the short arrival window it may
        // land; past it the claim stands down and the
        // next Right/OK mints a fresh explicit entry.
        !(origin == TvClaimOrigin.ARRIVAL &&
            railFocused && !arrivalWindowOpen)

fun tvIsDuplicateEnter(
    entryToken: Int,
    entryRoute: String?,
    entryIntent: TvEnterIntent,
    route: String,
    intent: TvEnterIntent,
    delivered: Boolean,
    cancelledByUser: Boolean,
    claimInFlight: Boolean,
    tokenAgeMs: Long
): Boolean =
    entryToken > 0 && entryRoute == route &&
        entryIntent == intent && !delivered &&
        !cancelledByUser &&
        (claimInFlight || tokenAgeMs < 350L)

/**
 * Whether a viewer's press FORCES the running claim
 * to its fallback/host rung now instead of minting a
 * fresh token. A re-press of Right/Centre (or a
 * recovery press) behind a live claim used to either
 * duplicate-suppress (press spent, viewer frozen on
 * the rail) or preempt-mint (a fresh long grace —
 * press after press, each restarting the wait).
 * Forcing keeps the SAME token and deadline: the
 * grace and restore-pending waits end at once, an
 * attached preferred/last-focused rung still wins,
 * otherwise the fallback (or host Default onto the
 * attached rows) lands this frame. Focus already in
 * the page never forces — the entry landed.
 */
fun tvForceFallbackOnPress(
    duplicateEnter: Boolean,
    claimInFlight: Boolean,
    pageFocusObserved: Boolean
): Boolean =
    (duplicateEnter || claimInFlight) &&
        !pageFocusObserved

/**
 * Whether a viewer's FIRST explicit enter press
 * behind a running ARRIVAL claim UPGRADES that claim
 * to explicit instead of forcing its fallback. The
 * arrival claim is automatic — the viewer never asked
 * for its short grace — so their Right/Centre is not
 * a re-press: it honours the claim already running
 * (same token, same mint/deadline, same restore /
 * same-place target) under explicit rules, rather
 * than skipping the remembered place to the fallback
 * rung. A press behind an already-explicit (or
 * recovery) claim, a SPENT claim the viewer has
 * already waited out, or a claim already forced to
 * its fallback is a true re-press and still forces
 * (tvForceFallbackOnPress). Pure.
 */
fun tvUpgradeArrivalOnExplicitPress(
    origin: TvClaimOrigin,
    duplicateEnter: Boolean,
    claimSpent: Boolean,
    forceFallbackAlready: Boolean
): Boolean =
    duplicateEnter &&
        origin == TvClaimOrigin.ARRIVAL &&
        !claimSpent && !forceFallbackAlready

/** Where a claim that ends without landing leaves
 *  focus. TIMEOUT/CANCELLED with focus nowhere is
 *  never ownerless: the rail door for the showing
 *  route takes focus, so the next press always has
 *  an owner. Focus on the rail/page, a deliberate
 *  outside control, or an open overlay already has
 *  an owner and is never stolen from. Pure. */
enum class TvTimeoutLanding { RAIL, KEEP_OWNER }

fun tvTimeoutLanding(
    railFocused: Boolean,
    pageFocused: Boolean,
    externalFocusHeld: Boolean,
    overlayOpen: Boolean
): TvTimeoutLanding =
    if (!railFocused && !pageFocused &&
        !externalFocusHeld && !overlayOpen
    ) {
        TvTimeoutLanding.RAIL
    } else {
        TvTimeoutLanding.KEEP_OWNER
    }

/**
 * The HOME pending-return id a navigation may leave
 * behind, scoped to its origin. Only a Home-origin
 * open may arm Home's pending return; an open from
 * any other door/drill clears it, so a Library/
 * Search/Browse/Details-related id can never surface
 * later as a stale Home return holding entry in a
 * grace wait for a poster the viewer never left
 * Home from. This scopes ONLY Home's own return
 * (TvFocusMemory.homeReturnId): the all-doors
 * lastDetailsId is written for every open, so the
 * other doors keep their same-place return. Phone
 * is untouched (the memory is a TV focus road; the
 * phone keeps its shipped write). Pure.
 */
fun tvHomeReturnIdForOrigin(
    originRoute: String?,
    id: Int,
    isTv: Boolean
): Int? = if (!isTv || originRoute == "home") id else null

/** Last rail Centre/Navigate press time. A page
 * activation from the SAME press (the navigating Centre
 * leaking into the auto-focused hero Play / CW card) is
 * never user intent: nav taps only navigate (owner
 * 2026-12-19: Home tap played video, Sources tap opened
 * browse). But the old flat 1200 ms window also
 * swallowed the viewer's NEXT, deliberate OK on hero
 * Play (fresh review P2 — Home OK guard must not
 * swallow hero): a fresh Centre DOWN seen after the
 * rail press armed is a new press, and its activation
 * is allowed at once. The shell notes every Centre
 * down in preview (parent first, before the rail door
 * arms), so the rail press itself never counts as its
 * own fresh press; the leaked activation has no down
 * between arm and activation and stays blocked. The
 * 1200 ms window remains the backstop for activations
 * with no press identity at all (stale-tree clicks). */
object TvRailPressGuard {
    @Volatile var lastPressMs: Long = 0L
    @Volatile var freshCentreDownMs: Long = 0L

    fun arm() {
        lastPressMs = android.os.SystemClock.uptimeMillis()
        freshCentreDownMs = 0L
    }

    /** A Centre/Enter down anywhere in the shell. */
    fun noteCentreDown() {
        freshCentreDownMs =
            android.os.SystemClock.uptimeMillis()
    }

    fun activationAllowed(): Boolean =
        tvRailActivationAllowed(
            lastPressMs, freshCentreDownMs,
            android.os.SystemClock.uptimeMillis()
        )

    /** True when a fresh press began after [sinceMs]
     *  (the Home entry window's version of the rule). */
    fun freshPressAfter(sinceMs: Long): Boolean =
        freshCentreDownMs > sinceMs && freshCentreDownMs > 0L
}

/** Pure guard decision: allowed when a fresh Centre
 *  down followed the rail press, or the leak window has
 *  passed. A future/armed-at-zero stamp never blocks. */
fun tvRailActivationAllowed(
    lastPressMs: Long,
    freshCentreDownMs: Long,
    nowMs: Long
): Boolean =
    lastPressMs <= 0L ||
        (freshCentreDownMs > lastPressMs &&
            freshCentreDownMs <= nowMs) ||
        nowMs - lastPressMs > 1200L
