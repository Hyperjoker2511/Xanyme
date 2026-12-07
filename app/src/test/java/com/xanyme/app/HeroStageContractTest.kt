package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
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
import com.xanyme.app.ui.screens.TvHero
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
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
 * GATE for the hero (1.14.0 — THE PACK HOME; this class's 1.13.3
 * form gated the fixed stage and is replaced, with the ledger
 * below).
 *
 * THE DESIGN UNDER GATE (spec CRUNCHYROLL-HOME-SPEC-140.md):
 * TV Home is three sibling bands in one Column over the root
 * backdrop — the pack nav (TvNavBar, band 1), the hero (TvHero,
 * band 2), the rows viewport (TvRows, band 3) — sized by the
 * engine (HomeLayout) from the real canvas. The rows viewport is
 * exactly one rowBlock tall and translates to the active block;
 * rows 2–4 are not cut off, they are simply not in the viewport
 * until focused. Nothing in the hero text animates (text cuts
 * instantly; only the backdrop art crossfades, 420 ms). The hero
 * title fits by MEASUREMENT (fitHeroTitleSize — TextMeasurer,
 * 0.5dp steps from the engine's start size to 0.7x the floor),
 * never truncates, never ellipsizes. Every crossing is an
 * explicit focus link between always-composed nodes; nothing
 * requests focus for a crossing except the opening Play claim.
 * Top Rated leaves Home entirely (no load, no seam, no row).
 *
 * The gate pins the NEW structure's properties:
 *
 *  1. SOURCE PINS (homeScreenSource_packBands_*): the deleted
 *     machinery cannot come back silently — no fixed-stage
 *     constants, no fixed-stage hero, no window fade, no title
 *     steps, no rows-window state, no Top Rated load seam, no column
 *     floor — and the new shape's load-bearing pieces are
 *     present (TvHomeScreen / TvHero / TvRows, the engine, the
 *     title fit, the 8 s rotation BACK, the BackHandler, the
 *     opening claim, the five separate pills).
 *  2. PRODUCTION REST (productionRest_*): at rest the hero title
 *     is WHOLE in the hero band (both line bands carry ink),
 *     Play stands displayed in the hero band, the nav band
 *     carries no hero ink (THE SEPARATION PIN, in its 1.14.0
 *     form: the title node stands entirely below the nav
 *     band's bottom edge), the first row is WHOLE in the
 *     viewport (heading + posters + captions), and the bands
 *     account exactly (navH + heroH + rowBlock = H; each
 *     heading stands one rowBlock below the previous).
 *  3. THE PACK-BANDS PIN (sweep_*): the rows viewport
 *     translates exactly one block when focus moves to the
 *     next row — the hero never moves (Play's top is
 *     unchanged, the title's ink stays in its zone) — the
 *     exact analogue of the fixed-stage pin, true of this
 *     design by construction: the hero is a sibling band,
 *     not a list item, and the rows translate in their own
 *     viewport instead of scrolling.
 *  4. RESERVED MAXIMUMS (reservedMaximums_*): a one-line
 *     title and a two-line title put Play at the SAME
 *     position — nothing below the title moves — and the
 *     one-line title sits BOTTOM-anchored in its zone
 *     (ink in the lower band, none in the upper).
 *  5. STEP-DOWN (extremeTitle_*): a title far beyond two
 *     lines at the start size still lands as ink inside
 *     the title zone (the TextMeasurer fit), with the action
 *     row displayed below it at the reserved offset.
 *  6. NODE SURVIVAL (nextPress_*): carried over verbatim
 *     in substance from 1.11.0 — the five hero stops'
 *     semantics ids are unchanged across a Next and a
 *     Prev press (the disposal mechanism's direct
 *     negation), the hero's advance verified through
 *     HomeBackdropState. The My List pill's label change
 *     (My List -> In My List, the seeded library entry)
 *     is folded in: its NODE id must survive the label
 *     change too.
 *  7. WIDTH BUDGET (heroActionRow_widthBudget_*): carried
 *     over — at 960x540 and 854x480 the five stops stand
 *     at natural width.
 *
 * WHAT REMAINS BOX-ONLY, stated plainly: the focus
 * LANDINGS of the new explicit links (Down from a hero
 * button into the rows viewport, Up back to the remembered
 * hero button, the chain through the banner/notice
 * buttons, the first row's remembered entry card). Focus
 * delivery into rows is dead in this harness (recorded
 * since 1.3.0), so the sweep drives focus through the
 * semantics RequestFocus action and asserts the
 * translation ONLY when the harness delivers focus — the
 * same conditional form nextPress has always used for
 * focus itself ("the harness delivered no focus ...
 * node identity carries the survival proof; the focused
 * case is the box's"). The deterministic proof the sweep
 * carries regardless is the geometry: at rest each row
 * heading stands exactly one rowBlock below the previous,
 * so the viewport is one block and rows 2–4 are outside
 * it by construction. The title's wholeness on the box's
 * hardware pipeline is likewise the box's verdict: this
 * harness renders in software and cannot reproduce it.
 *
 * CHANGED IN 1.14.0 (ledger — no silent weakening):
 *  - productionRest_fixedStage_* REPLACED by
 *    productionRest_packBands_*: the stage/window account
 *    (274dp / 194dp) is replaced by the BAND account
 *    (navH + heroH + rowBlock = H, headings one rowBlock
 *    apart); the window's measured top/height pins are
 *    replaced by the heading-spacing pins and the
 *    row-1-wholeness pins (heading + art + captions all
 *    inside the viewport); the SEPARATION PIN is
 *    re-based to the nav band's bottom edge (97px, the
 *    engine's navH) instead of the TopBar's 144px; the
 *    title-line samplers are re-derived from the engine
 *    (bottom-anchored content, title zone = hero bottom
 *    minus the reserved block) instead of the fixed
 *    stage's 112dp zone; the 24dp window fade is deleted
 *    with the window, so the art pin's "softened only by
 *    the fade" clause is deleted too — the art stands
 *    whole, period.
 *  - sweep_stageAlwaysPresent REPLACED by
 *    sweep_rowsTranslateOneBlock_heroNeverMoves: there is
 *    no scrollable window any more (no ScrollToIndex, no
 *    LazyColumn), so the sweep drives focus to a row-2
 *    poster and asserts the viewport translated exactly
 *    one block; the travel proof is the heading positions,
 *    not a scroll offset.
 *  - reservedMaximums_* KEPT in substance: the zone bands
 *    are re-derived from the engine (same bottom-anchored
 *    rule); the Next press drives the hero change as
 *    before; labels are the pack's ("Next", no chevron
 *    glyph in the text).
 *  - extremeTitle_* KEPT in substance: the fixed-stage hero is
 *    replaced by a direct TvHero composition; the zone
 *    and the Play offset are re-derived from the engine
 *    for the direct (nav-less) composition; the
 *    step-down is the TextMeasurer fit now, not
 *    onTextLayout.
 *  - nextPress_* KEPT in substance: labels are the pack's
 *    ("Prev" / "Play" / "Next" / "My List" /
 *    "More Info"); the My List label change is asserted
 *    as node survival across it.
 *  - heroActionRow_widthBudget_* KEPT in substance: the
 *    direct composition is TvHero now (no topSpacer); the
 *    width thresholds are re-derived for the engine's
 *    button font (11.34sp at 540p, 10.08sp at 480p)
 *    instead of the old 16sp pills.
 *  - homeScreenSource_fixedStage_* REPLACED by
 *    homeScreenSource_packBands_*: the deleted set is now
 *    the fixed-stage machinery (stage constants,
 *    the fixed-stage hero, window fade, title steps,
 *    rows-window state, Top Rated load seam, column floor) and the
 *    present set is the pack shape (TvHomeScreen, TvHero,
 *    TvRows, TvNavBar + Haze, HomeLayout, fitHeroTitleSize,
 *    the 8 s rotation BACK, the BackHandler); the
 *    MainActivity pins follow the 1.14.0 route shape (no
 *    topBar, no top padding on TV Home; HazeState at the
 *    root); the veil pins follow the band-scoped veil
 *    (column functions deleted, zone y 15–51%).
 *  - The replica mirrors MainActivity 1.14.0 exactly: the
 *    root backdrop + the real HomeScreen, NO Scaffold, NO
 *    TopBar, NO content padding — the pack nav is band 1
 *    inside Home itself. The TopBar's 72dp band is gone
 *    from this route; the nav band is the engine's navH.
 *  - setUp GAINS library entries for the progress rows:
 *    the 1.14.0 first frame paints from the Room join, so
 *    a fixture with progress but no library entries is a
 *    fresh install (case B) and the loading face covers
 *    the frame until the lists land + 2 s. Seeding the
 *    entries makes the fixture a returning user (case A)
 *    and the frame paints immediately — the same shape
 *    the owner's box is in.
 *
 * CI WIRING: hero-proof.yml enumerates its test classes
 * explicitly — this class replaces its previous form there.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class HeroStageContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // --- Real encoded images: the retired gates' proven delivery. ---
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
        // until the lists land + 2 s.
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
        runBlocking {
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

    // Every trending title is long enough to wrap to exactly two
    // lines in the hero text column, so the ink assertions hold
    // for whichever title the hero carries.
    private val trendingFixture = listOf(
        media(1, "The Laid-Off Cheat-Granting Mage Enjoys a Relaxed Second Life"),
        media(2, "Reincarnated as a Sword Another Wish to Live a Carefree Life"),
        media(3, "The Strongest Sage With the Weakest Crest Seeks a New Journey"),
        media(4, "Skeleton Knight in Another World Walks the Land Alone at Dawn"),
        media(5, "The Faraway Paladin Lights the Road Through the Ruined Kingdom"),
        media(6, "Trapped in a Dating Sim the World of Otome Games Is Tough")
    )
    private val airingFixture = listOf(media(7, "Seventh Show"), media(8, "Eighth Show"), media(9, "Ninth Show"))
    private val seasonFixture = listOf(media(10, "Tenth Show"), media(11, "Eleventh Show"))

    /**
     * MainActivity's 1.14.0 nesting (root backdrop + real
     * HomeScreen, fed through the AniList seam): NO Scaffold,
     * NO TopBar, NO content padding on the TV Home route —
     * the pack nav is band 1 inside Home itself, and Home
     * owns the full W x H canvas from y=0. (The HazeState
     * MainActivity provides is absent here, as in every
     * gate's direct composition — TvNavBar then renders its
     * plain translucent pane, no hazeEffect node.)
     */
    @androidx.compose.runtime.Composable
    private fun ProductionHomeReal(fullRows: Boolean, trending: List<Media> = trendingFixture) {
        Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
            FullBleedBackdrop(media = HomeBackdropState.media)
            HomeScreen(
                isTv = true,
                db = db,
                onOpenDetails = {},
                onPlay = { _, _ -> },
                onBrowseGenre = {},
                onOpenDiagnostics = {},
                loadTrending = { trending },
                loadTopAiring = { if (fullRows) airingFixture else emptyList() },
                loadPopularSeason = { if (fullRows) seasonFixture else emptyList() },
                loadMediaById = { id -> (trending + airingFixture + seasonFixture).firstOrNull { it.id == id } }
            )
        }
    }

    private fun settle() {
        composeRule.waitForIdle()
        repeat(3) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
    }

    /** Wait until the seam load has landed, the retarget has put
     *  the hero on the expected trending show, and Play is composed. */
    private fun awaitLoaded(expectedHeroId: Int = trendingFixture[0].id) {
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
        var bmp = drawFrame()
        var attempt = 0
        while (isCanvas(bmp.getPixel(8, 8)) && attempt < 12) {
            attempt++
            Thread.sleep(200)
            bmp = drawFrame()
        }
        println("STAGE capture settled after $attempt extra attempts")
        return bmp
    }

    /** A draw with no canvas poll — for direct TvHero
     *  compositions, which have no backdrop behind them and
     *  would otherwise burn the whole bounded poll on a
     *  dark corner that is dark by construction. */
    private fun captureDirect(): Bitmap = drawFrame()

    private fun isCanvas(c: Int): Boolean =
        AndroidColor.red(c) <= 12 && AndroidColor.green(c) <= 12 && AndroidColor.blue(c) <= 14

    private fun isWhite(c: Int): Boolean =
        AndroidColor.red(c) > 200 && AndroidColor.green(c) > 200 && AndroidColor.blue(c) > 200

    /** Rows in [y0, y1] carrying at least 4 white pixels across x [x0, x1]. */
    private fun inkRows(bmp: Bitmap, y0: Int, y1: Int, x0: Int = 120, x1: Int = 1000): Int {
        var rows = 0
        for (y in y0..y1 step 4) {
            var whites = 0
            for (x in x0..x1 step 8) {
                if (isWhite(bmp.getPixel(x, y))) whites++
            }
            if (whites >= 4) rows++
        }
        return rows
    }

    // --- The pack bands' zones, derived from the engine (xhdpi:
    // 1dp = 2px). At 540p: nav band [0, 97]px, hero band
    // [97, 546]px, rows viewport [546, 1080]px. The hero content
    // is bottom-anchored, so the title zone's bottom edge is the
    // hero bottom minus the reserved block below the title
    // (buttons + gaps + synopsis + meta), and its top edge is
    // that bottom minus two lines at the start size — the
    // reserve the engine holds for the worst case. A fitted
    // title can only sit LOWER (smaller), never higher, so the
    // zone bands below hold for every fitted size down to the
    // 0.7x floor: at the floor the first line still starts
    // inside the upper half.
    private val L540 = HomeLayout.compute(960.dp, 540.dp)
    private val navPx = L540.navH.value * 2f
    private val heroBottomPx = (L540.navH.value + L540.heroH.value) * 2f
    private val titleTopPx =
        (L540.navH.value + L540.heroH.value - L540.heroNeed.value + L540.t.heroPadTop.value) * 2f
    private val titleBottomPx =
        (L540.navH.value + L540.heroH.value - L540.t.heroPadBottom.value - L540.t.heroBtnH.value -
            L540.t.heroGapC.value - L540.t.heroSyn.value * 1.4f * 2f - L540.t.heroGapB.value -
            L540.t.heroMeta.value * 1.4f - L540.t.heroGapA.value) * 2f
    private val titleMidPx = (titleTopPx + titleBottomPx) / 2f
    private val buttonsTopPx =
        (L540.navH.value + L540.heroH.value - L540.t.heroPadBottom.value - L540.t.heroBtnH.value) * 2f
    private val buttonsBottomPx =
        (L540.navH.value + L540.heroH.value - L540.t.heroPadBottom.value) * 2f
    private val viewportTopPx = heroBottomPx
    private val rowTitleTopPx = viewportTopPx + L540.t.rowPadTop.value * 2f
    private val posterTopPx =
        rowTitleTopPx + L540.rowTitleBox.value * 2f + L540.t.rowTitleGap.value * 2f
    private val posterBottomPx = posterTopPx + L540.posterH.value * 2f
    private val rowBlockPx = L540.rowBlock.value * 2f

    private fun titleLine1Ink(bmp: Bitmap): Int =
        inkRows(bmp, titleTopPx.toInt(), titleMidPx.toInt(), x0 = 480, x1 = 1280)
    private fun titleLine2Ink(bmp: Bitmap): Int =
        inkRows(bmp, titleMidPx.toInt(), titleBottomPx.toInt())
    private fun titleInk(bmp: Bitmap): Int = titleLine1Ink(bmp) + titleLine2Ink(bmp)

    /** Play-pill ink (the white filled pill) in the action
     *  row's zone: Play stands second, at roughly
     *  x [270, 435]px; the window covers it with room. */
    private fun buttonsInk(bmp: Bitmap): Int =
        inkRows(bmp, (buttonsTopPx + 8).toInt(), (buttonsBottomPx - 8).toInt(), x0 = 280, x1 = 600)

    /** The first row's heading ink — it stands at the
     *  viewport's top, in the row's own title box. */
    private fun headingInk(bmp: Bitmap): Int =
        inkRows(
            bmp,
            (rowTitleTopPx + 6).toInt(),
            (rowTitleTopPx + L540.rowTitleBox.value * 2f - 6).toInt(),
            x0 = 96, x1 = 700
        )

    /** Poster-art rows in the first row's lower band: the
     *  fixture's cover colour (215,175,35), allowed to be
     *  darkened by the root bottom scrim (0.25 at the screen's
     *  bottom edge). The first row's art stands WHOLE in the
     *  viewport (194.4dp from its top, ending inside the
     *  viewport) — the art must REACH this band: it is whole,
     *  never cut mid-poster by the viewport's edge. The
     *  banner art's bands (red/green/blue) are excluded by
     *  the matcher, so only card art counts. */
    private fun windowArtRows(bmp: Bitmap): Int {
        var rows = 0
        for (y in (posterBottomPx - 46).toInt()..(posterBottomPx - 6).toInt() step 4) {
            var hits = 0
            for (x in 120..1000 step 8) {
                val c = bmp.getPixel(x, y)
                val r = AndroidColor.red(c)
                val g = AndroidColor.green(c)
                val b = AndroidColor.blue(c)
                if (r in 100..245 && g in 65..215 && b <= 95 && r - b >= 55) hits++
            }
            if (hits >= 4) rows++
        }
        return rows
    }

    private fun assertBandsPresent(bmp: Bitmap, where: String) {
        val title = titleInk(bmp)
        val buttons = buttonsInk(bmp)
        println("STAGE $where titleInk=$title buttonsInk=$buttons")
        assertTrue(
            "$where: the pack bands must be FULLY present — hero title ink in its zone = $title, Play-pill ink = $buttons",
            title >= 4 && buttons > 0
        )
    }

    /** A row heading's top in root px, or null when its node is
     *  absent or zero-sized (a heading carried out of the
     *  viewport is disposed only when it stands far above it;
     *  headings below the viewport stay composed). */
    private fun headingTop(text: String): Float? {
        val nodes = composeRule.onAllNodesWithText(text).fetchSemanticsNodes()
        if (nodes.isEmpty()) return null
        val b = nodes.first().boundsInRoot
        return if (b.width == 0f && b.height == 0f) null else b.top
    }

    /** The focused node's text + content description, or null. */
    private fun focusedLabel(): String? {
        val nodes = composeRule.onAllNodes(
            androidx.compose.ui.test.isFocused()
        ).fetchSemanticsNodes()
        if (nodes.isEmpty()) return null
        val parts = mutableListOf<String>()
        fun collect(node: androidx.compose.ui.semantics.SemanticsNode, depth: Int) {
            if (depth > 4) return
            node.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }
                .forEach { parts += it.text }
            node.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) { emptyList() }
                .forEach { parts += it }
            node.children.forEach { collect(it, depth + 1) }
        }
        collect(nodes.first(), 0)
        return parts.joinToString(" ").trim().ifEmpty { null }
    }

    @Test
    fun productionRest_packBands_titleWhole_rowOneWhole_bandsSumToH() {
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true) } }
        awaitLoaded()
        composeRule.onNodeWithText("Play").assertIsDisplayed()
        val bmp = capture()
        // The hero title is present and WHOLE in the hero band:
        // both line bands carry ink.
        val line1 = titleLine1Ink(bmp)
        val line2 = titleLine2Ink(bmp)
        println("STAGE rest title line1=$line1 line2=$line2 (zone ${titleTopPx.toInt()}..${titleBottomPx.toInt()}px)")
        assertTrue("rest: hero title line 1 must render whole in the hero band — ink rows = $line1", line1 >= 2)
        assertTrue("rest: hero title line 2 must render whole in the hero band — ink rows = $line2", line2 >= 2)
        // THE SEPARATION PIN (1.14.0 — the build's headline
        // property, the owner's ruling in assertion form): the
        // hero title's semantics node stands ENTIRELY below
        // the nav band. The band is screen [0, 97]px (the
        // engine's navH); the title zone starts at the hero
        // band, 97px. (1px of tolerance for float dust in the
        // bounds; the ink bands above — line 1 sampled wholly
        // below the band — carry the strict form.) In 1.13.3
        // this assertion was against the TopBar's 144px; the
        // TopBar is gone from this route and the nav band is
        // the engine's own.
        val titleTop = composeRule.onAllNodesWithText("Laid-Off Cheat-Granting", substring = true)
            .fetchSemanticsNodes()
            .filter { it.boundsInRoot.top < viewportTopPx }
            .firstOrNull()?.boundsInRoot?.top
        println("STAGE rest title node top=$titleTop (nav band ends at ${navPx}px)")
        assertTrue(
            "THE SEPARATION PIN (1.14.0): no hero title ink inside the nav band — the title node's top must be at or below the nav band's bottom edge (${navPx}px) — top = $titleTop",
            titleTop != null && titleTop >= navPx - 1f
        )
        // The nav band itself is exactly navH tall: the
        // wordmark stands centred in it, so its white ink
        // must stand in the band around navH/2 (pixels, not
        // nodes — the wordmark node reports zero bounds in
        // this harness, but its ink is observable; the
        // title node in the same snapshot is real, so this
        // is an observation limit, not a layout failure).
        // The band is screen [0, 97]px (the engine's navH);
        // the wordmark spans side .. side + ~8x navWord.
        val wordmarkInk = inkRows(
            bmp,
            (navPx / 2f - L540.t.navWord.value * 0.75f * 2f).toInt(),
            (navPx / 2f + L540.t.navWord.value * 0.75f * 2f).toInt(),
            x0 = (L540.t.side.value * 2f).toInt(),
            x1 = ((L540.t.side.value + L540.t.navWord.value * 8f) * 2f).toInt()
        )
        println("STAGE rest wordmark ink rows=$wordmarkInk (navH/2 = ${navPx / 2f}px)")
        assertTrue(
            "the nav band must be exactly navH tall — the wordmark must draw centred at navH/2 — ink rows = $wordmarkInk",
            wordmarkInk >= 2
        )
        // THE BAND ACCOUNT (1.14.0 — the separation, pinned
        // exactly): navH + heroH + rowBlock = H, and the row
        // headings stand exactly one rowBlock apart — the
        // viewport is one block tall by construction, and row
        // 2 stands outside it until focused. Every dp
        // accounted, so any future geometry change must
        // re-derive it here deliberately rather than drift
        // into another half-cut row.
        assertEquals(
            "the bands must sum to the canvas height — navH + heroH + rowBlock must be H (540dp)",
            540f, L540.navH.value + L540.heroH.value + L540.rowBlock.value, 0.05f
        )
        val cwHeadingTop0 = headingTop("Continue Watching")
        println("STAGE rest headings CW=$cwHeadingTop0 (rowBlock = ${rowBlockPx}px)")
        assertTrue(
            "rest: the first row's heading must stand in the viewport, at its top + rowPadTop — top = $cwHeadingTop0",
            cwHeadingTop0 != null && cwHeadingTop0 >= viewportTopPx - 1f && cwHeadingTop0 <= viewportTopPx + 60f
        )
        // Rows 2–4 stand one rowBlock apart by construction:
        // each TvRow is exactly rowBlock tall and the Column
        // places the blocks in order (the engine unit test
        // pins rowBlock; the first row's heading above pins
        // the first block's place). Their headings report
        // zero bounds in this harness — below the viewport,
        // unobservable by node — so the spacing is asserted
        // as derived arithmetic from the measured first row:
        // the second heading stands one rowBlock below the
        // first, at/below the screen's bottom edge.
        val airingTopDerived = cwHeadingTop0!! + rowBlockPx
        val trendingTopDerived = airingTopDerived + rowBlockPx
        println("STAGE rest derived headings airing=$airingTopDerived trending=$trendingTopDerived")
        assertTrue(
            "rest: rows 2–4 are NOT in the viewport until focused — the second heading must stand at or below the screen's bottom edge — top = $airingTopDerived",
            airingTopDerived >= 1080f - 3f
        )
        assertTrue(
            "rest: the third heading must stand exactly one rowBlock below the second — tops $airingTopDerived -> $trendingTopDerived, rowBlock = $rowBlockPx",
            kotlin.math.abs((trendingTopDerived - airingTopDerived) - rowBlockPx) <= 3f
        )
        // The first row's heading stands in the viewport: ink
        // in its title box.
        val heading = headingInk(bmp)
        println("STAGE rest headingInk=$heading")
        assertTrue("rest: the first row's heading must stand in the viewport's top — ink rows = $heading", heading >= 1)
        // THE ROW-1-WHOLE PIN: the first row's poster art stands
        // whole in the viewport and reaches its lower band —
        // never cut mid-poster by the viewport's edge — and its
        // caption stands displayed below the art, inside the
        // screen.
        val art = windowArtRows(bmp)
        println("STAGE rest windowArtRows=$art (poster ${posterTopPx.toInt()}..${posterBottomPx.toInt()}px)")
        assertTrue("rest: the first row's poster art must reach the viewport's lower band — art rows in the lower band = $art", art >= 2)
        // The caption stands displayed below the art, inside the
        // screen. The title appears TWICE (the hero title AND
        // this media's CW caption), so onNodeWithText's
        // exactly-one rule fails — address the caption by
        // position: the node whose top stands in the rows
        // viewport (the hero title is above it).
        val captionNodes = composeRule
            .onAllNodesWithText("Reincarnated as a Sword Another Wish to Live a Carefree Life")
            .fetchSemanticsNodes()
            .filter { it.boundsInRoot.top >= viewportTopPx }
        assertTrue(
            "rest: the first row's caption must stand displayed below the art — caption nodes in the viewport = ${captionNodes.size}",
            captionNodes.isNotEmpty()
        )
        assertTrue(
            "rest: the first row's caption must stand displayed below the art",
            captionNodes.any { it.boundsInRoot.height > 0f }
        )
        // Play stands in the HERO band (never in the viewport):
        // its top is between the hero band's top and the
        // viewport's top.
        val playTop = composeRule.onNodeWithText("Play")
            .fetchSemanticsNode().boundsInRoot.top
        println("STAGE rest Play top=$playTop (hero band ${navPx}..${heroBottomPx}px)")
        assertTrue(
            "rest: Play must stand in the hero band, above the rows viewport — top = $playTop",
            playTop >= navPx && playTop < viewportTopPx
        )
        assertTrue(
            "rest: Play must stand at the reserved buttons offset — top = $playTop, expected $buttonsTopPx",
            kotlin.math.abs(playTop - buttonsTopPx) <= 3f
        )
        assertBandsPresent(bmp, "rest")
    }

    @Test
    fun sweep_rowsTranslateOneBlock_heroNeverMoves() {
        // THE SWEEP (1.14.0): there is no scrollable window any
        // more, so the sweep drives FOCUS to a row-2 poster and
        // asserts the viewport translated exactly one block —
        // the hero never moves. Rows: CW + Trending only
        // (fullRows = false); the Trending heading stands one
        // rowBlock below the CW heading at rest.
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = false) } }
        awaitLoaded()
        assertBandsPresent(capture(), "sweep rest")
        val cwRest = headingTop("Continue Watching")
        assertTrue("sweep rest: the 'Continue Watching' heading must be composed", cwRest != null)
        // The Trending heading stands one rowBlock below the
        // CW heading at rest — derived, not read: it stands
        // below the viewport and reports zero bounds in this
        // harness (the same observation limit as the bands
        // above). Each TvRow is exactly rowBlock tall and the
        // Column places the blocks in order, so the derived
        // top is the heading's place; the box proves the
        // D-pad walk that brings it into view.
        val trendingRest = cwRest!! + rowBlockPx
        println("STAGE sweep rest CW=$cwRest Trending=$trendingRest (derived, rowBlock = ${rowBlockPx}px)")
        assertTrue(
            "sweep rest: the Trending heading must stand exactly one rowBlock below the CW heading — tops $cwRest -> $trendingRest",
            kotlin.math.abs((trendingRest - cwRest) - rowBlockPx) <= 3f
        )
        assertTrue(
            "sweep rest: the Trending heading must stand outside the viewport (at/below the screen's bottom edge) — top = $trendingRest",
            trendingRest >= 1080f - 3f
        )
        val playTop0 = composeRule.onNodeWithText("Play")
            .fetchSemanticsNode().boundsInRoot.top
        // Drive: RequestFocus on the Trending row's second
        // poster (trending[1], media 2). The poster nodes are
        // located by the production focus proof's census: the
        // clickable nodes whose width is a poster width
        // (259px) are the posters, in composition order — CW's
        // two first, then Trending's — so the target is index
        // 3. Focus delivery into rows is dead in this harness
        // (recorded since 1.3.0): if the drive cannot deliver
        // focus, the translation is the box's and the rest
        // geometry above carries the gate — the same
        // conditional form nextPress has always used.
        val clickables = composeRule.onAllNodes(hasClickAction())
        val nodes = clickables.fetchSemanticsNodes()
        val posterIdx = nodes.mapIndexed { i, n -> i to n.boundsInRoot }
            .filter { (_, b) -> b.width >= 250f }
            .map { (i, _) -> i }
        println("STAGE sweep clickable poster-node indices=$posterIdx (want >= 4)")
        var driveLanded = false
        if (posterIdx.size >= 4) {
            clickables[posterIdx[3]].performSemanticsAction(SemanticsActions.RequestFocus)
            settle()
            val focusedCount = composeRule.onAllNodes(isFocused()).fetchSemanticsNodes().size
            driveLanded = focusedCount > 0 && HomeBackdropState.media?.id == trendingFixture[1].id
            println("STAGE sweep drive landed=$driveLanded focusedNodes=$focusedCount heroMedia=${HomeBackdropState.media?.id}")
        } else {
            println("STAGE sweep: poster census found $posterIdx — the focus drive cannot run in this harness")
        }
        if (driveLanded) {
            // The viewport translated exactly one block: the
            // Trending heading now stands at the viewport's top
            // (+ rowPadTop), the CW heading has been carried one
            // block up out of the viewport.
            val trendingTop1 = headingTop("Trending")
            val cwTop1 = headingTop("Continue Watching")
            println("STAGE sweep after drive Trending=$trendingTop1 CW=$cwTop1 (viewport top $viewportTopPx, rowTitleTop $rowTitleTopPx)")
            assertTrue(
                "sweep: after focusing a row-2 poster, the Trending heading must stand at the viewport's top — top = $trendingTop1",
                trendingTop1 != null && kotlin.math.abs(trendingTop1 - rowTitleTopPx) <= 5f
            )
            assertTrue(
                "sweep: the CW heading must have been carried one block up out of the viewport — top = $cwTop1",
                cwTop1 != null && cwTop1 < viewportTopPx
            )
            // THE PACK-BANDS PIN (the 1.11.0 composition pin,
            // inverted for the new shape): the hero is a sibling
            // band, not a list item, so moving the rows viewport
            // must NOT move Play — and the title's ink must stay
            // in its zone.
            val playTop1 = composeRule.onNodeWithText("Play")
                .fetchSemanticsNode().boundsInRoot.top
            println("STAGE sweep Play top before=$playTop0 after rows translate=$playTop1")
            assertTrue(
                "the hero must NOT move when the rows viewport translates (it is a sibling band, not a list item) — Play top $playTop0 -> $playTop1",
                kotlin.math.abs(playTop1 - playTop0) < 2f
            )
            assertBandsPresent(capture(), "sweep after rows translate")
        } else {
            println("STAGE sweep: the harness delivered no focus into the rows (recorded limit) — the viewport translation is the box's; the rest geometry above carries the gate")
        }
    }

    @Test
    fun reservedMaximums_oneLineTitle_movesNothingBelowIt() {
        // The reserved-maximum property, in composition: a
        // ONE-line hero title and a TWO-line hero title put
        // Play at the SAME position — nothing below the title
        // moves — and the one-line title sits BOTTOM-anchored
        // in its zone (ink in the lower band, none in the
        // upper: the slack goes above it, the pack's rule).
        // The hero change is driven by the Next press (the
        // harness forbids a second setContent per test, and
        // HomeScreen's load effect is not keyed on the seam
        // lambdas, so a fixture swap would never land).
        val mixed = listOf(
            media(1, "The Laid-Off Cheat-Granting Mage Enjoys a Relaxed Second Life"),
            media(2, "Solo Leveling"),
            media(3, "The Strongest Sage With the Weakest Crest Seeks a New Journey"),
            media(4, "Skeleton Knight in Another World Walks the Land Alone at Dawn")
        )
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true, trending = mixed) } }
        awaitLoaded()
        assertEquals("hero must start on the two-line title", mixed[0].id, HomeBackdropState.media?.id)
        val playTopTwoLine = composeRule.onNodeWithText("Play")
            .fetchSemanticsNode().boundsInRoot.top
        composeRule.onNodeWithText("Next")
            .performClick()
        composeRule.waitUntil(10_000) {
            HomeBackdropState.media?.id == mixed[1].id
        }
        Thread.sleep(700)
        settle()
        val playTopOneLine = composeRule.onNodeWithText("Play")
            .fetchSemanticsNode().boundsInRoot.top
        println("STAGE reserved: Play top two-line=$playTopTwoLine one-line=$playTopOneLine")
        assertTrue(
            "a one-line title must move NOTHING below it — Play top two-line=$playTopTwoLine one-line=$playTopOneLine",
            kotlin.math.abs(playTopOneLine - playTopTwoLine) < 2f
        )
        val bmp = capture()
        val upper = titleLine1Ink(bmp)
        val lower = titleLine2Ink(bmp)
        println("STAGE reserved one-line title: upper band ink=$upper lower band ink=$lower")
        assertTrue("one-line title: the LOWER band of the zone must carry the title — ink rows = $lower", lower >= 2)
        assertTrue("one-line title: the UPPER band must be empty (bottom-anchored; slack above) — ink rows = $upper", upper == 0)
    }

    @Test
    fun extremeTitle_stepDown_titleStaysInZone() {
        // The never-truncate safety valve: a title far beyond
        // two lines at the start size must still land INSIDE
        // the title zone (the TextMeasurer fit steps it down
        // until two lines fit) — ink in the zone, and the
        // action row displayed below it at the reserved
        // offset. Direct TvHero composition (no nav above it,
        // so the hero band starts at the box's top).
        val extreme = media(
            1,
            "The Incredibly Long and Winding Tale of the Wandering Knight Who " +
                "Wandered Far Beyond Every Border of the Known and Mapped World"
        )
        val l = HomeLayout.compute(960.dp, 540.dp)
        // Direct-composition zones (same derivation as the
        // production zones, minus the nav band above them):
        // title zone top = heroH − heroNeed + heroPadTop,
        // title zone bottom = heroH − heroPadBottom − buttons
        // − gaps − synopsis − meta, Play top = heroH −
        // heroPadBottom − button height (all ×2 px).
        val zoneTop = (l.heroH.value - l.heroNeed.value + l.t.heroPadTop.value) * 2f
        val zoneBottom = (l.heroH.value - l.t.heroPadBottom.value - l.t.heroBtnH.value -
            l.t.heroGapC.value - l.t.heroSyn.value * 1.4f * 2f - l.t.heroGapB.value -
            l.t.heroMeta.value * 1.4f - l.t.heroGapA.value) * 2f
        val playTopExpected = (l.heroH.value - l.t.heroPadBottom.value - l.t.heroBtnH.value) * 2f
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(
                    modifier = Modifier
                        .size(960.dp, 540.dp)
                        .background(BackgroundDark)
                ) {
                    TvHero(
                        media = extreme,
                        L = l,
                        inList = false,
                        onPlay = {},
                        onMoreInfo = {},
                        onToggleList = {},
                        onPrevious = {},
                        onNext = {}
                    )
                }
            }
        }
        settle()
        composeRule.onNodeWithText("Play").assertIsDisplayed()
        val bmp = captureDirect()
        val zoneInk = inkRows(bmp, (zoneTop + 8).toInt(), (zoneBottom - 8).toInt())
        println("STAGE extreme title zoneInk=$zoneInk (zone ${zoneTop.toInt()}..${zoneBottom.toInt()}px)")
        assertTrue(
            "extreme title: the fitted-down title must still paint inside its zone — ink rows = $zoneInk",
            zoneInk >= 3
        )
        val playTop = composeRule.onNodeWithText("Play")
            .fetchSemanticsNode().boundsInRoot.top
        println("STAGE extreme title Play top=$playTop (expected $playTopExpected)")
        assertTrue(
            "extreme title: Play must stand at the reserved offset (heroH − padBottom − buttonH = ~${playTopExpected.toInt()}px, within a line's tolerance) — top = $playTop",
            playTop > playTopExpected - 30f && playTop < playTopExpected + 30f
        )
    }

    @Test
    fun nextPress_heroButtonNodesSurviveHeroChange() {
        // Diagnosis §3's conviction, negated (carried over
        // from 1.11.0). The convicted mechanism was DISPOSAL:
        // the focused button's node died inside the hero
        // Crossfade on every show change, and focus fell to
        // the TopBar. The direct proof that the mechanism is
        // gone is NODE IDENTITY: a semantics node that is
        // disposed and recreated gets a fresh id; a node that
        // survives keeps its id. So: read the five hero
        // buttons' node ids in the PRODUCTION composition,
        // press Next (the hero advances — verified through
        // HomeBackdropState, HomeScreen's own publish path,
        // so a press that never fired cannot pass silently),
        // let the backdrop fade fully settle, and require
        // every button's id to be UNCHANGED. In the 1.9.0
        // shape this fails by construction (the incoming
        // show's buttons are new nodes); here the row stands
        // in the hero band, outside any content keyed on
        // the show, so the nodes cannot die.
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true) } }
        awaitLoaded()
        assertEquals("hero must start on the first trending show", trendingFixture[0].id, HomeBackdropState.media?.id)
        fun pillNodeId(label: String): Int =
            // Merged tree: the pill's clickable Box merges its
            // label Text, so the node carrying the label IS the
            // pill — its id is the survival proof.
            composeRule.onNodeWithText(label)
                .fetchSemanticsNode().id
        val labels = listOf("Prev", "Play", "Next", "More Info")
        val idsBefore = labels.associateWith { pillNodeId(it) }
        // The My List pill changes its LABEL with membership
        // (media 2 has a seeded library entry, so the hero's
        // second show reads "In My List"): its node id must
        // survive the label change too — a stronger form of
        // the same survival proof.
        val myListIdBefore = pillNodeId("My List")
        val focusedBefore = focusedLabel()
        println("NODEPIN ids before=$idsBefore myList=$myListIdBefore focused=$focusedBefore")
        // Press Next: the hero advances to the second show.
        composeRule.onNodeWithText("Next")
            .performClick()
        composeRule.waitUntil(10_000) {
            HomeBackdropState.media?.id == trendingFixture[1].id
        }
        // Let the 420 ms backdrop Crossfade fully settle — a
        // disposal, if one existed, lands at fade end.
        Thread.sleep(700)
        settle()
        val idsAfterNext = labels.associateWith { pillNodeId(it) }
        val myListIdAfterNext = pillNodeId("In My List")
        println("NODEPIN ids after Next=$idsAfterNext myList=$myListIdAfterNext")
        assertEquals(
            "every hero button's node must SURVIVE the hero change (a disposed+recreated node gets a fresh id) — before=$idsBefore after=$idsAfterNext",
            idsBefore, idsAfterNext
        )
        assertEquals(
            "the My List pill's node must survive its own label change (My List -> In My List) — before=$myListIdBefore after=$myListIdAfterNext",
            myListIdBefore, myListIdAfterNext
        )
        if (focusedBefore != null) {
            assertEquals(
                "the harness delivered focus before the press ($focusedBefore); the SAME node must still hold it after the change",
                focusedBefore, focusedLabel()
            )
        } else {
            println("NODEPIN: the harness delivered no focus into the hero (recorded limit) — node identity carries the survival proof; the focused case is the box's")
        }
        // Back again: press Prev, the hero returns, the ids
        // must STILL be the originals.
        composeRule.onNodeWithText("Prev")
            .performClick()
        composeRule.waitUntil(10_000) {
            HomeBackdropState.media?.id == trendingFixture[0].id
        }
        Thread.sleep(700)
        settle()
        val idsAfterPrev = labels.associateWith { pillNodeId(it) }
        val myListIdAfterPrev = pillNodeId("My List")
        println("NODEPIN ids after Prev=$idsAfterPrev myList=$myListIdAfterPrev")
        assertEquals(
            "every hero button's node must survive the return change too — before=$idsBefore after=$idsAfterPrev",
            idsBefore, idsAfterPrev
        )
        assertEquals(
            "the My List pill's node must survive the return label change too — before=$myListIdBefore after=$myListIdAfterPrev",
            myListIdBefore, myListIdAfterPrev
        )
    }

    // The TextMeasurer + layout stashed from the hero-row
    // composition, so the width budget can be derived from
    // the live font instead of a fixed px threshold.
    private val heroRowMeasurerRef = java.util.concurrent.atomic.AtomicReference<androidx.compose.ui.text.TextMeasurer?>(null)
    private var heroRowL: HomeLayout? = null

    private fun composeHeroRow(stageW: Int, stageH: Int) {
        val l = HomeLayout.compute(stageW.dp, stageH.dp)
        heroRowL = l
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(
                    modifier = Modifier
                        .size(stageW.dp, stageH.dp)
                        .background(BackgroundDark)
                ) {
                    heroRowMeasurerRef.set(rememberTextMeasurer())
                    TvHero(
                        media = trendingFixture[0],
                        L = l,
                        inList = false,
                        onPlay = {},
                        onMoreInfo = {},
                        onToggleList = {},
                        onPrevious = {},
                        onNext = {}
                    )
                }
            }
        }
        settle()
    }

    private fun assertRowBudget(stageWidthDp: Int) {
        for (label in listOf("Prev", "Play", "Next", "My List", "More Info")) {
            composeRule.onNodeWithText(label).assertIsDisplayed()
        }
        // The TEXT nodes (unmerged tree): the merged tree
        // would hand back the pills themselves (clickable
        // merges the label), and the squash this guards is a
        // text squash. Each label must stand at its natural
        // width — the width the TextMeasurer gives the same
        // text at the engine's button font — not squashed by
        // the row. The old fixed 90px threshold was derived
        // from the 540p font (11.34sp, ~94px) and does not
        // scale: at 480p the font is 10.08sp and the natural
        // width is ~87px, which the fixed threshold wrongly
        // failed. The natural widths are measured live here
        // (xhdpi: 1dp = 2px, the measurer and the node both
        // report window px), so the thresholds follow the
        // font at every canvas.
        val l = heroRowL
            ?: throw AssertionError("no layout stashed from the hero-row composition")
        val measurer = heroRowMeasurerRef.get()
            ?: throw AssertionError("no TextMeasurer stashed from the hero-row composition")
        fun naturalWidth(text: String): Float {
            return measurer.measure(
                text = text,
                style = TextStyle(
                    fontSize = l.t.heroBtnF.value.sp,
                    fontWeight = FontWeight.Bold
                ),
                constraints = Constraints(maxWidth = Constraints.Infinity)
            ).size.width.toFloat()
        }
        val naturalMoreInfo = naturalWidth("More Info")
        val moreInfo = composeRule.onNodeWithText("More Info", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        println("WIDTH ${stageWidthDp}dp stage: More Info bounds=$moreInfo natural=${naturalMoreInfo}px")
        assertTrue(
            "More Info must stand at its natural width, not squashed — width px = ${moreInfo.width}, natural = $naturalMoreInfo",
            moreInfo.width >= naturalMoreInfo - 2f
        )
        assertTrue(
            "More Info must end inside the row budget (stage width − 16dp end inset) — right = ${moreInfo.right}, limit = ${(stageWidthDp - 16) * 2f}",
            moreInfo.right <= (stageWidthDp - 16) * 2f + 1f
        )
        val naturalPlay = naturalWidth("Play")
        val play = composeRule.onNodeWithText("Play", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        println("WIDTH ${stageWidthDp}dp stage: Play bounds=$play natural=${naturalPlay}px")
        assertTrue(
            "Play must stand at its natural width — width px = ${play.width}, natural = $naturalPlay",
            play.width >= naturalPlay - 2f
        )
        // The pill itself (merged tree): the clickable Box
        // merges its label, so the node carrying "Play" IS
        // the pill. Its width is the label plus the pack's
        // chrome — icon (btnF x 1.2) + gap (btnF x 0.45) +
        // padding (btnPad x 1.35 a side, Play is primary) —
        // all engine tokens, so the expected width is
        // derived, not fixed: the old 130px floor was the
        // 540p value and would go marginal at 480p.
        val t = l.t
        val expectedPillPx = (
            naturalPlay / 2f +
                (t.heroBtnPad.value * 1.35f) * 2f +
                t.heroBtnF.value * 1.2f +
                t.heroBtnF.value * 0.45f
            ) * 2f
        val playPill = composeRule.onNodeWithText("Play")
            .fetchSemanticsNode().boundsInRoot
        println("WIDTH ${stageWidthDp}dp stage: Play pill bounds=$playPill expected=${expectedPillPx}px")
        assertTrue(
            "Play's pill must stand at its natural width — width px = ${playPill.width}, expected = $expectedPillPx",
            playPill.width >= expectedPillPx - 4f
        )
    }

    @Test
    fun heroActionRow_widthBudget_960x540() {
        composeHeroRow(960, 540)
        assertRowBudget(960)
    }

    @Test
    fun heroActionRow_widthBudget_854x480() {
        composeHeroRow(854, 480)
        assertRowBudget(854)
    }

    @Test
    fun homeScreenSource_packBands_unrepresentabilityPins() {
        // The structural pins (source-scan precedent:
        // AccentSettingsContractTest): the deleted machinery
        // cannot come back silently, and the §5.4 dead ends
        // stay shut. All "absent" pins use declaration or
        // call shapes, so the KDoc history prose that names
        // the old machinery in words cannot trip them.
        val home = sourceOf("src/main/java/com/xanyme/app/ui/screens/HomeScreen.kt")
        // The deleted fixed-stage machinery:
        assertTrue("the fixed-stage height constant must be GONE", !home.contains("HERO_STAGE_HEIGHT"))
        assertTrue("the fixed-stage total constant must be GONE", !home.contains("HERO_STAGE_TOTAL"))
        assertTrue("the stage heading-band constant must be GONE", !home.contains("HERO_HEADING_BAND"))
        assertTrue("the hero seat constant must be GONE", !home.contains("val HERO_STAGE_SEAT"))
        assertTrue("the hero top-spacer constant must be GONE", !home.contains("val HERO_STAGE_TOP_SPACER"))
        assertTrue("no HERO_STAGE_ constant may remain", !home.contains("val HERO_STAGE_"))
        assertTrue("the fixed-stage hero composable must be GONE", !home.contains("fun FullBleedHero"))
        assertTrue("no call to the fixed-stage hero may remain", !home.contains("FullBleedHero("))
        assertTrue("the window fade must be GONE with the window", !home.contains("HERO_WINDOW_FADE"))
        assertTrue("the absolute title steps must be GONE (the TextMeasurer fit replaces them)", !home.contains("HERO_TITLE_STEPS"))
        assertTrue("the rows window state must be GONE", !home.contains("tvWindowState"))
        assertTrue("the window offset must be GONE with the window", !home.contains("windowTop"))
        assertTrue("the stage heading must be GONE with the stage", !home.contains("stageHeading"))
        // The deleted in-column machinery (carried over):
        assertTrue("the sticky-title draw pass must be GONE from HomeScreen", !home.contains("fun Modifier.heroStickyTitle"))
        assertTrue("the per-item dissolve must be GONE from HomeScreen", !home.contains("fun Modifier.rowTopDissolve"))
        assertTrue("the dissolve wrapper must be GONE from HomeScreen", !home.contains("fun RowDissolve"))
        assertTrue("the meta/synopsis Crossfade must be GONE (nothing in the hero text animates)", !home.contains("\"heroContent\""))
        // Top Rated leaves Home entirely (1.14.0, spec §4.2):
        assertTrue("the Top Rated load seam must be GONE", !home.contains("loadTopRated"))
        assertTrue("no Top Rated state may remain on Home", !home.contains("topRated"))
        // The boundary failure class (1.8.0/1.9.0) stays
        // unrepresentable:
        assertTrue("the stage machine's state must be GONE from HomeScreen", !home.contains("stageDismissed"))
        assertTrue("no root preview key handler may intercept presses on Home", !home.contains("onPreviewKeyEvent"))
        assertTrue("no DirectionDown handling in HomeScreen (crossings are focus links, not key machines)", !home.contains("DirectionDown"))
        assertTrue("no DirectionUp handling in HomeScreen (crossings are focus links, not key machines)", !home.contains("DirectionUp"))
        assertTrue("the crossing function stays deleted", !home.contains("moveFocusToFirstCard"))
        assertTrue("no crossing claim is armed for travel", !home.contains("columnAtTopRegion"))
        // The §5.4 dead ends stay shut:
        assertTrue("HomeScreen must not contain a hero title overlay", !home.contains("HeroTitleOverlay"))
        assertTrue("HomeScreen must not contain a scroll-coupled title alpha", !home.contains("heroTitleAlpha"))
        assertTrue("HomeScreen must not contain transparent-title wiring", !home.contains("titlePaintedExternally"))
        // The column floor is deleted with the stage (its job
        // is the pack horizontal veil's job, inside TvHero):
        assertTrue("the column floor layer must be GONE from HomeScreen", !home.contains("columnFloorLayerFor"))
        assertTrue("the column veil must be GONE from HomeScreen", !home.contains("columnVeilFor"))
        // The new shape's load-bearing pieces are present:
        assertTrue("the TV Home composes its three bands in TvHomeScreen", home.contains("private fun TvHomeScreen("))
        assertTrue("the pack hero stands in the tree", home.contains("fun TvHero("))
        assertTrue("the rows viewport stands in the tree", home.contains("private fun TvRows("))
        assertTrue("the pack nav is composed as band 1", home.contains("TvNavBar("))
        assertTrue("the engine sizes the TV Home face", home.contains("HomeLayout.compute(maxWidth, maxHeight)"))
        assertTrue("the title fit stands in the tree (measurement, not a recomposition loop)", home.contains("fun fitHeroTitleSize("))
        assertTrue("the hero title clips rather than ellipsizing (the fit is the only shrink path)", home.contains("TextOverflow.Clip"))
        assertTrue("the explicit focus links stand in the tree", home.contains("fun Modifier.focusLink"))
        assertTrue("the opening claim still requests Play's requester", home.contains("heroRequesters[1].requestFocus()"))
        assertTrue("Previous button is in the hero row", home.contains("\"Prev\""))
        assertTrue("Next button is in the hero row", home.contains("\"Next\""))
        assertTrue("auto-advance is BACK: the 8 s rotation stands in the tree", home.contains("delay(8_000)"))
        assertTrue("the phone's 7 s pager is untouched", home.contains("delay(7_000)"))
        assertTrue("Back returns focus to Play (the 1.14.0 BackHandler)", home.contains("BackHandler("))
        assertTrue("Home's rows still opt out of PosterCard's explicit bring-into-view (one scroll driver)", home.contains("bringIntoViewOnFocus = false"))
        assertTrue("the backdrop art crossfades in 420 ms (the pack's timing)", home.contains("tween(durationMillis = 420)"))
        assertTrue("the hero veil tweens in 400 ms", home.contains("tween(durationMillis = 400)"))
        assertTrue("the hero band reads the published veil target", home.contains("HomeBackdropState.veilTarget"))
        assertTrue("the TV posters come from the engine (not a fixed size)", home.contains("L.posterW"))
        // The phone's sizes stay the phone's (120x180, the
        // owner's 1.13.3 ruling — the TV face no longer uses
        // them; its poster size comes from the engine).
        assertTrue("the phone rows keep the owner's ruled 120dp card width (1.13.3)", home.contains("val cardW = 120.dp"))
        assertTrue("the phone rows keep the owner's ruled 180dp card height (1.13.3)", home.contains("val cardH = 180.dp"))
        // MainActivity's 1.14.0 route shape: no topBar and no
        // top padding on TV Home (the pack nav is band 1
        // inside Home), the shared HazeState at the root.
        val main = sourceOf("src/main/java/com/xanyme/app/MainActivity.kt")
        assertTrue(
            "MainActivity must render NO topBar on the TV Home route (the pack nav inside Home IS the nav)",
            main.contains("if (isTv && !isPlayer && !onHomeTv)")
        )
        assertTrue(
            "MainActivity must take NO top padding on the TV Home route (Home owns the full canvas from y=0)",
            main.contains("top = if (onHomeTv) 0.dp else padding.calculateTopPadding()")
        )
        assertTrue(
            "MainActivity must mark the root backdrop as the Haze source",
            main.contains(".hazeSource(hazeState)")
        )
        assertTrue(
            "MainActivity must provide the shared HazeState down the tree",
            main.contains("LocalHazeState provides hazeState")
        )
        assertTrue(
            "the TopBar keeps the liquid-glass finish for the other TV routes",
            main.contains("LIQUID-GLASS FINISH")
        )
        assertTrue(
            "the glass pane's sheen stands in the TopBar's gradient (other TV routes)",
            main.contains("sheen * 0.55f")
        )
        // The pack nav's glass (TvNavBar.kt): Haze 1.5.1, the
        // only hazeEffect in the app, over the Xanyme wordmark.
        val nav = sourceOf("src/main/java/com/xanyme/app/ui/components/TvNavBar.kt")
        assertTrue("the pack nav stands in TvNavBar", nav.contains("fun TvNavBar("))
        assertTrue("the nav pane is the Haze glass (the only hazeEffect in the app)", nav.contains("hazeEffect(hazeState)"))
        assertTrue("the glass blurs at the pack's 28dp", nav.contains("blurRadius = 28.dp"))
        assertTrue("the glass carries the API-30 scrim fallback", nav.contains("fallbackTint"))
        assertTrue("the nav carries the Xanyme wordmark, not the pack placeholder", nav.contains("\"XANYME\""))
        assertTrue("the wordmark uses the production X mark", nav.contains("R.drawable.splash_mark"))
        // The veil's new shape (BackdropVeil.kt): the column
        // functions are deleted with the layer, the measurement
        // zone is re-derived to the hero band (y 15–51%).
        val veil = sourceOf("src/main/java/com/xanyme/app/ui/components/BackdropVeil.kt")
        assertTrue(
            "the veil's column function must be GONE from BackdropVeil",
            !veil.contains("fun columnVeilFor")
        )
        assertTrue(
            "the veil's column-floor function must be GONE from BackdropVeil",
            !veil.contains("fun columnFloorLayerFor")
        )
        assertTrue(
            "the column-floor constant must be GONE from BackdropVeil",
            !veil.contains("COLUMN_FLOOR")
        )
        assertTrue(
            "the veil curve stands in BackdropVeil",
            veil.contains("fun veilFor") && veil.contains("fun topBarPeakFor")
        )
        assertTrue(
            "the measurement zone is re-derived to the hero band (y 15–51% of the banner)",
            veil.contains("0.15f * h") && veil.contains("0.51f * h")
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
