package com.xanyme.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.room.Room
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.ui.components.SafeMargins
import com.xanyme.app.ui.screens.HomeScreen
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import com.xanyme.app.ui.tv.LocalTvSafeFrame
import com.xanyme.app.ui.tv.TV_RAIL_ITEMS
import com.xanyme.app.ui.tv.TvRail
import com.xanyme.app.ui.tv.TvRailSpec
import com.xanyme.app.ui.tv.TvSafeFrame
import com.xanyme.app.ui.tv.du
import java.io.File
import java.io.FileOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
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
 * 1.17.2 — the round's proof, kept lean on the owner's
 * slimming order (no new suites beyond this one; the full
 * gate rejoins next round). Three things are proven:
 *
 *  1. THE PICTURE: the production Home composition (real
 *     HomeScreen + the floating nav bar in TvShell's own
 *     arrangement) rendered at the TV reference window
 *     (960x540dp, xhdpi = 1920x1080px — the hero-fix
 *     mockup's canvas), saved as PNG screenshots (hero
 *     state + scrolled state) for the side-by-side against
 *     hero-fix.png. Assertions run on the COMPOSED LAYOUT
 *     (semantics rects + sampled pixels), not on source
 *     text — the 1.17.1 round proved rects on a replicated
 *     rail only and the box disagreed; this time the whole
 *     Home composition is the subject.
 *
 *  2. THE GEOMETRY the owner's photos convicted: hero at
 *     780/1080 of the WINDOW (the first row's title lands
 *     at 816px, the mockup's line); hero title/meta/Play
 *     at the content-start line (288px); the switch pill
 *     inside the frame's top-right (right edge at 1800px);
 *     the floating bar a distinct object at 120px with
 *     its selected tile centred in it; and — after a real
 *     scroll of the vertical list — every poster card
 *     still at or right of the content-start line (the
 *     clipped row viewport), the first poster's title
 *     starting whole at its card's left edge.
 *
 *  3. THE MARGIN FLOOR (the stored-0 regression): a raw
 *     legacy stored value of 0 (or 24) still yields the
 *     48dp design minimum effective margin; a stored
 *     calibration above the floor is preserved.
 *
 * Known harness limit (proven in the 1.14/1.15 rounds):
 * Coil's AsyncImage painter does not reach the drawn
 * frame under Robolectric, so the screenshots show the
 * hero's scrims, text and controls over the hero's flat
 * base, and posters as their Surface2 blocks — LAYOUT is
 * what is proven here; the art itself paints on device.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class Round1172ProofTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private inner class ArtInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(AndroidColor.rgb(70, 55, 130))
            return coil.request.SuccessResult(
                drawable = android.graphics.drawable.BitmapDrawable(
                    chain.request.context.resources, bmp
                ),
                request = chain.request,
                dataSource = DataSource.MEMORY
            )
        }
    }

    private lateinit var db: AppDatabase

    private fun media(id: Int, title: String, genres: List<String> = listOf("Action")) = Media(
        id = id,
        title = MediaTitle(english = title),
        coverImage = CoverImage(large = "fake://cover$id", extraLarge = "fake://cover$id"),
        bannerImage = "fake://banner$id",
        averageScore = 88,
        genres = genres,
        episodes = 12,
        status = "RELEASING",
        format = "TV",
        seasonYear = 2026
    )

    private val heroFixture = listOf(
        media(101, "Black Clover Season 2", listOf("Action", "Fantasy")),
        media(102, "Hero Bravo Show"),
        media(103, "Hero Charlie Show"),
        media(104, "Hero Delta Show"),
        media(105, "Hero Echo Show"),
        media(106, "Hero Foxtrot Show")
    )
    private val upcomingFixture = (201..208).map { media(it, "Upcoming Show $it") }
    private val actionFixture = listOf(
        media(301, "Mashle: Magic and Muscles")
    ) + (302..308).map { media(it, "Action Show $it") }
    private val popularFixture = (401..406).map { media(it, "Popular Show $it") }

    @Before
    fun setUp() {
        Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(ArtInterceptor()) }
                .build()
        )
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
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

    private fun screenshotsDir(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "app/build.gradle.kts").isFile || File(dir, "build.gradle.kts").isFile) {
                val out = File(dir, "app/build/reports/tests/screenshots")
                out.mkdirs()
                return out
            }
            dir = dir.parentFile
        }
        val out = File(System.getProperty("user.dir"), "build/reports/tests/screenshots")
        out.mkdirs()
        return out
    }

    private fun savePng(bmp: Bitmap, name: String) {
        val file = File(screenshotsDir(), name)
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("ROUND1172 screenshot ${file.absolutePath} (${bmp.width}x${bmp.height})")
    }

    /** Poster cards: click nodes ~274px wide and ~412px
     *  tall (137x206dp at xhdpi) — the hero buttons are
     *  click nodes too, but never that tall. */
    private fun posterRects(): List<Rect> =
        composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            .map { it.boundsInRoot }
            .filter { it.width in 250f..300f && it.height > 350f }

    @Test
    fun homeHeroAndScrolledGeometry_withScreenshots() {
        val frame = TvSafeFrame.DEFAULT
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                CompositionLocalProvider(LocalTvSafeFrame provides frame) {
                    Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
                        HomeScreen(
                            isTv = true,
                            db = db,
                            onOpenDetails = {},
                            onPlay = { _, _ -> },
                            onBrowseGenre = {},
                            onOpenDiagnostics = {},
                            loadTrending = { emptyList() },
                            loadTopAiring = { heroFixture },
                            loadPopularSeason = { popularFixture },
                            loadUpcoming = { upcomingFixture },
                            loadRecommendations = { emptyList() },
                            loadGenre = { g -> if (g == "Action") actionFixture else emptyList() },
                            loadMediaById = { id ->
                                (heroFixture + upcomingFixture + actionFixture + popularFixture)
                                    .firstOrNull { it.id == id }
                            }
                        )
                        // TvShell's floating-bar arrangement,
                        // replicated (the shell itself needs
                        // the app's nav/auth graph): a
                        // full-size box, the bar centred
                        // vertically at the frame's left line
                        // + the float margin.
                        Box(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(
                                        start = frame.insetHDp.dp +
                                            du(TvRailSpec.FLOAT_MARGIN)
                                    )
                            ) {
                                TvRail(
                                    currentRoute = "home",
                                    signedIn = false,
                                    viewerName = null,
                                    avatarUrl = null,
                                    avatarRequester = FocusRequester(),
                                    itemRequesters = TV_RAIL_ITEMS.map { FocusRequester() },
                                    onNavigate = {}
                                )
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Upcoming").fetchSemanticsNodes().isNotEmpty()
        }
        // The rows land STAGED (HomeLoads): the first row's
        // TITLE alone can be its skeleton's. Wait until the
        // real poster cards stand composed — the screenshot
        // must show the landed Home, not the loading face.
        try {
            composeRule.waitUntil(20_000) { posterRects().size >= 4 }
        } catch (e: Throwable) {
            val all = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            println(
                "ROUND1172DBG clickNodes=${all.size} " +
                    all.joinToString(" ") { "${it.boundsInRoot}" }
            )
            throw e
        }
        settle()

        // ---- Hero state: the mockup's lines (px, xhdpi) ----
        // Content start: 288px (144dp). Frame: H 96px, V 64px.
        val title = composeRule.onNodeWithText("Black Clover Season 2")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "hero title must start at the content line 288px (got ${title.left})",
            title.left in 282f..294f
        )
        val meta = composeRule.onAllNodesWithText("FANTASY", substring = true)
            .fetchSemanticsNodes().first().boundsInRoot
        assertTrue(
            "hero meta must start at the content line 288px (got ${meta.left})",
            meta.left in 282f..294f
        )
        val pill = composeRule.onNodeWithText("Source Catalogue")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "switch pill must end inside the frame: right <= 1806px (got ${pill.right})",
            pill.right <= 1806f
        )
        assertTrue(
            "switch pill must sit below the frame's top line 64px (got top ${pill.top})",
            pill.top >= 60f
        )
        // The bar: the selected Home tile is centred in the
        // 104px-wide bar whose left edge is at 120px, so the
        // tile (64px) starts at 140px. The bar itself is
        // 680px tall (7 tiles + gaps + pads) and vertically
        // centred, so its top is at 200px and the Home tile
        // (second in the column) centres at ~352px.
        val homeTile = composeRule.onNodeWithContentDescription("Home")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "nav bar tile must start at ~140px — the bar floats at 120px (got ${homeTile.left})",
            homeTile.left in 132f..148f
        )
        assertTrue(
            "nav bar must float centred: Home tile centre ${homeTile.center.y} within 330..375px",
            homeTile.center.y in 330f..375f
        )
        // Hero height: 780px of the window. The first row's
        // title (Upcoming) lands at 780 + 36 = 816px — the
        // mockup's Continue Watching line.
        val firstTitle = composeRule.onNodeWithText("Upcoming")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "first row title must land at the mockup's 816px line (got ${firstTitle.top})",
            firstTitle.top in 806f..826f
        )
        val heroBmp = drawFrame()
        val gapPx = heroBmp.getPixel(960, 796)
        assertTrue(
            "between the hero's bottom (780px) and the first row must be page Bg " +
                "(got ${Integer.toHexString(gapPx)})",
            isBg(gapPx)
        )
        // Posters at rest: whole, at the content line.
        val restPosters = posterRects()
        assertTrue("poster cards must compose (found ${restPosters.size})", restPosters.size >= 4)
        for (r in restPosters) {
            assertTrue(
                "poster at rest must not cross the content line 288px (got ${r.left})",
                r.left >= 282f
            )
        }
        println(
            "ROUND1172 hero title=$title meta=$meta pill=$pill " +
                "homeTile=$homeTile firstTitle=$firstTitle posters=${restPosters.size}"
        )
        savePng(heroBmp, "home-hero-1920x1080.png")

        // ---- Scrolled state: the clipped row viewport ----
        // The vertical list is the scroll-action node taller
        // than 800px (the rows are wide but short); find its
        // index in the collection and drive it by that.
        val columnIndex = composeRule.onAllNodes(hasScrollAction())
            .fetchSemanticsNodes()
            .indexOfFirst { it.boundsInRoot.height > 800f }
        assertTrue("the vertical list must compose", columnIndex >= 0)
        var mashle: Rect? = null
        for (idx in 2..8) {
            composeRule.onAllNodes(hasScrollAction())[columnIndex]
                .performScrollToIndex(idx)
            settle()
            val found = composeRule.onAllNodesWithText("Mashle: Magic and Muscles")
                .fetchSemanticsNodes()
            if (found.isNotEmpty()) {
                mashle = found.first().boundsInRoot
                break
            }
        }
        assertTrue("the Action row must be reachable by scrolling", mashle != null)
        val scrolledPosters = posterRects()
        assertTrue(
            "poster cards must compose after scroll (found ${scrolledPosters.size})",
            scrolledPosters.size >= 3
        )
        for (r in scrolledPosters) {
            assertTrue(
                "SCROLLED poster must clip at the content line, never slide under " +
                    "the nav bar: left ${r.left} must be >= 282px",
                r.left >= 282f
            )
        }
        assertTrue(
            "the first poster's title must start whole at its card's left edge " +
                "(got ${mashle!!.left})",
            mashle.left >= 282f
        )
        // The bar did not move and no poster intrudes on it:
        // every poster's left is right of the bar's right
        // edge (224px) by the design's air (64px).
        val homeTileAfter = composeRule.onNodeWithContentDescription("Home")
            .fetchSemanticsNode().boundsInRoot
        assertEquals(homeTile.left, homeTileAfter.left, 1f)
        println(
            "ROUND1172 scrolled mashleTitle=$mashle posters=${scrolledPosters.size} " +
                "minPosterLeft=${scrolledPosters.minOf { it.left }}"
        )
        savePng(drawFrame(), "home-scrolled-1920x1080.png")
    }

    // ---- The margin floor (suspect 1's regression) ----

    @Test
    fun safeMarginFloor_rawStoredValuesCanNeverCollapseTheFrame() {
        val ctx = RuntimeEnvironment.getApplication()
        val prefs = ctx.getSharedPreferences("xanyme_ui", Context.MODE_PRIVATE)
        fun rawLegacy(value: Int?) {
            prefs.edit().clear().commit()
            if (value != null) {
                prefs.edit().putInt("safe_margin_dp", value).commit()
            }
        }
        rawLegacy(null)
        assertEquals(
            "unset must read the 48dp design minimum",
            SafeMargins.DESIGN_MIN_DP, SafeMargins.storedDp(ctx)
        )
        rawLegacy(0)
        assertEquals(
            "a raw stored 0 must still yield the design minimum",
            SafeMargins.DESIGN_MIN_DP, SafeMargins.storedDp(ctx)
        )
        rawLegacy(24)
        assertEquals(
            "a raw stored 24 (the old clamp floor) must still yield the design minimum",
            SafeMargins.DESIGN_MIN_DP, SafeMargins.storedDp(ctx)
        )
        rawLegacy(72)
        assertEquals(
            "a stored calibration above the floor is preserved (48 + 24)",
            72, SafeMargins.storedDp(ctx)
        )
        rawLegacy(96)
        assertEquals(
            "the maximum calibration is preserved (48 + 48)",
            SafeMargins.MAX_DP, SafeMargins.storedDp(ctx)
        )
        // And the frame built from the floored value (a
        // collapsed store) at the reference window is the
        // mockup's frame: 48 in from the sides, 32 from the
        // top and bottom.
        rawLegacy(0)
        val frame = TvSafeFrame.of(960f, 540f, SafeMargins.storedDp(ctx).toFloat(), 32f)
        assertEquals(48f, frame.insetHDp, 0.01f)
        assertEquals(864f, frame.widthDp, 0.01f)
        assertEquals(476f, frame.heightDp, 0.01f)
        prefs.edit().clear().commit()
    }
}
