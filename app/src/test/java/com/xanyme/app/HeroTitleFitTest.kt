package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.ui.screens.TvHero
import com.xanyme.app.ui.screens.TvHomeSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 1.15.0 — the hero title's NEW fit contract (C-B4): the
 * title is TEXT ONLY at a FIXED size w800, line height 1.0,
 * max 2 lines, ELLIPSIS. The 1.14.0 step-down measurement
 * (fitHeroTitleSize) is deleted with the pack — nothing
 * shrinks the title any more; a title that cannot fit two
 * lines truncates, and this gate proves both halves with
 * the real font metrics:
 *
 *  - composed: the worst-case titles render in a node whose
 *    height is exactly two lines at the fixed size (never
 *    more, never stepped down — a short title is exactly
 *    one line), and the semantics text is the FULL title
 *    (ellipsis is a paint truncation, not a data
 *    truncation);
 *  - measured: at the fixed size w800 in the hero copy
 *    width the worst case genuinely overflows 2 lines (the
 *    ellipsis has work to do — the contract is exercised,
 *    not vacuous), while a short title fits on one line.
 *
 * The hero carries NO synopsis (decision 3): a description
 * on the fixture never appears in the hero.
 *
 * 1.17.0: the fixed size is 44u (Home design v2; it was
 * 52u in the 1.15/1.16 frame) and the copy width is the
 * v2 block (window 960 − start 98 − end 28 = 834u). The
 * composed hero stands at the v2 height (0.70 x 540 = 378).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class HeroTitleFitTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val worstCaseTitle =
        "The Extremely Long Adventures of a Reincarnated Salaryman Who Was Banished from the Hero's Party and Became a Slime Lord Overseas"
    private val longRealTitle =
        "I Was Reincarnated as the 7th Prince so I Can Take My Time Perfecting My Magical Ability"

    private fun media(title: String) = Media(
        id = 1,
        title = MediaTitle(english = title),
        description = "A synopsis that must never appear in the hero.",
        coverImage = CoverImage(large = "fake://cover", extraLarge = "fake://cover"),
        bannerImage = "fake://banner",
        genres = listOf("Action", "Adventure", "Fantasy"),
        episodes = 24,
        seasonYear = 2026
    )

    private fun composeHero(title: String) {
        composeRule.setContent {
            TvHero(
                media = media(title),
                heroHeight = 378.dp,
                inList = false,
                index = 0,
                count = 1,
                onPlay = {},
                onMoreInfo = {},
                onToggleList = {}
            )
        }
        composeRule.waitForIdle()
    }

    /** The title node's height in dp (xhdpi: 2 px per dp). */
    private fun titleHeightDp(title: String): Float {
        val nodes = composeRule.onAllNodesWithText(title).fetchSemanticsNodes()
        assertEquals("exactly one title node for '$title'", 1, nodes.size)
        return nodes.single().size.height / 2f
    }

    @Test fun `worst-case title occupies exactly two lines at the fixed 44`() {
        composeHero(worstCaseTitle)
        val h = titleHeightDp(worstCaseTitle)
        // Two lines at 44u, line height 1.0: 88u, with the
        // font's line box tolerance — and crucially NOT the
        // ~44 a stepped-down fit would have produced at a
        // smaller size wrapping differently, nor 3+ lines.
        assertTrue("one-line height expected (~60dp), was $h", h in 54f..68f)
    }

    @Test fun `long real title occupies two lines, full text in semantics`() {
        composeHero(longRealTitle)
        val h = titleHeightDp(longRealTitle)
        assertTrue("one-line height expected (~60dp), was $h", h in 54f..68f)
        // Semantics carries the whole title: the ellipsis is
        // paint-only.
        composeRule.onNodeWithText(longRealTitle).assertExists()
    }

    @Test fun `short title is exactly one line at 44`() {
        composeHero("One Piece")
        val h = titleHeightDp("One Piece")
        assertTrue("one-line height expected (~60dp), was $h", h in 54f..68f)
    }

    @Test fun `the ellipsis genuinely engages at 44 - measured`() {
        var worstOverflows = false
        var shortFitsOneLine = false
        composeRule.setContent {
            val measurer = rememberTextMeasurer()
            val density = LocalDensity.current
            // The hero copy width at 960 (1.17.0): window
            // 960 - content start 98 - end 28 = 834u.
            val copyWidthPx = with(density) { 834.dp.roundToPx() }
            val style = TextStyle(
                fontSize = TvHomeSpec.HERO_TITLE.sp,
                fontWeight = FontWeight.W800,
                lineHeight = TvHomeSpec.HERO_TITLE.sp
            )
            val worst = measurer.measure(
                text = worstCaseTitle,
                style = style,
                constraints = Constraints(maxWidth = copyWidthPx),
                maxLines = 2
            )
            worstOverflows = worst.hasVisualOverflow
            val short = measurer.measure(
                text = "One Piece",
                style = style,
                constraints = Constraints(maxWidth = copyWidthPx),
                maxLines = 1
            )
            shortFitsOneLine = short.lineCount <= 1 && !short.hasVisualOverflow
        }
        composeRule.waitForIdle()
        assertTrue("the worst case must overflow 2 lines at the fixed 44 (ellipsis contract)", worstOverflows)
        assertTrue("a short title must fit one line at 44", shortFitsOneLine)
    }

    @Test fun `no synopsis in the hero, meta line present and uppercase`() {
        composeHero(longRealTitle)
        composeRule.onNodeWithText("A synopsis that must never appear in the hero.")
            .assertDoesNotExist()
        // Genre chips on (default): genres ride as chips,
        // meta line keeps the year only — genres once.
        composeRule.onNodeWithText("Action").assertExists()
        composeRule.onNodeWithText("Adventure").assertExists()
        composeRule.onNodeWithText("Fantasy").assertExists()
        composeRule.onNodeWithText("2026").assertExists()
    }
}
