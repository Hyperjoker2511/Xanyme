package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.ui.screens.ContinueWatchingRow
import com.xanyme.app.ui.screens.FullBleedHero
import com.xanyme.app.ui.screens.HomeRow
import com.xanyme.app.ui.screens.SomeSourcesDownLine
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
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
 * GATE for the 1.4.0 relocation of the some-sources-down line
 * (1.3.0, C4). In 1.3.0 the line sat between the hero buttons
 * and Continue Watching, and the owner's box proof confirmed it
 * chopped the hero in half. His ruling: the line moves OUT of
 * the hero — directly below the Continue Watching row, still in
 * the first screen's flow, still one tap to Diagnostics; with
 * no Continue Watching it sits below the hero instead. Wording,
 * count logic and destination are unchanged.
 *
 * This gate composes the production item order of HomeScreen's
 * LazyColumn (hero → spacer → [CW row → spacer] → line →
 * spacer → rows) from the production composables themselves —
 * the same replica pattern as HeroTitleClipContractTest — and
 * pins the line's position two ways:
 *  - ORDER: the line's item index is exactly CW's index + 2
 *    (CW item + its trailing spacer), or the hero's index + 2
 *    when CW is absent.
 *  - GEOMETRY: with the spacer before the line scrolled to the
 *    viewport top, the CW row and the line co-compose and the
 *    line's top sits strictly below the CW row's bottom with
 *    exactly the standard 32dp row gap between the wrappers.
 *
 * CI WIRING: hero-proof.yml enumerates its test classes
 * explicitly — this class is on its --tests line.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class SomeDownLinePositionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun jpeg(width: Int, height: Int, color: Int): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(color)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        return out.toByteArray()
    }

    private val bannerJpeg by lazy { jpeg(1920, 450, android.graphics.Color.rgb(40, 90, 160)) }
    private val coverJpeg by lazy { jpeg(460, 690, android.graphics.Color.rgb(215, 175, 35)) }

    private inner class RealBytesInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            val data = chain.request.data.toString()
            val bytes = when {
                data.contains("banner") -> bannerJpeg
                data.contains("cover") -> coverJpeg
                else -> return chain.proceed(chain.request)
            }
            val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            return coil.request.SuccessResult(
                drawable = android.graphics.drawable.BitmapDrawable(chain.request.context.resources, bmp),
                request = chain.request,
                dataSource = DataSource.MEMORY
            )
        }
    }

    @Before
    fun realCoil() {
        Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(RealBytesInterceptor()) }
                .build()
        )
    }

    private fun media(id: Int, title: String) = Media(
        id = id,
        title = MediaTitle(english = title),
        description = "A description.",
        coverImage = CoverImage(large = "real://cover$id", extraLarge = "real://cover$id"),
        bannerImage = "real://banner",
        averageScore = 74,
        genres = listOf("Adventure"),
        episodes = 12,
        status = "RELEASING",
        format = "TV",
        seasonYear = 2026
    )

    private val hero = media(1, "The Laid-Off Cheat-Granting Mage Enjoys a Relaxed Second Life")
    private val rowItems = listOf(media(2, "Second Show"), media(3, "Third Show"), media(4, "Fourth Show"))
    private val cwItems = rowItems.map {
        it to WatchProgress(key = "${it.id}:3", mediaId = it.id, episode = 3, positionMs = 300_000, durationMs = 1_440_000)
    }

    private val listStateRef = AtomicReference<LazyListState?>(null)
    private val scopeRef = AtomicReference<CoroutineScope?>(null)

    /** HomeScreen's LazyColumn item order since 1.4.0, production composables. */
    @androidx.compose.runtime.Composable
    private fun ProductionColumn(withCw: Boolean) {
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        listStateRef.set(listState)
        scopeRef.set(scope)
        Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                item {
                    Box(modifier = Modifier.testTag("hero")) {
                        FullBleedHero(
                            media = hero,
                            inList = true,
                            claimInitialFocus = false,
                            onInitialFocusClaimed = {},
                            onPlay = {},
                            onMoreInfo = {},
                            onToggleList = {}
                        )
                    }
                }
                item { Spacer(modifier = Modifier.height(32.dp)) }
                if (withCw) {
                    item {
                        Box(modifier = Modifier.testTag("cw")) {
                            ContinueWatchingRow(
                                items = cwItems,
                                cardW = 180.dp, cardH = 270.dp, sidePad = 48.dp,
                                isTv = true,
                                onOpen = {}
                            )
                        }
                    }
                    item { Spacer(modifier = Modifier.height(32.dp)) }
                }
                item {
                    Box(modifier = Modifier.testTag("line")) {
                        SomeSourcesDownLine(count = 2, tv = true, sidePad = 48.dp, onOpenDiagnostics = {})
                    }
                }
                item { Spacer(modifier = Modifier.height(32.dp)) }
                item {
                    HomeRow("Trending Now", rowItems, 180.dp, 270.dp, 48.dp, true, onOpenDetails = {})
                }
                item { Spacer(modifier = Modifier.height(48.dp)) }
            }
        }
    }

    private fun settle() {
        composeRule.waitForIdle()
        repeat(3) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
    }

    private fun scrollTo(index: Int) {
        val state = listStateRef.get()!!
        val scope = scopeRef.get()!!
        composeRule.runOnIdle { scope.launch { state.scrollToItem(index) } }
        settle()
    }

    @Test
    fun withCw_lineSitsDirectlyBelowCwRow() {
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionColumn(withCw = true) } }
        settle()
        // ORDER: hero 0, spacer 1, CW 2, spacer 3, line 4.
        scrollTo(4)
        val info = listStateRef.get()!!.layoutInfo
        assertTrue(
            "line item (index 4) must be composed after scrolling to it; visible=${info.visibleItemsInfo.map { it.index }}",
            info.visibleItemsInfo.any { it.index == 4 }
        )
        composeRule.onNodeWithText("2 sources couldn't check").assertExists()
        composeRule.onNodeWithText("See what they said ›").assertExists()
        // GEOMETRY: scroll the spacer before the line (index 3) to
        // the top — CW and the line co-compose; the line's top
        // must sit below the CW row's bottom with the standard
        // 32dp gap (64px at xhdpi, ±8px tolerance).
        scrollTo(3)
        val cwBounds = composeRule.onNodeWithTag("cw").getBoundsInRoot()
        val lineBounds = composeRule.onNodeWithTag("line").getBoundsInRoot()
        val gapPx = lineBounds.top - cwBounds.bottom
        println("SOMEDOWN withCw cw.bottom=${cwBounds.bottom} line.top=${lineBounds.top} gap=$gapPx")
        assertTrue("line must sit BELOW the CW row — gap ${gapPx}px", gapPx > 0f)
        assertTrue("gap must be the standard 32dp row gap (64px ±8) — was ${gapPx}px", gapPx in 56f..72f)
    }

    @Test
    fun withoutCw_lineSitsBelowHero() {
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionColumn(withCw = false) } }
        settle()
        // ORDER: hero 0, spacer 1, line 2.
        scrollTo(2)
        val info = listStateRef.get()!!.layoutInfo
        assertTrue(
            "line item (index 2) must be composed after scrolling to it; visible=${info.visibleItemsInfo.map { it.index }}",
            info.visibleItemsInfo.any { it.index == 2 }
        )
        composeRule.onNodeWithText("2 sources couldn't check").assertExists()
        // GEOMETRY: spacer (index 1) to the top — hero and line
        // co-compose; line's top is at/under the hero's bottom
        // edge (the hero's bottom IS the viewport top here), and
        // the gap is again the standard 32dp.
        scrollTo(1)
        val heroBounds = composeRule.onNodeWithTag("hero").getBoundsInRoot()
        val lineBounds = composeRule.onNodeWithTag("line").getBoundsInRoot()
        val gapPx = lineBounds.top - heroBounds.bottom
        println("SOMEDOWN withoutCw hero.bottom=${heroBounds.bottom} line.top=${lineBounds.top} gap=$gapPx")
        assertTrue("line must sit BELOW the hero — gap ${gapPx}px", gapPx > 0f)
        assertTrue("gap must be the standard 32dp row gap (64px ±8) — was ${gapPx}px", gapPx in 56f..72f)
    }
}
