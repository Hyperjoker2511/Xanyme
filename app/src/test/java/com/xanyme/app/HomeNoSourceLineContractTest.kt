package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import java.io.File
import org.junit.Assert.assertFalse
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
 * GATE for the removal of the some-sources-down line from Home
 * (owner ruling, 2026-12-02: "We don't need sources check out
 * in home"). This REPLACES SomeDownLinePositionTest: the
 * property that gate pinned — the line's position below
 * Continue Watching (the 1.4.0 relocation) — no longer exists,
 * because the line itself no longer exists on Home. The health
 * data behind it is NOT removed: SourceTestStore / SourceHealth
 * and their surfaces in Sources and Diagnostics are untouched;
 * only Home stops composing the line, and only Home's
 * partial-failure state (testResults / someSourcesDown) goes
 * with it. The all-sources-down BANNER (a different state —
 * every source down) stays on Home and is asserted present in
 * the source below.
 *
 * Two pins:
 *  - SOURCE: the production HomeScreen.kt contains no call to
 *    the line's composable, no someSourcesDown state, and none
 *    of the line's wording — while the all-down banner's
 *    wording is still there. (Source-scan precedent:
 *    AccentSettingsContractTest.)
 *  - COMPOSED: Home's flow as now shipped (the hero stage
 *    over a rows column of Continue Watching → rows — the
 *    stage shape since 1.8.0), composed from the production
 *    composables, contains neither the line's count text nor
 *    its Diagnostics link text.
 *
 * CI WIRING: hero-proof.yml enumerates its test classes
 * explicitly — this class must REPLACE SomeDownLinePositionTest
 * on its --tests line or it never runs (the 1.2.1 lesson).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class HomeNoSourceLineContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private inner class NullInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            val bmp = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.rgb(40, 90, 160))
            return coil.request.SuccessResult(
                drawable = android.graphics.drawable.BitmapDrawable(chain.request.context.resources, bmp),
                request = chain.request,
                dataSource = DataSource.MEMORY
            )
        }
    }

    @Before
    fun fakeCoil() {
        Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(NullInterceptor()) }
                .build()
        )
    }

    private fun sourceOf(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (candidate in listOf(File(dir, relative), File(dir, "app/$relative"))) {
                if (candidate.isFile) return candidate.readText()
            }
            dir = dir.parentFile
        }
        throw AssertionError("could not locate $relative from ${System.getProperty("user.dir")}")
    }

    @Test
    fun homeScreenSource_hasNoSomeSourcesDownLine() {
        val home = sourceOf("src/main/java/com/xanyme/app/ui/screens/HomeScreen.kt")
        assertFalse(
            "Home must not compose the some-sources-down line (owner ruling 2026-12-02)",
            home.contains("SomeSourcesDownLine(")
        )
        assertFalse(
            "Home must not carry the line's partial-failure state",
            home.contains("val someSourcesDown")
        )
        assertFalse(
            "Home must not carry the line's wording",
            home.contains("couldn't check")
        )
        assertFalse(
            "Home must not carry the line's Diagnostics link text",
            home.contains("See what they said")
        )
        // The all-sources-down banner is a different state and STAYS.
        assertTrue(
            "the all-sources-down banner must remain on Home",
            home.contains("Your sources aren't answering right now")
        )
    }

    private fun media(id: Int, title: String) = Media(
        id = id,
        title = MediaTitle(english = title),
        description = "A description.",
        coverImage = CoverImage(large = "fake://cover$id", extraLarge = "fake://cover$id"),
        bannerImage = "fake://banner",
        averageScore = 74,
        genres = listOf("Adventure"),
        episodes = 12,
        status = "RELEASING",
        format = "TV",
        seasonYear = 2026
    )

    @Test
    fun homeColumn_composesNoSourceLine() {
        val hero = media(1, "The Laid-Off Cheat-Granting Mage Enjoys a Relaxed Second Life")
        val rowItems = listOf(media(2, "Second Show"), media(3, "Third Show"), media(4, "Fourth Show"))
        val cwItems = rowItems.map {
            it to WatchProgress(key = "${it.id}:3", mediaId = it.id, episode = 3, positionMs = 300_000, durationMs = 1_440_000)
        }
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                // HomeScreen's flow as shipped in 1.8.0: the rows
                // column (seat spacer, Continue Watching, content
                // rows) with the hero composed as a fixed stage
                // sibling over it — and no source line anywhere
                // in the flow.
                Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item { Spacer(modifier = Modifier.height(406.dp)) }
                        item { Spacer(modifier = Modifier.height(32.dp)) }
                        item {
                            ContinueWatchingRow(
                                items = cwItems,
                                cardW = 180.dp, cardH = 270.dp, sidePad = 48.dp,
                                isTv = true,
                                onOpen = {}
                            )
                        }
                        item { Spacer(modifier = Modifier.height(32.dp)) }
                        item {
                            HomeRow("Trending Now", rowItems, 180.dp, 270.dp, 48.dp, true, onOpenDetails = {})
                        }
                        item { Spacer(modifier = Modifier.height(48.dp)) }
                    }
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
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2 sources couldn't check").assertDoesNotExist()
        composeRule.onNodeWithText("See what they said ›").assertDoesNotExist()
    }
}
