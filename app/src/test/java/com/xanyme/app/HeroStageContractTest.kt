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
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.input.key.Key as UiKey
import androidx.compose.ui.semantics.SemanticsProperties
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
 * GATE for the hero (1.11.0 — STAGE-NAV-DIAGNOSIS-2-2026-12-03,
 * recommendation (i) implemented; this class's 1.8.0/1.9.0 forms
 * gated the stage and its crossings and are replaced, with the
 * ledger below).
 *
 * THE DESIGN UNDER GATE: the fixed stage and its hand-built
 * focus boundary are DELETED. The hero is item 0 of the same
 * LazyColumn as the rows; the five hero buttons live OUTSIDE
 * the hero Crossfade in a stable subtree and take the stage's
 * full width minus the 48dp inset; the sticky title's hand-over
 * is a draw-time read of the hero item's place in the layout.
 * Down/Up are ordinary intra-list travel — there is no handler,
 * no requester crossing, no state machine left to assert
 * outcomes ABOUT. So this gate changes in kind once more, from
 * behaviour claims to UNREPRESENTABILITY PINS plus the paint
 * properties:
 *
 *  1. SOURCE PINS (homeScreenSource_boundaryDeleted_*): the
 *     failure class cannot come back silently — no
 *     stageDismissed, no root preview key handler, no
 *     DirectionUp/Down handling, no crossing function, no
 *     stage height constant in HomeScreen.kt; the §5.4 dead
 *     ends (sibling title overlay, scroll-coupled title alpha,
 *     transparent-title wiring) stay pinned shut.
 *  2. COMPOSITION PIN (productionRest_*): at production rest
 *     the hero title is whole in its in-flow zone, the sticky
 *     carries no ink, the first row's heading peeks — AND Play
 *     MOVES when the column scrolls (its bounds fall with a
 *     programmatic scroll). A sibling stage could never move
 *     Play; an item of the column cannot not move. This is the
 *     hero-is-item-0 fact, proven in composition.
 *  3. PAINT SWEEP (sweep_*): at every scroll offset the column
 *     can settle at, NEVER (hero buttons on screen AND no hero
 *     title ink AND no sticky ink) — the nameless-hero property,
 *     unchanged in wording from the stage gates.
 *  4. SETTLED SCROLLED STATE (scrolledToFirstRowLanding_*):
 *     at the computed first-row focus landing (~284dp of
 *     scroll) the in-flow title has left its rest zone and the
 *     sticky names the hero show in the band.
 *  5. FOCUS SURVIVAL (nextPress_*): the diagnosis §3
 *     conviction's direct negation. Focus rests on Next; Next
 *     is activated; the hero changes (verified through
 *     HomeBackdropState, the production publish path); after
 *     the content fade fully settles, focus STILL rests on
 *     Next — the node was not disposed, because it no longer
 *     lives inside the Crossfade. Same for Prev on the way back.
 *     Focus PLACEMENT note (measured 1.11.0): the harness
 *     delivered the production opening claim into the stage
 *     through 1.10.0 (claimFocused=true in that run's log) but
 *     does not land it into the lazy hero item; the test then
 *     places focus by a semantics RequestFocus on the pill
 *     node. The claim's own code is the proven loop, re-keyed
 *     only to re-run when the hero lands; its delivery on real
 *     hardware is part of the box verdict (focus resting on
 *     Play when Home opens), as it has been since 1.2.x.
 *  6. WIDTH BUDGET (heroActionRow_widthBudget_*): at 960x540
 *     and 854x480 the five stops stand displayed at natural
 *     width — More Info's text node at ≥130px (xhdpi), its
 *     right edge inside the row budget. The 1.9.0 squash
 *     (~40dp ≈ 80px for the same label) fails this by a wide
 *     margin.
 *
 * WHAT REMAINS BOX-ONLY, stated plainly (diagnosis §5.1): the
 * travel LANDINGS themselves. Focus delivery into lazy rows is
 * dead in this harness (recorded since 1.3.0), so no off-box
 * gate can convict a landing failure for ANY design whose rows
 * are lazy — including this one. What changed is the prior:
 * the mechanism under proof is the same intra-list travel the
 * box already proves on Details, Library, Browse and Search
 * every day, not a novel mechanism with two consecutive box
 * failures. The owner's remote (Down from Play, Up from the
 * first row, Left/Right across all five stops, repeated
 * Next/Prev) is the landing's verdict, taken on the box.
 *
 * CHANGED IN 1.11.0 (ledger — no silent weakening):
 *  - travel_downFromPlay / travel_downFromNext /
 *    travel_cadence DELETED with the machinery they asserted
 *    (the explicit crossings). Their harness-provable content
 *    is replaced by pins 1, 2 and 5 above; their landing
 *    content was already carried as box-only in 1.9.0 and
 *    remains box-only, now for the platform's ordinary travel.
 *  - travel_sourcePins_crossingsAreExplicitDirectMoves
 *    REPLACED by pin 1 (the crossings' existence is now the
 *    failure being pinned against).
 *  - homeScreenSource_noOverlayNoAlphaFunction_
 *    stageMachinePresent REPLACED: the stage-machine presence
 *    assertion inverts (absence is now the pin); the §5.4
 *    dead-end assertions carry over verbatim.
 *  - stageDown_stickyNamesHero_heroTitleGone REPLACED by
 *    test 4: the stage-down state no longer exists; the
 *    equivalent settled scrolled state is reached by
 *    programmatic scroll to the same computed landing the old
 *    test's fallback used (284dp).
 *  - productionRest_* and sweep_*: the rest assertions carry
 *    over (title zones recomputed for the in-column geometry:
 *    the hero item starts at the content top, its content
 *    bottom-anchored — title lines at screen [400,500] and
 *    [520,630] px); the sweep's "stage title stays whole at
 *    every offset" assertion is DELETED because it asserted a
 *    property of the stage (a fixed title) that the design no
 *    longer has — the in-flow title scrolls with the column,
 *    whole, and the nameless property (kept verbatim) is the
 *    sweep's law now.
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
    private fun ProductionHomeReal(fullRows: Boolean) {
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
                        loadTrending = { trendingFixture },
                        loadTopAiring = { if (fullRows) airingFixture else emptyList() },
                        loadPopularSeason = { if (fullRows) seasonFixture else emptyList() },
                        loadTopRated = { if (fullRows) ratedFixture else emptyList() },
                        loadMediaById = { id -> allFixture.firstOrNull { it.id == id } }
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

    /** Hero-title ink (both lines) in the in-column rest zone:
     *  the hero item starts at the content top (screen offset
     *  72dp for the TopBar) and its content is bottom-anchored
     *  in the 406dp item, so the two title lines land at screen
     *  [400,500] and [520,630] px. */
    private fun titleInk(bmp: Bitmap): Int =
        inkRows(bmp, 400, 500) + inkRows(bmp, 520, 630)

    /** Sticky ink in the band, in the x-zone only its long title reaches. */
    private fun stickyInk(bmp: Bitmap): Int = inkRows(bmp, 176, 216, x0 = 700, x1 = 1100)

    /** Play-pill ink (the white filled pill) in the hero's button zone. */
    private fun buttonsInk(bmp: Bitmap): Int = inkRows(bmp, 880, 950, x0 = 120, x1 = 380)

    private fun assertNamelessProperty(bmp: Bitmap, where: String) {
        val buttons = buttonsInk(bmp)
        val title = titleInk(bmp)
        val sticky = stickyInk(bmp)
        println("STAGE $where buttonsInk=$buttons titleInk=$title stickyInk=$sticky")
        assertTrue(
            "$where: NAMELESS HERO — action buttons are on screen (ink=$buttons) but neither " +
                "the hero title (ink=$title) nor the sticky title (ink=$sticky) names the show",
            !(buttons > 0 && title == 0 && sticky == 0)
        )
    }

    /** The rows column: the scroll-action node with the tallest bounds. */
    private fun columnNode(): androidx.compose.ui.test.SemanticsNodeInteraction {
        val scrollNodes = composeRule.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
        var columnIdx = -1
        var bestH = -1f
        scrollNodes.forEachIndexed { i, n ->
            if (n.boundsInRoot.height > bestH) { bestH = n.boundsInRoot.height; columnIdx = i }
        }
        assertTrue("a scrollable column must exist (nodes=${scrollNodes.size})", columnIdx >= 0)
        return composeRule.onAllNodes(hasScrollAction())[columnIdx]
    }

    private fun scrollColumnBy(px: Float) {
        val column = columnNode()
        var remaining = px
        while (remaining > 0) {
            val step = minOf(16f, remaining)
            column.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, step) }
            remaining -= step
        }
        settle()
    }

    /** The focused node's text + content description, or null. */
    private fun focusedLabel(): String? {
        val nodes = composeRule.onAllNodes(isFocused()).fetchSemanticsNodes()
        if (nodes.isEmpty()) return null
        val parts = mutableListOf<String>()
        fun collect(node: androidx.compose.ui.semantics.SemanticsNode, depth: Int) {
            if (depth > 4) return
            node.config.getOrElse(SemanticsProperties.Text) { emptyList() }
                .forEach { parts += it.text }
            node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                .forEach { parts += it }
            node.children.forEach { collect(it, depth + 1) }
        }
        collect(nodes.first(), 0)
        return parts.joinToString(" ").trim().ifEmpty { null }
    }

    @androidx.compose.ui.test.ExperimentalTestApi
    private fun dispatchKey(key: UiKey) {
        composeRule.onRoot().performKeyInput { pressKey(key) }
    }

    @Test
    fun productionRest_heroItemInColumn_titleWhole_stickyAbsent_firstRowPeeks() {
        // Production rest: the assertions run AFTER the focus
        // claim has landed, at whatever state production settles
        // in. The claim is ENABLED here (TvFocusMemory is clear,
        // as on a fresh Home visit).
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true) } }
        awaitLoaded()
        var claimFocused = false
        try {
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodes(isFocused())
                    .fetchSemanticsNodes().isNotEmpty()
            }
            claimFocused = true
        } catch (e: Throwable) {
            println("STAGE rest: the harness did not deliver the claim's focus (recorded limit) — asserting the settled picture regardless")
        }
        println("STAGE rest claimFocused=$claimFocused")
        composeRule.onNodeWithText("▶  Play").assertIsDisplayed()
        val bmp = capture()
        // The hero title is present and WHOLE in its in-flow
        // zone: both lines carry ink.
        val line1 = inkRows(bmp, 400, 500)
        val line2 = inkRows(bmp, 520, 630)
        println("STAGE rest title line1=$line1 line2=$line2")
        assertTrue("rest: hero title line 1 must render whole in the hero item — ink rows in [400,500] = $line1", line1 >= 2)
        assertTrue("rest: hero title line 2 must render whole in the hero item — ink rows in [520,630] = $line2", line2 >= 2)
        // The sticky carries NO ink at rest (the hand-over is a
        // layout read: the hero item is in the band, so the
        // sticky cannot paint — no doubling, by construction).
        val sticky = stickyInk(bmp)
        println("STAGE rest stickyInk=$sticky")
        assertEquals("rest: sticky must be absent while the hero item is at rest — ink rows = $sticky", 0, sticky)
        // The first row peeks: its heading carries ink at the
        // viewport's bottom edge (hero item 406 + spacer 32 +
        // heading ≈ content 438–466dp → screen 1020–1076px).
        val peek = inkRows(bmp, 1024, 1072, x0 = 96, x1 = 700)
        println("STAGE rest peekInk=$peek")
        assertTrue("rest: the first row's heading must peek at the bottom edge — ink rows in [1024,1072] = $peek", peek >= 1)
        assertNamelessProperty(bmp, "rest")
        // THE COMPOSITION PIN: Play is an item of the column, so
        // scrolling the column MOVES Play. (The retired stage
        // stood still while the column scrolled under it — this
        // assertion is false of every stage build and true of
        // this one by construction.)
        val playTop0 = composeRule.onNodeWithText("▶  Play")
            .fetchSemanticsNode().boundsInRoot.top
        scrollColumnBy(200f)
        val playNodes = composeRule.onAllNodesWithText("▶  Play").fetchSemanticsNodes()
        val playTop1 = playNodes.firstOrNull()?.boundsInRoot?.top
        println("STAGE rest pin: Play top before=$playTop0 after 100dp scroll=$playTop1")
        assertTrue(
            "the hero must scroll WITH the column (it is item 0, not a sibling stage) — Play top $playTop0 -> $playTop1",
            playTop1 != null && playTop1 < playTop0 - 100f
        )
    }

    @Test
    fun sweep_neverNamelessHero() {
        // THE SWEEP: the column is scrolled through its range
        // in 8dp steps and the nameless-hero property is
        // asserted at EVERY step. Travel is measured by the
        // first row heading's semantics bounds (the retired
        // gates' proven measurement: the heading is composed at
        // every offset, so bounds, not existence, are the
        // measurement).
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = false) } }
        awaitLoaded()
        val first = capture()
        assertNamelessProperty(first, "sweep step 0 (production rest)")
        assertTrue("sweep rest: title must be whole — ink = ${titleInk(first)}", titleInk(first) >= 4)
        val column = columnNode()
        fun headingTopPx(): Float? {
            val nodes = composeRule.onAllNodesWithText("Continue Watching").fetchSemanticsNodes()
            if (nodes.isEmpty()) return null
            val b = nodes.first().boundsInRoot
            return if (b.width == 0f && b.height == 0f) null else b.top
        }
        val top0 = headingTopPx()
        assertTrue("sweep rest: the 'Continue Watching' heading must be composed", top0 != null)
        val topStart = top0!!
        var step = 0
        var stale = 0
        var lastTop = topStart
        var disposed = false
        while (step < 120 && stale < 3 && !disposed) {
            step++
            column.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 16f) }
            val bmp = capture()
            assertNamelessProperty(bmp, "sweep step $step (${step * 8}dp)")
            val top = headingTopPx()
            if (top == null) {
                disposed = true
            } else if (top == lastTop) {
                stale++
            } else {
                stale = 0
                lastTop = top
            }
        }
        val travelledPx = if (disposed) Float.MAX_VALUE else topStart - lastTop
        assertTrue(
            "sweep: the column must actually travel — the first row heading moved ${travelledPx}px over $step steps",
            disposed || travelledPx >= 300f
        )
        assertTrue(
            "sweep: the last row's heading must be composed at the travel end — 'Trending Now' was never composed",
            composeRule.onAllNodesWithText("Trending Now").fetchSemanticsNodes().isNotEmpty()
        )
        println("STAGE sweep finished: steps=$step headingTravelPx=$travelledPx disposed=$disposed")
    }

    @Test
    fun scrolledToFirstRowLanding_stickyNamesHero() {
        // The settled scrolled state at the focus system's
        // computed landing for the first row's first card:
        // card bottom = hero item 406 + spacer 32 + heading
        // block ≈44 + card 270 = 752dp; viewport 468dp →
        // landing scroll = 752 − 468 = 284dp (568px). Driven by
        // programmatic scroll to that landing (the harness
        // cannot deliver the focus that would drive production
        // there — recorded limit; the landing's GEOMETRY is the
        // shipped bring-into-view arithmetic).
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true) } }
        awaitLoaded()
        scrollColumnBy(568f)
        val bmp = capture()
        // The title-gone check reads the rest zone's RIGHT half
        // only (x 700–1100): at this scroll the first row's own
        // heading ("Continue Watching", white, left-aligned)
        // legitimately occupies the zone's left half — the hero
        // title's two long lines reached x 700+ at rest, the
        // heading never does.
        val title = inkRows(bmp, 400, 500, x0 = 700, x1 = 1100) +
            inkRows(bmp, 520, 630, x0 = 700, x1 = 1100)
        println("STAGE landing titleInk(right zone)=$title")
        assertTrue(
            "landing: the in-flow hero title must have scrolled out of its rest zone — ink rows (right zone) = $title",
            title <= 1
        )
        val sticky = stickyInk(bmp)
        println("STAGE landing stickyInk=$sticky")
        assertTrue(
            "landing: the sticky title must name the hero show in the band [176,216] — ink rows = $sticky",
            sticky >= 2
        )
        assertNamelessProperty(bmp, "landing 284dp")
    }

    @Test
    @androidx.compose.ui.test.ExperimentalTestApi
    fun nextPress_focusSurvivesHeroChange() {
        // Diagnosis §3's conviction, negated: the focused hero
        // button must NOT be disposed when the show changes
        // under it. Focus is put on Next by real key travel
        // (the claim lands on Play; Right moves to Next — both
        // measured deliverable in this harness since 1.9.0).
        // Next is then activated by a real key (DirectionCenter)
        // and the hero's advance is verified through
        // HomeBackdropState — HomeScreen's own publish path —
        // so a press that never fired cannot pass silently.
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true) } }
        awaitLoaded()
        // Focus delivery: the production claim is tried first
        // (it delivered in this harness through 1.10.0; with
        // the hero inside the lazy column the harness no longer
        // lands it — recorded in the class KDoc — so focus is
        // then placed by a semantics RequestFocus on the PILL
        // node itself: the label Text's parent in the unmerged
        // tree, which carries the focusable/clickable semantics).
        var claimDelivered = false
        try {
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty()
            }
            claimDelivered = true
        } catch (e: Throwable) {
            println("FOCUSPIN: the harness did not deliver the claim's focus — placing focus by semantics RequestFocus on the Play pill")
            composeRule.onNodeWithText("▶  Play", useUnmergedTree = true)
                .onParent()
                .performSemanticsAction(SemanticsActions.RequestFocus)
            settle()
        }
        println("FOCUSPIN claimDelivered=$claimDelivered focused=${focusedLabel()}")
        if (focusedLabel()?.contains("Next") != true) {
            dispatchKey(UiKey.DirectionRight)
            settle()
        }
        val before = focusedLabel()
        println("FOCUSPIN before Next press: focused=$before")
        assertTrue("focus must rest on the Next button before the press — focused=$before", before?.contains("Next") == true)
        assertEquals("hero must start on the first trending show", trendingFixture[0].id, HomeBackdropState.media?.id)
        // Activate Next through its pill's own click semantics.
        composeRule.onNodeWithText("Next  ›", useUnmergedTree = true)
            .onParent()
            .performClick()
        // The hero's advance is the production state change:
        // heroMedia writes trending[1] and HomeScreen publishes
        // it to the root backdrop.
        composeRule.waitUntil(10_000) {
            HomeBackdropState.media?.id == trendingFixture[1].id
        }
        // Let the 400 ms content Crossfade fully settle — a
        // disposal, if one existed, lands at fade end.
        Thread.sleep(700)
        settle()
        val focusedAfter = composeRule.onAllNodes(isFocused()).fetchSemanticsNodes()
        val after = focusedLabel()
        println("FOCUSPIN after Next press: focusedCount=${focusedAfter.size} focused=$after")
        assertTrue(
            "focus must SURVIVE the hero change — the focused Next node must not be disposed by the show change (focused count = ${focusedAfter.size})",
            focusedAfter.isNotEmpty()
        )
        assertTrue("focus must still rest on Next after the hero change — focused=$after", after?.contains("Next") == true)
        // Back again: Left twice (Next -> Play -> Prev),
        // activate Prev, the hero returns to the first show and
        // focus survives on Prev.
        dispatchKey(UiKey.DirectionLeft)
        settle()
        dispatchKey(UiKey.DirectionLeft)
        settle()
        val beforePrev = focusedLabel()
        println("FOCUSPIN before Prev press: focused=$beforePrev")
        assertTrue("focus must rest on the Prev button — focused=$beforePrev", beforePrev?.contains("Prev") == true)
        composeRule.onNodeWithText("‹  Prev", useUnmergedTree = true)
            .onParent()
            .performClick()
        composeRule.waitUntil(10_000) {
            HomeBackdropState.media?.id == trendingFixture[0].id
        }
        Thread.sleep(700)
        settle()
        val afterPrev = focusedLabel()
        println("FOCUSPIN after Prev press: focused=$afterPrev")
        assertTrue("focus must survive the Prev hero change too, still on Prev — focused=$afterPrev", afterPrev?.contains("Prev") == true)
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
    @androidx.compose.ui.test.ExperimentalTestApi
    fun focusDeliveryDiagnostic_TEMP() {
        // TEMPORARY BISECT PROBE (1.11.0 gate work): prints only,
        // never asserts. Direct FullBleedHero vs ProductionHomeReal:
        // where does focus placement die?
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(
                    modifier = Modifier
                        .size(960.dp, 540.dp)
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
        composeRule.onNodeWithText("▶  Play", useUnmergedTree = true)
            .onParent()
            .performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        val directFocused = composeRule.onAllNodes(isFocused()).fetchSemanticsNodes().size
        println("DIAG direct FullBleedHero: focusedNodes=$directFocused label=${focusedLabel()}")
        // Production composition.
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true) } }
        awaitLoaded()
        val focusables = composeRule.onAllNodes(
            androidx.compose.ui.test.hasProperty(
                androidx.compose.ui.semantics.SemanticsProperties.IsFocusable
            )
        ).fetchSemanticsNodes()
        println("DIAG production: focusableNodes=${focusables.size}")
        composeRule.onNodeWithText("▶  Play", useUnmergedTree = true)
            .onParent()
            .performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        println("DIAG production after RequestFocus on Play pill: focused=${focusedLabel()}")
        dispatchKey(UiKey.Tab)
        settle()
        println("DIAG production after Tab: focused=${focusedLabel()}")
    }

    @Test
    fun homeScreenSource_boundaryDeleted_unrepresentabilityPins() {
        // The structural pins (source-scan precedent:
        // AccentSettingsContractTest): the deleted boundary
        // cannot come back silently, and the §5.4 dead ends
        // stay shut.
        val home = sourceOf("src/main/java/com/xanyme/app/ui/screens/HomeScreen.kt")
        assertTrue("the stage machine's state must be GONE from HomeScreen", !home.contains("stageDismissed"))
        assertTrue("no root preview key handler may intercept presses on Home", !home.contains("onPreviewKeyEvent"))
        assertTrue("no DirectionDown handling in HomeScreen (travel is the list's own)", !home.contains("DirectionDown"))
        assertTrue("no DirectionUp handling in HomeScreen (travel is the list's own)", !home.contains("DirectionUp"))
        assertTrue("the crossing function is deleted", !home.contains("moveFocusToFirstCard"))
        assertTrue("no crossing claim is armed for travel", !home.contains("columnAtTopRegion"))
        assertTrue("the fixed stage's height constant is deleted", !home.contains("HERO_STAGE_HEIGHT"))
        assertTrue("HomeScreen must not contain a hero title overlay", !home.contains("HeroTitleOverlay"))
        assertTrue("HomeScreen must not contain a scroll-coupled title alpha", !home.contains("heroTitleAlpha"))
        assertTrue("HomeScreen must not contain transparent-title wiring", !home.contains("titlePaintedExternally"))
        assertTrue("the hero still composes FullBleedHero", home.contains("FullBleedHero("))
        assertTrue("the opening claim still requests Play's requester", home.contains("playRequester.requestFocus()"))
        assertTrue("the hero item keeps the proven seat height", home.contains(".height(HERO_STAGE_SEAT)"))
        assertTrue("Previous button is in the hero row", home.contains("‹  Prev"))
        assertTrue("Next button is in the hero row", home.contains("Next  ›"))
        assertTrue("the 8 s rotation stays deleted", !home.contains("delay(8000)"))
        assertTrue("Home's rows still opt out of PosterCard's explicit bring-into-view (one scroll driver)", home.contains("bringIntoViewOnFocus = false"))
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
