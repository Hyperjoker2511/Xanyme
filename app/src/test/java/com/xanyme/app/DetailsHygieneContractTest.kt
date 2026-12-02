package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.xanyme.app.data.AnchoredEpisode
import com.xanyme.app.ui.screens.DetailsEpisodeRow
import com.xanyme.app.ui.screens.DetailsTabButton
import com.xanyme.app.ui.screens.episodesStatText
import com.xanyme.app.ui.theme.XanymeTheme
import eu.kanade.tachiyomi.animesource.model.SEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Investigation #3 contracts (Details tabs + stats), proven at
 * the level this harness can prove them. Focus DELIVERY is
 * measurably dead under Robolectric (semantics RequestFocus
 * leaves zero nodes focused — the 1.1.5/1.1.6 measurements
 * recorded in HeroBackdropProofTest), so:
 *
 *  - the tab bar is proven on its semantics STRUCTURE (every
 *    segment present, displayed, carrying a click action) and
 *    on the modifier-chain order read from the shipped code
 *    (tvFocus before clickable — the TvChip pairing; the shipped
 *    inversion is what killed the focus visual). The
 *    switch-on-focus wiring itself rides the same
 *    onFocusChanged mechanism every working TV control in the
 *    app uses; actual D-pad landing + switching remains
 *    box-proof, stated plainly in the investigation report.
 *  - episodesStatText is a pure function and is proven exactly.
 *
 * This file was prepared WITHOUT a build (investigation rules:
 * no build, no push); its first run is the next patch's CI.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class DetailsHygieneContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // ---- Tab bar structure ----

    @Test
    fun tabBar_everySegmentPresentAndActionable() {
        composeRule.setContent {
            XanymeTheme {
                Row(modifier = Modifier.fillMaxWidth()) {
                    DetailsTabButton(
                        label = "Overview", selected = false, isTv = true,
                        modifier = Modifier.weight(1f), onClick = {}
                    )
                    DetailsTabButton(
                        label = "Episodes", selected = true, isTv = true,
                        modifier = Modifier.weight(1f), onClick = {}
                    )
                    DetailsTabButton(
                        label = "Sources", selected = false, isTv = true,
                        modifier = Modifier.weight(1f), onClick = {}
                    )
                    DetailsTabButton(
                        label = "Related", selected = false, isTv = true,
                        modifier = Modifier.weight(1f), onClick = {}
                    )
                }
            }
        }
        for (label in listOf("Overview", "Episodes", "Sources", "Related")) {
            composeRule.onNodeWithText(label).assertIsDisplayed().assertHasClickAction()
        }
    }

    // ---- Episode row watched toggle (1.6.0 restructure) ----
    //
    // Pre-1.6.0 the Details episode row was ONE clickable stop
    // and mark watched/unwatched lived only behind its
    // Menu/long-press dialog. The row is now two SIBLING stops
    // (content + visible toggle), mirroring SourceDetails.
    // These tests pin: the toggle's presence and label
    // reflecting the same watched state as the thumbnail ✓
    // marker, exactly two click-action stops (no nested
    // focusable), the toggle firing onToggleWatched with the
    // episode number (the screen wires it to the same
    // markEpisode the dialog uses), and the content stop
    // still playing.

    private fun anchored(n: Int): AnchoredEpisode = AnchoredEpisode(
        number = n,
        anilistTitle = "Title $n",
        thumbnail = null,
        sourceEpisode = SEpisode.create().apply {
            episode_number = n.toFloat()
            name = "Episode $n"
            url = "/episode/$n"
        },
        isExtra = false
    )

    @Test
    fun episodeRow_watchedToggle_twoSiblingStops_toggleFiresAndContentPlays() {
        var toggledEp = -1
        var playedEp = -1
        composeRule.setContent {
            XanymeTheme {
                Column {
                    DetailsEpisodeRow(
                        aep = anchored(3),
                        isTv = true,
                        watchedEp = 5,
                        prog = null,
                        showDurationMins = null,
                        sourceName = "ProofSource",
                        isJumpTarget = false,
                        onJumpTargetReady = {},
                        onPlay = { playedEp = it },
                        onActions = {},
                        onToggleWatched = { toggledEp = it }
                    )
                }
            }
        }
        // Episode 3 is watched (watchedEp 5): the toggle offers
        // the unwatched action, and only that label exists.
        composeRule.onNodeWithText("Mark unwatched")
            .assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithText("Mark watched").assertDoesNotExist()
        assertEquals(
            2,
            composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size
        )
        composeRule.onNodeWithText("Mark unwatched").performClick()
        composeRule.waitForIdle()
        assertEquals(3, toggledEp)
        composeRule.onNodeWithText("E3 - Title 3", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertEquals(3, playedEp)
    }

    @Test
    fun episodeRow_unwatchedToggle_offersMarkWatched() {
        composeRule.setContent {
            XanymeTheme {
                Column {
                    DetailsEpisodeRow(
                        aep = anchored(7),
                        isTv = true,
                        watchedEp = 5,
                        prog = null,
                        showDurationMins = null,
                        sourceName = "ProofSource",
                        isJumpTarget = false,
                        onJumpTargetReady = {},
                        onPlay = {},
                        onActions = {},
                        onToggleWatched = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText("Mark watched")
            .assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithText("Mark unwatched").assertDoesNotExist()
        assertTrue(
            composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        )
    }

    // ---- Episodes stat (Black Clover Season 2 case) ----

    @Test
    fun episodesStat_totalKnown_wins() {
        assertEquals("170", episodesStatText(total = 170, nextAiringEpisode = null))
        assertEquals("12", episodesStatText(total = 12, nextAiringEpisode = 13))
    }

    @Test
    fun episodesStat_releasing_totalUnknown_usesAiringSchedule() {
        // The owner's case: total null, Episode 10 next — 9 aired.
        assertEquals("9 so far", episodesStatText(total = null, nextAiringEpisode = 10))
        assertEquals("1 so far", episodesStatText(total = null, nextAiringEpisode = 2))
    }

    @Test
    fun episodesStat_nothingAiredOrUnknown_staysDash() {
        assertEquals("—", episodesStatText(total = null, nextAiringEpisode = 1))
        assertEquals("—", episodesStatText(total = null, nextAiringEpisode = null))
    }
}
