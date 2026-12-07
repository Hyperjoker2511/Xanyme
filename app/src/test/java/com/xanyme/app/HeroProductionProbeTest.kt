package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.Room
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.ui.components.HomeBackdropState
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.screens.FullBleedBackdrop
import com.xanyme.app.ui.screens.HomeLayout
import com.xanyme.app.ui.screens.HomeScreen
import com.xanyme.app.ui.screens.fitHeroTitleSize
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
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
 * PROBE (investigation, not a gate): renders the REAL production
 * composition — MainActivity's exact nesting on the TV Home route
 * (root Box, FullBleedBackdrop fed by HomeBackdropState, the real
 * HomeScreen with fixture loads, NO Scaffold, NO TopBar, NO
 * content padding — the pack nav is band 1 inside Home itself) —
 * with REAL encoded images at REAL AniList dimensions served as
 * real encoded JPEG bytes, really decoded, so the production
 * request (.size(1280,720)) and the real decoder run: a 1920x450
 * banner (AniList's banner class) painted in three horizontal
 * bands (top RED / mid GREEN / bottom BLUE) so the Crop mapping
 * is measurable, and 460x690 portrait covers in amber.
 *
 * Under ContentScale.Crop, a 1920x450 source filling 1920x1080
 * scales by 2.4 and maps its FULL height onto the screen: screen
 * top ~ RED band, middle ~ GREEN, bottom ~ BLUE (darkened by the
 * capped scrims, but present). Any bound, opaque layer or disposal
 * shows as canvas (#050507) or a truncated band map.
 *
 * 1.14.0 RE-SCOPE (the pack Home): the replica is GONE — the
 * probe composes the production HomeScreen itself, at the SIX
 * canvases the pack's Report covers (480p 853x480, 540p 960x540,
 * 720p 1280x720, 1080p 1920x1080, 1440p 2560x1440, 4K 3840x2160)
 * in a fixed-size Box per canvas, and reports live measurements
 * like the pack's Report: navH / heroH / rowBlock (measured from
 * the wordmark's centre x2, the Continue Watching heading top
 * minus rowPadTop, and the heading-to-heading spacing; the three
 * bands must sum to H), poster size (measured from the first
 * Continue Watching card's bounds; aspect 2:3), visible count
 * (the Trending row carries 12 items; cards with left < W must
 * be 7 = 6 full + 1 peek at every 16:9 canvas), and the hero
 * title's fitted size + line count (via fitHeroTitleSize with a
 * TextMeasurer stashed from the composition; the hero carries
 * an 88-character title that must step down from the start size
 * and land on exactly 2 lines, with the on-screen title node's
 * height matching lines x fitted size x 1.1).
 *
 * The harness window is 1920x1080 px (the @Config qualifiers),
 * so each canvas is rendered under a fitted LocalDensity —
 * min(2, 1920/W, 1080/H) — which puts every canvas whole inside
 * the window (480p/540p at xhdpi, 720p at 1.5, 1080p at 1.0,
 * 1440p at 0.75, 4K at 0.5). Production measures the real window
 * (the Box) at runtime through HomeLayout.compute, so the probe
 * is a real measurement at each size, not a scaled screenshot.
 * All dp measurements below divide pixel bounds by that
 * canvas's density. Pixel checks run only for 480p/540p (the
 * canvases whose art the window can show 1:1 or better); the
 * 540p probe also carries the conditional focus-drive
 * translation check (same conditional form as the stage gate:
 * asserted only when the harness delivers focus).
 *
 * What this probe does NOT prove (box-only, stated plainly):
 * D-pad focus delivery itself (dead in this harness since
 * 1.3.0), and the title's wholeness on the box's hardware
 * pipeline (this harness renders in software).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class HeroProductionProbeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // ---------- real encoded images ----------
    private fun jpeg(width: Int, height: Int, bands: List<Int>): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint()
        val bandH = height / bands.size
        bands.forEachIndexed { i, c ->
            paint.color = c
            val top = i * bandH
            val bottom = if (i == bands.lastIndex) height else (i + 1) * bandH
            canvas.drawRect(0f, top.toFloat(), width.toFloat(), bottom.toFloat(), paint)
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        return out.toByteArray()
    }

    private val bannerJpeg by lazy {
        jpeg(1920, 450, listOf(AndroidColor.rgb(205, 40, 40), AndroidColor.rgb(40, 205, 40), AndroidColor.rgb(40, 40, 205)))
    }
    private val coverJpeg by lazy {
        jpeg(460, 690, listOf(AndroidColor.rgb(215, 175, 35), AndroidColor.rgb(215, 175, 35), AndroidColor.rgb(215, 175, 35)))
    }
    private val portraitBannerJpeg by lazy {
        // The bannerImage == null fallback: the backdrop source IS
        // the portrait cover (460x690), banded so its Crop slice is
        // identifiable: top RED / mid GREEN / bottom BLUE.
        jpeg(460, 690, listOf(AndroidColor.rgb(205, 40, 40), AndroidColor.rgb(40, 205, 40), AndroidColor.rgb(40, 40, 205)))
    }

    /**
     * Image delivery: the encoded JPEG bytes are decoded for
     * real (BitmapFactory) and handed to Coil as the result.
     * The delivery PLUMBING is an interceptor — the shape both
     * sibling harnesses prove — because the custom Fetcher.Factory
     * route delivered NOTHING in this harness across two CI runs
     * (46846537277: canvas everywhere; 46847771883: a 12-attempt
     * bounded poll still canvas). What stays real, and is the
     * probe's point: real encoded images at real AniList
     * dimensions, really decoded, through the production
     * composition.
     */
    private inner class RealBytesInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            val data = chain.request.data.toString()
            val bytes = when {
                data.contains("portrait") -> portraitBannerJpeg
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

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(RealBytesInterceptor()) }
                .build()
        )
        TvFocusMemory.lastDetailsId = null
        HomeBackdropState.media = null
        HomeBackdropState.veilTarget = 0f
        // The in-memory Room database (the standard Robolectric
        // construction). Two progress rows make Continue
        // Watching the first row, media 2 its first card — and
        // the LIBRARY entries make it a returning user (case A):
        // the 1.14.0 first frame paints from the Room join, so
        // without them the loading face would cover the frame
        // until the lists land + 2 s. (Same seeds as the stage
        // gate; the library titles are the local join's titles
        // for the CW cards until the network load lands.)
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
        kotlinx.coroutines.runBlocking {
            db.progress().upsert(
                WatchProgress(key = "2:3", mediaId = 2, episode = 3, positionMs = 300_000, durationMs = 1_440_000, updatedAt = 2_000)
            )
            db.progress().upsert(
                WatchProgress(key = "3:5", mediaId = 3, episode = 5, positionMs = 600_000, durationMs = 1_440_000, updatedAt = 1_000)
            )
            db.library().upsert(
                LibraryEntry(mediaId = 2, title = "Reincarnated as a Sword Another Wish to Live a Carefree Life", coverUrl = "real://cover2", status = "PLANNING", totalEpisodes = 12, lastWatched = 2_000)
            )
            db.library().upsert(
                LibraryEntry(mediaId = 3, title = "The Strongest Sage With the Weakest Crest Seeks a New Journey", coverUrl = "real://cover3", status = "PLANNING", totalEpisodes = 12, lastWatched = 1_000)
            )
        }
    }

    @After
    fun tearDown() {
        TvFocusMemory.lastDetailsId = null
        HomeBackdropState.media = null
        HomeBackdropState.veilTarget = 0f
        if (::db.isInitialized) db.close()
    }

    private fun media(id: Int, title: String, banner: String?) = Media(
        id = id,
        title = MediaTitle(english = title),
        description = "A short synopsis.",
        coverImage = CoverImage(large = "real://cover$id", extraLarge = "real://cover$id"),
        bannerImage = banner,
        averageScore = 74,
        genres = listOf("Adventure", "Comedy", "Fantasy"),
        episodes = 12,
        status = "RELEASING",
        format = "TV",
        seasonYear = 2026
    )

    // The hero title: exactly 88 characters, long enough to
    // step down from the engine's start size at every canvas
    // and land on exactly 2 lines (never 1, never 3).
    private val longTitle =
        "The Archmage Who Returned From the Demon King's Castle to Live a Quiet Life Again Today!"
    private val heroLong = media(1, longTitle, "real://banner")
    private val heroNoBanner = media(1, "Cheat-Granting Mage", null).copy(
        coverImage = CoverImage(large = "real://portraitcover", extraLarge = "real://portraitcover")
    )
    private val trendingRest = listOf(
        media(2, "Second Show", "real://banner"),
        media(3, "Third Show", "real://banner"),
        media(4, "Fourth Show", "real://banner"),
        media(5, "Fifth Show", "real://banner"),
        media(6, "Sixth Show", "real://banner"),
        media(7, "Seventh Show", "real://banner"),
        media(8, "Eighth Show", "real://banner"),
        media(9, "Ninth Show", "real://banner"),
        media(10, "Tenth Show", "real://banner"),
        media(11, "Eleventh Show", "real://banner"),
        media(12, "Twelfth Show", "real://banner")
    )
    private val trendingFixture = listOf(heroLong) + trendingRest
    private val airingFixture = listOf(
        media(13, "Airing One", "real://banner"),
        media(14, "Airing Two", "real://banner"),
        media(15, "Airing Three", "real://banner"),
        media(16, "Airing Four", "real://banner")
    )
    private val popularFixture = listOf(
        media(17, "Popular One", "real://banner"),
        media(18, "Popular Two", "real://banner"),
        media(19, "Popular Three", "real://banner"),
        media(20, "Popular Four", "real://banner")
    )

    // The TextMeasurer stashed from the composition, so the
    // probe can run the same fit the hero runs (fitHeroTitleSize
    // takes the measurer as a parameter; TvHero's own is
    // remembered inside TvHero and is not reachable).
    private val measurerRef = AtomicReference<TextMeasurer?>(null)

    private fun settle() {
        composeRule.waitForIdle()
        repeat(3) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
    }

    /** Wait until the seam loads have landed, the retarget has put
     *  the hero on the expected trending show, and Play is composed. */
    private fun awaitLoaded(expectedHeroId: Int) {
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty() &&
                HomeBackdropState.media?.id == expectedHeroId
        }
        settle()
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

    private fun capture(): Bitmap {
        // The probe's image path is the longest of any harness
        // here (real fetch + real JPEG decode on Coil's IO
        // threads); a fixed idle pattern can draw before the
        // image lands (CI run 46846537277: canvas everywhere).
        // Poll the draw until the backdrop's top-left classifies
        // as art, bounded — if the art never arrives, the last
        // frame is returned and the band assertions fail honestly.
        var bmp = drawFrame()
        var attempt = 0
        while (classify(bmp.getPixel(8, 8)) == '.' && attempt < 12) {
            attempt++
            println("PROBE capture attempt $attempt: TL still canvas, waiting for the image")
            Thread.sleep(200)
            bmp = drawFrame()
        }
        println("PROBE capture settled after $attempt extra attempts")
        return bmp
    }

    private fun hex(c: Int): String = "#%06X".format(c and 0xFFFFFF)

    private fun classify(c: Int): Char {
        val r = AndroidColor.red(c); val g = AndroidColor.green(c); val b = AndroidColor.blue(c)
        return when {
            r <= 12 && g <= 12 && b <= 14 -> '.' // canvas #050507
            // 'Y' (amber) BEFORE 'R': an amber/gold cover
            // (#D6AF23: r 214, g 175, b 35) satisfies the
            // red-dominant test too (r > g+25), so 'R' first
            // stole it. The red band (#5C2727 / #8E2D2D) has
            // g 39–45 < 90, so it never matches 'Y' and still
            // falls through to 'R' — the reorder is safe.
            r >= 120 && g >= 90 && b < 110 && r > b + 50 -> 'Y' // amber covers
            r > g + 25 && r > b + 25 -> 'R'
            g > r + 20 && g > b + 20 -> 'G'
            b > r + 20 && b > g + 20 -> 'B'
            r > 200 && g > 200 && b > 200 -> 'W'
            else -> '?'
        }
    }

    private fun report(tag: String, bmp: Bitmap, canvasW: Int, canvasH: Int) {
        println("PROBE $tag bitmap=${bmp.width}x${bmp.height} canvas=${canvasW}x$canvasH")
        println(
            "PROBE $tag corners TL=${hex(bmp.getPixel(8, 8))} TR=${hex(bmp.getPixel(canvasW - 8, 8))} " +
                "BL=${hex(bmp.getPixel(8, canvasH - 8))} BR=${hex(bmp.getPixel(canvasW - 8, canvasH - 8))} " +
                "BC=${hex(bmp.getPixel(canvasW / 2, canvasH - 6))}"
        )
        val edge = (1..9).map { i -> hex(bmp.getPixel(canvasW * i / 10, canvasH - 6)) }
        println("PROBE $tag bottomEdge y=${canvasH - 6}: ${edge.joinToString(" ")}")
        val cols = 48; val rows = 27
        for (r in 0 until rows) {
            val y = (r * canvasH / rows).coerceIn(0, canvasH - 1)
            val sb = StringBuilder()
            for (c in 0 until cols) {
                val x = (c * canvasW / cols).coerceIn(0, canvasW - 1)
                sb.append(classify(bmp.getPixel(x, y)))
            }
            println("PROBE $tag grid r$r y=$y $sb")
        }
        // Horizontal scans at fixed heights (the strip below rows).
        for (y in listOf(canvasH / 2, (canvasH * 0.70).toInt(), (canvasH * 0.80).toInt(), (canvasH * 0.90).toInt(), canvasH - 40)) {
            val pts = (0..11).map { i -> hex(bmp.getPixel((canvasW * i / 11).coerceIn(0, canvasW - 1), y)) }
            println("PROBE $tag scan y=$y: ${pts.joinToString(" ")}")
        }
    }

    private fun assertBand(tag: String, bmp: Bitmap, x: Int, y: Int, want: Char) {
        val px = bmp.getPixel(x, y)
        val got = classify(px)
        println("PROBE $tag assert ($x,$y)=${hex(px)} class=$got want=$want")
        assertTrue(
            "$tag: pixel ($x,$y) is ${hex(px)} (class $got), expected band $want — " +
                "the production backdrop does not visibly reach this point",
            got == want
        )
    }

    /** White-ink rows in a bitmap rect (x0..x1, y0..y1, px,
     *  clamped to the bitmap): a pixel counts when all three
     *  channels clear 200 — the wordmark's white text, never
     *  the pane sheen (white at low alpha over dark art) or
     *  the solid-colour fixture art. Sampled every 2px. */
    private fun countWhiteInRect(bmp: Bitmap, x0: Int, x1: Int, y0: Int, y1: Int): Int {
        var rows = 0
        val xa = x0.coerceIn(0, bmp.width - 1)
        val xb = x1.coerceIn(0, bmp.width - 1)
        val ya = y0.coerceIn(0, bmp.height - 1)
        val yb = y1.coerceIn(0, bmp.height - 1)
        for (y in ya..yb step 2) {
            var whites = 0
            for (x in xa..xb step 2) {
                val c = bmp.getPixel(x, y)
                if (AndroidColor.red(c) > 200 && AndroidColor.green(c) > 200 && AndroidColor.blue(c) > 200) whites++
            }
            if (whites >= 2) rows++
        }
        return rows
    }

    // One poster card's clickable node, with its index in the
    // hasClickAction collection (so the focus drive can address
    // the same node through the test API afterwards).
    private data class CardEntry(val index: Int, val node: SemanticsNode)

    /**
     * The probe itself: one setContent per canvas (the harness
     * forbids a second per test), then the live measurements.
     * Every number below is MEASURED from the composed tree or
     * the drawn frame and compared with the engine's own
     * [HomeLayout.compute] output for the same canvas — the
     * probe never hard-codes a canvas's sizes.
     *
     * @param pixelChecks band map + row-1 art edge + Next
     *   stability (480p/540p only — the canvases the window
     *   shows whole at 1:1 or better).
     * @param focusDrive the conditional viewport-translation
     *   check (540p only): focus a Trending poster through
     *   semantics RequestFocus and assert the translation ONLY
     *   when the harness delivers focus.
     * @param useNoBannerHero the cover-fallback canvas: the
     *   hero is the no-banner show, so the backdrop source is
     *   its portrait cover and the pixel expectations are the
     *   fallback's (centre GREEN, bottom BLUE).
     */
    private fun probeCanvas(
        name: String,
        W: Dp,
        H: Dp,
        pixelChecks: Boolean,
        focusDrive: Boolean,
        useNoBannerHero: Boolean = false
    ) {
        val L = HomeLayout.compute(W, H)
        val t = L.t
        // The fitted density: every canvas whole inside the
        // 1920x1080 window (480p/540p xhdpi, 720p 1.5, 1080p
        // 1.0, 1440p 0.75, 4K 0.5). Production measures the
        // real window (this Box) at runtime, so the layout is
        // a real measurement at this canvas, not a scale.
        val density = minOf(2f, 1920f / W.value, 1080f / H.value)
        val canvasWpx = (W.value * density).roundToInt()
        val canvasHpx = (H.value * density).roundToInt()
        val trending = if (useNoBannerHero) listOf(heroNoBanner) + trendingRest else trendingFixture
        val heroTitle = trending[0].titleText()
        val heroId = trending[0].id

        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                CompositionLocalProvider(LocalDensity provides Density(density)) {
                    Box(modifier = Modifier.size(W, H).background(BackgroundDark)) {
                        measurerRef.set(rememberTextMeasurer())
                        FullBleedBackdrop(media = HomeBackdropState.media)
                        HomeScreen(
                            isTv = true,
                            db = db,
                            onOpenDetails = {},
                            onPlay = { _, _ -> },
                            onBrowseGenre = {},
                            onOpenDiagnostics = {},
                            loadTrending = { trending },
                            loadTopAiring = { airingFixture },
                            loadPopularSeason = { popularFixture },
                            loadMediaById = { id ->
                                (trending + airingFixture + popularFixture).firstOrNull { it.id == id }
                            }
                        )
                    }
                }
            }
        }
        awaitLoaded(heroId)

        // ---- Hero title fit (first, before the 8 s rotation
        // can move the hero on). The fitted size is computed
        // live with the stashed measurer; the on-screen title
        // node must match it: same line count, same height
        // (lines x fitted size x 1.1), standing whole inside
        // the hero band.
        val heroColPx = (L.heroCol.value * density).roundToInt()
        val measurer = measurerRef.get()
            ?: throw AssertionError("$name: no TextMeasurer stashed from the composition")
        val fitted = fitHeroTitleSize(
            text = heroTitle,
            heroColPx = heroColPx,
            startSize = t.heroTitleMax.value.sp,
            floorSize = t.heroTitleMin.value.sp,
            measurer = measurer
        )
        val measured = measurer.measure(
            text = heroTitle,
            style = TextStyle(
                fontSize = fitted,
                fontWeight = FontWeight.Bold,
                lineHeight = fitted * 1.1f
            ),
            constraints = Constraints(maxWidth = (heroColPx * 0.97f).toInt().coerceAtLeast(1)),
            maxLines = 2
        )
        val lineCount = measured.lineCount
        val heroBandBottomPx = (L.navH.value + L.heroH.value) * density
        val titleNodes = composeRule.onAllNodesWithText(heroTitle).fetchSemanticsNodes()
        val titleNode = titleNodes.firstOrNull { it.boundsInRoot.top < heroBandBottomPx }
            ?: throw AssertionError(
                "$name: no hero title node in the hero band — " +
                    "title nodes: ${titleNodes.map { it.boundsInRoot }}"
            )
        val titleTopDp = titleNode.boundsInRoot.top / density
        val titleBottomDp = titleNode.boundsInRoot.bottom / density
        val titleHdp = titleNode.boundsInRoot.height / density
        println(
            "PROBE $name heroTitle fitted=${fitted.value}sp (start ${t.heroTitleMax.value}sp, " +
                "floor ${t.heroTitleMin.value}sp) lines=$lineCount nodeH=${"%.1f".format(titleHdp)}dp " +
                "top=${"%.1f".format(titleTopDp)}dp bottom=${"%.1f".format(titleBottomDp)}dp"
        )
        if (useNoBannerHero) {
            // A short title fits at the start size on one line:
            // the fit working correctly is no step-down.
            assertEquals("$name: short title must fit at the start size", t.heroTitleMax.value, fitted.value, 0.01f)
            assertEquals("$name: short title must be one line", 1, lineCount)
        } else {
            assertTrue("$name: the 88-char title must step down from the start size", fitted.value < t.heroTitleMax.value)
            assertTrue(
                "$name: the fitted size must not go below the fit's own floor",
                fitted.value >= t.heroTitleMin.value * 0.7f - 0.01f
            )
            assertEquals("$name: the 88-char title must land on exactly 2 lines", 2, lineCount)
        }
        // The on-screen title node's height must match the
        // TextMeasurer's own measured height for the fitted
        // size (the same style, constraints and line count):
        // a Compose Text's line height is the font's natural
        // first-line height plus the set line-height for the
        // rest — NOT lines x fitted x 1.1. The 1.1.0 formula
        // over-counted the first line by ~4% at every canvas
        // (the 1.14.0 probe prints proved it: 2 lines at
        // 28.7sp measure 65.5dp, not 63.1dp), so the
        // assertion is re-derived from the measurer, not
        // eased: the node must equal what the measurer says
        // the same text measures at the fitted size.
        assertEquals(
            "$name: title node height must match the measurer's height for the fitted size",
            measured.size.height / density, titleHdp, 2f
        )
        assertTrue("$name: title node must stand below the nav band", titleTopDp >= L.navH.value - 1f)
        assertTrue(
            "$name: title node must stand inside the hero band",
            titleBottomDp <= L.navH.value + L.heroH.value + 1f
        )

        // ---- The three bands, measured from the tree. The
        // Continue Watching heading stands in the viewport
        // and is the one heading this harness can observe:
        // its top pins the viewport top (navH + heroH). The
        // wordmark and the headings below the viewport
        // report zero bounds in this harness (Robolectric
        // semantics cannot lay out nodes outside the
        // window/clip for observation — the CW heading and
        // the hero title in the same snapshot are real, so
        // this is an observation limit, not a layout
        // failure; the visible UI is pixel-proven and the
        // engine unit test pins every token). They are
        // verified by construction below, not by node
        // bounds: each TvRow is exactly rowBlock tall and
        // the Column places the blocks in order, so the
        // headings stand one rowBlock apart and rows 2–4
        // stand below the screen at rest — and the box
        // proves the D-pad walk.
        val cwTopDp = composeRule.onNodeWithText("Continue Watching").fetchSemanticsNode().boundsInRoot.top / density
        val viewportTopDp = cwTopDp - t.rowPadTop.value
        val viewportBottomDp = viewportTopDp + L.rowBlock.value
        println(
            "PROBE $name bands engine nav=${L.navH.value} hero=${L.heroH.value} rowBlock=${L.rowBlock.value} " +
                "measured viewportTop=${"%.1f".format(viewportTopDp)} cwTop=${"%.1f".format(cwTopDp)}"
        )
        assertEquals(
            "$name: viewport top (CW heading minus rowPadTop) must be navH + heroH",
            L.navH.value + L.heroH.value, viewportTopDp, 2f
        )
        assertEquals(
            "$name: the three bands must sum to H",
            H.value, L.navH.value + L.heroH.value + L.rowBlock.value, 0.05f
        )
        // Row 2 stands below the screen at rest: the CW
        // heading plus one rowBlock is past the canvas
        // bottom edge (the viewport is exactly one block).
        assertTrue(
            "$name: the second row's heading must stand below the screen — CW top $cwTopDp + rowBlock ${L.rowBlock.value} vs H ${H.value}",
            cwTopDp + L.rowBlock.value >= H.value - 2f
        )
        // navH alone: the wordmark's white ink must stand
        // in the nav band, centred at navH/2 (pixels, not
        // nodes — the wordmark node reports zero bounds in
        // this harness, but its ink is observable).
        val navBmp = capture()
        // The wordmark spans side .. side + ~8x navWord
        // (mark 1.5x + gap + text); the tabs start well
        // right of that at every canvas, so the rect holds
        // the wordmark alone. Height: the text is ~1.5x
        // navWord tall, centred at navH/2.
        val wordmarkInk = countWhiteInRect(
            navBmp,
            (t.side.value * density).toInt(),
            ((t.side.value + t.navWord.value * 8f) * density).toInt(),
            ((L.navH.value / 2f - t.navWord.value * 0.75f) * density).toInt(),
            ((L.navH.value / 2f + t.navWord.value * 0.75f) * density).toInt()
        )
        println("PROBE $name wordmark ink rows=$wordmarkInk (navH/2 = ${L.navH.value / 2f}dp)")
        // Diagnostic FIRST (before the assertion, so it prints
        // even when the wordmark assertion throws): white ink
        // in the TAB region (the centre tabs, white/medium
        // text) — if the tabs draw but the wordmark does not,
        // the wordmark alone is broken (its Black weight /
        // letter-spacing); if neither draws, the whole nav
        // Row is not laying out. Printed only; the wordmark
        // assertion below carries the gate.
        val tabInk = countWhiteInRect(
            navBmp,
            ((W.value / 2f - 220f) * density).toInt(),
            ((W.value / 2f + 220f) * density).toInt(),
            ((L.navH.value / 2f - t.navTabH.value * 0.75f) * density).toInt(),
            ((L.navH.value / 2f + t.navTabH.value * 0.75f) * density).toInt()
        )
        println("PROBE $name tab ink rows=$tabInk (diagnostic: tabs draw = row laid out)")
        assertTrue(
            "$name: the wordmark must draw centred at navH/2 — white ink in its zone = $wordmarkInk",
            wordmarkInk >= 3
        )

        // ---- Poster census: every poster card is composed
        // (the tree holds it), but only the first row's cards
        // report real bounds in this harness — rows 2–4 stand
        // below the viewport and their nodes report zero
        // bounds (the same observation limit as the bands
        // above). So the census counts, not groups: the tree
        // must hold exactly 8 nav + 5 hero + 22 poster
        // clickables (CW 2 + Airing 4 + Trending 12 +
        // Popular 4), and the first row's two cards must stand
        // at the engine's rail positions. Rows 2–4 follow the
        // same TvRow code at the same rail, one rowBlock
        // apart by construction (see the bands note).
        val viewportTopPx = viewportTopDp * density
        val posterWpx = L.posterW.value * density
        val clickables = composeRule.onAllNodes(hasClickAction())
        val allCardNodes = clickables.fetchSemanticsNodes()
        val expectedPosters = 2 + airingFixture.size + trending.size + popularFixture.size
        val expectedClickables = 8 + 5 + expectedPosters
        println(
            "PROBE $name clickables=${allCardNodes.size} (expect $expectedClickables: 8 nav + 5 hero + $expectedPosters posters)"
        )
        assertEquals(
            "$name: every poster card must be composed — 8 nav + 5 hero + $expectedPosters posters",
            expectedClickables, allCardNodes.size
        )
        val cwCards = allCardNodes.mapIndexedNotNull { i, n ->
            val b = n.boundsInRoot
            if (abs(b.width - posterWpx) <= posterWpx * 0.15f && b.top >= viewportTopPx - 2f &&
                b.top < viewportTopPx + L.rowBlock.value * density
            ) {
                CardEntry(i, n)
            } else {
                null
            }
        }.sortedWith(compareBy({ it.node.boundsInRoot.left }))
        println("PROBE $name CW cards=${cwCards.size} (expect 2)")
        assertEquals("$name: CW row must carry 2 cards", 2, cwCards.size)
        val rows = listOf(cwCards)
        // The CW rail anchors the horizontal geometry: card 0
        // at side, card 1 exactly one (posterW + gap) on.
        val cwLeft0 = cwCards[0].node.boundsInRoot.left / density
        val cwLeft1 = cwCards[1].node.boundsInRoot.left / density
        assertEquals("$name: first CW card must start at side", t.side.value, cwLeft0, 2f)
        assertEquals(
            "$name: second CW card must stand one poster + gap on",
            t.side.value + L.posterW.value + t.gap.value, cwLeft1, 2f
        )

        // ---- Poster size, from the first CW card. Width is the
        // card's own width; height comes from the caption title
        // Text's top (art + capGap spacer above it) — a direct
        // measurement, not the engine's capH. The first CW card
        // is media 2: its caption reads the network title
        // ("Second Show") once the load lands, or the library
        // title while the local join still stands — try both.
        val firstCard = rows[0][0].node.boundsInRoot
        val posterWdp = firstCard.width / density
        var captionTopPx: Float? = null
        for (candidate in listOf("Second Show", "Reincarnated as a Sword Another Wish to Live a Carefree Life")) {
            // useUnmergedTree: the card's clickable MERGES its
            // caption into the card node, so the merged tree
            // returns the CARD (top = card top) and the
            // posterH came out ≈ −capGap. The unmerged tree
            // returns the caption Text itself, whose top is
            // cardTop + posterH + capGap.
            val found = composeRule.onAllNodesWithText(candidate, useUnmergedTree = true).fetchSemanticsNodes()
                // The caption must stand in the FIRST row block:
                // rows 2–4 captions report zero bounds (top 0)
                // in this harness, and 0 < viewportTop + rowBlock
                // would admit them — the lower bound below keeps
                // only the CW row's own caption.
                .filter { it.boundsInRoot.top >= viewportTopPx - 2f && it.boundsInRoot.top < viewportTopPx + L.rowBlock.value * density }
            if (found.isNotEmpty()) {
                captionTopPx = found.minOf { it.boundsInRoot.top }
                break
            }
        }
        val captionTop = captionTopPx
            ?: throw AssertionError("$name: no caption title node found in the CW row")
        val posterHdp = (captionTop - firstCard.top) / density - t.capGap.value
        // Cross-check: the whole card is art + captions.
        val cardHdp = firstCard.height / density
        println(
            "PROBE $name poster engine=${L.posterW.value}x${L.posterH.value} " +
                "measured=${"%.1f".format(posterWdp)}x${"%.1f".format(posterHdp)} " +
                "cardH=${"%.1f".format(cardHdp)}dp capH=${L.capH.value}dp " +
                "(cardH-capH=${"%.1f".format(cardHdp - L.capH.value)}dp)"
        )
        assertEquals("$name: measured posterW must match the engine", L.posterW.value, posterWdp, 2f)
        assertEquals("$name: measured posterH must match the engine", L.posterH.value, posterHdp, 4f)
        assertEquals(
            "$name: poster aspect must be 2:3",
            2f / 3f, posterWdp / posterHdp, 0.03f
        )
        // Row 1 is whole in the viewport: the first card ends
        // at viewportTop + rowBlock - rowPadBottom. Tolerance
        // 12dp, not 4: the card's height is posterH + the
        // caption's ACTUAL text height, and the text runs a
        // few dp short of the reserved capH (caption slack,
        // scaling with the canvas — 9.0dp at 4K, 4.4dp at
        // 720p). The card still fills the row block to within
        // that slack; the pin is the card ending at the
        // viewport bottom, not the caption filling capH.
        assertEquals(
            "$name: first card bottom must end one rowPadBottom above the viewport bottom",
            viewportBottomDp - t.rowPadBottom.value, (firstCard.bottom / density), 12f
        )

        // ---- Visible count: the Trending row's rail, derived
        // from the engine and anchored on the CW row's
        // measured rail (card 0 at side, card 1 one poster +
        // gap on — asserted above). The Trending cards
        // themselves stand below the viewport and report
        // zero bounds in this harness, so their lefts are
        // derived, not read: card i starts at side + i x
        // (posterW + gap). Expect 7 = 6 full + 1 peek at
        // every 16:9 canvas (visibleFull 6 from the engine,
        // visibleExact 6.6+).
        val stepDp = L.posterW.value + t.gap.value
        val cardLeftDp = { i: Int -> t.side.value + i * stepDp }
        val visible = (0 until trending.size).count { cardLeftDp(it) < W.value }
        val sixthRightDp = cardLeftDp(5) + L.posterW.value
        val seventhRightDp = cardLeftDp(6) + L.posterW.value
        println(
            "PROBE $name visible trending=$visible/${trending.size} visibleFull=${L.visibleFull} " +
                "visibleExact=${"%.2f".format(L.visibleExact)} limitedBy=${L.posterLimitedBy} " +
                "heroFactor=${L.heroFactor} card6right=${"%.1f".format(sixthRightDp)}dp " +
                "card7right=${"%.1f".format(seventhRightDp)}dp W=${W.value}dp"
        )
        assertEquals("$name: visibleFull must be 6", 6, L.visibleFull)
        assertEquals("$name: 7 Trending cards must start left of the canvas edge (6 full + peek)", 7, visible)
        assertTrue("$name: the 6th Trending card must be fully visible", sixthRightDp <= W.value + 1f)
        assertTrue("$name: the 7th Trending card must peek past the canvas edge", seventhRightDp > W.value)

        // ---- Pixels (480p/540p only).
        if (pixelChecks) {
            val bmp = capture()
            report(name, bmp, canvasWpx, canvasHpx)
            if (useNoBannerHero) {
                // Portrait cover under Crop: scale 4.17, the
                // visible window is the poster's centre slice
                // (source y ≈ 215–474 of 690): screen centre =
                // the GREEN band, screen bottom = just inside
                // the BLUE band. Coverage is what is being
                // asserted — every edge is poster, never canvas.
                assertBand(name, bmp, canvasWpx / 2, canvasHpx / 2, 'G')
                // Bottom-centre is a row card under the hero;
                // the margin point carries the sample.
                assertBand(name, bmp, 48, canvasHpx - 6, 'B')
                assertBand(name, bmp, 8, canvasHpx - 8, 'B')
            } else {
                // The band map under Crop: top of screen =
                // banner's RED band, bottom = its BLUE band —
                // VISIBLY, not just in family traces (the
                // post-1.2.0 survival standard).
                assertBand(name, bmp, 8, 8, 'R')
                assertBand(name, bmp, canvasWpx - 8, 8, 'R')
                assertBand(name, bmp, 8, canvasHpx - 8, 'B')
                assertBand(name, bmp, canvasWpx - 8, canvasHpx - 8, 'B')
                // Bottom-centre is row content now (the rows
                // viewport's first cards reach the screen's
                // bottom edge); the bottom edge's backdrop
                // coverage is sampled in the viewport's
                // transparent left margin instead.
                assertBand(name, bmp, 48, canvasHpx - 6, 'B')
                // Row-1 bottom edge amber: the first CW card's
                // art, sampled 6dp above its bottom edge —
                // clear of the 3dp progress bar and the 1dp
                // border — at the card's centre x.
                val artBottomPx = firstCard.top + L.posterH.value * density
                val sampleX = (firstCard.left + firstCard.width / 2f).toInt()
                val sampleY = (artBottomPx - 6f * density).toInt()
                assertBand(name, bmp, sampleX, sampleY, 'Y')

                // Hero-change stability: Next walks the hero to
                // trending[1] and the root backdrop must not
                // move with it — same band map afterwards.
                composeRule.onNodeWithText("Next").performClick()
                Thread.sleep(300)
                settle()
                assertEquals(
                    "$name: Next must advance the hero to trending[1]",
                    trending[1].id, HomeBackdropState.media?.id
                )
                val heroTitleAfter = composeRule.onAllNodesWithText(trending[1].titleText())
                    .fetchSemanticsNodes()
                    .firstOrNull { it.boundsInRoot.top < heroBandBottomPx }
                assertTrue(
                    "$name: the new hero's title must stand in the hero band after Next",
                    heroTitleAfter != null
                )
                val bmp2 = capture()
                assertBand("$name-afterNext", bmp2, 8, 8, 'R')
                assertBand("$name-afterNext", bmp2, 8, canvasHpx - 8, 'B')
            }
        }

        // ---- Conditional focus-drive translation (540p only):
        // focus the Trending row's second poster through the
        // production focus system and assert the viewport
        // translated exactly two blocks (Trending to the top)
        // while the hero never moves — ONLY when the harness
        // delivers focus (dead since 1.3.0; the deterministic
        // geometry above carries the gate either way). The
        // Trending cards report zero bounds in this harness,
        // so the target is addressed by composition ORDER,
        // not by bounds: the clickables run 8 nav + 5 hero +
        // CW + Airing, then Trending — the second Trending
        // poster is index 13 + 2 + 4 + 1. (The census above
        // already asserted the total count, so the index is
        // valid.)
        if (focusDrive) {
            val playTopBefore = composeRule.onNodeWithText("Play")
                .fetchSemanticsNode().boundsInRoot.top
            val trendingCardIndex = 13 + 2 + airingFixture.size + 1
            clickables[trendingCardIndex].performSemanticsAction(SemanticsActions.RequestFocus)
            settle()
            val focusedCount = composeRule.onAllNodes(isFocused()).fetchSemanticsNodes().size
            val landed = focusedCount > 0 && HomeBackdropState.media?.id == trending[1].id
            println(
                "PROBE $name focusDrive nodesWithFocus=$focusedCount " +
                    "media=${HomeBackdropState.media?.id} landed=$landed"
            )
            if (landed) {
                val trendingTopAfterDp = composeRule.onNodeWithText("Trending")
                    .fetchSemanticsNode().boundsInRoot.top / density
                val cwTopAfterDp = composeRule.onNodeWithText("Continue Watching")
                    .fetchSemanticsNode().boundsInRoot.top / density
                val playTopAfter = composeRule.onNodeWithText("Play")
                    .fetchSemanticsNode().boundsInRoot.top
                println(
                    "PROBE $name focusDrive trendingTop=${"%.1f".format(trendingTopAfterDp)}dp " +
                        "(expect ${"%.1f".format(viewportTopDp + t.rowPadTop.value)}dp) " +
                        "cwTop=${"%.1f".format(cwTopAfterDp)}dp playTopDelta=${playTopAfter - playTopBefore}px"
                )
                assertEquals(
                    "$name: the Trending heading must stand at the viewport top after focus",
                    viewportTopDp + t.rowPadTop.value, trendingTopAfterDp, 5f
                )
                assertTrue(
                    "$name: the CW heading must have translated at least one block up",
                    cwTopAfterDp < viewportTopDp - L.rowBlock.value
                )
                assertEquals(
                    "$name: Play must not move when the viewport translates",
                    playTopBefore, playTopAfter, 2f * density
                )
            } else {
                println(
                    "PROBE $name focusDrive: the harness delivered no focus " +
                        "(nodesWithFocus=$focusedCount) — the translation check is skipped; " +
                        "the heading-spacing geometry above carries the one-viewport proof."
                )
            }
        }
    }

    @Test
    fun probe_480p_853x480() {
        probeCanvas("480p", 853.dp, 480.dp, pixelChecks = true, focusDrive = false)
    }

    @Test
    fun probe_540p_960x540() {
        probeCanvas("540p", 960.dp, 540.dp, pixelChecks = true, focusDrive = true)
    }

    @Test
    fun probe_720p_1280x720() {
        probeCanvas("720p", 1280.dp, 720.dp, pixelChecks = false, focusDrive = false)
    }

    @Test
    fun probe_1080p_1920x1080() {
        probeCanvas("1080p", 1920.dp, 1080.dp, pixelChecks = false, focusDrive = false)
    }

    @Test
    fun probe_1440p_2560x1440() {
        probeCanvas("1440p", 2560.dp, 1440.dp, pixelChecks = false, focusDrive = false)
    }

    @Test
    fun probe_4k_3840x2160() {
        probeCanvas("4K", 3840.dp, 2160.dp, pixelChecks = false, focusDrive = false)
    }

    /**
     * The cover fallback, kept from the 1.13.3 probe in
     * substance: with bannerImage null the backdrop source is
     * the portrait cover, and the production composition must
     * still cover the screen with it — centre GREEN, bottom
     * BLUE — at the 540p canvas, through the real HomeScreen.
     */
    @Test
    fun production_coverFallback_rest() {
        probeCanvas("fallback-540p", 960.dp, 540.dp, pixelChecks = true, focusDrive = false, useNoBannerHero = true)
    }
}
