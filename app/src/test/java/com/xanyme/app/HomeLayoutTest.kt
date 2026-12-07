package com.xanyme.app

import androidx.compose.ui.unit.dp
import com.xanyme.app.ui.screens.HomeLayout
import com.xanyme.app.ui.screens.PosterLimitedBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.14.0 — HomeLayout.compute at the 6 spec canvases equals the §1.6
 * proof table exactly (expected values recomputed from the pack's own
 * `layout.ts` in Node, 2026-12-07). Tolerance 0.05dp covers the
 * Double -> Dp (Float) conversion; the algorithm itself is Double.
 */
class HomeLayoutTest {

    private fun assertDp(expected: Double, actual: Float) {
        assertEquals(expected, actual.toDouble(), 0.05)
    }

    @Test fun `480p canvas matches proof table`() {
        val l = HomeLayout.compute(853.dp, 480.dp)
        assertDp(43.2, l.navH.value)
        assertDp(199.26, l.heroH.value)
        assertDp(237.54, l.rowBlock.value)
        assertDp(480.0, (l.navH.value + l.heroH.value + l.rowBlock.value))
        assertDp(115.2, l.posterW.value)
        assertDp(172.8, l.posterH.value)
        assertEquals(6, l.visibleFull)
        assertEquals(6.614, l.visibleExact, 0.001)
        assertEquals(1.0, l.heroFactor, 0.001)
        assertEquals(PosterLimitedBy.HEIGHT_CAP, l.posterLimitedBy)
        assertFalse(l.heroCompressed)
        assertDp(169.06, l.heroNeed.value)
        assertDp(545.92, l.heroCol.value)
    }

    @Test fun `540p canvas matches proof table - the owner box row`() {
        val l = HomeLayout.compute(960.dp, 540.dp)
        assertDp(48.6, l.navH.value)
        assertDp(224.64, l.heroH.value)
        assertDp(266.76, l.rowBlock.value)
        assertDp(540.0, (l.navH.value + l.heroH.value + l.rowBlock.value))
        assertDp(129.6, l.posterW.value)
        assertDp(194.4, l.posterH.value)
        assertEquals(6, l.visibleFull)
        assertEquals(6.6164, l.visibleExact, 0.001)
        assertEquals(1.0, l.heroFactor, 0.001)
        assertEquals(PosterLimitedBy.HEIGHT_CAP, l.posterLimitedBy)
        assertFalse(l.heroCompressed)
        assertDp(190.19, l.heroNeed.value)
        assertDp(614.4, l.heroCol.value)
        // Key tokens at 540p (spec §1.6).
        assertDp(29.7, l.t.heroTitleMax.value)
        assertDp(18.36, l.t.heroTitleMin.value)
        assertDp(31.32, l.t.heroBtnH.value)
        assertDp(14.04, l.t.rowTitleF.value)
        assertDp(10.26, l.t.capTitleF.value)
        assertDp(8.64, l.t.capSubF.value)
        assertDp(1.89, l.t.ring.value)
        assertDp(16.2, l.t.navWord.value)
        assertDp(25.92, l.t.navTabH.value)
        assertDp(43.2, l.t.side.value)
        assertDp(10.56, l.t.gap.value)
        // 16:9 percentages: nav 9.0%, hero 41.6%, row 1 49.4%.
        assertEquals(9.0, l.navH.value / 540.0 * 100.0, 0.05)
        assertEquals(41.6, l.heroH.value / 540.0 * 100.0, 0.05)
        assertEquals(49.4, l.rowBlock.value / 540.0 * 100.0, 0.05)
    }

    @Test fun `720p canvas matches proof table`() {
        val l = HomeLayout.compute(1280.dp, 720.dp)
        assertDp(64.8, l.navH.value)
        assertDp(299.52, l.heroH.value)
        assertDp(355.68, l.rowBlock.value)
        assertDp(720.0, (l.navH.value + l.heroH.value + l.rowBlock.value))
        assertDp(172.8, l.posterW.value)
        assertDp(259.2, l.posterH.value)
        assertEquals(6, l.visibleFull)
        assertEquals(PosterLimitedBy.HEIGHT_CAP, l.posterLimitedBy)
        assertDp(253.58, l.heroNeed.value)
        assertDp(819.2, l.heroCol.value)
    }

    @Test fun `1080p canvas matches proof table`() {
        val l = HomeLayout.compute(1920.dp, 1080.dp)
        assertDp(97.2, l.navH.value)
        assertDp(449.28, l.heroH.value)
        assertDp(533.52, l.rowBlock.value)
        assertDp(1080.0, (l.navH.value + l.heroH.value + l.rowBlock.value))
        assertDp(259.2, l.posterW.value)
        assertDp(388.8, l.posterH.value)
        assertEquals(6, l.visibleFull)
        assertEquals(PosterLimitedBy.HEIGHT_CAP, l.posterLimitedBy)
        assertDp(380.38, l.heroNeed.value)
        assertDp(1228.8, l.heroCol.value)
    }

    @Test fun `4-3 canvas is width limited and gives extra height to hero`() {
        val l = HomeLayout.compute(1024.dp, 768.dp)
        assertDp(69.12, l.navH.value)
        assertDp(380.93, l.heroH.value)
        assertDp(317.95, l.rowBlock.value)
        assertDp(768.0, (l.navH.value + l.heroH.value + l.rowBlock.value))
        assertDp(143.36, l.posterW.value)
        assertDp(215.04, l.posterH.value)
        assertEquals(6, l.visibleFull)
        assertEquals(6.3974, l.visibleExact, 0.001)
        assertEquals(PosterLimitedBy.WIDTH, l.posterLimitedBy)
        assertDp(270.49, l.heroNeed.value)
        assertDp(655.36, l.heroCol.value)
    }

    @Test fun `21-9 canvas shows more height-capped posters`() {
        val l = HomeLayout.compute(1680.dp, 720.dp)
        assertDp(64.8, l.navH.value)
        assertDp(299.52, l.heroH.value)
        assertDp(355.68, l.rowBlock.value)
        assertDp(172.8, l.posterW.value)
        assertDp(259.2, l.posterH.value)
        assertEquals(8, l.visibleFull)
        assertEquals(8.4843, l.visibleExact, 0.001)
        assertEquals(PosterLimitedBy.HEIGHT_CAP, l.posterLimitedBy)
        assertDp(1075.2, l.heroCol.value)
    }

    @Test fun `short canvas compresses hero before posters shrink`() {
        // 640x360: hero factor drops to 0.86, posters stay at the
        // height cap — the hero absorbs the shortage first.
        val l = HomeLayout.compute(640.dp, 360.dp)
        assertEquals(0.86, l.heroFactor, 0.001)
        assertTrue(l.heroCompressed)
        assertEquals(PosterLimitedBy.HEIGHT_CAP, l.posterLimitedBy)
        assertDp(40.0, l.navH.value) // min clamp: 9% of 360 = 32.4
        assertDp(134.56, l.heroH.value)
        assertDp(185.44, l.rowBlock.value)
        assertDp(86.4, l.posterW.value)
        assertDp(129.6, l.posterH.value)
        assertDp(133.86, l.heroNeed.value)
        // Compressed start size: 5.5% x 360 x 0.86 = 17.03.
        assertDp(17.03, l.t.heroTitleMax.value)
        // Non-hero tokens are NOT compressed: navTabH stays at its
        // min clamp 22 (4.8% of 360 = 17.28 -> 22).
        assertDp(22.0, l.t.navTabH.value)
    }

    @Test fun `extremely short canvas shrinks posters only at hero floor`() {
        // 960x200: even f = 0.78 cannot fit the hero, so posters
        // shrink to the hero floor (40dp minimum).
        val l = HomeLayout.compute(960.dp, 200.dp)
        assertEquals(0.78, l.heroFactor, 0.001)
        assertTrue(l.heroCompressed)
        assertEquals(PosterLimitedBy.HERO_FLOOR, l.posterLimitedBy)
        assertDp(40.0, l.posterH.value)
        assertDp(26.67, l.posterW.value)
        assertDp(64.8, l.heroH.value)
        assertDp(95.2, l.rowBlock.value)
        assertDp(131.6, l.heroNeed.value)
        assertDp(200.0, (l.navH.value + l.heroH.value + l.rowBlock.value))
    }

    @Test fun `clamps hold at extremes`() {
        // Tiny canvas: mins everywhere, hero floor, poster floor.
        val tiny = HomeLayout.compute(320.dp, 180.dp)
        assertDp(40.0, tiny.navH.value)
        assertDp(24.0, tiny.t.side.value)
        assertDp(8.0, tiny.t.gap.value)
        assertDp(280.0, tiny.heroCol.value) // heroCol min clamp
        assertDp(40.0, tiny.posterH.value)
        assertEquals(PosterLimitedBy.HERO_FLOOR, tiny.posterLimitedBy)
        assertDp(180.0, (tiny.navH.value + tiny.heroH.value + tiny.rowBlock.value))
        // Huge canvas: maxes everywhere.
        val huge = HomeLayout.compute(2560.dp, 1440.dp)
        assertDp(112.0, huge.navH.value) // max clamp: 9% of 1440 = 129.6
        assertDp(96.0, huge.t.side.value)
        assertDp(24.0, huge.t.gap.value)
        assertDp(1400.0, huge.heroCol.value) // max clamp
        assertDp(5.0, huge.t.ring.value) // max clamp: 0.35% of 1440 = 5.04
        assertDp(40.0, huge.t.navWord.value) // max clamp: 3% of 1440 = 43.2
        assertEquals(1.0, huge.heroFactor, 0.001)
        assertFalse(huge.heroCompressed)
        assertDp(1440.0, (huge.navH.value + huge.heroH.value + huge.rowBlock.value))
    }

    @Test fun `poster aspect is always 2 to 3`() {
        for ((w, h) in listOf(853 to 480, 960 to 540, 1280 to 720, 1920 to 1080, 1024 to 768, 1680 to 720, 640 to 360, 960 to 200)) {
            val l = HomeLayout.compute(w.dp, h.dp)
            assertEquals(2.0 / 3.0, (l.posterW.value / l.posterH.value).toDouble(), 0.001)
        }
    }
}
