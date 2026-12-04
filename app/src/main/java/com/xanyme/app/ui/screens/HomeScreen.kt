package com.xanyme.app.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.LibraryStore
import com.xanyme.app.data.Media
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.ui.components.ErrorView
import com.xanyme.app.ui.components.LoadingRow
import com.xanyme.app.ui.components.PosterActionsDialog
import com.xanyme.app.ui.components.PosterCard
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvRestoreFocus
import com.xanyme.app.ui.theme.BackgroundDark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** 1.13.0 — THE FIXED STAGE (the owner's composite ruling,
 *  2026-12-04: the outside redesign pack's STRUCTURE at the
 *  app's SIZES, under the app's backdrop rules — see
 *  HERO-REDESIGN-SIFT-2026-12-04 and
 *  TITLE-RESEARCH-ROUND4-2026-12-04).
 *
 *  Four builds (1.12.1–1.12.4) failed to move the hero
 *  title's missing first line, and round 4's research —
 *  which decompiled the shipped Compose 1.7.6 — cleared the
 *  string, the layout and the recorded draw, leaving the
 *  one surface no earlier round had named: the lazy ITEM's
 *  own framework GraphicsLayer, whose first hardware
 *  presentation on the box is damaged when the title swaps
 *  on-screen during the backdrop's animation (Next/Prev,
 *  cold start), and healed when the swap happens
 *  off-screen (row focus). This build removes that surface
 *  from the hero entirely, by construction:
 *
 *  - TV Home is a root Box: the backdrop (at the app root,
 *    as shipped since 1.2.0 — the only animated layer), the
 *    FIXED hero stage (a plain sibling layer, composed
 *    directly against the current show, Details-style), and
 *    the rows in their own LazyColumn beneath the stage,
 *    scrolling inside that window only.
 *  - The hero is NOT a lazy item any more. Its seat, its
 *    top spacer, the sticky-title draw pass and the
 *    per-item dissolve machinery are DELETED.
 *  - NOTHING in the hero text animates: the title, meta and
 *    synopsis cut instantly on a show change (the 1.12.4
 *    meta/synopsis Crossfade is gone with the old
 *    composition). Only the backdrop crossfades.
 *  - The stage is laid out from RESERVED MAXIMUMS: every
 *    block stands at a fixed offset in a fixed-height box,
 *    so a one-line title, a two-line title, an absent
 *    synopsis — none of them move anything below them.
 *
 *  The geometry (the pack's absolute-position discipline,
 *  re-derived for the app's sizes; the settled account is
 *  1.13.3's, below):
 *
 *  1.13.0 — the stage as first built, in the 960x468dp TV
 *  content box under the 72dp TopBar:
 *    top inset 8 + title zone 112 + gap 10 + meta 20 +
 *    gap 10 + synopsis 44 + gap 20 + buttons 56 = 280dp
 *  of stage; the rows window took the remaining 188dp.
 *
 *  1.13.1 — THE GEOMETRY CORRECTION (the owner's box
 *  verdict on 1.13.0: "bottom posters are half cut"). The
 *  188dp window was shorter than one 270dp poster, so the
 *  first row's art was clipped mid-poster at rest. The
 *  stage was compressed by 34dp (inset deleted, gaps
 *  tightened, synopsis reserve 40dp) and the FIRST row's
 *  heading moved into the stage's fixed bottom edge:
 *    246 hero + 56 heading band + 166 window = 468.
 *  1.13.1 stated its own limit plainly: a 270dp window
 *  under those keeps, inside the 468dp box the TopBar
 *  reservation left, was arithmetically impossible — one
 *  of the keeps had to be released, and that call was the
 *  owner's.
 *
 *  1.13.2 — THE SETTLEMENT (the owner's Option A,
 *  2026-12-04): the TopBar reservation itself is
 *  released. On TV Home the content composes full-bleed
 *  under the TopBar (MainActivity takes no top inset on
 *  that route; the bar floats over the backdrop art, its
 *  legibility carried by its own veil-following scrim),
 *  so the stage + window system gets the FULL 540dp
 *  canvas. Everything is kept — the title zone whole, the
 *  synopsis, the buttons, the heading in the stage — the
 *  gaps/padding trim by 16dp, and the TV Home posters
 *  step down a touch (180x270 -> 160x240, aspect kept).
 *  The settled account, every dp:
 *    hero:    inset 0 + title zone 112 + gap 2 + meta 20
 *             + gap 2 + synopsis 40 + buttons gap 6
 *             + buttons 56 = 238
 *    heading band: gap 4 + the 26sp line's 32 allowance
 *             + bottom pad 12 = 48
 *    stage total: 238 + 48 = 286
 *    window:  540 - 286 = 254 = one FULL 240dp poster
 *             row at rest + a 14dp peek of the cards'
 *             title line under the window's 24dp bottom
 *             fade, so the continuation reads as depth.
 *  The fade stands only while the window can scroll
 *  forward; at the list's end it lifts, so the last row
 *  stands clean.
 *
 *  1.13.3 — THE SEPARATION (the owner's ruling on
 *  1.13.2's box photo, 2026-12-04: "Nav bar and below
 *  are different — it's easy to separate them"): the
 *  overlay is REVERTED. The TopBar keeps its own 72dp
 *  band (MainActivity applies the Scaffold's top padding
 *  again — the reservation is exactly the bar's own
 *  height, no more), the stage lives entirely below it,
 *  and no hero ink can ever enter the bar's band — the
 *  collision in the photo (the Home pill standing on the
 *  title's first line, the nav labels ghosting through
 *  it) is unrepresentable. The owner took this road
 *  knowing its price, and two of his same-day rulings
 *  pay it: the synopsis stays, and the TV Home posters
 *  step down to 120x180 (the phone rows' proven size —
 *  at 160x240, his word was "very big posters, not good
 *  seeing on tv"). The gaps trim by 12dp more (buttons'
 *  top gap 6 -> 2, heading top gap 4 -> 2, heading
 *  bottom pad 12 -> 6 — the title zone, synopsis and
 *  buttons are NOT trimmed). The settled account, every
 *  dp, in the 468dp content box below the bar:
 *    hero:    inset 0 + title zone 112 + gap 2 + meta 20
 *             + gap 2 + synopsis 40 + buttons gap 2
 *             + buttons 56 = 234
 *    heading band: gap 2 + the 26sp line's 32 allowance
 *             + bottom pad 6 = 40
 *    stage total: 234 + 40 = 274
 *    window:  468 - 274 = 194 = one FULL 180dp poster
 *             row at rest + a 14dp peek of the cards'
 *             title line under the window's 24dp bottom
 *             fade (the same peek the 1.13.2 settlement
 *             shipped, now banked instead of spent: the
 *             window is taller than the poster needs, and
 *             the posters do NOT grow back into it).
 *  ~6 posters stand across a row at 120dp wide.
 *  The title zone is two lines at the shipped 48sp with an
 *  explicit 56sp line height (the phone hero's proven
 *  shape — research candidate 3's ingredient, now closed
 *  by construction); a title that still cannot fit two
 *  lines steps DOWN through [HERO_TITLE_STEPS] via
 *  onTextLayout — shrink before ever truncating, and the
 *  hero title NEVER ellipsizes. */
private val HERO_STAGE_TOP_INSET = 0.dp
private val HERO_TITLE_ZONE_HEIGHT = 112.dp
private val HERO_META_HEIGHT = 20.dp
private val HERO_SYNOPSIS_HEIGHT = 40.dp
private val HERO_STAGE_GAP = 2.dp
private val HERO_BUTTONS_TOP_GAP = 2.dp
private val HERO_BUTTONS_HEIGHT = 56.dp
private val HERO_STAGE_HEIGHT = HERO_STAGE_TOP_INSET + HERO_TITLE_ZONE_HEIGHT +
    HERO_STAGE_GAP + HERO_META_HEIGHT + HERO_STAGE_GAP + HERO_SYNOPSIS_HEIGHT +
    HERO_BUTTONS_TOP_GAP + HERO_BUTTONS_HEIGHT

/** The first row's heading band (1.13.1; trimmed in
 *  1.13.2's settlement and again in 1.13.3's separation):
 *  the heading stands in the stage's fixed bottom edge,
 *  drawn by the stage layer in the shipped section-title
 *  style — a 2dp gap under the action row, the 26sp
 *  line's 32dp allowance, and a 6dp bottom pad (the
 *  in-window headings carry 16dp; the difference is the
 *  separation's trim, stated here so the seam is a
 *  decision, not a drift). The band is part of the
 *  stage's total height: the rows window begins below it
 *  and its first item is the poster rail itself. */
private val HERO_HEADING_TOP_GAP = 2.dp
private val HERO_HEADING_HEIGHT = 32.dp
private val HERO_HEADING_BOTTOM_PAD = 6.dp
private val HERO_HEADING_BAND = HERO_HEADING_TOP_GAP + HERO_HEADING_HEIGHT +
    HERO_HEADING_BOTTOM_PAD

/** The stage's total height when its heading stands
 *  (1.13.1): hero + heading band. The rows window's top
 *  offset is this when the stage carries the heading,
 *  HERO_STAGE_HEIGHT when it does not (a banner or the
 *  update notice stands in the window instead, and the
 *  first row keeps its in-window heading below them). */
private val HERO_STAGE_TOTAL = HERO_STAGE_HEIGHT + HERO_HEADING_BAND

/** The rows window's bottom-edge fade (1.13.1): poster
 *  art dissolving into the page background over the
 *  window's last 24dp, so the continuation below the
 *  edge reads as intentional depth. Rows area only —
 *  nothing is ever laid over the stage. */
private val HERO_WINDOW_FADE = 24.dp

/** The hero title's size steps (sp), largest first: 48sp is
 *  the shipped size; the step-down is the never-truncate
 *  safety valve for titles that cannot fit two lines at the
 *  current step. Line height scales with the step
 *  (56sp at 48sp — the natural line height 1.12.2's seat
 *  arithmetic already assumed). */
private val HERO_TITLE_STEPS = listOf(48f, 44f, 40f, 36f, 32f, 28f, 24f, 20f)
private const val HERO_TITLE_LINE_RATIO = 56f / 48f

/** The hero text column's width fraction (shipped: the
 *  62% readability width, with the side inset inside it). */
private const val HERO_TEXT_WIDTH_FRACTION = 0.62f

/** The defensive focus link (1.13.0): an explicit D-pad
 *  target for one direction, applied only when the target
 *  exists. The stage and the rows window are separate
 *  subtrees of one Box; these links make the crossings
 *  between them explicit instead of leaving them to
 *  traversal-order luck (the 1.9.0 lesson — see the wiring
 *  account in HomeScreen). */
private fun Modifier.focusLink(
    upTarget: FocusRequester? = null,
    downTarget: FocusRequester? = null
): Modifier =
    if (upTarget == null && downTarget == null) {
        this
    } else {
        this.focusProperties {
            if (upTarget != null) up = upTarget
            if (downTarget != null) down = downTarget
        }
    }

@Composable
fun HomeScreen(
    isTv: Boolean,
    db: AppDatabase,
    onOpenDetails: (Int) -> Unit,
    onPlay: (Int, Int) -> Unit,
    onBrowseGenre: (String?) -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    // 1.8.0 AniList seam (the hero gate's cost, HERO-TITLE-
    // RESEARCH §5.3.1): the list loads are injectable so the
    // REAL HomeScreen composable can be composed in a gate with
    // fixture data (HeroStageContractTest). The defaults are
    // exactly the production calls, in the production shapes —
    // MainActivity passes none of these and production
    // behaviour is unchanged in effect.
    loadTrending: suspend () -> List<Media> = { AniListApi.trending(1, 12) },
    loadTopAiring: suspend () -> List<Media> = { AniListApi.topAiring(1, 12) },
    loadPopularSeason: suspend () -> List<Media> = { AniListApi.popularThisSeason(1, 12) },
    loadTopRated: suspend () -> List<Media> = { AniListApi.topRated(1, 12) },
    loadMediaById: suspend (Int) -> Media? = { id -> AniListApi.mediaById(id) }
) {
    // TV-class hardening: MainActivity decides isTv from the UI mode
    // alone, and some TV boxes (the Jio box is the primary target)
    // report a non-television UI mode. The Leanback system feature is
    // the second signal — if either says TV, the boxed phone hero
    // branch below is unreachable and Full Bleed is used.
    val context = LocalContext.current
    val tv = isTv || remember {
        context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
    }
    var featured by remember { mutableStateOf<Media?>(null) }
    var trending by remember { mutableStateOf<List<Media>>(emptyList()) }
    var topAiring by remember { mutableStateOf<List<Media>>(emptyList()) }
    var popularSeason by remember { mutableStateOf<List<Media>>(emptyList()) }
    var topRated by remember { mutableStateOf<List<Media>>(emptyList()) }
    var continueItems by remember { mutableStateOf<List<Pair<Media, WatchProgress>>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    // Bumped by the error retry so the load effect actually reloads.
    var reloadKey by remember { mutableStateOf(0) }
    // The hero's show — ONE state drives both the hero block and the
    // full-bleed backdrop (1.1.5). Up to 1.1.4 the backdrop followed
    // focus through a two-step chain (focusedMedia -> 150 ms debounce
    // -> backdropMedia) feeding a derived hero value that ALSO had a
    // second source (the rotating heroIndex), and on the owner's box
    // the backdrop stayed on the first title while navigating. The
    // chain is now a single hop with no intermediate state and no
    // debounce: a poster's focus callback writes heroMedia directly,
    // and the backdrop's Crossfade (400 ms) is the only smoothing.
    // Auto-advance (1.1.1) writes the same state: the featured title
    // rotates every ~8 s until the viewer's first D-pad move anywhere
    // on Home (userMoved, set by the root key handler), which stops
    // rotation permanently for this visit — after that, focus rules.
    var heroMedia by remember { mutableStateOf<Media?>(null) }
    // 1.9.0 (Part B): the ~8 s auto-rotation through Trending is
    // REMOVED, whole — no rotation effect, no rotation dots. The
    // hero changes only when the viewer acts: focus-follow from
    // the rows (as shipped), or the hero's own Previous / Next
    // buttons, which walk the Trending list with WRAP-AROUND
    // (Next on the last title goes to the first, Previous on the
    // first goes to the last — the buttons never disable).
    // Long-press / Menu-key poster actions target.
    var actionMedia by remember { mutableStateOf<Media?>(null) }
    // Whether the long-pressed poster came from the Continue
    // Watching row — only those cards offer "Remove from
    // Continue Watching" in the menu (1.3.0).
    var actionFromCw by remember { mutableStateOf(false) }
    // New-version notice (1.3.0): the once-a-day GitHub releases
    // check; a newer tag shows one dismissible line on Home.
    // Information only — no install action (the box grants no
    // installer). A failed check is silent by design.
    val noticeContext = LocalContext.current
    var updateAvailable by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        updateAvailable = withContext(Dispatchers.IO) {
            com.xanyme.app.data.UpdateNotice.check(noticeContext)
        }
    }
    var actionInList by remember { mutableStateOf(false) }
    LaunchedEffect(actionMedia) {
        actionInList = actionMedia?.let { db.library().get(it.id) != null } ?: false
    }

    LaunchedEffect(reloadKey) {
        loading = true; error = false
        try {
            coroutineScope {
                val t = async { loadTrending() }
                val a = async { loadTopAiring() }
                val s = async { loadPopularSeason() }
                val r = async { loadTopRated() }
                trending = t.await()
                topAiring = a.await()
                popularSeason = s.await()
                topRated = r.await()
            }
            featured = trending.firstOrNull()
            if (heroMedia == null) heroMedia = featured
            error = trending.isEmpty() && topAiring.isEmpty() && popularSeason.isEmpty() && topRated.isEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Honest failure: the ErrorView below offers a working retry.
            error = true
        } finally {
            loading = false
        }
    }

    // Continue Watching: newest progress first, one card per show.
    // Ids whose media lookup fails are skipped, never fatal.
    LaunchedEffect(reloadKey) {
        val recent = try {
            db.progress().recent()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        val picks = recent.distinctBy { it.mediaId }.take(10)
        val loaded = mutableListOf<Pair<Media, WatchProgress>>()
        for (p in picks) {
            val m = try {
                loadMediaById(p.mediaId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (m != null) loaded += m to p
        }
        continueItems = loaded
    }

    // The TV Home poster size (1.13.3, the owner's word on
    // 1.13.2's box photo — "very big posters, not good
    // seeing on tv"): 120x180, the phone rows' proven size
    // and the shipped 2:3 aspect — ~6 across a row, and one
    // full row stands in the rows window at rest with the
    // peek banked under it (see the geometry account at
    // HERO_STAGE_HEIGHT; 160x240 was 1.13.2's settlement,
    // superseded before it ever read well on the box).
    // The phone cards are untouched, as are every other
    // screen's sizes.
    val cardW = 120.dp
    val cardH = 180.dp
    val sidePad = com.xanyme.app.ui.components.SafeMargins.margin(
        androidx.compose.ui.platform.LocalContext.current, tv
    )
    // All-sources-down state (1.2.0, R4): at least one source is
    // loaded and EVERY loaded source's last check failed.
    val healthStatuses by com.xanyme.app.data.SourceHealth.statuses
        .collectAsState()
    val allSourcesDown = run {
        val loaded = com.xanyme.app.data.LoadedExtensions.all()
        loaded.isNotEmpty() && loaded.all {
            healthStatuses[it.id] is com.xanyme.app.data.SourceStatus.Failed
        }
    }
    // The some-sources-down line is GONE from Home (owner
    // ruling, 2026-12-02: "We don't need sources check out in
    // home"). Home no longer reads SourceTestStore at all: the
    // partial-failure state that fed the line (testResults /
    // someSourcesDown, 1.3.0 C4) is removed with the line itself.
    // The health data is untouched — Sources and Diagnostics keep
    // their own surfaces over SourceTestStore / SourceHealth —
    // and the all-sources-down banner above (a different state:
    // EVERY source down, from SourceHealth) stays, as does
    // [partialFailureCount], which other callers still use.

    if (loading) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = sidePad)
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(if (tv) 460.dp else 340.dp).clip(RoundedCornerShape(12.dp)).background(com.xanyme.app.ui.theme.SurfaceFill))
            Spacer(modifier = Modifier.height(32.dp))
            LoadingRow(cardW, cardH)
        }
        return
    }
    if (error) {
        ErrorView("Couldn't load anime. Check your connection.") { reloadKey++ }
        return
    }

    // The hero's show (hero block + backdrop): the single heroMedia
    // state — the focused poster's show once the viewer navigates,
    // the rotating featured title before that, the featured (first
    // trending) show as the floor.
    // The hero's floor (1.13.0): the featured (first
    // trending) show as shipped — and if Trending itself came
    // back empty, the first show of the next fullest list, so
    // the fixed stage has a show whenever Home has any
    // content at all. (All four empty is the error state
    // above, which returns before this point.)
    val hero = heroMedia ?: featured
        ?: topAiring.firstOrNull()
        ?: popularSeason.firstOrNull()
        ?: topRated.firstOrNull()

    // Publish the hero to the app-root backdrop layer (1.2.0,
    // hygiene item 9): MainActivity composes FullBleedBackdrop at
    // the screen's ROOT — behind the top nav and every content
    // row, sized by the screen itself. Pre-1.2.0 the backdrop
    // lived in this screen's content box, bounded by the
    // Scaffold's content padding, so the art never reached behind
    // the nav or the screen edges, and the compounded scrims
    // (full-height left 0.85 × bottom 0.5) left the lower-left at
    // ~7% art visibility — the owner's "No bleed full" photo.
    LaunchedEffect(hero?.id, hero?.bannerImage, hero?.coverUrl()) {
        if (tv) com.xanyme.app.ui.components.HomeBackdropState.media = hero
    }

    // My List state for the hero's show, re-checked whenever it changes.
    val scope = rememberCoroutineScope()
    var heroInList by remember { mutableStateOf(false) }
    LaunchedEffect(hero?.id) {
        heroInList = hero?.let { db.library().get(it.id) != null } ?: false
    }

    // Title history, condensed (the full record lives in
    // HERO-TITLE-RESEARCH-2026-12-02 and STAGE-NAV-DIAGNOSIS-2):
    // 1.2.1-1.7.0 made the hero title's visibility a function of
    // the scroll offset (sibling overlays, alpha ramps, a
    // draw-pass dissolve + sticky hand-over) and the box
    // convicted every variant - sliced, banded, doubled, melted,
    // absent. 1.8.0/1.9.0 answered with a FIXED STAGE over the
    // backdrop plus a hand-built focus crossing at its edge
    // (search in 1.8.0, explicit requesters in 1.9.0); the box
    // convicted both crossings - focus kept landing on the
    // TopBar's Library pill, and the diagnosis (round 2) found
    // why: the crossing press evicted its own focus before
    // creating the new one, the hero buttons lived inside a
    // Crossfade keyed on the show (every Next/Prev press
    // disposed the focused node), and success was judged by
    // request exception, never by outcome. Once focus was
    // ownerless, every guard was false and the next press was a
    // from-nowhere search whose default landing is the
    // screen-centre pill: Library.
    //
    // 1.11.0 - THE BOUNDARY IS DELETED (diagnosis round 2,
    // recommendation (i), the references' shape: Crunchyroll
    // and Zangetsu both keep ONE focus world per screen). The
    // hero is item 0 of the SAME LazyColumn as the rows. There
    // is no stage, no seat, no canFocus machine, no root key
    // handler, no crossing requesters: Down from Play and Up
    // from the first row are ordinary intra-list travel - the
    // only focus machinery in this app with a box-proven record
    // (Details, Library, Browse, Search travel this way daily).
    // The title stays IN-FLOW, opaque and whole inside
    // FullBleedHero; the draw-pass sticky below names the show
    // once the hero item has scrolled out of the top band, and
    // the draw-pass dissolve still melts content crossing that
    // band into the art. The hero block is HERO_STAGE_SEAT tall
    // so the first row's heading peeks at rest (Crunchyroll A10
    // shape - a layout constraint, not a machine). The opening
    // Play claim is unchanged in shape (once per visit, never
    // on a Details return, confirmed by the hero item's own
    // focus hook, failures written to Diagnostics in plain
    // words). Travel itself is provable only on the box - the
    // harness cannot deliver focus into lazy rows (recorded
    // since 1.3.0) - so the gates pin the failure class's
    // UNREPRESENTABILITY (HeroStageContractTest) and the
    // owner's remote is the landing's verdict.
    //
    // 1.12.2 ADDENDUM - the DRAW containment is repaired; the
    // focus shape above is untouched word for word. The hero
    // item no longer draws inside a column-wide offscreen
    // dissolve layer (that layer is deleted; the dissolve is
    // per-item on the rows only - see rowTopDissolve), and
    // its seat is the stage's 448dp again (see
    // HERO_STAGE_SEAT): the stage-era conditions under which
    // the identical title Text stood whole. The heading peek
    // named above belonged to the 406 seat and is gone with
    // it - the hero fills the viewport at rest.
    //
    // 1.12.3 ADDENDUM - the 448 seat did NOT restore the
    // title on the box (the owner's 1.12.2 Witch photo is
    // 1.12.1's frame again), so the seat is deleted outright:
    // the hero item sizes to its content and the heading
    // peek returns by arithmetic (content ≈411 + 32 + ≈28 ≈
    // 471 ≈ the 468dp viewport). The "HERO_STAGE_SEAT tall"
    // sentence in the 1.11.0 note above is history, not the
    // current shape.
    //
    // 1.12.4 + RESEARCH ROUND 4 - the title left the
    // Crossfade and the box verdict did not move. Round 4
    // then read the shipped framework itself (Compose
    // 1.7.6, decompiled) and cleared the string, the layout
    // and the recorded draw; the one surface left standing
    // was the lazy item's own framework GraphicsLayer, first
    // presented damaged on the box's hardware pipeline when
    // the title swaps on-screen under the backdrop's
    // animation — and healed when the swap happens
    // off-screen, which is the row-focus path's whole story.
    //
    // 1.13.0 - THE FIXED STAGE (the owner's composite
    // ruling: the outside redesign pack's structure at the
    // app's sizes — see the geometry note at
    // HERO_STAGE_HEIGHT). The boundary the 1.11.0 note above
    // deleted is back, in the pack's shape — and the focus
    // vacuum that killed the 1.8.0/1.9.0 stage is answered
    // by construction, not by a machine: the crossings are
    // explicit focus LINKS between always-composed nodes
    // (see the wiring account at the requesters below), no
    // component requests focus for a crossing, and the five
    // hero stops remain a stable subtree no show change can
    // dispose. The hero is NOT a list item: the seat, the
    // spacer, the sticky draw pass and the dissolve are all
    // deleted, and the rows scroll in their own window below
    // the stage. The sentences above that describe the
    // in-column hero, its seat, the sticky and the dissolve
    // are history.
    // The phone column's scroll state (the phone Home is one
    // LazyColumn, as shipped — 1.13.0 changes the TV face
    // only).
    val listState = rememberLazyListState()
    // The TV rows window's scroll state (1.13.1): the
    // window's bottom-edge fade reads its canScrollForward
    // — the fade stands only while more rows wait below.
    // (In 1.13.0 the window needed no state: the dissolve
    // and sticky readers that once consumed one were
    // deleted with the in-column hero.)
    val tvWindowState = rememberLazyListState()
    // Play's FocusRequester (kept from 1.9.0): held here so the
    // opening claim is issued against a requester attached to a
    // stable node — Play lives in the fixed stage now (see
    // FullBleedHero), a stable subtree that no show change can
    // dispose, so the requester never detaches.
    val playRequester = remember { FocusRequester() }
    // The opening Play claim (1.11.0 shape): claim-until-
    // confirmed, armed once per visit (never on a Details
    // return — TvFocusMemory carries that), stood down by the
    // stage's own focus hook when focus arrives inside it. The
    // effect is ALSO keyed on the hero's presence: at screen
    // entry the hero has not loaded, Play is not composed, and
    // a claim that burns its 90 frames before the hero lands
    // would leave Home focusless on a slow connection — the
    // keying re-runs the claim the moment the hero appears,
    // while the stand-down means a hero CHANGE under a focused
    // user can never re-fire it.
    var playClaimArmed by remember {
        mutableStateOf(TvFocusMemory.lastDetailsId == null)
    }
    LaunchedEffect(playClaimArmed, hero != null) {
        if (tv && playClaimArmed) {
            var delivered = false
            var attempts = 0
            while (!delivered && attempts < 90) {
                delivered = try {
                    playRequester.requestFocus()
                    true
                } catch (e: Exception) {
                    attempts++
                    withFrameNanos { }
                    false
                }
            }
            if (!delivered) {
                com.xanyme.app.data.Diagnostics.record(
                    db, "Home hero", "home", "Focus claim",
                    "Play could not take focus when the hero appeared.",
                    "The Play button's focus requester was still not attached after 90 frames."
                )
            }
        }
    }
    // 1.13.0 — THE STAGE <-> WINDOW FOCUS WIRING (the build's
    // named risk; the full account):
    //
    // The 1.9.0 stage died of a focus vacuum: its crossing
    // press evicted its own focus before the new focus
    // existed, and ownerless focus fell to the TopBar's
    // Library pill. The 1.11.0 answer deleted the boundary
    // (one list). The fixed stage brings a boundary back —
    // stage above, rows window below — so this build wires
    // every crossing EXPLICITLY, with requesters attached to
    // nodes that are always composed while their state holds:
    //
    //  - DOWN from any hero button lands on the rows
    //    window's FIRST focusable, in the window's own
    //    order: the all-sources-down banner's Diagnostics
    //    button if it is composed, else the update notice's
    //    Dismiss if it is composed, else the first poster
    //    row's entry card (heroDownTarget, handed to
    //    FullBleedHero as its buttons' down link).
    //  - The first poster row REMEMBERS its entry card:
    //    the row reports the requester of the card that
    //    last held focus (its first card before any focus)
    //    through onFirstRowEntry, so Down re-enters the row
    //    where the viewer left it — the redesign pack's
    //    prototype semantics.
    //  - UP from the first poster row's cards walks the
    //    same chain back (notice, then banner, then Play);
    //    the banner's and notice's own buttons carry the
    //    matching up/down links, so no press in the chain
    //    is ever left to traversal luck.
    //  - Every link is applied ONLY while its target is
    //    composed (focusLink with a null target is a no-op),
    //    so a link can never point at a detached requester.
    //  - Nothing here ever REQUESTS focus for a crossing:
    //    the links steer the focus system's own search,
    //    they do not move focus themselves. The one request
    //    on Home remains the opening Play claim above.
    //  - Next/Prev cannot strand focus: the five stops are
    //    a stable subtree outside any content keyed on the
    //    show (the 1.11.0 property, kept) — a show change
    //    recomposes text and art around nodes that never
    //    die, so focus stays on the pressed button.
    val bannerRequester = remember { FocusRequester() }
    val noticeRequester = remember { FocusRequester() }
    var firstRowEntryRequester by remember {
        mutableStateOf<FocusRequester?>(null)
    }
    val firstRowKey = when {
        continueItems.isNotEmpty() -> "cw"
        trending.isNotEmpty() -> "trending"
        topAiring.isNotEmpty() -> "airing"
        popularSeason.isNotEmpty() -> "season"
        topRated.isNotEmpty() -> "rated"
        else -> null
    }
    val heroDownTarget = when {
        allSourcesDown -> bannerRequester
        updateAvailable != null -> noticeRequester
        else -> firstRowEntryRequester
    }
    val firstRowUpTarget = when {
        updateAvailable != null -> noticeRequester
        allSourcesDown -> bannerRequester
        else -> playRequester
    }
    val bannerDownTarget = when {
        updateAvailable != null -> noticeRequester
        else -> firstRowEntryRequester
    }
    val noticeUpTarget = if (allSourcesDown) bannerRequester else playRequester

    Box(modifier = Modifier.fillMaxSize()) {
        // No backdrop here since 1.2.0 — it lives at the app root
        // (MainActivity) so it can fill the whole screen; this
        // screen only publishes the hero (above) and lays its
        // content over the root layer.
        // NO root key handler (1.11.0, kept): the 1.8.0/1.9.0
        // handler that intercepted Up/Down at the stage boundary
        // stays deleted. Every crossing on the TV face is steered
        // by the explicit focus links (see the wiring account
        // above), never by a key machine.
        if (tv) {
            // 1.13.0 — THE FIXED STAGE. The rows live in their
            // own LazyColumn, windowed BELOW the stage by the
            // top padding: the list's viewport IS the window,
            // and it scrolls inside itself only — no item of
            // it can ever enter the stage's region, and the
            // hero is not one of its items.
            // 1.13.1 — the stage carries the FIRST row's
            // heading in its fixed bottom edge (see the
            // geometry note at HERO_HEADING_BAND): the stage
            // layer below draws it, the window's first item
            // is the poster rail itself, and the window's top
            // offset grows by the band. The heading moves
            // ONLY when nothing else stands at the window's
            // head: while the all-sources-down banner or the
            // update notice stands, the first row keeps its
            // in-window heading below them, exactly as
            // shipped — the stage never duplicates a heading
            // the window is also drawing.
            val stageHeading = if (
                hero != null && !allSourcesDown && updateAvailable == null
            ) {
                when (firstRowKey) {
                    "cw" -> "Continue Watching"
                    "trending" -> "Trending Now"
                    "airing" -> "Top Airing"
                    "season" -> "Popular This Season"
                    "rated" -> "Top Rated"
                    else -> null
                }
            } else {
                null
            }
            val windowTop = if (hero != null) {
                if (stageHeading != null) HERO_STAGE_TOTAL else HERO_STAGE_HEIGHT
            } else {
                0.dp
            }
            LazyColumn(
                state = tvWindowState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = windowTop)
            ) {
                homeRowsItems(
                    tv = true,
                    sidePad = sidePad,
                    cardW = cardW,
                    cardH = cardH,
                    allSourcesDown = allSourcesDown,
                    updateAvailable = updateAvailable,
                    updateCurrentLabel = com.xanyme.app.data.UpdateNotice.currentVersion(noticeContext),
                    continueItems = continueItems,
                    trending = trending,
                    topAiring = topAiring,
                    popularSeason = popularSeason,
                    topRated = topRated,
                    onOpenDiagnostics = onOpenDiagnostics,
                    onDismissUpdate = {
                        com.xanyme.app.data.UpdateNotice.dismiss(noticeContext, updateAvailable!!)
                        updateAvailable = null
                    },
                    onOpenDetails = onOpenDetails,
                    onPosterFocused = { heroMedia = it },
                    onPosterLongClick = { m, fromCw ->
                        actionMedia = m; actionFromCw = fromCw
                    },
                    bannerRequester = bannerRequester,
                    bannerUpTarget = playRequester,
                    bannerDownTarget = bannerDownTarget,
                    noticeRequester = noticeRequester,
                    noticeUpTarget = noticeUpTarget,
                    noticeDownTarget = firstRowEntryRequester,
                    firstRow = firstRowKey,
                    firstRowUpTarget = firstRowUpTarget,
                    onFirstRowEntry = { firstRowEntryRequester = it },
                    leadingSpacer = false,
                    firstRowHeadingInStage = stageHeading != null
                )
            }
            // The window's bottom-edge fade (1.13.1): the
            // poster art dissolves into the page background
            // over the window's last 24dp, so the art's
            // continuation below the edge reads as depth,
            // never as a cut. It stands only while the
            // window can scroll forward — at the list's end
            // it lifts and the last row stands clean. A
            // plain background box: it consumes no input
            // and sits over the rows area only, never over
            // the stage.
            if (hero != null && tvWindowState.canScrollForward) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(HERO_WINDOW_FADE)
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    com.xanyme.app.ui.theme.BackgroundDark
                                )
                            )
                        )
                )
            }
            // The fixed stage itself: a plain sibling layer at
            // the top of the content box, composed directly
            // against the current show whenever one exists —
            // the Details compositional family, never a list
            // item, never in a transition. Its focus hook does
            // ONE job: it confirms the opening Play claim when
            // focus arrives inside the stage (see
            // playClaimArmed). It keeps no other focus state.
            hero?.let { h ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged {
                            if (it.hasFocus && playClaimArmed) {
                                playClaimArmed = false
                            }
                        }
                ) {
                    Column {
                    FullBleedHero(
                        media = h,
                        inList = heroInList,
                        topSpacer = HERO_STAGE_TOP_INSET,
                        playRequester = playRequester,
                        onPlay = { onPlay(h.id, 1) },
                        onMoreInfo = { onOpenDetails(h.id) },
                        // Previous / Next (1.9.0, Part B): the
                        // hero's manual walk through Trending,
                        // WRAP-AROUND at both ends (the buttons
                        // never disable). They move the hero
                        // only — heroMedia is the same single
                        // state focus-follow writes. Present
                        // only when there is somewhere to walk.
                        onPrevious = if (trending.size > 1) {
                            {
                                val idx = trending.indexOfFirst { it.id == h.id }
                                    .coerceAtLeast(0)
                                heroMedia = trending[(idx - 1 + trending.size) % trending.size]
                            }
                        } else {
                            null
                        },
                        onNext = if (trending.size > 1) {
                            {
                                val idx = trending.indexOfFirst { it.id == h.id }
                                    .coerceAtLeast(0)
                                heroMedia = trending[(idx + 1) % trending.size]
                            }
                        } else {
                            null
                        },
                        onToggleList = {
                            scope.launch {
                                if (heroInList) {
                                    LibraryStore(db).delete(h.id)
                                    heroInList = false
                                } else {
                                    LibraryStore(db).upsert(
                                        LibraryEntry(
                                            mediaId = h.id,
                                            title = h.titleText(),
                                            coverUrl = h.coverUrl(),
                                            status = "PLANNING",
                                            totalEpisodes = h.episodes,
                                            lastWatched = System.currentTimeMillis()
                                        )
                                    )
                                    heroInList = true
                                }
                            }
                        },
                        downTarget = heroDownTarget,
                        sidePad = sidePad
                    )
                    // The first row's heading, in the
                    // stage's fixed bottom edge (1.13.1 —
                    // see the geometry note at
                    // HERO_HEADING_BAND): the shipped
                    // section-title style at the stage's
                    // own left inset — the same sidePad the
                    // hero text, the buttons, the window's
                    // headings and its poster rails all
                    // start from, so the whole screen
                    // shares one vertical line. Its 2dp top
                    // gap and 6dp bottom pad are 1.13.3's
                    // separation trim (the in-window
                    // headings carry 16dp — the difference
                    // is the separation's, stated at
                    // HERO_HEADING_BAND).
                    // The heading is not focusable and
                    // carries no wiring: the crossings live
                    // on the cards and the buttons, exactly
                    // as in 1.13.0.
                    if (stageHeading != null) {
                        Spacer(modifier = Modifier.height(HERO_HEADING_TOP_GAP))
                        SectionTitle(
                            text = stageHeading,
                            isTv = true,
                            modifier = Modifier.padding(
                                start = sidePad,
                                bottom = HERO_HEADING_BOTTOM_PAD
                            )
                        )
                    }
                    }
                }
            }
        } else {
            // The phone Home: ONE LazyColumn, exactly as
            // shipped — the moving pager hero is its first
            // item and the shared rows follow. 1.13.0 does not
            // touch the phone face.
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize()
            ) {
                // The phone hero MOVES (1.12.0, owner's word):
                // the same featured set as TV — the whole
                // trending list — in a swipeable pager,
                // advancing by itself on a 7-second timer.
                // Before 1.12.0 the phone hero sat static on
                // trending[0] while only the TV hero changed.
                // The pager writes NO heroMedia: the root
                // backdrop stays with the focus-follow state,
                // and each page's buttons act on that page's
                // own show.
                if (trending.isNotEmpty()) {
                    item {
                        val pagerState = androidx.compose.foundation.pager.rememberPagerState(
                            pageCount = { trending.size }
                        )
                        // Auto-advance (1.12.0): keyed on the
                        // current page AND on whether a swipe
                        // is in progress, so a manual swipe
                        // restarts the countdown (the key
                        // changes) and a swipe in flight is
                        // never overridden — the effect only
                        // advances once the pager has settled.
                        LaunchedEffect(pagerState.currentPage, pagerState.isScrollInProgress) {
                            if (trending.size > 1 && !pagerState.isScrollInProgress) {
                                delay(7_000)
                                if (!pagerState.isScrollInProgress) {
                                    pagerState.animateScrollToPage(
                                        (pagerState.currentPage + 1) % trending.size
                                    )
                                }
                            }
                        }
                        androidx.compose.foundation.pager.HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxWidth()
                        ) { page ->
                            val pageMedia = trending[page]
                            HeroBanner(
                                media = pageMedia,
                                isTv = tv,
                                onPlay = { onPlay(pageMedia.id, 1) },
                                onMoreInfo = { onOpenDetails(pageMedia.id) },
                                pageCount = trending.size,
                                currentPage = pagerState.currentPage
                            )
                        }
                    }
                }
                homeRowsItems(
                    tv = false,
                    sidePad = sidePad,
                    cardW = cardW,
                    cardH = cardH,
                    allSourcesDown = allSourcesDown,
                    updateAvailable = updateAvailable,
                    updateCurrentLabel = com.xanyme.app.data.UpdateNotice.currentVersion(noticeContext),
                    continueItems = continueItems,
                    trending = trending,
                    topAiring = topAiring,
                    popularSeason = popularSeason,
                    topRated = topRated,
                    onOpenDiagnostics = onOpenDiagnostics,
                    onDismissUpdate = {
                        com.xanyme.app.data.UpdateNotice.dismiss(noticeContext, updateAvailable!!)
                        updateAvailable = null
                    },
                    onOpenDetails = onOpenDetails,
                    onPosterFocused = { heroMedia = it },
                    onPosterLongClick = { m, fromCw ->
                        actionMedia = m; actionFromCw = fromCw
                    },
                    leadingSpacer = true
                )
            }
        }
        // Long-press poster actions (Play / My List / Details).
        actionMedia?.let { am ->
            PosterActionsDialog(
                title = am.titleText(),
                isTv = tv,
                onDismiss = { actionMedia = null },
                onPlay = { onPlay(am.id, 1) },
                libraryLabel = if (actionInList) "Remove from My List" else "Add to My List",
                onToggleLibrary = {
                    scope.launch {
                        if (actionInList) {
                            LibraryStore(db).delete(am.id)
                            actionInList = false
                        } else {
                            LibraryStore(db).upsert(
                                LibraryEntry(
                                    mediaId = am.id,
                                    title = am.titleText(),
                                    coverUrl = am.coverUrl(),
                                    status = "PLANNING",
                                    totalEpisodes = am.episodes,
                                    lastWatched = System.currentTimeMillis()
                                )
                            )
                            actionInList = true
                        }
                    }
                },
                onDetails = { onOpenDetails(am.id) },
                onRemoveFromContinueWatching = if (actionFromCw) {
                    {
                        scope.launch {
                            db.progress().deleteForMedia(am.id)
                            reloadKey++
                        }
                    }
                } else {
                    null
                }
            )
        }
    }
}


/**
 * Home's shared rows block (1.13.0 extraction): the
 * all-sources-down banner, the update notice, Continue
 * Watching and the four catalogue rows, in the shipped
 * order — composed by BOTH faces: the phone's single
 * column (after its pager hero) and the TV rows window
 * (under the fixed stage). Before 1.13.0 these items sat
 * inline in the one LazyColumn under RowDissolve wrappers;
 * the dissolve is deleted, and the wrappers with it — the
 * items compose bare on both faces now (on the phone the
 * wrapper was already a passthrough).
 *
 * The TV focus wiring (all null on the phone): the banner's
 * and notice's buttons carry their requesters + the
 * chain's up/down links, and the FIRST poster row (named
 * by [firstRow]: "cw" / "trending" / "airing" / "season" /
 * "rated") carries the entry memory + up link — see the
 * wiring account in HomeScreen. [leadingSpacer] keeps the
 * shipped 32dp spacer before Continue Watching on the
 * phone; in the TV window the stage's bottom edge is the
 * separator, so the window starts with content.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.homeRowsItems(
    tv: Boolean,
    sidePad: androidx.compose.ui.unit.Dp,
    cardW: androidx.compose.ui.unit.Dp,
    cardH: androidx.compose.ui.unit.Dp,
    allSourcesDown: Boolean,
    updateAvailable: String?,
    updateCurrentLabel: String,
    continueItems: List<Pair<Media, WatchProgress>>,
    trending: List<Media>,
    topAiring: List<Media>,
    popularSeason: List<Media>,
    topRated: List<Media>,
    onOpenDiagnostics: () -> Unit,
    onDismissUpdate: () -> Unit,
    onOpenDetails: (Int) -> Unit,
    onPosterFocused: (Media) -> Unit,
    onPosterLongClick: (Media, Boolean) -> Unit,
    bannerRequester: FocusRequester? = null,
    bannerUpTarget: FocusRequester? = null,
    bannerDownTarget: FocusRequester? = null,
    noticeRequester: FocusRequester? = null,
    noticeUpTarget: FocusRequester? = null,
    noticeDownTarget: FocusRequester? = null,
    firstRow: String? = null,
    firstRowUpTarget: FocusRequester? = null,
    onFirstRowEntry: ((FocusRequester) -> Unit)? = null,
    leadingSpacer: Boolean = true,
    // 1.13.1: when the fixed stage carries the FIRST row's
    // heading in its bottom edge, the first row in this
    // window renders its rail WITHOUT its own heading (the
    // stage is drawing it — never both). Only the TV window
    // passes this, and only in the state where the stage
    // heading stands (no banner, no notice — see the stage
    // heading's condition in HomeScreen).
    firstRowHeadingInStage: Boolean = false
) {
    // All-sources-down banner (1.2.0, R4): when every loaded
    // source failed its last check, Home says so in plain
    // words with a door to Diagnostics — instead of the app
    // quietly failing one tap at a time.
    if (allSourcesDown) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = sidePad)
                    .clip(RoundedCornerShape(16.dp))
                    .background(com.xanyme.app.ui.theme.SurfaceDark)
                    .padding(20.dp)
            ) {
                Text(
                    "Your sources aren't answering right now",
                    color = Color.White,
                    fontSize = if (tv) 19.sp else 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Every installed source failed its last check. You can see what each one said in Diagnostics.",
                    color = com.xanyme.app.ui.theme.TextSecondary,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Button(
                    onClick = onOpenDiagnostics,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .padding(top = 14.dp)
                        .height(48.dp)
                        .then(
                            if (bannerRequester != null) {
                                Modifier.focusRequester(bannerRequester)
                            } else {
                                Modifier
                            }
                        )
                        .focusLink(upTarget = bannerUpTarget, downTarget = bannerDownTarget)
                        .tvFocus(tv, RoundedCornerShape(24.dp))
                ) {
                    Text("See Diagnostics", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    // (The some-sources-down slim line that once sat in this
    // flow is removed from Home entirely — owner ruling
    // 2026-12-02, see the note at the health state in
    // HomeScreen.)
    // New-version notice (1.3.0): one slim dismissible line.
    // Dismissing silences this version only; the next
    // release still gets its line.
    if (updateAvailable != null) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = sidePad, vertical = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(com.xanyme.app.ui.theme.SurfaceDark)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Xanyme $updateAvailable is available — you have $updateCurrentLabel",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                androidx.compose.material3.TextButton(
                    onClick = onDismissUpdate,
                    modifier = Modifier
                        .then(
                            if (noticeRequester != null) {
                                Modifier.focusRequester(noticeRequester)
                            } else {
                                Modifier
                            }
                        )
                        .focusLink(upTarget = noticeUpTarget, downTarget = noticeDownTarget)
                        .tvFocus(tv, RoundedCornerShape(20.dp))
                ) {
                    Text("Dismiss", color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    if (leadingSpacer) {
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
    // Continue Watching (first row, when there is progress).
    // A tap opens the show's Details page (owner ruling,
    // 1.1.9) — never direct play; playback continues from the
    // Details resume-aware button.
    if (continueItems.isNotEmpty()) {
        item {
            ContinueWatchingRow(
                items = continueItems,
                cardW = cardW,
                cardH = cardH,
                sidePad = sidePad,
                isTv = tv,
                onOpen = onOpenDetails,
                onPosterFocused = onPosterFocused,
                onPosterLongClick = { onPosterLongClick(it, true) },
                entryUpTarget = if (firstRow == "cw") firstRowUpTarget else null,
                onEntryFocus = if (firstRow == "cw") onFirstRowEntry else null,
                showHeading = !(firstRowHeadingInStage && firstRow == "cw")
            )
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
    // Rows
    if (trending.isNotEmpty()) {
        item {
            HomeRow(
                "Trending Now", trending, cardW, cardH, sidePad, tv, onOpenDetails,
                onPosterFocused = onPosterFocused,
                onPosterLongClick = { onPosterLongClick(it, false) },
                entryUpTarget = if (firstRow == "trending") firstRowUpTarget else null,
                onEntryFocus = if (firstRow == "trending") onFirstRowEntry else null,
                showHeading = !(firstRowHeadingInStage && firstRow == "trending")
            )
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
    if (topAiring.isNotEmpty()) {
        item {
            HomeRow(
                "Top Airing", topAiring, cardW, cardH, sidePad, tv, onOpenDetails,
                onPosterFocused = onPosterFocused,
                onPosterLongClick = { onPosterLongClick(it, false) },
                entryUpTarget = if (firstRow == "airing") firstRowUpTarget else null,
                onEntryFocus = if (firstRow == "airing") onFirstRowEntry else null,
                showHeading = !(firstRowHeadingInStage && firstRow == "airing")
            )
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
    if (popularSeason.isNotEmpty()) {
        item {
            HomeRow(
                "Popular This Season", popularSeason, cardW, cardH, sidePad, tv, onOpenDetails,
                onPosterFocused = onPosterFocused,
                onPosterLongClick = { onPosterLongClick(it, false) },
                entryUpTarget = if (firstRow == "season") firstRowUpTarget else null,
                onEntryFocus = if (firstRow == "season") onFirstRowEntry else null,
                showHeading = !(firstRowHeadingInStage && firstRow == "season")
            )
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
    if (topRated.isNotEmpty()) {
        item {
            HomeRow(
                "Top Rated", topRated, cardW, cardH, sidePad, tv, onOpenDetails,
                onPosterFocused = onPosterFocused,
                onPosterLongClick = { onPosterLongClick(it, false) },
                entryUpTarget = if (firstRow == "rated") firstRowUpTarget else null,
                onEntryFocus = if (firstRow == "rated") onFirstRowEntry else null,
                showHeading = !(firstRowHeadingInStage && firstRow == "rated")
            )
        }
        item { Spacer(modifier = Modifier.height(48.dp)) }
    }
}
/**
 * Full Bleed backdrop (plan Step 4, direction A): the hero show's
 * artwork is the screen's base layer — it fills the whole screen and
 * is cropped ONLY by the screen edges. Requested at 1280x720 (the
 * AniList banner's real resolution class), not a thumbnail, so the
 * art reads as art; crossfaded when the focused show changes.
 * Scrims (left, bottom, and a top band under the nav) guarantee
 * text always sits on a scrim, never on raw art.
 */
@Composable
fun FullBleedBackdrop(media: Media?) {
    val context = LocalContext.current
    val url = media?.bannerImage ?: media?.coverUrl()
    // The adaptive veil (bright-art wash fix, post-1.3.0 — see
    // BackdropVeil for the full reasoning): the 1.2.1 scrim caps
    // were tuned on dark art, so a bright banner (the owner's
    // daytime-sky photo) floods the screen and thins the white
    // hero text. The hero bitmap's text-zone luma is measured
    // once per URL (a 48x27 Coil request through the same
    // loader — disk-cache served, cached per URL) and the veil
    // answers in proportion: 0 for dark art, so the proven
    // at-rest screen is pixel-identical, up to 0.50 for a white
    // banner. The animated value moves on the backdrop's own
    // 400 ms tween, in step with the art Crossfade; the target
    // is published to HomeBackdropState so MainActivity can
    // strengthen the TopBar's peak by the same signal. A failed
    // measurement leaves the veil at 0 — the proven screen.
    var veilTarget by remember { mutableStateOf(0f) }
    LaunchedEffect(url) {
        val target = if (url == null) {
            0f
        } else {
            withContext(Dispatchers.Default) {
                com.xanyme.app.ui.components.BackdropVeil
                    .measureTextZoneLuma(context, url)
                    ?.let { com.xanyme.app.ui.components.BackdropVeil.veilFor(it) }
                    ?: 0f
            }
        }
        veilTarget = target
        com.xanyme.app.ui.components.HomeBackdropState.veilTarget = target
    }
    val veil by animateFloatAsState(
        targetValue = veilTarget,
        animationSpec = tween(durationMillis = 400),
        label = "backdropVeil"
    )
    Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
        // The artwork itself (banner crop-fill, or the portrait
        // treatment for cover-only shows) lives in BackdropArtwork
        // (1.7.0 shape rule — see its KDoc); the veil and scrims
        // below are unchanged and sit over either shape.
        BackdropArtwork(media = media)
        // The adaptive veil (see the measurement above): ONE
        // uniform black layer over the art, under every scrim,
        // present only when the measured art is bright. It
        // multiplies with the scrims below exactly like another
        // scrim would, so the survival arithmetic in the notes
        // under it still holds — every kept value simply scales
        // by (1 − veil). At veil 0 it composes nothing.
        if (veil > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = veil))
            )
        }
        // The text-column floor (1.13.3 — BackdropVeil's
        // column account): ONE extra black layer behind the
        // hero text column ONLY, bringing the column's
        // combined darkening up to BackdropVeil.columnVeilFor
        // (a 0.28 floor, 1.3x the uniform veil, capped 0.62)
        // so the title, meta and synopsis keep their contrast
        // where a bright band crosses the text even when the
        // veil's measured zone averaged darker. The layer is
        // confined to the stage's band — from the content
        // box's top (below the separated 72dp nav band) down
        // HERO_STAGE_TOTAL — and to the text column's width
        // (a little past HERO_TEXT_WIDTH_FRACTION, so its
        // right fade completes beyond the text's edge): its
        // strength holds across the text, then eases to a
        // third at the layer's right edge. Outside the
        // column the backdrop keeps the uniform veil exactly;
        // at veil 0 the layer composes nothing, so dark art
        // keeps the proven screen pixel-identical. The 72dp
        // top inset is the TopBar's own height — the same
        // band MainActivity reserves; the backdrop itself is
        // composed at the app root, full-bleed, so the inset
        // is restated here rather than inherited.
        val columnLayer = com.xanyme.app.ui.components.BackdropVeil
            .columnFloorLayerFor(veil)
        if (columnLayer > 0.001f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 72.dp)
                    .fillMaxWidth(0.70f)
                    .height(HERO_STAGE_TOTAL)
                    .background(
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to Color.Black.copy(alpha = columnLayer),
                                0.7f to Color.Black.copy(alpha = columnLayer),
                                1f to Color.Black.copy(
                                    alpha = columnLayer * 0.36f
                                )
                            )
                        )
                    )
            )
        }
        // Left scrim: the hero text lives low-left. THE CAPS ARE
        // SET BY SURVIVAL ARITHMETIC, not by eye (post-1.2.0
        // investigation, owner's "Find full bleed" photo): scrims
        // over one backdrop MULTIPLY. At the shipped 1.2.0 caps
        // (left 0.74 × vertical-top 0.18 × TopBar 0.55) the
        // top-left corner kept (0.26)(0.82)(0.45) ≈ 10% of the
        // art's brightness and the bottom-left ≈ 15% — the hero
        // gate's own CI render measured g=23 and g=34 of a 220
        // source (10% / 15%), matching the product to the point.
        // On a solid 220 test colour that still classifies as
        // "art family"; on a real photographic banner, whose edge
        // regions sit at 40–120 brightness, 10–15% survival lands
        // at 4–18 — black on the TV. The layout was never the
        // remaining fault; the art was being multiplied away.
        // Caps now: left 0.45, so the worst corner (with the
        // TopBar's 0.35) keeps ≈ (0.55)(0.65) ≈ 36% and the
        // bottom-left ≈ (0.55)(0.75) ≈ 41% — photographic art
        // stays VISIBLE at every edge, and the white hero type
        // (48sp bold, over the scrim's strongest zone) keeps its
        // legibility scrim where the text actually sits.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.45f),
                            0.45f to Color.Black.copy(alpha = 0.16f),
                            1f to Color.Transparent
                        )
                    )
                )
        )
        // Bottom scrim (behind the rows): darkens for row
        // readability but capped at 0.25 (was 0.42 — see the
        // survival note above). There is deliberately NO top stop
        // here any more: the top bar carries the one nav scrim
        // (0.35→0), and a second top gradient only multiplies
        // the top corners toward black.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.25f)
                        )
                    )
                )
        )
    }
}

/**
 * The backdrop's artwork layer (extracted from [FullBleedBackdrop]
 * in 1.7.0 so the shape rule below is composable — and gateable —
 * on its own, without the veil/scrims that sit over it).
 *
 * SHAPE RULE (owner, 1.7.0): the treatment follows the SHAPE of
 * the art the show actually has.
 *  - Wide banner art ([Media.bannerImage] present): sharp
 *    full-bleed crop-fill, exactly as shipped since 1.1.4. The
 *    Crossfade MUST carry fillMaxSize itself (1.1.4, measured —
 *    see HeroBackdropProofTest): a modifier-less Crossfade sizes
 *    to its content, and its content is an AsyncImage whose
 *    request size is 1280x720 — so the whole backdrop, image
 *    included, was laid out at 1280x720 in the top-left of a
 *    1920x1080 screen and the canvas showed below it. With the
 *    Crossfade pinned to the full screen (and the image wrapped
 *    in a full-size Box), the art is cropped only by the screen
 *    edges, as designed.
 *  - Portrait-only art (no banner, only a cover): the cover is
 *    NEVER crop-filled — crop-filling a 2:3 poster to 16:9 blows
 *    a face up across the whole TV. Instead the SAME cover,
 *    blurred and darkened at bitmap level ([blurredDarkenedBitmap]),
 *    fills the whole backdrop, and the sharp cover sits over it
 *    at its natural aspect (ContentScale.Fit — no crop on either
 *    axis), centred, at 85% of the backdrop height.
 * The Crossfade behaviour is the shipped one for both shapes
 * (400 ms on the target URL).
 */
@Composable
internal fun BackdropArtwork(media: Media?) {
    val context = LocalContext.current
    val bannerUrl = media?.bannerImage
    val coverUrl = media?.coverUrl()
    val targetUrl = bannerUrl ?: coverUrl
    // Portrait-only: a cover with no banner behind it. Decided
    // from the media (not the crossfading URL) so the treatment
    // cannot flip mid-fade.
    val portraitOnly = bannerUrl == null && coverUrl != null
    Crossfade(
        targetState = targetUrl,
        modifier = Modifier.fillMaxSize(),
        animationSpec = tween(durationMillis = 400),
        label = "fullBleedBackdrop"
    ) { target ->
        Box(modifier = Modifier.fillMaxSize()) {
            if (target != null) {
                if (portraitOnly) {
                    BlurredCoverFill(url = target)
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(target)
                            .size(720, 1080)
                            .crossfade(false)
                            .build(),
                        contentDescription = null,
                        // Fit, never Crop: the sharp cover keeps
                        // its intrinsic aspect whole.
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxHeight(0.85f)
                    )
                } else {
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
                }
            }
        }
    }
}

/**
 * The portrait backdrop's fill layer: the cover itself, blurred
 * and darkened, crop-filled over the whole backdrop BEHIND the
 * sharp cover (see [BackdropArtwork]). The bitmap is produced
 * off the main thread by [loadBlurredBackdropBitmap]; until it
 * lands, the backdrop's own BackgroundDark base shows — a brief
 * dark frame on a focus change, never a crop-filled face.
 */
@Composable
private fun BlurredCoverFill(url: String) {
    val context = LocalContext.current
    var blurred by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(url) {
        blurred = withContext(Dispatchers.Default) {
            loadBlurredBackdropBitmap(context, url)
        }
    }
    val bmp = blurred
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** Loads [url] through the app's own Coil loader (software
 *  bitmap, modest size — the fill is blurred anyway) and returns
 *  its blurred/darkened form, or null on any failure (the caller
 *  then simply shows the dark base under the sharp cover). */
private suspend fun loadBlurredBackdropBitmap(
    context: android.content.Context,
    url: String
): android.graphics.Bitmap? {
    val request = ImageRequest.Builder(context)
        .data(url)
        .size(480, 720)
        .allowHardware(false)
        .build()
    val result = try {
        coil.Coil.imageLoader(context).execute(request)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return null
    }
    val source = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
        ?: return null
    return blurredDarkenedBitmap(source)
}

/**
 * Bitmap-level blur + darken for the portrait backdrop fill —
 * the API-26-safe route: the box is Android 11 (API 30) and
 * minSdk is 26, so RenderEffect / createBlurEffect (API 31+)
 * does not exist there. Downscaling the bitmap hard (to 1/16 in
 * each dimension, bilinear) and upscaling it back is a cheap box
 * blur: every output pixel averages a ~16x16 source block, which
 * is all a background fill needs. A 45%-alpha black pass then
 * darkens it, so the fill reads as atmosphere behind the sharp
 * cover and under the (unchanged) BackdropVeil scrims, never as
 * a second picture. The source bitmap is Coil's and is NOT
 * recycled or mutated; the returned bitmap is a fresh one.
 */
internal fun blurredDarkenedBitmap(source: android.graphics.Bitmap): android.graphics.Bitmap {
    val divisor = 16
    val smallW = (source.width / divisor).coerceAtLeast(1)
    val smallH = (source.height / divisor).coerceAtLeast(1)
    val small = android.graphics.Bitmap.createScaledBitmap(source, smallW, smallH, true)
    val up = android.graphics.Bitmap.createScaledBitmap(small, source.width, source.height, true)
    if (small !== source && small !== up) small.recycle()
    val out = if (up.isMutable) {
        up
    } else {
        up.copy(android.graphics.Bitmap.Config.ARGB_8888, true) ?: up
    }
    if (out !== up) up.recycle()
    android.graphics.Canvas(out).drawColor(android.graphics.Color.argb(115, 0, 0, 0))
    return out
}

/**
 * The Full Bleed hero (1.13.0 — THE FIXED STAGE BLOCK): the
 * hero's content as a plain, static composition against the
 * current show — title zone, meta, synopsis, action row —
 * laid out from RESERVED MAXIMUMS at the app's sizes (see
 * the geometry note at HERO_STAGE_HEIGHT). It is composed
 * by HomeScreen as a fixed sibling layer over the backdrop,
 * NEVER as a list item, and nothing in it animates: on a
 * show change every text cuts instantly; the backdrop's
 * Crossfade (at the app root) is the only motion on Home.
 *
 * The blocks, top to bottom, each in a fixed-height box at
 * a fixed offset, so a one-line title, a two-line title
 * and an absent synopsis all leave every block below them
 * exactly where it was:
 *  - the TITLE ZONE (112dp, bottom-anchored: a one-line
 *    title's slack goes ABOVE it, the redesign pack's
 *    answer to "what moves below the title" — nothing):
 *    48sp Bold with an explicit 56sp line height, max 2
 *    lines, NO ellipsis ever — a title that overflows two
 *    lines at the current size steps down through
 *    HERO_TITLE_STEPS via onTextLayout (shrink before ever
 *    truncating) and the zone's height never changes.
 *  - the META line (20dp box): the shipped facts line,
 *    one line.
 *  - the SYNOPSIS (40dp box since 1.13.1): the shipped
 *    18sp, max 2 lines (its ellipsis is the shipped
 *    behaviour — the no-ellipsis rule is the title's).
 *  - the ACTION ROW (56dp pills, the shipped stops
 *    verbatim): Previous / Play / Next flanking, then the
 *    combined My List / More Info pill — a stable subtree
 *    outside any content keyed on the show (1.11.0), so a
 *    show change can never dispose a focused stop.
 *
 * [topSpacer] is the stage's top inset (HomeScreen passes
 * HERO_STAGE_TOP_INSET; direct compositions — the gates —
 * pass their own). [downTarget] is the stage's Down link
 * (1.13.0 wiring): every stop's explicit D-pad Down target
 * into the rows window; null leaves the stops unlinked.
 * [sidePad] is the stage's start inset (the TV safe
 * margin; the gates' compositions keep the shipped 48dp).
 */
@Composable
fun FullBleedHero(
    media: Media,
    inList: Boolean,
    onPlay: () -> Unit,
    onMoreInfo: () -> Unit,
    onToggleList: () -> Unit,
    // Play's FocusRequester (1.9.0, A5): held by HomeScreen so
    // the opening claim is issued against a requester that
    // never detaches (the stage stays composed while it
    // stands). The 1.8.0 claim wiring — a claimInitialFocus
    // flag driving a LaunchedEffect inside a conditional
    // tvInitialFocus modifier on Play — is deleted with the
    // race it carried.
    playRequester: FocusRequester? = null,
    // Direct-composition claim seam (kept for the gates that
    // compose FullBleedHero WITHOUT HomeScreen — HeroBackdrop-
    // ProofTest's chain replica claims Play this way): when
    // true, FullBleedHero's own effect requests focus on Play's
    // internal requester, which is attached UNCONDITIONALLY
    // (a stable modifier — not the 1.8.0 conditional-modifier
    // pattern). HomeScreen never passes this; its claim lives
    // in HomeScreen's own effect against [playRequester].
    claimInitialFocus: Boolean = false,
    onInitialFocusClaimed: () -> Unit = {},
    // Previous / Next (1.9.0, Part B): the hero's manual walk
    // through Trending, replacing the removed auto-rotation.
    // Null = not offered (fewer than two trending titles).
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    // The stage's top inset. The shipped in-column default
    // (220dp) belonged to the deleted hero item; the stage's
    // own inset is HERO_STAGE_TOP_INSET, which HomeScreen
    // passes explicitly. The default remains for the gates'
    // direct compositions, which pass their own value.
    topSpacer: androidx.compose.ui.unit.Dp = HERO_STAGE_TOP_INSET,
    // The Down link (1.13.0): the rows window's first
    // focusable, wired onto every stop below. Null = no
    // explicit link (direct compositions).
    downTarget: FocusRequester? = null,
    // The stage's start inset (TV: the safe margin).
    sidePad: androidx.compose.ui.unit.Dp = 48.dp
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(modifier = Modifier.height(topSpacer))
        // TITLE ZONE — fixed height, bottom-anchored. The
        // title composes DIRECTLY against the current show:
        // no Crossfade, no layer, no list item — it cuts on a
        // show change (1.12.4's half-step is completed: the
        // meta/synopsis Crossfade that survived it is gone
        // too, so nothing in the hero text animates at all).
        Box(
            modifier = Modifier
                .fillMaxWidth(HERO_TEXT_WIDTH_FRACTION)
                .padding(start = sidePad, end = 16.dp)
                .height(HERO_TITLE_ZONE_HEIGHT)
        ) {
            // The never-truncate step-down: start every show
            // at 48sp; if the laid-out text overflows the
            // two-line cap, step down and lay out again. The
            // state is keyed on the show, so a new show starts
            // back at the shipped size.
            var titleStep by remember(media.id) {
                mutableStateOf(HERO_TITLE_STEPS.first())
            }
            Text(
                text = media.titleText(),
                color = Color.White,
                fontSize = titleStep.sp,
                lineHeight = (titleStep * HERO_TITLE_LINE_RATIO).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Clip,
                onTextLayout = { result ->
                    if (result.multiParagraph.didExceedMaxLines) {
                        val next = HERO_TITLE_STEPS
                            .firstOrNull { it < titleStep }
                        if (next != null) titleStep = next
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
            )
        }
        Spacer(modifier = Modifier.height(HERO_STAGE_GAP))
        // META — a fixed-height box: an empty facts line
        // reserves the same 20dp, so the synopsis and the
        // action row never move.
        Box(
            modifier = Modifier
                .fillMaxWidth(HERO_TEXT_WIDTH_FRACTION)
                .padding(start = sidePad, end = 16.dp)
                .height(HERO_META_HEIGHT),
            contentAlignment = Alignment.CenterStart
        ) {
            val info = mediaMetaLine(media)
            if (info.isNotEmpty()) {
                Text(
                    text = info,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.height(HERO_STAGE_GAP))
        // SYNOPSIS — a fixed-height box (two lines at the
        // shipped 18sp; the line height is 20sp since
        // 1.13.1's stage compression — the reserve is
        // 40dp), reserved whether the show brings one
        // line, two, or none.
        Box(
            modifier = Modifier
                .fillMaxWidth(HERO_TEXT_WIDTH_FRACTION)
                .padding(start = sidePad, end = 16.dp)
                .height(HERO_SYNOPSIS_HEIGHT)
        ) {
            val synopsis = media.description
                ?.replace(Regex("<[^>]*>"), "")
                ?.replace(Regex("\\s+"), " ")?.trim()
            if (!synopsis.isNullOrBlank()) {
                Text(
                    text = synopsis,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 18.sp,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        // The action row (1.11.0 — STAGE-NAV-DIAGNOSIS-2 §3/§4):
        // composed OUTSIDE any content keyed on the show and
        // OUTSIDE the 62% text column. Controls never live
        // inside content keyed on the show they display: the
        // 1.9.0 shape put all five buttons inside a Crossfade,
        // so every Next/Prev press disposed the focused
        // button's node mid-fade and focus fell to the TopBar.
        // Here the row is a stable subtree — a show change
        // recomposes the text and the art around focus nodes
        // that never die. The row also takes the full width
        // minus the start inset: the 62% column is a TEXT
        // readability width, and inside it the five stops'
        // ~613dp of intrinsic width were rationed to ~531dp,
        // the deficit landing on the last label (More Info,
        // squashed on the box). At full width every stop
        // stands at its intrinsic size.
        // The two-pill action cluster (AniLight reference,
        // adopted 1.1.9): ONE primary pill (Play), and ONE
        // combined secondary pill holding My List and More
        // Info as two focus stops inside a single dark pill —
        // instead of three separate buttons competing with
        // the art. Previous / Next (1.9.0) flank Play.
        // 1.13.0: every stop also carries the stage's Down
        // link (focusLink with [downTarget]) — the explicit
        // crossing into the rows window.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = sidePad, end = 16.dp, top = HERO_BUTTONS_TOP_GAP),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
                if (onPrevious != null) {
                    Box(
                        modifier = Modifier
                            .height(HERO_BUTTONS_HEIGHT)
                            .clip(RoundedCornerShape(28.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(28.dp))
                            .tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                            .focusLink(downTarget = downTarget)
                            .clickable { onPrevious() }
                            .padding(horizontal = 22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("‹  Prev", fontSize = 16.sp, color = Color.White)
                    }
                }
                val internalPlayRequester = remember { FocusRequester() }
                LaunchedEffect(claimInitialFocus) {
                    if (claimInitialFocus) {
                        try {
                            internalPlayRequester.requestFocus()
                        } catch (e: Exception) {
                            // Direct-composition seam only (see
                            // the parameter KDoc): a detached
                            // requester in a replica composition
                            // is a harness state, not a product
                            // failure — HomeScreen's own claim
                            // path reports to Diagnostics instead.
                        }
                        onInitialFocusClaimed()
                    }
                }
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier
                        .focusRequester(internalPlayRequester)
                        .then(
                            if (playRequester != null) {
                                Modifier.focusRequester(playRequester)
                            } else {
                                Modifier
                            }
                        )
                        .focusLink(downTarget = downTarget)
                        .height(HERO_BUTTONS_HEIGHT).tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.05f)
                ) {
                    Text("▶  Play", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                if (onNext != null) {
                    Box(
                        modifier = Modifier
                            .height(HERO_BUTTONS_HEIGHT)
                            .clip(RoundedCornerShape(28.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(28.dp))
                            .tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                            .focusLink(downTarget = downTarget)
                            .clickable { onNext() }
                            .padding(horizontal = 22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Next  ›", fontSize = 16.sp, color = Color.White)
                    }
                }
                Row(
                    modifier = Modifier
                        .height(HERO_BUTTONS_HEIGHT)
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(28.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .height(HERO_BUTTONS_HEIGHT)
                            .tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                            .focusLink(downTarget = downTarget)
                            .clickable { onToggleList() }
                            .padding(horizontal = 22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (inList) "✓  My List" else "+  My List", fontSize = 16.sp, color = Color.White)
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(Color.White.copy(alpha = 0.25f))
                    )
                    Box(
                        modifier = Modifier
                            .height(HERO_BUTTONS_HEIGHT)
                            .tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                            .focusLink(downTarget = downTarget)
                            .clickable { onMoreInfo() }
                            .padding(horizontal = 22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("More Info", fontSize = 16.sp, color = Color.White)
                    }
                }
            }
            // Genre chips REMOVED from the hero (owner ruling,
            // 1.1.8): the hero keeps title, meta, and Play / More
            // Info / My List only — nothing else competes with the
            // art. Genres still live on the Details Overview and in
            // Browse; only the hero row is gone.
            // Rotation dots: REMOVED with the auto-rotation
            // itself (1.9.0, Part B). The hero's position in
            // Trending is now walked by the Prev / Next buttons
            // in the action row above — no dots, no timer.
    }
}

private fun mediaMetaLine(media: Media): String = listOfNotNull(
    media.scoreText()?.let { "★ $it" },
    media.seasonYear?.toString(),
    media.episodes?.let { "$it Episodes" },
    media.genres?.take(3)?.joinToString(", ")
).joinToString("  •  ")

@Composable
fun HeroBanner(
    media: Media,
    isTv: Boolean,
    onPlay: () -> Unit,
    onMoreInfo: () -> Unit,
    // Pager position (1.12.0): when pageCount > 1 the button
    // row carries the page dots (see below). Defaults keep a
    // lone banner dot-free.
    pageCount: Int = 1,
    currentPage: Int = 0
) {
    // The PHONE hero (1.11.0, mobile beauty pass): composed FOR
    // portrait instead of carrying the TV banner's shape at a
    // smaller size (the owner's "for mobile it's ugly" was this
    // block: a 220dp TV banner with TV type, squeezed into a
    // phone). Now: a tall art block (340dp) melting into the
    // page background, content bottom-anchored on the 16dp text
    // line — FEATURED eyebrow, the title at phone scale, one
    // meta line, a two-line synopsis, and the two settled pills
    // (Play filled, More Info outline). The top of the art
    // carries a light scrim for the phone top bar (MainActivity
    // overlays the wordmark + Settings gear on the hero).
    // 1.12.0: Home's phone branch pages this banner over the
    // whole trending list — swipe to change it by hand, or it
    // advances by itself every 7 seconds — and the button row
    // trails the page dots (mobile-pass design) so the reader
    // can see where they are in the set. HeroBanner's only
    // caller is Home's phone branch; the TV hero is
    // FullBleedHero, untouched.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
            .background(BackgroundDark)
    ) {
        AsyncImage(
            model = media.bannerImage ?: media.coverUrl(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.38f),
                            0.3f to Color.Transparent,
                            0.62f to Color.Transparent,
                            1f to MaterialTheme.colorScheme.background
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 16.dp, bottom = 18.dp)
        ) {
            Text(
                text = "FEATURED",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp
            )
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = media.titleText(),
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 34.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val info = mediaMetaLine(media)
            if (info.isNotEmpty()) {
                Text(text = info, color = Color(0xFFD7D7DE), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            }
            val synopsis = media.description
                ?.replace(Regex("<[^>]*>"), "")
                ?.replace(Regex("\\s+"), " ")?.trim()
            if (!synopsis.isNullOrBlank()) {
                Text(
                    text = synopsis,
                    color = Color(0xFFC9C9D1),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            Row(
                modifier = Modifier.padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.height(48.dp).tvFocus(isTv, RoundedCornerShape(24.dp), focusedScale = 1.05f)
                ) {
                    Text("▶  Play", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onMoreInfo,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.height(48.dp).tvFocus(isTv, RoundedCornerShape(24.dp), focusedScale = 1.05f)
                ) {
                    Text("More Info", fontSize = 15.sp, color = Color.White)
                }
                // Page dots (1.12.0, mobile-pass design): they
                // trail the button row, pushed to the row's end
                // — the current page is a wide white pill, the
                // rest small dim circles. Only when the pager
                // actually has somewhere to go.
                if (pageCount > 1) {
                    Spacer(modifier = Modifier.weight(1f))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(pageCount) { index ->
                            if (index == currentPage) {
                                Box(
                                    modifier = Modifier
                                        .width(16.dp)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color.White)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color.White.copy(alpha = 0.4f))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ContinueWatchingRow(
    items: List<Pair<Media, WatchProgress>>,
    cardW: androidx.compose.ui.unit.Dp,
    cardH: androidx.compose.ui.unit.Dp,
    sidePad: androidx.compose.ui.unit.Dp,
    isTv: Boolean,
    onOpen: (Int) -> Unit,
    onPosterFocused: (Media) -> Unit = {},
    onPosterLongClick: (Media) -> Unit = {},
    // 1.9.0 (A1): when this is the FIRST content row, its first
    // card carries the Down crossing's requester.
    firstCardRequester: FocusRequester? = null,
    // 1.13.0 (TV stage wiring): the first-row entry memory +
    // Up link — same contract as HomeRow's (see its note).
    // Applies to the TV rail only; the phone cards below are
    // untouched.
    entryUpTarget: FocusRequester? = null,
    onEntryFocus: ((FocusRequester) -> Unit)? = null,
    // 1.13.1: same contract as HomeRow's — false when the
    // fixed stage carries this heading in its bottom edge.
    showHeading: Boolean = true
) {
    Column {
        if (showHeading) {
            SectionTitle(
                text = "Continue Watching",
                isTv = isTv,
                modifier = Modifier.padding(start = sidePad, bottom = 16.dp)
            )
        }
        val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
        if (isTv) {
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = sidePad, end = sidePad)
        ) {
            itemsIndexed(items, key = { _, it -> it.first.id }) { index, (m, p) ->
                val entryRequester = if (onEntryFocus != null) {
                    remember(m.id) { FocusRequester() }
                } else {
                    null
                }
                if (index == 0 && entryRequester != null) {
                    LaunchedEffect(entryRequester) { onEntryFocus?.invoke(entryRequester) }
                }
                PosterCard(
                    media = m,
                    width = cardW,
                    height = cardH,
                    onClick = { onOpen(m.id) },
                    // Home's rows: the focus system's own
                    // bring-into-view is the only scroll driver
                    // (1.9.0, A4).
                    bringIntoViewOnFocus = false,
                    focusRequester = entryRequester
                        ?: if (index == 0) firstCardRequester else null,
                    progress = if (p.durationMs > 0) (p.positionMs.toFloat() / p.durationMs.toFloat()).coerceIn(0f, 1f) else null,
                    // "Episode N • 12 min left" (1.3.0, C1): the
                    // bar already said "somewhere in the middle";
                    // the words say whether it's a finish-tonight
                    // episode. No time line when the duration is
                    // unknown — the card never guesses.
                    subtitle = "Episode ${p.episode}" +
                        (timeLeftText(p.positionMs, p.durationMs)?.let { "  •  $it" } ?: ""),
                    isTv = isTv,
                    onFocused = {
                        onPosterFocused(m)
                        if (entryRequester != null) onEntryFocus?.invoke(entryRequester)
                    },
                    onLongClick = { onPosterLongClick(m) },
                    modifier = (if (isTv) Modifier.tvRestoreFocus(m.id) else Modifier)
                        .focusLink(upTarget = entryUpTarget)
                )
            }
        }
        } else {
            // PHONE (1.11.0, mobile beauty pass): Continue
            // Watching cards are LANDSCAPE on the phone — a
            // 172x97 art card with the progress bar pinned to
            // the art's bottom edge and the words under it (the
            // show's name, then "Episode N • time left"). The
            // TV rail above keeps its poster cards exactly as
            // shipped. A tap opens Details and a long press
            // opens the same actions dialog as the poster
            // cards — the doors are the same; only the card
            // shape is the phone's.
            LazyRow(
                state = rowState,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = sidePad, end = sidePad)
            ) {
                itemsIndexed(items, key = { _, it -> it.first.id }) { _, (m, p) ->
                    Column(modifier = Modifier.width(172.dp)) {
                        Box(
                            modifier = Modifier
                                .width(172.dp)
                                .height(97.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(com.xanyme.app.ui.theme.SurfaceFill)
                                .combinedClickable(
                                    onClick = { onOpen(m.id) },
                                    onLongClick = { onPosterLongClick(m) }
                                )
                        ) {
                            AsyncImage(
                                model = m.bannerImage ?: m.coverUrl(),
                                contentDescription = m.titleText(),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (p.durationMs > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .background(Color.White.copy(alpha = 0.25f))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth((p.positionMs.toFloat() / p.durationMs.toFloat()).coerceIn(0f, 1f))
                                            .height(4.dp)
                                            .background(Color.White)
                                    )
                                }
                            }
                        }
                        Text(
                            m.titleText(),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        Text(
                            "Episode ${p.episode}" +
                                (timeLeftText(p.positionMs, p.durationMs)?.let { "  •  $it" } ?: ""),
                            color = com.xanyme.app.ui.theme.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * "12 min left" / "1h 5m left" for a Continue Watching card
 * (1.3.0, C1) — the words beside the progress bar. Null when
 * there is nothing honest to say: unknown duration, or nothing
 * left. Remaining time rounds UP to the minute, so a card never
 * claims "0 min left" over a half-watched episode.
 */
internal fun timeLeftText(positionMs: Long, durationMs: Long): String? {
    if (durationMs <= 0 || positionMs < 0) return null
    val remainingMs = durationMs - positionMs
    if (remainingMs <= 0) return null
    val totalMin = (remainingMs + 59_999L) / 60_000L
    return if (totalMin < 60) {
        "$totalMin min left"
    } else {
        "${totalMin / 60}h ${totalMin % 60}m left"
    }
}

/**
 * The C4 line's count: how many sources failed their check when
 * SOME — but not all — of the checked sources failed. Zero (no
 * line) when nothing failed, when nothing was checked, and when
 * everything failed (that state is the all-down banner's).
 */
internal fun partialFailureCount(failing: Int, withVerdicts: Int): Int =
    if (withVerdicts > 0 && failing in 1 until withVerdicts) failing else 0

@Composable
fun HomeRow(title: String, items: List<Media>, cardW: androidx.compose.ui.unit.Dp, cardH: androidx.compose.ui.unit.Dp, sidePad: androidx.compose.ui.unit.Dp, isTv: Boolean, onOpenDetails: (Int) -> Unit, onPosterFocused: (Media) -> Unit = {}, onPosterLongClick: (Media) -> Unit = {}, firstCardRequester: FocusRequester? = null,
    // 1.13.0 (TV stage wiring): when this row is Home's FIRST
    // poster row, [onEntryFocus] is non-null — every card
    // carries its own remembered requester and reports it
    // (at first composition for the first card, on every
    // focus gain after), so the stage's Down link re-enters
    // the row at the card the viewer last touched; and every
    // card's Up link points at [entryUpTarget]. Null (every
    // other row, and the phone) = the shipped behaviour.
    entryUpTarget: FocusRequester? = null,
    onEntryFocus: ((FocusRequester) -> Unit)? = null,
    // 1.13.1: false when the fixed stage carries this row's
    // heading in its bottom edge (the first row of the TV
    // window, in the state where the stage heading stands)
    // — the rail then renders alone, never with a duplicate
    // heading. Every other caller keeps the shipped shape.
    showHeading: Boolean = true
) {
    Column {
        if (showHeading) {
            SectionTitle(
                text = title,
                isTv = isTv,
                modifier = Modifier.padding(start = sidePad, bottom = 16.dp)
            )
        }
        val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = sidePad, end = sidePad)
        ) {
            itemsIndexed(items, key = { _, it -> it.id }) { index, m ->
                val entryRequester = if (onEntryFocus != null) {
                    remember(m.id) { FocusRequester() }
                } else {
                    null
                }
                if (index == 0 && entryRequester != null) {
                    LaunchedEffect(entryRequester) { onEntryFocus?.invoke(entryRequester) }
                }
                PosterCard(
                    media = m,
                    width = cardW,
                    height = cardH,
                    onClick = { onOpenDetails(m.id) },
                    // Home's rows: the focus system's own
                    // bring-into-view is the only scroll driver
                    // (1.9.0, A4).
                    bringIntoViewOnFocus = false,
                    focusRequester = entryRequester
                        ?: if (index == 0) firstCardRequester else null,
                    isTv = isTv,
                    onFocused = {
                        onPosterFocused(m)
                        if (entryRequester != null) onEntryFocus?.invoke(entryRequester)
                    },
                    onLongClick = { onPosterLongClick(m) },
                    modifier = (if (isTv) Modifier.tvRestoreFocus(m.id) else Modifier)
                        .focusLink(upTarget = entryUpTarget)
                )
            }
        }
    }
}
