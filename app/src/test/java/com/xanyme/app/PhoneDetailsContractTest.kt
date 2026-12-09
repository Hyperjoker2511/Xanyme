package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.xanyme.app.data.Media
import com.xanyme.app.data.NextAiringEpisode
import com.xanyme.app.ui.screens.PhoneEpisodesEmptyState
import com.xanyme.app.ui.screens.PhoneStatsStrip
import com.xanyme.app.ui.screens.SourceMatch
import com.xanyme.app.ui.theme.XanymeTheme
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import okhttp3.Request
import okhttp3.Response
import androidx.test.core.app.ApplicationProvider
import eu.kanade.tachiyomi.network.NetworkHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phone Details contracts (1.11.0): the compact stats strip and
 * the Episodes empty state, composed directly at phone width.
 *
 *  - The strip must stay at most 72dp tall and must show the
 *    Episodes value "9 so far" as ONE node with that exact text
 *    (the pre-fix TV-shaped card wrapped it mid-phrase — "9 so /
 *    far" — on the owner's phone).
 *  - The phone empty state carries its own source picker (the
 *    phone layout has no source strip above the episodes): the
 *    heading, an Auto row and one row per source that has the
 *    anime are displayed, the TV wording about a strip above is
 *    absent from the semantics tree, and clicking a row reports
 *    exactly the pick the Sources tab would write ("auto", or
 *    the source's id as a string).
 *
 * TV paths are untouched by the 1.11.0 change and are not
 * composed here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-xhdpi")
class PhoneDetailsContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        // AnimeHttpSource's constructor touches NetworkHelper
        // (the SourceDetailsContractTest precedent).
        NetworkHelper.init(ApplicationProvider.getApplicationContext())
    }

    /** A source instance for [SourceMatch.Has] fixtures; the
     *  empty state never calls it. */
    private class FakePhoneSource : AnimeHttpSource() {
        override val name: String = "ProofSource"
        override val lang: String = "en"
        override val supportsLatest: Boolean = true
        override val baseUrl: String = "https://example.com"
        override fun popularAnimeRequest(page: Int): Request = error("not used")
        override fun popularAnimeParse(response: Response): AnimesPage = error("not used")
        override fun searchAnimeRequest(page: Int, query: String, filters: AnimeFilterList): Request =
            error("not used")
        override fun searchAnimeParse(response: Response): AnimesPage = error("not used")
        override fun latestUpdatesRequest(page: Int): Request = error("not used")
        override fun latestUpdatesParse(response: Response): AnimesPage = error("not used")
        override fun animeDetailsParse(response: Response): SAnime = error("not used")
        override fun episodeListParse(response: Response): List<SEpisode> = error("not used")
        override fun seasonListParse(response: Response): List<SAnime> = error("not used")
        override fun hosterListParse(response: Response): List<Hoster> = error("not used")
    }

    private fun hasMatch(): SourceMatch.Has {
        val source = FakePhoneSource()
        return SourceMatch.Has(
            source = source,
            anime = SAnime.create().apply {
                title = "Proof Show"
                url = "/anime/proof-show"
            },
            episodes = emptyList()
        )
    }

    // ---- Stats strip ----

    @Test
    fun phoneStatsStrip_heightAtMost72dp_episodesValueOnOneLine() {
        val media = Media(
            status = "RELEASING",
            format = "TV",
            season = "FALL",
            seasonYear = 2026,
            episodes = null,
            nextAiringEpisode = NextAiringEpisode(episode = 10)
        )
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                PhoneStatsStrip(media)
            }
        }
        val node = composeRule.onNodeWithTag("detailsStatsStrip").fetchSemanticsNode()
        val heightDp = node.boundsInRoot.height / composeRule.density.density
        assertTrue(
            "phone stats strip must be at most 72dp tall — was ${heightDp}dp",
            heightDp <= 72f
        )
        // "9 so far" (next episode 10, total unknown) is ONE
        // displayed node carrying the exact text — no mid-phrase
        // wrap, no split nodes.
        val matches = composeRule.onAllNodesWithText("9 so far").fetchSemanticsNodes()
        assertEquals(1, matches.size)
        composeRule.onNodeWithText("9 so far").assertIsDisplayed()
        composeRule.onNodeWithText("Releasing").assertIsDisplayed()
        composeRule.onNodeWithText("Fall 2026").assertIsDisplayed()
    }

    // ---- Episodes empty state ----

    @Test
    fun phoneEpisodesEmptyState_showsPicker_noStripWording_clicksReportPicks() {
        val match = hasMatch()
        val picks = mutableListOf<String>()
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                PhoneEpisodesEmptyState(
                    displayMatches = listOf(match),
                    autoResolvedMatch = match,
                    pickChoice = null,
                    onPick = { picks += it },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        composeRule.onNodeWithText("No source picked yet").assertIsDisplayed()
        composeRule.onNodeWithText("Auto").assertIsDisplayed()
        composeRule.onNodeWithText("ProofSource").assertIsDisplayed()
        // The TV wording must not reach the phone composition.
        assertTrue(
            "the phone empty state must not mention a strip above",
            composeRule.onAllNodesWithText("strip above", substring = true)
                .fetchSemanticsNodes().isEmpty()
        )
        // Two tappable rows, in order: Auto first, then the source.
        val clickables = composeRule.onAllNodes(hasClickAction())
        assertEquals(2, clickables.fetchSemanticsNodes().size)
        clickables[0].performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("auto"), picks)
        clickables[1].performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("auto", match.source.id.toString()), picks)
    }

    @Test
    fun phoneEpisodesEmptyState_noMatches_showsHeadingAndTabBodyOnly() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                PhoneEpisodesEmptyState(
                    displayMatches = emptyList(),
                    autoResolvedMatch = null,
                    pickChoice = null,
                    onPick = {},
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        // 1.17.1 (Defect 6): with NO installed source
        // carrying the anime, the empty state says exactly
        // that — the episode list itself is never gated
        // behind a pick any more; this state remains only
        // for the no-source-has-it case.
        composeRule.onNodeWithText("No installed source has this anime").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Every installed source was checked and none has this anime. Its episodes will appear here once a source that has it is installed — sources live in the Sources tab."
        ).assertIsDisplayed()
        assertTrue(
            "with no source that has this anime there must be no tappable pick rows",
            composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            "the phone empty state must not mention a strip above",
            composeRule.onAllNodesWithText("strip above", substring = true)
                .fetchSemanticsNodes().isEmpty()
        )
    }
}
