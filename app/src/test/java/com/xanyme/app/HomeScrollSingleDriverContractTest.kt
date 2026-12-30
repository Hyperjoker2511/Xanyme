package com.xanyme.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Copy-stable TV Home scroll (v1.23.0 behaviour): the
 * column spec reproduces the platform pivot below the
 * hero, the nested rows re-provide the platform spec,
 * and each row's onFocused centring scrolls through
 * motionScrollToItem with the rowFocusScrollOffset end
 * clamp. The 1.23.14 single-driver experiment (no-scroll
 * row spec, live-offset delta centring, 150 ms tween,
 * minimal column distance) is removed — these pins keep
 * it out. Hero rotation still waits out a held scroll.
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
    fun rowsReprovidePlatformSpecAndCentreOnFocus() {
        val src = home()
        // Platform spec captured before the column
        // override, re-provided to both rows (Continue
        // Watching + poster rows) exactly as stable.
        assertTrue(
            src.contains(
                "val platformBringIntoViewSpec = " +
                    "LocalBringIntoViewSpec.current"
            )
        )
        assertEquals(
            2,
            src.split(
                "LocalBringIntoViewSpec provides " +
                    "platformBringIntoViewSpec"
            ).size - 1
        )
        // Both rows centre the focused card through
        // motionScrollToItem + rowFocusScrollOffset.
        assertEquals(
            2,
            src.split("rowState.motionScrollToItem(").size - 1
        )
        assertTrue(src.contains("rowFocusScrollOffset("))
        // The single-driver experiment stays out.
        assertFalse(src.contains("HomeRowBringIntoViewSpec"))
        assertFalse(src.contains("centreFocusedRowItem"))
        assertFalse(src.contains("rowCentreDeltaPx"))
    }

    @Test
    fun columnUsesStablePivotSpec() {
        val src = home()
        // Below-hero focus: platform pivot arithmetic,
        // interface-default animation — no minimal
        // distance, no scrollAnimationSpec override,
        // no short tween.
        assertTrue(
            src.contains(
                "return pivotScrollDistance(" +
                    "offset, size, containerSize)"
            )
        )
        assertFalse(src.contains("minimalScrollDistance"))
        assertFalse(src.contains("override val scrollAnimationSpec"))
        assertFalse(src.contains("HOME_FOCUS_SCROLL_MS"))
        assertFalse(src.contains("animateScrollBy("))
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
