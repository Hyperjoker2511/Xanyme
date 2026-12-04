package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performSemanticsAction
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
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.ui.components.HomeBackdropState
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.screens.FullBleedBackdrop
import com.xanyme.app.ui.screens.FullBleedHero
import com.xanyme.app.ui.screens.HomeScreen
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
 * GATE for the hero (1.13.0 — THE FIXED STAGE; this class's
 * 1.11.0 form gated the in-column hero and is replaced, with
 * the ledger below).
 *
 * THE DESIGN UNDER GATE (owner's composite ruling,
 * 2026-12-04 — the outside redesign pack's structure at the
 * app's sizes, under the app's backdrop rules;
 * HERO-REDESIGN-SIFT-2026-12-04 §5/§7 and
 * TITLE-RESEARCH-ROUND4-2026-12-04): TV Home is a root Box —
 * the app-root backdrop (the only animated layer), the
 * FIXED hero stage as a plain sibling layer composed
 * directly against the current show, and the rows in their
 * own LazyColumn windowed beneath the stage. The hero is
 * NOT a lazy item any more: its seat, top spacer, the
 * sticky-title draw pass and the per-item dissolve are
 * DELETED, and nothing in the hero text animates (the
 * 1.12.4 meta/synopsis Crossfade is gone too). The stage is
 * laid out from RESERVED MAXIMUMS — title zone 112dp
 * (48sp, explicit 56sp line height, bottom-anchored,
 * step-down via onTextLayout, never an ellipsis), meta
 * 20dp, synopsis 44dp, buttons 56dp — 280dp of stage over
 * a 188dp rows window in the 468dp TV content box.
 *
 * WHY: four builds (1.12.1–1.12.4) failed to move the hero
 * title's missing first line, and research round 4 —
 * reading the shipped Compose 1.7.6 artifacts — cleared the
 * string, the layout and the recorded draw, leaving the
 * lazy item's own framework GraphicsLayer (first presented
 * damaged on the box's hardware pipeline when the title
 * swaps on-screen under the backdrop's animation) as the
 * surface the symptom lives on. This design deletes that
 * surface from the hero. The gate therefore pins the NEW
 * structure's properties:
 *
 *  1. SOURCE PINS (homeScreenSource_fixedStage_*): the
 *     deleted machinery cannot come back silently — no
 *     sticky draw pass, no dissolve, no seat/spacer
 *     constants, no "heroContent" Crossfade, no root key
 *     handler, no §5.4 dead ends (sibling title overlay,
 *     scroll-coupled title alpha, transparent-title
 *     wiring) — and the new shape's load-bearing pieces
 *     are present (the stage geometry, the focus links,
 *     the claim, the buttons, one scroll driver per row).
 *  2. PRODUCTION REST (productionRest_*): at rest the hero
 *     title is WHOLE in the fixed title zone (both line
 *     bands carry ink), Play stands displayed, and the
 *     first row's heading stands inside the rows window
 *     below the stage.
 *  3. THE FIXED-STAGE PIN (productionRest_*): scrolling
 *     the rows window does NOT move Play (its semantics
 *     bounds are unchanged) and the title's ink stays in
 *     its zone — the exact inverse of the 1.11.0 pin (Play
 *     MUST move), true of this design by construction and
 *     false of every in-column build.
 *  4. SWEEP (sweep_*): at every scroll offset of the rows
 *     window, the stage is fully present — title ink in
 *     its zone AND Play-pill ink in its zone. (The retired
 *     nameless-hero property is subsumed: the stage never
 *     leaves, so there is no offset at which the hero
 *     could be nameless.)
 *  5. RESERVED MAXIMUMS (reservedMaximums_*): a one-line
 *     title and a two-line title put Play at the SAME
 *     position — nothing below the title moves — and the
 *     one-line title sits BOTTOM-anchored in its zone
 *     (ink in the lower band, none in the upper).
 *  6. STEP-DOWN (extremeTitle_*): a title far beyond two
 *     lines at 48sp still lands as ink inside the title
 *     zone (the onTextLayout step-down), with the action
 *     row displayed below it.
 *  7. NODE SURVIVAL (nextPress_*): carried over verbatim
 *     in substance from 1.11.0 — the five hero stops'
 *     semantics ids are unchanged across a Next and a
 *     Prev press (the disposal mechanism's direct
 *     negation), the hero's advance verified through
 *     HomeBackdropState.
 *  8. WIDTH BUDGET (heroActionRow_widthBudget_*): carried
 *     over — at 960x540 and 854x480 the five stops stand
 *     at natural width.
 *
 * WHAT REMAINS BOX-ONLY, stated plainly: the focus
 * LANDINGS of the new explicit links (Down from a hero
 * button into the rows window, Up back to Play, the
 * chain through the banner/notice buttons, the first
 * row's remembered entry card). Focus delivery into lazy
 * rows is dead in this harness (recorded since 1.3.0), so
 * no off-box gate can convict a landing failure; the links
 * themselves are pinned in source (pin 1), their targets
 * are always-composed nodes, and the owner's remote is the
 * verdict — as it was for the stage crossings in
 * 1.8.0/1.9.0 and for intra-list travel in 1.11.0. The
 * title's wholeness on the box's hardware pipeline (the
 * round-4 surface) is likewise the box's verdict: this
 * harness renders in software and cannot reproduce it.
 *
 * CHANGED IN 1.13.0 (ledger — no silent weakening):
 *  - productionRest_heroItemInColumn_* REPLACED by tests
 *    2+3: the hero-is-item-0 assertions invert — Play must
 *    now NOT move when the rows scroll, and the sticky's
 *    absence assertion is deleted with the sticky itself
 *    (the stage never scrolls away, so there is no
 *    hand-over to assert).
 *  - sweep_neverNamelessHero REPLACED by test 4's stronger
 *    form (the stage's full presence at every offset).
 *  - scrolledToFirstRowLanding_stickyNamesHero DELETED
 *    with the sticky: the settled scrolled state it gated
 *    no longer exists — the stage names the show at every
 *    scroll position, which test 4 asserts continuously.
 *  - homeScreenSource_boundaryDeleted_* REPLACED by pin 1
 *    (the deleted set is now the in-column machinery; the
 *    §5.4 dead-end assertions carry over verbatim).
 *  - nextPress_* and heroActionRow_widthBudget_* carry
 *    over (the button row is the shipped stops verbatim).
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
        // The in-memory Room database (the standard Robolectric
        // construction). Two progress rows make Continue
        // Watching the first row, media 2 its first card.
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
        }
    }

    @After
    fun tearDown() {
        TvFocusMemory.lastDetailsId = null
        HomeBackdropState.media = null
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
    private val ratedFixture = listOf(media(12, "Twelfth Show"), media(13, "Thirteenth Show"))
    private val allFixture = trendingFixture + airingFixture + seasonFixture + ratedFixture

    /**
     * MainActivity's nesting (root backdrop + transparent
     * Scaffold + real TopBar + padded content Box) around the
     * REAL HomeScreen, fed through the AniList seam.
     */
    @androidx.compose.runtime.Composable
    private fun ProductionHomeReal(fullRows: Boolean, trending: List<Media> = trendingFixture) {
        Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
            FullBleedBackdrop(media = HomeBackdropState.media)
            Scaffold(
                containerColor = Color.Transparent,
                topBar = { TopBar(currentRoute = "home", onNavigate = {}) }
            ) { padding ->
                Box(modifier = Modifier.fillMaxSize().padding(padding)) {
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
                        loadTopRated = { if (fullRows) ratedFixture else emptyList() },
                        loadMediaById = { id -> (trending + allFixture).firstOrNull { it.id == id } }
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

    /** Wait until the seam load has landed and the hero's Play is composed. */
    private fun awaitLoaded() {
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("▶  Play").fetchSemanticsNodes().isNotEmpty()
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

    // The fixed stage's zones (xhdpi: 1dp = 2px; the content
    // box starts at screen y = 72dp = 144px for the TopBar):
    // title zone = content 8..120dp -> screen [160, 384]px,
    // its two 56dp line bands at [160, 272] and [272, 384];
    // sampled inside the bands, clear of their edges.
    private fun titleLine1Ink(bmp: Bitmap): Int = inkRows(bmp, 176, 256)
    private fun titleLine2Ink(bmp: Bitmap): Int = inkRows(bmp, 288, 368)
    private fun titleInk(bmp: Bitmap): Int = titleLine1Ink(bmp) + titleLine2Ink(bmp)

    /** Play-pill ink (the white filled pill) in the action
     *  row's zone: content 224..280dp -> screen [592, 704]px;
     *  Play stands after Prev, at roughly x [336, 582]px. */
    private fun buttonsInk(bmp: Bitmap): Int = inkRows(bmp, 610, 690, x0 = 340, x1 = 580)

    /** The first row's heading ink inside the rows window:
     *  the window starts at content 280dp -> screen 704px;
     *  the heading text stands at its top. */
    private fun headingInk(bmp: Bitmap): Int = inkRows(bmp, 706, 744, x0 = 96, x1 = 700)

    private fun assertStagePresent(bmp: Bitmap, where: String) {
        val title = titleInk(bmp)
        val buttons = buttonsInk(bmp)
        println("STAGE $where titleInk=$title buttonsInk=$buttons")
        assertTrue(
            "$where: the fixed stage must be FULLY present — hero title ink in its zone = $title, Play-pill ink = $buttons",
            title >= 4 && buttons > 0
        )
    }

    /** The rows window's column node id, identified
     *  structurally: the scrollable ANCESTOR of the first
     *  row's heading. */
    private fun rowsWindowColumnId(): Int? {
        val heading = composeRule.onAllNodesWithText("Continue Watching")
            .fetchSemanticsNodes().firstOrNull() ?: return null
        var node = heading.parent
        while (node != null &&
            runCatching { node.config[SemanticsActions.ScrollBy] }.isFailure
        ) {
            node = node.parent
        }
        return node?.id
    }

    /** Scroll the rows window so item [index] stands at its
     *  top. DRIVER LEDGER (three forms tried, CI evidence):
     *  ScrollBy on every scroll node — 0px of travel; ScrollBy
     *  on the column node itself (bounds 0,704→1920,1080,
     *  identified two ways) — 0px, in merged and unmerged
     *  trees, before and after settle: this harness does not
     *  consume ScrollBy on the padded window column.
     *  ScrollToIndex on the same node scrolls for real (the
     *  diagnostic run watched the CW row leave composition).
     *  The box's D-pad travel is unaffected — this is a
     *  harness driver fact, recorded here so no one re-tries
     *  the dead forms. */
    private fun scrollWindowToIndex(index: Int) {
        val columnId = rowsWindowColumnId() ?: return
        val matcher = androidx.compose.ui.test.SemanticsMatcher("rows window column") { it.id == columnId }
        composeRule.onNode(matcher)
            .performSemanticsAction(SemanticsActions.ScrollToIndex) { it(index) }
        settle()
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
    fun productionRest_fixedStage_titleWhole_firstRowHeadingInWindow_stageDoesNotMove() {
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true) } }
        awaitLoaded()
        composeRule.onNodeWithText("▶  Play").assertIsDisplayed()
        val bmp = capture()
        // The hero title is present and WHOLE in the fixed
        // title zone: both line bands carry ink.
        val line1 = titleLine1Ink(bmp)
        val line2 = titleLine2Ink(bmp)
        println("STAGE rest title line1=$line1 line2=$line2")
        assertTrue("rest: hero title line 1 must render whole in the fixed zone — ink rows = $line1", line1 >= 2)
        assertTrue("rest: hero title line 2 must render whole in the fixed zone — ink rows = $line2", line2 >= 2)
        // The first row's heading stands inside the rows
        // window, below the stage.
        val heading = headingInk(bmp)
        println("STAGE rest headingInk=$heading")
        assertTrue("rest: the first row's heading must stand in the rows window — ink rows = $heading", heading >= 1)
        assertStagePresent(bmp, "rest")
        // THE FIXED-STAGE PIN (the 1.11.0 composition pin,
        // inverted): Play is NOT an item of the rows column,
        // so scrolling the rows window must NOT move it — and
        // the title's ink must stay in its zone. (A sibling
        // stage could never move Play in 1.11.0's world; an
        // item of the column could never hold still. This
        // assertion is true of this design by construction
        // and false of every in-column build.)
        val playTop0 = composeRule.onNodeWithText("▶  Play")
            .fetchSemanticsNode().boundsInRoot.top
        val headingTop0 = composeRule.onAllNodesWithText("Continue Watching")
            .fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
        scrollWindowToIndex(2)
        // The scroll must be REAL for the pin below to mean
        // anything: the first row's heading has moved up out
        // of its rest place (disposed past the window top, or
        // standing at least 100px higher).
        val headingTop1 = composeRule.onAllNodesWithText("Continue Watching")
            .fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
        println("STAGE pin travel: heading $headingTop0 -> $headingTop1")
        assertTrue(
            "the rows window must actually scroll for this pin — heading $headingTop0 -> $headingTop1",
            headingTop0 != null && (headingTop1 == null || headingTop0 - headingTop1 >= 100f)
        )
        val playTop1 = composeRule.onAllNodesWithText("▶  Play")
            .fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
        println("STAGE pin: Play top before=$playTop0 after rows scroll=$playTop1")
        assertTrue(
            "the stage must NOT move when the rows window scrolls (it is a fixed sibling layer, not a list item) — Play top $playTop0 -> $playTop1",
            playTop1 != null && kotlin.math.abs(playTop1 - playTop0) < 2f
        )
        assertStagePresent(capture(), "rest after rows scroll")
    }

    @Test
    fun sweep_stageAlwaysPresent() {
        // THE SWEEP: the rows window is scrolled through its
        // items and the stage's FULL presence is asserted at
        // EVERY stop — the stage never leaves, so the hero is
        // named at every offset by construction. (Driver:
        // ScrollToIndex — see scrollWindowToIndex's ledger.)
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = false) } }
        awaitLoaded()
        assertStagePresent(capture(), "sweep rest")
        fun headingTop(text: String): Float? {
            val nodes = composeRule.onAllNodesWithText(text).fetchSemanticsNodes()
            if (nodes.isEmpty()) return null
            val b = nodes.first().boundsInRoot
            return if (b.width == 0f && b.height == 0f) null else b.top
        }
        val cwRest = headingTop("Continue Watching")
        assertTrue("sweep rest: the 'Continue Watching' heading must be composed", cwRest != null)
        // Item indices in the window (no banner/notice in
        // this fixture): 0 = Continue Watching, 1 = spacer,
        // 2 = Trending Now, 3 = trailing spacer.
        for (index in listOf(1, 2, 3)) {
            scrollWindowToIndex(index)
            assertStagePresent(capture(), "sweep at item $index")
            println("STAGE sweep item $index: CW top=${headingTop("Continue Watching")} Trending top=${headingTop("Trending Now")}")
        }
        val cwEnd = headingTop("Continue Watching")
        assertTrue(
            "sweep: the window must actually travel — the CW heading left its rest place ($cwRest -> $cwEnd)",
            cwEnd == null || cwRest!! - cwEnd >= 100f
        )
        val trendingEnd = headingTop("Trending Now")
        assertTrue(
            "sweep: the last row's heading must stand in the window at the travel end — top = $trendingEnd",
            trendingEnd != null && trendingEnd >= 700f && trendingEnd <= 900f
        )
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
        val playTopTwoLine = composeRule.onNodeWithText("▶  Play")
            .fetchSemanticsNode().boundsInRoot.top
        composeRule.onNodeWithText("Next  ›", useUnmergedTree = true)
            .onParent()
            .performClick()
        composeRule.waitUntil(10_000) {
            HomeBackdropState.media?.id == mixed[1].id
        }
        Thread.sleep(700)
        settle()
        val playTopOneLine = composeRule.onNodeWithText("▶  Play")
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
        // two lines at 48sp must still land INSIDE the title
        // zone (the onTextLayout step-down shrinks it until
        // two lines fit) — ink in the zone, and the action
        // row displayed below it at the reserved offset.
        val extreme = media(
            1,
            "The Incredibly Long and Winding Tale of the Wandering Knight Who " +
                "Wandered Far Beyond Every Border of the Known and Mapped World"
        )
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(
                    modifier = Modifier
                        .size(960.dp, 540.dp)
                        .background(BackgroundDark)
                ) {
                    FullBleedHero(
                        media = extreme,
                        inList = false,
                        onPlay = {},
                        onMoreInfo = {},
                        onToggleList = {},
                        onPrevious = {},
                        onNext = {},
                        topSpacer = 0.dp
                    )
                }
            }
        }
        settle()
        composeRule.onNodeWithText("▶  Play").assertIsDisplayed()
        val bmp = capture()
        // Direct composition: no TopBar — the stage starts at
        // the box's top, the title zone is [0, 224]px, the
        // action row at [464, 576]px.
        val zoneInk = inkRows(bmp, 8, 216)
        println("STAGE extreme title zoneInk=$zoneInk")
        assertTrue(
            "extreme title: the stepped-down title must still paint inside its zone — ink rows = $zoneInk",
            zoneInk >= 3
        )
        val playTop = composeRule.onNodeWithText("▶  Play")
            .fetchSemanticsNode().boundsInRoot.top
        println("STAGE extreme title Play top=$playTop")
        assertTrue(
            "extreme title: Play must stand at the reserved offset (zone 224 + gaps/meta/synopsis 168 = ~464px at topSpacer 0, within a line's tolerance) — top = $playTop",
            playTop > 420f && playTop < 520f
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
        // in the fixed stage, outside any content keyed on
        // the show, so the nodes cannot die.
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true) } }
        awaitLoaded()
        assertEquals("hero must start on the first trending show", trendingFixture[0].id, HomeBackdropState.media?.id)
        fun pillNodeId(label: String): Int =
            composeRule.onNodeWithText(label, useUnmergedTree = true)
                .onParent()
                .fetchSemanticsNode().id
        val labels = listOf("‹  Prev", "▶  Play", "Next  ›", "+  My List", "More Info")
        val idsBefore = labels.associateWith { pillNodeId(it) }
        val focusedBefore = focusedLabel()
        println("NODEPIN ids before=$idsBefore focused=$focusedBefore")
        // Press Next: the hero advances to the second show.
        composeRule.onNodeWithText("Next  ›", useUnmergedTree = true)
            .onParent()
            .performClick()
        composeRule.waitUntil(10_000) {
            HomeBackdropState.media?.id == trendingFixture[1].id
        }
        // Let the 400 ms backdrop Crossfade fully settle — a
        // disposal, if one existed, lands at fade end.
        Thread.sleep(700)
        settle()
        val idsAfterNext = labels.associateWith { pillNodeId(it) }
        println("NODEPIN ids after Next=$idsAfterNext")
        assertEquals(
            "every hero button's node must SURVIVE the hero change (a disposed+recreated node gets a fresh id) — before=$idsBefore after=$idsAfterNext",
            idsBefore, idsAfterNext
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
        composeRule.onNodeWithText("‹  Prev", useUnmergedTree = true)
            .onParent()
            .performClick()
        composeRule.waitUntil(10_000) {
            HomeBackdropState.media?.id == trendingFixture[0].id
        }
        Thread.sleep(700)
        settle()
        val idsAfterPrev = labels.associateWith { pillNodeId(it) }
        println("NODEPIN ids after Prev=$idsAfterPrev")
        assertEquals(
            "every hero button's node must survive the return change too — before=$idsBefore after=$idsAfterPrev",
            idsBefore, idsAfterPrev
        )
    }

    private fun composeHeroRow(stageW: Int, stageH: Int) {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(
                    modifier = Modifier
                        .size(stageW.dp, stageH.dp)
                        .background(BackgroundDark)
                ) {
                    FullBleedHero(
                        media = trendingFixture[0],
                        inList = false,
                        onPlay = {},
                        onMoreInfo = {},
                        onToggleList = {},
                        onPrevious = {},
                        onNext = {},
                        topSpacer = 0.dp
                    )
                }
            }
        }
        settle()
    }

    private fun assertRowBudget(stageWidthDp: Int) {
        for (label in listOf("‹  Prev", "▶  Play", "Next  ›", "+  My List", "More Info")) {
            composeRule.onNodeWithText(label).assertIsDisplayed()
        }
        // xhdpi qualifiers: 1dp = 2px. More Info's natural text
        // width at 16sp is ≈76dp ≈ 152px; the 1.9.0 squash
        // compressed it into ≈40dp ≈ 80px. 130px separates the
        // two with room for font variance.
        val moreInfo = composeRule.onNodeWithText("More Info")
            .fetchSemanticsNode().boundsInRoot
        println("WIDTH ${stageWidthDp}dp stage: More Info bounds=$moreInfo")
        assertTrue(
            "More Info must stand at its natural width, not squashed — width px = ${moreInfo.width}",
            moreInfo.width >= 130f
        )
        assertTrue(
            "More Info must end inside the row budget (stage width − 16dp end inset) — right = ${moreInfo.right}, limit = ${(stageWidthDp - 16) * 2f}",
            moreInfo.right <= (stageWidthDp - 16) * 2f + 1f
        )
        val play = composeRule.onNodeWithText("▶  Play")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Play must stand at its natural width — width px = ${play.width}",
            play.width >= 110f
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
    fun homeScreenSource_fixedStage_unrepresentabilityPins() {
        // The structural pins (source-scan precedent:
        // AccentSettingsContractTest): the deleted machinery
        // cannot come back silently, and the §5.4 dead ends
        // stay shut.
        val home = sourceOf("src/main/java/com/xanyme/app/ui/screens/HomeScreen.kt")
        // The deleted in-column machinery (declarations, so
        // the historical prose that names them in the title
        // ledger cannot trip the pins):
        assertTrue("the sticky-title draw pass must be GONE from HomeScreen", !home.contains("fun Modifier.heroStickyTitle"))
        assertTrue("the per-item dissolve must be GONE from HomeScreen", !home.contains("fun Modifier.rowTopDissolve"))
        assertTrue("the dissolve wrapper must be GONE from HomeScreen", !home.contains("fun RowDissolve"))
        assertTrue("the hero seat constant must be GONE", !home.contains("val HERO_STAGE_SEAT"))
        assertTrue("the hero top-spacer constant must be GONE", !home.contains("val HERO_STAGE_TOP_SPACER"))
        assertTrue("the meta/synopsis Crossfade must be GONE (nothing in the hero text animates)", !home.contains("\"heroContent\""))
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
        // The new shape's load-bearing pieces are present:
        assertTrue("the hero still composes FullBleedHero (now the fixed stage block)", home.contains("FullBleedHero("))
        assertTrue("the stage geometry stands in the tree", home.contains("val HERO_STAGE_HEIGHT"))
        assertTrue("the rows window is offset by the stage height", home.contains("HERO_STAGE_HEIGHT else 0.dp"))
        assertTrue("the explicit focus links stand in the tree", home.contains("fun Modifier.focusLink"))
        assertTrue("the opening claim still requests Play's requester", home.contains("playRequester.requestFocus()"))
        assertTrue("Previous button is in the hero row", home.contains("‹  Prev"))
        assertTrue("Next button is in the hero row", home.contains("Next  ›"))
        assertTrue("the 8 s rotation stays deleted", !home.contains("delay(8000)"))
        assertTrue("Home's rows still opt out of PosterCard's explicit bring-into-view (one scroll driver)", home.contains("bringIntoViewOnFocus = false"))
        assertTrue("the title step-down stands in the tree (never-truncate)", home.contains("HERO_TITLE_STEPS"))
        assertTrue("the hero title clips rather than ellipsizing (the step-down is the only shrink path)", home.contains("TextOverflow.Clip"))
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
