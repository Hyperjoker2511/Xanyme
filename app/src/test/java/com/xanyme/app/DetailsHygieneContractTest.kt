package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.xanyme.app.ui.screens.DetailsTabButton
import com.xanyme.app.ui.screens.episodesStatText
import com.xanyme.app.ui.theme.XanymeTheme
import org.junit.Assert.assertEquals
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
