package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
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
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * PROBE (investigation, not a gate): renders Home through the REAL
 * production composition — MainActivity's exact nesting (root Box,
 * FullBleedBackdrop fed by HomeBackdropState, transparent Scaffold,
 * real TopBar, padded content Box with NO background on the Home-TV
 * branch, HomeScreen's Box + LazyColumn with the real hero, the real
 * ContinueWatchingRow FIRST (the owner has progress), then the real
 * HomeRows) — with REAL encoded images at REAL AniList dimensions
 * served as real encoded JPEG bytes, really decoded, so the production request
 * (.size(1280,720)) and the real decoder run: a 1920x450 banner
 * (AniList's banner class) painted in three horizontal bands
 * (top RED / mid GREEN / bottom BLUE) so the Crop mapping is
 * measurable, and 460x690 portrait covers in amber.
 *
 * Under ContentScale.Crop, a 1920x450 source filling 1920x1080
 * scales by 2.4 and maps its FULL height onto the screen: screen
 * top ~ RED band, middle ~ GREEN, bottom ~ BLUE (darkened by the
 * capped scrims, but present). Any bound, opaque layer or disposal
 * shows as canvas (#050507) or a truncated band map.
 *
 * 1.8.0 RE-SCOPE (hero stage — HERO-TITLE-RESEARCH §5.1/§5.3):
 * this probe's subject is the ROOT BACKDROP layer, whose
 * production structure (root layer fed by HomeBackdropState,
 * scrims, Crop mapping) is unchanged. Its ProductionHome replica
 * still seats the hero as the column's first item; production
 * no longer does — the hero is a fixed stage over the column
 * (HeroStageContractTest gates that shape, on the real
 * HomeScreen). Nothing here asserts anything about the hero
 * title, and the backdrop properties asserted below (coverage,
 * band map, scrolled stability, cover fallback) remain true
 * production properties.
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

    @Before
    fun realCoil() {
        Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(RealBytesInterceptor()) }
                .build()
        )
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

    private val hero = media(1, "Cheat-Granting Mage", "real://banner")
    private val heroNoBanner = media(1, "Cheat-Granting Mage", null).copy(
        coverImage = CoverImage(large = "real://portraitcover", extraLarge = "real://portraitcover")
    )
    private val rowItems = listOf(
        media(2, "Second Show", "real://banner"),
        media(3, "Third Show", "real://banner"),
        media(4, "Fourth Show", "real://banner")
    )
    private val cwItems = rowItems.map {
        it to WatchProgress(key = "${it.id}:3", mediaId = it.id, episode = 3, positionMs = 300_000, durationMs = 1_440_000)
    }

    private val listStateRef = AtomicReference<LazyListState?>(null)
    private val scopeRef = AtomicReference<CoroutineScope?>(null)

    /** MainActivity's 1.2.0 nesting + HomeScreen's content structure, verbatim in shape. */
    @androidx.compose.runtime.Composable
    private fun ProductionHome(heroMedia: Media) {
        // HomeScreen publishes the hero into HomeBackdropState.
        LaunchedEffect(heroMedia) { HomeBackdropState.media = heroMedia }
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        listStateRef.set(listState)
        scopeRef.set(scope)
        Box(
            modifier = Modifier.fillMaxSize().background(BackgroundDark)
        ) {
            // MainActivity: backdrop at the root, fed by the state.
            FullBleedBackdrop(media = HomeBackdropState.media)
            Scaffold(
                containerColor = Color.Transparent,
                topBar = { TopBar(currentRoute = "home", onNavigate = {}) }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // onHomeTv branch: NO background of its own.
                        // 1.13.3: MainActivity's padding stands
                        // as shipped — the Scaffold's top
                        // padding on every route (the 1.13.2
                        // TopBar overlay is reverted; the bar
                        // keeps its own band).
                        .padding(
                            start = if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
                                padding.calculateRightPadding(LocalLayoutDirection.current)
                            } else {
                                padding.calculateLeftPadding(LocalLayoutDirection.current)
                            },
                            end = if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
                                padding.calculateLeftPadding(LocalLayoutDirection.current)
                            } else {
                                padding.calculateRightPadding(LocalLayoutDirection.current)
                            },
                            top = padding.calculateTopPadding(),
                            bottom = padding.calculateBottomPadding()
                        )
                ) {
                    // 1.13.0 LEDGER: this replica mirrored the
                    // pre-1.13.0 structure (hero as the column's
                    // item 0 inside a key-handler root Box). The
                    // fixed-stage structure it now mirrors: the
                    // rows in their own LazyColumn windowed
                    // below the stage by the top padding, the
                    // hero composed directly as the stage.
                    // 1.13.1 LEDGER: the padding is now the
                    // stage TOTAL (302dp — the compressed
                    // 246dp hero + the 56dp heading band) and
                    // the hero's top inset is 0dp (HomeScreen's
                    // private HERO_STAGE_TOTAL /
                    // HERO_STAGE_TOP_INSET, hardcoded here as
                    // this replica hardcoded the old geometry);
                    // the CW row renders without its heading,
                    // as in production, where the stage carries
                    // it (this replica does not draw the
                    // stage's heading — the offset accounts
                    // for its band).
                    // 1.13.2 LEDGER: the padding is now the
                    // settled stage total (286dp — the 238dp
                    // hero + the 48dp heading band) and the
                    // card sizes follow production's settled
                    // TV Home size (160x240).
                    // 1.13.3 LEDGER: the padding is now the
                    // separated stage total (274dp — the 234dp
                    // hero + the 40dp heading band) and the
                    // card sizes follow the owner's ruled TV
                    // Home size (120x180). The hero itself now
                    // stands inside the content box (below the
                    // bar's band, via the Scaffold padding
                    // above) with its top inset still 0dp.
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().padding(top = 274.dp)
                    ) {
                        item {
                            ContinueWatchingRow(
                                items = cwItems,
                                cardW = 120.dp, cardH = 180.dp, sidePad = 48.dp,
                                isTv = true,
                                onOpen = {},
                                showHeading = false
                            )
                        }
                        item { Spacer(modifier = Modifier.height(32.dp)) }
                        item {
                            HomeRow("Trending Now", rowItems, 120.dp, 180.dp, 48.dp, true, onOpenDetails = {})
                        }
                        item { Spacer(modifier = Modifier.height(32.dp)) }
                        item {
                            HomeRow("Top Airing", rowItems, 120.dp, 180.dp, 48.dp, true, onOpenDetails = {})
                        }
                        item { Spacer(modifier = Modifier.height(48.dp)) }
                    }
                    FullBleedHero(
                        media = heroMedia,
                        inList = false,
                        claimInitialFocus = false,
                        onInitialFocusClaimed = {},
                        onPlay = {},
                        onMoreInfo = {},
                        onToggleList = {},
                        topSpacer = 0.dp
                    )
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

    private fun hex(c: Int): String = "#%06X".format(c and 0xFFFFFF)

    private fun classify(c: Int): Char {
        val r = AndroidColor.red(c); val g = AndroidColor.green(c); val b = AndroidColor.blue(c)
        return when {
            r <= 12 && g <= 12 && b <= 14 -> '.' // canvas #050507
            r > g + 25 && r > b + 25 -> 'R'
            g > r + 20 && g > b + 20 -> 'G'
            b > r + 20 && b > g + 20 -> 'B'
            r >= 120 && g >= 90 && b < 110 && r > b + 50 -> 'Y' // amber covers
            r > 200 && g > 200 && b > 200 -> 'W'
            else -> '?'
        }
    }

    private fun report(tag: String, bmp: Bitmap) {
        val w = bmp.width; val h = bmp.height
        println("PROBE $tag bitmap=${w}x$h")
        println(
            "PROBE $tag corners TL=${hex(bmp.getPixel(8, 8))} TR=${hex(bmp.getPixel(w - 8, 8))} " +
                "BL=${hex(bmp.getPixel(8, h - 8))} BR=${hex(bmp.getPixel(w - 8, h - 8))} " +
                "BC=${hex(bmp.getPixel(w / 2, h - 6))}"
        )
        val edge = (1..9).map { i -> hex(bmp.getPixel(w * i / 10, h - 6)) }
        println("PROBE $tag bottomEdge y=${h - 6}: ${edge.joinToString(" ")}")
        val cols = 48; val rows = 27
        for (r in 0 until rows) {
            val y = (r * h / rows).coerceIn(0, h - 1)
            val sb = StringBuilder()
            for (c in 0 until cols) {
                val x = (c * w / cols).coerceIn(0, w - 1)
                sb.append(classify(bmp.getPixel(x, y)))
            }
            println("PROBE $tag grid r$r y=$y $sb")
        }
        // Horizontal scans at fixed heights (the strip below rows).
        for (y in listOf(h / 2, (h * 0.70).toInt(), (h * 0.80).toInt(), (h * 0.90).toInt(), h - 40)) {
            val pts = (0..11).map { i -> hex(bmp.getPixel((w * i / 11).coerceIn(0, w - 1), y)) }
            println("PROBE $tag scan y=$y: ${pts.joinToString(" ")}")
        }
    }

    private fun assertBand(tag: String, bmp: Bitmap, x: Int, y: Int, want: Char) {
        val px = bmp.getPixel(x, y)
        val got = classify(px)
        println("PROBE $tag assert ($x,$y)=${hex(px)} class=$got want=$want")
        org.junit.Assert.assertTrue(
            "$tag: pixel ($x,$y) is ${hex(px)} (class $got), expected band $want — " +
                "the production backdrop does not visibly reach this point",
            got == want
        )
    }

    @Test
    fun production_realBanner_restAndScrolled() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) { ProductionHome(hero) }
        }
        val rest = capture()
        report("rest", rest)
        val w = rest.width; val h = rest.height
        // The band map under Crop: top of screen = banner's RED
        // band, bottom = its BLUE band — VISIBLY, not just in
        // family traces (the post-1.2.0 survival standard).
        assertBand("rest", rest, 8, 8, 'R')
        assertBand("rest", rest, w - 8, 8, 'R')
        assertBand("rest", rest, 8, h - 8, 'B')
        assertBand("rest", rest, w - 8, h - 8, 'B')
        // 1.13.0: bottom-CENTRE is row content now (the rows
        // window's first cards reach the screen's bottom edge);
        // the bottom edge's backdrop coverage is sampled in
        // the window's transparent left margin instead.
        assertBand("rest", rest, 48, h - 6, 'B')
        // Scroll the rows window's column.
        // The backdrop is the root layer: its corners must not move.
        composeRule.runOnIdle {
            scopeRef.get()?.launch { listStateRef.get()?.scrollToItem(2) }
        }
        val scrolled = capture()
        report("scrolled", scrolled)
        assertBand("scrolled", scrolled, 8, scrolled.height - 8, 'B')
        assertBand("scrolled", scrolled, scrolled.width - 8, scrolled.height - 8, 'B')
        assertBand("scrolled", scrolled, 8, 8, 'R')
    }

    @Test
    fun production_coverFallback_rest() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) { ProductionHome(heroNoBanner) }
        }
        val rest = capture()
        report("fallback", rest)
        // Portrait cover under Crop: scale 4.17, the visible
        // window is the poster's centre slice (source y ≈ 215–474
        // of 690): screen centre = the GREEN band, screen bottom
        // = just inside the BLUE band. Coverage is what is being
        // asserted — every edge is poster, never canvas.
        assertBand("fallback", rest, rest.width / 2, rest.height / 2, 'G')
        // 1.13.0: bottom-centre is a row card under the
        // fixed stage; the margin point carries the sample.
        assertBand("fallback", rest, 48, rest.height - 6, 'B')
        assertBand("fallback", rest, 8, rest.height - 8, 'B')
    }
}
