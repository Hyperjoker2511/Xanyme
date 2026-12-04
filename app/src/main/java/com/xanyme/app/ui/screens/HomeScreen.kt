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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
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

/** The TV hero item's height (1.11.0): the hero is item 0 of
 *  the rows column (STAGE-NAV-DIAGNOSIS-2 recommendation (i) —
 *  the fixed stage and its seat are deleted), and the item
 *  keeps the seat's proven height, so the first row's heading
 *  (item + the 32dp spacer item that follows it) peeks whole
 *  at the viewport's bottom edge at rest — 406 + 32 + ≈28 ≈
 *  466 of the 468dp TV content viewport. 1.12.0: the item
 *  keeps this height (the peek is unchanged), but the content
 *  is no longer bottom-anchored inside it — it flows down
 *  from [HERO_STAGE_TOP_SPACER] again, as the stage had it,
 *  so the title's top stands fixed at 132dp for every show.
 *
 *  1.12.2: the seat is restored to the STAGE's height —
 *  448dp. The 406 seat was ~5dp SHORTER than the hero's own
 *  fullest content (132 spacer + two 48sp title lines + meta
 *  + two synopsis lines + the action row ≈ 411dp), so the
 *  content overflowed its item box and the overflow was
 *  clipped at the item's boundary inside the column's
 *  offscreen layer: a two-line title lost its ENTIRE first
 *  line and the second line's glyph tops were sheared (the
 *  owner's "The World's Strongest Witch" photo — line 1 gone,
 *  the dot of line 2's "i" cut in half). At 448 the content
 *  stands whole inside its container, as it did in the stage
 *  era's 448dp sibling box. The trade, stated plainly: the
 *  first row's heading no longer peeks at rest (448 + 32 +
 *  ≈28 ≈ 508 > the 468dp viewport) — the hero fills the
 *  viewport at rest, the stage-era face. Nothing below the
 *  hero moved: the items, their order and the 32dp spacer
 *  are exactly as shipped; they simply start 42dp lower.
 *
 *  1.12.3: THE SEAT IS GONE from the hero item — and that
 *  1.12.2 reasoning above is recorded as a REFUTED theory:
 *  the owner's 1.12.2 box photo of the Witch hero is
 *  identical to 1.12.1's (first line gone, second line's
 *  tops sheared), so neither the column layer (deleted in
 *  1.12.2) nor the seat's height (406 → 448 in 1.12.2) was
 *  the mechanism. The hero item now carries NO fixed height
 *  at all: it sizes to its content, which flows down from
 *  [HERO_STAGE_TOP_SPACER] in the stage era's own order
 *  (spacer, title, meta, synopsis, action row — see
 *  FullBleedHero, whose inner arrangement never changed).
 *  No fixed-height constraint remains anywhere in the
 *  hero's composition chain, so nothing can clip the
 *  title against a container shorter than itself. This
 *  constant survives for ONE remaining use: the melt dead
 *  zone in rowTopDissolve is still computed from it
 *  (448 − 96 = 352dp of scroll). That stays sound — the
 *  content-sized hero's fullest height (≈411dp) is BELOW
 *  448, so the dead zone still outlasts the real hero's
 *  travel through the band; the rows' melt is unchanged. */
private val HERO_STAGE_SEAT = 448.dp

/** The hero stage's top spacer (1.9.0, restored 1.12.0):
 *  FullBleedHero's content flows DOWN from this spacer, so
 *  the title's top stands fixed at 132dp for every show —
 *  clear of the TopBar and below the column's 96dp dissolve
 *  band at rest. 1.11.0 dropped it to 0 and bottom-anchored
 *  the block instead, which let the title's top float with
 *  the content's height and drift up into the dissolve
 *  band's reach — the owner's box photo showed the title's
 *  top melted. The spacer is the fix: a fixed top, not a
 *  floating one. (1.12.1: the spacer alone was NOT the whole
 *  fix — it set the offset-0 position, but the dissolve's
 *  ramp still reached the title after 36dp of scroll. The
 *  other half is the dead zone in rowTopDissolve.) */
private val HERO_STAGE_TOP_SPACER = 132.dp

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

    val cardW = if (tv) 180.dp else 120.dp
    val cardH = if (tv) 270.dp else 180.dp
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
    val hero = heroMedia ?: featured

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
    val listState = rememberLazyListState()
    // The column's own layout coordinates (1.12.2): the rows'
    // per-item dissolve (rowTopDissolve) positions its band
    // mask from each item's position relative to the column,
    // read at draw time from these coordinates — the same
    // snapshot the items' own onGloballyPositioned writes.
    var columnCoordinates by remember {
        mutableStateOf<LayoutCoordinates?>(null)
    }
    // Play's FocusRequester (kept from 1.9.0): held here so the
    // opening claim is issued against a requester attached to a
    // stable node - Play lives OUTSIDE the hero Crossfade now
    // (see FullBleedHero), so the requester never detaches
    // across a show change.
    val playRequester = remember { FocusRequester() }
    // The opening Play claim (1.11.0 shape): claim-until-
    // confirmed, armed once per visit (never on a Details
    // return - TvFocusMemory carries that), stood down by the
    // hero item's own focus hook when focus arrives. The
    // effect is ALSO keyed on the hero's presence: at screen
    // entry the hero has not loaded, Play is not composed, and
    // a claim that burns its 90 frames before the hero lands
    // would leave Home focusless on a slow connection - the
    // keying re-runs the claim the moment the hero appears,
    // while the stand-down (focus inside the hero item disarms
    // it) means a hero CHANGE under a focused user can never
    // re-fire it. There is NO travel claim any more: Up/Down
    // travel is the list's own, and no component requests
    // focus for a crossing, because there is no crossing.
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
    // The first content row's item index in the column (hero
    // item + optional banner + optional notice + the 32dp
    // spacer): the sticky title's exit landmark - it paints
    // only while that row is still the column's top region.
    val firstRowIndex = 1 +
        (if (allSourcesDown) 1 else 0) +
        (if (updateAvailable != null) 1 else 0) + 1

    Box(modifier = Modifier.fillMaxSize()) {
        // No backdrop here since 1.2.0 — it lives at the app root
        // (MainActivity) so it can fill the whole screen; this
        // screen only publishes the hero (above) and lays its
        // content over the root layer.
        // 1.11.0: NO root key handler. The 1.8.0/1.9.0 handler
        // that intercepted Up/Down at the stage boundary is
        // deleted with the boundary — every press on Home is
        // ordinary focus travel inside one list, plus the
        // TopBar's own raw search above the hero, exactly as
        // shipped for that crossing.
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize()
                .onGloballyPositioned { columnCoordinates = it }
                .heroStickyTitle(listState, tv, hero?.titleText().orEmpty(), firstRowIndex)
        ) {
        // The hero (1.11.0): item 0 of the SAME column as the
        // rows. On TV the FullBleedHero block stands
        // HERO_STAGE_SEAT tall in its item box (a layout
        // constraint, not a machine). 1.12.0: the TV content
        // again flows down from HERO_STAGE_TOP_SPACER (132dp)
        // instead of being bottom-anchored, so the title's top
        // is fixed at 132dp for every show — clear of the
        // TopBar and below the 96dp dissolve band at rest.
        // 1.12.2: the hero item carries NO layer and NO
        // dissolve — it draws plainly in the column, exactly
        // as the stage-era sibling did; the dissolve lives on
        // the row items below it (see rowTopDissolve). The
        // seat is back at the stage's 448dp (see
        // HERO_STAGE_SEAT), so the fullest hero content fits
        // its box whole.
        // 1.12.3: the seat itself is DELETED — the item has
        // no height modifier and sizes to its content (see
        // HERO_STAGE_SEAT's 1.12.3 note: the 448 seat did not
        // save the title on the box either). The hero's flow
        // — spacer, title, meta, synopsis, action row, all
        // hanging from the item's top edge — is the stage
        // era's arrangement, in a content-sized item.
        // On phone the boxed HeroBanner, exactly as shipped.
        // The hero item's focus hook does ONE job: it confirms
        // the opening Play claim when focus arrives inside the
        // hero (see playClaimArmed above). It keeps no other
        // focus state — there is no travel machine to feed.
        if (tv) {
            item {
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
                            FullBleedHero(
                                media = h,
                                inList = heroInList,
                                topSpacer = HERO_STAGE_TOP_SPACER,
                                playRequester = playRequester,
                                onPlay = { onPlay(h.id, 1) },
                                onMoreInfo = { onOpenDetails(h.id) },
                                // Previous / Next (1.9.0, Part B):
                                // the hero's manual walk through
                                // Trending, WRAP-AROUND at both
                                // ends (the buttons never disable).
                                // They move the hero only —
                                // heroMedia is the same single
                                // state focus-follow writes. Present
                                // only when there is somewhere to
                                // walk.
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
                                }
                            )
                    }
                }
            }
        } else {
            // The phone hero MOVES (1.12.0, owner's word): the
            // same featured set as TV — the whole trending
            // list — in a swipeable pager, advancing by itself
            // on a 7-second timer. Before 1.12.0 the phone hero
            // sat static on trending[0] while only the TV hero
            // changed. The pager writes NO heroMedia: the root
            // backdrop stays with the focus-follow state, and
            // each page's buttons act on that page's own show.
            if (trending.isNotEmpty()) {
                item {
                    val pagerState = androidx.compose.foundation.pager.rememberPagerState(
                        pageCount = { trending.size }
                    )
                    // Auto-advance (1.12.0): keyed on the current
                    // page AND on whether a swipe is in progress,
                    // so a manual swipe restarts the countdown
                    // (the key changes) and a swipe in flight is
                    // never overridden — the effect only advances
                    // once the pager has settled.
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
        }
        // All-sources-down banner (1.2.0, R4): when every loaded
        // source failed its last check, Home says so in plain
        // words with a door to Diagnostics — instead of the app
        // quietly failing one tap at a time.
        if (allSourcesDown) {
            item {
                RowDissolve(listState, tv, { columnCoordinates }) {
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
                        color = androidx.compose.ui.graphics.Color.White,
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
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .padding(top = 14.dp)
                            .height(48.dp)
                            .tvFocus(tv, RoundedCornerShape(24.dp))
                    ) {
                        Text("See Diagnostics", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
                }
            }
        }
        // (The some-sources-down slim line that once sat in this
        // flow is removed from Home entirely — owner ruling
        // 2026-12-02, see the note at the health state above.)
        // New-version notice (1.3.0): one slim dismissible line.
        // Dismissing silences this version only; the next
        // release still gets its line.
        if (updateAvailable != null) {
            item {
                RowDissolve(listState, tv, { columnCoordinates }) {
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
                        "Xanyme $updateAvailable is available — you have ${com.xanyme.app.data.UpdateNotice.currentVersion(noticeContext)}",
                        color = androidx.compose.ui.graphics.Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    androidx.compose.material3.TextButton(
                        onClick = {
                            com.xanyme.app.data.UpdateNotice.dismiss(noticeContext, updateAvailable!!)
                            updateAvailable = null
                        },
                        modifier = Modifier.tvFocus(tv, RoundedCornerShape(20.dp))
                    ) {
                        Text("Dismiss", color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
                }
            }
        }
        item { RowDissolve(listState, tv, { columnCoordinates }) { Spacer(modifier = Modifier.height(32.dp)) } }
        // Continue Watching (first row, when there is progress).
        // A tap opens the show's Details page (owner ruling,
        // 1.1.9) — never direct play; playback continues from the
        // Details resume-aware button.
        if (continueItems.isNotEmpty()) {
            item {
                RowDissolve(listState, tv, { columnCoordinates }) {
                ContinueWatchingRow(
                    items = continueItems,
                    cardW = cardW,
                    cardH = cardH,
                    sidePad = sidePad,
                    isTv = tv,
                    onOpen = onOpenDetails,
                    onPosterFocused = { heroMedia = it },
                    onPosterLongClick = { actionMedia = it; actionFromCw = true }
                )
                }
            }
            item { RowDissolve(listState, tv, { columnCoordinates }) { Spacer(modifier = Modifier.height(32.dp)) } }
        }
        // Rows
        if (trending.isNotEmpty()) {
            item { RowDissolve(listState, tv, { columnCoordinates }) { HomeRow("Trending Now", trending, cardW, cardH, sidePad, tv, onOpenDetails, onPosterFocused = { heroMedia = it }, onPosterLongClick = { actionMedia = it; actionFromCw = false }) } }
            item { RowDissolve(listState, tv, { columnCoordinates }) { Spacer(modifier = Modifier.height(32.dp)) } }
        }
        if (topAiring.isNotEmpty()) {
            item { RowDissolve(listState, tv, { columnCoordinates }) { HomeRow("Top Airing", topAiring, cardW, cardH, sidePad, tv, onOpenDetails, onPosterFocused = { heroMedia = it }, onPosterLongClick = { actionMedia = it; actionFromCw = false }) } }
            item { RowDissolve(listState, tv, { columnCoordinates }) { Spacer(modifier = Modifier.height(32.dp)) } }
        }
        if (popularSeason.isNotEmpty()) {
            item { RowDissolve(listState, tv, { columnCoordinates }) { HomeRow("Popular This Season", popularSeason, cardW, cardH, sidePad, tv, onOpenDetails, onPosterFocused = { heroMedia = it }, onPosterLongClick = { actionMedia = it; actionFromCw = false }) } }
            item { RowDissolve(listState, tv, { columnCoordinates }) { Spacer(modifier = Modifier.height(32.dp)) } }
        }
        if (topRated.isNotEmpty()) {
            item { RowDissolve(listState, tv, { columnCoordinates }) { HomeRow("Top Rated", topRated, cardW, cardH, sidePad, tv, onOpenDetails, onPosterFocused = { heroMedia = it }, onPosterLongClick = { actionMedia = it; actionFromCw = false }) } }
            item { RowDissolve(listState, tv, { columnCoordinates }) { Spacer(modifier = Modifier.height(48.dp)) } }
        }
        }
        // The top dissolving edge is NOT a sibling any more — since
        // the 1.3.0 box addendum above it rides the items' own
        // draw passes via Modifier.rowTopDissolve (see its KDoc;
        // per-item since 1.12.2, the hero item excluded), so no
        // separate composable's recomposition stands between
        // the scroll and the dissolve.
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
 * The Full Bleed hero: giant title low-left over the backdrop
 * artwork, meta line, synopsis (max 2 lines) and Play / More Info /
 * My List. There is deliberately NO fixed-height hero container —
 * the artwork lives in [FullBleedBackdrop] behind the whole screen,
 * so nothing can clip it at a band edge; this block is just a tall
 * spacer plus the text column, and the rows scroll up over the
 * backdrop below it. Play takes the first focus when Home opens.
 */
@Composable
fun FullBleedHero(
    media: Media,
    inList: Boolean,
    onPlay: () -> Unit,
    onMoreInfo: () -> Unit,
    onToggleList: () -> Unit,
    // Play's FocusRequester (1.9.0, A5): held by HomeScreen so
    // the opening claim and the Up-restore claim are issued
    // against a requester that never detaches (the stage stays
    // composed while dismissed). The 1.8.0 claim wiring — a
    // claimInitialFocus flag driving a LaunchedEffect inside a
    // conditional tvInitialFocus modifier on Play — is deleted
    // with the race it carried.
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
    // The top spacer's height. The shipped default (220dp, was
    // 290 — the first row's title must PEEK at the bottom of the
    // screen on the TV, Crunchyroll study A10, 1.1.9) is the
    // in-column geometry the gates compose. Home (1.12.0)
    // passes HERO_STAGE_TOP_SPACER (132dp): the hero item kept
    // a fixed seat's height through 1.12.2 (406dp, then the
    // stage's 448dp) and sizes to its content from 1.12.3 —
    // the content flows down from the stage's 132dp spacer in
    // every case, so the title's top is
    // fixed at 132dp for every show. (1.11.0 passed 0 and
    // bottom-anchored the block, which let the title's top
    // float into the dissolve band.) The title is IN-FLOW and
    // fully opaque in both — 1.7.0's transparent-title wiring
    // is gone with the sibling overlay it served
    // (HERO-TITLE-RESEARCH §5.4: no sibling/overlay title in
    // any form).
    topSpacer: androidx.compose.ui.unit.Dp = 220.dp
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(modifier = Modifier.height(topSpacer))
        // The hero text column (1.12.4 — THE TITLE LEAVES THE
        // CROSSFADE): up to 1.12.3 the whole column — title, meta
        // line, synopsis — sat inside the heroContent Crossfade
        // (1.1.6: one fade, one motion with the backdrop). The
        // owner's box video of 1.12.3 convicted that wrapper for
        // the title: a two-line title arrived at via Next/Prev
        // cycling (the Crossfade path) lost its first line —
        // "The Ramparts of Ice Season 2" painted only "Season 2",
        // a full-line vertical offset; the Witch photos showed
        // the half-line variant, reserved space with sheared
        // glyph tops — while the SAME show arrived at by row
        // focus painted both lines whole. The Crossfade's
        // per-target graphicsLayer around the title block is the
        // only surface present in the broken path and absent in
        // the whole one (Details has no Crossfade and no lazy
        // item; the phone hero has no Crossfade; the stage-era
        // hero had the Crossfade but no lazy item). So the title
        // is now composed DIRECTLY against the current show — it
        // cuts instantly on a hero switch, in no layer at all.
        // The meta line and synopsis keep their 400 ms Crossfade
        // below it, byte-for-byte the 1.1.6 behaviour; the
        // backdrop's own Crossfade is untouched, and the action
        // row stays outside any Crossfade (1.11.0).
        Column(
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .padding(start = 48.dp, end = 16.dp)
        ) {
            Text(
                text = media.titleText(),
                color = Color.White,
                fontSize = 48.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Crossfade(
                targetState = media,
                animationSpec = tween(durationMillis = 400),
                label = "heroContent"
            ) { m ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    val info = mediaMetaLine(m)
                    if (info.isNotEmpty()) {
                        Text(text = info, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp))
                    }
                    val synopsis = m.description
                        ?.replace(Regex("<[^>]*>"), "")
                        ?.replace(Regex("\\s+"), " ")?.trim()
                    if (!synopsis.isNullOrBlank()) {
                        Text(
                            text = synopsis,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 18.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                }
            }
        }
        // The action row (1.11.0 — STAGE-NAV-DIAGNOSIS-2 §3/§4):
        // composed OUTSIDE the Crossfade above and OUTSIDE the
        // 62% text column. Controls never live inside content
        // keyed on the show they display: the 1.9.0 shape put
        // all five buttons inside Crossfade(targetState =
        // media), so every Next/Prev press disposed the focused
        // button's node mid-fade and focus fell to the TopBar
        // (the owner's "It advance plus it goes to library nav
        // bar"). Here the row is a stable subtree — a show
        // change recomposes the text and the art around focus
        // nodes that never die. The row also takes the stage's
        // full width minus the 48dp start inset: the 62% column
        // is a TEXT readability width, and inside it the five
        // stops' ~613dp of intrinsic width were rationed to
        // ~531dp, the deficit landing on the last label (More
        // Info, squashed on the box). At full width every stop
        // stands at its intrinsic size.
        // The two-pill action cluster (AniLight reference,
        // adopted 1.1.9): ONE primary pill (Play), and ONE
        // combined secondary pill holding My List and More
        // Info as two focus stops inside a single dark pill —
        // instead of three separate buttons competing with
        // the art. Previous / Next (1.9.0) flank Play.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 48.dp, end = 16.dp, top = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
                // Previous / Next flank Play in the row's focus
                // order (Previous, Play, Next, then the My List /
                // More Info pill) — plain dark pills with the
                // same icon+label treatment and 56dp TV height
                // as the secondary pill, so they read at TV
                // distance and steer like everything else in the
                // row. Down from ANY of them is ordinary
                // intra-list travel (1.11.0): the hero is item 0
                // of the same LazyColumn as the rows, so the
                // focus system's own search walks from these
                // buttons to the first row's cards — there is no
                // crossing handler any more.
                if (onPrevious != null) {
                    Box(
                        modifier = Modifier
                            .height(56.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(28.dp))
                            .tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.03f)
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
                        .height(56.dp).tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.05f)
                ) {
                    Text("▶  Play", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                if (onNext != null) {
                    Box(
                        modifier = Modifier
                            .height(56.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(28.dp))
                            .tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                            .clickable { onNext() }
                            .padding(horizontal = 22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Next  ›", fontSize = 16.sp, color = Color.White)
                    }
                }
                Row(
                    modifier = Modifier
                        .height(56.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(28.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .height(56.dp)
                            .tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.03f)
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
                            .height(56.dp)
                            .tvFocus(true, RoundedCornerShape(28.dp), focusedScale = 1.03f)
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
            // Browse; only the hero row is gone (which also retires
            // the 1.1.6 chip-readability problem on this surface).
            // Rotation dots: REMOVED with the auto-rotation
            // itself (1.9.0, Part B). The hero's position in
            // Trending is now walked by the Prev / Next buttons
        // in the action row above — no dots, no timer.
    }
}

/**
 * Home's top dissolving edge (post-1.2.1 investigation; the
 * draw-pass PLACEMENT is the shape the 1.3.0 box photo forced —
 * see the addenda at the listState declaration in HomeScreen —
 * but the 1.5.0 box photos convicted its TARGET, replaced here).
 *
 * The 1.4.0/1.5.0 shape PAINTED a 96dp gradient of the page
 * colour (BackgroundDark #050507 at 0.98 alpha) over the
 * column's top, in the column's own draw pass, at full strength
 * for any scroll past 56dp. Over a FIXED, living backdrop that
 * paint is a black strip: the strip's top is 98% opaque black
 * laid over the artwork, so the bright-art frame shows a black
 * band under the nav across the width, the dark-art frame a
 * solid black field at the top-left, and the hero title
 * dissolves into that black — its remnant reading as glyphs
 * sliced at the strip's edge — instead of into the picture.
 *
 * This shape paints NOTHING. The column renders into an
 * offscreen layer and a DstIn gradient over the same 96dp
 * scales the CONTENT's own alpha from (1 − strength) at the
 * top edge to full at 96dp, so content crossing the band melts
 * into the backdrop art itself and the band zone shows art at
 * every scroll position. The strength is computed at draw time
 * from [state]'s first visible item index / scroll offset —
 * the same snapshot values that place the items in that very
 * pass — so the dissolve cannot lag, skip, or lose an
 * invalidation (the property the 1.3.0 sibling shape lost on
 * the box). At strength 0 (at rest) the mask is the identity
 * and nothing is masked — the at-rest screen is pixel-identical
 * to the build the owner proofed.
 *
 * 1.12.1 ADDENDUM — that at-rest truth was not the whole
 * truth: the ramp reached full strength after 56dp of scroll,
 * so the hero title (top at 132dp in its item) entered the
 * band after 36dp of scroll and melted while the hero was
 * still substantially on screen — the owner's box photo, twice
 * (1.11.0, and 1.12.0 whose spacer had fixed only offset 0).
 * The strength now carries a DEAD ZONE (see the code): no
 * melt at all until the hero item's bottom edge has passed
 * the band, so the hero is untouchable by the melt through
 * its whole travel, as it was in the stage era when it never
 * lived in this layer. The rows' melt is unchanged.
 * Readability in the band is
 * carried by the systems that already guard it — the backdrop's
 * veil and scrims and the TopBar's gradient, all untouched, as
 * are the hero gate's survival numbers (this mask touches only
 * the column's own layer, never the backdrop's pixels). A draw
 * modifier intercepts no input: D-pad travel and touches pass
 * straight through.
 *
 * 1.12.2 ADDENDUM — the layer changes ADDRESS. The column-
 * wide layer described above is deleted: the hero (item 0)
 * sat inside it, and that containment was convicted for the
 * sheared title (see HERO_STAGE_SEAT) — the identical title
 * Text stood whole in every stage-era build, where the hero
 * drew in an unlayered sibling and this dissolve wrapped a
 * rows-only column. The dissolve is now PER-ITEM: every
 * item below the hero renders into its OWN offscreen layer
 * and applies this same mask, positioned by the item's own
 * offset in the column, so the band's slice lands on exactly
 * the pixels the column-wide mask used to reach — while
 * item 0 carries no layer and no mask and draws plainly, as
 * the stage-era hero did. The mask math, the 96dp band and
 * the strength function (1.12.1's dead zone included) are
 * unchanged, and the sticky title still paints over the
 * melted rows from the column's own draw pass. On phone the
 * wrapper is a passthrough: the phone column is exactly as
 * shipped.
 */

/**
 * One Home item under the top dissolve (1.12.2): wraps the
 * item's content in the box that carries [rowTopDissolve].
 * When the dissolve is disabled (the phone column) the
 * content composes bare — no wrapper node at all. The hero
 * item is never wrapped: it is the one item the dissolve
 * must not touch.
 */
@Composable
internal fun RowDissolve(
    state: LazyListState,
    enabled: Boolean,
    columnCoordinates: () -> LayoutCoordinates?,
    content: @Composable () -> Unit
) {
    if (!enabled) {
        content()
    } else {
        Box(modifier = Modifier.rowTopDissolve(state, columnCoordinates)) {
            content()
        }
    }
}

@Composable
internal fun Modifier.rowTopDissolve(
    state: LazyListState,
    columnCoordinates: () -> LayoutCoordinates?
): Modifier {
    // This item's own layout coordinates, written by
    // onGloballyPositioned at every placement and read at
    // draw time below: the mask's position comes from the
    // same layout pass that placed the item, so it cannot
    // lag the scroll. Null only before the first layout —
    // a frame in which the mask cannot be positioned yet
    // and, the scroll being at rest then, does not need to
    // be (strength is 0 until the hero has scrolled away).
    var itemCoordinates by remember {
        mutableStateOf<LayoutCoordinates?>(null)
    }
    return this
        .onGloballyPositioned { itemCoordinates = it }
        .graphicsLayer {
            // The layer isolates THIS ITEM's drawing so the
            // DstIn mask below modulates ONLY the item's own
            // alpha — on the shared canvas it would eat the
            // backdrop's alpha too and open a black window
            // exactly where the strip was.
            compositingStrategy = CompositingStrategy.Offscreen
        }
        .drawWithContent {
            drawContent()
            val fadeRangePx = 56.dp.toPx()
            val fadeHeightPx = 96.dp.toPx()
            // 1.12.1 DEAD ZONE (the owner's 1.11.0/1.12.0 box
            // photo — "Hero tv, same this, like nothing
            // changed"): the shipped ramp reached full strength
            // after only 56dp of scroll, but the hero TITLE's
            // top stands at 132dp in the hero item, so after
            // just 36dp of scroll the title entered the 96dp
            // band and by ~90dp of scroll — the hero still
            // substantially on screen, the state the photo
            // shows — its top sat ~42dp deep in the band at
            // strength 1 and melted into the art. The 132dp
            // spacer (1.12.0) fixed only the offset-0 position;
            // the melt reached the title on ANY scroll. In the
            // stage era the title was immune because it was
            // never inside this layer at all. The dead zone
            // restores that immunity for the hero's own travel:
            // strength stays 0 until the hero item's BOTTOM
            // edge has passed the band (scroll offset >= hero
            // height − band height = 448 − 96 = 352dp since
            // the 1.12.2 seat restoration — by then the title,
            // whose bottom is at ~244dp in the fullest hero,
            // has been clear of the band for ~200dp of
            // scroll), then the shipped 56dp ramp runs
            // exactly as before for the rows that follow.
            // (1.12.3: the hero item is content-sized now —
            // its fullest height ≈411dp is below the 448
            // nominal this dead zone is computed from, so
            // the zone still outlasts the hero's travel;
            // the melt's behaviour is unchanged.)
            // Rows' melt behaviour is unchanged: once the hero
            // item has left (index > 0) strength is 1, as
            // shipped.
            val deadZonePx = (HERO_STAGE_SEAT - 96.dp).toPx()
            val strength = when {
                state.firstVisibleItemIndex > 0 -> 1f
                else -> ((state.firstVisibleItemScrollOffset - deadZonePx) / fadeRangePx)
                    .coerceIn(0f, 1f)
            }
            // 1.12.2: the mask is drawn in THIS ITEM's layer,
            // positioned by the item's own offset in the
            // column: the gradient is shifted so the slice of
            // the 96dp band that overlaps this item lands on
            // exactly the pixels the column-wide mask used to
            // reach. DstIn: the destination's alpha is
            // multiplied by the brush's alpha — (1 − strength)
            // at the band's top edge rising to 1 at its
            // bottom — so the item's top melts away and the
            // backdrop art behind the (transparent) column
            // shows through the melted zone. Below the band
            // the gradient clamps to alpha 1: the item is
            // itself, unmodified. Items wholly below the
            // band, or scrolled wholly above the viewport,
            // draw no mask at all.
            val column = columnCoordinates()
            val item = itemCoordinates
            if (strength > 0f && column != null && item != null) {
                val itemTopPx = item.positionInRoot().y -
                    column.positionInRoot().y
                if (itemTopPx < fadeHeightPx &&
                    itemTopPx + size.height > 0f
                ) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 1f - strength),
                                Color.White.copy(alpha = 1f)
                            ),
                            startY = -itemTopPx,
                            endY = fadeHeightPx - itemTopPx
                        ),
                        size = size,
                        blendMode = BlendMode.DstIn
                    )
                }
            }
        }
}

/**
 * The sticky hero title (1.5.0 — the owner's item from the
 * 1.4.0 proof: the fade "works" but the scrolled top is "ugly,
 * no title, black top"). While the hero is scrolled and the
 * fade band is active, the band carries the current hero
 * show's title as a slim sticky title, so the top of the
 * screen names what you're browsing instead of sitting empty
 * black.
 *
 * Mechanism — deliberately the fade's own: the title is
 * PAINTED IN THE DRAW PASS from the same layout values that
 * place the items (visibleItemsInfo), never read into a
 * sibling composable's state. The 1.3.0 fade died exactly in
 * that sibling link under the box's focus-driven scroll; this
 * cannot lose it for the same reason the fade cannot. The
 * title string itself is a composition input (it changes when
 * the hero rotates or focus moves to another poster — the
 * same state the backdrop follows), while the ALPHA is a pure
 * draw-time function of item 0's offset:
 *  - in-ramp: the hero title occupies 220→332dp of the hero
 *    item (the 220dp spacer plus two 56dp lines at 48sp). The
 *    shipped 1.5.0 ramp (in over scroll 200→260dp) ran while
 *    the real title's second line was still mid-band — at
 *    260dp that line sits at column y 16–72dp, directly behind
 *    this title's glyph box — and the owner's box photos show
 *    the two titles doubled, the big one half-stuck behind the
 *    small one. The ramp now starts at 332dp, the scroll at
 *    which the real title's bottom edge passes the viewport
 *    top and its last ink has melted out through the dissolve,
 *    and completes over 32dp: at no scroll position do both
 *    titles carry ink in the band. (One-line titles clear the
 *    top at 276dp and hand over a few dozen dp later — a
 *    mid-gesture gap only, never a doubling.)
 *  - exit: as the hero item's bottom edge crosses the 96dp
 *    band, the sticky fades back out with it — by the time
 *    the rows take over the screen, the band is theirs.
 * At rest the alpha is 0 and nothing is painted — the
 * at-rest screen is pixel-identical to the proofed build.
 *
 * CHAIN ORDER MATTERS (through 1.12.1): this modifier went
 * OUTSIDE (before) heroTopDissolve in the chain, so its
 * drawContent() ran the dissolve first and the title painted
 * OVER the melted zone — inside the chain its own ink would
 * have been masked away by the very dissolve it rode.
 * 1.12.2: the dissolve is per-item now (rowTopDissolve) and
 * no longer rides the column's chain at all — the row items
 * mask themselves inside their own layers before the column
 * composites them, so this title, painted in the column's
 * draw pass after its content, still lands over the melted
 * zone, by construction.
 *
 * 1.8.0 ADDENDUM — the hand-over was by STATE (the settled
 * stage-down state), because the hero was then the fixed stage
 * and its title's geometry no longer existed in the column.
 *
 * 1.11.0 ADDENDUM — the hero is an item of the column again
 * (item 0), so the hand-over is by LAYOUT once more, read at
 * draw time from the same layoutInfo that places the items:
 * the sticky paints only once the hero item's bottom edge has
 * passed the 96dp band plus the 76dp action block (the item
 * not visible, or its bottom at or above that line). Until then the real
 * title is in the band — dissolving through it via
 * heroTopDissolve — and the sticky carries no ink, so at no
 * scroll position do both titles paint. This is not the
 * 1.5.0 ramp: there is no alpha function of the offset here,
 * only a binary read of where the hero item IS, in the same
 * pass that placed it. The paint itself — draw-pass, native
 * canvas, same typeface/size/inset/ellipsize — is unchanged,
 * as is the exit's shape: the sticky yields once the first
 * content row has scrolled past the top (the first visible
 * item's index passing [firstRowIndex]).
 *
 * 1.12.2 NOTE — the hero no longer dissolves through the
 * band (it is out of the layer entirely; see rowTopDissolve),
 * so the hand-over's premise simplifies: until the landmark,
 * the band carries the hero's own unmasked tail; from the
 * landmark, this title. The binary read, the landmark and
 * the exit are untouched — only the seat beneath them grew
 * (406 → 448dp), so the landmark's scroll moved with it
 * (234 → 276dp).
 */
@Composable
internal fun Modifier.heroStickyTitle(
    state: LazyListState,
    enabled: Boolean,
    title: String,
    // The first content row's item index — the sticky's
    // exit landmark (see the KDoc addendum). Defaults to
    // "no exit" for direct compositions.
    firstRowIndex: Int = Int.MAX_VALUE
): Modifier {
    // Painted with the native canvas: this tree's Compose
    // version (ui 1.7.6) carries no DrawScope.drawText, and a
    // one-line draw-time title needs no text-layout machinery
    // — a remembered Paint, ellipsized to the hero column's
    // width, drawn at the band's top inset.
    val paint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            typeface = android.graphics.Typeface.create(
                "sans-serif-medium", android.graphics.Typeface.NORMAL
            )
        }
    }
    return drawWithContent {
        drawContent()
        if (enabled && title.isNotBlank()) {
            // 1.11.0 (the hero is item 0 again — see the KDoc
            // addendum above): the hand-over is a binary read of
            // the hero item's place in THIS pass's layout. The
            // sticky paints only once the hero item's bottom
            // edge has left the 96dp band — before that, the
            // real in-flow title is what the band carries
            // (dissolving as it crosses), and the sticky must
            // not add a second title over it. The EXIT keeps
            // its shape: once the first content row has scrolled
            // past the top (the first visible item is below it),
            // the band belongs to the rows and the sticky stops
            // painting; scroll back and it returns,
            // deterministically.
            val visible = state.layoutInfo.visibleItemsInfo
            val heroItem = visible.firstOrNull { it.index == 0 }
            // The landmark is the hero item's bottom edge
            // passing the band PLUS the action block (76dp:
            // the buttons' 56 + their 20 top padding). The
            // buttons are the hero's last element: once they
            // have crossed the band, nothing of the hero's own
            // naming remains in the readable zone, and the
            // title — bottom-anchored above them — has left it
            // earlier still. (The focus system's computed
            // landing for the first row's first card — ~284dp
            // of scroll at the 406 seat, ~326dp at the 448
            // seat restored in 1.12.2, this landmark moving
            // to 276dp with it — sits past this landmark, so
            // the settled scrolled state is always named.)
            val heroOutOfBand = heroItem == null ||
                heroItem.offset + heroItem.size <= (96 + 76).dp.toPx()
            val firstVisible = visible.firstOrNull()
            if (heroOutOfBand && firstVisible != null && firstVisible.index <= firstRowIndex) {
                paint.textSize = 22.sp.toPx()
                paint.alpha = 255
                val ellipsized = android.text.TextUtils.ellipsize(
                    title,
                    android.text.TextPaint(paint),
                    size.width * 0.62f,
                    android.text.TextUtils.TruncateAt.END
                ).toString()
                val baseline = 14.dp.toPx() - paint.fontMetrics.top
                drawContext.canvas.nativeCanvas.drawText(
                    ellipsized, 48.dp.toPx(), baseline, paint
                )
            }
        }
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
    firstCardRequester: FocusRequester? = null
) {
    Column {
        SectionTitle(
            text = "Continue Watching",
            isTv = isTv,
            modifier = Modifier.padding(start = sidePad, bottom = 16.dp)
        )
        val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
        if (isTv) {
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = sidePad, end = sidePad)
        ) {
            itemsIndexed(items, key = { _, it -> it.first.id }) { index, (m, p) ->
                PosterCard(
                    media = m,
                    width = cardW,
                    height = cardH,
                    onClick = { onOpen(m.id) },
                    // Home's rows: the focus system's own
                    // bring-into-view is the only scroll driver
                    // (1.9.0, A4).
                    bringIntoViewOnFocus = false,
                    focusRequester = if (index == 0) firstCardRequester else null,
                    progress = if (p.durationMs > 0) (p.positionMs.toFloat() / p.durationMs.toFloat()).coerceIn(0f, 1f) else null,
                    // "Episode N • 12 min left" (1.3.0, C1): the
                    // bar already said "somewhere in the middle";
                    // the words say whether it's a finish-tonight
                    // episode. No time line when the duration is
                    // unknown — the card never guesses.
                    subtitle = "Episode ${p.episode}" +
                        (timeLeftText(p.positionMs, p.durationMs)?.let { "  •  $it" } ?: ""),
                    isTv = isTv,
                    onFocused = { onPosterFocused(m) },
                    onLongClick = { onPosterLongClick(m) },
                    modifier = if (isTv) Modifier.tvRestoreFocus(m.id) else Modifier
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
fun HomeRow(title: String, items: List<Media>, cardW: androidx.compose.ui.unit.Dp, cardH: androidx.compose.ui.unit.Dp, sidePad: androidx.compose.ui.unit.Dp, isTv: Boolean, onOpenDetails: (Int) -> Unit, onPosterFocused: (Media) -> Unit = {}, onPosterLongClick: (Media) -> Unit = {}, firstCardRequester: FocusRequester? = null) {
    Column {
        SectionTitle(
            text = title,
            isTv = isTv,
            modifier = Modifier.padding(start = sidePad, bottom = 16.dp)
        )
        val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = sidePad, end = sidePad)
        ) {
            itemsIndexed(items, key = { _, it -> it.id }) { index, m ->
                PosterCard(
                    media = m,
                    width = cardW,
                    height = cardH,
                    onClick = { onOpenDetails(m.id) },
                    // Home's rows: the focus system's own
                    // bring-into-view is the only scroll driver
                    // (1.9.0, A4).
                    bringIntoViewOnFocus = false,
                    focusRequester = if (index == 0) firstCardRequester else null,
                    isTv = isTv,
                    onFocused = { onPosterFocused(m) },
                    onLongClick = { onPosterLongClick(m) },
                    modifier = if (isTv) Modifier.tvRestoreFocus(m.id) else Modifier
                )
            }
        }
    }
}
