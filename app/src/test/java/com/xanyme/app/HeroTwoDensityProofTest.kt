package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.room.Room
import coil.ImageLoader
import coil.intercept.Interceptor
import coil.decode.DataSource
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.screens.HomeScreen
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.tv.LocalTvSafeFrame
import com.xanyme.app.ui.tv.LocalTvScale
import com.xanyme.app.ui.tv.TvSafeFrame
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows

/**
 * The two-density hero proof (1.17.3). The owner's box
 * behaves like ~213dpi (an ~810dp-tall window) while every
 * earlier harness proof composed at the canonical 320dpi
 * (540dp) — and a hero sized from anything but a fraction
 * of the MEASURED window shrinks in exact proportion to
 * that difference (research verdict, 2026-12-09). One
 * density is not proof anymore: this base composes the
 * production TV Home at BOTH densities and asserts the
 * hero (tagged `tvHero`) stands at 72% ±2% of the actual
 * canvas height in each, with the first row's title below
 * the hero's bottom edge.
 *
 * The hero's height after 1.17.3 comes from TvHomeScreen's
 * own root BoxWithConstraints, so this composition
 * deliberately provides NO LocalTvWindow: the shell's
 * derived locals that Home still reads (scale, safe frame)
 * are provided from the config's window exactly as TvShell
 * derives them, and the hero must measure itself.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class HeroTwoDensityProofBase {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /** The config's window, in dp — what TvShell would measure. */
    abstract val windowWidthDp: Float
    abstract val windowHeightDp: Float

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

    private lateinit var db: AppDatabase

    private fun media(id: Int, title: String) = Media(
        id = id,
        title = MediaTitle(english = title),
        coverImage = CoverImage(large = "fake://cover$id", extraLarge = "fake://cover$id"),
        bannerImage = "fake://banner$id",
        averageScore = 74,
        genres = listOf("Adventure"),
        episodes = 12,
        status = "RELEASING",
        format = "TV",
        seasonYear = 2026
    )

    private val airingFixture = (1..8).map { media(100 + it, "Airing $it") }
    private val trendingFixture = listOf(media(201, "Trending 1"))

    @Before
    fun setUp() {
        coil.Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(NullInterceptor()) }
                .build()
        )
        TvFocusMemory.lastDetailsId = null
        TvFocusMemory.homeReturnId = null
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        TvFocusMemory.lastDetailsId = null
        TvFocusMemory.homeReturnId = null
        if (::db.isInitialized) db.close()
    }

    private fun settle() {
        composeRule.waitForIdle()
        repeat(3) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun heroStandsAt72PercentOfTheMeasuredWindow() {
        composeRule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
                CompositionLocalProvider(
                    LocalTvScale provides (windowHeightDp / 540f),
                    LocalTvSafeFrame provides TvSafeFrame.of(
                        windowWidthDp, windowHeightDp, 48f,
                        TvSafeFrame.FRAME_V_INSET_DP
                    )
                ) {
                    HomeScreen(
                        isTv = true,
                        db = db,
                        onOpenDetails = {},
                        onPlay = { _, _ -> },
                        onOpenDiagnostics = {},
                        loadTrending = { trendingFixture },
                        loadTopAiring = { airingFixture },
                        loadPopularSeason = { emptyList() },
                        loadUpcoming = { emptyList() },
                        loadRecommendations = { emptyList() },
                        loadGenre = { emptyList() },
                        loadMediaById = { id ->
                            (airingFixture + trendingFixture).firstOrNull { it.id == id }
                        }
                    )
                }
            }
        }
        composeRule.waitUntil(30_000) {
            composeRule.onAllNodesWithTag("tvHero").fetchSemanticsNodes().isNotEmpty()
        }
        settle()

        val hero = composeRule.onAllNodesWithTag("tvHero")[0]
            .fetchSemanticsNode().boundsInRoot
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val ratio = hero.height / root.height
        assertTrue(
            "hero must stand at 72% ±2% of the measured window at this density: " +
                "hero=${hero.height}px of root=${root.height}px (ratio $ratio, " +
                "window ${windowWidthDp}x${windowHeightDp}dp)",
            ratio in 0.7022f..0.7422f
        )
        // The first row follows the hero — its title never
        // rides up into the hero's box.
        val rowTitles = composeRule.onAllNodesWithText("Top Airing")
            .fetchSemanticsNodes()
        assertTrue("the first row's title must be composed", rowTitles.isNotEmpty())
        val rowTop = rowTitles.first().boundsInRoot.top
        assertTrue(
            "first row title ($rowTop) must sit at or below the hero's bottom (${hero.bottom})",
            rowTop >= hero.bottom - 2f
        )
    }
}

/** The canonical TV density: 1920×1080 px at 320dpi = 960×540dp. */
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class HeroDensity320ProofTest : HeroTwoDensityProofBase() {
    override val windowWidthDp = 960f
    override val windowHeightDp = 540f
}

/** The owner's box's class: 1920×1080 px at ~213dpi (tvdpi) = 1280×810dp. */
@Config(sdk = [30], qualifiers = "w1280dp-h810dp-tvdpi")
class HeroDensity213ProofTest : HeroTwoDensityProofBase() {
    override val windowWidthDp = 1280f
    override val windowHeightDp = 810f
}
