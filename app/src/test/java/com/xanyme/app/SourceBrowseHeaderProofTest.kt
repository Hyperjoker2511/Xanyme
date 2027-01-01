package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.ui.components.POSTER_BLOCK_TITLE_ONLY_DP
import com.xanyme.app.ui.components.compactBaseColumns
import com.xanyme.app.ui.components.compactGridSizing
import com.xanyme.app.ui.screens.SourceBrowseHeader
import com.xanyme.app.ui.screens.SourceResultsGrid
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import eu.kanade.tachiyomi.animesource.model.SAnime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screen-waste proof (owner photo + verdict, 2026-12-02:
 * "Wasting so much screen"). The shipped 1.3.0 source page
 * stacked a ~220dp header (name/status row ~71 + a 64dp search
 * field in 88dp of padding + a 52dp chips row in 60dp) over the
 * results grid: at the box's 960×540 the grid viewport was the
 * remaining ~248dp, exactly ONE poster row fit, and the rest
 * of the screen read as dead space. The header was never
 * composed by any harness — its height lived in comments —
 * which is how the waste shipped behind green gates. This
 * harness composes the PRODUCTION header (SourceBrowseHeader)
 * over the PRODUCTION grid (SourceResultsGrid) in the
 * production Column shape at the production body height:
 * 468dp, the 540dp screen minus the Scaffold's 72dp TopBar.
 *
 * The fix's shape: ONE header row (the owner's Browse ruling —
 * one slim row of controls, the results own the screen): name
 * + status, Popular/Latest, the search as a compact 52dp
 * field, the count with its end-of-list marker, Back — 72dp
 * against the shipped ~220dp. The grid viewport grows to
 * ~396dp; the unchanged compact rule answers 6 across × 124dp
 * with the second row half on screen. No dead band.
 *
 * Declutter (owner, 1.23.25): the row now carries ONLY
 * the small name (+ status dot), Popular/Latest, Search
 * and Filters — avatar, status chip, count/end line,
 * results line and the TV Back button are gone, header
 * 64dp TV / 60dp phone, posters immediately below. On
 * phone the search field opens full-width in the same
 * row from its Search door (height never moves).
 *
 * Why the target is NOT two full rows — the arithmetic is
 * pinned here so nobody re-promises it: a poster row costs
 * art (cardW × 1.5) + the 70dp title block. Two rows plus the
 * grid's own 16dp top padding and 24dp row spacing need
 * 2 × row + 40dp of grid viewport. At the WIDEST sane density
 * (7 across × 102dp, row 223) that is 486dp; even at the
 * compact rule's 100dp card floor (row 220) it is 480dp. The
 * most grid viewport this screen can ever have under the
 * app's 72dp TopBar is 540 − 72 = 468dp — less than either.
 * Two full rows at 960×540 would need posters under ~81dp
 * wide with NO header at all: thumbnail territory, against
 * the owner's compact floor. What the fix honestly delivers
 * is the dead band's removal, proven below.
 *
 * What this harness cannot prove: D-pad focus delivery and
 * the feel of the row on the real panel remain box-proof, as
 * with every harness in this suite.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class SourceBrowseHeaderProofTest {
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

    /** Source thumbnails come back magenta, like the sibling suite. */
    private class ProofImageInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            val bmp = Bitmap.createBitmap(720, 1080, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(AndroidColor.rgb(200, 0, 200))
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

    private fun fakeAnime(n: Int) = SAnime.create().apply {
        title = "Source Proof Anime $n With a Long Title"
        url = "/anime/$n"
        thumbnail_url = "fake://thumb$n"
    }

    // The before/after sizing pair, pure arithmetic:
    // - BEFORE (shipped 1.3.0): grid viewport 248dp (540 screen
    //   − 72 TopBar − ~220 header) → 7 across × 102dp, row 223:
    //   one full row, ~9dp sliver of the next, dead screen.
    // - AFTER (slim header): grid viewport 396dp (540 − 72 − 72)
    //   → 6 across × 124dp, row 256: one full row + ~100dp of
    //   the second row's posters on screen.
    @Test
    fun slimHeader_canonicalSizingPair() {
        assertEquals(
            7 to 102,
            compactGridSizing(960, 248, POSTER_BLOCK_TITLE_ONLY_DP, 48, compactBaseColumns(960))
        )
        assertEquals(
            6 to 124,
            compactGridSizing(960, 396, POSTER_BLOCK_TITLE_ONLY_DP, 48, compactBaseColumns(960))
        )
    }

    @Test
    fun sourcePage_atProductionHeight_slimHeader_noDeadScreen() {
        val items = (1..20).map { fakeAnime(it) }
        val gridState = LazyGridState()
        var searchText by mutableStateOf("")
        var tab by mutableStateOf(0)
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(Modifier.width(960.dp).height(468.dp).background(BackgroundDark)) {
                    Column(Modifier.fillMaxSize()) {
                        SourceBrowseHeader(
                            sourceName = "AniDB",
                            health = SourceStatus.Working("proof"),
                            actionNote = null,
                            searchText = searchText,
                            onSearchChange = { searchText = it },
                            tab = tab,
                            onTabChange = { tab = it },
                            sidePad = 48.dp,
                            isTv = true,
                            searchModifier = Modifier,
                            onBack = {},
                            showFilters = true
                        )
                        SourceResultsGrid(
                            items = items,
                            gridState = gridState,
                            sidePad = 48.dp,
                            isTv = true,
                            loadingMore = false,
                            moreError = null,
                            hasNext = false,
                            sourceName = "AniDB",
                            onOpenShow = {},
                            onLongClick = {},
                            onRetryMore = {},
                            onEndReached = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val header = composeRule.onNodeWithTag("source_header").getBoundsInRoot()
        val grid = composeRule.onNodeWithTag("source_grid").getBoundsInRoot()
        val headerDp = (grid.top - header.top).value
        println("PROOF sourcepage headerDp=$headerDp grid=$grid")
        // The whole fix in one number: the header is ONE
        // clean row (design 64dp), not the shipped ~220dp
        // stack.
        assertTrue("header still eats the screen: ${headerDp}dp", headerDp <= 68f)

        // Only the decluttered row remains: small name,
        // both tabs, Search, Filters. The avatar, status
        // chip words, count/end line and Back button are
        // gone (remote Back is the TV door).
        composeRule.onNodeWithText("AniDB").assertExists()
        composeRule.onNodeWithText("Popular").assertExists()
        composeRule.onNodeWithText("Latest").assertExists()
        composeRule.onNodeWithText("Search").assertExists()
        composeRule.onNodeWithText("Filters").assertExists()
        composeRule.onNodeWithText("Working").assertDoesNotExist()
        composeRule.onNodeWithText("20 anime", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("End of list", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Back").assertDoesNotExist()

        // First row: the compact rule's 6 across at this
        // viewport, titles whole inside the grid.
        val visible = gridState.layoutInfo.visibleItemsInfo
        val firstRowY = visible.minOfOrNull { it.offset.y } ?: 0
        val firstRowCount = visible.count { it.offset.y == firstRowY }
        println("PROOF sourcepage firstRowCount=$firstRowCount visible=${visible.map { it.index }}")
        assertTrue("first row is not the compact 6 across: $firstRowCount", firstRowCount == 6)
        val title1 = composeRule.onNodeWithText(
            "Source Proof Anime 1 With a Long Title", useUnmergedTree = true
        ).getBoundsInRoot()
        println("PROOF sourcepage title1=$title1 gridBottom=${grid.bottom}")
        assertTrue(
            "first-row title is cut: title.bottom=${title1.bottom} grid.bottom=${grid.bottom}",
            title1.bottom.value <= grid.bottom.value + 0.5f
        )

        // The dead band is gone: the second row is substantially
        // on screen — its first poster's art shows at least 80dp
        // inside the grid (design: ~100dp), against the shipped
        // ~9dp sliver.
        val art7 = composeRule.onNodeWithContentDescription(
            "Source Proof Anime 7 With a Long Title", useUnmergedTree = true
        ).getBoundsInRoot()
        val artVisible = grid.bottom.value - art7.top.value
        println("PROOF sourcepage row2 art=$art7 visibleInGrid=${artVisible}dp")
        assertTrue(
            "second row barely peeks — dead screen remains: ${artVisible}dp",
            artVisible >= 80f
        )

        // While searching, the tab doors STAY on the row
        // (tapping one clears the search) and no results
        // line repeats the query standing in the field.
        searchText = "naruto"
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Popular").assertExists()
        composeRule.onNodeWithText("Latest").assertExists()
        composeRule.onNodeWithText("naruto").assertExists()
        composeRule.onNodeWithText("Results for", substring = true).assertDoesNotExist()
        println("PROOF sourcepage searching keeps tabs, no duplicate results line")
    }

    // Phone declutter (1.23.25): ONE row — Back, small
    // name, Popular/Latest segmented, Search door,
    // Filters door — 60dp, posters immediately below
    // (the old phone header stacked two rows, ~120dp).
    // Tapping Search opens the field full-width in the
    // SAME row: height unchanged, posters never jump;
    // closing returns the segmented row.
    @Test
    @Config(qualifiers = "w411dp-h915dp-xhdpi")
    fun sourcePage_phone_oneCleanRow_searchOpensInRow() {
        val items = (1..12).map { fakeAnime(it) }
        val gridState = LazyGridState()
        var searchText by mutableStateOf("")
        var tab by mutableStateOf(0)
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(Modifier.width(411.dp).height(700.dp).background(BackgroundDark)) {
                    Column(Modifier.fillMaxSize()) {
                        SourceBrowseHeader(
                            sourceName = "AniDB",
                            health = SourceStatus.Working("proof"),
                            actionNote = null,
                            searchText = searchText,
                            onSearchChange = { searchText = it },
                            tab = tab,
                            onTabChange = { tab = it },
                            sidePad = 20.dp,
                            isTv = false,
                            searchModifier = Modifier,
                            onBack = {},
                            showFilters = true
                        )
                        SourceResultsGrid(
                            items = items,
                            gridState = gridState,
                            sidePad = 20.dp,
                            isTv = false,
                            loadingMore = false,
                            moreError = null,
                            hasNext = false,
                            sourceName = "AniDB",
                            onOpenShow = {},
                            onLongClick = {},
                            onRetryMore = {},
                            onEndReached = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val header = composeRule.onNodeWithTag("source_header").getBoundsInRoot()
        val grid = composeRule.onNodeWithTag("source_grid").getBoundsInRoot()
        val headerDp = (grid.top - header.top).value
        println("PROOF sourcepage phone headerDp=$headerDp")
        assertTrue("phone header still stacked: ${headerDp}dp", headerDp <= 64f)
        composeRule.onNodeWithText("AniDB").assertExists()
        composeRule.onNodeWithText("Popular").assertExists()
        composeRule.onNodeWithText("Latest").assertExists()
        composeRule.onNodeWithContentDescription("Search").assertExists()
        composeRule.onNodeWithContentDescription("Filters").assertExists()
        composeRule.onNodeWithText("Working").assertDoesNotExist()
        // First poster starts right under the row.
        val art1 = composeRule.onNodeWithContentDescription(
            "Source Proof Anime 1 With a Long Title", useUnmergedTree = true
        ).getBoundsInRoot()
        println("PROOF sourcepage phone firstPosterTop=${art1.top}")
        assertTrue(
            "first poster not immediately below header: top=${art1.top}",
            art1.top.value <= 76f
        )

        // Search opens in the same row, same height.
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.waitForIdle()
        val openHeader = composeRule.onNodeWithTag("source_header").getBoundsInRoot()
        val openGrid = composeRule.onNodeWithTag("source_grid").getBoundsInRoot()
        val openDp = (openGrid.top - openHeader.top).value
        println("PROOF sourcepage phone searchOpen headerDp=$openDp")
        assertTrue("search row grew: ${openDp}dp", openDp <= 64f)
        composeRule.onNodeWithText("Search").assertExists()
        composeRule.onNodeWithContentDescription("Close search").assertExists()
        composeRule.onNodeWithContentDescription("Filters").assertExists()
        composeRule.onNodeWithText("Popular").assertDoesNotExist()

        // Closing returns the one clean row.
        composeRule.onNodeWithContentDescription("Close search").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Popular").assertExists()
        composeRule.onNodeWithText("Latest").assertExists()
        println("PROOF sourcepage phone search opens/closes in-row")
    }
}
