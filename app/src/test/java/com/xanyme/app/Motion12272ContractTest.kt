package com.xanyme.app

import com.xanyme.app.ui.theme.AppearanceStore
import com.xanyme.app.ui.theme.CurtainRetarget
import com.xanyme.app.ui.theme.MotionMode
import com.xanyme.app.ui.theme.MotionPolicy
import com.xanyme.app.ui.theme.TabTransitionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * 1.22.72 motion architecture (owner 1.22.71 video:
 * overlap / black flash / not smooth, Auto/On/Reduced/
 * Off felt no different). Six tabs out of NavHost into a
 * two-slot TabStage: Full directional opaque curtain
 * ~270 ms, Reduced stationary opaque veil + atomic swap
 * ~140 ms, Off/TV-Auto instant cut; drills stay in
 * NavHost on the same feels, player always instant. No
 * whole-page fade anywhere. Pure policy driven directly;
 * Compose wiring source-traced. Phone+TV proof owed.
 */
class Motion12272ContractTest {

    private fun mainRoot(): File {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        return roots.firstOrNull { it.exists() } ?: roots[0]
    }

    private fun src(path: String): String =
        File(mainRoot(), path).readText()

    @Test
    fun tabPlanMatrix() {
        // Full curtain only in On (phone Auto strong = On).
        assertEquals(
            TabTransitionKind.Curtain,
            MotionPolicy.tabPlan(
                MotionMode.On, AppearanceStore.ANIMATIONS_ON, false
            )
        )
        assertEquals(
            TabTransitionKind.Curtain,
            MotionPolicy.tabPlan(
                MotionMode.On, AppearanceStore.ANIMATIONS_AUTO, false
            )
        )
        // 1.22.73: TV Auto is smooth too — strong TV
        // (On) curtains, weak box (Reduced) veils.
        assertEquals(
            TabTransitionKind.Curtain,
            MotionPolicy.tabPlan(
                MotionMode.On, AppearanceStore.ANIMATIONS_ON, true
            )
        )
        assertEquals(
            TabTransitionKind.Curtain,
            MotionPolicy.tabPlan(
                MotionMode.On, AppearanceStore.ANIMATIONS_AUTO, true
            )
        )
        assertEquals(
            TabTransitionKind.Veil,
            MotionPolicy.tabPlan(
                MotionMode.Reduced, AppearanceStore.ANIMATIONS_AUTO, true
            )
        )
        // Reduced = veil both faces; Off = instant.
        assertEquals(
            TabTransitionKind.Veil,
            MotionPolicy.tabPlan(
                MotionMode.Reduced,
                AppearanceStore.ANIMATIONS_REDUCED, false
            )
        )
        assertEquals(
            TabTransitionKind.Veil,
            MotionPolicy.tabPlan(
                MotionMode.Reduced,
                AppearanceStore.ANIMATIONS_REDUCED, true
            )
        )
        assertEquals(
            TabTransitionKind.Instant,
            MotionPolicy.tabPlan(
                MotionMode.Off, AppearanceStore.ANIMATIONS_OFF, false
            )
        )
        // Distinct clocks, inside the 350 ms cap.
        assertEquals(320, MotionPolicy.CURTAIN_MS)
        assertEquals(160, MotionPolicy.VEIL_MS)
        assertEquals(
            320,
            MotionPolicy.planDurationMs(TabTransitionKind.Curtain)
        )
        assertEquals(
            160,
            MotionPolicy.planDurationMs(TabTransitionKind.Veil)
        )
        assertEquals(
            0,
            MotionPolicy.planDurationMs(TabTransitionKind.Instant)
        )
    }

    @Test
    fun drillPlanPlayerAlwaysInstant() {
        assertEquals(
            TabTransitionKind.Instant,
            MotionPolicy.drillPlan(
                MotionMode.On, AppearanceStore.ANIMATIONS_ON,
                isTv = false, isPlayer = true
            )
        )
        assertEquals(
            TabTransitionKind.Curtain,
            MotionPolicy.drillPlan(
                MotionMode.On, AppearanceStore.ANIMATIONS_ON,
                isTv = false, isPlayer = false
            )
        )
        assertEquals(
            TabTransitionKind.Veil,
            MotionPolicy.drillPlan(
                MotionMode.Reduced,
                AppearanceStore.ANIMATIONS_REDUCED,
                isTv = false, isPlayer = false
            )
        )
    }

    @Test
    fun curtainRetargetNeverSnaps() {
        assertEquals(
            CurtainRetarget.AlreadyTarget,
            MotionPolicy.curtainRetarget("home", null, "home", 0f)
        )
        assertEquals(
            CurtainRetarget.AlreadyTarget,
            MotionPolicy.curtainRetarget(
                "home", "library", "library", 0.4f
            )
        )
        // Tap back to the base: reverse the same progress.
        assertEquals(
            CurtainRetarget.ReverseToBase,
            MotionPolicy.curtainRetarget(
                "home", "library", "home", 0.4f
            )
        )
        // Third tab early: swap under the existing clip.
        assertEquals(
            CurtainRetarget.SwapIncomingUnderClip,
            MotionPolicy.curtainRetarget(
                "home", "library", "history", 0.5f
            )
        )
        // Third tab late: still swap under the clip —
        // promoting reset progress and teleported the edge.
        assertEquals(
            CurtainRetarget.SwapIncomingUnderClip,
            MotionPolicy.curtainRetarget(
                "home", "library", "history", 0.51f
            )
        )
        // Re-tap incoming during a reverse resumes it.
        assertEquals(
            CurtainRetarget.ResumeIncoming,
            MotionPolicy.curtainRetarget(
                "home", "library", "library", 0.3f,
                currentTarget = "home", reversing = true
            )
        )
        assertEquals(
            CurtainRetarget.SwapIncomingUnderClip,
            MotionPolicy.curtainRetarget("home", null, "library", 0f)
        )
    }

    @Test
    fun curtainClipIsDirectionalAndOpaque() {
        // Moving right: revealed from the right edge.
        assertEquals(
            1000f to 1000f,
            MotionPolicy.curtainClip(0f, 1, 1000f)
        )
        assertEquals(
            500f to 1000f,
            MotionPolicy.curtainClip(0.5f, 1, 1000f)
        )
        assertEquals(
            0f to 1000f,
            MotionPolicy.curtainClip(1f, 1, 1000f)
        )
        // Moving left mirrors it.
        assertEquals(
            0f to 500f,
            MotionPolicy.curtainClip(0.5f, -1, 1000f)
        )
        // Progress is clamped, never overshoots the page.
        assertEquals(
            0f to 1000f,
            MotionPolicy.curtainClip(1.4f, 1, 1000f)
        )
    }

    @Test
    fun pillWeightsConservedAndLabelGated() {
        val from = listOf(1f, 0f, 0f, 0f, 0f, 0f)
        for (progress in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            val shares = MotionPolicy.pillShares(from, 3, progress)
            assertTrue(abs(shares.sum() - 1f) < 0.0001f)
            val weights = MotionPolicy.pillWeights(shares)
            assertTrue(abs(weights.sum() - 7.3f) < 0.0001f)
        }
        // Interruption: retarget from mid-flight shares,
        // conservation still holds at every step.
        val mid = MotionPolicy.pillShares(from, 3, 0.4f)
        for (progress in listOf(0f, 0.5f, 1f)) {
            val shares = MotionPolicy.pillShares(mid, 5, progress)
            assertTrue(abs(shares.sum() - 1f) < 0.0001f)
            assertTrue(
                abs(MotionPolicy.pillWeights(shares).sum() - 7.3f) <
                    0.0001f
            )
        }
        // Label only once the cell is wide enough.
        assertEquals(0f, MotionPolicy.pillLabelAlpha(0.5f), 0.0001f)
        assertEquals(0f, MotionPolicy.pillLabelAlpha(0.82f), 0.0001f)
        assertEquals(1f, MotionPolicy.pillLabelAlpha(1f), 0.0001f)
    }

    @Test
    fun weakHardCapsBindEvenManualOn() {
        assertTrue(MotionPolicy.hardCapsApply(weakDevice = true))
        assertFalse(MotionPolicy.hardCapsApply(weakDevice = false))
        val motion = src("ui/theme/Motion.kt")
        // Loops/travel/spring travel stay weak-capped.
        assertTrue(motion.contains("mode == MotionMode.On && !DeviceTier.weak"))
    }

    @Test
    fun tabsOutOfNavHostDrillsStay() {
        val main = src("MainActivity.kt")
        assertTrue(main.contains("startDestination = \"tabs\""))
        assertTrue(main.contains("TabStage("))
        assertTrue(main.contains("order = TAB_ROUTES"))
        // No tab destination remains in NavHost.
        for (route in listOf(
            "home", "library", "history",
            "downloads", "installed", "settings"
        )) {
            assertFalse(
                route,
                main.contains(
                    "composable(\n                    \"$route\","
                )
            )
        }
        // Drills stay, player cuts instantly.
        assertTrue(main.contains("\"details/{id}\""))
        assertTrue(main.contains("\"search\""))
        assertTrue(main.contains("\"sources?highlight="))
        assertTrue(main.contains("playerEnterSpec"))
        // No whole-page fade wrapper on the root.
        assertFalse(main.contains(".motionIncoming("))
        assertTrue(main.contains("DrillTransitionGate("))
        // Pill rides the plan clock, not per-cell springs.
        assertTrue(main.contains("MotionPolicy.pillShares("))
        assertTrue(main.contains("MotionPolicy.planDurationMs(tabKind)"))
        assertFalse(main.contains("XMotion.springNav()"))
    }

    @Test
    fun stageBlocksOutgoingAndHoldsSaveableState() {
        val stage = src("ui/components/TabStage.kt")
        assertTrue(stage.contains("rememberSaveableStateHolder()"))
        // Keyed slots in one parent: base + incoming share
        // the one provider call, so settle moves the keyed
        // group instead of remounting the incoming page.
        assertTrue(
            stage.contains(
                "val slotRoutes = listOfNotNull(state.base, state.incoming)"
            )
        )
        assertTrue(stage.contains("holder.SaveableStateProvider(route)"))
        assertTrue(stage.contains("clearAndSetSemantics"))
        // Focus entry refused while blocked (the
        // focusProperties Cancel road, plus clearFocus
        // for focus already inside the leaving page).
        assertTrue(stage.contains("FocusRequester.Cancel"))
        assertTrue(stage.contains("PointerEventPass.Initial"))
        assertTrue(stage.contains("LocalTabStageInteractive provides !blocked"))
        assertTrue(stage.contains("BackHandler(enabled = state.transitioning)"))
        // No pager, no page fade in the stage.
        assertFalse(stage.contains("HorizontalPager"))
        assertFalse(stage.contains("fadeIn"))
        // Settled route publishes after the switch (TV
        // focus timing), veil swap is atomic under cover.
        assertTrue(stage.contains("onSettledRoute(state.settled)"))
        assertTrue(stage.contains("state.veilPending?.let { state.base = it }"))
    }

    @Test
    fun sheetsOpaqueAndModeObedient() {
        val motion = src("ui/theme/Motion.kt")
        val sheet = motion.substringAfter("fun sheetEnter")
            .substringBefore("fun overlayEnter")
        assertFalse(sheet.contains("fadeIn"))
        assertFalse(sheet.contains("fadeOut"))
        assertTrue(sheet.contains("TabTransitionKind.Instant"))
        assertTrue(sheet.contains("MotionPolicy.VEIL_MS"))
        // Bottom sheet: opaque travel, alpha stays 1.
        assertTrue(motion.contains("Alpha stays 1 always"))
    }

    @Test
    fun tvSynopsisDialogReachable() {
        val details = src("ui/screens/DetailsScreen.kt")
        assertTrue(details.contains("dialogOpen"))
        // Reserved TV More slot shows only on real
        // overflow; tapping it opens the TV dialog.
        assertTrue(details.contains("if (overflowing) {"))
        assertTrue(details.contains(".clickable { dialogOpen = true }"))
        assertTrue(details.contains("if (isTv && dialogOpen)"))
        assertTrue(details.contains("MotionDialogWindow()"))
    }
}
