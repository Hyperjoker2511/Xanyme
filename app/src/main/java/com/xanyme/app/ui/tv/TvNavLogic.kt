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
                TvRailAction.EnterPage(
                    route = currentRoute,
                    intent = if (currentRoute == "home") {
                        TvEnterIntent.FRESH_TOP
                    } else {
                        TvEnterIntent.RESTORE
                    }
                )
            } else {
                TvRailAction.Navigate(
                    route = focusedRoute,
                    armFreshTop = focusedRoute == "home"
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
