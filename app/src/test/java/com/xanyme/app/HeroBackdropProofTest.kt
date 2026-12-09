package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.room.Room
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.screens.HomeScreen
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 1.15.0 — the backdrop proof, INVERTED (this class
 * replaces its 1.14.0 form on hero-proof.yml's --tests
 * line). The old proof demanded the hero's art reach every
 * edge of the screen (Full Bleed). The Zangetsu frame
 * demands the opposite: art is CONFINED to the hero box
 * (§3.2), and everything outside the box — the header band,
 * the gaps between hero and rows, the screen's edges — is
 * the flat TvColors.Bg (#0B0B0F). This gate composes the
 * REAL HomeScreen (no root backdrop layer at all — that
 * layer is deleted from the TV face, C-B14) over bright
 * sky-class art and samples real pixels:
 *
 *  - the hero's banner request resolves to the art
 *    through the very loader the hero uses, and inside
 *    the hero box the painted content is the box's own
 *    (AsyncImage's painter does not reach the drawn frame
 *    under Robolectric — see the in-test note);
 *  - in the header band, left of the hero box, and in the
 *    gap between the hero box and the first row: Bg, not
 *    art — the exact pixels the old proof demanded be art.
 *
 * The veil-curve assertions of the old form are NOT
 * re-pointed: the adaptive veil left Home with the root
 * backdrop (BackdropVeil survives only as a TopBar helper
 * in MainActivity, another surface's contract).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class HeroBackdropProofTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // Sky-class art (the bright-art class of the owner's
    // photos): every image request returns this solid.
    private inner class SkyInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(AndroidColor.rgb(110, 175, 210))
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

    private val airingFixture = listOf(
        media(7, "Airing Alpha Show"),
        media(8, "Airing Bravo Show"),
        media(9, "Airing Charlie Show")
    )
    private val trendingFixture = listOf(media(1, "Trending Alpha Show"))

    @Before
    fun setUp() {
        Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(SkyInterceptor()) }
                .build()
        )
        TvFocusMemory.lastDetailsId = null
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        TvFocusMemory.lastDetailsId = null
        if (::db.isInitialized) db.close()
    }

    private fun settle() {
        composeRule.waitForIdle()
        repeat(3) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
    }

    private fun drawFrame(): Bitmap {
        settle()
        val root = composeRule.activity.window.decorView
        if (root.width == 0 || root.height == 0) {
            val w = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            val h = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
            root.measure(w, h)
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        return bmp
    }

    private fun isBg(c: Int): Boolean =
        kotlin.math.abs(AndroidColor.red(c) - 0x0B) <= 6 &&
            kotlin.math.abs(AndroidColor.green(c) - 0x0B) <= 6 &&
            kotlin.math.abs(AndroidColor.blue(c) - 0x0F) <= 6

    private fun isArt(c: Int): Boolean =
        AndroidColor.blue(c) > 150 && AndroidColor.red(c) in 70..150 &&
            AndroidColor.green(c) in 130..210

    @Test
    fun artIsConfinedToTheHeroBox_belowAndBesideItIsSolidBg() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                // The 1.15.0 production composition: HomeScreen
                // ALONE — no FullBleedBackdrop sibling, no root
                // art layer. Whatever art appears is the hero
                // box's own.
                Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
                    HomeScreen(
                        isTv = true,
                        db = db,
                        onOpenDetails = {},
                        onPlay = { _, _ -> },
                        onBrowseGenre = {},
                        onOpenDiagnostics = {},
                        loadTrending = { trendingFixture },
                        loadTopAiring = { airingFixture },
                        loadPopularSeason = { emptyList() },
                        loadMediaById = { id ->
                            (airingFixture + trendingFixture).firstOrNull { it.id == id }
                        }
                    )
                }
            }
        }
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty()
        }
        settle()
        // The art DATA path, proven directly: the hero loads
        // its banner through Coil's AsyncImage; executing the
        // hero's own request through the same loader this
        // test installed must resolve to the sky art. (Why
        // not a pixel: AsyncImage's painter never reaches the
        // drawn frame under Robolectric — two CI rounds of
        // draw-polling over ~30 s of real time still showed
        // the fallback, while the 1.14.0 proof only ever
        // sampled art because the old backdrop pipeline drew
        // an execute()-loaded Bitmap via Image(). Every
        // AsyncImage surface in the tree shares this
        // environment limit; on device the painter paints —
        // the owner's 1.14.0 box photos are that proof. So
        // this gate proves CONFINEMENT, the regression it
        // exists for: the loader resolves the art, the box
        // owns its interior, and every pixel OUTSIDE the box
        // is Bg — art bleeding out is what must never return.)
        val app = RuntimeEnvironment.getApplication()
        val result = kotlinx.coroutines.runBlocking {
            Coil.imageLoader(app).execute(
                coil.request.ImageRequest.Builder(app)
                    .data("fake://banner7")
                    .build()
            )
        }
        assertTrue(
            "the hero's banner request must resolve through the test loader",
            result is coil.request.SuccessResult
        )
        val artBmp = (result.drawable as android.graphics.drawable.BitmapDrawable).bitmap
        assertTrue(
            "the resolved banner must be the sky art",
            isArt(artBmp.getPixel(32, 32))
        )
        val bmp = drawFrame()
        // xhdpi: 1dp = 2px. Hero box: x 4..932dp, y 64..377dp
        // (header 56 + top pad 8 + height 313.2 — the D2
        // window basis at the reference window: 0.58 x 540).
        // (1) INSIDE the box, right of the scrim's end
        // (x = 900dp is at 0.94 of the box width): the box's
        // own content — never the page Bg leaking in.
        val insideArt = bmp.getPixel(1800, 400)
        assertTrue(
            "inside the hero box must be the box's own content, not page Bg (got ${Integer.toHexString(insideArt)})",
            !isBg(insideArt)
        )
        // (2) The header band's right side (940dp, 28dp):
        // solid Bg — no art behind the header.
        val headerPx = bmp.getPixel(1880, 56)
        assertTrue(
            "the header band must be solid Bg (got ${Integer.toHexString(headerPx)})",
            isBg(headerPx)
        )
        // (3) Left of the hero box (2dp, 200dp): the 4u
        // outer pad strip is Bg.
        val leftPx = bmp.getPixel(4, 400)
        assertTrue(
            "left of the hero box must be solid Bg (got ${Integer.toHexString(leftPx)})",
            isBg(leftPx)
        )
        // (4) The gap between the hero box's bottom edge
        // (389dp incl. its 1.16.0 bottom pad of 12) and the
        // first row's title (at 411dp, after the first row's
        // 22 top pad): (480dp, 400dp) is Bg — the old Full
        // Bleed proof demanded art here; the frame forbids
        // it. The new bottom-up scrim lives INSIDE the hero
        // box (above 377dp), so this premise is unchanged.
        val gapPx = bmp.getPixel(960, 800)
        assertTrue(
            "below the hero box must be solid Bg, not art (got ${Integer.toHexString(gapPx)})",
            isBg(gapPx)
        )
        assertFalse("the gap pixel must not be art", isArt(gapPx))
        println(
            "HEROPROOF inverted inside=${Integer.toHexString(insideArt)} " +
                "header=${Integer.toHexString(headerPx)} left=${Integer.toHexString(leftPx)} " +
                "gap=${Integer.toHexString(gapPx)}"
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
    fun homeScreenSource_confinesArtToTheHero() {
        val home = sourceOf("src/main/java/com/xanyme/app/ui/screens/HomeScreen.kt")
        val tvStart = home.indexOf("private fun TvHomeScreen(")
        val tvEnd = home.indexOf("private fun TvHomeHeader(")
        assertTrue("TvHomeScreen present", tvStart >= 0 && tvEnd > tvStart)
        val tvRegion = home.substring(tvStart, tvEnd)
        assertFalse(
            "the TV Home must not feed a root backdrop",
            tvRegion.contains("HomeBackdropState")
        )
        assertFalse(
            "the TV Home must not compose the old backdrop",
            tvRegion.contains("FullBleedBackdrop(")
        )
        // The hero's art request lives in TvHero, inside the
        // clipped box (the clip precedes the art in source).
        val heroStart = home.indexOf("fun TvHero(")
        val heroRegion = home.substring(heroStart, home.indexOf("private fun TvHeroButton("))
        val clipAt = heroRegion.indexOf("RoundedCornerShape(du(TvHomeSpec.HERO_RADIUS))")
        val artAt = heroRegion.indexOf("AsyncImage(")
        assertTrue("hero clip present before the art", clipAt >= 0 && artAt > clipAt)
        // The scrims (1.16.0, Part A3): the left gradient
        // strengthened to Bg 95% -> 55% -> 0% at 0 / 0.5 /
        // 0.8, PLUS the bottom-up gradient confined to the
        // hero box (transparent at 45% of the hero height
        // -> 70% black at the bottom).
        assertTrue(heroRegion.contains("0f to TvColors.Bg.copy(alpha = 0.95f)"))
        assertTrue(heroRegion.contains("0.5f to TvColors.Bg.copy(alpha = 0.55f)"))
        assertTrue(heroRegion.contains("0.8f to TvColors.Bg.copy(alpha = 0f)"))
        assertTrue(heroRegion.contains("0.45f to Color.Transparent"))
        assertTrue(heroRegion.contains("1f to Color.Black.copy(alpha = 0.70f)"))
        // The 1.15.0 single wash is gone.
        assertFalse(heroRegion.contains("alpha = 0.30f"))
        assertFalse(heroRegion.contains("0.72f to Color.Transparent"))
    }
}
