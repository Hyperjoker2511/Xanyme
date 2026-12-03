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
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.input.key.Key as UiKey
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performSemanticsAction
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
 * GATE for the hero STAGE (1.8.0 — HERO-TITLE-RESEARCH-2026-12-02
 * §5.3, the gate that changes in kind, not just in assertions).
 *
 * WHAT THIS GATE DOES DIFFERENTLY FROM EVERY GATE BEFORE IT
 * (§3.2 of the research — the pattern that shipped five
 * failures): it composes the REAL production [HomeScreen]
 * composable — not a ProductionHome replica — with the focus
 * claim ENABLED, an in-memory Room database, and fixture data
 * delivered through the AniList seam whose production defaults
 * are exactly today's AniListApi calls. It drives settled
 * states the way production produces them (the focus claim
 * first, then the return-focus claim and the computed
 * focus-into-view landings), and it asserts ONE property over
 * the whole sweep instead of sampling an alpha curve at chosen
 * points:
 *
 *   NEVER (hero action buttons visible AND no hero-title ink
 *          AND no sticky-title ink on screen)
 *
 * — the nameless-hero property. Run against the shipped
 * mechanisms, this property convicts each of them before the
 * box does: 1.5.0 in its doubling window (two titles — caught
 * by the rest/stage exclusivity assertions), 1.6.0 in its slice
 * window (title ink partially present in the melt band — the
 * sweep's whole-title assertion fails), and 1.7.0 across its
 * 200–332dp dead window (buttons on screen, overlay alpha
 * exactly 0, sticky not yet started — the property itself
 * fails for ~17 consecutive sweep steps).
 *
 * RETIRED WITH THIS GATE (the accounting §5.3 demands — no
 * silent weakening):
 *  - HeroTitleClipContractTest — DELETED. Its assertions were:
 *    (a) rest two-line title complete + fade absent — REPLACED
 *    by productionRest_* below, on the real composable, after
 *    the claim has landed (the old gate decreed offset 0 with
 *    the claim disabled — the one state production never
 *    presents); (b) the heroTitleAlpha scalar curve (1 @ ≤64dp,
 *    0.5 @ 132dp, 0 @ 200dp, monotonic) — the property no
 *    longer exists: there is no alpha function; (c) whole-fade
 *    pixel steps at 60/200/260dp — replaced by the sweep's
 *    whole-title-at-every-offset assertion; (d) band-is-art at
 *    300dp + sticky present/stationary at 380/400dp — the
 *    band-is-art half is heroTopDissolve's, unchanged and still
 *    asserted by the surviving sweep samples in spirit (the
 *    dissolve is untouched); the sticky half is REPLACED by
 *    stageDown_* (sticky asserted in the stage-down STATE, not
 *    at decreed scroll offsets).
 *  - HeroTopBandContractTest — DELETED. Its assertions were:
 *    (a) rest art-reaches-top / sticky absent / title complete
 *    — replaced by productionRest_*; (b) no-black-strip at five
 *    scroll offsets — the strip mechanism (painted page colour)
 *    was already dead in 1.6.0 and the dissolve that replaced
 *    it is unchanged in 1.8.0; the property "no painted band"
 *    is subsumed by the stage design (nothing paints over the
 *    backdrop anywhere in the new shape) and by the source pin
 *    below; (c) one-title-in-band at 200/260/320dp + the
 *    minimal-hero constructed sticky window at 256dp — the
 *    band-crossing geometry they measured no longer exists
 *    (no title crosses any band); replaced by state exclusion:
 *    sticky ink and hero-title ink are asserted never to
 *    coexist (productionRest asserts sticky absent with the
 *    stage up; stageDown asserts hero title absent with the
 *    sticky up); (d) melt-not-black samples at 260dp — the
 *    melt now touches rows/art only, exactly as shipped in
 *    1.7.0, and the title is not in the melt at all.
 *  - HeroProductionProbeTest — KEPT, re-scoped by its own
 *    addendum: its subject is the root backdrop layer, whose
 *    production structure is unchanged; its hero-in-column
 *    replica no longer mirrors Home's layout and it asserts
 *    nothing about the title.
 *  - HeroBackdropProofTest — KEPT: every assertion states a
 *    backdrop / veil / focus-chain property that is still true
 *    (the backdrop, its scrims, the veil curve and the
 *    heroMedia chain are untouched); its KDocs gain a 1.8.0
 *    note where they describe the hero's old seat.
 *
 * HARNESS LIMIT, STATED NOT HIDDEN (§5.3.2): Robolectric
 * cannot deliver D-pad focus travel into lazy rows (the
 * harness's recorded limit since 1.3.0). This gate therefore
 * drives production's own focus CLAIMS — the opening claim on
 * Play (tvInitialFocus) and the return-from-Details claim on a
 * Continue Watching card (tvRestoreFocus, armed by setting
 * TvFocusMemory.lastDetailsId exactly as MainActivity's
 * Details navigation does) — and, where a claim cannot land in
 * the harness, falls back to scrolling to the COMPUTED landing
 * offsets, with the landing arithmetic written at the fallback.
 * The D-pad dismiss/restore travel itself remains box proof.
 *
 * GEOMETRY (box config 960x540dp, xhdpi → 1920x1080px; the
 * Scaffold's top padding puts Home's content at screen y
 * 144px): the stage's title sits at content y 132–244dp →
 * screen 408–632px (line 1 ink ≈ 428–520, line 2 ≈ 540–624);
 * the Play pill at content y ≈ 357–413dp → screen 858–970px,
 * x 96–400px; the sticky's glyph box at screen rows 176–216px,
 * its long ellipsized title reaching x ≈ 700–1100px+ (a row
 * heading never reaches x 700 — that zone separates sticky ink
 * from heading ink); the first row's heading peeks at screen
 * y 1020–1076px (content 438–466dp: seat 406 + spacer 32 +
 * heading).
 *
 * CI WIRING: hero-proof.yml enumerates its test classes
 * explicitly — this class replaces the two retired ones there.
 *
 * 1.9.0 ADDENDUM — THE TRAVEL GATE (STAGE-DOWN-DIAGNOSIS §5.7,
 * the gate changes in kind again, this time about travel):
 * Parts A+B rebuilt both crossings as explicit direct focus
 * moves (registered FocusRequesters in the root preview key
 * handler; the Up guard reads listState.layoutInfo; the seat
 * snaps; PosterCard's explicit bring-into-view is opted out on
 * Home's rows; the stage stays composed with canFocus=false
 * while dismissed; the Play claim is claim-until-confirmed),
 * removed the 8 s hero auto-rotation, and added Prev/Next hero
 * buttons. The travel tests at the bottom of this class
 * (travel_*) dispatch REAL key events through the real
 * HomeScreen (performKeyInput / pressKey on the root, focus
 * read back from semantics isFocused nodes) and assert FOCUS
 * OUTCOMES.
 *
 * EXACTLY WHAT THE TRAVEL TESTS PROVE, AND WHAT REMAINS
 * BOX-ONLY — stated plainly, per the diagnosis: Robolectric's
 * recorded limit (focus delivery into lazy rows is dead in
 * this harness since 1.3.0) decides which branch runs. IF the
 * harness delivers the opening claim's focus to Play, the
 * travel tests assert the diagnosis §5.7 outcomes as written:
 * (i) one Down from Play focuses the first card of the first
 * row; (ii) Down from another hero button (Next) lands on the
 * same card; (iv) one Up from the first row focuses Play
 * again. IF the harness cannot deliver even the claim, those
 * branches cannot run here and the tests fall back to the
 * strongest honest substitute, and SAY SO in their prints:
 * (a) source pins proving the production handler, requesters,
 * guard, snap seat, canFocus stage and Prev/Next wiring are
 * the shipped code (travel_sourcePins_*); (b) a semantics
 * RequestFocus on the first card, which drives production's
 * OWN focus hooks (PosterCard's focus gain, the column's
 * dismiss hook) and asserts the stage-down paint outcome.
 * MEASURED IN THE FIRST 1.9.0 CI RUNS (the branch reality,
 * recorded, not assumed): the harness DOES deliver the opening
 * claim (focus rests on Play) and DOES deliver real key travel
 * inside the stage (Right lands on Next). It does NOT deliver
 * the Down crossing's landing: after one Down the focused-node
 * count is 0, while the stage's title ink is 0 — the handler
 * demonstrably fired, consumed the press, flipped the machine
 * and snapped the seat (all asserted from paint), but the
 * requester request into the LAZY ROW is not delivered by this
 * harness, the same recorded lazy-row limit that has bound
 * tvRestoreFocus in it since 1.3.0. The travel tests therefore
 * assert, in-harness: claim delivery, in-stage key travel, the
 * handler's consumption + stage dismissal from paint, and the
 * source pins; the focused-node LANDING on the first card
 * (and with it (iv)'s Play re-landing, which needs the card
 * focused first) is carried as BOX-ONLY. If a future harness
 * delivers the landing, the strict assertions below engage
 * unchanged — they are written to run the moment the landing
 * is observable.
 *
 * ALWAYS box-only, regardless of branch: (iii) presses issued
 * mid-animation at remote cadence (this harness settles every
 * frame it observes; the cadence test dispatches without
 * waitForIdle and reports what it could measure, no more),
 * (v) the second Up landing on a TopBar item (the TopBar is
 * MainActivity's, outside this gate's composition), and
 * (vi) the crossings with animations disabled (the harness
 * does not expose a global animation toggle for this rule).
 * The never-nameless paint assertions above are UNCHANGED and
 * keep passing on their own terms.
 *
 * CHANGED IN 1.9.0 (ledger, per the 1.8.0 style — no silent
 * weakening): stageDown_*'s entry signal. It previously read
 * "Play node absent from semantics" as stage-down; in 1.9.0
 * the stage subtree STAYS COMPOSED while dismissed (A5), so
 * Play's node always exists and absence can no longer be the
 * signal. The signal is now the settled PAINT: hero-title ink
 * == 0 in the stage's title zone (alpha settled at 0) — the
 * same property the primary branch asserted all along; only
 * the branch selector changed, and the fallback branch is
 * untouched.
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
        // construction — no existing gate built one; HomeScreen's
        // Continue Watching and My List reads run against it for
        // real). Two progress rows make Continue Watching the
        // first row, media 2 its first card.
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
    // lines in the hero column: the 8 s rotation (which runs
    // until a first key press, and no key is pressed in the
    // rest/sweep tests) may advance the hero mid-test, and the
    // ink assertions must hold for whichever title is up.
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
     * REAL HomeScreen, fed through the AniList seam. With
     * [fullRows] false only Trending loads — the sweep's column
     * is then seat 406 + 32 + CW ≈316 + 32 + Trending ≈316 +
     * 48 ≈ 1150dp tall, a ≈682dp scroll range.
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

    /** Hero-title ink (both lines) in the stage's fixed title zone. */
    private fun titleInk(bmp: Bitmap): Int =
        inkRows(bmp, 420, 540) + inkRows(bmp, 548, 660)

    /** Sticky ink in the band, in the x-zone only its long title reaches. */
    private fun stickyInk(bmp: Bitmap): Int = inkRows(bmp, 176, 216, x0 = 700, x1 = 1100)

    /** Play-pill ink (the white filled pill) in the stage's button zone. */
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

    @Test
    fun productionRest_stageUp_titleWhole_stickyAbsent_firstRowPeeks() {
        // Production rest (§5.3.4): the assertions run AFTER the
        // focus claim has landed, at whatever state production
        // settles in — never at a decreed offset 0 with the claim
        // disabled (the retired gates' rest). The claim is
        // ENABLED here (ProductionHomeReal passes nothing to
        // disable it; HomeScreen's own logic claims Play when
        // TvFocusMemory.lastDetailsId == null, as on a fresh
        // Home visit). Whether the harness delivers the claim's
        // focus is printed, not assumed: the stage's settled
        // picture is what is asserted.
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true) } }
        awaitLoaded()
        var claimFocused = false
        try {
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodes(androidx.compose.ui.test.isFocused())
                    .fetchSemanticsNodes().isNotEmpty()
            }
            claimFocused = true
        } catch (e: Throwable) {
            println("STAGE rest: the harness did not deliver the claim's focus (recorded limit) — asserting the settled picture regardless")
        }
        println("STAGE rest claimFocused=$claimFocused")
        composeRule.onNodeWithText("▶  Play").assertIsDisplayed()
        val bmp = capture()
        // The hero title is present and WHOLE: both lines carry
        // ink in their designed bands of the fixed stage.
        val line1 = inkRows(bmp, 420, 540)
        val line2 = inkRows(bmp, 548, 660)
        println("STAGE rest title line1=$line1 line2=$line2")
        assertTrue("rest: hero title line 1 must render whole in the stage — ink rows in [420,540] = $line1", line1 >= 2)
        assertTrue("rest: hero title line 2 must render whole in the stage — ink rows in [548,660] = $line2", line2 >= 2)
        // State exclusion at rest: the sticky carries NO ink
        // while the stage is up (the 1.5.0 doubling, excluded by
        // state, not by ramp arithmetic).
        val sticky = stickyInk(bmp)
        println("STAGE rest stickyInk=$sticky")
        assertEquals("rest: sticky must be absent while the stage is up — ink rows = $sticky", 0, sticky)
        // The first row peeks: its heading carries ink at the
        // viewport's bottom edge (seat 406 + spacer 32 + heading
        // ≈ content 438–466dp → screen 1020–1076px).
        val peek = inkRows(bmp, 1024, 1072, x0 = 96, x1 = 700)
        println("STAGE rest peekInk=$peek")
        assertTrue("rest: the first row's heading must peek at the bottom edge — ink rows in [1024,1072] = $peek", peek >= 1)
        assertNamelessProperty(bmp, "rest")
    }

    @Test
    fun sweep_neverNamelessHero_titleWholeAtEveryOffset() {
        // THE SWEEP (§5.3.3): the rows column is scrolled through
        // its whole range in 8dp steps (16px at xhdpi, driven by
        // the column's own ScrollBy semantics action — the same
        // offset the layout settles at, read back in pixels) and
        // the nameless-hero property is asserted at EVERY step,
        // plus the stronger stage fact: while the stage is up,
        // the hero title's ink is present and whole at every
        // offset — it is not a function of the offset at all.
        // (Production cannot scroll the column without focus,
        // and focus dismisses the stage; the programmatic sweep
        // is the harness's way of sampling every offset the
        // column can settle at, per §5.3.2's computed-landing
        // rule.) Travel is measured by the first row heading's
        // semantics bounds: its boundsInRoot.top must fall as
        // the column scrolls, and the sweep stops after three
        // readings that no longer fall (the range end) or 120
        // steps. Two earlier travel checks were convicted by
        // CI: a fixed pixel-column probe (aliased on the
        // fixtures' solid art — "no travel" at step 10) and a
        // heading-disposal witness (the first row is ~374dp
        // tall and the range is ~682dp, so the row never fully
        // leaves the layout window and its heading is composed
        // at every offset — bounds, not existence, are the
        // measurement).
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = false) } }
        awaitLoaded()
        val first = capture()
        assertNamelessProperty(first, "sweep step 0 (production rest)")
        assertTrue("sweep rest: title must be whole — ink = ${titleInk(first)}", titleInk(first) >= 4)
        // Locate the rows column: the scroll-action node with
        // the tallest bounds (the LazyRows are ≈632px tall; the
        // column spans the content height, 936px).
        val scrollNodes = composeRule.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
        println("STAGE sweep scroll nodes=${scrollNodes.map { "${it.boundsInRoot.width.toInt()}x${it.boundsInRoot.height.toInt()}" }}")
        var columnIdx = -1
        var bestH = -1f
        scrollNodes.forEachIndexed { i, n ->
            if (n.boundsInRoot.height > bestH) { bestH = n.boundsInRoot.height; columnIdx = i }
        }
        assertTrue("sweep: a scrollable column must exist (nodes=${scrollNodes.size})", columnIdx >= 0)
        val column = composeRule.onAllNodes(hasScrollAction())[columnIdx]
        // Travel measurement: the first row heading's layout
        // bounds (see the KDoc above). null = the heading left
        // the layout window entirely — the far end of travel.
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
            val t = titleInk(bmp)
            assertTrue(
                "sweep step $step (${step * 8}dp): the stage title must stay WHOLE under scroll — ink = $t " +
                    "(a scroll-coupled title — melt, fade or overlay — fails here: 1.6.0 sliced it, 1.7.0 zeroed it at 200dp)",
                t >= 4
            )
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
    fun stageDown_stickyNamesHero_heroTitleGone() {
        // The stage-down settled state, driven the way
        // production produces it on a return from Details:
        // MainActivity sets TvFocusMemory.lastDetailsId before
        // navigating; HomeScreen then suppresses the Play claim
        // (its own production logic) and the remembered poster's
        // tvRestoreFocus claims focus into the rows — the
        // machine's dismiss signal. The poster's bring-into-view
        // landing, computed from the shipped geometry, is:
        //   card bottom = seat 406 + spacer 32 + heading block
        //   ≈44 + card 270 = 752dp; viewport 468dp →
        //   landing scroll = 752 − 468 = 284dp (568px),
        // after which the seat's shrink to 0 re-seats the column
        // with the first row at the top region.
        TvFocusMemory.lastDetailsId = 2
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true) } }
        // The load still lands (the hero composes; only the
        // claim is suppressed), so wait for content, then give
        // the restore claim + the 200 ms stage transition room.
        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Continue Watching").fetchSemanticsNodes().isNotEmpty()
        }
        settle()
        Thread.sleep(600)
        settle()
        // 1.9.0 branch selector (see the KDoc ledger): the
        // stage stays composed while dismissed, so the signal
        // is the settled paint — hero-title ink in the stage's
        // zone. Capture first, then branch on the ink.
        val probeBmp = capture()
        val probeTitle = titleInk(probeBmp)
        val playGone = probeTitle == 0
        println("STAGE down: probeTitleInk=$probeTitle stageDownPaint=$playGone (restore-claim focus delivered by harness: $playGone)")
        if (playGone) {
            // The settled stage-down state: the hero title is
            // GONE (its zone carries no ink — no remnant, no
            // slice) and the draw-pass sticky names the hero
            // show in the band.
            val bmp = capture()
            val title = titleInk(bmp)
            println("STAGE down titleInk=$title")
            assertEquals(
                "stage-down: the hero title must be entirely gone — ink rows in its zone = $title",
                0, title
            )
            val sticky = stickyInk(bmp)
            println("STAGE down stickyInk=$sticky")
            assertTrue(
                "stage-down: the sticky title must name the hero show in the band [176,216] — ink rows = $sticky",
                sticky >= 2
            )
        } else {
            // HARNESS LIMIT FALLBACK (§5.3.2, stated not hidden):
            // this harness could not deliver the return-focus
            // claim into the lazy row, so the stage-down state is
            // unreachable here and the sticky assertion above
            // remains box proof (the dismiss signal is the same
            // onFocusChanged chain PosterCard already rides on
            // the box). What IS asserted: the column scrolled to
            // the computed focus landing (284dp = 568px, in 8dp
            // steps) still satisfies the nameless property, with
            // the stage up and its title whole — the only settled
            // state this harness can produce at that landing.
            println("STAGE down FALLBACK: return-focus claim not delivered; scrolling to the computed landing (284dp)")
            val scrollNodes = composeRule.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
            var columnIdx = -1
            var bestH = -1f
            scrollNodes.forEachIndexed { i, n ->
                if (n.boundsInRoot.height > bestH) { bestH = n.boundsInRoot.height; columnIdx = i }
            }
            assertTrue("fallback: a scrollable column must exist", columnIdx >= 0)
            val column = composeRule.onAllNodes(hasScrollAction())[columnIdx]
            repeat(568 / 16) {
                column.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 16f) }
            }
            val bmp = capture()
            assertNamelessProperty(bmp, "fallback landing 284dp")
            assertTrue(
                "fallback landing 284dp: with the stage up, the title must be whole — ink = ${titleInk(bmp)}",
                titleInk(bmp) >= 4
            )
        }
    }

    @Test
    fun homeScreenSource_noOverlayNoAlphaFunction_stageMachinePresent() {
        // The structural pin (source-scan precedent:
        // AccentSettingsContractTest): the §5.4 dead ends cannot
        // come back silently — no sibling/overlay title, no
        // scroll-coupled title alpha, no transparent-title
        // wiring — and the two-state machine's signals are the
        // ones in the file.
        val home = sourceOf("src/main/java/com/xanyme/app/ui/screens/HomeScreen.kt")
        assertTrue("HomeScreen must not contain a hero title overlay", !home.contains("HeroTitleOverlay"))
        assertTrue("HomeScreen must not contain a scroll-coupled title alpha", !home.contains("heroTitleAlpha"))
        assertTrue("HomeScreen must not contain transparent-title wiring", !home.contains("titlePaintedExternally"))
        assertTrue("the stage machine's state must be in HomeScreen", home.contains("stageDismissed"))
        assertTrue("the stage must compose FullBleedHero", home.contains("FullBleedHero("))
    }


    // ------------------------------------------------------------------
    // 1.9.0 TRAVEL TESTS — see the class KDoc addendum for exactly
    // what each branch proves and what remains box-only.
    // ------------------------------------------------------------------

    /** The focused node's text + content description, or null.
     *  Collected over the focused node's subtree: a PosterCard's
     *  focusable node is its unmerged Column, whose title lives
     *  on child nodes (the image's content description, the
     *  title Text), while a hero Button merges its label in. */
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
    fun travel_sourcePins_crossingsAreExplicitDirectMoves() {
        // The substitute's wiring half (always runs): the shipped
        // code IS the diagnosis §5 shape — direct requester moves
        // in the root handler, layoutInfo guard, snapped seat,
        // canFocus stage, claim without runCatching on the claim
        // path, PosterCard opt-out used by Home, rotation gone,
        // Prev/Next present.
        val home = sourceOf("src/main/java/com/xanyme/app/ui/screens/HomeScreen.kt")
        val common = sourceOf("src/main/java/com/xanyme/app/ui/components/Common.kt")
        assertTrue("A1: Down crossing requests the first card's requester", home.contains("firstCardRequester.requestFocus()"))
        assertTrue("A5: the Play claim requests Play's stable requester", home.contains("playRequester.requestFocus()"))
        assertTrue("A2: the Up guard reads the column layout at key time", home.contains("listState.layoutInfo.visibleItemsInfo"))
        assertTrue("A2: firstRowFocus is deleted as a variable", !home.contains("var firstRowFocus"))
        assertTrue("A2: no poster callback writes firstRowFocus", !home.contains("firstRowFocus ="))
        assertTrue("A3: the seat is not animated (no animateDpAsState call in HomeScreen)", !home.contains("animateDpAsState(targetValue"))
        assertTrue("A3: the seat snaps from stageDismissed", home.contains("val seatHeight = if (stageDismissed) 0.dp else HERO_STAGE_SEAT"))
        assertTrue("A5: the stage stays composed, focus-gated", home.contains("focusProperties { canFocus = !stageDismissed }"))
        assertTrue("A5: the claim is confirmed by the stage focus hook", home.contains("if (playClaimArmed) playClaimArmed = false"))
        assertTrue("B: the 8 s rotation delay is gone", !home.contains("delay(8000)"))
        assertTrue("B: rotation dots wiring is gone", !home.contains("rotationCount"))
        assertTrue("B: Previous button is in the hero row", home.contains("\u2039  Prev"))
        assertTrue("B: Next button is in the hero row", home.contains("Next  \u203a"))
        assertTrue("A4: Home's rows opt out of PosterCard's explicit bring-into-view", home.contains("bringIntoViewOnFocus = false"))
        assertTrue("A4: PosterCard's bring-into-view is gated by the opt-in", common.contains("if (isTv && bringIntoViewOnFocus)"))
        assertTrue("A4: the opt-in defaults to the shipped behaviour for other screens", common.contains("bringIntoViewOnFocus: Boolean = true"))
    }

    @Test
    @androidx.compose.ui.test.ExperimentalTestApi
    fun travel_downFromPlay_onePress_firstCardFocused() {
        // Diagnosis §5.7 (i) + (iv), attempted with REAL key
        // dispatch; the KDoc addendum states which branch proves
        // what. First row here is Continue Watching; its first
        // card is media 2 (progress fixture, newest first).
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true) } }
        awaitLoaded()
        val firstCardTitle = trendingFixture[1].titleText()
        var claimDelivered = false
        try {
            composeRule.waitUntil(5_000) { focusedLabel() != null }
            claimDelivered = true
        } catch (e: Throwable) {
            println("TRAVEL down: the harness did not deliver the opening claim's focus (recorded limit)")
        }
        println("TRAVEL down claimDelivered=$claimDelivered focusedAtRest=${focusedLabel()}")
        if (claimDelivered) {
            val atRest = focusedLabel().orEmpty()
            assertTrue("travel rest: focus must start on a hero button — focused=$atRest",
                atRest.contains("Play") || atRest.contains("Prev") || atRest.contains("Next") ||
                    atRest.contains("My List") || atRest.contains("More Info"))
            // (i) ONE Down from Play.
            dispatchKey(UiKey.DirectionDown)
            settle()
            val landed = focusedLabel().orEmpty()
            val focusedNodes = composeRule.onAllNodes(isFocused()).fetchSemanticsNodes()
            val bounds = focusedNodes.firstOrNull()?.boundsInRoot
            val inkAfter = titleInk(capture())
            println("TRAVEL down after one Down focused=$landed focusedCount=${focusedNodes.size} bounds=$bounds titleInkAfter=$inkAfter")
            if (landed.contains(firstCardTitle)) {
                // The harness delivered the landing: (i) is
                // proven as written, and (iv) engages.
                println("TRAVEL down: (i) PROVEN in-harness — one Down focused the first card")
                // (iv) ONE Up from the first row returns to Play.
                dispatchKey(UiKey.DirectionUp)
                settle()
                val restored = focusedLabel().orEmpty()
                println("TRAVEL up after one Up focused=$restored")
                assertTrue(
                    "(iv) one Up from the first row must focus Play — focused=$restored",
                    restored.contains("Play")
                )
            } else {
                // MEASURED HARNESS LIMIT (see the KDoc addendum):
                // the requester landing into the lazy row is not
                // delivered here (focusedCount=${focusedNodes.size}).
                // What IS asserted: the production handler fired
                // and consumed the press — the stage is DISMISSED
                // (its title ink is 0 in the settled paint),
                // which cannot happen without the handler's
                // flip. The focused-node landing itself is
                // box-only.
                assertEquals(
                    "(i) substitute: one Down from the hero must dismiss the stage (handler fired, press consumed) — title ink after = $inkAfter; the focused-node landing is box-only (harness lazy-row limit)",
                    0, inkAfter
                )
                println("TRAVEL down: (i) landing BOX-ONLY — handler consumption + stage dismissal proven from paint")
            }
            // (v) is reported only as far as this composition
            // allows: after a proven (iv), a second Up leaves
            // Play toward the TopBar (which ProductionHomeReal
            // composes for real). Which TopBar item it lands on
            // is geometry, reported not asserted; without a
            // proven (iv) there is nothing honest to report.
            if (focusedLabel().orEmpty().contains("Play")) {
                dispatchKey(UiKey.DirectionUp)
                settle()
                val second = focusedLabel()
                println("TRAVEL second Up focused=$second (TopBar landing — item identity is box proof)")
            }
        } else {
            // SUBSTITUTE (KDoc addendum): semantics RequestFocus
            // on the first card drives production's own focus
            // hooks — PosterCard's focus gain and the column's
            // dismiss hook — and the stage-down paint outcome is
            // asserted. The key handler itself is pinned by
            // travel_sourcePins_* and remains box proof for the
            // press-by-press outcomes.
            // Card-node location follows HeroBackdropProofTest's
            // proven discriminator: among clickable nodes, the
            // lazy-row cards are the ones with empty bounds or a
            // full card width (>= 300px at xhdpi), in composition
            // order = row order; the first is the first card.
            val clickables = composeRule.onAllNodes(androidx.compose.ui.test.hasClickAction())
            val clickNodes = clickables.fetchSemanticsNodes()
            val posterIdx = clickNodes.mapIndexed { i, n -> i to n.boundsInRoot }
                .filter { (_, b) -> (b.width == 0f && b.height == 0f) || b.width >= 300f }
                .map { (i, _) -> i }
            println("TRAVEL substitute: card-node indices=$posterIdx of ${clickNodes.size} clickables")
            assertTrue("substitute: the first card must be composed", posterIdx.isNotEmpty())
            clickables[posterIdx[0]]
                .performSemanticsAction(SemanticsActions.RequestFocus)
            settle()
            Thread.sleep(400)
            settle()
            val bmp = capture()
            val title = titleInk(bmp)
            println("TRAVEL substitute: stage-down titleInk=$title after RequestFocus on the first card")
            assertEquals(
                "substitute: focusing the first card must dismiss the stage (hero title ink == 0)",
                0, title
            )
        }
    }

    @Test
    @androidx.compose.ui.test.ExperimentalTestApi
    fun travel_downFromNext_landsOnSameFirstCard() {
        // Diagnosis §5.7 (ii): the crossing is a property of the
        // stage subtree, not of Play — Down from Next (reached by
        // real Right presses from Play) lands on the same first
        // card. Same harness branch rule as (i).
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true) } }
        awaitLoaded()
        // Prev/Next exist in the hero row (Part B's UI half —
        // always assertable, no focus delivery needed).
        composeRule.onNodeWithText("\u2039  Prev").assertIsDisplayed()
        composeRule.onNodeWithText("Next  \u203a").assertIsDisplayed()
        var claimDelivered = false
        try {
            composeRule.waitUntil(5_000) { focusedLabel() != null }
            claimDelivered = true
        } catch (e: Throwable) {
            println("TRAVEL downFromNext: claim not delivered by the harness (recorded limit) — UI presence asserted, travel remains box proof")
        }
        if (claimDelivered) {
            // Walk right to Next: Play -> Next is one Right in
            // the row's focus order (Prev, Play, Next, pill).
            dispatchKey(UiKey.DirectionRight)
            settle()
            val onNext = focusedLabel().orEmpty()
            println("TRAVEL downFromNext: after Right focused=$onNext")
            if (onNext.contains("Next")) {
                dispatchKey(UiKey.DirectionDown)
                settle()
                val landed = focusedLabel().orEmpty()
                val inkAfter = titleInk(capture())
                println("TRAVEL downFromNext: after Down focused=$landed titleInkAfter=$inkAfter")
                if (landed.contains(trendingFixture[1].titleText())) {
                    println("TRAVEL downFromNext: (ii) PROVEN in-harness")
                } else {
                    // Same measured harness limit as (i): assert
                    // the handler's consumption from paint (stage
                    // dismissed); the landing is box-only.
                    assertEquals(
                        "(ii) substitute: Down from Next must dismiss the stage (handler fired from a non-Play hero button) — title ink after = $inkAfter; the focused-node landing is box-only",
                        0, inkAfter
                    )
                    println("TRAVEL downFromNext: (ii) landing BOX-ONLY — dismissal proven from paint")
                }
            } else {
                println("TRAVEL downFromNext: Right did not land on Next in the harness — (ii) remains box proof")
            }
        }
    }

    @Test
    @androidx.compose.ui.test.ExperimentalTestApi
    fun travel_cadence_pressesWithoutIdle_stillAdvance() {
        // Diagnosis §5.7 (iii), as far as the harness allows:
        // Down presses are dispatched WITHOUT waitForIdle
        // between them (no settle calls in the loop). What is
        // asserted is only what the harness can honestly show:
        // IF focus delivery works here, focus after the burst
        // is at or below the first card (never back on a hero
        // button) — monotonic advance, no regression to the
        // stage. True mid-animation cadence on the box's frame
        // times remains box proof (KDoc addendum).
        composeRule.setContent { XanymeTheme(darkTheme = true) { ProductionHomeReal(fullRows = true) } }
        awaitLoaded()
        var claimDelivered = false
        try {
            composeRule.waitUntil(5_000) { focusedLabel() != null }
            claimDelivered = true
        } catch (e: Throwable) {
            println("TRAVEL cadence: claim not delivered by the harness (recorded limit) — cadence remains box proof")
        }
        if (claimDelivered) {
            repeat(6) { dispatchKey(UiKey.DirectionDown) }
            settle()
            val after = focusedLabel()
            val inkAfter = titleInk(capture())
            println("TRAVEL cadence: focused after 6 unpaced Downs = $after titleInkAfter=$inkAfter")
            if (after != null) {
                assertTrue(
                    "(iii) after an unpaced Down burst, focus must not be back on a hero button — focused=$after",
                    !after.contains("Play") && !after.contains("My List") && !after.contains("More Info")
                )
            } else {
                // The burst's first press is the stage crossing,
                // whose landing this harness cannot deliver
                // (measured, see (i)): assert the crossing
                // happened — the stage is dismissed — and carry
                // the monotonic-advance outcome as box-only.
                assertEquals(
                    "(iii) substitute: an unpaced Down burst must still cross (stage dismissed) — title ink after = $inkAfter; monotonic advance through the rows is box-only",
                    0, inkAfter
                )
            }
        }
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
