package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.ui.components.HomeBackdropState
import com.xanyme.app.ui.screens.ContinueWatchingRow
import com.xanyme.app.ui.screens.FullBleedBackdrop
import com.xanyme.app.ui.screens.FullBleedHero
import com.xanyme.app.ui.screens.HomeRow
import com.xanyme.app.ui.screens.heroStickyTitle
import com.xanyme.app.ui.screens.heroTopDissolve
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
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
 * GATE for the Home top band (owner's two 1.5.0 box photos —
 * Death Note dark art, Overgeared BRIGHT blue art; his verdict:
 * "Just home Black ness on top", the only remaining 1.5.0
 * defect). The conviction, from the shipped code:
 *
 *  1. THE BLACK STRIP. Modifier.heroTopFade PAINTED a 96dp
 *     gradient of the page colour (#050507 at 0.98 alpha) over
 *     the LazyColumn's top, at full strength for any scroll
 *     past 56dp. The backdrop behind the (transparent) column
 *     is FIXED and alive, so the paint laid a near-opaque black
 *     strip over the artwork directly under the TopBar: on
 *     bright art a black band across the width, on dark art a
 *     solid black field at the top-left, and the hero title
 *     dissolved into that black — reading as glyphs sliced at
 *     the strip's edge — instead of into the picture.
 *  2. THE DOUBLING. The sticky title's in-ramp ran over scroll
 *     200→260dp while the hero title (220dp spacer + two 56dp
 *     lines = its glyph box ends 332dp into the item) was still
 *     mid-band: at 260dp its second line sits at column
 *     y 16–72dp, directly behind the sticky's glyph box, both
 *     starting at x=48dp. Two titles, one band, for the whole
 *     scroll window 200–332dp.
 *
 * The repair (Modifier.heroTopDissolve + the re-ramped
 * heroStickyTitle): the column's content alpha is MASKED over
 * the same 96dp (an offscreen layer + DstIn gradient) so
 * content melts into the backdrop art and nothing is painted;
 * the sticky's ramp starts at 332dp — the scroll at which the
 * hero title's bottom edge passes the viewport top — and
 * completes over 32dp. The owner's standard, asserted here as
 * pixel properties over BRIGHT art at the box's config
 * (960x540dp, xhdpi → 1920x1080px), at several scroll offsets:
 *
 *  - NO BLACK STRIP: band pixels clear of text (x=1600px) stay
 *    in the art family (blue ≥ 70, channel sum ≥ 200) at every
 *    offset. Before-numbers: the shipped paint reads
 *    ≈ (20,30,41) at (1600,170) for any scroll ≥ 120dp.
 *  - ONE TITLE: the sticky band [176,216]px carries no
 *    full-strength title ink at 200/260/320dp (the hero title
 *    is melting at ≤ 3/8 strength there; the sticky has not
 *    started) and carries the sticky's ink at 400dp. The
 *    shipped ramp had the sticky fully inked at 260 and 320dp.
 *  - MELT, NOT SLICE: samples inside the crossing title's own
 *    zone at 260dp are art or melted ink (channel sum ≥ 130),
 *    never the strip's near-black (shipped ≈ 86–115).
 *
 * The fixture banner is a bright sky (top band rgb(110,175,240)
 * — the Overgeared class) whose text-zone luma measures ≈ 115,
 * so the production veil stays ≈ 0: the harshest case for every
 * assertion (brightest art, starkest strip, thinnest cover).
 * The replica composes the production modifiers and screens in
 * MainActivity's nesting, following HeroTitleClipContractTest's
 * precedent; that class keeps the rest-state completeness proof
 * and the hand-over landmarks on the same real title.
 *
 * CI WIRING: hero-proof.yml enumerates its test classes
 * explicitly — this class must be added to its --tests list or
 * it never runs (the 1.2.1 lesson).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class HeroTopBandContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // --- Real encoded images: the probe's proven delivery, verbatim. ---
    private fun jpeg(width: Int, height: Int, bands: List<Int>): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = android.graphics.Paint()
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

    // Bright sky banner — the Overgeared class: a light-blue top
    // band (what the screen's top shows), deepening downward.
    private val bannerJpeg by lazy {
        jpeg(1920, 450, listOf(AndroidColor.rgb(110, 175, 240), AndroidColor.rgb(70, 140, 225), AndroidColor.rgb(45, 100, 200)))
    }
    private val coverJpeg by lazy {
        jpeg(460, 690, listOf(AndroidColor.rgb(215, 175, 35), AndroidColor.rgb(215, 175, 35), AndroidColor.rgb(215, 175, 35)))
    }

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
        description = "Rein, an enchanter, is suddenly expelled from his guild one day. " +
            "But instead of despairing, he declares he can do anything.",
        coverImage = CoverImage(large = "real://cover$id", extraLarge = "real://cover$id"),
        bannerImage = "real://banner",
        averageScore = 74,
        genres = listOf("Adventure", "Comedy", "Fantasy"),
        episodes = 12,
        status = "RELEASING",
        format = "TV",
        seasonYear = 2026
    )

    // The owner's actual hero title: wraps to exactly two lines
    // in the hero column — the production worst case for the
    // hand-over geometry (its glyph box ends 332dp into item 0).
    private val hero = media(1, "The Laid-Off Cheat-Granting Mage Enjoys a Relaxed Second Life")
    private val rowItems = listOf(media(2, "Second Show"), media(3, "Third Show"), media(4, "Fourth Show"))
    private val cwItems = rowItems.map {
        it to WatchProgress(key = "${it.id}:3", mediaId = it.id, episode = 3, positionMs = 300_000, durationMs = 1_440_000)
    }

    private val listStateRef = AtomicReference<LazyListState?>(null)
    private val scopeRef = AtomicReference<CoroutineScope?>(null)

    /** MainActivity's nesting + HomeScreen's structure, verbatim in shape (probe precedent). */
    @androidx.compose.runtime.Composable
    private fun ProductionHome() {
        LaunchedEffect(hero) { HomeBackdropState.media = hero }
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        listStateRef.set(listState)
        scopeRef.set(scope)
        Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
            FullBleedBackdrop(media = HomeBackdropState.media)
            Scaffold(
                containerColor = Color.Transparent,
                topBar = { TopBar(currentRoute = "home", onNavigate = {}) }
            ) { padding ->
                Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize()
                                .heroStickyTitle(listState, true, hero.titleText())
                                .heroTopDissolve(listState, true)
                        ) {
                            item {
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
                    }
                }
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
        var bmp = drawFrame()
        var attempt = 0
        while (classify(bmp.getPixel(8, 8)) == '.' && attempt < 12) {
            attempt++
            Thread.sleep(200)
            bmp = drawFrame()
        }
        println("TOPBAND capture settled after $attempt extra attempts")
        return bmp
    }

    private fun classify(c: Int): Char {
        val r = AndroidColor.red(c); val g = AndroidColor.green(c); val b = AndroidColor.blue(c)
        return when {
            r <= 12 && g <= 12 && b <= 14 -> '.'
            r > 200 && g > 200 && b > 200 -> 'W'
            r > g + 25 && r > b + 25 -> 'R'
            g > r + 20 && g > b + 20 -> 'G'
            b > r + 20 && b > g + 20 -> 'B'
            else -> '?'
        }
    }

    /** Rows in [y0, y1] carrying at least 4 white pixels across the title column (x 120–1000px). */
    private fun inkRows(bmp: Bitmap, y0: Int, y1: Int): Int {
        var rows = 0
        for (y in y0..y1 step 4) {
            var whites = 0
            for (x in 120..1000 step 8) {
                if (classify(bmp.getPixel(x, y)) == 'W') whites++
            }
            if (whites >= 4) rows++
        }
        return rows
    }

    private fun scrollToPx(px: Int) {
        composeRule.runOnIdle {
            scopeRef.get()?.launch { listStateRef.get()?.scrollToItem(0, px) }
        }
        val landed = composeRule.runOnIdle { listStateRef.get()?.firstVisibleItemScrollOffset ?: -1 }
        println("TOPBAND scroll px=$px landed=$landed")
        assertEquals("scroll must land at ${px}px for the measurement to mean anything", px, landed)
    }

    /** The band-zone pixel at (x, y) must read as ART (the bright sky through its scrims), never the strip. */
    private fun assertArtPixel(bmp: Bitmap, x: Int, y: Int, where: String) {
        val c = bmp.getPixel(x, y)
        val r = AndroidColor.red(c); val g = AndroidColor.green(c); val b = AndroidColor.blue(c)
        println("TOPBAND $where pixel ($x,$y) rgb=($r,$g,$b)")
        assertTrue(
            "$where: band pixel ($x,$y) rgb=($r,$g,$b) must stay ART — want blue >= 70 and channel sum >= 200; " +
                "the shipped page-colour paint reads ~(20,30,41) here",
            b >= 70 && (r + g + b) >= 200
        )
    }

    @Test
    fun rest_artReachesTop_stickyAbsent_titleComplete() {
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHome() } }
        val bmp = capture()
        // The dissolve is the identity at rest: bright art
        // reaches the band zone, undarkened by any strip.
        assertArtPixel(bmp, 1600, 170, "rest")
        // No sticky ink at rest — the band is the hero's own.
        val sticky = inkRows(bmp, 176, 216)
        println("TOPBAND rest sticky inkRows=$sticky")
        assertTrue("rest: sticky band [176,216] must be empty — ink rows = $sticky", sticky == 0)
        // The hero title renders complete over the bright art.
        val line1 = inkRows(bmp, 596, 680)
        val line2 = inkRows(bmp, 708, 792)
        println("TOPBAND rest inkRows line1=$line1 line2=$line2")
        assertTrue("rest: title line 1 must render complete — ink rows in [596,680] = $line1", line1 >= 2)
        assertTrue("rest: title line 2 must render — ink rows in [708,792] = $line2", line2 >= 2)
    }

    @Test
    fun brightArt_noBlackStrip_atEveryScroll() {
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHome() } }
        capture()
        // Sample the band where only backdrop lives (x=1600px —
        // right of the 62%-wide hero column, above every row at
        // these offsets) from just under the nav (170px) to the
        // band's lower reach (300px), at five scroll positions.
        for (px in listOf(240, 400, 520, 640, 800)) {
            scrollToPx(px)
            val bmp = capture()
            for (y in listOf(170, 200, 240, 300)) {
                assertArtPixel(bmp, 1600, y, "scrolled ${px}px")
            }
        }
    }

    @Test
    fun brightArt_oneTitleInBand_neverTwo() {
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHome() } }
        capture()
        // Through the whole crossing (200/260/320dp): the hero
        // title is melting at ≤ 3/8 strength in this band and
        // the sticky has not started (its ramp opens at 332dp) —
        // no full-strength title ink. The shipped ramp had the
        // sticky FULLY inked at 260 and 320dp, doubled over the
        // hero title's second line.
        for (px in listOf(400, 520, 640)) {
            scrollToPx(px)
            val bmp = capture()
            val ink = inkRows(bmp, 176, 216)
            println("TOPBAND handover ${px}px band inkRows=$ink")
            assertTrue(
                "scrolled ${px}px: the sticky band [176,216] must carry NO full-strength title ink yet — ink rows = $ink; " +
                    "two titles in the band is the convicted doubling",
                ink == 0
            )
        }
        // The hand-over completes: at 400dp the sticky is fully
        // in and the hero title is gone — exactly one title.
        scrollToPx(800)
        val bmp = capture()
        val ink = inkRows(bmp, 176, 216)
        println("TOPBAND settled 800px band inkRows=$ink")
        assertTrue(
            "scrolled 400dp: the sticky title must render in its band [176,216] — ink rows = $ink",
            ink >= 2
        )
    }

    @Test
    fun brightArt_titleMeltsIntoArt_notIntoBlack() {
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHome() } }
        capture()
        // 260dp (520px): the hero title's second line is mid-band
        // (column y 16–72dp). Samples inside its own zone — on
        // glyph ink or on the art between glyphs — must read as
        // art or melted ink, never the strip's near-black the
        // shipped paint laid over the same pixels (~86–115 sum).
        scrollToPx(520)
        val bmp = capture()
        for ((x, y) in listOf(700 to 190, 500 to 196)) {
            val c = bmp.getPixel(x, y)
            val r = AndroidColor.red(c); val g = AndroidColor.green(c); val b = AndroidColor.blue(c)
            println("TOPBAND melt pixel ($x,$y) rgb=($r,$g,$b)")
            assertTrue(
                "scrolled 260dp: title-zone pixel ($x,$y) rgb=($r,$g,$b) must be art or melted ink — " +
                    "want channel sum >= 130; the shipped fade dissolved the title into its black strip here",
                (r + g + b) >= 130
            )
        }
    }
}
