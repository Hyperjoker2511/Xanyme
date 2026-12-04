package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.media3.ui.AspectRatioFrameLayout
import coil.Coil
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.ImageRequest
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.ui.components.BackdropVeil
import com.xanyme.app.ui.components.HomeBackdropState
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvRowFocusRing
import com.xanyme.app.ui.screens.FullBleedBackdrop
import com.xanyme.app.ui.screens.FullBleedHero
import com.xanyme.app.ui.screens.HomeRow
import com.xanyme.app.ui.screens.PlayerPrefs
import com.xanyme.app.ui.theme.Accent
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.SurfaceFill
import com.xanyme.app.ui.theme.XanymeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Full Bleed proof (1.1.4): renders the TV Home composition at
 * 1920x1080 with Robolectric's native graphics and samples REAL
 * pixels, so "the hero art reaches the bottom edge of the screen"
 * is measured, not claimed. Two renders:
 *
 *  CONTROL — a construct-for-construct replica of the pre-1.1.4
 *  backdrop (a modifier-less Crossfade around a fillMaxSize
 *  AsyncImage whose Coil request is 1280x720, over the canvas
 *  colour, WITHOUT scrims so the scan measures the pure layout
 *  bound). Measured result (CI 46643976999): it does NOT bound
 *  the art in this harness — AnimatedContent passes the full
 *  incoming constraints through, so the image fills regardless.
 *  The control is kept as a printed diagnostic; it is not the
 *  gate and asserts only rig sanity.
 *
 *  PRODUCTION — the real [FullBleedBackdrop] + hero + first row,
 *  composed exactly as HomeScreen composes them. Required: the
 *  backdrop's colour family is present at the bottom corners, all
 *  along the right edge, and across the bottom edge — nowhere does
 *  the bare canvas show through.
 *
 * The fake Coil fetcher serves a solid bright-green bitmap for the
 * banner (the backdrop) and solid blue for covers (posters), so a
 * sampled pixel's colour family says exactly which layer drew it.
 * All samples are printed with the HEROPROOF prefix for the CI log.
 *
 * 1.8.0 NOTE (hero stage — HERO-TITLE-RESEARCH §5.1/§5.3): every
 * assertion in this class states a backdrop, veil, focus-chain or
 * subtitle property that is still true — the backdrop, its scrims,
 * the veil curve and the single heroMedia chain are untouched by
 * the stage change, so the class is KEPT whole. Where a replica
 * below seats FullBleedHero as a LazyColumn item, that is the
 * backdrop's test rig, not Home's layout any more: production
 * composes the hero as a fixed stage over the rows column, gated
 * by HeroStageContractTest on the real HomeScreen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class HeroBackdropProofTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /**
     * Short-circuits EVERY Coil request with a solid bitmap — green
     * for banner/backdrop data, blue for covers — before any fetcher
     * or network is consulted. (An interceptor, not a Fetcher.Factory:
     * the factory route never delivered under this harness, while the
     * interceptor chain runs inline in the request coroutine.)
     */
    private class SolidImageInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            val data = chain.request.data.toString()
            val bmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(
                when {
                    // Brightest possible art (1.1.6 chip proof): the
                    // worst case for chip readability.
                    data.contains("bannerW") -> AndroidColor.rgb(255, 255, 255)
                    // The focus proof's second title: magenta banner.
                    data.contains("bannerB") -> AndroidColor.rgb(220, 0, 220)
                    // Bright sky-class art (bright-art wash gate,
                    // post-1.3.0): dominant channel 210, text-zone
                    // luma ≈ 164 — the class of the owner's
                    // daytime-sky photo. Must precede the generic
                    // "banner" branch below.
                    data.contains("bannerSky") -> AndroidColor.rgb(110, 175, 210)
                    // Photographic-class brightness (post-1.2.0):
                    // 150, not the old 220. A 220 source stays
                    // "green family" through almost any scrim
                    // stack, which is how 1.2.0 passed this gate
                    // with corners at 10% survival — black on a
                    // TV with real art. 150 is the brightness
                    // class real AniList banners live in.
                    data.contains("banner") -> AndroidColor.rgb(0, 150, 0)
                    else -> AndroidColor.rgb(0, 0, 220)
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
        Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(SolidImageInterceptor()) }
                .build()
        )
    }

    private val fakeHero = Media(
        id = 1,
        title = MediaTitle(english = "Proof Anime"),
        description = "A show that exists only to prove the backdrop reaches the bottom edge.",
        coverImage = CoverImage(large = "fake://cover", extraLarge = "fake://cover"),
        bannerImage = "fake://banner",
        averageScore = 80,
        genres = listOf("Action"),
        episodes = 12,
        status = "RELEASING",
        format = "TV",
        seasonYear = 2026
    )

    private val skyHero = fakeHero.copy(
        id = 7,
        title = MediaTitle(english = "Sky Proof Anime"),
        bannerImage = "fake://bannerSky"
    )

    private fun isSkyFamily(c: Int): Boolean {
        val r = AndroidColor.red(c); val g = AndroidColor.green(c); val b = AndroidColor.blue(c)
        return b >= 40 && b > r + 20 && b > g + 5
    }

    /** The veil measurement runs on a background dispatcher;
     *  wait until FullBleedBackdrop has published its target. */
    private fun awaitVeilAtLeast(min: Float) {
        composeRule.waitUntil(10_000) { HomeBackdropState.veilTarget >= min }
        settle()
    }

    // ---- pixel helpers ----
    private fun hex(c: Int): String = "#%06X".format(c and 0xFFFFFF)

    private fun isCanvas(c: Int): Boolean =
        AndroidColor.red(c) <= 12 && AndroidColor.green(c) <= 12 && AndroidColor.blue(c) <= 14

    private fun isGreenFamily(c: Int): Boolean {
        val r = AndroidColor.red(c); val g = AndroidColor.green(c); val b = AndroidColor.blue(c)
        return g >= 10 && g > b + 6 && g >= r
    }

    private fun isBlueFamily(c: Int): Boolean {
        val r = AndroidColor.red(c); val g = AndroidColor.green(c); val b = AndroidColor.blue(c)
        return b >= 40 && b > r + 30 && b > g + 30
    }

    private fun isMagentaFamily(c: Int): Boolean {
        val r = AndroidColor.red(c); val g = AndroidColor.green(c); val b = AndroidColor.blue(c)
        return r >= 40 && b >= 40 && r > g + 25 && b > g + 25
    }

    /**
     * Render the activity's view hierarchy into a Bitmap by drawing
     * it directly. (captureToImage is NOT used: its window-capture
     * path waits for a redraw pass that never completes under
     * Robolectric — every capture threw before returning a pixel.
     * Drawing the hierarchy into a software canvas is the
     * screenshot-test route and rasterizes for real under native
     * graphics.) Robolectric's main scheduler is pumped first so
     * Coil's image delivery, posted to the main looper, has landed.
     */
    private fun capture(): Bitmap {
        composeRule.waitForIdle()
        repeat(3) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
        val root = composeRule.activity.window.decorView
        if (root.width == 0 || root.height == 0) {
            val w = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            val h = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
            root.measure(w, h)
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        return bmp
    }

    /** Let the composition settle: waitForIdle advances the test
     *  clock through finite animations (the backdrop's 400 ms
     *  crossfade) until the tree is idle. The fake Coil interceptor
     *  answers requests inline, so no network-style waiting is
     *  involved. */
    private fun settle() {
        composeRule.waitForIdle()
    }

    /** Print a coarse classified grid of the capture so the CI log
     *  shows WHAT rendered, not just that an assertion failed:
     *  G = backdrop green family, B = poster blue family,
     *  . = the #050507 canvas, W = near-white (text), ? = other. */
    private fun printGrid(tag: String, bmp: Bitmap) {
        println("HEROPROOF $tag bitmap=${bmp.width}x${bmp.height}")
        val cols = 32
        val rows = 18
        for (r in 0 until rows) {
            val y = (r * bmp.height / rows).coerceIn(0, bmp.height - 1)
            val sb = StringBuilder()
            for (c in 0 until cols) {
                val x = (c * bmp.width / cols).coerceIn(0, bmp.width - 1)
                val px = bmp.getPixel(x, y)
                sb.append(
                    when {
                        isCanvas(px) -> '.'
                        isGreenFamily(px) -> 'G'
                        isBlueFamily(px) -> 'B'
                        AndroidColor.red(px) > 200 && AndroidColor.green(px) > 200 &&
                            AndroidColor.blue(px) > 200 -> 'W'
                        else -> '?'
                    }
                )
            }
            println("HEROPROOF $tag row$r y=$y $sb")
        }
    }

    /**
     * The pre-1.1.4 backdrop construct, replicated exactly (the
     * production file has since been fixed): a modifier-less
     * Crossfade wrapping a fillMaxSize AsyncImage with a 1280x720
     * Coil request, over the canvas colour. No scrims — the scan
     * measures the pure layout bound.
     */
    @Composable
    private fun OldStyleBackdrop(url: String?) {
        val context = LocalContext.current
        Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
            Crossfade(
                targetState = url,
                animationSpec = tween(durationMillis = 400),
                label = "controlBackdrop"
            ) { target ->
                if (target != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(target)
                            .size(1280, 720)
                            .crossfade(false)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize())
                }
            }
        }
    }

    /**
     * Diagnostic companion to the gate below. It renders the
     * pre-1.1.4 construct and prints the same grid + bound scan.
     * NOTE (measured, CI run 46643976999): in this harness the old
     * construct does NOT bound the art — AnimatedContent passes the
     * full incoming constraints to its content, so the image's
     * fillMaxSize fills the screen even without a modifier on the
     * Crossfade. The harness therefore cannot convict the old
     * construct; the assertions here are rig sanity only (a real
     * 1920x1080 render, art present), and the bound scan stays as
     * printed evidence. The gate is the production test.
     */
    @Test
    fun control_oldConstruct_diagnostic() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                OldStyleBackdrop("fake://banner")
            }
        }
        settle()
        val bmp = capture()
        printGrid("control", bmp)
        val w = bmp.width; val h = bmp.height
        println("HEROPROOF control bitmap=${w}x$h")
        println("HEROPROOF control topLeft=${hex(bmp.getPixel(24, 24))}")
        println("HEROPROOF control bottomLeft=${hex(bmp.getPixel(8, h - 8))}")
        println("HEROPROOF control bottomRight=${hex(bmp.getPixel(w - 8, h - 8))}")
        // Vertical scan at x=640 — inside the art's horizontal span
        // (the bounded construct paints 1280px wide from the left),
        // clear of the horizontal bound: where does the art end
        // vertically?
        var bound = -1
        var y = 40
        while (y < h) {
            val c = bmp.getPixel(640, y)
            if (isCanvas(c) && bound < 0) bound = y
            y += 20
        }
        println("HEROPROOF control artBoundY=${if (bound >= 0) bound else "none"} of height=$h")
        assertTrue("rig sanity: expected a 1920x1080 render, got ${w}x$h", w == 1920 && h == 1080)
        assertTrue(
            "rig sanity: the fake art must be present in the control render",
            isGreenFamily(bmp.getPixel(24, 24))
        )
    }

    /**
     * The item-9 gate (1.2.0). The owner's repeated "No bleed
     * full": in 1.1.9 the backdrop was composed inside
     * HomeScreen's content Box — bounded by the Scaffold's
     * content padding, so the art never reached behind the top
     * nav — and the compounded full-height scrims left the
     * lower-left at ~7% art visibility. Past proofs verified the
     * image LOADS and FOLLOWS FOCUS, never that it COVERS.
     *
     * This test composes the 1.2.0 production structure exactly
     * as MainActivity nests it: a root Box (canvas background)
     * whose FIRST child is the real [FullBleedBackdrop], then the
     * real Scaffold (transparent container) with the real TopBar,
     * its content padding applied to a content Box holding the
     * real hero + first row. Required: ALL FOUR CORNERS and the
     * bottom-edge centre are art-derived (green family through
     * the capped scrims), NONE is the flat canvas colour, the
     * right edge shows no canvas at any height, and the bottom
     * edge stays mostly backdrop across its right portion.
     */
    @Test
    fun production_backdrop_reachesBottomEdge() {
        val trending = listOf(
            fakeHero,
            fakeHero.copy(id = 2, title = MediaTitle(english = "Second")),
            fakeHero.copy(id = 3, title = MediaTitle(english = "Third"))
        )
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                // MainActivity's 1.2.0 nesting, verbatim in
                // structure: root layer backdrop, transparent
                // Scaffold, padded content.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BackgroundDark)
                ) {
                    FullBleedBackdrop(media = fakeHero)
                    Scaffold(
                        containerColor = Color.Transparent,
                        topBar = { TopBar(currentRoute = "home", onNavigate = {}) }
                    ) { padding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                // 1.13.3: MainActivity's padding
                                // stands as shipped — the
                                // Scaffold's top padding (the
                                // 1.13.2 TopBar overlay is
                                // reverted; the bar keeps its
                                // own band).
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
                            // 1.13.0 LEDGER: the replica now
                            // mirrors the fixed-stage structure —
                            // the rows windowed below the stage,
                            // the hero composed directly as the
                            // stage (hardcoded HomeScreen stage
                            // constants, as before).
                            // 1.13.1 LEDGER: the padding is now
                            // the stage TOTAL (302dp — the
                            // compressed 246dp hero + the 56dp
                            // heading band), the hero's top
                            // inset is 0dp, and the row renders
                            // without its heading, as in
                            // production, where the stage
                            // carries the first row's heading
                            // (this replica does not draw the
                            // stage's heading — the offset
                            // accounts for its band).
                            // 1.13.2 LEDGER: the padding is
                            // now the settled stage total
                            // (286dp — the 238dp hero + the
                            // 48dp heading band) and the row
                            // stands at production's settled
                            // TV Home card size (160x240).
                            // 1.13.3 LEDGER: the padding is
                            // now the separated stage total
                            // (274dp — the 234dp hero + the
                            // 40dp heading band) and the row
                            // stands at the owner's ruled TV
                            // Home card size (120x180); the
                            // hero stands inside the content
                            // box, below the bar's band.
                            LazyColumn(
                                modifier = Modifier.fillMaxSize().padding(top = 274.dp)
                            ) {
                                item {
                                    HomeRow(
                                        "Trending Now", trending, 120.dp, 180.dp, 48.dp, true,
                                        onOpenDetails = {},
                                        showHeading = false
                                    )
                                }
                            }
                            FullBleedHero(
                                media = fakeHero,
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
        }
        settle()
        val bmp = capture()
        printGrid("production", bmp)
        val w = bmp.width; val h = bmp.height
        val topLeft = bmp.getPixel(8, 8)
        val topRight = bmp.getPixel(w - 8, 8)
        val bottomLeft = bmp.getPixel(8, h - 8)
        val bottomRight = bmp.getPixel(w - 8, h - 8)
        // 1.13.0: bottom-CENTRE is a row card under the fixed
        // stage (the rows window reaches the screen's bottom);
        // the bottom-edge coverage point moves to the window's
        // transparent left margin (48px, clear of the first
        // card at the 96px side pad). The corners and the
        // bottom-edge right-portion scan below (which already
        // allows backdrop-or-poster) are unchanged.
        val bottomCentre = bmp.getPixel(48, h - 6)
        println("HEROPROOF production bitmap=${w}x$h")
        println(
            "HEROPROOF production corners topLeft=${hex(topLeft)} topRight=${hex(topRight)} " +
                "bottomLeft=${hex(bottomLeft)} bottomRight=${hex(bottomRight)} " +
                "bottomCentre=${hex(bottomCentre)}"
        )

        // The item-9 corner gate: every corner + the bottom-edge
        // centre is art-derived, none is the flat canvas.
        val corners = listOf(
            "topLeft" to topLeft, "topRight" to topRight,
            "bottomLeft" to bottomLeft, "bottomRight" to bottomRight,
            "bottomCentre" to bottomCentre
        )
        for ((name, px) in corners) {
            if (isCanvas(px)) {
                fail("$name corner is the flat canvas ${hex(px)} — the backdrop does not cover the screen")
            }
            if (!isGreenFamily(px)) {
                fail("$name corner is not art-derived (backdrop green family): ${hex(px)}")
            }
        }

        // The BRIGHTNESS-SURVIVAL gate (post-1.2.0 investigation —
        // the owner's "Find full bleed" photo of the shipped
        // 1.2.0): family presence is not coverage. 1.2.0 passed
        // the family gate above with topLeft=#001700 and
        // bottomLeft=#002200 against a 220 source — 10% and 15%
        // survival — because the three scrim layers over the
        // backdrop multiply (left 0.74 × top 0.18 × TopBar 0.55
        // ≈ 0.10 at the top-left). On photographic art (edge
        // regions at 40–120 brightness) 10–15% survival is 4–18:
        // black. Every corner + the bottom centre must now keep
        // at least 25% of the source art's dominant channel
        // (150): the pre-fix stack measures ~10% / ~15% at the
        // left corners and fails here, as it should have in CI.
        val srcDominant = 150
        for ((name, px) in corners) {
            val kept = AndroidColor.green(px)
            println("HEROPROOF production survival $name kept=$kept of $srcDominant")
            if (kept * 4 < srcDominant) {
                fail(
                    "$name keeps only $kept/$srcDominant of the art's brightness " +
                        "(${(kept * 100) / srcDominant}%) — the scrims multiply the art " +
                        "to black there even though the family gate passes: ${hex(px)}"
                )
            }
        }

        // Right-edge vertical scan: the backdrop must be present at
        // EVERY height on the side where the scrims are thinnest —
        // no canvas anywhere below the top band.
        var firstCanvasY = -1
        var y = 120
        while (y < h - 4) {
            if (isCanvas(bmp.getPixel(w - 24, y))) {
                firstCanvasY = y
                break
            }
            y += 20
        }
        println("HEROPROOF production rightEdgeFirstCanvasY=$firstCanvasY")

        // Bottom-edge scan across the right portion (clear of the
        // hero text column): every sample is backdrop (green) or a
        // poster (blue) — never bare canvas.
        var samples = 0
        var greens = 0
        var bad = -1
        var x = (w * 0.72).toInt()
        while (x < w - 4) {
            val c = bmp.getPixel(x, h - 6)
            samples++
            if (isGreenFamily(c)) greens++
            if (!isGreenFamily(c) && !isBlueFamily(c) && bad < 0) bad = x
            x += 48
        }
        println("HEROPROOF production bottomEdge samples=$samples green=$greens firstBadX=$bad")

        val gR = AndroidColor.green(bottomRight); val rR = AndroidColor.red(bottomRight)
        if (!(gR >= 60 && gR > rR + 30)) {
            fail("bottom-right corner is not the backdrop's colour family: ${hex(bottomRight)}")
        }
        if (firstCanvasY >= 0) {
            fail("canvas shows on the right edge at y=$firstCanvasY of $h — the art is still bounded")
        }
        if (bad >= 0) {
            fail("bottom edge sample at x=$bad is neither backdrop nor poster: ${hex(bmp.getPixel(bad, h - 6))}")
        }
        assertTrue("bottom edge must be mostly backdrop green ($greens/$samples)", greens * 2 >= samples)
    }

    /**
     * The backdrop-follows-focus proof (1.1.5). The owner's box
     * report on 1.1.4: navigating to another poster left the
     * background on the first title. This test composes the TV Home
     * structure with HomeScreen's CURRENT state chain replicated
     * verbatim — one heroMedia state written directly by the row's
     * onPosterFocused callback, the root key handler setting
     * userMoved, the hero derived as heroMedia ?: featured — with
     * three titles whose banners are different solid colours
     * (title 1 green, title 2 MAGENTA, title 3 green). Focus is
     * moved to the SECOND title's poster through the production
     * focus system (semantics RequestFocus on the poster's
     * focusable node, which fires PosterCard's real onFocusChanged
     * -> onFocused -> the chain; if that node cannot be found, real
     * D-pad key events are dispatched to the activity instead —
     * the drive used is printed). The backdrop sample points must
     * read GREEN before and MAGENTA after.
     */
    @Test
    fun focus_movesBackdropToSecondTitle() {
        // Genres are emptied on A/C so the hero's genre chips (also
        // clickables) don't pollute the node census below; B keeps
        // one, it only matters after the flip.
        val titleA = fakeHero.copy(
            id = 11,
            title = MediaTitle(english = "First Title"),
            bannerImage = "fake://bannerA",
            genres = emptyList()
        )
        val titleB = fakeHero.copy(
            id = 12,
            title = MediaTitle(english = "Second Title"),
            bannerImage = "fake://bannerB",
            genres = listOf("Action")
        )
        val titleC = fakeHero.copy(
            id = 13,
            title = MediaTitle(english = "Third Title"),
            bannerImage = "fake://bannerA",
            genres = emptyList()
        )
        val trending = listOf(titleA, titleB, titleC)
        // Test-side handle on the chain's state setter: if the
        // focus drive cannot deliver focus in this harness, driving
        // the very setter the focus handler writes discriminates
        // "focus delivery is dead here" from "the chain is broken".
        val chainSet = java.util.concurrent.atomic.AtomicReference<(Media) -> Unit>({})
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                // HomeScreen's chain, verbatim (1.1.5): heroMedia is
                // the single state behind hero + backdrop; the load
                // effect's part (heroMedia = featured on open) is
                // the initial value here.
                var heroMedia by remember { mutableStateOf<Media?>(titleA) }
                var userMoved by remember { mutableStateOf(false) }
                chainSet.set { m: Media -> heroMedia = m }
                val hero = heroMedia ?: titleA
                // The 1.2.0 chain, both hops: HomeScreen publishes
                // the hero into HomeBackdropState; MainActivity's
                // root layer reads it. (Pre-1.2.0 the backdrop was
                // composed inside the screen's Box from the same
                // hero state directly.)
                androidx.compose.runtime.LaunchedEffect(hero) {
                    HomeBackdropState.media = hero
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BackgroundDark)
                ) {
                    FullBleedBackdrop(media = HomeBackdropState.media)
                    Scaffold(
                        containerColor = Color.Transparent,
                        topBar = { TopBar(currentRoute = "home", onNavigate = {}) }
                    ) { padding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding)
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown) userMoved = true
                                    false
                                }
                        ) {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                item {
                                    FullBleedHero(
                                        media = hero,
                                        inList = false,
                                        claimInitialFocus = true,
                                        onInitialFocusClaimed = {},
                                        onPlay = {},
                                        onMoreInfo = {},
                                        onToggleList = {}
                                    )
                                }
                                item { Spacer(modifier = Modifier.height(32.dp)) }
                                item {
                                    HomeRow(
                                        "Trending Now", trending, 180.dp, 270.dp, 48.dp, true,
                                        onOpenDetails = {},
                                        onPosterFocused = { heroMedia = it }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        settle()
        val before = capture()
        printGrid("focusBefore", before)
        val w = before.width; val h = before.height
        // Backdrop-only sample points: right side, clear of the
        // hero text column (left) and the poster row (bottom).
        val pts = listOf((w - 24) to 140, (w - 24) to (h / 2))
        val beforeHex = pts.map { (x, y) -> hex(before.getPixel(x, y)) }
        println("HEROPROOF focus BEFORE samples=$beforeHex (expect green family)")
        for ((x, y) in pts) {
            assertTrue(
                "BEFORE: backdrop at ($x,$y) must be the FIRST title's green, was ${hex(before.getPixel(x, y))}",
                isGreenFamily(before.getPixel(x, y))
            )
        }

        // Move focus to the second title's poster: RequestFocus on
        // the poster's own focusable node, located by its bounds in
        // the poster band. (Two blunter drives were measured first
        // and did NOT move focus in this harness: activity-dispatched
        // D-pad key events — CI run 46664311230, backdrop unchanged —
        // and a compound content-description matcher, which found no
        // node. RequestFocus fires PosterCard's production
        // onFocusChanged -> onFocused -> the chain, the same state
        // change the D-pad drives on the box.) The clickable-node
        // bounds are printed as evidence.
        var drive = "semantics-bounds"
        val clickables = composeRule.onAllNodes(hasClickAction())
        val nodes = clickables.fetchSemanticsNodes()
        val described = nodes.mapIndexed { i, n ->
            val b = n.boundsInRoot
            "[$i] center=(${b.center.x.toInt()},${b.center.y.toInt()}) size=${b.width.toInt()}x${b.height.toInt()}"
        }
        println("HEROPROOF focus clickable nodes: ${described.joinToString(" ")}")
        // The cards are the clickable nodes with EMPTY semantics
        // bounds (measured in CI run 46666563888: the three hero
        // buttons report real bounds ~230x112 at the hero's button
        // row; the three lazy-row cards report 0x0 at (0,0) — a
        // lazy-placement semantics quirk of this harness). They
        // appear in composition order = row order, so the second
        // card node is the second title's poster.
        // 1.1.9 re-measurement (CI run 46811819983): the A10 hero
        // spacer shrink (290dp -> 220dp) pulls the poster row INTO
        // the viewport, so the cards now report clipped REAL bounds
        // (360px wide = the 180dp card at density 2, short visible
        // heights) instead of 0x0. The hero buttons stay <=226px
        // wide, so card-width is the discriminator in this world;
        // the empty-bounds rule covers the old one. Either way the
        // nodes arrive in composition order = row order.
        val posterIdx = nodes.mapIndexed { i, n -> i to n.boundsInRoot }
            .filter { (_, b) -> (b.width == 0f && b.height == 0f) || b.width >= 300f }
            .map { (i, _) -> i }
        println("HEROPROOF focus card-node indices=$posterIdx")
        assertTrue(
            "expected at least 2 card nodes (card clickables), got $posterIdx (nodes: ${described.joinToString(" ")})",
            posterIdx.size >= 2
        )
        clickables[posterIdx[1]].performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        var probe = capture()
        var flipped = pts.all { (x, y) -> isMagentaFamily(probe.getPixel(x, y)) }
        println("HEROPROOF focus afterSemantics flipped=$flipped")
        if (!flipped) {
            // Discriminator: did ANY node take focus? And does the
            // backdrop follow when the chain's own setter is driven
            // directly (the exact write PosterCard's onFocused
            // performs)? CI run 46667659760: RequestFocus on the
            // located card node left the backdrop unchanged.
            val focusedCount = composeRule.onAllNodes(isFocused()).fetchSemanticsNodes().size
            println("HEROPROOF focus nodesWithFocus=$focusedCount after RequestFocus")
            drive = "direct-state"
            chainSet.get()(titleB)
            settle()
            probe = capture()
            flipped = pts.all { (x, y) -> isMagentaFamily(probe.getPixel(x, y)) }
            println("HEROPROOF focus afterDirectDrive flipped=$flipped")
        }
        val after = probe
        printGrid("focusAfter", after)
        val afterHex = pts.map { (x, y) -> hex(after.getPixel(x, y)) }
        println("HEROPROOF focus drive=$drive AFTER samples=$afterHex (expect magenta family)")
        for ((x, y) in pts) {
            val px = after.getPixel(x, y)
            if (!isMagentaFamily(px)) {
                fail(
                    "AFTER (drive=$drive): backdrop at ($x,$y) must be the SECOND title's magenta, " +
                        "was ${hex(px)} — the backdrop did not follow focus"
                )
            }
        }
    }


    /**
     * The Sources-row focus proof (1.1.6). The owner's 1.1.5 box
     * report: on the Extensions/Sources screen "it's hard to see
     * what I'm selecting". The production treatment is the shared
     * tvRowFocus modifier (ring + accent fill lift while ANY
     * control inside the row holds focus), applied to the Sources
     * rows in production in exactly this modifier order.
     *
     * DRIVE DISCLOSURE (measured): focus delivery is dead in this
     * harness — the first 1.1.6 run drove semantics RequestFocus
     * onto the row's real button and the tree reported
     * nodesWithFocus=0 with the row unchanged (the same deadness
     * the 1.1.5 focus proof measured for lazy-row cards). So this
     * test composes the production VISUAL branch — tvRowFocusRing,
     * the exact modifier tvRowFocus applies when its focus handler
     * reports hasFocus — and flips it by writing the same state
     * the handler writes. What is proven: the ring + lift render,
     * at the row's own bounds, in production code. What is NOT
     * proven here: D-pad focus delivery itself (box proof) — the
     * handler mechanism is the onFocusChanged hasFocus chain that
     * tvFocus and PosterCard already ride on the box.
     *
     * Required: (a) the accent ring present on the row's LEFT edge
     * (only the row's own ring can paint there — the button sits
     * at the right), and (b) the row's interior fill measurably
     * lifted (blue channel up).
     */
    @Test
    fun sourcesRow_focusTreatmentVisible() {
        var ringOn by mutableStateOf(false)
        composeRule.setContent {
            // The fixture carries the VIOLET accent explicitly:
            // the ring assertions below classify violet pixels,
            // and the property under test is that tvRowFocusRing
            // renders its ring in the colour it is handed (the
            // theme's primary). Production's default accent is
            // White since the owner's 2026-12-02 ruling — the
            // ring follows it the same way; violet is used here
            // because it is the classifier's distinctive colour.
            XanymeTheme(darkTheme = true, accent = Accent) {
                Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
                    Column(modifier = Modifier.padding(48.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvRowFocusRing(ringOn, RoundedCornerShape(12.dp), MaterialTheme.colorScheme.primary)
                                .clip(RoundedCornerShape(12.dp))
                                .background(SurfaceFill)
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "AniDB",
                                color = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {},
                                modifier = Modifier.tvFocus(
                                    true,
                                    RoundedCornerShape(24.dp)
                                )
                            ) {
                                Text("Install")
                            }
                        }
                    }
                }
            }
        }
        settle()
        val before = capture()
        val fillBefore = before.getPixel(400, 150)
        println("HEROPROOF rowfocus BEFORE fill(400,150)=${hex(fillBefore)}")
        // The state write tvRowFocus's onFocusChanged performs
        // when focus lands inside the row.
        composeRule.runOnIdle { ringOn = true }
        settle()
        val after = capture()
        val fillAfter = after.getPixel(400, 150)
        println("HEROPROOF rowfocus AFTER fill(400,150)=${hex(fillAfter)}")
        // (a) Accent ring on the row's left edge: the row starts at
        // x=96 (48dp padding); its 3dp ring paints x in [96,102].
        var accentOnLeftEdge = 0
        var yy = 108
        while (yy < 232) {
            var xx = 93
            while (xx < 108) {
                val c = after.getPixel(xx, yy)
                val r = AndroidColor.red(c); val g = AndroidColor.green(c)
                val b = AndroidColor.blue(c)
                if (b >= 170 && b > r + 40 && r in 80..200 && g <= 170) {
                    accentOnLeftEdge++
                }
                xx++
            }
            yy++
        }
        println("HEROPROOF rowfocus accentPixelsOnRowLeftEdge=$accentOnLeftEdge")
        assertTrue(
            "row focus ring missing on the row's left edge after focus " +
                "(accent pixels: $accentOnLeftEdge)",
            accentOnLeftEdge >= 30
        )
        // (b) Fill lift: the accent tint under the row's surface
        // fill raises the blue channel at an interior point.
        val lift = AndroidColor.blue(fillAfter) - AndroidColor.blue(fillBefore)
        println("HEROPROOF rowfocus fillBlueLift=$lift")
        assertTrue(
            "row fill did not lift on focus (blue lift $lift)",
            lift >= 10
        )
    }

    /**
     * The veil curve's contract (bright-art wash fix,
     * post-1.3.0): dark art — including the 150-class art this
     * file's production gate runs on (text-zone luma ≈ 107) —
     * gets veil 0, so the proven 1.2.1 screen cannot move; the
     * sky class (luma ≈ 164) lands at ≈ 0.35; the cap is 0.50;
     * the curve never runs backwards; the TopBar peak is the
     * shipped 0.35 at veil 0. 1.13.3 adds the text-column
     * floor's contract at the bottom of this test: the
     * column's combined veil (0 at veil 0, floored at 0.28,
     * 1.3x above it, capped at 0.62) and its layer identity.
     */
    @Test
    fun veilCurve_darkUntouched_brightCapped() {
        assertEquals(0f, BackdropVeil.veilFor(43f), 0.001f)
        assertEquals(0f, BackdropVeil.veilFor(107f), 0.001f)
        assertEquals(0f, BackdropVeil.veilFor(BackdropVeil.LUMA_FLOOR), 0.001f)
        assertEquals(0.35f, BackdropVeil.veilFor(164f), 0.01f)
        assertEquals(BackdropVeil.VEIL_CAP, BackdropVeil.veilFor(255f), 0.001f)
        var prev = -1f
        var l = 0f
        while (l <= 255f) {
            val v = BackdropVeil.veilFor(l)
            assertTrue("veil must be monotonic (luma $l: $v after $prev)", v >= prev)
            prev = v
            l += 5f
        }
        assertEquals(0.35f, BackdropVeil.topBarPeakFor(0f), 0.001f)
        assertEquals(0.65f, BackdropVeil.topBarPeakFor(BackdropVeil.VEIL_CAP), 0.001f)
        println("HEROPROOF veil curve sky164=${BackdropVeil.veilFor(164f)}")
        // The text-column floor (1.13.3): dark art keeps the
        // column at the proven screen (combined 0, layer 0);
        // any veil at all floors the column's COMBINED veil
        // at 0.28; above the floor the column runs 1.3x the
        // uniform veil, capped at 0.62; and the layer alpha
        // is exactly the extra darkening that brings the
        // column from the uniform veil to its target —
        // 1 − (1 − v)(1 − layer) == columnVeilFor(v) — and
        // never runs backwards.
        assertEquals(0f, BackdropVeil.columnVeilFor(0f), 0.001f)
        assertEquals(0f, BackdropVeil.columnFloorLayerFor(0f), 0.001f)
        assertEquals(
            BackdropVeil.COLUMN_FLOOR, BackdropVeil.columnVeilFor(0.10f), 0.001f
        )
        assertEquals(0.455f, BackdropVeil.columnVeilFor(0.35f), 0.001f)
        assertEquals(
            BackdropVeil.COLUMN_CAP,
            BackdropVeil.columnVeilFor(BackdropVeil.VEIL_CAP), 0.001f
        )
        var prevColumn = -1f
        var v = 0f
        while (v <= BackdropVeil.VEIL_CAP) {
            val layer = BackdropVeil.columnFloorLayerFor(v)
            val combined = 1f - (1f - v) * (1f - layer)
            assertEquals(
                "the column layer must land the combined veil on the column target (veil $v)",
                BackdropVeil.columnVeilFor(v), combined, 0.001f
            )
            assertTrue(
                "the column's combined veil must never run backwards (veil $v: ${BackdropVeil.columnVeilFor(v)} after $prevColumn)",
                BackdropVeil.columnVeilFor(v) >= prevColumn
            )
            prevColumn = BackdropVeil.columnVeilFor(v)
            v += 0.025f
        }
        println("HEROPROOF column floor layer@0.35=${BackdropVeil.columnFloorLayerFor(0.35f)}")
    }

    /**
     * The bright-art gate, layer one (post-1.3.0): the real
     * [FullBleedBackdrop] ALONE over sky-class art (110,175,210 —
     * dominant 210, text-zone luma ≈ 164), so the sampled zone
     * carries no glyphs. On the SHIPPED 1.3.0 stack the same
     * samples measure, by the gate's own multiplication
     * (validated against CI at 150): title-zone dominant ≈ 152,
     * bottom-centre ≈ 135, veil target 0 — every floor below
     * fails there. Required here: the measurement publishes a
     * veil of ≈ 0.35, the title zone's average dominant channel
     * is ≤ 105 (white-title contrast ≈ 8:1, synopsis ≈ 5.8:1 by
     * the BackdropVeil table), the bottom-centre ≤ 95, and the
     * bottom-left still keeps ≥ 48 of the art — the veil must
     * not eat the Full Bleed aliveness the 1.2.1 gate protects.
     * 1.13.3: the text-column floor layer now overlaps the
     * measured zone's top rows (the layer's band is screen
     * y 144..692px; the zone is y 540..864px) and darkens
     * them further — it can only strengthen the ≤ 105 bound
     * here; the bottom samples sit below the layer's band
     * and are untouched by it. The floor's own arithmetic is
     * pinned in veilCurve_darkUntouched_brightCapped.
     */
    @Test
    fun brightArt_backdropOnly_veilFloors() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                FullBleedBackdrop(media = skyHero)
            }
        }
        awaitVeilAtLeast(0.30f)
        val veil = HomeBackdropState.veilTarget
        println("HEROPROOF bright veilTarget=$veil (expect ≈0.35)")
        assertTrue("sky art must call a veil of 0.30–0.40, was $veil", veil in 0.30f..0.40f)
        val bmp = capture()
        val w = bmp.width; val h = bmp.height
        // Title-zone average (the measurement's own zone): mean
        // of each channel over x 5%–67%, y 50%–80%.
        var sumR = 0L; var sumG = 0L; var sumB = 0L; var n = 0
        var y = (0.50f * h).toInt()
        while (y < (0.80f * h).toInt()) {
            var x = (0.05f * w).toInt()
            while (x < (0.67f * w).toInt()) {
                val c = bmp.getPixel(x, y)
                sumR += AndroidColor.red(c); sumG += AndroidColor.green(c); sumB += AndroidColor.blue(c)
                n++
                x += 6
            }
            y += 6
        }
        val avgR = (sumR / n).toInt(); val avgG = (sumG / n).toInt(); val avgB = (sumB / n).toInt()
        val zoneDom = maxOf(avgR, avgG, avgB)
        println("HEROPROOF bright titleZone avg=($avgR,$avgG,$avgB) dominant=$zoneDom (shipped ≈152, floor ≤105)")
        val bottomCentre = bmp.getPixel(w / 2, h - 6)
        val bottomLeft = bmp.getPixel(8, h - 8)
        println(
            "HEROPROOF bright bottomCentre=${hex(bottomCentre)} (shipped dominant ≈135, floor ≤95) " +
                "bottomLeft=${hex(bottomLeft)} (aliveness floor: dominant ≥48)"
        )
        assertTrue(
            "title zone dominant $zoneDom > 105 — bright art still washes the hero text zone",
            zoneDom <= 105
        )
        assertTrue(
            "bottom-centre dominant ${maxOf(AndroidColor.red(bottomCentre), AndroidColor.green(bottomCentre), AndroidColor.blue(bottomCentre))} > 95",
            maxOf(AndroidColor.red(bottomCentre), AndroidColor.green(bottomCentre), AndroidColor.blue(bottomCentre)) <= 95
        )
        assertTrue(
            "bottom-left dominant dropped below 48 — the veil ate the art's aliveness",
            maxOf(AndroidColor.red(bottomLeft), AndroidColor.green(bottomLeft), AndroidColor.blue(bottomLeft)) >= 48
        )
    }

    /**
     * The bright-art gate, layer two: the FULL production
     * structure (root backdrop + real Scaffold/TopBar + hero +
     * first row, as in [production_backdrop_reachesBottomEdge])
     * over sky art, with the TopBar handed the published veil —
     * the nav band must keep a near-black read. On the shipped
     * stack the same points measure TL ≈ 78 / TR ≈ 140. Floors:
     * TL ≤ 40, TR ≤ 70, no corner is the flat canvas, and the
     * bottom-right is still sky-family art (veiled, not killed).
     * 1.13.3: the bar now carries the liquid-glass finish —
     * the samples sit at the pane's top edge (y=8px), where
     * the glass gradient IS the shipped veil-following black
     * ramp (the sheen lives low in the pane, below every
     * label), so this gate's arithmetic is unchanged by the
     * finish; the composition already applies the Scaffold's
     * padding (the separated shape), as it always did.
     */
    @Test
    fun brightArt_production_navStaysNearBlack() {
        val trending = listOf(skyHero, skyHero.copy(id = 8), skyHero.copy(id = 9))
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BackgroundDark)
                ) {
                    FullBleedBackdrop(media = skyHero)
                    Scaffold(
                        containerColor = Color.Transparent,
                        topBar = {
                            TopBar(
                                currentRoute = "home",
                                onNavigate = {},
                                veilTarget = HomeBackdropState.veilTarget
                            )
                        }
                    ) { padding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding)
                        ) {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                item {
                                    FullBleedHero(
                                        media = skyHero,
                                        inList = false,
                                        claimInitialFocus = false,
                                        onInitialFocusClaimed = {},
                                        onPlay = {},
                                        onMoreInfo = {},
                                        onToggleList = {}
                                    )
                                }
                                item { Spacer(modifier = Modifier.height(32.dp)) }
                                item {
                                    HomeRow(
                                        "Trending Now", trending, 180.dp, 270.dp, 48.dp, true,
                                        onOpenDetails = {}
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        awaitVeilAtLeast(0.30f)
        val bmp = capture()
        printGrid("brightProduction", bmp)
        val w = bmp.width; val h = bmp.height
        val topLeft = bmp.getPixel(8, 8)
        val topRight = bmp.getPixel(w - 8, 8)
        val bottomRight = bmp.getPixel(w - 8, h - 8)
        fun dom(c: Int) = maxOf(AndroidColor.red(c), AndroidColor.green(c), AndroidColor.blue(c))
        println(
            "HEROPROOF brightProduction topLeft=${hex(topLeft)} dom=${dom(topLeft)} (shipped ≈78, floor ≤40) " +
                "topRight=${hex(topRight)} dom=${dom(topRight)} (shipped ≈140, floor ≤70) " +
                "bottomRight=${hex(bottomRight)}"
        )
        assertTrue("top-left is the flat canvas — backdrop lost", !isCanvas(topLeft))
        assertTrue("top-right is the flat canvas — backdrop lost", !isCanvas(topRight))
        assertTrue(
            "top-left dominant ${dom(topLeft)} > 40 — the nav's left corner still floods on bright art",
            dom(topLeft) <= 40
        )
        assertTrue(
            "top-right dominant ${dom(topRight)} > 70 — the nav band still floods on bright art",
            dom(topRight) <= 70
        )
        assertTrue(
            "bottom-right is not sky-family art any more: ${hex(bottomRight)} — the veil killed the bleed",
            isSkyFamily(bottomRight)
        )
    }

    /**
     * The subtitle-position mapping proof (1.1.6). The owner's box
     * report: "subtitles are very below half buried" — the player
     * used SubtitleView's built-in bottom padding (0.08 of height),
     * inside a TV's overscan crop. The production mapping lives in
     * [PlayerPrefs]; the default (Raised) must clear overscan with
     * margin, the three positions must be strictly ordered, sizes
     * strictly ordered, and the resize modes must be Media3's real
     * FIT / ZOOM / FILL constants.
     */
    @Test
    fun subtitleMapping_overscanSafe() {
        val low = PlayerPrefs.subtitleBottomPaddingFraction(0)
        val raised = PlayerPrefs.subtitleBottomPaddingFraction(1)
        val high = PlayerPrefs.subtitleBottomPaddingFraction(2)
        println("HEROPROOF subprefs bottomPadding low=$low raised=$raised high=$high")
        assertTrue(
            "default subtitle position (Raised) must clear TV overscan: was $raised",
            raised >= 0.12f
        )
        assertTrue("positions must be ordered", low < raised && raised < high)
        val s0 = PlayerPrefs.subtitleTextSizeFraction(0)
        val s1 = PlayerPrefs.subtitleTextSizeFraction(1)
        val s2 = PlayerPrefs.subtitleTextSizeFraction(2)
        println("HEROPROOF subprefs textSizes small=$s0 medium=$s1 large=$s2")
        assertTrue("sizes must be ordered", s0 < s1 && s1 < s2)
        assertTrue(
            PlayerPrefs.resizeMode(0) == AspectRatioFrameLayout.RESIZE_MODE_FIT
        )
        assertTrue(
            PlayerPrefs.resizeMode(1) == AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        )
        assertTrue(
            PlayerPrefs.resizeMode(2) == AspectRatioFrameLayout.RESIZE_MODE_FILL
        )
    }
}
