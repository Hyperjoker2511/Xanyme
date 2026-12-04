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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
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
 * 1.13.1 — THE GEOMETRY CORRECTION (the owner's box
 * verdict on 1.13.0: the first row's posters stood half
 * cut — the 188dp window was shorter than one 270dp
 * poster, and the heading inside it ate 48dp more, so
 * 140dp of art showed at rest). The stage is compressed
 * by 34dp (inset deleted, gaps tightened, synopsis
 * reserve 40dp at a 20sp line height — the title zone
 * keeps its full 112dp) and the FIRST row's heading
 * moves into the stage's fixed bottom edge (a 56dp
 * band), so the window's first item is the poster rail
 * itself. The full account, pinned in production below:
 * 246dp hero + 56dp heading band + 166dp window = the
 * 468dp content box. Stated plainly in the ledger
 * because the arithmetic is the design: a 270dp window
 * would need the stage at 198dp, and the keeps alone —
 * title zone 112 + meta 20 + buttons 56 + the heading
 * band's 56 — already exceed that before a single gap
 * or synopsis line; the window therefore takes
 * everything the keeps leave, the art's visible height
 * at rest rises 140dp -> 166dp, and a 24dp bottom fade
 * (present only while the window can scroll forward)
 * makes the art's continuation below the window's edge
 * read as depth. The window's measured height and top
 * are pinned EXACTLY (test 2), so any future geometry
 * change must re-derive the account deliberately.
 *
 * 1.13.2 — THE SETTLEMENT (the owner's Option A,
 * 2026-12-04): the keep 1.13.1 could not release is
 * released by the owner — the TopBar's 72dp reservation.
 * On TV Home the content composes full-bleed under the
 * TopBar (MainActivity takes no top inset on that
 * route; the bar floats over the backdrop art), so the
 * stage + window system gets the FULL 540dp canvas.
 * The gaps/padding trim by 16dp more (stage gaps 4->2,
 * buttons' top gap 10->6, heading gap 8->4, heading
 * bottom pad 16->12 — the title zone, synopsis and
 * buttons are NOT trimmed) and the TV Home posters step
 * down a touch (180x270 -> 160x240, aspect kept). The
 * settled account, pinned in production below:
 * 238dp hero + 48dp heading band = 286dp of stage, and
 * a 254dp window = one FULL 240dp poster row at rest +
 * a 14dp peek of the cards' title line under the 24dp
 * fade. THE PROPERTY PIN (test 2): the window's measured
 * height is >= the 240dp poster height — the property
 * that failed on the box in 1.13.0 and could not be met
 * in 1.13.1 — alongside the exact account (top 286dp,
 * height 254dp), so the settlement cannot drift either.
 * The replica below mirrors MainActivity's overlay
 * exactly (the same padding expression, its TV-Home
 * branch taken), and the zone samplers are re-based to
 * a content box that starts at the screen's top edge.
 *
 * 1.13.3 — THE SEPARATION (the owner's ruling on
 * 1.13.2's box photo, 2026-12-04: "Nav bar and below
 * are different — it's easy to separate them"): the
 * overlay is REVERTED — the nav bar keeps its own 72dp
 * band, the stage lives entirely below it — the gaps
 * trim 12dp more, and the TV Home posters step down to
 * 120x180 (the owner's word: 160x240 was "very big
 * posters, not good seeing on tv"). The settled
 * account, pinned in production below: 234dp hero +
 * 40dp heading band = 274dp of stage in the 468dp
 * content box below the bar, and a 194dp window = one
 * FULL 180dp poster row at rest + a 14dp peek under
 * the 24dp fade (the peek is banked, not spent — the
 * posters do not grow back into the taller window).
 * THE SEPARATION PROPERTY is this build's headline
 * pin, asserted in productionRest in the strong form:
 * the hero title's semantics node stands entirely
 * below the TopBar's band (its top >= the content box
 * top, 144px on this frame) AND both title lines
 * carry ink in bands that lie entirely below the band
 * (line 1 sampled at y 160..240, line 2 at y 272..352
 * — the 1.13.2 samplers' windows moved down by
 * exactly the bar's 144px, the title zone standing
 * first in the stage; the 1.13.2 x-window's "clear
 * of the nav band" rationale is retired, the bar no
 * longer overlaps the title at any x). The window's top in production
 * coordinates is 144 + 548 = 692px and its height
 * 388px; windowArtRows' band (y 1000..1060) is
 * UNCHANGED — the window's art now spans [692, 1052]px
 * and still reaches it. Pins whose numbers moved with
 * the frame, REPLACED not eased (same subjects, zero
 * moved): the CW heading's at-rest top (< 692, was
 * < 572), the sweep's Trending at-rest range
 * ([688, 700], was [568, 580]) and end-state bound
 * (< 692, was < 572), productionRest_travels' bound
 * (>= 684, was >= 564 — the same ~120dp of travel),
 * the source pins' card-size pair (120x180), and the
 * replica's content padding (the Scaffold's top
 * padding, unconditional). The MainActivity overlay
 * source pin is INVERTED: the overlay expression must
 * now be ABSENT and the plain reservation present —
 * the separation in source form. Two pins are ADDED:
 * the TopBar's liquid-glass finish (the owner's
 * "just use nav bar liquid glass" — its sheen stops
 * in MainActivity's source; the bar's elements stand
 * on the pane as the separate components they already
 * were) and the veil's text-column floor
 * (BackdropVeil.columnFloorLayerFor, applied in
 * FullBleedBackdrop — the legibility item from the
 * same photo: meta/synopsis washing over bright art).
 * No pin is dropped.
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
 *     bands carry ink), Play stands displayed, the first
 *     row's heading stands in the stage's fixed bottom
 *     edge (1.13.1 — no longer inside the rows window),
 *     the rows window's measured top and height match
 *     the geometry account exactly (274dp / 194dp in
 *     the content box — 1.13.3, with the property pin:
 *     the window fits one full 180dp poster row plus
 *     its peek), and the first row's poster
 *     art stands whole in the window and reaches its
 *     lower band (softened only by the fade's own band,
 *     never cut by an internal gap).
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
 * CHANGED IN 1.13.1 (ledger — no silent weakening):
 *  - The zone samplers move with the compressed stage
 *    (title zone now content 0..112dp, the action row at
 *    content 190..246dp, the stage heading at content
 *    254..286dp, the window at content 302..468dp).
 *  - productionRest_fixedStage_*: the heading assertion
 *    INVERTS its layer — the first row's heading must
 *    stand in the STAGE (above the window's top edge),
 *    where 1.13.0 required it inside the window; the
 *    scroll-travel proof moves from that heading (now
 *    fixed — the test asserts it does NOT move, a
 *    stronger form of the stage pin) to the Trending
 *    heading arriving in the window, and the test gains
 *    the window-account pin (measured top/height) and
 *    the art-to-the-window's-edge pin. The test is
 *    renamed ...firstRowHeadingInStage... for the move.
 *  - sweep_*: the CW heading's travel assertion becomes
 *    a fixedness assertion (it stands in the stage now);
 *    the travel proof is the Trending heading's end
 *    position, its range re-based to the new window top.
 *  - rowsWindowColumnId: the window column is now found
 *    as the OUTERMOST scrollable ancestor of the first
 *    CW poster (the CW heading, its old anchor, no longer
 *    lives in the window), and the id is cached after
 *    the first derivation — the column node itself is
 *    never disposed, while the poster it was derived
 *    from scrolls out of composition during the sweep.
 *  - extremeTitle_*: Play's expected offset drops with
 *    the compressed gaps/synopsis (380px, was ~464px);
 *    the zone-ink assertion is unchanged.
 *  - Pin 1 gains the 1.13.1 load-bearing pieces (the
 *    heading band, the stage total, the stage heading,
 *    the window fade); the window-offset pin follows the
 *    new source shape (windowTop, not the inline
 *    HERO_STAGE_HEIGHT expression).
 *
 * CHANGED IN 1.13.2 (ledger — no silent weakening):
 *  - The replica's content Box takes MainActivity's
 *    TopBar-overlay padding (top inset 0 on TV Home);
 *    every screen-coordinate zone moves UP by the 72dp
 *    the Scaffold used to reserve: title zone now screen
 *    0..112dp, the action row at screen 182..238dp, the
 *    stage heading at screen 242..274dp, the window at
 *    screen 286..540dp.
 *  - productionRest_fixedStage_*: the window-account pin
 *    is re-derived (top 286dp / height 254dp) and gains
 *    THE PROPERTY PIN — window height >= the 240dp
 *    poster height, the property whose failure on the
 *    box opened the geometry line. The art pin's meaning
 *    shifts with the settlement: the first row's art now
 *    stands WHOLE in the window (it ends at 526dp, above
 *    the window's bottom edge) and reaches into the
 *    window's lower band under the fade — the sampler
 *    and its >= 2 threshold are unchanged.
 *  - The title line-1 sampler moves to a NAV-FREE
 *    x-window: since 1.13.2 the TopBar floats over the
 *    title zone's band — sampling the old x-range would
 *    let the bar's white wordmark and selected label
 *    impersonate title ink. The window settled at
 *    480..1280px: right of the bar's white ink (wordmark
 *    and the selected Home label end by ~390px), left of
 *    its white icon buttons (~1728px+), over only its
 *    grey unselected labels, which the near-white ink
 *    threshold rejects (the first 1.13.2 run proved that
 *    empirically — a window over two grey labels read
 *    exactly 0; that same run showed the fixture titles'
 *    first lines do not reach 1020px, which is why the
 *    window starts at 480, not further right). The
 *    assertion itself is unchanged (line 1 must carry
 *    real title ink), and the reserved-maximums one-line
 *    assertion (upper band EMPTY) stays exact: a
 *    one-line title's ink never reaches that band
 *    either. Line 2's band is below the bar's content
 *    and its sampler is unchanged but for the re-base.
 *  - sweep_*: the travel ranges re-base to the new
 *    window top (286dp = 572px); the CW heading's
 *    fixedness assertion is unchanged in form.
 *  - extremeTitle_*: the comment's arithmetic follows
 *    the trimmed gaps (Play at ~364px); the asserted
 *    range is unchanged.
 *  - Pin 1 gains the settlement's pieces in MainActivity
 *    (the onHomeTv top-inset release) and the TV card
 *    size (160x240) in HomeScreen.
 *
 * CHANGED IN 1.13.3 (ledger — no silent weakening):
 *  - The replica's content Box applies the Scaffold's
 *    top padding unconditionally (MainActivity's
 *    reverted padding); every screen-coordinate zone
 *    moves DOWN by the bar's 72dp, less the stage's
 *    4dp of extra trim: title zone now screen
 *    72..184dp, the action row at screen 250..306dp,
 *    the stage heading at screen 308..340dp, the
 *    window at screen 346..540dp.
 *  - productionRest_fixedStage_* gains THE SEPARATION
 *    PIN (the title's semantics node entirely below
 *    the bar's band) and its window-account pin is
 *    re-derived (top 346dp / height 194dp) with THE
 *    PROPERTY PIN re-based — window height >= the
 *    180dp poster height (the posters stepped down
 *    with the owner's ruling; the peek the taller
 *    window banks is pinned by the exact account, not
 *    the property). The art pin's meaning is unchanged
 *    (the art stands whole and reaches the lower band;
 *    the sampler and its threshold are untouched —
 *    the art now ends at 526dp of the frame, the same
 *    place it ended in 1.13.2's frame).
 *  - The title line-1 sampler keeps its proven
 *    x-window; its 1.13.2 rationale (dodging the
 *    floating bar's ink) is retired in its comment —
 *    the bar no longer overlaps the title at any x,
 *    and the y-band itself, entirely below 144px, is
 *    the separation in sampler form.
 *  - sweep_*: the travel ranges re-base to the new
 *    window top (346dp = 692px); the CW heading's
 *    fixedness assertion is unchanged in form.
 *  - extremeTitle_*: the comment's arithmetic follows
 *    the trimmed buttons gap (Play at ~356px); the
 *    asserted range is unchanged.
 *  - Pin 1: the MainActivity overlay pin INVERTS (the
 *    overlay expression must be absent; the plain
 *    reservation present), the TV card size moves to
 *    120x180, and two pins are added — the TopBar's
 *    liquid-glass sheen and the veil's text-column
 *    floor (BackdropVeil + FullBleedBackdrop).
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
     * Scaffold + real TopBar + content Box) around the
     * REAL HomeScreen, fed through the AniList seam.
     * 1.13.3: the content Box applies the Scaffold's top
     * padding unconditionally, exactly as production —
     * the 1.13.2 overlay (top inset 0 on TV Home) is
     * reverted, so the content box starts below the
     * TopBar's 72dp band (y 144px on this frame) and the
     * stage stands inside it.
     */
    @androidx.compose.runtime.Composable
    private fun ProductionHomeReal(fullRows: Boolean, trending: List<Media> = trendingFixture) {
        Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
            FullBleedBackdrop(media = HomeBackdropState.media)
            Scaffold(
                containerColor = Color.Transparent,
                topBar = { TopBar(currentRoute = "home", onNavigate = {}) }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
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

    // The fixed stage's zones (xhdpi: 1dp = 2px; since
    // 1.13.3 the content box starts BELOW the TopBar's
    // band — the bar keeps its own [0, 144]px and the
    // content box is screen [144, 1080]px). Title zone =
    // content 0..112dp = screen [144, 368]px, its two
    // 56dp line bands at [144, 256] and [256, 368];
    // sampled inside the bands, clear of their edges.
    // THE SEPARATION, in sampler form: both line bands
    // lie ENTIRELY below the bar's band — line 1's ink
    // at y 160..240 cannot be nav ink (the bar ends at
    // 144) and cannot be anything but the title's first
    // line standing whole in its own territory (the
    // 1.13.2 collision — the Home pill standing on the
    // title's first line — is unrepresentable here).
    // The x-window [480, 1280] is the 1.13.2-proven one,
    // kept: every fixture title's first line spans from
    // x=96px well past 480px, over backdrop art whose
    // bands are not white. (In 1.13.2 the window's
    // rationale was dodging the floating bar's white
    // ink; that rationale is retired — the window now
    // simply reads where line 1 provably stands.) Line 2
    // keeps the full x-range, as before.
    private fun titleLine1Ink(bmp: Bitmap): Int = inkRows(bmp, 160, 240, x0 = 480, x1 = 1280)
    private fun titleLine2Ink(bmp: Bitmap): Int = inkRows(bmp, 272, 352)
    private fun titleInk(bmp: Bitmap): Int = titleLine1Ink(bmp) + titleLine2Ink(bmp)

    /** Play-pill ink (the white filled pill) in the action
     *  row's zone: screen 250..306dp -> [500, 612]px;
     *  Play stands after Prev, at roughly x [336, 582]px. */
    private fun buttonsInk(bmp: Bitmap): Int = inkRows(bmp, 520, 590, x0 = 340, x1 = 580)

    /** The first row's heading ink — since 1.13.1 it stands
     *  in the STAGE's fixed bottom edge: screen
     *  308..340dp -> [616, 680]px, above the window's top
     *  edge (692px). */
    private fun headingInk(bmp: Bitmap): Int = inkRows(bmp, 624, 672, x0 = 96, x1 = 700)

    /** Poster-art rows in the window's lower band: the
     *  fixture's cover colour (215,175,35), allowed to be
     *  darkened by the window's bottom fade (its last 24dp
     *  = screen [1032, 1080]px). The window spans screen
     *  [692, 1080]px; the band sampled here is its last
     *  ~40dp. The banner art's bands (red/green/blue) are
     *  excluded by the matcher, so only card art counts.
     *  Since 1.13.3 the first row's art stands WHOLE in
     *  the window (180dp from its top at 692px, ending at
     *  1052px) — the art must REACH this band: it is whole
     *  and unfaded until the fade's own band, never cut
     *  mid-poster by the window's edge as in 1.13.0/1.13.1. */
    private fun windowArtRows(bmp: Bitmap): Int {
        var rows = 0
        for (y in 1000..1060 step 4) {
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

    private fun assertStagePresent(bmp: Bitmap, where: String) {
        val title = titleInk(bmp)
        val buttons = buttonsInk(bmp)
        println("STAGE $where titleInk=$title buttonsInk=$buttons")
        assertTrue(
            "$where: the fixed stage must be FULLY present — hero title ink in its zone = $title, Play-pill ink = $buttons",
            title >= 4 && buttons > 0
        )
    }

    private var cachedWindowColumnId: Int? = null

    /** The rows window's column node id, identified
     *  structurally: the OUTERMOST scrollable ancestor of
     *  the first Continue Watching poster (its cover image
     *  carries the show's title as its content description;
     *  the inner scrollable ancestor is the row's own
     *  LazyRow, the outer one is the window). Since 1.13.1
     *  the CW heading — this derivation's 1.13.0 anchor —
     *  stands in the stage, not in the window, so the
     *  poster anchors it instead. The id is CACHED after
     *  the first derivation (at rest): the column node
     *  itself is never disposed, while the poster it was
     *  derived from scrolls out of composition during the
     *  sweep. */
    private fun rowsWindowColumnId(): Int? {
        cachedWindowColumnId?.let { return it }
        val poster = composeRule
            .onAllNodesWithContentDescription(
                "Reincarnated as a Sword Another Wish to Live a Carefree Life"
            )
            .fetchSemanticsNodes().firstOrNull() ?: return null
        var node = poster.parent
        var outermost: Int? = null
        while (node != null) {
            if (runCatching { node.config[SemanticsActions.ScrollBy] }.isSuccess) {
                outermost = node.id
            }
            node = node.parent
        }
        cachedWindowColumnId = outermost
        return outermost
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

    /** The rows window column's bounds in root (px), via
     *  the cached structural derivation. */
    private fun windowColumnBounds(): androidx.compose.ui.geometry.Rect? {
        val columnId = rowsWindowColumnId() ?: return null
        val matcher = androidx.compose.ui.test.SemanticsMatcher("rows window column") { it.id == columnId }
        return composeRule.onNode(matcher).fetchSemanticsNode().boundsInRoot
    }

    @Test
    fun productionRest_fixedStage_titleWhole_firstRowHeadingInStage_stageDoesNotMove() {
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
        // THE SEPARATION PIN (1.13.3 — the build's headline
        // property, the owner's ruling in assertion form):
        // the hero title's semantics node stands ENTIRELY
        // below the TopBar's band. The band is screen
        // [0, 144]px (the bar's own 72dp); the title zone
        // starts at the content box's top, 144px. (1px of
        // tolerance for float dust in the bounds; the ink
        // bands above — line 1 sampled at y 160..240,
        // wholly below the band — carry the strict form.)
        // In 1.13.2 this assertion was unrepresentable: the
        // title's first line stood IN the band, under the
        // bar's pills — the collision in the owner's photo.
        val titleTop = composeRule.onAllNodesWithText("Laid-Off Cheat-Granting", substring = true)
            .fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
        println("STAGE rest title node top=$titleTop (TopBar band ends at 144px)")
        assertTrue(
            "THE SEPARATION PIN (1.13.3): no hero title ink inside the TopBar's band — the title node's top must be at or below the content box top (144px) — top = $titleTop",
            titleTop != null && titleTop >= 143f
        )
        // The first row's heading stands in the STAGE's
        // fixed bottom edge (1.13.1): ink in the stage's
        // heading band, and its semantics node stands ABOVE
        // the rows window's top edge (692px) — it is drawn
        // by the stage layer, not by the window.
        val heading = headingInk(bmp)
        println("STAGE rest headingInk=$heading")
        assertTrue("rest: the first row's heading must stand in the stage's bottom edge — ink rows = $heading", heading >= 1)
        val cwHeadingTop0 = composeRule.onAllNodesWithText("Continue Watching")
            .fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
        println("STAGE rest CW heading top=$cwHeadingTop0 (window top = 692px)")
        assertTrue(
            "rest: the first row's heading node must stand in the stage, above the window's top edge — top = $cwHeadingTop0",
            cwHeadingTop0 != null && cwHeadingTop0 < 692f
        )
        // THE WINDOW ACCOUNT (1.13.3 — the separation,
        // pinned exactly, with THE PROPERTY PIN): the rows
        // window's measured top and height in the
        // production composition. Below the bar's 72dp
        // band, 234dp hero + 40dp heading band puts the
        // window's top at screen 346dp (692px) and leaves
        // it 194dp (388px) of the 468dp content box —
        // every dp accounted, so any future geometry
        // change must re-derive it here deliberately
        // rather than drift into another half-cut row.
        // And the property itself, named separately
        // because it is the one that failed on the box in
        // 1.13.0 and could not be met in 1.13.1: the
        // window's height must fit one FULL poster row —
        // the TV Home posters are 180dp (360px) since the
        // owner's 1.13.3 size ruling; the 14dp of peek
        // the window banks beyond the poster is pinned by
        // the exact account above it, not by this pin.
        val window = windowColumnBounds()
        println("STAGE rest window bounds=$window")
        assertTrue(
            "the rows window must start below the bar at the stage's total height (screen 346dp = 692px) — bounds = $window",
            window != null && kotlin.math.abs(window.top - 692f) <= 3f
        )
        assertTrue(
            "the rows window must be 194dp tall (388px) — the full remainder of the 468dp content box below the stage — bounds = $window",
            window != null && kotlin.math.abs(window.height - 388f) <= 3f
        )
        assertTrue(
            "THE PROPERTY PIN (1.13.3): the rows window must fit one FULL poster row plus its peek — height >= the 180dp poster height (360px) — bounds = $window",
            window != null && window.height >= 360f
        )
        // The first row's poster art stands whole in the
        // window and reaches its lower band (it ends at
        // screen 1052px, inside the window, softened only
        // by the fade's own band) — never cut mid-poster
        // by the window's edge, never held short by an
        // internal gap.
        val art = windowArtRows(bmp)
        println("STAGE rest windowArtRows=$art")
        assertTrue("rest: the first row's poster art must reach the window's lower band — art rows in the lower band = $art", art >= 2)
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
        scrollWindowToIndex(2)
        // The scroll must be REAL for the pins below to mean
        // anything: the Trending heading — an in-window
        // heading — has travelled into the window and stands
        // inside it.
        val trendingTop1 = composeRule.onAllNodesWithText("Trending Now")
            .fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
        println("STAGE pin travel: Trending heading top after scroll = $trendingTop1")
        assertTrue(
            "the rows window must actually scroll for this pin — the Trending heading must stand in the window after scrolling to it, top = $trendingTop1",
            trendingTop1 != null && trendingTop1 >= 684f && trendingTop1 <= 1080f
        )
        // And the stage's own heading must NOT have moved:
        // it belongs to the fixed stage, not to the window
        // it names (1.13.1 — the heading's fixedness is part
        // of the stage pin now).
        val cwHeadingTop1 = composeRule.onAllNodesWithText("Continue Watching")
            .fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
        println("STAGE pin: CW heading top before=$cwHeadingTop0 after rows scroll=$cwHeadingTop1")
        assertTrue(
            "the stage's heading must NOT move when the rows window scrolls (it is part of the fixed stage) — top $cwHeadingTop0 -> $cwHeadingTop1",
            cwHeadingTop0 != null && cwHeadingTop1 != null && kotlin.math.abs(cwHeadingTop1 - cwHeadingTop0) < 2f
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
        // this fixture): 0 = Continue Watching (the rail
        // alone since 1.13.1 — its heading stands in the
        // stage), 1 = spacer, 2 = Trending Now, 3 = trailing
        // spacer.
        val trendingTops = mutableMapOf<Int, Float?>()
        for (index in listOf(1, 2, 3)) {
            scrollWindowToIndex(index)
            assertStagePresent(capture(), "sweep at item $index")
            trendingTops[index] = headingTop("Trending Now")
            println("STAGE sweep item $index: CW top=${headingTop("Continue Watching")} Trending top=${trendingTops[index]}")
        }
        // The CW heading stands in the STAGE (1.13.1): the
        // sweep must NOT move it — its fixedness across the
        // window's whole travel is the stage pin's strongest
        // form.
        val cwEnd = headingTop("Continue Watching")
        assertTrue(
            "sweep: the stage's CW heading must NOT move while the window travels — ($cwRest -> $cwEnd)",
            cwEnd != null && cwRest != null && kotlin.math.abs(cwEnd - cwRest) < 2f
        )
        // The travel proof: scrolled to its own index, the
        // Trending heading stands at the window's top edge
        // (692px — the 1.13.3 window top; 572px in
        // 1.13.2's geometry, 748px in 1.13.1's, where it
        // was measured at 748.0); at the travel end (the
        // trailing spacer) it has been carried UP out of
        // the window — in this geometry the framework
        // disposes its node once it stands far enough
        // above the window (measured null on the first
        // 1.13.1 run), so the end state accepts its
        // departure or a position above the window's top.
        // Either way the window demonstrably travelled its
        // whole range.
        val trendingAtOwnIndex = trendingTops[2]
        assertTrue(
            "sweep: scrolled to its index, the Trending heading must stand at the window's top — top = $trendingAtOwnIndex",
            trendingAtOwnIndex != null && trendingAtOwnIndex >= 688f && trendingAtOwnIndex <= 700f
        )
        val trendingEnd = headingTop("Trending Now")
        assertTrue(
            "sweep: at the travel end the Trending heading must have been carried up out of the window — top = $trendingEnd",
            trendingEnd == null || trendingEnd < 692f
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
        // action row at [356, 468]px (1.13.3's trimmed
        // buttons gap).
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
            "extreme title: Play must stand at the reserved offset (zone 224 + gaps/meta/synopsis 132 = ~356px at topSpacer 0, within a line's tolerance) — top = $playTop",
            playTop > 330f && playTop < 470f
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
        assertTrue("the rows window is offset by the stage total (1.13.1: hero + heading band when the stage carries the heading)", home.contains("val windowTop"))
        assertTrue("the heading band stands in the tree (1.13.1)", home.contains("val HERO_HEADING_BAND"))
        assertTrue("the stage total stands in the tree (1.13.1)", home.contains("val HERO_STAGE_TOTAL"))
        assertTrue("the stage carries the first row's heading in its bottom edge (1.13.1)", home.contains("stageHeading"))
        assertTrue("the window's bottom-edge fade stands in the tree (1.13.1)", home.contains("HERO_WINDOW_FADE"))
        assertTrue("the explicit focus links stand in the tree", home.contains("fun Modifier.focusLink"))
        assertTrue("the opening claim still requests Play's requester", home.contains("playRequester.requestFocus()"))
        assertTrue("Previous button is in the hero row", home.contains("‹  Prev"))
        assertTrue("Next button is in the hero row", home.contains("Next  ›"))
        assertTrue("the 8 s rotation stays deleted", !home.contains("delay(8000)"))
        assertTrue("Home's rows still opt out of PosterCard's explicit bring-into-view (one scroll driver)", home.contains("bringIntoViewOnFocus = false"))
        assertTrue("the title step-down stands in the tree (never-truncate)", home.contains("HERO_TITLE_STEPS"))
        assertTrue("the hero title clips rather than ellipsizing (the step-down is the only shrink path)", home.contains("TextOverflow.Clip"))
        // The separation's pieces (1.13.3): the TV Home
        // posters at the owner's ruled size in HomeScreen,
        // the TopBar overlay REVERTED in MainActivity (the
        // 1.13.2 pin inverts — the overlay expression must
        // be GONE and the plain Scaffold reservation must
        // stand), the bar's liquid-glass finish, and the
        // veil's text-column floor.
        assertTrue("the TV Home posters stand at the owner's ruled 120dp width (1.13.3)", home.contains("val cardW = 120.dp"))
        assertTrue("the TV Home posters stand at the owner's ruled 180dp height (1.13.3)", home.contains("val cardH = 180.dp"))
        val main = sourceOf("src/main/java/com/xanyme/app/MainActivity.kt")
        assertTrue(
            "MainActivity must NOT release the content's top inset on TV Home (the 1.13.2 TopBar overlay is reverted, 1.13.3)",
            !main.contains("top = if (onHomeTv) 0.dp else padding.calculateTopPadding()")
        )
        assertTrue(
            "MainActivity reserves the TopBar's band for the content on every route (the separation, 1.13.3)",
            main.contains("top = padding.calculateTopPadding()")
        )
        assertTrue(
            "the TopBar carries the liquid-glass finish (1.13.3)",
            main.contains("LIQUID-GLASS FINISH")
        )
        assertTrue(
            "the glass pane's sheen stands in the TopBar's gradient (1.13.3)",
            main.contains("sheen * 0.55f")
        )
        val veil = sourceOf("src/main/java/com/xanyme/app/ui/components/BackdropVeil.kt")
        assertTrue(
            "the veil's text-column floor stands in BackdropVeil (1.13.3)",
            veil.contains("fun columnFloorLayerFor") && veil.contains("COLUMN_FLOOR")
        )
        assertTrue(
            "the text-column floor is applied behind the hero column in FullBleedBackdrop (1.13.3)",
            home.contains("columnFloorLayerFor")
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
