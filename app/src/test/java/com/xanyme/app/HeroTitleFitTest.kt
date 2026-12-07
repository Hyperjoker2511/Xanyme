package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.ui.screens.HomeLayout
import com.xanyme.app.ui.screens.fitHeroTitleSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 1.14.0 — Title fit (§3.4) with the REAL font metrics: the 3
 * worst-case titles (spec §3.4 — the longest real titles in the
 * pack catalogue + the pack's synthetic worst case) fit in ≤ 2
 * lines at all 6 canvases, never below 0.7 × the floor; a short
 * title stays at start size on 1 line. The pack's Spec §08
 * states the longest real title fits on 2 lines at all six
 * canvases above the comfortable floor — this test re-proves
 * it with the live font metrics instead of trusting it.
 *
 * The longest title in the actually-loaded live lists is a
 * BOX-proof item (§12 checklist), not a JVM item — the live
 * lists are not available here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class HeroTitleFitTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val worstCaseTitles = listOf(
        // The longest real title in the pack catalogue (88 chars).
        "I Was Reincarnated as the 7th Prince so I Can Take My Time Perfecting My Magical Ability",
        // The second-longest real title (81 chars).
        "Banished from the Hero's Party, I Decided to Live a Quiet Life in the Countryside",
        // The pack's synthetic worst case (129 chars).
        "The Extremely Long Adventures of a Reincarnated Salaryman Who Was Banished from the Hero's Party and Became a Slime Lord Overseas"
    )

    private val canvases = listOf(
        "480p" to (853.dp to 480.dp),
        "540p" to (960.dp to 540.dp),
        "720p" to (1280.dp to 720.dp),
        "1080p" to (1920.dp to 1080.dp),
        "1440p" to (2560.dp to 1440.dp),
        "4K" to (3840.dp to 2160.dp)
    )

    @Test fun `worst-case titles fit in two lines at every canvas, never below the floor`() {
        val results = mutableListOf<Triple<String, String, Float>>()
        composeRule.setContent {
            val measurer = rememberTextMeasurer()
            val density = LocalDensity.current
            for ((canvasName, wh) in canvases) {
                val l = HomeLayout.compute(wh.first, wh.second)
                val heroColPx = with(density) { l.heroCol.roundToPx() }
                for (title in worstCaseTitles) {
                    val fitted = fitHeroTitleSize(
                        text = title,
                        heroColPx = heroColPx,
                        startSize = l.t.heroTitleMax.value.sp,
                        floorSize = l.t.heroTitleMin.value.sp,
                        measurer = measurer
                    )
                    results += Triple(canvasName, title, fitted.value)
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(
            "one result per canvas per title",
            canvases.size * worstCaseTitles.size, results.size
        )
        for ((canvasName, wh) in canvases) {
            val l = HomeLayout.compute(wh.first, wh.second)
            val floor = l.t.heroTitleMin.value * 0.7f
            val start = l.t.heroTitleMax.value
            for (title in worstCaseTitles) {
                val fitted = results.first { it.first == canvasName && it.second == title }.third
                assertTrue(
                    "$canvasName: '${title.take(30)}…' fitted $fitted never below 0.7×floor $floor",
                    fitted >= floor - 0.01f
                )
                assertTrue(
                    "$canvasName: '${title.take(30)}…' fitted $fitted never above start $start",
                    fitted <= start + 0.01f
                )
            }
        }
        // The fitted size really fits: re-measure each result at
        // its fitted size and demand ≤ 2 lines.
        composeRule.setContent {
            val measurer = rememberTextMeasurer()
            val density = LocalDensity.current
            for ((canvasName, wh) in canvases) {
                val l = HomeLayout.compute(wh.first, wh.second)
                val heroColPx = with(density) { l.heroCol.roundToPx() }
                val usable = (heroColPx * 0.97f).toInt().coerceAtLeast(1)
                for (title in worstCaseTitles) {
                    val fitted = results.first { it.first == canvasName && it.second == title }.third
                    val measured = measurer.measure(
                        text = title,
                        style = TextStyle(
                            fontSize = fitted.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = (fitted * 1.1f).sp
                        ),
                        constraints = Constraints(maxWidth = usable),
                        maxLines = 2
                    )
                    assertTrue(
                        "$canvasName: '${title.take(30)}…' at ${fitted}sp exceeds 2 lines",
                        measured.lineCount <= 2 && !measured.hasVisualOverflow
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test fun `short title stays at start size on one line`() {
        val shortTitle = "One Piece"
        val fittedSizes = mutableListOf<Float>()
        composeRule.setContent {
            val measurer = rememberTextMeasurer()
            val density = LocalDensity.current
            for ((_, wh) in canvases) {
                val l = HomeLayout.compute(wh.first, wh.second)
                val heroColPx = with(density) { l.heroCol.roundToPx() }
                fittedSizes += fitHeroTitleSize(
                    text = shortTitle,
                    heroColPx = heroColPx,
                    startSize = l.t.heroTitleMax.value.sp,
                    floorSize = l.t.heroTitleMin.value.sp,
                    measurer = measurer
                ).value
            }
            // And it really is one line at start size.
            for ((_, wh) in canvases) {
                val l = HomeLayout.compute(wh.first, wh.second)
                val heroColPx = with(density) { l.heroCol.roundToPx() }
                val measured = measurer.measure(
                    text = shortTitle,
                    style = TextStyle(
                        fontSize = l.t.heroTitleMax.value.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = (l.t.heroTitleMax.value * 1.1f).sp
                    ),
                    constraints = Constraints(maxWidth = (heroColPx * 0.97f).toInt()),
                    maxLines = 1
                )
                assertTrue("short title exceeds 1 line at ${wh.first}x${wh.second}", measured.lineCount <= 1 && !measured.hasVisualOverflow)
            }
        }
        composeRule.waitForIdle()
        assertEquals("one fitted size per canvas", canvases.size, fittedSizes.size)
        for ((index, wh) in canvases.withIndex()) {
            val l = HomeLayout.compute(wh.second.first, wh.second.second)
            assertEquals(
                "short title steps down at ${wh.first}",
                l.t.heroTitleMax.value, fittedSizes[index], 0.01f
            )
        }
    }
}
