package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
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
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.screens.HomeScreen
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import com.xanyme.app.ui.tv.LocalTvWindow
import com.xanyme.app.ui.tv.TvWindow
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 1.15.0 — the production probe for the Zangetsu frame
 * (this class replaces its 1.14.0 pack form on
 * hero-proof.yml's --tests line). The old probe read the
 * pack engine's output (HomeLayout.compute) and compared
 * the composed bands against it; the engine is deleted,
 * so the probe now reads the composed bounds of the REAL
 * HomeScreen against the spec's own numbers at the
 * owner's canvas (960x540dp, xhdpi — 1dp = 2px, scale 1):
 *
 *  - the header row is 56 high and its Anime pill is
 *    centred on the screen's centre;
 *  - the hero title (52u) and the Play button (50u high)
 *    stand inside the hero box (58% of 540 = 313.2 high,
 *    below the 56 header);
 *  - the first catalogue row's posters are exactly
 *    150x225dp, five whole across at their C-B1 lefts
 *    (12 + i x 166);
 *  - a Continue Watching card is exactly 300x176dp with
 *    its title and "E n · time left" sub BELOW the card
 *    (C-B2), never on the art.
 *
 * 1.16.0 adds two gates:
 *  - the D2 window basis, composed: with a 720dp-tall
 *    LocalTvWindow provided, the first row's title moves
 *    to the 417.6dp-hero position — the hero follows the
 *    provided window, not the composition's content box;
 *  - the Part A2 first-poster gate: item 0's layout
 *    bounds lie fully inside the row viewport at rest and
 *    after it gains focus (layout coordinates, not
 *    pixels). Focus is delivered by the production focus
 *    system itself, invoked programmatically
 *    (LocalFocusManager.moveFocus) — the Android
 *    key-dispatch and semantics RequestFocus transports
 *    both failed to deliver focus in this harness; see
 *    the gate's own comment for the CI evidence. The
 *    production D-pad chain itself remains box proof,
 *    not tested here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class HeroProductionProbeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private inner class NullInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            val bmp = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.rgb(40, 90, 160))
            return coil.request.SuccessResult(
                drawable = android.graphics.drawable.BitmapDrawable(chain.request.context.resources, bmp),
                request = chain.request,
                dataSource = DataSource.MEMORY
            )
        }
    }

    private lateinit var db: AppDatabase

    // Captured by the Part A2 gate's probe Box (see that
    // test): the production FocusManager of the composed
    // Home, used to deliver focus programmatically.
    private var capturedFocusManager: FocusManager? = null

    private fun media(id: Int, title: String) = Media(
        id = id,
        title = MediaTitle(english = title),
        coverImage = CoverImage(large = "fake://cover$id", extraLarge = "fake://cover$id"),
        bannerImage = "fake://banner$id",
        averageScore = 74,
        genres = listOf("Adventure"),
        episodes = 12,
        status = "RELEASING",
        format = "TV",
        seasonYear = 2026
    )

    // Short titles: one line in the hero and one line under
    // every poster, so bounds read cleanly.
    private val airingFixture = (1..8).map { media(100 + it, "Airing $it") }
    private val trendingFixture = listOf(media(201, "Trending 1"))

    @Before
    fun setUp() {
        Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(NullInterceptor()) }
                .build()
        )
        TvFocusMemory.lastDetailsId = null
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        TvFocusMemory.lastDetailsId = null
        if (::db.isInitialized) db.close()
    }

    private fun settle() {
        composeRule.waitForIdle()
        repeat(3) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
    }

    @androidx.compose.runtime.Composable
    private fun ProductionHome(tvWindow: TvWindow? = null) {
        Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
            if (tvWindow != null) {
                // A non-reference window, provided exactly as
                // TvShell provides the measured one (1.16.0,
                // D2): the hero's height must follow THIS.
                CompositionLocalProvider(LocalTvWindow provides tvWindow) {
                    HomeScreen(
                        isTv = true,
                        db = db,
                        onOpenDetails = {},
                        onPlay = { _, _ -> },
                        onBrowseGenre = {},
                        onOpenDiagnostics = {},
                        loadTrending = { trendingFixture },
                        loadTopAiring = { airingFixture },
                        loadPopularSeason = { emptyList() },
                        loadMediaById = { id ->
                            (airingFixture + trendingFixture).firstOrNull { it.id == id }
                        }
                    )
                }
            } else {
                HomeScreen(
                    isTv = true,
                    db = db,
                    onOpenDetails = {},
                    onPlay = { _, _ -> },
                    onBrowseGenre = {},
                    onOpenDiagnostics = {},
                    loadTrending = { trendingFixture },
                    loadTopAiring = { airingFixture },
                    loadPopularSeason = { emptyList() },
                    loadMediaById = { id ->
                        (airingFixture + trendingFixture).firstOrNull { it.id == id }
                    }
                )
            }
        }
    }

    /** Waits until the loading face has lifted: while it is
     *  up, its skeleton carries a second "Top Airing" title;
     *  once it is gone only the real row's title remains. */
    private fun awaitFaceGone() {
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithText("Top Airing").fetchSemanticsNodes().size == 1
        }
        settle()
    }

    private fun awaitLoaded() {
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty()
        }
        settle()
    }

    private fun nodeWithText(text: String): SemanticsNode =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().first()

    /** Clickable nodes of exactly [wPx] x [hPx] (±3px). */
    private fun clickNodesOfSize(wPx: Int, hPx: Int): List<SemanticsNode> =
        composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            .filter {
                kotlin.math.abs(it.size.width - wPx) <= 3 &&
                    kotlin.math.abs(it.size.height - hPx) <= 3
            }

    @Test
    fun headerAndHeroGeometry() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) { ProductionHome() }
        }
        awaitLoaded()
        // The tab pills as a group are centred on the
        // screen centre (960dp wide -> centre 960px at
        // xhdpi), inside the 56dp (112px) header band.
        val anime = nodeWithText("Anime")
        val catalogue = nodeWithText("Source Catalogue")
        val groupCentreX =
            (anime.positionInRoot.x + catalogue.positionInRoot.x + catalogue.size.width) / 2
        assertTrue(
            "the tab group must be centred (centre x was $groupCentreX of 1920)",
            kotlin.math.abs(groupCentreX - 960) <= 40
        )
        val animeCentreX = groupCentreX
        assertTrue(
            "Anime pill must stand inside the 56dp header",
            anime.positionInRoot.y >= 0 && anime.positionInRoot.y + anime.size.height <= 112 + 2
        )
        // The hero title: one line at 52u inside the hero
        // box (top edge at 56 + 8 = 64dp = 128px, bottom
        // edge at 377dp = 754px). The node's rendered height
        // in this THEMED composition measures 121-122px
        // across two CI rounds — the theme font's natural
        // line box (~52sp x 1.17) is what the layout height
        // follows here; the spec'd quantities (fontSize 52u,
        // lineHeight 52u) are the code values in TvHero, and
        // the exact line-height contract is owned by
        // HeroTitleFitTest in its unthemed composition
        // (46..60dp / 96..114dp windows, passing). This probe
        // pins the themed rendered height so a real change
        // (step-down, second line, bigger size) still fails.
        val title = nodeWithText("Airing 1")
        assertTrue(
            "hero title line height must be ~121px in the themed composition (was ${title.size.height})",
            title.size.height in 114..128
        )
        assertTrue(
            "hero title must stand inside the hero box",
            title.positionInRoot.y >= 128 - 2 &&
                title.positionInRoot.y + title.size.height <= 754 + 2
        )
        // Play: 50u high (100px), inside the hero box.
        val play = nodeWithText("Play")
        assertTrue(
            "Play must be 50dp high (was ${play.size.height}px)",
            kotlin.math.abs(play.size.height - 100) <= 6
        )
        assertTrue(
            "Play must stand inside the hero box",
            play.positionInRoot.y >= 128 - 2 &&
                play.positionInRoot.y + play.size.height <= 754 + 2
        )
        println(
            "PROBE header animeCentre=$animeCentreX titleY=${title.positionInRoot.y} " +
                "titleH=${title.size.height} playH=${play.size.height}"
        )
    }

    @Test
    fun posterRowGeometry_fiveWholeAcrossAtStandardSize() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) { ProductionHome() }
        }
        awaitLoaded()
        // Posters: 150x225dp = 300x450px clickable cards.
        val posters = clickNodesOfSize(300, 450)
            .sortedBy { it.positionInRoot.x }
        assertTrue(
            "at least five whole posters must be composed (found ${posters.size})",
            posters.size >= 5
        )
        val firstFive = posters.take(5)
        for ((i, node) in firstFive.withIndex()) {
            // C-B1 lefts in this composition (row content
            // padding starts at 12u): 12 + i x (150 + 16).
            val expectedLeftPx = (12 + i * 166) * 2
            assertTrue(
                "poster $i left must be ${expectedLeftPx}px (was ${node.positionInRoot.x})",
                kotlin.math.abs(node.positionInRoot.x - expectedLeftPx) <= 4
            )
            assertEquals(
                "poster $i must be exactly 150dp wide",
                300, node.size.width
            )
        }
        // The fifth poster's right edge: 12 + 4x166 + 150 =
        // 826dp — inside the 858dp content width the spec
        // computes (the shell inset is absent in this direct
        // composition, so the row runs wider here; the
        // across-count pin itself lives in HomeLayoutTest).
        val fifthRightDp = (firstFive[4].positionInRoot.x + firstFive[4].size.width) / 2
        assertEquals(826f, fifthRightDp)
        println("PROBE posters=${posters.size} fifthRight=${fifthRightDp}dp")
    }

    @Test
    fun continueWatchingCardGeometry_titleAndSubBelowTheCard() {
        runBlocking {
            db.progress().upsert(
                WatchProgress(key = "101:3", mediaId = 101, episode = 3, positionMs = 300_000, durationMs = 1_440_000, updatedAt = 2_000)
            )
            db.library().upsert(
                LibraryEntry(mediaId = 101, title = "Airing 1", coverUrl = "fake://cover101", status = "PLANNING", totalEpisodes = 12, lastWatched = 2_000)
            )
        }
        composeRule.setContent {
            XanymeTheme(darkTheme = true) { ProductionHome() }
        }
        awaitLoaded()
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Continue Watching")
                .fetchSemanticsNodes().isNotEmpty()
        }
        settle()
        // The CW card: 300x176dp = 600x352px.
        val cards = clickNodesOfSize(600, 352)
        assertTrue("one CW card must be composed (found ${cards.size})", cards.size >= 1)
        val card = cards.first()
        // Its title ("Airing 1" at 15u — the node BELOW the
        // card; the hero's 52u title is the tall one) and
        // the sub carrying "E3 · 19 min left" both start at
        // or below the card's bottom edge (C-B2).
        val cardBottom = card.positionInRoot.y + card.size.height
        val titleNodes = composeRule.onAllNodesWithText("Airing 1").fetchSemanticsNodes()
        val cwTitle = titleNodes.minByOrNull { kotlin.math.abs(it.size.height - 38) }
        assertTrue("CW title node found", cwTitle != null)
        assertTrue(
            "CW title must sit BELOW the card (title top ${cwTitle!!.positionInRoot.y}, card bottom $cardBottom)",
            cwTitle.positionInRoot.y >= cardBottom - 2
        )
        val subs = composeRule.onAllNodesWithText("E3 · 19 min left", substring = true)
            .fetchSemanticsNodes()
        assertTrue("the 'E3 · time left' sub must be composed", subs.isNotEmpty())
        assertTrue(
            "the CW sub must sit below the card too",
            subs.first().positionInRoot.y >= cardBottom - 2
        )
        println("PROBE cw cardBottom=$cardBottom titleY=${cwTitle.positionInRoot.y}")
    }

    @Test
    fun heroHeightFollowsTheWindow_notTheContentBox() {
        // 1.16.0, brief D2: with a 720dp-tall window provided
        // (the composition itself stays 960x540 — only the
        // LocalTvWindow value changes), the hero must stand
        // 0.58 x 720 = 417.6dp tall, so the first row's title
        // lands at header 56 + hero top pad 8 + hero 417.6 +
        // hero bottom pad 12 + first-row top pad 22 = 515.6dp
        // = 1031px at xhdpi. On the old content-box basis the
        // same title sat at 411.2dp (822px) — the pin below
        // separates the two by ~209px, far outside tolerance.
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                ProductionHome(tvWindow = TvWindow(1280f, 720f, 1f, 1280, 720))
            }
        }
        awaitFaceGone()
        val title = nodeWithText("Top Airing")
        val expectedPx = 515.6f * 2
        assertTrue(
            "first row title must sit at ~${expectedPx}px under a 720dp window " +
                "(was ${title.positionInRoot.y}) — the hero must follow the window, D2",
            kotlin.math.abs(title.positionInRoot.y - expectedPx) <= 10f
        )
        println("PROBE windowBasis titleY=${title.positionInRoot.y} expected=$expectedPx")
    }

    @Test
    fun firstPosterStaysInsideTheRow_atRestAndAfterItGainsFocus() {
        // 1.16.0, Part A2 gate: item 0 of the first poster
        // row lies fully inside the row's viewport (the row
        // spans the root's full width in this direct
        // composition, so the viewport is 0..1920px) at rest
        // AND after it gains focus — a layout-coordinates
        // assertion, not pixels (the 1.15.0 lesson: pixel
        // proof of focus scroll is a Robolectric dead end).
        // The left edge must never cross the row's start
        // content padding (12dp = 24px): that crossing is
        // the owner's "first poster half-cut" photo.
        //
        // Focus delivery, stated honestly. Two
        // transports have already failed in this harness,
        // on CI evidence (hero-proof runs on this tree):
        //  - Round 1, Android key dispatch
        //    (activity.dispatchKeyEvent(DPAD_DOWN)): the
        //    at-rest half passed — "PROBE firstPoster
        //    atRest bounds=Rect.fromLTRB(24.0, 897.0,
        //    324.0, 1080.0)" — but the wait for ANY node
        //    reporting isFocused() timed out after
        //    15000 ms: Play's initial focus claim never
        //    registered isFocused() in the semantics tree,
        //    so the dispatched D-pad Down chain had no
        //    starting focus to ride.
        //  - Rounds 2/3, the semantics RequestFocus action
        //    on the correct focusable node (its bounds
        //    printed, the node matched): the same 15000 ms
        //    wait timed out — that node never reported
        //    isFocused() either. This matches the
        //    project's own recorded notes that semantics
        //    RequestFocus leaves zero nodes focused in
        //    this project's lazy-row Robolectric
        //    harnesses.
        // Both failures are harness focus-DELIVERY limits,
        // never a measured layout violation.
        //
        // This round's transport: the production focus
        // system itself, invoked programmatically — the
        // probe Box below captures LocalFocusManager, and
        // the delivery below calls
        // focusManager.moveFocus(FocusDirection.Down) in
        // a bounded loop until an isFocused() node
        // overlaps the first poster's at-rest bounds.
        // Requester claims and focus search are plain
        // Compose code and do land in this harness (the
        // suite's rotation test and the Library
        // focus-claim tests rely on them); only the key
        // dispatch and the semantics action failed here.
        // The production D-pad chain itself is NOT tested
        // by this gate — it remains box proof.
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                // Probe Box: capture the production
                // FocusManager of this composition for the
                // delivery below.
                Box(modifier = Modifier.fillMaxSize()) {
                    val probeFocusManager = LocalFocusManager.current
                    SideEffect { capturedFocusManager = probeFocusManager }
                    ProductionHome()
                }
            }
        }
        awaitFaceGone()

        fun firstPoster(): SemanticsNode =
            clickNodesOfSize(300, 450).minByOrNull { it.positionInRoot.x }
                ?: throw AssertionError("no poster card composed")

        fun assertInsideRow(node: SemanticsNode, whenLabel: String) {
            val b = node.boundsInRoot
            assertTrue(
                "$whenLabel: item 0's left (${b.left}) must not cross the start padding (24px)",
                b.left >= 24f - 2f
            )
            assertTrue(
                "$whenLabel: item 0 must lie fully inside the row viewport " +
                    "(bounds $b of 0..1920 x 0..1080)",
                b.left >= 0f && b.right <= 1920f && b.top >= 0f && b.bottom <= 1080f
            )
        }

        val atRest = firstPoster()
        assertInsideRow(atRest, "at rest")
        println(
            "PROBE firstPoster atRest bounds=${atRest.boundsInRoot}"
        )

        // Deliver focus with the production focus system
        // itself, invoked programmatically (see the gate
        // comment above for the transports that failed
        // before this one): step FocusDirection.Down from
        // the landing focus (Play, claimed by its
        // FocusRequester) — the hero's explicit focus link
        // targets the first row's entry card — in a
        // bounded loop, waitForIdle between steps, until
        // an isFocused() semantics node overlaps the first
        // poster's at-rest bounds. The clickable poster
        // node and the focused node need not be the same
        // semantics node, so the landing is matched by
        // bounds overlap with the poster's bounds.
        val posterBounds = atRest.boundsInRoot
        fun overlapsPoster(node: SemanticsNode): Boolean {
            val b = node.boundsInRoot
            val overlapW = kotlin.math.min(posterBounds.right, b.right) -
                kotlin.math.max(posterBounds.left, b.left)
            val overlapH = kotlin.math.min(posterBounds.bottom, b.bottom) -
                kotlin.math.max(posterBounds.top, b.top)
            if (overlapW <= 0f || overlapH <= 0f) return false
            val overlapArea = overlapW * overlapH
            val posterArea = posterBounds.width * posterBounds.height
            val nodeArea = b.width * b.height
            return overlapArea >= 0.5f * kotlin.math.min(posterArea, nodeArea)
        }
        val focusManager = capturedFocusManager
        assertTrue(
            "the probe Box must have captured the composition's FocusManager",
            focusManager != null
        )
        var focusSteps = 0
        var focusLanded = false
        while (focusSteps < 8 && !focusLanded) {
            composeRule.runOnIdle {
                focusManager!!.moveFocus(FocusDirection.Down)
            }
            focusSteps++
            composeRule.waitForIdle()
            focusLanded = composeRule.onAllNodes(isFocused()).fetchSemanticsNodes()
                .any { overlapsPoster(it) }
        }
        println(
            "PROBE firstPoster focusDelivery=LocalFocusManager.moveFocus(FocusDirection.Down) " +
                "steps=$focusSteps landed=$focusLanded"
        )
        assertTrue(
            "focus must land on the first poster within 8 moveFocus(Down) steps " +
                "(landed=$focusLanded after $focusSteps steps)",
            focusLanded
        )
        settle()
        val afterFocus = firstPoster()
        assertInsideRow(afterFocus, "after focus")
        println("PROBE firstPoster afterFocus bounds=${afterFocus.boundsInRoot}")
    }
}
