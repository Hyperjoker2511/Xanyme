package com.xanyme.app

import com.xanyme.app.ui.tv.TvEnterIntent
import com.xanyme.app.ui.tv.TvRailAction
import com.xanyme.app.ui.tv.TvRailKey
import com.xanyme.app.ui.tv.tvIsDuplicateEnter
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
        for (i in routes.indices) {
            val expectedIntent = if (routes[i] == "home") {
                TvEnterIntent.FRESH_TOP
            } else {
                TvEnterIntent.RESTORE
            }
            assertEquals(
                TvRailAction.EnterPage(routes[i], expectedIntent),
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
                        armFreshTop = routes[i] == "home"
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
}
