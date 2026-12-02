package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import com.xanyme.app.data.AnchoredEpisode
import com.xanyme.app.ui.screens.DetailsEpisodeRow
import com.xanyme.app.ui.screens.EpisodeRangeRail
import com.xanyme.app.ui.theme.XanymeTheme
import eu.kanade.tachiyomi.animesource.model.SEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Details lag investigation contracts (2026-12-02): the
 * Episodes tab's composition census, before and after the
 * rows-as-items restructure.
 *
 * The shipped shape (through 1.2.1) put the active range's
 * whole 50-episode chunk inside ONE LazyColumn item as a plain
 * Column: a plain Column composes EVERY child unconditionally,
 * so entering the tab composed all 50 rows and queued up to 50
 * thumbnail decodes in one burst. Test A pins that arithmetic
 * against the PRODUCTION row composable — the same rows, in a
 * plain Column, census exactly 50.
 *
 * The fixed shape emits one lazy item per row: the LazyColumn
 * composes only the rows in and near the viewport (about 5 at
 * the box's 540dp; a row is ~105dp). Test B censuses the same
 * 50 production rows in a LazyColumn and requires a small
 * fraction of 50, with the last row ABSENT until scrolled to;
 * Test C scrolls to it and requires it to compose on demand.
 * Test D pins the range rail's structure + selection (clicks
 * are deliverable in this harness; D-pad focus delivery is
 * not — the recorded Robolectric limit — so the rail's focus
 * ring rides the tvRowFocus mechanism the box proves, and
 * scroll FEEL on the real 2 GB box remains box-proof).
 *
 * This file was prepared WITHOUT a build (investigation rules:
 * no build, no push); its first run is the next patch's CI.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class DetailsEpisodesRecyclingTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private class ProofImageInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            val bmp = Bitmap.createBitmap(300, 168, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(AndroidColor.rgb(0, 0, 220))
            return coil.request.SuccessResult(
                drawable = BitmapDrawable(chain.request.context.resources, bmp),
                request = chain.request,
                dataSource = DataSource.MEMORY
            )
        }
    }

    @Before
    fun fakeCoil() {
        coil.Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(ProofImageInterceptor()) }
                .build()
        )
    }

    private fun fakeChunk(count: Int): List<AnchoredEpisode> = (1..count).map { n ->
        AnchoredEpisode(
            number = n,
            anilistTitle = "Title $n",
            thumbnail = "fake://thumb$n",
            sourceEpisode = SEpisode.create().apply {
                episode_number = n.toFloat()
                name = "Episode $n"
                url = "/episode/$n"
            },
            isExtra = false
        )
    }

    @androidx.compose.runtime.Composable
    private fun Row50(aep: AnchoredEpisode) {
        DetailsEpisodeRow(
            aep = aep,
            isTv = true,
            watchedEp = 0,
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

    /** Composed episode-row title nodes ("E# - Title #"). */
    private fun rowTitleCount(): Int =
        composeRule.onAllNodesWithText(" - Title ", substring = true, useUnmergedTree = true)
            .fetchSemanticsNodes().size

    // ---- Test A: the shipped shape's census (plain Column) ----

    @Test
    fun plainColumn_composesAllFiftyRows() {
        val chunk = fakeChunk(50)
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Column(modifier = Modifier.fillMaxSize()) {
                    chunk.forEach { aep -> Row50(aep) }
                }
            }
        }
        composeRule.waitForIdle()
        val count = rowTitleCount()
        println("PROOF details census plainColumn rows=$count of 50")
        assertEquals("a plain Column must compose every row", 50, count)
    }

    // ---- Test B: the fixed shape's census (lazy items) ----

    @Test
    fun lazyItems_composeOnlyViewportRows() {
        val chunk = fakeChunk(50)
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                LazyColumn(
                    state = rememberLazyListState(),
                    modifier = Modifier.fillMaxSize().testTag("ep_list")
                ) {
                    items(chunk, key = { it.number }) { aep -> Row50(aep) }
                }
            }
        }
        composeRule.waitForIdle()
        val count = rowTitleCount()
        println("PROOF details census lazyItems rows=$count of 50")
        assertTrue("no rows composed at all", count >= 3)
        assertTrue(
            "lazy list composed $count of 50 rows — recycling is not happening",
            count <= 20
        )
        composeRule.onNodeWithText("E1 - Title 1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("E50 - Title 50", useUnmergedTree = true).assertDoesNotExist()
    }

    // ---- Test C: the tail composes on demand when scrolled to ----

    @Test
    fun lazyItems_lastRowComposesOnScroll() {
        val chunk = fakeChunk(50)
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                LazyColumn(
                    state = rememberLazyListState(),
                    modifier = Modifier.fillMaxSize().testTag("ep_list")
                ) {
                    items(chunk, key = { it.number }) { aep -> Row50(aep) }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ep_list").performScrollToIndex(49)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("E50 - Title 50", useUnmergedTree = true).assertExists()
        println("PROOF details census last row composed after scroll")
    }

    // ---- Test E: the bottom range rail (1.8.0) ----
    //
    // The Episodes tab mirrors EpisodeRangeRail AFTER the last
    // row of the active range (owner: "Bottom should also next
    // page selection"). This harness reproduces the production
    // item order — top rail, one lazy item per row, bottom rail
    // — over 100 episodes, scrolls to the bottom rail, and
    // selects the next range FROM THE BOTTOM rail: the shared
    // range state must switch (the production bottom rail writes
    // the same epRangeIdx the top rail writes) and the new
    // range's rows must be the ones the list serves.

    @Test
    fun bottomRail_existsAfterLastRow_andSelectsNextRange() {
        val all = fakeChunk(100)
        val chunks = all.chunked(50)
        val ranges = chunks.map { it.first().number to it.last().number }
        val activeState = androidx.compose.runtime.mutableStateOf(0)
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                val listState = rememberLazyListState()
                // Body-level read: a range switch recomposes the
                // whole harness, exactly as the production screen
                // recomposes around its epRangeIdx state.
                val active = activeState.value
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().testTag("ep_list")
                ) {
                    item {
                        EpisodeRangeRail(
                            ranges = ranges, activeIndex = active,
                            isTv = true, onSelect = { activeState.value = it }
                        )
                    }
                    items(chunks[active], key = { it.number }) { aep -> Row50(aep) }
                    item {
                        EpisodeRangeRail(
                            ranges = ranges, activeIndex = active,
                            isTv = true, onSelect = { activeState.value = it }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        // Item indices: 0 top rail, 1..50 rows, 51 bottom rail.
        // A lazy column composes only the items near the viewport:
        // at the top, exactly ONE "51 – 100" entry exists (the top
        // rail's); the bottom rail is not composed yet. (The first
        // version of this test asserted 2 here after scrolling to
        // the bottom — the two rails sit 50 rows apart and are
        // never composed at the same time; CI convicted it,
        // expected 2 but was 1. The mirror property is therefore
        // asserted sequentially: one composed entry at the top,
        // one composed entry at the bottom, and the bottom one
        // selects.)
        org.junit.Assert.assertEquals(
            1,
            composeRule.onAllNodesWithText("51 – 100").fetchSemanticsNodes().size
        )
        composeRule.onNodeWithTag("ep_list").performScrollToIndex(51)
        composeRule.waitForIdle()
        org.junit.Assert.assertEquals(
            1,
            composeRule.onAllNodesWithText("51 – 100").fetchSemanticsNodes().size
        )
        composeRule.onAllNodesWithText("51 – 100")[0].performClick()
        composeRule.waitForIdle()
        assertEquals("bottom-rail selection did not switch the range", 1, activeState.value)
        composeRule.onNodeWithTag("ep_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("E51 - Title 51", useUnmergedTree = true)
            .assertIsDisplayed()
        println("PROOF details bottom rail selected range 2 and its rows served")
    }

    // ---- Test D: the range rail as its own item ----

    @Test
    fun rangeRail_allRangesPresentAndSelectable() {
        var selected = -1
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                EpisodeRangeRail(
                    ranges = listOf(1 to 50, 51 to 100, 101 to 150),
                    activeIndex = 0,
                    isTv = true,
                    onSelect = { selected = it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1 – 50").assertIsDisplayed()
        composeRule.onNodeWithText("51 – 100").assertIsDisplayed()
        composeRule.onNodeWithText("101 – 150").assertIsDisplayed()
        composeRule.onNodeWithText("101 – 150").performClick()
        composeRule.waitForIdle()
        assertEquals("rail selection did not fire", 2, selected)
    }
}
