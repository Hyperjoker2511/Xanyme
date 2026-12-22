package com.xanyme.app

import com.xanyme.app.ui.tv.TvEnterIntent
import com.xanyme.app.ui.tv.TvRailAction
import com.xanyme.app.ui.tv.TvRailKey
import com.xanyme.app.ui.tv.tvIsDuplicateEnter
import com.xanyme.app.ui.tv.tvPageFocusObserved
import com.xanyme.app.ui.tv.tvShouldClaimHostLastResort
import com.xanyme.app.ui.tv.tvShouldPreemptEnterOnRepress
import com.xanyme.app.ui.tv.tvRailAction
import com.xanyme.app.ui.tv.tvShouldRecoverFocus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The TV nav state machine (1.22.21 root-cause round):
 * route is truth, rail keys explicit, recovery
 * event-driven, entry idempotent and always
 * recoverable. Every door/key combination is driven
 * here so a regression in one door cannot hide.
 */
class TvNavLogicTest {

    private val routes = listOf(
        "home", "search", "sources", "library",
        "history", "downloads", "schedule", "settings"
    )

    @Test
    fun upDownWalkNeighboursAndStayAtEnds() {
        for (i in routes.indices) {
            val up = tvRailAction(
                routes, routes[i], i, TvRailKey.UP
            )
            if (i == 0) {
                assertEquals(TvRailAction.Stay, up)
            } else {
                assertEquals(TvRailAction.FocusRail(i - 1), up)
            }
            val down = tvRailAction(
                routes, routes[i], i, TvRailKey.DOWN
            )
            if (i == routes.lastIndex) {
                assertEquals(TvRailAction.Stay, down)
            } else {
                assertEquals(TvRailAction.FocusRail(i + 1), down)
            }
        }
    }

    @Test
    fun leftAlwaysStays() {
        for (i in routes.indices) {
            for (current in routes) {
                assertEquals(
                    TvRailAction.Stay,
                    tvRailAction(routes, current, i, TvRailKey.LEFT)
                )
            }
        }
    }

    @Test
    fun rightEntersShowingPageRestoreFromAnyDoor() {
        // Selected = page: Right's destination is the
        // route showing, never the focused door's page
        // (History focused while Search shows enters
        // Search; Downloads focused while Home shows
        // enters Home — the owner's mismatch photos).
        for (current in routes) {
            for (i in routes.indices) {
                assertEquals(
                    TvRailAction.EnterPage(
                        current, TvEnterIntent.RESTORE
                    ),
                    tvRailAction(
                        routes, current, i, TvRailKey.RIGHT
                    )
                )
            }
        }
    }

    @Test
    fun centreOnShowingDoorEntersHomeFreshOthersRestore() {
        // 1.22.36 owner rule: Centre on the showing Home
        // door stays (never arms hero Play under the next
        // OK); Centre on another showing door enters it
        // with RESTORE. Right still enters with RESTORE.
        for (i in routes.indices) {
            val expected = if (routes[i] == "home") {
                TvRailAction.Stay
            } else {
                TvRailAction.EnterPage(
                    routes[i], TvEnterIntent.RESTORE
                )
            }
            assertEquals(
                expected,
                tvRailAction(
                    routes, routes[i], i, TvRailKey.CENTRE
                )
            )
        }
    }

    @Test
    fun centreOnOtherDoorNavigatesHomeArmedFresh() {
        for (current in routes) {
            for (i in routes.indices) {
                if (routes[i] == current) continue
                assertEquals(
                    TvRailAction.Navigate(
                        routes[i],
                        // 1.22.36: Centre navigation never
                        // arms fresh-top (hero Play safety).
                        armFreshTop = false
                    ),
                    tvRailAction(
                        routes, current, i, TvRailKey.CENTRE
                    )
                )
            }
        }
    }

    @Test
    fun recoveryOnlyWhenFocusNowhereAndHostRegistered() {
        assertTrue(
            tvShouldRecoverFocus(
                isTabRoute = true, railFocused = false,
                pageFocused = false,
                hostRegisteredForRoute = true,
                claimInFlight = false
            )
        )
        // Focus somewhere: never steal.
        assertFalse(
            tvShouldRecoverFocus(true, true, false, true, false)
        )
        assertFalse(
            tvShouldRecoverFocus(true, false, true, true, false)
        )
        // Not a tab route (Details/player): no shell recovery.
        assertFalse(
            tvShouldRecoverFocus(false, false, false, true, false)
        )
        // No host to claim into yet: the registration
        // event re-runs the claim instead.
        assertFalse(
            tvShouldRecoverFocus(true, false, false, false, false)
        )
        // A claim already running IS the recovery.
        assertFalse(
            tvShouldRecoverFocus(true, false, false, true, true)
        )
    }

    @Test
    fun duplicateEnterOnlyWhileSameEntryStillClaiming() {
        // Same route+intent, undelivered, claiming: same entry.
        assertTrue(
            tvIsDuplicateEnter(
                entryToken = 3, entryRoute = "home",
                entryIntent = TvEnterIntent.FRESH_TOP,
                route = "home",
                intent = TvEnterIntent.FRESH_TOP,
                delivered = false, cancelledByUser = false,
                claimInFlight = true, tokenAgeMs = 5_000L
            )
        )
        // Minted a beat ago, claim not started: same entry.
        assertTrue(
            tvIsDuplicateEnter(
                3, "home", TvEnterIntent.RESTORE,
                "home", TvEnterIntent.RESTORE,
                delivered = false, cancelledByUser = false,
                claimInFlight = false, tokenAgeMs = 100L
            )
        )
        // Settled/timed out: always recoverable, mint afresh.
        assertFalse(
            tvIsDuplicateEnter(
                3, "home", TvEnterIntent.RESTORE,
                "home", TvEnterIntent.RESTORE,
                delivered = false, cancelledByUser = false,
                claimInFlight = false, tokenAgeMs = 5_000L
            )
        )
        // Delivered or viewer-cancelled: new entry.
        assertFalse(
            tvIsDuplicateEnter(
                3, "home", TvEnterIntent.RESTORE,
                "home", TvEnterIntent.RESTORE,
                delivered = true, cancelledByUser = false,
                claimInFlight = true, tokenAgeMs = 0L
            )
        )
        assertFalse(
            tvIsDuplicateEnter(
                3, "home", TvEnterIntent.RESTORE,
                "home", TvEnterIntent.RESTORE,
                delivered = false, cancelledByUser = true,
                claimInFlight = true, tokenAgeMs = 0L
            )
        )
        // Different route or intent: new entry.
        assertFalse(
            tvIsDuplicateEnter(
                3, "home", TvEnterIntent.RESTORE,
                "history", TvEnterIntent.RESTORE,
                delivered = false, cancelledByUser = false,
                claimInFlight = true, tokenAgeMs = 0L
            )
        )
        assertFalse(
            tvIsDuplicateEnter(
                3, "home", TvEnterIntent.RESTORE,
                "home", TvEnterIntent.FRESH_TOP,
                delivered = false, cancelledByUser = false,
                claimInFlight = true, tokenAgeMs = 0L
            )
        )
        // No token yet: new entry.
        assertFalse(
            tvIsDuplicateEnter(
                0, null, TvEnterIntent.RESTORE,
                "home", TvEnterIntent.RESTORE,
                delivered = false, cancelledByUser = false,
                claimInFlight = false, tokenAgeMs = 0L
            )
        )
    }

    @Test
    fun recoveryPreemptsSpentClaimButNotLiveClaim() {
        // Live claim in flight IS the recovery: stand down.
        assertFalse(
            tvShouldRecoverFocus(
                isTabRoute = true, railFocused = false,
                pageFocused = false,
                hostRegisteredForRoute = true,
                claimInFlight = true, claimSpent = false
            )
        )
        // Spent claim with focus still nowhere is the
        // stuck state: the press preempts it.
        assertTrue(
            tvShouldRecoverFocus(
                isTabRoute = true, railFocused = false,
                pageFocused = false,
                hostRegisteredForRoute = true,
                claimInFlight = true, claimSpent = true
            )
        )
        // Spent or not, focus somewhere / overlay route
        // (non-tab: details, player) never recovers.
        assertFalse(
            tvShouldRecoverFocus(true, true, false, true, true, true)
        )
        assertFalse(
            tvShouldRecoverFocus(true, false, true, true, true, true)
        )
        assertFalse(
            tvShouldRecoverFocus(false, false, false, true, true, true)
        )
    }

    @Test
    fun pageFocusObservedRailOutranksStaleHostBoolean() {
        // Genuine page focus, rail clear.
        assertTrue(tvPageFocusObserved(true, false, false))
        assertTrue(tvPageFocusObserved(false, true, false))
        // The Home trap: host Boolean stale-true while a
        // rail door observably holds focus — NOT in page,
        // so the entry claim must run, not settle.
        assertFalse(tvPageFocusObserved(true, true, true))
        assertFalse(tvPageFocusObserved(true, false, true))
        // Focus nowhere.
        assertFalse(tvPageFocusObserved(false, false, false))
    }

    @Test
    fun repressPreemptsOnlySpentUndeliveredClaim() {
        // Duplicate behind a spent claim, focus not in
        // page: the viewer's press is the recovery event.
        assertTrue(
            tvShouldPreemptEnterOnRepress(
                duplicateEnter = true, claimSpent = true,
                pageFocusObserved = false
            )
        )
        // Live claim: same entry, duplicate-suppressed.
        assertFalse(
            tvShouldPreemptEnterOnRepress(true, false, false)
        )
        // Already landed in the page: never preempt.
        assertFalse(
            tvShouldPreemptEnterOnRepress(true, true, true)
        )
        // Not a duplicate: ordinary mint path, no preempt
        // decision needed.
        assertFalse(
            tvShouldPreemptEnterOnRepress(false, true, false)
        )
    }

    @Test
    fun hostLastResortOnlyAfterNamedRungsExhausted() {
        fun decide(
            overlayOpen: Boolean = false,
            externalFocusHeld: Boolean = false,
            cancelledByUser: Boolean = false,
            restorePending: Boolean = false,
            namedRungAvailable: Boolean = false,
            allNamedRungsSpentOrAbsent: Boolean = true,
            graceExpired: Boolean = false
        ) = tvShouldClaimHostLastResort(
            overlayOpen, externalFocusHeld, cancelledByUser,
            restorePending, namedRungAvailable,
            allNamedRungsSpentOrAbsent, graceExpired
        )
        // Every named rung spent (Home's one hero gate):
        // host rung now, no grace wait.
        assertTrue(decide())
        // Named rung detached but grace still running:
        // a late-composing target gets its chance first.
        assertFalse(
            decide(
                allNamedRungsSpentOrAbsent = false,
                graceExpired = false
            )
        )
        // Grace expired with named rungs still detached:
        // host rung lands on what is composed.
        assertTrue(
            decide(
                allNamedRungsSpentOrAbsent = false,
                graceExpired = true
            )
        )
        // A named rung is available: it wins, always.
        assertFalse(decide(namedRungAvailable = true))
        // Never steal: overlay, deliberate outside
        // control, viewer rail cancel, deep-row restore
        // still in flight.
        assertFalse(decide(overlayOpen = true))
        assertFalse(decide(externalFocusHeld = true))
        assertFalse(decide(cancelledByUser = true))
        assertFalse(decide(restorePending = true))
    }
}
