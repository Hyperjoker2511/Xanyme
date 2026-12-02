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
import com.xanyme.app.ui.screens.HeroTitleOverlay
import com.xanyme.app.ui.screens.heroStickyTitle
import com.xanyme.app.ui.screens.heroTitleAlpha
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
 * GATE for the hero-title "cutted from above" conviction
 * (post-1.2.1 investigation). The mechanism, established from the
 * shipped dex (FullBleedHero is byte-identical in 1.2.0 and
 * 1.2.1), the theme (no lineHeight anywhere in the chain), and
 * the pinned animation 1.7.6 Crossfade source (a plain Box, no
 * clip): at rest the two-line hero title is COMPLETE — what the
 * owner photographed is the partial-scroll state, where the
 * LazyColumn's viewport top (the transparent nav's bottom edge,
 * y = 72dp) slices the title's first line ("The Laid-Off") while
 * the ellipsized second line ("Cheat-Granting Mage …") stays
 * visible hard under the nav. The repair is HomeScreen's top
 * fading edge: a content-layer gradient whose alpha tracks the
 * scroll (0 at rest, full over the first 56dp of scroll).
 *
 * 1.3.0 ADDENDUM — this gate's own blind spot, named: the 1.3.0
 * build shipped the fade as a derivedStateOf read by a sibling
 * composable; the wiring was verified verbatim in code and in
 * the shipped dex, and this gate (in its replica form) passed —
 * yet the owner's first 1.3.0 box photo showed the scrolled
 * hero with NO fade band (the band measures bright art; a live
 * fade reads near-black). The gate scrolls the state
 * programmatically to a settled offset and cannot exercise the
 * box's focus-driven scroll (Robolectric focus delivery into
 * lazy rows is dead in this harness), so it proved the pattern
 * in isolation while the production failure lived in the
 * derived-state → sibling-recomposition link under the real
 * scroll driver. The mechanism is now Modifier.heroTopDissolve:
 * the dissolve is applied in the column's own draw pass from
 * the same offsets that place the items, so offset → pixels IS the
 * whole mechanism — and that is exactly what this gate drives
 * and samples. The replica below composes the production
 * modifier itself, not a copy of the wiring.
 *
 * This test renders the production composition (MainActivity's
 * nesting + HomeScreen's structure, verbatim in shape, following
 * HeroProductionProbeTest's precedent) with the owner's real
 * two-line title and asserts, in pixels at the box's config
 * (960x540dp, xhdpi → 1920x1080px):
 *  - REST: white ink in BOTH title line bands (line 1 box
 *    y 584–696px, ink ≈605–673; line 2 box 696–808, ink
 *    ≈717–785), no title ink above the title's designed top, and
 *    the fade ABSENT (art visible at the viewport top).
 *  - SCROLLED 300dp (600px — mid slice window: line 1 fully
 *    above the viewport, line 2's top 48px inside the slice
 *    zone): the fade covers the slice line — the pixel just
 *    below the viewport top is page-dark and NO white ink
 *    survives in the slice band. Pre-fix this test FAILS on the
 *    scrolled assertions (sliced glyph ink sits at the viewport
 *    top over bright art); that failure is the before-number.
 *
 * 1.5.0 ADDENDUM — the standard itself was convicted by the
 * owner's two 1.5.0 box photos and this gate's scrolled half is
 * rewritten to the new one. The shipped fade PAINTED the page
 * colour at 0.98 alpha over the band: the "page-dark pixel"
 * assertion above pinned a black strip over living art as the
 * spec, and the sticky title's ramp (in over 200→260dp) doubled
 * it over the hero title's still-present second line. The
 * owner's standard: at every scroll position the top reads as
 * ART + exactly ONE whole title. The mechanism is now
 * Modifier.heroTopDissolve (the content's alpha is masked so
 * it melts into the backdrop; nothing is painted) and the
 * sticky's ramp starts at 332dp, after the hero title's last
 * ink has melted out. The scrolled test below therefore asserts
 * the INVERSE of the old darkness bound (the band pixel is ART,
 * not page-dark), asserts the melting remnant READS in its own
 * rows at 300dp (the shipped build's paint zeroed it — the
 * slice), asserts the band at 300dp carries the remnant's own
 * ink only (the sticky's absence before 332dp is pinned in a
 * constructed window in HeroTopBandContractTest), and asserts
 * the sticky present and stationary at 380/400dp. The bright-
 * art sweep (several offsets, band pixels, melt samples) lives
 * in HeroTopBandContractTest; this class keeps the rest-state
 * completeness proof and the hand-over landmarks on the
 * owner's real title.
 *
 * CI WIRING: hero-proof.yml enumerates its test classes
 * explicitly — this class must be added to its --tests list or
 * it never runs (the 1.2.1 lesson).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class HeroTitleClipContractTest {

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

    private val bannerJpeg by lazy {
        jpeg(1920, 450, listOf(AndroidColor.rgb(205, 40, 40), AndroidColor.rgb(40, 205, 40), AndroidColor.rgb(40, 40, 205)))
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

    // The owner's actual hero title (AniList English, trending #1
    // on his box): wraps to exactly two lines in the hero column.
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
        // HomeScreen's dissolve wiring: the production
        // Modifier.heroTopDissolve on the column itself (post-1.3.0
        // mechanism — the dissolve is applied in the column's own
        // draw pass from the same offsets that place the items).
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
                                    titlePaintedExternally = true,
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
                        HeroTitleOverlay(state = listState, media = hero, enabled = true)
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
        println("TITLECLIP capture settled after $attempt extra attempts")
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

    @Test
    fun rest_twoLineTitle_complete_andFadeAbsent() {
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHome() } }
        val bmp = capture()
        val line1 = inkRows(bmp, 596, 680)
        val line2 = inkRows(bmp, 708, 792)
        println("TITLECLIP rest inkRows line1=$line1 line2=$line2")
        assertTrue("rest: title line 1 ('The Laid-Off') must render complete — ink rows in [596,680] = $line1", line1 >= 2)
        assertTrue("rest: title line 2 ('Cheat-Granting Mage …') must render — ink rows in [708,792] = $line2", line2 >= 2)
        // Nothing of the title above its designed top (584px):
        // the band between the nav (ends 144px) and the title
        // must carry no white ink in the title column.
        val stray = inkRows(bmp, 160, 580)
        assertTrue("rest: no title ink above its designed position — stray ink rows in [160,580] = $stray", stray == 0)
        // The fade is absent at rest: art reaches the viewport top.
        val topPx = classify(bmp.getPixel(200, 160))
        println("TITLECLIP rest viewport-top pixel class=$topPx")
        assertTrue("rest: fade must be absent (alpha 0) — pixel (200,160) class = $topPx, want R (art)", topPx == 'R')
    }

    @Test
    fun scrolled_titleFadesWhole_neverSliced_stickyHandsOver() {
        // 1.7.0 PROPERTY (owner's "Reincarnated as a Sword"
        // photo: the two-line title half-eaten by the melt).
        // Before-numbers, from this gate's own 1.6.0 form: at
        // 300dp scroll the title's second line sat mid-band and
        // read SIX ink rows in rows [148,168] alone — glyphs
        // present in one horizontal slice, attenuated/cut in
        // another: a title partially clipped by height. The fix
        // takes the title OUT of the melt (HeroTitleOverlay) and
        // fades it as ONE whole at the single uniform alpha of
        // heroTitleAlpha. Asserted here, in order:
        //  1. THE ALPHA IS ONE SCALAR: heroTitleAlpha is 1
        //     through 64dp, exactly 0.5 at the ramp's midpoint
        //     (132dp), 0 at 200dp — before the title's top edge
        //     could reach the viewport top (220dp) and before
        //     the sticky hand-over (332dp) — and monotonic over
        //     the whole sweep. A single scalar cannot clip by
        //     height; that IS the uniformity proof, and the
        //     pixel steps below pin that the rendered title
        //     follows it.
        //  2. WHILE FADING, BOTH LINES READ: at 60dp scroll
        //     (alpha ≈ 0.97) the title has travelled up by
        //     exactly the scroll and BOTH line boxes carry ink.
        //  3. ONCE GONE, NO REMNANT: at 200dp and 260dp the
        //     title's tracked line-2 zone carries NO ink — a
        //     sliced remnant would read there (six rows in
        //     1.6.0); a whole fade leaves nothing.
        //  4. THE BAND SHOWS ART at 300dp, with no title ink in
        //     it (the 200–332dp gap: art + no title, never two,
        //     never a slice), and the sticky hand-over still
        //     completes at 380dp and stays put at 400dp.
        assertEquals(1f, heroTitleAlpha(0f), 0.001f)
        assertEquals(1f, heroTitleAlpha(64f), 0.001f)
        assertEquals(0.5f, heroTitleAlpha(132f), 0.001f)
        assertEquals(0f, heroTitleAlpha(200f), 0.001f)
        assertEquals(0f, heroTitleAlpha(332f), 0.001f)
        var prevA = Float.MAX_VALUE
        var sweep = 0f
        while (sweep <= 400f) {
            val a = heroTitleAlpha(sweep)
            assertTrue("heroTitleAlpha must be monotonic (at $sweep: $a after $prevA)", a <= prevA)
            prevA = a
            sweep += 10f
        }
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHome() } }
        capture()
        fun scrollPx(px: Int): Bitmap {
            composeRule.runOnIdle {
                scopeRef.get()?.launch { listStateRef.get()?.scrollToItem(0, px) }
            }
            val landed = composeRule.runOnIdle { listStateRef.get()?.firstVisibleItemScrollOffset ?: -1 }
            assertEquals("scroll must land at ${px}px", px, landed)
            return capture()
        }
        // Step 2 — 60dp (120px): both lines, travelled whole.
        // Line boxes at rest [596,680] / [708,792] shift up 120px.
        val bmp60 = scrollPx(120)
        val l1 = inkRows(bmp60, 476, 560)
        val l2 = inkRows(bmp60, 588, 672)
        println("TITLECLIP fade-120 line1=$l1 line2=$l2")
        assertTrue("60dp: title line 1 must read whole in its travelled box [476,560] — ink rows = $l1", l1 >= 2)
        assertTrue("60dp: title line 2 must read whole in its travelled box [588,672] — ink rows = $l2", l2 >= 2)
        // Step 3 — 200dp (400px) and 260dp (520px): the tracked
        // line-2 zone ([708,792] shifted by the scroll, clipped
        // to below the nav at 150px) carries no ink at all.
        val bmp200 = scrollPx(400)
        val gone200 = inkRows(bmp200, 308, 392)
        println("TITLECLIP fade-400 line2zone inkRows=$gone200")
        assertTrue(
            "200dp: the title is gone WHOLE — its line-2 zone [308,392] must be empty, ink rows = $gone200",
            gone200 == 0
        )
        val bmp260 = scrollPx(520)
        val gone260 = inkRows(bmp260, 188, 272)
        println("TITLECLIP fade-520 line2zone inkRows=$gone260")
        assertTrue(
            "260dp: no sliced remnant in the line-2 zone [188,272] — ink rows = $gone260 (1.6.0 read 6 in a sub-band of this zone)",
            gone260 == 0
        )
        // Step 4a — 300dp (600px): the band shows ART, not a
        // black strip, and carries no title ink (the gap).
        val bmp300 = scrollPx(600)
        val topPx = bmp300.getPixel(200, 152)
        val tr = AndroidColor.red(topPx); val tg = AndroidColor.green(topPx); val tb = AndroidColor.blue(topPx)
        println("TITLECLIP scrolled-600 viewport-top pixel rgb=($tr,$tg,$tb)")
        assertTrue(
            "300dp: the band must show ART, not a black strip — pixel (200,152) rgb=($tr,$tg,$tb), want red >= 80 and sum >= 150",
            tr >= 80 && (tr + tg + tb) >= 150
        )
        val band300 = inkRows(bmp300, 176, 216)
        println("TITLECLIP scrolled-600 band inkRows=$band300")
        assertTrue(
            "300dp: the band [176,216] carries NO title ink in the hand-over gap — ink rows = $band300",
            band300 == 0
        )
        // Step 4b — the hand-over completes: at 380dp (760px)
        // the sticky is fully in and stationary at 400dp.
        val bmp380 = scrollPx(760)
        val sticky = inkRows(bmp380, 176, 216)
        println("TITLECLIP scrolled-760 sticky inkRows=$sticky")
        assertTrue(
            "380dp: the sticky title must render in its band [176,216] — ink rows = $sticky",
            sticky >= 2
        )
        val bmp400 = scrollPx(800)
        val sticky3 = inkRows(bmp400, 176, 216)
        val topRows3 = inkRows(bmp400, 148, 168)
        println("TITLECLIP scrolled-800 sticky inkRows=$sticky3 topRows=$topRows3")
        assertTrue(
            "400dp: the sticky title stays in its band [176,216] — ink rows = $sticky3",
            sticky3 >= 2
        )
        assertTrue(
            "400dp: the top rows [148,168] carry the synopsis's own glyphs (item 402–412), travelling with the content — ink rows = $topRows3",
            topRows3 >= 1
        )
    }
}
