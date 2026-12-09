package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasClickAction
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
import com.xanyme.app.ui.screens.TvPosterRow
import com.xanyme.app.ui.screens.rowFocusScrollOffset
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import com.xanyme.app.ui.tv.LocalTvWindow
import com.xanyme.app.ui.tv.LocalTvSafeFrame
import com.xanyme.app.ui.tv.TvSafeFrame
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
 *  - the switch pill floats at the top-right INSIDE the
 *    safe frame (frame inset + 12u from the frame's
 *    top-right corner — 1.17.2, the hero-fix mockup);
 *  - the hero title (52u) and the Play button (38u high)
 *    stand inside the full-bleed hero (780/1080 of 540 =
 *    390 high, from the window's top edge — 1.17.2; the
 *    frame bounds the hero's CONTENT, never its height);
 *  - the first catalogue row's posters are exactly
 *    137x206dp (the design's size), five whole across at
 *    their lefts (144 + i x 153) with the sixth peeking
 *    past the window's right edge, as the mockup draws;
 *  - a Continue Watching card is exactly 215x100dp with
 *    its title and "E n · time left" sub BELOW the card
 *    (C-B2), never on the art.
 *
 * 1.16.0 adds two gates:
 *  - the D2 window basis, composed: with a 720dp-tall
 *    LocalTvWindow provided, the first row's title moves
 *    to the 538dp position (520dp hero + 18 first-row
 *    pad) — the hero follows the provided window, not
 *    the composition's content box;
 *  - the Part A2 first-poster gate (re-scoped, see the
 *    gate's own comment for the full record): item 0's
 *    layout bounds lie fully inside the row viewport at
 *    rest (layout coordinates, not pixels), the row
 *    hands out its first card's FocusRequester through
 *    onFirstRowEntry, and the focus-scroll clamp pins
 *    offset 0 for the first item — so the focused first
 *    poster stands where the at-rest poster stands.
 *    Focus DELIVERY itself was falsified seven ways in
 *    this harness (Android key dispatch, semantics
 *    RequestFocus, LocalFocusManager.moveFocus, the
 *    row's own onFirstRowEntry requester claim, and
 *    view-level requestFocus on the AndroidComposeView
 *    itself, which reported isFocused=false afterwards);
 *    it is a harness limit, not a production defect, and
 *    real D-pad focus delivery remains box proof, not
 *    tested here.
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

    // Captured by the Part A2 gate (see that test): the
    // first card's own FocusRequester, handed out by the
    // production row through onFirstRowEntry; the row's
    // own bounds, captured on its wrapper; and the count
    // of the card's onFocusChanged focus gains
    // (onFocusGain), the landing's second witness.
    private var capturedEntryRequester: FocusRequester? = null
    private var capturedRowBounds: androidx.compose.ui.geometry.Rect? = null
    private var focusGainCount = 0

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
                // 1.17.2: the shell also provides the safe
                // frame derived from the window (48dp
                // horizontal — the SafeMargins floor — and
                // the mockup's 32dp vertical); the hero's
                // height follows the WINDOW, the frame only
                // bounds its content.
                CompositionLocalProvider(
                    LocalTvWindow provides tvWindow,
                    LocalTvSafeFrame provides TvSafeFrame.of(
                        tvWindow.widthDp, tvWindow.heightDp, 48f,
                        TvSafeFrame.FRAME_V_INSET_DP
                    )
                ) {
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
                        loadUpcoming = { emptyList() },
                        loadRecommendations = { emptyList() },
                        loadGenre = { emptyList() },
                        loadMediaById = { id ->
                            (airingFixture + trendingFixture).firstOrNull { it.id == id }
                        }
                    )
                }
            } else {
                // The reference window (960x540) with the
                // shell's safe frame over it: 864x476 @48/32
                // (TvSafeFrame.DEFAULT).
                CompositionLocalProvider(
                    LocalTvSafeFrame provides TvSafeFrame.DEFAULT
                ) {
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
                    loadUpcoming = { emptyList() },
                    loadRecommendations = { emptyList() },
                    loadGenre = { emptyList() },
                    loadMediaById = { id ->
                        (airingFixture + trendingFixture).firstOrNull { it.id == id }
                    }
                )
                }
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
        // 1.17.2 (hero-fix mockup): the pill sits INSIDE
        // the frame — its container's top-right corner is
        // the frame's corner + 12u, so the pill box ends at
        // 960 - 48 - 12 = 900dp and the "Source Catalogue"
        // text ends one segment pad (15u) + the container
        // pad (3u) earlier: ≈ 882dp = 1764px. Its text top
        // measured 94px on the proof run (47dp: the frame's
        // 32 + the pill's 12 + its inner pads, less the
        // text's own line-box inset).
        val anime = nodeWithText("Anime")
        val catalogue = nodeWithText("Source Catalogue")
        val groupRightPx = catalogue.positionInRoot.x + catalogue.size.width
        assertTrue(
            "the pill text must end inside the safe frame (right edge was ${groupRightPx}px of 1920)",
            kotlin.math.abs(groupRightPx - 1764) <= 30
        )
        assertTrue(
            "the pill must float just below the frame's top line (segment top was ${anime.positionInRoot.y}px, height ${anime.size.height}px)",
            anime.positionInRoot.y >= 86f && anime.positionInRoot.y <= 102f &&
                anime.positionInRoot.y + anime.size.height <= 156
        )
        // The hero title: one line at 52u inside the
        // full-bleed hero (top edge at the window's top —
        // the ART still bleeds — bottom edge at 390dp =
        // 780px: 780/1080 of the WINDOW height, 1.17.2;
        // the 1.17.1 frame basis stood it at 310.8dp).
        // The node's rendered height in this THEMED
        // composition follows the theme font's natural
        // line box (~52sp x 1.17 ≈ 122px — the 52u era
        // measured 121-122px); the spec'd quantities
        // (fontSize 52u, lineHeight 52u) are the code
        // values in TvHero, and the exact line-height
        // contract is owned by HeroTitleFitTest in its
        // unthemed composition. This probe pins the themed
        // rendered height so a real change (step-down,
        // second line, bigger size) still fails.
        val title = nodeWithText("Airing 1")
        assertTrue(
            "hero title line height must be ~122px in the themed composition (was ${title.size.height})",
            title.size.height in 114..130
        )
        assertTrue(
            "hero title must stand inside the hero",
            title.positionInRoot.y >= 0 &&
                title.positionInRoot.y + title.size.height <= 780 + 2
        )
        // Play: 38u high (76px), inside the hero.
        val play = nodeWithText("Play")
        assertTrue(
            "Play must be 38dp high (was ${play.size.height}px)",
            kotlin.math.abs(play.size.height - 76) <= 6
        )
        assertTrue(
            "Play must stand inside the hero",
            play.positionInRoot.y >= 0 &&
                play.positionInRoot.y + play.size.height <= 780 + 2
        )
        println(
            "PROBE pill right=$groupRightPx titleY=${title.positionInRoot.y} " +
                "titleH=${title.size.height} playH=${play.size.height}"
        )
    }

    @Test
    fun posterRowGeometry_fiveWholePlusPeekAtTheDesignSize() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) { ProductionHome() }
        }
        awaitLoaded()
        // Posters: 137x206dp = 274x412px clickable cards
        // (1.17.2 — the hero-fix mockup's size; the owner's
        // "poster should be big" ruling).
        val posters = clickNodesOfSize(274, 412)
            .sortedBy { it.positionInRoot.x }
        assertTrue(
            "at least six posters must be composed (found ${posters.size})",
            posters.size >= 6
        )
        val firstSix = posters.take(6)
        for ((i, node) in firstSix.withIndex()) {
            // Lefts in this composition (1.17.2): the row's
            // viewport starts at 96u (the content-start
            // line) PLUS the safe frame's 48dp = 144dp:
            // 144 + i x (137 + 16).
            val expectedLeftPx = (144 + i * 153) * 2
            assertTrue(
                "poster $i left must be ${expectedLeftPx}px (was ${node.positionInRoot.x})",
                kotlin.math.abs(node.positionInRoot.x - expectedLeftPx) <= 4
            )
            assertEquals(
                "poster $i must be exactly 137dp wide",
                274, node.size.width
            )
        }
        // The FIFTH poster's right edge: 144 + 4x153 + 137 =
        // 893dp — five whole posters stand inside the
        // window. The SIXTH peeks past the window's right
        // edge (144 + 5x153 + 137 = 1046dp) — the mockup's
        // own bleed: its posters run off the canvas's
        // right rim. (The pure across-count function pins
        // stay in HomeLayoutTest.)
        val fifthRightDp = (firstSix[4].positionInRoot.x + firstSix[4].size.width) / 2
        assertEquals(893f, fifthRightDp)
        val sixthRightDp = (firstSix[5].positionInRoot.x + firstSix[5].size.width) / 2
        assertEquals(1046f, sixthRightDp)
        println("PROBE posters=${posters.size} fifthRight=${fifthRightDp}dp sixthRight=${sixthRightDp}dp")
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
        // The CW card: 215x100dp = 430x200px (1.17.2, the
        // hero-fix mockup's proportions).
        val cards = clickNodesOfSize(430, 200)
        assertTrue("one CW card must be composed (found ${cards.size})", cards.size >= 1)
        val card = cards.first()
        // Its title ("Airing 1" at 12.5u — the node BELOW
        // the card; the hero's 52u title is the tall one)
        // and the sub carrying "E3 · 19 min left" both
        // start at or below the card's bottom edge (C-B2).
        val cardBottom = card.positionInRoot.y + card.size.height
        val titleNodes = composeRule.onAllNodesWithText("Airing 1").fetchSemanticsNodes()
        val cwTitle = titleNodes.minByOrNull { kotlin.math.abs(it.size.height - 29) }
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
    fun heroHeightFollowsTheMeasuredWindow_notAProvidedOne() {
        // 1.17.3: the hero's height follows the MEASURED
        // window — the maxHeight of TvHomeScreen's own
        // bounded root — never a provided value. This
        // composition's canvas stays 960x540dp while the
        // provided TvWindow claims 720dp tall: the claim is
        // a lie the hero must ignore. The hero stands at
        // 540 x 780/1080 = 390dp and the first row's title
        // lands at 390 + first-row top pad 18 = 408dp =
        // 816px at xhdpi. (In 1.16.0–1.17.2 the hero obeyed
        // the provided value — title at 1076px here — which
        // is exactly how a box whose provided/default
        // window understates its real one shrank the hero
        // on the owner's TV: his 1.17.2 photo showed ~48%.)
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                ProductionHome(tvWindow = TvWindow(1280f, 720f, 1f, 1280, 720))
            }
        }
        awaitFaceGone()
        val title = nodeWithText("Top Airing")
        val expectedPx = 408f * 2
        assertTrue(
            "first row title must sit at ~${expectedPx}px — the hero follows the " +
                "MEASURED window (540dp canvas), not the provided 720dp claim " +
                "(was ${title.positionInRoot.y}), 1.17.3",
            kotlin.math.abs(title.positionInRoot.y - expectedPx) <= 10f
        )
        println("PROBE measuredBasis titleY=${title.positionInRoot.y} expected=$expectedPx")
    }

    @Test
    fun firstPosterStaysInsideTheRow_atRest_andFocusScrollClampKeepsItThere() {
        // 1.16.0, Part A2 gate (FINAL re-scope): what this
        // gate proves now, stated plainly:
        //  1. At-rest composition geometry: item 0 of the
        //     first poster row lies fully inside the row's
        //     viewport at rest — a layout-coordinates
        //     assertion, not pixels (the 1.15.0 lesson:
        //     pixel proof of focus scroll is a Robolectric
        //     dead end). The left edge must never cross the
        //     row's viewport start (144dp = 288px at this
        //     density since 1.17.2 — the 96dp content-start
        //     line + the safe frame's 48dp, now the row
        //     container's own padding, so the viewport
        //     itself starts there; it was 146dp in 1.17.1,
        //     98dp in 1.17.0 and 12dp = 24px in the
        //     1.15/1.16 rounds recorded below): that
        //     crossing is the owner's
        //     "first poster half-cut" photo.
        //  2. Entry-requester handout: the production row
        //     hands out its first card's FocusRequester
        //     through onFirstRowEntry — the production
        //     entry plumbing is present and fires.
        //  3. The offset-0 clamp pin: rowFocusScrollOffset
        //     returns 0 for the first item, so when item 0
        //     gains focus on hardware its onFocused handler
        //     requests scroll offset 0 and the list stays
        //     exactly at its at-rest geometry (see the pin
        //     below the at-rest assertion).
        //
        // What this gate composes, stated plainly: NOT
        // ProductionHome. It composes the PRODUCTION row
        // directly — TvPosterRow itself (production
        // LazyRow, production TvPosterCard, production
        // rowFocusScrollOffset end-clamp), at the same
        // root size as the other probes, fed the same
        // fixture ProductionHome's first catalogue row
        // receives (Top Airing = airingFixture; with an
        // empty Continue Watching list that row IS the
        // first row, so isFirstRow = true here as there).
        // Only the plumbing is test-owned: a dummy
        // firstRowUpTarget, no-op callbacks, posterScale
        // 1.0f (Standard).
        //
        // Why this gate no longer attempts focus
        // delivery — the full evidence chain, seven
        // transports falsified on CI, each with printed
        // PROBE evidence. The AT-REST half passed every
        // round (in the direct-row composition: poster
        // Rect(24,119,324,569) fully inside row
        // Rect(0,0,1920,622), exactly at the 24px start
        // padding); no round ever measured a layout
        // violation.
        //  - R1, Android key dispatch
        //    (activity.dispatchKeyEvent(DPAD_DOWN))
        //    against ProductionHome: Play's initial focus
        //    claim never registered isFocused() in the
        //    semantics tree in 15 s, so the dispatched
        //    D-pad Down chain had no starting focus to
        //    ride.
        //  - R2/R3, SemanticsActions.RequestFocus on the
        //    exactly-matched focusable node: invoked, and
        //    the node never reported isFocused() in 15 s.
        //  - R4, LocalFocusManager.moveFocus(Down) x8
        //    from the captured production FocusManager:
        //    printed landed=false — moveFocus is a no-op
        //    when nothing holds focus, and nothing in the
        //    ProductionHome composition ever takes focus
        //    under Robolectric.
        //  - R5/R6, direct-row composition (this gate's
        //    composition), claim via the row's own
        //    onFirstRowEntry FocusRequester: the
        //    requester WAS captured, the claim WAS made,
        //    and after 15 s there was no isFocused() node
        //    and the card's onFocusChanged witness
        //    (focusGainCount) stayed 0. (Side note from
        //    R5: the landing wait's timeout escaped its
        //    catch because ComposeTimeoutException
        //    extends AssertionError, not Exception.)
        //  - R7, view-focus precondition: the
        //    AndroidComposeView was located by decor-view
        //    traversal (PROBE: composeViewFound=true,
        //    class androidx.compose.ui.platform.
        //    AndroidComposeView), requestFocus() was
        //    called on it on the UI thread, and the view
        //    ITSELF reported isFocused=false afterwards;
        //    the entry-requester claim still printed
        //    landed=false and focusGainCount stayed 0.
        //
        // Conclusion: under this Robolectric harness,
        // focus cannot be delivered at ANY layer —
        // including view-level focus on the compose host
        // view itself. No composed test in this suite has
        // ever observed a focus landing. This is a
        // harness limit, not a production defect, so the
        // gate is re-scoped to what it can honestly prove
        // (at-rest geometry, entry-requester handout, the
        // offset-0 clamp pin) and the focus-delivery
        // machinery is removed rather than left failing
        // forever.
        //
        // What remains BOX PROOF (item 1 of the 1.16.0
        // box-proof checklist): real D-pad focus delivery
        // on hardware, and the focused ring rendering
        // unclipped on the first poster there. Neither is
        // tested by this gate.
        //
        // The viewport assertion, mapped honestly: the
        // old form asserted against the ROOT bounds
        // (0..1920 x 0..1080) only because in
        // ProductionHome the row happens to span the
        // root's full width. The row is the clipping
        // viewport, so here item 0 is asserted inside the
        // ROW's own bounds, captured with
        // onGloballyPositioned on the row's wrapper:
        // left >= rowLeft + 288px - 2 (the same viewport-
        // start rule at 1.17.2's 144dp: 96dp design + the
        // safe frame's 48dp default, which this direct
        // composition reads from the DEFAULT
        // LocalTvSafeFrame), right <= rowRight,
        // top >= rowTop, bottom <= rowBottom (the same
        // full-inside rule). Same property, measured
        // against the correct viewport — not a weakening.
        capturedEntryRequester = null
        capturedRowBounds = null
        focusGainCount = 0
        val dummyUpTarget = FocusRequester()
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
                    // Wrapper whose bounds ARE the row's
                    // bounds (it wraps TvPosterRow tightly:
                    // the row's LazyRow fills the width, the
                    // wrapper's height is the row's height).
                    Box(
                        modifier = Modifier.onGloballyPositioned {
                            capturedRowBounds = it.boundsInRoot()
                        }
                    ) {
                        TvPosterRow(
                            title = "Top Airing",
                            items = airingFixture,
                            posterScale = 1.0f,
                            isFirstRow = true,
                            firstRowUpTarget = dummyUpTarget,
                            onFirstRowEntry = { capturedEntryRequester = it },
                            onFocusGain = { focusGainCount++ },
                            onOpenDetails = { },
                            onPosterLongClick = { }
                        )
                    }
                }
            }
        }
        settle()
        composeRule.waitUntil(15_000) { capturedEntryRequester != null }
        composeRule.waitUntil(15_000) { capturedRowBounds != null }
        settle()

        fun firstPoster(): SemanticsNode =
            clickNodesOfSize(274, 412).minByOrNull { it.positionInRoot.x }
                ?: throw AssertionError("no poster card composed")

        fun assertInsideRow(node: SemanticsNode, whenLabel: String) {
            val rowBounds = capturedRowBounds
                ?: throw AssertionError("the row's bounds were never captured")
            val b = node.boundsInRoot
            assertTrue(
                "$whenLabel: item 0's left (${b.left}) must not cross the row's " +
                    "viewport start (row left ${rowBounds.left} + 288px)",
                b.left >= rowBounds.left + 288f - 2f
            )
            assertTrue(
                "$whenLabel: item 0 must lie fully inside the row viewport " +
                    "(bounds $b inside row $rowBounds)",
                b.left >= rowBounds.left && b.right <= rowBounds.right &&
                    b.top >= rowBounds.top && b.bottom <= rowBounds.bottom
            )
        }

        val atRest = firstPoster()
        assertInsideRow(atRest, "at rest")
        println(
            "PROBE firstPoster atRest bounds=${atRest.boundsInRoot} " +
                "rowBounds=$capturedRowBounds"
        )

        // The production entry plumbing, stated as an
        // assertion for the record: the row handed out its
        // first card's FocusRequester through
        // onFirstRowEntry (the waitUntil above already
        // enforces it; this is the explicit pin).
        assertTrue(
            "the row must hand out its first card's FocusRequester " +
                "through onFirstRowEntry",
            capturedEntryRequester != null
        )
        println(
            "PROBE firstPoster entryRequesterHandedOut=" +
                "${capturedEntryRequester != null}"
        )

        // The focus-scroll clamp pins — the mechanism the
        // focused state relies on. When item 0 gains
        // focus, its onFocused handler (HomeScreen.kt,
        // both row call sites) requests scroll offset
        // rowFocusScrollOffset(0, ...) = 0, so
        // animateScrollToItem(0, 0) leaves the list
        // exactly at its at-rest geometry — the geometry
        // asserted above; the focused first poster
        // therefore stands where the at-rest poster
        // stands. Values mirror HomeLayoutTest's proven
        // pins: both ends clamp to 0, a middle item
        // centres at -810.
        assertEquals(0, rowFocusScrollOffset(0, 8, 1920, 300))
        assertEquals(0, rowFocusScrollOffset(7, 8, 1920, 300))
        assertEquals(-810, rowFocusScrollOffset(3, 8, 1920, 300))
    }
}
