package com.xanyme.app

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.23.14 TV Home scroll fix: one scroll driver per axis.
 *
 * The rows used to re-provide the platform bring-into-view
 * pivot while their onFocused centring animated the same
 * LazyRow — two animators cancelling each other at every
 * D-pad repeat, which read as static/jerky scrolling.
 * These pins keep the pivot out of the rows, keep the
 * short ease-out tween on both axes, and keep hero
 * rotation out of a held scroll. Layout, resting places
 * and focus order are unchanged (rowCentreDeltaPx's
 * arithmetic is pinned pure in HomeLayoutTest).
 */
class HomeScrollSingleDriverContractTest {
    private fun home(): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        return File(root, "ui/screens/HomeScreen.kt").readText()
    }

    @Test
    fun rowsHaveOneHorizontalDriver() {
        val src = home()
        // The platform pivot is never re-provided to a row.
        assertFalse(src.contains("platformBringIntoViewSpec"))
        // Both rows (Continue Watching + poster rows) get
        // the no-scroll spec; centring drives the row.
        assertTrue(
            src.split("HomeRowBringIntoViewSpec").size >= 4
        )
        assertTrue(
            src.contains(
                "private object HomeRowBringIntoViewSpec"
            )
        )
        // Both rows centre through the tween helper.
        assertTrue(
            src.split("centreFocusedRowItem(").size >= 4
        )
    }

    @Test
    fun focusScrollUsesShortEaseOutTween() {
        val src = home()
        // Column bring-into-view overrides the default
        // spring with the short tween (snap when reduced).
        assertTrue(src.contains("override val scrollAnimationSpec"))
        assertTrue(
            src.contains(
                "tween(HOME_FOCUS_SCROLL_MS, easing = TvEaseOutCubic)"
            )
        )
        // Row centring animates by the live-offset delta
        // on the same tween, not the spring scroll-to-item
        // (that road remains only for an uncomposed card).
        assertTrue(src.contains("animateScrollBy("))
    }

    @Test
    fun heroRotationWaitsOutHeldScroll() {
        val src = home()
        // Focus gains stamp a plain time (no recomposition)
        // and rotation waits for a quiet gap, bounded.
        assertTrue(src.contains("lastFocusGainAtMs"))
        assertTrue(src.contains("navWaitMs < 12_000L"))
    }
}
