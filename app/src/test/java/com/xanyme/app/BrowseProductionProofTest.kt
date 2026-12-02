package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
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
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.ui.screens.BrowseBody
import com.xanyme.app.ui.screens.SourceResultsGrid
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import eu.kanade.tachiyomi.animesource.model.SAnime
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
 * Investigation #4 proof (2026-12-02): the PRODUCTION Browse and
 * source-browse compositions rendered at the Jio box's exact
 * configuration (960x540dp, density 2), on the app's REAL page
 * background (#050507) — not the bright-green page the 1.2.0
 * harness sampled its card against, which is how a #101014 title
 * block "passed" while being invisible on the real near-black
 * page (an 11/255 step).
 *
 * What this harness can and cannot prove is stated plainly:
 * geometry, header height, block colour, picker behaviour and
 * the grid's composed-side pagination trigger are provable here.
 * D-pad focus DELIVERY and the mid-scroll rest state on the real
 * panel remain box-proof (Robolectric cannot deliver D-pad
 * focus; the mid-scroll title/art association follows from the
 * Column construction, read in the investigation report).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class BrowseProductionProofTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /** AniList covers come back blue; source thumbnails magenta. */
    private class ProofImageInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            val data = chain.request.data.toString()
            val bmp = Bitmap.createBitmap(720, 1080, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(
                when {
                    data.contains("cover") -> AndroidColor.rgb(0, 0, 220)
                    data.contains("thumb") -> AndroidColor.rgb(200, 0, 200)
                    else -> AndroidColor.rgb(0, 220, 0)
                }
            )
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

    private fun drawRoot(): Bitmap {
        composeRule.waitForIdle()
        repeat(3) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
        val root = composeRule.activity.window.decorView
        if (root.width == 0 || root.height == 0) {
            val w = android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY)
            val h = android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY)
            root.measure(w, h)
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        return bmp
    }

    private fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)

    private fun fakeMedia(id: Int, title: String) = Media(
        id = id,
        title = MediaTitle(english = title),
        description = "proof",
        coverImage = CoverImage(large = "fake://cover$id", extraLarge = "fake://cover$id"),
        bannerImage = null,
        averageScore = 74 + (id % 15),
        genres = listOf("Action"),
        episodes = 12,
        status = "RELEASING",
        format = "TV",
        seasonYear = 2026
    )

    // The values BrowseScreen derives at 960dp wide, density 2:
    // 4 columns, cardW = (960 - 48*2 - 3*24) / 4 = 198dp,
    // cardH = 198 * 1.5 = 297dp.
    @Test
    fun browseBody_productionGrid_geometryHeaderAndPicker() {
        val firstTitle = "Cheat-Granting Mage Enjoys a Slow Second Life in the Countryside"
        val items = (1..24).map { fakeMedia(it, if (it == 1) firstTitle else "Proof Anime Number $it With a Long Title") }
        var genre by mutableStateOf<String?>(null)
        val gridState = LazyGridState()
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize().background(BackgroundDark)) {
                    BrowseBody(
                        isTv = true,
                        sidePad = 48.dp,
                        genre = genre,
                        sort = "TRENDING_DESC",
                        items = items,
                        loading = false,
                        loadingMore = false,
                        error = false,
                        hasNext = true,
                        gridState = gridState,
                        columns = GridCells.Fixed(4),
                        cardW = 198.dp,
                        cardH = 297.dp,
                        returningToPoster = false,
                        actionMedia = null,
                        onGenreChange = { genre = it },
                        onSortChange = {},
                        onClearFilters = {},
                        onRetry = {},
                        onOpenDetails = {},
                        onActionMedia = {},
                        onDismissAction = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val header = composeRule.onNodeWithTag("browse_header").getBoundsInRoot()
        val grid = composeRule.onNodeWithTag("browse_grid").getBoundsInRoot()
        val headerDp = (grid.top - header.top).value
        println("PROOF browse headerHeightDp=$headerDp headerTop=${header.top} gridTop=${grid.top}")

        // Unmerged tree: the card's clickable merges its children
        // into one semantics node; the raw image/title nodes carry
        // the true per-element bounds.
        val art = composeRule.onNodeWithContentDescription(firstTitle, useUnmergedTree = true).getBoundsInRoot()
        val aspect = (art.right - art.left).value / (art.bottom - art.top).value
        println("PROOF browse artBounds=$art aspect=$aspect")
        assertTrue("art is not 2:3 portrait: aspect=$aspect", aspect in 0.60f..0.73f)

        val title = composeRule.onNodeWithText(firstTitle, useUnmergedTree = true).getBoundsInRoot()
        println("PROOF browse titleBounds=$title artBottom=${art.bottom}")
        assertTrue(
            "title is not below the art: title.top=${title.top} art.bottom=${art.bottom}",
            title.top >= art.bottom - 2.dp
        )

        val bmp = drawRoot()
        // Inside the title block, left of the text inset (10dp),
        // level with the title's first line.
        val density = RuntimeEnvironment.getApplication().resources.displayMetrics.density
        val blockX = ((art.left.value + 8f) * density).toInt()
        val blockY = (((title.top.value + title.bottom.value) / 2f) * density).toInt()
        val block = bmp.getPixel(blockX, blockY)
        val page = bmp.getPixel(6, 6)
        println("PROOF browse blockPixel=${hex(block)} pagePixel=${hex(page)} at ($blockX,$blockY)")
        // The block must be a VISIBLE step above the page: the
        // post-fix standard is SurfaceVariantDark #1B1B22 (a
        // 22/255 step over #050507; the shipped #101014 was 11).
        assertEquals("title block colour", "#1B1B22", hex(block))
        assertEquals("page colour", "#050507", hex(page))

        // Header must be slim after the fix: title row + ONE
        // controls row (Genre button, Sort button, count).
        assertTrue("header still eats the screen: ${headerDp}dp", headerDp <= 140f)

        // Genre picker: the button opens ALL genres; a pick
        // applies and closes.
        composeRule.onNodeWithText("Genre: All").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Thriller").assertExists()
        composeRule.onNodeWithText("Comedy").performClick()
        composeRule.waitForIdle()
        assertEquals("Comedy", genre)
        composeRule.onNodeWithText("Thriller").assertDoesNotExist()
        println("PROOF browse genrePicker applied Comedy and closed")
    }

    @Test
    fun sourceGrid_productionCardStandardAndEndTrigger() {
        fun fakeAnime(n: Int) = SAnime.create().apply {
            title = "Source Proof Anime $n"
            url = "/anime/$n"
            thumbnail_url = "fake://thumb$n"
        }
        var items by mutableStateOf((1..12).map { fakeAnime(it) })
        var hasNext by mutableStateOf(true)
        var endCalls = 0
        var appended = false
        val gridState = LazyGridState()
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize().background(BackgroundDark)) {
                    SourceResultsGrid(
                        items = items,
                        gridState = gridState,
                        columns = GridCells.Fixed(4),
                        cardW = 198.dp,
                        cardH = 297.dp,
                        sidePad = 48.dp,
                        isTv = true,
                        loadingMore = false,
                        moreError = null,
                        hasNext = hasNext,
                        sourceName = "AniDB",
                        onOpenShow = {},
                        onLongClick = {},
                        onRetryMore = {},
                        onEndReached = {
                            endCalls++
                            if (!appended) {
                                appended = true
                                items = items + (13..24).map { fakeAnime(it) }
                                hasNext = false
                            }
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Card standard: portrait art, title BELOW it on the
        // shared backed block (same colour as Browse's cards).
        val art = composeRule.onNodeWithContentDescription("Source Proof Anime 1", useUnmergedTree = true).getBoundsInRoot()
        val aspect = (art.right - art.left).value / (art.bottom - art.top).value
        println("PROOF source artBounds=$art aspect=$aspect")
        assertTrue("source art is not 2:3 portrait: aspect=$aspect", aspect in 0.60f..0.73f)
        val title = composeRule.onNodeWithText("Source Proof Anime 1", useUnmergedTree = true).getBoundsInRoot()
        assertTrue(
            "source title is not below the art: title.top=${title.top} art.bottom=${art.bottom}",
            title.top >= art.bottom - 2.dp
        )
        val bmp = drawRoot()
        val density = RuntimeEnvironment.getApplication().resources.displayMetrics.density
        val block = bmp.getPixel(
            ((art.left.value + 8f) * density).toInt(),
            (((title.top.value + title.bottom.value) / 2f) * density).toInt()
        )
        println("PROOF source blockPixel=${hex(block)}")
        assertEquals("source title block colour", "#1B1B22", hex(block))

        // Pagination: scrolling the production grid to its end
        // must fire the next-page hook (the grid's own composed
        // trigger — the loader itself is NOT called directly).
        composeRule.onNodeWithTag("source_grid").performScrollToIndex(11)
        composeRule.waitForIdle()
        println("PROOF source endCalls=$endCalls items=${items.size}")
        assertTrue("end-of-grid never asked for the next page", endCalls >= 1)
        assertEquals("list did not grow", 24, items.size)
        composeRule.onNodeWithTag("source_grid").performScrollToIndex(23)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Source Proof Anime 24", useUnmergedTree = true)
            .assertExists()
    }
}
