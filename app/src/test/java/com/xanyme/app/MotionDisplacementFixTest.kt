package com.xanyme.app

import com.xanyme.app.ui.theme.MotionMode
import com.xanyme.app.ui.theme.MotionPolicy
import com.xanyme.app.ui.theme.MotionSeen
import com.xanyme.app.ui.theme.TabTransitionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Displacement fix after the 1.22.73 video: Home row
 * titles overlapped on first sideways scroll and tabs
 * overlapped inside the incoming page. Root cause was
 * unequal downward offsets inside dense lists (async
 * own-spring stagger for scroll-composed cards, header
 * over static rows, Settings double-rise, Library
 * grid). Law now: ONE uniform whole-page rise, inner
 * elements rest relative to the page, stagger only
 * for first-visible cards composing during the switch.
 */
class MotionDisplacementFixTest {

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        return File(root, path).readText()
    }

    private fun eligible(
        mode: MotionMode = MotionMode.On,
        index: Int = 0,
        isTv: Boolean = false,
        weak: Boolean = false,
        kind: TabTransitionKind? = TabTransitionKind.Curtain,
        elapsedMs: Long? = 0L,
        allowStagger: Boolean = true,
        claimed: Boolean = true
    ): Boolean = MotionPolicy.staggerEligible(
        mode, index, isTv, weak, kind,
        elapsedMs, allowStagger, claimed
    )

    @Test
    fun staggerOnlyVisibleAtSwitch() {
        // Visible at the switch: eligible.
        assertTrue(eligible(elapsedMs = 0L))
        assertTrue(
            eligible(elapsedMs = MotionPolicy.ENTRANCE_WINDOW_MS)
        )
        // Composed later by scroll/recycle/async: rest.
        assertFalse(
            eligible(
                elapsedMs = MotionPolicy.ENTRANCE_WINDOW_MS + 1
            )
        )
        assertFalse(eligible(elapsedMs = 5_000L))
        assertFalse(eligible(elapsedMs = null))
        // Past the visible cap (~3 phone): rest.
        assertTrue(eligible(index = 2))
        assertFalse(eligible(index = 3))
        assertFalse(eligible(index = 7))
        // TV cap 4, weak halved in every branch.
        assertTrue(eligible(index = 3, isTv = true))
        assertFalse(eligible(index = 4, isTv = true))
        assertFalse(eligible(index = 2, weak = true))
        assertFalse(eligible(index = 2, isTv = true, weak = true))
        // Modes distinct: Reduced/Off never stagger.
        assertFalse(eligible(mode = MotionMode.Reduced))
        assertFalse(eligible(mode = MotionMode.Off))
        assertFalse(eligible(kind = TabTransitionKind.Veil))
        assertFalse(eligible(kind = TabTransitionKind.Instant))
        assertFalse(eligible(kind = null))
        // Base/reversing side and already-claimed rest.
        assertFalse(eligible(allowStagger = false))
        assertFalse(eligible(claimed = false))
    }

    @Test
    fun cardRiseFitsInsideListGaps() {
        assertTrue(MotionPolicy.RISE_CARD_DP <= 6f)
        for (index in 0..6) {
            for (step in 0..10) {
                val rise = MotionPolicy.staggerRiseDp(
                    step / 10f, index, false
                )
                assertTrue(rise in 0f..6f)
            }
        }
    }

    @Test
    fun uniformPageRiseByMode() {
        // On: full uniform rise; Reduced: tiny; Off: 0.
        assertEquals(
            MotionPolicy.RISE_PAGE_DP,
            MotionPolicy.pageRiseDp(
                0f, TabTransitionKind.Curtain
            ),
            0.001f
        )
        assertEquals(
            MotionPolicy.RISE_REDUCED_DP,
            MotionPolicy.pageRiseDp(
                0f, TabTransitionKind.Veil
            ),
            0.001f
        )
        assertEquals(
            0f,
            MotionPolicy.pageRiseDp(
                0f, TabTransitionKind.Instant
            ),
            0.001f
        )
        // Rest is exactly 0 in every kind.
        for (kind in TabTransitionKind.entries) {
            assertEquals(
                0f,
                MotionPolicy.pageRiseDp(1f, kind),
                0.001f
            )
        }
    }

    @Test
    fun motionSeenEvictsOldestNeverClearAll() {
        MotionSeen.clearForTest()
        try {
            assertTrue(MotionSeen.claim("gen1:a"))
            assertFalse(MotionSeen.claim("gen1:a"))
            // Same key, next generation: claimable again
            // (visible cards stagger on the next switch).
            assertTrue(MotionSeen.claim("gen2:a"))
            repeat(MotionSeen.MAX_KEYS) { i ->
                MotionSeen.claim("fill:$i")
            }
            // Full, but only the oldest were evicted:
            // recent keys stay claimed (no mass replay).
            assertEquals(MotionSeen.MAX_KEYS, MotionSeen.size)
            assertFalse(
                MotionSeen.claim(
                    "fill:${MotionSeen.MAX_KEYS - 1}"
                )
            )
            assertTrue(MotionSeen.claim("gen1:a"))
            assertEquals(MotionSeen.MAX_KEYS, MotionSeen.size)
        } finally {
            MotionSeen.clearForTest()
        }
    }

    @Test
    fun wiringNoAsyncSpringNoUnequalOffsets() {
        val motion = src("ui/theme/Motion.kt")
        // The async-arrival own spring is gone for good.
        assertFalse(motion.contains("asyncArrival"))
        assertFalse(motion.contains("700L"))
        val stagger = motion.substringAfter(
            "fun Modifier.motionStagger"
        ).substringBefore("/** Skeleton shimmer")
        assertFalse(stagger.contains("animateTo"))
        assertFalse(stagger.contains("Animatable"))
        // Claim happens in the one eligibility path,
        // generation-scoped, before the rest return.
        assertTrue(stagger.contains("MotionSeen.claim"))
        assertTrue(stagger.contains("staggerEligible"))
        // Single elements rest; only whole blocks rise.
        val incoming = motion.substringAfter(
            "fun Modifier.motionIncoming"
        ).substringBefore("val LocalTabStageInteractive")
        assertTrue(incoming.contains("wholeBlock"))
        assertTrue(incoming.contains("if (blocked || !wholeBlock)"))

        val stage = src("ui/components/TabStage.kt")
        // Clock remembered by transition, uniform page
        // rise inside the clipped opaque slot, entrance
        // reset on retarget branches.
        assertTrue(stage.contains("remember(state.transitionId)"))
        assertTrue(stage.contains("MotionPolicy.pageRiseDp"))
        assertTrue(stage.contains("clipToBounds"))
        assertTrue(
            stage.contains(
                "state.entrance =\n                            Animatable(state.progress.value)"
            ) || stage.contains("Animatable(state.progress.value)")
        )
        // No snap-to-rest after a reverse.
        assertFalse(stage.contains("state.entrance.snapTo(1f)"))

        // Settings containers are the whole blocks; the
        // header inside them adds no second offset.
        val settings = src("ui/screens/SettingsScreen.kt")
        assertTrue(settings.contains("wholeBlock = true"))
        val settingsTv = src("ui/screens/SettingsTv.kt")
        assertTrue(settingsTv.contains("wholeBlock = true"))
    }
}
