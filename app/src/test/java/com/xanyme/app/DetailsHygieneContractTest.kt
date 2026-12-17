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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.xanyme.app.data.AnchoredEpisode
import com.xanyme.app.data.DownloadItem
import com.xanyme.app.data.DownloadState
import com.xanyme.app.data.NextAiringEpisode
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.ui.screens.DetailsEpisodeRow
import com.xanyme.app.ui.screens.DetailsTabButton
import com.xanyme.app.ui.screens.SourceMatch
import com.xanyme.app.ui.screens.TvDetailsEpRow
import com.xanyme.app.ui.screens.autoFailoverNote
import com.xanyme.app.ui.screens.autoSkippedNames
import com.xanyme.app.ui.screens.detailsPlayLabel
import com.xanyme.app.ui.screens.episodesStatText
import com.xanyme.app.ui.screens.rangeTickState
import com.xanyme.app.ui.screens.selectableEpisodeNumbers
import com.xanyme.app.ui.screens.toggledRangeSelection
import com.xanyme.app.ui.screens.tvCountdownText
import com.xanyme.app.ui.theme.XanymeTheme
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.network.NetworkHelper
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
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
    //
    // 1.17.0 label change: the toggle's TV face is the
    // commissioned design's pill — watched reads "Watched"
    // (was "Mark unwatched"), unwatched still reads
    // "Mark watched". The behaviour pins below are unchanged;
    // only the watched label follows the new design. The
    // phone face (isTv = false) keeps its shipped labels.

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
        // Episode 3 is watched (watchedEp 5): the toggle shows
        // the watched state (1.17.0 pill label "Watched"), and
        // only that label exists.
        composeRule.onNodeWithContentDescription("Mark unwatched")
            .assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithContentDescription("Mark watched").assertDoesNotExist()
        assertEquals(
            2,
            composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size
        )
        composeRule.onNodeWithContentDescription("Mark unwatched").performClick()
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
        composeRule.onNodeWithContentDescription("Mark watched")
            .assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithContentDescription("Mark unwatched").assertDoesNotExist()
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

    // ---- 1.17.0: the commissioned TV Details' pure logic ----
    //
    // The single-scroll rebuild's derivations, extracted pure
    // in the screen file so they are proven exactly here: the
    // resume-aware Play label, Auto's failover note, the
    // countdown line, and the download select mode's
    // selectable/toggle arithmetic.

    @Before
    fun initNetworkHelper() {
        // AnimeHttpSource's constructor touches NetworkHelper
        // (the PhoneDetailsContractTest precedent).
        NetworkHelper.init(ApplicationProvider.getApplicationContext())
    }

    /** A source instance for [SourceMatch.Has] fixtures; the
     *  failover derivation never calls it. Distinct names give
     *  distinct generated ids. */
    private class FakeSource(override val name: String) : AnimeHttpSource() {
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

    private fun hasMatch(name: String, checkFailed: Boolean = false): SourceMatch.Has =
        SourceMatch.Has(
            source = FakeSource(name),
            anime = SAnime.create().apply {
                title = "Proof Show"
                url = "/anime/proof-show"
            },
            episodes = emptyList(),
            checkFailed = checkFailed
        )

    @Test
    fun playLabel_freshTitle_saysPlay() {
        assertEquals("Play", detailsPlayLabel(watchedEp = 0, nextEp = 1, nextPositionMs = 0L))
    }

    @Test
    fun playLabel_watchedWithoutSavedPosition_saysUpNextNotResume() {
        // No exact position on this device (the count may
        // have synced from the other device): up next.
        assertEquals(
            "Up next Episode 6",
            detailsPlayLabel(watchedEp = 5, nextEp = 6, nextPositionMs = 0L)
        )
    }

    @Test
    fun playLabel_savedPosition_namesLeftAt() {
        // 7 min 5 s in.
        assertEquals(
            "Resume Episode 6 · Left at 7:05",
            detailsPlayLabel(watchedEp = 5, nextEp = 6, nextPositionMs = 425_000L)
        )
    }

    @Test
    fun failoverNote_autoSkippedFailedCheck_namesSkippedAndPick() {
        val alpha = hasMatch("Alpha", checkFailed = true)
        val beta = hasMatch("Beta")
        val matches = listOf(alpha, beta)
        assertEquals(listOf("Alpha"), autoSkippedNames(matches, beta))
        assertEquals(
            "↪ Alpha couldn't load — Auto is using Beta",
            autoFailoverNote(matches, beta)
        )
    }

    @Test
    fun failoverNote_firstCandidatePicked_noNote() {
        val alpha = hasMatch("Alpha")
        val beta = hasMatch("Beta")
        val matches = listOf(alpha, beta)
        assertTrue(autoSkippedNames(matches, alpha).isEmpty())
        assertNull(autoFailoverNote(matches, alpha))
        assertNull(autoFailoverNote(matches, null))
    }

    @Test
    fun countdown_releasingFutureAiring_formats() {
        val now = 1_700_000_000L
        val next = NextAiringEpisode(airingAt = now + 2 * 86400 + 3 * 3600 + 4 * 60, episode = 10)
        assertEquals(
            "Episode 10 airs in 2 days 3 hrs 4 mins",
            tvCountdownText("RELEASING", next, now)
        )
    }

    @Test
    fun countdown_finishedOrPastOrUnknown_isAbsent() {
        val now = 1_700_000_000L
        val next = NextAiringEpisode(airingAt = now + 3600, episode = 10)
        assertNull(tvCountdownText("FINISHED", next, now))
        assertNull(tvCountdownText("RELEASING", NextAiringEpisode(airingAt = now - 5, episode = 10), now))
        assertNull(tvCountdownText("RELEASING", null, now))
    }

    @Test
    fun selectableNumbers_excludeMissingAndDownloaded() {
        val eps = listOf(
            anchored(1),
            anchored(2),
            AnchoredEpisode(
                number = 3, anilistTitle = "Title 3", thumbnail = null,
                sourceEpisode = null, isExtra = false
            ),
            anchored(4)
        )
        // 2 is downloaded (locked), 3 is not on the source.
        assertEquals(listOf(1, 4), selectableEpisodeNumbers(eps, downloaded = setOf(2)))
        assertEquals(listOf(1, 2, 4), selectableEpisodeNumbers(eps, downloaded = emptySet()))
    }

    @Test
    fun rangeToggle_ticksWholeRangeThenUnticks() {
        val range = listOf(1, 2, 3)
        assertEquals(setOf(1, 2, 3), toggledRangeSelection(emptySet(), range))
        assertEquals(setOf(1, 2, 3, 9), toggledRangeSelection(setOf(9), range))
        assertEquals(setOf(9), toggledRangeSelection(setOf(1, 2, 3, 9), range))
        // A partial range ticks the rest rather than unticking.
        assertEquals(setOf(1, 2, 3), toggledRangeSelection(setOf(1), range))
        assertEquals(emptySet<Int>(), toggledRangeSelection(emptySet(), emptyList()))
    }

    @Test
    fun rangeTickState_noneSomeAll() {
        val range = listOf(1, 2, 3)
        assertEquals(0, rangeTickState(range, emptySet()))
        assertEquals(1, rangeTickState(range, setOf(2)))
        assertEquals(2, rangeTickState(range, setOf(1, 2, 3)))
        assertEquals(0, rangeTickState(emptyList(), setOf(1)))
    }

    // ---- 1.17.0: the TV episode row (TvDetailsEpRow) ----
    //
    // Composed directly: normal mode carries the eyebrow, the
    // title, the download state line and the sibling watched
    // toggle; select mode swaps the toggle for the tick and a
    // downloaded row is LOCKED (no click stop at all).

    private fun downloadItem(n: Int, state: DownloadState): DownloadItem = DownloadItem(
        id = "dl-$n", mediaId = 42, title = "Proof Show", coverUrl = null,
        episodeNumber = n, episodeTitle = "Title $n", sourceId = "7",
        animeUrl = "/anime/proof-show", episodeUrl = "/episode/$n",
        state = state, downloadedBytes = 0L, totalBytes = -1L,
        localPath = null, plainError = null, createdAt = 0L
    )

    @androidx.compose.runtime.Composable
    private fun TvRow(
        aep: AnchoredEpisode,
        selectMode: Boolean = false,
        checked: Boolean = false,
        downloadItem: DownloadItem? = null,
        prog: WatchProgress? = null,
        onMain: () -> Unit = {},
        onToggleWatched: () -> Unit = {}
    ) {
        TvDetailsEpRow(
            aep = aep,
            watchedEp = 0,
            prog = prog,
            showDurationMins = 24,
            coverUrl = null,
            sourceName = "ProofSource",
            isFiller = false,
            isResume = false,
            downloadItem = downloadItem,
            selectMode = selectMode,
            checked = checked,
            isJumpTarget = false,
            onJumpTargetReady = {},
            onMain = onMain,
            onToggleWatched = onToggleWatched,
            onActions = {}
        )
    }

    @Test
    fun tvRow_normalMode_downloadedLineAndToggle_mainPlays() {
        var mainClicks = 0
        var toggles = 0
        composeRule.setContent {
            XanymeTheme {
                Column {
                    TvRow(
                        aep = anchored(3),
                        downloadItem = downloadItem(3, DownloadState.DONE),
                        onMain = { mainClicks++ },
                        onToggleWatched = { toggles++ }
                    )
                }
            }
        }
        composeRule.onNodeWithText("EPISODE 3").assertIsDisplayed()
        composeRule.onNodeWithText("Downloaded ✓").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Mark watched").assertIsDisplayed()
        // Two stops: the main surface and the watched toggle.
        val stops = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertEquals(2, stops.size)
        composeRule.onAllNodes(hasClickAction())[1].performClick()
        composeRule.waitForIdle()
        assertEquals(1, toggles)
        composeRule.onAllNodes(hasClickAction())[0].performClick()
        composeRule.waitForIdle()
        assertEquals(1, mainClicks)
    }

    @Test
    fun tvRow_selectMode_toggleHidden_tickClickFires() {
        var mainClicks = 0
        composeRule.setContent {
            XanymeTheme {
                Column {
                    TvRow(
                        aep = anchored(3),
                        selectMode = true,
                        checked = true,
                        onMain = { mainClicks++ }
                    )
                }
            }
        }
        composeRule.onNodeWithContentDescription("Mark watched").assertDoesNotExist()
        composeRule.onNodeWithText("✓").assertIsDisplayed()
        val stops = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertEquals(1, stops.size)
        composeRule.onAllNodes(hasClickAction())[0].performClick()
        composeRule.waitForIdle()
        assertEquals(1, mainClicks)
    }

    @Test
    fun tvRow_selectMode_downloadedRowIsLocked() {
        var mainClicks = 0
        composeRule.setContent {
            XanymeTheme {
                Column {
                    TvRow(
                        aep = anchored(3),
                        selectMode = true,
                        downloadItem = downloadItem(3, DownloadState.DONE),
                        onMain = { mainClicks++ }
                    )
                }
            }
        }
        composeRule.onNodeWithText("Downloaded ✓").assertIsDisplayed()
        // Locked: no click stop anywhere on the row, and no
        // toggle in select mode — the row is inert.
        assertEquals(
            0,
            composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size
        )
        assertEquals(0, mainClicks)
    }
}
