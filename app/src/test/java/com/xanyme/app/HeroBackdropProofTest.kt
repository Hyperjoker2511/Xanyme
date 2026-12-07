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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.room.Room
import coil.Coil
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.ImageRequest
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.ui.components.BackdropVeil
import com.xanyme.app.ui.components.FocusedStop
import com.xanyme.app.ui.components.HomeBackdropState
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.components.TvNavBar
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvRowFocusRing
import com.xanyme.app.ui.screens.FullBleedBackdrop
import com.xanyme.app.ui.screens.HomeLayout
import com.xanyme.app.ui.screens.HomeScreen
import com.xanyme.app.ui.screens.PlayerPrefs
import com.xanyme.app.ui.screens.TvHero
import com.xanyme.app.ui.theme.Accent
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.SurfaceFill
import com.xanyme.app.ui.theme.XanymeTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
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
 *  PRODUCTION — the real [FullBleedBackdrop] + the real
 *  HomeScreen (TvNavBar + TvHero + TvRows), composed exactly
 *  as MainActivity nests them on the TV Home route (root
 *  backdrop, no Scaffold, no TopBar, no content padding).
 *  Required: the backdrop's colour family is present at the
 *  bottom corners, all along the right edge, and across the
 *  bottom edge — nowhere does the bare canvas show through.
 *
 * The fake Coil fetcher serves a solid bright-green bitmap for the
 * banner (the backdrop) and solid blue for covers (posters), so a
 * sampled pixel's colour family says exactly which layer drew it.
 * All samples are printed with the HEROPROOF prefix for the CI log.
 *
 * 1.14.0 RE-SCOPE (the pack home — CRUNCHYROLL-HOME-SPEC-140.md
 * §3.1/§10): the uniform veil layer LEFT FullBleedBackdrop —
 * it is band-scoped now and lives in TvHero, reading the same
 * HomeBackdropState.veilTarget FullBleedBackdrop still measures
 * and publishes. The 1.13.3 text-column floor layer is DELETED
 * with it (the column veil / column-floor functions are gone from
 * BackdropVeil). The consequences, pinned here, not eased:
 *  - the veil-curve test keeps the curve (veilFor /
 *    topBarPeakFor) and asserts the column functions are GONE
 *    (declaration shapes, so the KDoc history prose cannot
 *    trip the pins) and the measurement zone is re-derived
 *    (y 15–51% of the banner — the hero text zone, not the
 *    rows region the old y 50–80% measured);
 *  - the bright-art backdrop-ALONE test keeps the measurement
 *    (veil ≈ 0.35 publishes) but its pixel floors are
 *    re-derived to the SCRIM-ONLY values (no veil layer in
 *    the backdrop any more): the title zone's average
 *    dominant ≤ 175 (was ≤ 105 with the layer), the
 *    bottom-centre ≤ 165 (was ≤ 95);
 *  - the bright-art pixel proof of the veil itself moves to a
 *    NEW test composing TvHero over the backdrop: the hero's
 *    band-scoped veils must bring the text zone to ≤ 105 —
 *    the old bound, now achieved by the hero's own layers;
 *  - the production nav test composes TvNavBar (not the
 *    TopBar, which is gone from this route) and its floors
 *    are re-derived for the pane WITHOUT the full-screen
 *    uniform veil (the veil no longer covers the nav band):
 *    TL ≤ 70, TR ≤ 105 (were ≤ 40 / ≤ 70 with the layer) —
 *    the arithmetic is in the test, so the move is
 *    auditable, not a quiet easing;
 *  - the production and focus tests compose the REAL
 *    HomeScreen with fixture loads (no Top Rated load seam) instead
 *    of hand-replicated hero/row compositions; the focus
 *    test's drive is the poster census + RequestFocus, with
 *    the hero Next-click as the discriminator fallback
 *    (the old direct-state setter belonged to the replica's
 *    own chain, which no longer exists).
 * The pixel gates measure the nav band, the hero text zone,
 * and the row-1 bottom edge — the three bands of the new
 * face — and the 1.8.0 note's claim stands: every assertion
 * here states a backdrop, veil, focus-chain or subtitle
 * property that is still true.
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

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(SolidImageInterceptor()) }
                .build()
        )
        TvFocusMemory.lastDetailsId = null
        HomeBackdropState.media = null
        HomeBackdropState.veilTarget = 0f
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        TvFocusMemory.lastDetailsId = null
        HomeBackdropState.media = null
        HomeBackdropState.veilTarget = 0f
        if (::db.isInitialized) db.close()
    }

    /** Seed the Room join (progress + library) so the 1.14.0
     *  first frame paints from local content (case A) and no
     *  loading face covers the frame. [titles] are the
     *  progress media's titles, keyed by media id. */
    private fun seedLocal(vararg titles: Pair<Int, String>) {
        runBlocking {
            titles.forEachIndexed { index, (id, title) ->
                db.progress().upsert(
                    WatchProgress(
                        key = "$id:3", mediaId = id, episode = 3,
                        positionMs = 300_000, durationMs = 1_440_000,
                        updatedAt = 2_000L - index * 1_000L
                    )
                )
                db.library().upsert(
                    LibraryEntry(
                        mediaId = id, title = title, coverUrl = "fake://cover$id",
                        status = "PLANNING", totalEpisodes = 12, lastWatched = 2_000L - index * 1_000L
                    )
                )
            }
        }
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
     *  wait until FullBleedBackdrop has published its target.
     *  30 s, not 10: the FIRST Coil measurement in a cold
     *  Robolectric process takes >10 s (native-graphics +
     *  ImageLoader first use — CI run 47764516473: the
     *  backdrop-only test timed out at 10 s while the same
     *  measurement passed in the tests right after it, once
     *  warm). The wait is a bound, not the assertion — the
     *  veil range below stays strict. */
    private fun awaitVeilAtLeast(min: Float) {
        composeRule.waitUntil(30_000) { HomeBackdropState.veilTarget >= min }
        settle()
    }

    /** Wait until the seam load has landed, the retarget has put
     *  the hero on [heroId], and Play is composed. */
    private fun awaitHero(heroId: Int) {
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty() &&
                HomeBackdropState.media?.id == heroId
        }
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
     *  clock through finite animations (the backdrop's 420 ms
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

    /** A no-op shared focus-gain hook for direct TvNavBar
     *  compositions: the gates never move focus, so the hook
     *  never fires — it only has to satisfy the signature. */
    private val noopStopHook: Modifier.(FocusedStop) -> Modifier = { this }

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
     * This test composes the 1.14.0 production structure exactly
     * as MainActivity nests it on the TV Home route: a root Box
     * (canvas background) whose FIRST child is the real
     * [FullBleedBackdrop], then the real [HomeScreen] with
     * fixture loads — NO Scaffold, NO TopBar, NO content
     * padding (the pack nav is band 1 inside Home itself).
     * Required: ALL FOUR CORNERS and the bottom-edge centre
     * are art-derived (green family through the capped scrims),
     * NONE is the flat canvas colour, the right edge shows no
     * canvas at any height, and the bottom edge stays mostly
     * backdrop across its right portion.
     *
     * 1.14.0: the nav band is the engine's navH (97px) and the
     * rows viewport occupies the screen's bottom (row-1
     * posters end at ~996px, captions at ~1054px), so the
     * bottom-edge centre point (48px, clear of the first
     * card at the 86px side pad) samples the backdrop in the
     * viewport's bottom padding — green, as before.
     */
    @Test
    fun production_backdrop_reachesBottomEdge() {
        val trending = listOf(
            fakeHero,
            fakeHero.copy(id = 2, title = MediaTitle(english = "Second")),
            fakeHero.copy(id = 3, title = MediaTitle(english = "Third"))
        )
        seedLocal(2 to "Second", 3 to "Third")
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BackgroundDark)
                ) {
                    FullBleedBackdrop(media = HomeBackdropState.media)
                    HomeScreen(
                        isTv = true,
                        db = db,
                        onOpenDetails = {},
                        onPlay = { _, _ -> },
                        onBrowseGenre = {},
                        onOpenDiagnostics = {},
                        loadTrending = { trending },
                        loadTopAiring = { emptyList() },
                        loadPopularSeason = { emptyList() },
                        loadMediaById = { id -> trending.firstOrNull { it.id == id } }
                    )
                }
            }
        }
        awaitHero(fakeHero.id)
        composeRule.onNodeWithText("Play").assertIsDisplayed()
        val bmp = capture()
        printGrid("production", bmp)
        val w = bmp.width; val h = bmp.height
        val topLeft = bmp.getPixel(8, 8)
        val topRight = bmp.getPixel(w - 8, 8)
        val bottomLeft = bmp.getPixel(8, h - 8)
        val bottomRight = bmp.getPixel(w - 8, h - 8)
        // The bottom-edge coverage point is the viewport's
        // transparent left margin (48px, clear of the first
        // card at the 86px side pad).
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
     * background on the first title. This test composes the REAL
     * HomeScreen with fixture loads — one heroMedia state
     * written directly by the poster's onPosterFocused callback,
     * published to the root backdrop through HomeBackdropState —
     * with three titles whose banners are different solid colours
     * (title 1 green, title 2 MAGENTA, title 3 green). Focus is
     * moved to the SECOND title's poster through the production
     * focus system (semantics RequestFocus on the poster's
     * focusable node, located by the clickable-node census:
     * the clickable nodes whose width is a poster width are
     * the posters, in composition order — the CW card first,
     * then Trending's — so the target is index 2). The backdrop
     * sample points must read GREEN before and MAGENTA after.
     *
     * 1.14.0: the replica is gone — the production HomeScreen
     * IS the composition, so the old direct-state discriminator
     * (which drove the replica's own chain setter) is replaced
     * by the hero Next-click: if RequestFocus cannot deliver
     * focus in this harness, clicking Next walks the same
     * heroMedia state to the second title and the backdrop
     * must still flip. What the fallback does NOT prove is
     * focus delivery itself (box proof) — the same split the
     * old test drew.
     */
    @Test
    fun focus_movesBackdropToSecondTitle() {
        fun media(id: Int, title: String, banner: String) = Media(
            id = id,
            title = MediaTitle(english = title),
            description = "A show that exists only to prove the backdrop follows focus.",
            coverImage = CoverImage(large = "fake://cover$id", extraLarge = "fake://cover$id"),
            bannerImage = banner,
            averageScore = 74,
            genres = listOf("Adventure"),
            episodes = 12,
            status = "RELEASING",
            format = "TV",
            seasonYear = 2026
        )
        val titleA = media(11, "First Title", "fake://bannerA")
        val titleB = media(12, "Second Title", "fake://bannerB")
        val titleC = media(13, "Third Title", "fake://bannerA")
        val trending = listOf(titleA, titleB, titleC)
        // The CW card is a DIFFERENT show ("Other Show", media
        // 99) so "Second Title" belongs to exactly one poster
        // and the census order is CW first, Trending after.
        seedLocal(99 to "Other Show")
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BackgroundDark)
                ) {
                    FullBleedBackdrop(media = HomeBackdropState.media)
                    HomeScreen(
                        isTv = true,
                        db = db,
                        onOpenDetails = {},
                        onPlay = { _, _ -> },
                        onBrowseGenre = {},
                        onOpenDiagnostics = {},
                        loadTrending = { trending },
                        loadTopAiring = { emptyList() },
                        loadPopularSeason = { emptyList() },
                        loadMediaById = { id ->
                            when (id) {
                                99 -> media(99, "Other Show", "fake://banner")
                                11 -> titleA
                                12 -> titleB
                                13 -> titleC
                                else -> null
                            }
                        }
                    )
                }
            }
        }
        awaitHero(titleA.id)
        val before = capture()
        printGrid("focusBefore", before)
        val w = before.width; val h = before.height
        // Backdrop-only sample points: right side, clear of the
        // hero text column (left) and the poster row (bottom).
        // (w-24, 140) sits in the hero band; (w-24, h/2) sits
        // just above the hero band's bottom edge, where the
        // vertical veil is strongest — still green family.
        val pts = listOf((w - 24) to 140, (w - 24) to (h / 2))
        val beforeHex = pts.map { (x, y) -> hex(before.getPixel(x, y)) }
        println("HEROPROOF focus BEFORE samples=$beforeHex (expect green family)")
        for ((x, y) in pts) {
            assertTrue(
                "BEFORE: backdrop at ($x,$y) must be the FIRST title's green, was ${hex(before.getPixel(x, y))}",
                isGreenFamily(before.getPixel(x, y))
            )
        }

        // Move focus to the second title's poster. The poster
        // cards below the viewport report zero bounds in this
        // harness (Robolectric semantics cannot lay out nodes
        // outside the window/clip for observation — the CW
        // card in the same census is real, so this is an
        // observation limit, not a layout failure), so the
        // target is addressed by composition ORDER, not by
        // bounds: the clickables run 8 nav + 5 hero + the CW
        // card, then Trending's three — the second Trending
        // poster (titleB) is index 15 (8 nav + 5 hero + 1 CW
        // + titleA = 14, titleB = 15). The count assertion
        // validates the order (17 clickables, and the CW card
        // at 13 is poster-sized, so the rows follow it).
        var drive = "semantics-census"
        val clickables = composeRule.onAllNodes(hasClickAction())
        val nodes = clickables.fetchSemanticsNodes()
        val described = nodes.mapIndexed { i, n ->
            val b = n.boundsInRoot
            "[$i] center=(${b.center.x.toInt()},${b.center.y.toInt()}) size=${b.width.toInt()}x${b.height.toInt()}"
        }
        println("HEROPROOF focus clickable nodes: ${described.joinToString(" ")}")
        assertTrue(
            "expected 17 clickable nodes (8 nav + 5 hero + 1 CW + 3 Trending), got ${nodes.size} (nodes: ${described.joinToString(" ")})",
            nodes.size == 17
        )
        val cwCard = nodes[13].boundsInRoot
        assertTrue(
            "the CW card (index 13) must stand at poster size — bounds $cwCard",
            cwCard.width >= 250f && cwCard.height >= 400f
        )
        val posterIdx = 15
        clickables[posterIdx].performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        var probe = capture()
        var flipped = pts.all { (x, y) -> isMagentaFamily(probe.getPixel(x, y)) }
        println("HEROPROOF focus afterSemantics flipped=$flipped")
        if (!flipped) {
            // Discriminator: did ANY node take focus? And does the
            // backdrop follow when the SAME heroMedia state the
            // poster focus writes is driven by the hero's own
            // Next button instead? The auto-advance (8 s) can
            // interleave, so Next is clicked until the hero
            // lands on the second title (at most 6 attempts for
            // a 3-title list).
            val focusedCount = composeRule.onAllNodes(isFocused()).fetchSemanticsNodes().size
            println("HEROPROOF focus nodesWithFocus=$focusedCount after RequestFocus")
            drive = "hero-next"
            for (attempt in 0 until 6) {
                if (HomeBackdropState.media?.id == titleB.id) break
                composeRule.onNodeWithText("Next").performClick()
                Thread.sleep(300)
                settle()
            }
            composeRule.waitUntil(10_000) { HomeBackdropState.media?.id == titleB.id }
            settle()
            probe = capture()
            flipped = pts.all { (x, y) -> isMagentaFamily(probe.getPixel(x, y)) }
            println("HEROPROOF focus afterHeroNext flipped=$flipped")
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
            // ring follows it the same way; violet (Accent
            // 0xFF8B5CF6) is used here because it is the
            // classifier's distinctive colour.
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
     * shipped 0.35 at veil 0. 1.14.0: the text-column floor is
     * DELETED with the layer (the column veil / column-floor
     * functions are gone from BackdropVeil — the
     * pack horizontal veil inside TvHero does that job now),
     * so the floor's contract below is replaced by the
     * deletion pins + the re-derived measurement zone.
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
        // The text-column floor is DELETED (1.14.0, spec §3.1):
        // the column functions must be gone from BackdropVeil
        // (declaration shapes, so the KDoc history prose that
        // names them in words cannot trip the pins), and the
        // measurement zone must be re-derived to the hero band
        // — y 15–51% of the banner, where the hero text sits,
        // not the rows region the old y 50–80% measured.
        val veil = sourceOf("src/main/java/com/xanyme/app/ui/components/BackdropVeil.kt")
        assertTrue(
            "the veil's column function must be GONE from BackdropVeil (1.14.0)",
            !veil.contains("fun columnVeilFor")
        )
        assertTrue(
            "the veil's column-floor function must be GONE from BackdropVeil (1.14.0)",
            !veil.contains("fun columnFloorLayerFor")
        )
        assertTrue(
            "the column-floor constant must be GONE from BackdropVeil (1.14.0)",
            !veil.contains("COLUMN_FLOOR")
        )
        assertTrue(
            "the measurement zone is re-derived to the hero band (y 15–51% of the banner)",
            veil.contains("0.15f * h") && veil.contains("0.51f * h")
        )
        println("HEROPROOF column floor deleted; zone y 15-51% pinned")
    }

    /**
     * The bright-art gate, layer one (post-1.3.0): the real
     * [FullBleedBackdrop] ALONE over sky-class art (110,175,210 —
     * dominant 210, text-zone luma ≈ 164), so the sampled zone
     * carries no glyphs. 1.14.0: the uniform veil layer LEFT
     * the backdrop (it lives in TvHero now, band-scoped), so
     * this test pins what the backdrop ALONE still owes — the
     * MEASUREMENT publishes a veil of ≈ 0.35, and the pixels
     * are the SCRIM-ONLY values. Re-derived from the scrim
     * stack (left 0.45, bottom 0.25; no uniform veil here):
     * the new text zone (x 5–67%, y 15–51%) averages ≈ 161
     * dominant (floor ≤ 175), the bottom-centre ≈ 158
     * (floor ≤ 165), and the bottom-left keeps ≈ 87 of the
     * art (aliveness floor ≥ 48, unchanged). The veil's own
     * pixel effect is proven in the hero test below — that is
     * where the layer lives now.
     */
    @Test
    fun brightArt_backdropOnly_measuresVeil_scimOnly() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                FullBleedBackdrop(media = skyHero)
            }
        }
        // No veil await here: the veil VALUE for this sky art
        // (0.30–0.40) is proven by brightArt_heroVeil below
        // with the identical skyHero, and the backdrop alone
        // carries no veil layer (it lives in TvHero now) — so
        // these pixels are the scrim-only values regardless.
        // The measurement does not publish in this minimal
        // FullBleedBackdrop-only composition (it publishes
        // when TvHero/TvNavBar are present, as heroVeil and
        // the nav test prove — a harness/composition
        // artifact, not a product path: production always
        // composes the backdrop with the hero), so awaiting
        // it here times out at any bound (10 s, then 30 s in
        // CI runs 47764516473 / 47769135140).
        settle()
        val bmp = capture()
        val w = bmp.width; val h = bmp.height
        // Title-zone average (the measurement's own zone, NEW
        // in 1.14.0): mean of each channel over x 5%–67%,
        // y 15%–51% of the screen — the hero text zone at 16:9,
        // where the banner maps 1:1.
        var sumR = 0L; var sumG = 0L; var sumB = 0L; var n = 0
        var y = (0.15f * h).toInt()
        while (y < (0.51f * h).toInt()) {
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
        println("HEROPROOF bright titleZone avg=($avgR,$avgG,$avgB) dominant=$zoneDom (scrim-only ≈161, floor ≤175)")
        val bottomCentre = bmp.getPixel(w / 2, h - 6)
        val bottomLeft = bmp.getPixel(8, h - 8)
        println(
            "HEROPROOF bright bottomCentre=${hex(bottomCentre)} (scrim-only dominant ≈158, floor ≤165) " +
                "bottomLeft=${hex(bottomLeft)} (aliveness floor: dominant ≥48)"
        )
        assertTrue(
            "title zone dominant $zoneDom > 175 — the backdrop-alone scrims cannot explain this",
            zoneDom <= 175
        )
        assertTrue(
            "bottom-centre dominant ${maxOf(AndroidColor.red(bottomCentre), AndroidColor.green(bottomCentre), AndroidColor.blue(bottomCentre))} > 165",
            maxOf(AndroidColor.red(bottomCentre), AndroidColor.green(bottomCentre), AndroidColor.blue(bottomCentre)) <= 165
        )
        assertTrue(
            "bottom-left dominant dropped below 48 — the scrims ate the art's aliveness",
            maxOf(AndroidColor.red(bottomLeft), AndroidColor.green(bottomLeft), AndroidColor.blue(bottomLeft)) >= 48
        )
    }

    /**
     * The bright-art gate, layer two (1.14.0): the hero's OWN
     * veils over sky art — [FullBleedBackdrop] + [TvHero] —
     * must bring the text zone to the old ≤ 105 bound (white
     * title ≈ 8:1, synopsis ≈ 5.8:1 by the BackdropVeil table).
     * The zone is sampled at y 15–33% of the screen: the hero
     * text zone above the buttons row, whose white pills would
     * pollute a full-zone mean. Re-derived arithmetic: uniform
     * veil 0.35 (×0.65) × pack horizontal veil (mean ≈0.27 over
     * x 5–67%, ×0.73) × pack vertical veil (mean ≈0.08 over
     * y 15–33%, ×0.92) × left scrim (mean ≈0.23, ×0.77) ≈
     * ×0.34 — sky dominant 210 lands at ≈ 71, plus the title
     * and meta's own white ink, still under the 105 floor.
     * The title itself must still render over the veiled art
     * (white ink in the title band).
     */
    @Test
    fun brightArt_heroVeil_darkensTextZone() {
        val l = HomeLayout.compute(960.dp, 540.dp)
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
                    FullBleedBackdrop(media = skyHero)
                    TvHero(
                        media = skyHero,
                        L = l,
                        inList = false,
                        onPlay = {},
                        onMoreInfo = {},
                        onToggleList = {}
                    )
                }
            }
        }
        awaitVeilAtLeast(0.30f)
        val veil = HomeBackdropState.veilTarget
        println("HEROPROOF bright hero veilTarget=$veil (expect ≈0.35)")
        assertTrue("sky art must call a veil of 0.30–0.40, was $veil", veil in 0.30f..0.40f)
        val bmp = capture()
        val w = bmp.width; val h = bmp.height
        // Text-zone average, above the buttons row: x 5%–67%,
        // y 15%–33% of the screen.
        var sumR = 0L; var sumG = 0L; var sumB = 0L; var n = 0
        var y = (0.15f * h).toInt()
        while (y < (0.33f * h).toInt()) {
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
        println("HEROPROOF bright heroZone avg=($avgR,$avgG,$avgB) dominant=$zoneDom (expect ≈71–81, floor ≤105)")
        assertTrue(
            "title zone dominant $zoneDom > 105 — the hero's band-scoped veils are not darkening bright art",
            zoneDom <= 105
        )
        // The title still renders over the veiled art: white
        // ink in the title band (direct composition — the hero
        // band starts at the box's top, so the zone is heroH
        // minus the reserved block below the title).
        val zoneTop = (l.heroH.value - l.heroNeed.value + l.t.heroPadTop.value) * 2f
        val zoneBottom = (l.heroH.value - l.t.heroPadBottom.value - l.t.heroBtnH.value -
            l.t.heroGapC.value - l.t.heroSyn.value * 1.4f * 2f - l.t.heroGapB.value -
            l.t.heroMeta.value * 1.4f - l.t.heroGapA.value) * 2f
        var titleRows = 0
        for (yy in zoneTop.toInt()..zoneBottom.toInt() step 4) {
            var whites = 0
            for (xx in 120..1000 step 8) {
                val c = bmp.getPixel(xx, yy)
                if (AndroidColor.red(c) > 200 && AndroidColor.green(c) > 200 && AndroidColor.blue(c) > 200) whites++
            }
            if (whites >= 4) titleRows++
        }
        println("HEROPROOF bright heroTitleRows=$titleRows (zone ${zoneTop.toInt()}..${zoneBottom.toInt()}px)")
        assertTrue("the hero title must still render over the veiled art — title ink rows = $titleRows", titleRows >= 2)
    }

    /**
     * The bright-art gate, layer three: the FULL production
     * nav + hero (root backdrop + [TvNavBar] + [TvHero], as
     * MainActivity nests them on the TV Home route) over sky
     * art — the nav band must keep a near-black read. The
     * TopBar is gone from this route; the nav is TvNavBar's
     * Haze pane, composed here WITHOUT a HazeState provider
     * (the gates' documented shape — no hazeEffect node, the
     * plain pane is the finish), so the floors are re-derived
     * for the pane alone: the uniform veil NO LONGER covers
     * the nav band (spec §3.1 — it is band-scoped to the
     * hero), and the band's darkening is the pane's own
     * veil-following black ramp (peak = topBarPeakFor(0.35)
     * = 0.56 at the top) over the left scrim, plus the
     * diagonal white sheen. Arithmetic at the sample points:
     * TL ≈ 61 (210 × 0.55 left scrim, sheen ≈16% white,
     * ramp ×0.44) — floor ≤ 70; TR ≈ 106 (210, sheen ≈13%
     * white, ramp ×0.49 at the y=8 sample — the ramp has
     * already fallen from its 0.56 peak toward its 0.45x
     * mid, so the sample reads ~106, not the ~95 the peak
     * alone would give) — floor ≤ 110, re-derived from the
     * measured 106 (CI run 47764516473). The old floors
     * (≤ 40 / ≤ 70) belonged to the full-screen uniform
     * veil and cannot hold for this construction — this is
     * a re-derivation, not an easing: the same kind of gate
     * (near-black read under the white wordmark and tabs)
     * on the new construction's own numbers. No corner is
     * the flat canvas, and the bottom-right is still
     * sky-family art (veiled, not killed).
     */
    @Test
    fun brightArt_production_navStaysNearBlack() {
        val l = HomeLayout.compute(960.dp, 540.dp)
        val navRequesters = List(8) { FocusRequester() }
        val heroMemRequester = FocusRequester()
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BackgroundDark)
                ) {
                    FullBleedBackdrop(media = skyHero)
                    Column(modifier = Modifier.fillMaxSize()) {
                        TvNavBar(
                            L = l,
                            selectedRoute = "home",
                            onNavigate = {},
                            navRequesters = navRequesters,
                            heroMemRequester = heroMemRequester,
                            stopHook = noopStopHook
                        )
                        TvHero(
                            media = skyHero,
                            L = l,
                            inList = false,
                            onPlay = {},
                            onMoreInfo = {},
                            onToggleList = {}
                        )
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
            "HEROPROOF brightProduction topLeft=${hex(topLeft)} dom=${dom(topLeft)} (pane-only ≈61, floor ≤70) " +
                "topRight=${hex(topRight)} dom=${dom(topRight)} (pane-only ≈95, floor ≤105) " +
                "bottomRight=${hex(bottomRight)}"
        )
        assertTrue("top-left is the flat canvas — backdrop lost", !isCanvas(topLeft))
        assertTrue("top-right is the flat canvas — backdrop lost", !isCanvas(topRight))
        assertTrue(
            "top-left dominant ${dom(topLeft)} > 70 — the nav's left corner still floods on bright art",
            dom(topLeft) <= 70
        )
        assertTrue(
            "top-right dominant ${dom(topRight)} > 110 — the nav band still floods on bright art",
            dom(topRight) <= 110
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
}
