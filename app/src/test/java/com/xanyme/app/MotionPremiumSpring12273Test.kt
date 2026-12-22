package com.xanyme.app

import com.xanyme.app.ui.theme.AppearanceStore
import com.xanyme.app.ui.theme.MotionMode
import com.xanyme.app.ui.theme.MotionPolicy
import com.xanyme.app.ui.theme.TabTransitionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1.22.73 Premium Spring (owner: 1.22.72 smooth but no
 * animations; TV nav stuck/ghost/zoom; smooth TV too).
 * Inner life inside the opaque page on ONE entrance
 * clock, transform only, alpha never drops. TV Auto
 * smooth: weak box veil, strong TV curtain, Off instant,
 * manual choice wins. Player always instant.
 */
class MotionPremiumSpring12273Test {

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        return File(root, path).readText()
    }

    @Test
    fun tvAutoSmoothManualWinsOffInstant() {
        assertEquals(
            TabTransitionKind.Veil,
            MotionPolicy.tabPlan(
                MotionMode.Reduced,
                AppearanceStore.ANIMATIONS_AUTO, true
            )
        )
        assertEquals(
            TabTransitionKind.Curtain,
            MotionPolicy.tabPlan(
                MotionMode.On,
                AppearanceStore.ANIMATIONS_AUTO, true
            )
        )
        assertEquals(
            TabTransitionKind.Curtain,
            MotionPolicy.tabPlan(
                MotionMode.On,
                AppearanceStore.ANIMATIONS_ON, true
            )
        )
        assertEquals(
            TabTransitionKind.Instant,
            MotionPolicy.tabPlan(
                MotionMode.Off,
                AppearanceStore.ANIMATIONS_OFF, true
            )
        )
        assertEquals(
            TabTransitionKind.Instant,
            MotionPolicy.drillPlan(
                MotionMode.On, AppearanceStore.ANIMATIONS_ON,
                isTv = true, isPlayer = true
            )
        )
    }

    @Test
    fun staggerOnOneClockEndsTogether() {
        // Rest: no offset anywhere (scroll-back no replay).
        for (i in 0..10) {
            assertEquals(
                0f,
                MotionPolicy.staggerRiseDp(1f, i, false),
                0.001f
            )
        }
        // Start: first card full rise, later cards wait.
        assertTrue(
            MotionPolicy.staggerRiseDp(0f, 0, false) > 17f
        )
        assertEquals(
            18f,
            MotionPolicy.staggerRiseDp(0f, 7, false),
            0.001f
        )
        // Past cap: never moves.
        assertEquals(
            0f,
            MotionPolicy.staggerRiseDp(0f, 8, false),
            0.001f
        )
        // Weak cap halved: index 4 rests on weak phone.
        assertEquals(
            0f,
            MotionPolicy.staggerRiseDp(
                0f, 4, false, weak = true
            ),
            0.001f
        )
        // Monotonic settle, never negative/overshoot.
        var prev = Float.MAX_VALUE
        for (step in 0..10) {
            val rise = MotionPolicy.staggerRiseDp(
                step / 10f, 2, false
            )
            assertTrue(rise in 0f..18f)
            assertTrue(rise <= prev + 0.001f)
            prev = rise
        }
    }

    @Test
    fun innerRiseByKind() {
        assertEquals(
            26f,
            MotionPolicy.innerRiseDp(
                0f, TabTransitionKind.Curtain, hero = true
            ),
            0.001f
        )
        assertEquals(
            8f,
            MotionPolicy.innerRiseDp(
                0f, TabTransitionKind.Veil, hero = true
            ),
            0.001f
        )
        assertEquals(
            0f,
            MotionPolicy.innerRiseDp(
                0f, TabTransitionKind.Instant, hero = true
            ),
            0.001f
        )
        assertEquals(
            0f,
            MotionPolicy.innerRiseDp(
                1f, TabTransitionKind.Curtain, hero = true
            ),
            0.001f
        )
    }

    @Test
    fun wiringTracedOneClockNoAlpha() {
        val stage = src("ui/components/TabStage.kt")
        assertTrue(stage.contains("LocalEntranceClock provides"))
        assertTrue(stage.contains("REST_CLOCK"))
        assertTrue(stage.contains("B Depth Push"))
        val motion = src("ui/theme/Motion.kt")
        assertTrue(motion.contains("class EntranceClock"))
        // Inner modifiers never touch alpha.
        val incoming = motion.substringAfter(
            "fun Modifier.motionIncoming").substringBefore("val LocalTabStageInteractive")
        assertTrue(!incoming.contains("alpha ="))
        val stagger = motion.substringAfter(
            "fun Modifier.motionStagger").substringBefore("/** Skeleton shimmer")
        assertTrue(!stagger.contains("alpha ="))
        // Player panels never move.
        assertTrue(incoming.contains("contains(\"player\")"))
    }

    @Test
    fun `tv audit fixes wired - rail truth claim pause no zoom`() {
        val motion = src("ui/theme/Motion.kt")
        // Rise only: no nested inner scale (zoom class).
        assertFalse(motion.contains("0.985f + 0.015f"))
        assertFalse(motion.contains("0.98f + 0.02f"))
        val rail = src("ui/tv/TvRail.kt")
        assertTrue(rail.contains("suppressNextArrival"))
        assertTrue(rail.contains("frozen = glassFrozen"))
        val host = src("ui/tv/TvFocusHost.kt")
        assertTrue(host.contains("pendingSuppressRoute"))
        assertTrue(host.contains("stageInteractive"))
        val main = src("MainActivity.kt")
        assertTrue(main.contains("TV_TAB_ORDER"))
        assertTrue(main.contains("selectedTab != settledTab"))
    }
}
