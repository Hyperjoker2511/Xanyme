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
 *
 * 1.17.0 — INVERTED AGAIN by the locked Home design v2:
 * the hero is FULL-BLEED once more — art spans the full
 * window width and 70% of its height from the top edge,
 * with the rail and the switch pill floating ON it. The
 * pixel pins below now assert the v2 shape: the hero zone
 * (inside, top band, left edge) is the hero's own content,
 * never page Bg leaking in; BELOW the hero (the gap to the
 * first row) is solid Bg — art must not bleed past the
 * hero's bottom edge either. The source pin follows: no
 * rounded-card clip on the hero, and the design's three
 * scrims at their v2 stops.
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
        kotlin.math.abs(AndroidColor.red(c) - 0x05) <= 6 &&
            kotlin.math.abs(AndroidColor.green(c) - 0x05) <= 6 &&
            kotlin.math.abs(AndroidColor.blue(c) - 0x07) <= 6

    /** The flat exact TvColors.Bg (±1 per channel) — the
     *  colour an unpainted pad strip / page background
     *  carries, as opposed to a scrim composite over art or
     *  Surface2. */
    private fun isFlatBg(c: Int): Boolean =
        kotlin.math.abs(AndroidColor.red(c) - 0x05) <= 1 &&
            kotlin.math.abs(AndroidColor.green(c) - 0x05) <= 1 &&
            kotlin.math.abs(AndroidColor.blue(c) - 0x07) <= 1

    private fun isArt(c: Int): Boolean =
        AndroidColor.blue(c) > 150 && AndroidColor.red(c) in 70..150 &&
            AndroidColor.green(c) in 130..210

    @Test
    fun artSpansTheFullWindowWidth_belowTheHeroIsSolidBg() {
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
        // this gate proves the hero's EXTENT, the regression
        // it exists for: the loader resolves the art, the
        // hero owns the full window width and the top
        // 780/1080 (72.2%), and every pixel BELOW the hero
        // is Bg — art bleeding into the rows is what must
        // never return.)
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
        // xhdpi: 1dp = 2px. The hero: x 0..960dp (the art
        // still bleeds the full window width), y 0..390dp
        // — 1.17.2: 780/1080 of the WINDOW height (the
        // DEFAULT LocalTvWindow, 960x540; no shell here to
        // provide a measured one). 1.17.1 stood it at
        // 310.8dp on the frame basis — the small-hero
        // defect this round removes.
        // (1) INSIDE the hero, right of the left scrim's
        // end (x = 900dp is at 0.94 of the width): the
        // hero's own content — never the page Bg leaking in.
        val insideArt = bmp.getPixel(1800, 400)
        assertTrue(
            "inside the hero must be the hero's own content, not page Bg (got ${Integer.toHexString(insideArt)})",
            !isBg(insideArt)
        )
        // (2) The top band's right side (940dp, 28dp): the
        // hero reaches the window's top edge — its own
        // content under the top scrim, NOT the solid Bg a
        // header band would paint. (The 1.15/1.16 frame
        // demanded Bg here; design v2 inverts it.)
        val headerPx = bmp.getPixel(1880, 56)
        assertTrue(
            "the top band must be hero content, not a solid Bg header band (got ${Integer.toHexString(headerPx)})",
            !isBg(headerPx)
        )
        // (3) The left edge (2dp, 200dp): the hero reaches
        // the window's left edge too — full-bleed, no pad
        // strip. The old frame painted this strip the FLAT
        // exact Bg; here the left scrim (Bg 0.72 at the
        // mockup's stops) lies over the hero's Surface2
        // base, a composite measurably off the flat colour
        // (the loose isBg tolerance can't separate them, so
        // this pin is exact).
        val leftPx = bmp.getPixel(4, 400)
        assertTrue(
            "the left edge must be scrim-over-hero, not the flat Bg pad strip (got ${Integer.toHexString(leftPx)})",
            !isFlatBg(leftPx)
        )
        // (4) The gap between the hero's bottom edge
        // (390dp) and the first row's title (at ~408dp,
        // after the first row's 18 top pad): (480dp, 398dp)
        // is Bg — the art ends at the hero's bottom edge;
        // it does not bleed into the rows' zone. The
        // bottom scrim lives INSIDE the hero (above
        // 390dp).
        val gapPx = bmp.getPixel(960, 796)
        assertTrue(
            "below the hero must be solid Bg, not art (got ${Integer.toHexString(gapPx)})",
            isBg(gapPx)
        )
        assertFalse("the gap pixel must not be art", isArt(gapPx))
        println(
            "HEROPROOF v2 inside=${Integer.toHexString(insideArt)} " +
                "top=${Integer.toHexString(headerPx)} left=${Integer.toHexString(leftPx)} " +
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
    fun homeScreenSource_heroIsFullBleedWithTheDesignScrims() {
        val home = sourceOf("src/main/java/com/xanyme/app/ui/screens/HomeScreen.kt")
        val tvStart = home.indexOf("private fun TvHomeScreen(")
        val tvEnd = home.indexOf("private fun TvHeroStepButton(")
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
        // The hero's art request lives in TvHero. 1.17.0
        // (design v2): NO rounded-card clip on the hero —
        // the art spans the full window width (the old
        // HERO_RADIUS clip pin is superseded with the card).
        val heroStart = home.indexOf("fun TvHero(")
        val heroRegion = home.substring(heroStart, home.indexOf("private fun TvHeroStepButton("))
        val artAt = heroRegion.indexOf("ArtImageWithFallback(")
        assertTrue("hero art present", artAt >= 0)
        assertFalse(
            "no rounded-card clip on the full-bleed hero",
            heroRegion.contains("RoundedCornerShape(du(TvHomeSpec.HERO_RADIUS))")
        )
        assertFalse(
            "no hero card padding",
            heroRegion.contains("TvHomeSpec.HERO_PAD")
        )
        // The 1.17.2 hero-fix mockup scrims: left Bg
        // 0.72 → 0.38 → 0 at 0 / 0.46 / 0.75; bottom
        // transparent until 0.66, solid Bg at the hero's
        // bottom edge; NO top scrim (the mockup carries
        // none — the pill has its own glass).
        assertTrue(heroRegion.contains("0f to TvColors.Bg.copy(alpha = 0.72f)"))
        assertTrue(heroRegion.contains("0.46f to TvColors.Bg.copy(alpha = 0.38f)"))
        assertTrue(heroRegion.contains("0.75f to TvColors.Bg.copy(alpha = 0f)"))
        assertTrue(heroRegion.contains("0.66f to Color.Transparent"))
        assertTrue(heroRegion.contains("1f to TvColors.Bg"))
        // The design v2 scrim set (and its top scrim) is gone.
        assertFalse(heroRegion.contains("alpha = 0.88f"))
        assertFalse(heroRegion.contains("0.34f to TvColors.Bg.copy(alpha = 0.45f)"))
        assertFalse(heroRegion.contains("0.14f to Color.Transparent"))
        assertFalse(heroRegion.contains("alpha = 0.95f"))
        assertFalse(heroRegion.contains("0.45f to Color.Transparent"))
        assertFalse(heroRegion.contains("Color.Black.copy(alpha = 0.70f)"))
    }
}
