package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.xanyme.app.ui.screens.SourceDetailsHeader
import com.xanyme.app.ui.screens.SourceEpisodeRow
import com.xanyme.app.ui.theme.XanymeTheme
import eu.kanade.tachiyomi.animesource.model.SEpisode
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SourceDetails focus-escape + screen-waste contracts
 * (investigation 2026-12-02, owner's box report on 1.4.0:
 * "Tap down it goes first to play — tap up it goes direct to
 * library — can't scroll up — so much screen wasting").
 *
 * What the trace convicted, and where each half is proven:
 *
 *  - ENTRY → PLAY: Play is the page's first focusable (the old
 *    360dp banner + synopsis items held none) and carried an
 *    unconditional tvInitialFocus. Kept, but LATCHED: the claim
 *    now lives in the screen body (a remembered flag + an
 *    effect keyed on the play target), outside the LazyColumn,
 *    so an actions item leaving and re-entering composition
 *    while the viewer scrolls can never re-fire it and
 *    teleport focus back to Play mid-travel — the pre-fix
 *    teleport. That wiring is proven by construction and by
 *    the code read in the investigation report; focus
 *    DELIVERY is measurably dead under Robolectric (the
 *    1.1.5/1.1.6 measurements), so D-pad travel itself —
 *    rows walking up in order, the page scrolling with them,
 *    exit to the TopBar only from Play — remains box-proof,
 *    stated plainly.
 *
 *  - THE LAYOUT: the header and the episode row are composed
 *    HERE in their production shapes (the DetailsHygiene
 *    pattern): the header shows poster block + title + source
 *    line + genre, and the row is a real Details-shaped row —
 *    thumbnail slot always present, "E# - Title", a click
 *    action — not the pre-fix bare text bar. The before/after
 *    screen arithmetic (header ~640dp → ~185dp of content
 *    above the actions; zero episodes at rest → the first row
 *    plus most of the second) is in the investigation report.
 *
 * 1.6.0 addition: the episode row gained a VISIBLE watched
 * toggle as a second SIBLING focus stop (mark watched was
 * previously reachable only through the Menu/long-press
 * dialog). The row tests below pin the new structure: exactly
 * two click-action stops per row, the toggle's label
 * reflecting the same watched state as the ✓ marker, the
 * toggle firing its callback (which the screen wires to the
 * same markEpisode the dialog uses), and the content stop
 * still playing.
 *
 * This file was prepared WITHOUT a build (investigation
 * rules: no build, no push); its first run is the next
 * patch's CI.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class SourceDetailsFocusContractTest {
    // Hero-subset order flake (1.22.68): these screens'
    // entrance/focus springs can keep Compose non-idle
    // for the full 60s under Robolectric depending on
    // which classes ran before; reduced motion snaps
    // TvMotion specs so waitForIdle measures layout,
    // not animation. Restored after each test.
    @Before
    fun reduceMotion() {
        com.xanyme.app.ui.tv.TvMotion.systemReduced = true
    }

    @After
    fun restoreMotion() {
        com.xanyme.app.ui.tv.TvMotion.systemReduced = false
    }


    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun episode(number: Float, name: String, preview: String? = null): SEpisode =
        SEpisode.create().apply {
            episode_number = number
            this.name = name
            preview_url = preview
        }

    @Test
    fun header_posterBlockTitleSourceAndGenrePresent() {
        composeRule.setContent {
            XanymeTheme {
                SourceDetailsHeader(
                    title = "Death Note",
                    sourceName = "AniDB",
                    genre = "Drama, Psychological, Sci-Fi",
                    description = "The death gods' world is a humdrum, " +
                        "unchanging gambling den. The ingenious " +
                        "17-year-old student Light Yagami stumbles " +
                        "upon the Death Note.",
                    detailsNote = null,
                    posterUrl = null,
                    isTv = true,
                    sidePad = 64.dp
                )
            }
        }
        composeRule.onNodeWithText("Death Note").assertIsDisplayed()
        composeRule.onNodeWithText("From AniDB").assertIsDisplayed()
        composeRule.onNodeWithText("Drama, Psychological, Sci-Fi").assertIsDisplayed()
    }

    @Test
    fun episodeRow_isARealRow_titleSlotAndClickAction() {
        composeRule.setContent {
            XanymeTheme {
                Column {
                    SourceEpisodeRow(
                        ep = episode(5f, "The Death Note"),
                        isTv = true,
                        sidePad = 64.dp,
                        watchedEp = 0,
                        isNext = false,
                        onPlay = {},
                        onActions = {},
                        onToggleWatched = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText("E5 - The Death Note").assertIsDisplayed()
        // No preview_url: the slot falls back to its EP block —
        // the slot itself never disappears.
        composeRule.onNodeWithText("EP 5").assertIsDisplayed()
        // 1.6.0 restructure re-pin: pre-1.6.0 this asserted only
        // that SOME click action existed (the row was one stop).
        // The row is now TWO SIBLING stops — the content stop
        // and the visible watched toggle — so the census is
        // exactly 2 click-action nodes: the content clickable
        // and the toggle button. A third would mean a focusable
        // crept back inside another (the focus trap); fewer
        // would mean the toggle or the play door vanished.
        composeRule.onNodeWithContentDescription("Mark watched")
            .assertIsDisplayed().assertHasClickAction()
        assertTrue(
            composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        )
        org.junit.Assert.assertEquals(
            2,
            composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size
        )
    }

    @Test
    fun episodeRow_watchedToggle_reflectsStateAndFires() {
        var toggles = 0
        composeRule.setContent {
            XanymeTheme {
                Column {
                    // Episode 3 with watchedEp 5: watched — its
                    // toggle must offer the unwatched action.
                    SourceEpisodeRow(
                        ep = episode(3f, "Episode 3"),
                        isTv = true,
                        sidePad = 64.dp,
                        watchedEp = 5,
                        isNext = false,
                        onPlay = {},
                        onActions = {},
                        onToggleWatched = { toggles++ }
                    )
                }
            }
        }
        composeRule.onNodeWithContentDescription("Mark unwatched")
            .assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithContentDescription("Mark watched").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Mark unwatched").performClick()
        composeRule.waitForIdle()
        org.junit.Assert.assertEquals(1, toggles)
    }

    @Test
    fun episodeRow_contentStop_stillPlays() {
        var plays = 0
        composeRule.setContent {
            XanymeTheme {
                Column {
                    SourceEpisodeRow(
                        ep = episode(5f, "The Death Note"),
                        isTv = true,
                        sidePad = 64.dp,
                        watchedEp = 0,
                        isNext = false,
                        onPlay = { plays++ },
                        onActions = {},
                        onToggleWatched = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText("E5 - The Death Note").performClick()
        composeRule.waitForIdle()
        org.junit.Assert.assertEquals(1, plays)
    }

    // ---- Range chunking + bottom rail (1.8.0) ----
    //
    // SourceDetails gained the Details page's chunking: blocks
    // of 50, EpisodeRangeRail at the top of the episodes block
    // AND mirrored at the bottom, one shared range state. This
    // harness reproduces the production item order (episodes
    // header, top rail, the active chunk's rows, bottom rail)
    // over 100 source episodes, scrolls to the bottom rail, and
    // selects the next range FROM THE BOTTOM: the state must
    // switch and the new chunk's rows must be served. The full
    // screen's focus latch is untouched by the chunking — Play
    // lives in the actions item, composed on every chunk, and
    // the auto chunk holds playTarget by construction (see the
    // screen's own comment); D-pad travel itself remains
    // box-proof, as everywhere in this file.

    @Test
    fun rangedList_bottomRailExistsAfterLastRow_andSelectsNextRange() {
        val episodes = (1..100).map { episode(it.toFloat(), "Story $it") }
        val chunks = episodes.chunked(50)
        val ranges = chunks.map {
            it.first().episode_number.toInt() to it.last().episode_number.toInt()
        }
        val activeState = androidx.compose.runtime.mutableStateOf(0)
        composeRule.setContent {
            XanymeTheme {
                // Body-level read, as in production: a range
                // switch recomposes the screen around epRangeIdx.
                val active = activeState.value
                LazyColumn(
                    modifier = Modifier.testTag("src_ep_list")
                ) {
                    item {
                        EpisodeRangeRailForTest(
                            ranges = ranges,
                            activeState = activeState
                        )
                    }
                    items(chunks[active]) { ep ->
                        SourceEpisodeRow(
                            ep = ep,
                            isTv = true,
                            sidePad = 64.dp,
                            watchedEp = 0,
                            isNext = false,
                            onPlay = {},
                            onActions = {},
                            onToggleWatched = {}
                        )
                    }
                    item {
                        EpisodeRangeRailForTest(
                            ranges = ranges,
                            activeState = activeState
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        // Item indices: 0 top rail, 1..50 rows, 51 bottom rail.
        // Sequential mirror assertion (see the Details twin): a
        // lazy column never composes both rails at once — one
        // "51 – 100" entry at the top (the top rail's), one at
        // the bottom (the bottom rail's), and the bottom one
        // selects. (Asserting 2 simultaneous nodes was convicted
        // by CI: expected 2 but was 1.)
        org.junit.Assert.assertEquals(
            1,
            composeRule.onAllNodesWithText("51 – 100").fetchSemanticsNodes().size
        )
        composeRule.onNodeWithTag("src_ep_list").performScrollToIndex(51)
        composeRule.waitForIdle()
        org.junit.Assert.assertEquals(
            1,
            composeRule.onAllNodesWithText("51 – 100").fetchSemanticsNodes().size
        )
        composeRule.onAllNodesWithText("51 – 100")[0].performClick()
        composeRule.waitForIdle()
        org.junit.Assert.assertEquals(
            "bottom-rail selection did not switch the range",
            1, activeState.value
        )
        composeRule.onNodeWithTag("src_ep_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("E51 - Story 51", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @androidx.compose.runtime.Composable
    private fun EpisodeRangeRailForTest(
        ranges: List<Pair<Int, Int>>,
        activeState: androidx.compose.runtime.MutableState<Int>
    ) {
        com.xanyme.app.ui.screens.EpisodeRangeRail(
            ranges = ranges,
            activeIndex = activeState.value,
            isTv = true,
            onSelect = { activeState.value = it }
        )
    }

    @Test
    fun episodeRow_nextAndWatchedMarkers() {
        composeRule.setContent {
            XanymeTheme {
                Column {
                    SourceEpisodeRow(
                        ep = episode(6f, "Episode 6"),
                        isTv = true,
                        sidePad = 64.dp,
                        watchedEp = 5,
                        isNext = true,
                        onPlay = {},
                        onActions = {},
                        onToggleWatched = {}
                    )
                    SourceEpisodeRow(
                        ep = episode(3f, "Episode 3"),
                        isTv = true,
                        sidePad = 64.dp,
                        watchedEp = 5,
                        isNext = false,
                        onPlay = {},
                        onActions = {},
                        onToggleWatched = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText("Next").assertIsDisplayed()
        composeRule.onNodeWithText("✓").assertIsDisplayed()
    }
}
