package com.xanyme.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.LibraryStore
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.ui.components.ErrorView
import com.xanyme.app.ui.components.FocusedStop
import com.xanyme.app.ui.components.HomeBackdropState
import com.xanyme.app.ui.components.LoadingRow
import com.xanyme.app.ui.components.PosterActionsDialog
import com.xanyme.app.ui.components.PosterCard
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.components.TvNavBar
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvPackFocusRing
import com.xanyme.app.ui.components.tvRestoreFocus
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.SurfaceDark
import com.xanyme.app.ui.theme.TextSecondary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * The defensive focus link (1.13.0, kept in 1.14.0): an
 * explicit D-pad target for one direction, applied only
 * when the target exists. The TV Home's bands are
 * separate subtrees of one Box; these links make the
 * crossings between them explicit instead of leaving
 * them to traversal-order luck (the 1.9.0 lesson — see
 * the wiring account in TvHomeScreen). A null target is
 * a no-op, so a link can never point at a node that
 * isn't composed.
 */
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

/**
 * Home (1.14.0 — THE PACK HOME): the TV face is a 100% copy of
 * the approved Crunchyroll-style pack, rebuilt on the engine
 * (see CRUNCHYROLL-HOME-SPEC-140.md). The Home column owns
 * the full W x H canvas from y=0 in three bands — the pack
 * nav (TvNavBar), the hero (TvHero), the rows viewport
 * (TvRows) — over the root backdrop MainActivity composes
 * (FullBleedBackdrop, art + scrims only — the uniform veil
 * moved into TvHero's band; the nav's glass is in
 * TvNavBar). The phone face is ONE LazyColumn exactly as
 * shipped — the moving pager hero first, the shared rows
 * after — and is untouched by this build except that Top
 * Rated leaves Home entirely (spec §4.2/§10: the load, the
 * seam and the row are gone on BOTH faces) and the hero
 * state moved into TvHomeScreen (the phone never read it).
 *
 * HISTORY (the fixed stage is gone): 1.13.0–1.13.3 built the
 * TV face as a fixed stage (HERO_STAGE_*) over a LazyColumn
 * window, with the first row's heading in the stage's bottom
 * edge and a bottom-edge fade. Every one of those constants,
 * the stage block, the window, the fade and the stage's own
 * focus hook are deleted in 1.14.0 — the pack's three bands
 * replace them, and the rows translate in their own viewport
 * instead of scrolling. The sentences in the notes below
 * that describe the stage, its seat, the sticky and the
 * dissolve are history. The kept behaviours stand: the
 * all-sources-down banner, the update notice, the opening
 * Play claim, the focus links, the My List toggle, poster
 * long-press actions, Diagnostics plain-words recording,
 * the hero floor.
 *
 * The load effects below feed BOTH faces: the three
 * catalogue lists (Trending, Top Airing, Popular This
 * Season) and Continue Watching. The TV face adds its own
 * local first-frame join (Room progress + library) inside
 * TvHomeScreen; the phone keeps the shipped grey loading
 * box while the lists settle.
 */
@Composable
fun HomeScreen(
    isTv: Boolean,
    db: AppDatabase,
    onOpenDetails: (Int) -> Unit,
    onPlay: (Int, Int) -> Unit,
    onBrowseGenre: (String?) -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    // The TV Home's own route identity, for the pack nav
    // (1.14.0, spec §2.1): MainActivity passes
    // currentRouteBase and its navigate lambda; TvNavBar
    // highlights the matching tab and navigates through
    // onNavigate. Defaults keep the gates' direct
    // compositions (which never navigate) compiling.
    selectedRoute: String = "home",
    onNavigate: (String) -> Unit = {},
    // 1.8.0 AniList seam (the hero gate's cost, HERO-TITLE-
    // RESEARCH §5.3.1): the list loads are injectable so the
    // REAL HomeScreen composable can be composed in a gate with
    // fixture data (HeroStageContractTest). The defaults are
    // exactly the production calls, in the production shapes —
    // MainActivity passes none of these and production
    // behaviour is unchanged in effect. Top Rated's seam is
    // GONE in 1.14.0 (spec §4.2): the load, the state and
    // the row leave Home on both faces.
    loadTrending: suspend () -> List<Media> = { AniListApi.trending(1, 12) },
    loadTopAiring: suspend () -> List<Media> = { AniListApi.topAiring(1, 12) },
    loadPopularSeason: suspend () -> List<Media> = { AniListApi.popularThisSeason(1, 12) },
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
    var trending by remember { mutableStateOf<List<Media>>(emptyList()) }
    var topAiring by remember { mutableStateOf<List<Media>>(emptyList()) }
    var popularSeason by remember { mutableStateOf<List<Media>>(emptyList()) }
    var continueItems by remember { mutableStateOf<List<Pair<Media, WatchProgress>>>(emptyList()) }
    // Whether the Continue Watching network load has settled
    // (1.14.0): TvHomeScreen needs it to tell a still-loading
    // CW row (skeleton) from a genuinely empty one.
    var cwLoaded by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    // Bumped by the error retry so the load effect actually reloads.
    var reloadKey by remember { mutableStateOf(0) }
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
                trending = t.await()
                topAiring = a.await()
                popularSeason = s.await()
            }
            error = trending.isEmpty() && topAiring.isEmpty() && popularSeason.isEmpty()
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
        cwLoaded = false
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
        cwLoaded = true
    }

    // The phone cards' size (1.13.3, the owner's word on
    // 1.13.2's box photo — "very big posters, not good
    // seeing on tv"): 120x180, the phone rows' proven size
    // and the shipped 2:3 aspect. The TV face no longer
    // uses these — its poster size comes from the engine
    // (HomeLayout) — but the phone rows still do.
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

    // The phone's loading box (shipped): while the lists
    // settle the phone shows the grey hero skeleton + a
    // skeleton row. The TV face does NOT take this branch
    // (1.14.0, spec §5.2): its frame paints from the local
    // join immediately (case A) or its own loading face
    // (case B) — the lists settling never hides frame one.
    if (!tv && loading) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = sidePad)
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(12.dp)).background(com.xanyme.app.ui.theme.SurfaceFill))
            Spacer(modifier = Modifier.height(32.dp))
            LoadingRow(cardW, cardH)
        }
        return
    }
    if (!tv && error) {
        ErrorView("Couldn't load anime. Check your connection.") { reloadKey++ }
        return
    }

    // The phone column's scroll state (the phone Home is one
    // LazyColumn, as shipped — 1.13.0 changes the TV face
    // only). Declared unconditionally: a remember inside the
    // phone branch would be a conditional hook call.
    val listState = rememberLazyListState()

    val scope = rememberCoroutineScope()
    Box(modifier = Modifier.fillMaxSize()) {
        // No backdrop here since 1.2.0 — it lives at the app root
        // (MainActivity) so it can fill the whole screen; this
        // screen only publishes the hero and lays its content
        // over the root layer.
        // NO root key handler (1.11.0, kept): the 1.8.0/1.9.0
        // handler that intercepted Up/Down at the stage boundary
        // stays deleted. Every crossing on the TV face is steered
        // by the explicit focus links (see TvHomeScreen), never
        // by a key machine.
        if (tv) {
            TvHomeScreen(
                db = db,
                selectedRoute = selectedRoute,
                onNavigate = onNavigate,
                onOpenDetails = onOpenDetails,
                onPlay = onPlay,
                onOpenDiagnostics = onOpenDiagnostics,
                trending = trending,
                topAiring = topAiring,
                popularSeason = popularSeason,
                continueItems = continueItems,
                cwLoaded = cwLoaded,
                loading = loading,
                error = error,
                onRetry = { reloadKey++ },
                allSourcesDown = allSourcesDown,
                updateAvailable = updateAvailable,
                updateCurrentLabel = com.xanyme.app.data.UpdateNotice.currentVersion(noticeContext),
                onDismissUpdate = {
                    com.xanyme.app.data.UpdateNotice.dismiss(noticeContext, updateAvailable!!)
                    updateAvailable = null
                },
                dialogOpen = actionMedia != null,
                onPosterLongClick = { m, fromCw ->
                    actionMedia = m; actionFromCw = fromCw
                }
            )
        } else {
            // The phone Home: ONE LazyColumn, exactly as
            // shipped — the moving pager hero is its first
            // item and the shared rows follow. 1.13.0 does not
            // touch the phone face; 1.14.0 touches it only
            // where Top Rated leaves (see homeRowsItems).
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
                    onOpenDiagnostics = onOpenDiagnostics,
                    onDismissUpdate = {
                        com.xanyme.app.data.UpdateNotice.dismiss(noticeContext, updateAvailable!!)
                        updateAvailable = null
                    },
                    onOpenDetails = onOpenDetails,
                    onPosterLongClick = { m, fromCw ->
                        actionMedia = m; actionFromCw = fromCw
                    }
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
 * The TV Home (1.14.0, spec §2–§6): three bands over the
 * root backdrop — TvNavBar, TvHero, TvRows — sized by the
 * engine (HomeLayout) from the real canvas. No TopBar, no
 * LazyColumn, no stage, no window fade. ONE focus world:
 * every crossing is an explicit focus link between
 * always-composed nodes; nothing here ever REQUESTS focus
 * for a crossing — the only request on Home is the opening
 * Play claim below.
 *
 * Focus memory (1.13.0, kept): when the viewer opens a
 * show and comes back, focus returns to the poster they
 * came from (tvRestoreFocus on the cards) instead of
 * resetting to the top; the claim stays disarmed and
 * rotation stays stopped on that return.
 *
 * The shared focus-gain hook (spec §3.3/§6) is the ONLY
 * focus hook on Home: nav tabs, hero buttons, banner,
 * notice and posters all report through it, in source
 * order — (1) the viewer's first move stops rotation,
 * (2) a hero button stands the opening claim down,
 * (3) the stop is recorded. The hero Box's separate
 * stand-down hook (1.13.3) is deleted with the stage.
 */
@Composable
private fun TvHomeScreen(
    db: AppDatabase,
    selectedRoute: String,
    onNavigate: (String) -> Unit,
    onOpenDetails: (Int) -> Unit,
    onPlay: (Int, Int) -> Unit,
    onOpenDiagnostics: () -> Unit,
    trending: List<Media>,
    topAiring: List<Media>,
    popularSeason: List<Media>,
    continueItems: List<Pair<Media, WatchProgress>>,
    cwLoaded: Boolean,
    loading: Boolean,
    error: Boolean,
    onRetry: () -> Unit,
    allSourcesDown: Boolean,
    updateAvailable: String?,
    updateCurrentLabel: String,
    onDismissUpdate: () -> Unit,
    dialogOpen: Boolean,
    // Poster long-press (1.14.0): TvHomeScreen owns no
    // dialog — the press reports up to HomeScreen, whose
    // PosterActionsDialog is the one surface for both
    // faces (the same seam the phone rows use).
    onPosterLongClick: (Media, Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    // The nav's eight requesters (1.14.0, spec §2.1): tabs
    // 0..5 in TOP_NAV order, then search (6) and profile (7).
    // Held here so the hero and the head blocks can link
    // Up to the nav; TvNavBar takes them and wires them.
    val navRequesters = remember { List(8) { FocusRequester() } }
    // The hero's five button requesters, in the pack's
    // button order: Prev, Play, Next, My List, More Info.
    // Held here so the opening claim, the head blocks and
    // Back can address them; TvHero takes them and wires
    // them to the buttons.
    val heroRequesters = remember { List(5) { FocusRequester() } }
    // The head blocks' requesters (banner / notice), held
    // here so the hero and the first row can link to them.
    val bannerRequester = remember { FocusRequester() }
    val noticeRequester = remember { FocusRequester() }
    // The first poster's entry requester (1.13.0 entry
    // memory, kept): the first row reports the requester
    // of the card that last held focus, so Down re-enters
    // the row where the viewer left it.
    var firstRowEntryRequester by remember { mutableStateOf<FocusRequester?>(null) }

    // The hero's show (1.14.0): ONE state drives both the
    // hero block and the full-bleed backdrop. A poster's
    // focus callback writes it directly, auto-advance
    // writes it, and the hero buttons walk it — no
    // intermediate state, no debounce. The floor is the
    // first show of the fullest list (see below).
    var heroMedia by remember { mutableStateOf<Media?>(null) }
    // Auto-advance (1.14.0, spec §3.3 — RETURNED after
    // 1.9.0 removed it for fighting focus): the hero
    // rotates through Trending every ~8 s until the
    // viewer's first move, which stops it permanently for
    // this visit. It also starts stopped on a Details
    // return (lastDetailsId set — see the R3-N1 note in
    // spec §3.3: rotationStopped inherits lastDetailsId's
    // cross-screen staleness, one visit's loss of
    // auto-advance, self-healing — the same staleness as
    // the opening claim in 1.13.3).
    var rotationStopped by remember { mutableStateOf(TvFocusMemory.lastDetailsId != null) }
    // The opening Play claim (1.11.0 shape, kept): armed
    // once per visit, never on a Details return.
    var playClaimArmed by remember { mutableStateOf(TvFocusMemory.lastDetailsId == null) }
    // The focused stop, for the rows viewport's active
    // block and for Back (spec §6). Written ONLY by the
    // shared hook below — never by a key handler.
    var focusedStop by remember { mutableStateOf(FocusedStop.None) }
    // The hero button that last held focus (1.13.0
    // heroMem, kept): Down from the head blocks returns
    // to this button, never to a default. Play (1) is
    // the opening value.
    var heroMem by remember { mutableStateOf(1) }

    // The local first frame (1.14.0, spec §5.2): a Room
    // join — recent progress, one entry per show, the
    // library row per id — painted the moment Home opens,
    // before any network list lands. The partial Media it
    // builds carries only what Room knows (id, title,
    // cover); everything else is null, and the hero that
    // paints from it shows the cover art as its backdrop
    // (the banner is not stored locally — a compromise
    // the box judges; the fallback is the loading lockup
    // if it reads badly). localLoaded keeps a face flash
    // out of the picture while the join is in flight.
    var localContinueItems by remember { mutableStateOf<List<Pair<Media, WatchProgress>>>(emptyList()) }
    var localLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val recent = try {
            db.progress().recent()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        val picks = recent.distinctBy { it.mediaId }.take(10)
        val joined = mutableListOf<Pair<Media, WatchProgress>>()
        for (p in picks) {
            val entry = try {
                db.library().get(p.mediaId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (entry != null) {
                joined += Media(
                    id = entry.mediaId,
                    title = MediaTitle(english = entry.title),
                    coverImage = CoverImage(large = entry.coverUrl)
                ) to p
            }
        }
        localContinueItems = joined
        localLoaded = true
    }
    val localHero = localContinueItems.firstOrNull()?.first
    val hasLocalContent = localHero != null || localContinueItems.isNotEmpty()

    // The hero's floor (1.13.0, kept; Top Rated gone in
    // 1.14.0): the focused / rotating show, else the
    // local hero, else the first show of the fullest list.
    val hero = heroMedia ?: localHero
        ?: trending.firstOrNull()
        ?: topAiring.firstOrNull()
        ?: popularSeason.firstOrNull()

    // Publish the hero to the app-root backdrop layer
    // (1.2.0, hygiene item 9): MainActivity composes
    // FullBleedBackdrop at the screen's ROOT — behind the
    // top nav and every content row, sized by the screen
    // itself.
    LaunchedEffect(hero?.id, hero?.bannerImage, hero?.coverUrl()) {
        HomeBackdropState.media = hero
    }

    // My List state for the hero's show, re-checked whenever it changes.
    var heroInList by remember { mutableStateOf(false) }
    LaunchedEffect(hero?.id) {
        heroInList = hero?.let { db.library().get(it.id) != null } ?: false
    }

    // The opening Play claim (1.11.0 shape): claim-until-
    // confirmed, armed once per visit (never on a Details
    // return — TvFocusMemory carries that), stood down by
    // the shared focus hook when focus arrives anywhere on
    // Home. The effect is ALSO keyed on the hero's
    // presence: at screen entry the hero has not loaded,
    // Play is not composed, and a claim that burns its 90
    // frames before the hero lands would leave Home
    // focusless on a slow connection — the keying re-runs
    // the claim the moment the hero appears, while the
    // stand-down means a hero CHANGE under a focused user
    // can never re-fire it.
    LaunchedEffect(playClaimArmed, hero != null) {
        if (playClaimArmed && hero != null) {
            var delivered = false
            var attempts = 0
            while (!delivered && attempts < 90) {
                delivered = try {
                    heroRequesters[1].requestFocus()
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

    // Retarget (1.14.0, spec §5.2): when the lists land,
    // an unfocused hero takes trending[0] — the floor
    // moves from the local hero to the network hero. The
    // guard keeps a focused hero (a poster the viewer
    // already landed on) from being overridden.
    LaunchedEffect(trending) {
        if (heroMedia == null && trending.isNotEmpty()) heroMedia = trending.first()
    }

    // Auto-advance (1.14.0, spec §3.3): every ~8 s the
    // hero walks Trending with wrap-around, while the
    // lists have settled, rotation is not stopped, and
    // there is more than one title to walk. The re-check
    // before every advance is the 1.9.0 lesson: a stop
    // that lands mid-countdown must not fire one more
    // advance. A hero that is no longer in Trending
    // (a list reload) restarts from trending[0].
    LaunchedEffect(trending, rotationStopped, loading) {
        if (loading || rotationStopped || trending.size <= 1) return@LaunchedEffect
        while (true) {
            delay(8_000)
            if (rotationStopped || loading || trending.size <= 1) break
            val idx = trending.indexOfFirst { it.id == heroMedia?.id }
            heroMedia = if (idx < 0) trending[0] else trending[(idx + 1) % trending.size]
        }
    }

    // The viewer's first move (spec §3.3): the first
    // D-pad move anywhere on Home stops rotation for
    // this visit — but never while the opening claim is
    // still armed (the claim's own focus delivery is not
    // a viewer move).
    fun onViewerFirstMove() {
        if (!playClaimArmed) rotationStopped = true
    }

    // THE shared focus-gain hook (spec §3.3/§6): the ONLY
    // focus hook on Home. Every focusable stop on the
    // screen reports through it, in source order: (1) the
    // viewer's first move stops rotation, (2) a hero
    // button stands the opening claim down and records
    // itself as the hero's memory, (3) the stop is
    // recorded for the rows viewport and Back. Applied
    // as a Modifier extension so each stop wires it into
    // its own chain.
    val stopHook: Modifier.(FocusedStop) -> Modifier = { stop ->
        this.onFocusChanged { state ->
            if (state.isFocused) {
                onViewerFirstMove()
                if (stop == FocusedStop.HeroPrev || stop == FocusedStop.HeroPlay ||
                    stop == FocusedStop.HeroNext || stop == FocusedStop.HeroMyList ||
                    stop == FocusedStop.HeroMoreInfo
                ) {
                    playClaimArmed = false
                    heroMem = when (stop) {
                        FocusedStop.HeroPrev -> 0
                        FocusedStop.HeroPlay -> 1
                        FocusedStop.HeroNext -> 2
                        FocusedStop.HeroMyList -> 3
                        FocusedStop.HeroMoreInfo -> 4
                        else -> heroMem
                    }
                }
                focusedStop = stop
            }
        }
    }

    // The TV focus wiring (1.13.0, kept in shape; the
    // stage's playRequester is now heroRequesters[1]):
    //  - DOWN from any hero button lands on the rows
    //    viewport's FIRST focusable, in the viewport's own
    //    order: the all-sources-down banner's Diagnostics
    //    button if it is composed, else the update notice's
    //    Dismiss if it is composed, else the first poster
    //    row's entry card (heroDownTarget, handed to
    //    TvHero as its buttons' down link).
    //  - The first poster row REMEMBERS its entry card:
    //    the row reports the requester of the card that
    //    last held focus (its first card before any focus)
    //    through onFirstRowEntry, so Down re-enters the row
    //    where the viewer left it.
    //  - UP from the first poster row's cards walks the
    //    same chain back (notice, then banner, then the
    //    hero button the viewer last used — heroMem, not
    //    a default Play); the banner's and notice's own
    //    buttons carry the matching up/down links, so no
    //    press in the chain is ever left to traversal luck.
    //  - Every link is applied ONLY while its target is
    //    composed (focusLink with a null target is a no-op),
    //    so a link can never point at a detached requester.
    //  - Nothing here ever REQUESTS focus for a crossing:
    //    the links steer the focus system's own search,
    //    they do not move focus themselves. The one request
    //    on Home remains the opening Play claim above.
    //  - Next/Prev cannot strand focus: the five stops are
    //    a stable subtree outside any content keyed on the
    //    show — a show change recomposes text and art
    //    around nodes that never die, so focus stays on the
    //    pressed button.
    val heroDownTarget: FocusRequester? = when {
        allSourcesDown -> bannerRequester
        updateAvailable != null -> noticeRequester
        else -> firstRowEntryRequester
    }
    val firstRowUpTarget: FocusRequester = when {
        updateAvailable != null -> noticeRequester
        allSourcesDown -> bannerRequester
        else -> heroRequesters[heroMem]
    }
    val bannerDownTarget: FocusRequester? = when {
        updateAvailable != null -> noticeRequester
        else -> firstRowEntryRequester
    }
    val noticeUpTarget: FocusRequester =
        if (allSourcesDown) bannerRequester else heroRequesters[heroMem]

    // Back (1.14.0, spec §6): from anywhere on Home,
    // Back returns focus to Play — EXCEPT on Play itself
    // (disabled there, so Back exits Home as the system
    // default) and while the poster-actions dialog is
    // open (the dialog dismisses first). The hero memory
    // is reset to Play (1) so the next Up from the rows
    // lands where Back just put the viewer.
    BackHandler(enabled = !dialogOpen && focusedStop != FocusedStop.HeroPlay) {
        heroMem = 1
        heroRequesters[1].requestFocus()
    }

    // Continue Watching, network first, local while it
    // loads (spec §5.2): the row's cards are the network
    // items once they land, the local join's cards before
    // that — the row never waits for the network to show.
    val cwItems = if (cwLoaded) continueItems else localContinueItems

    // The loading face (1.14.0, spec §5.1): case A — local
    // content — paints the frame immediately, no face at
    // all. Case B — a fresh install with nothing local —
    // shows the lockup face until the first list lands
    // AND 2 s have passed since the face first painted,
    // then a 450 ms crossfade out. The face never hides
    // frame one: the content sits under it at alpha 0 and
    // crossfades in as the face lifts.
    var faceFirstPaintedAt by remember { mutableStateOf<Long?>(null) }
    var faceGone by remember { mutableStateOf(false) }
    val showFace = localLoaded && !hasLocalContent && !faceGone
    var faceFading by remember { mutableStateOf(false) }
    LaunchedEffect(showFace) {
        if (showFace && faceFirstPaintedAt == null) {
            faceFirstPaintedAt = System.currentTimeMillis()
        }
    }
    LaunchedEffect(showFace, loading) {
        if (showFace && !loading) {
            val waited = System.currentTimeMillis() - (faceFirstPaintedAt ?: 0L)
            if (waited < 2_000) delay(2_000 - waited)
            faceFading = true
            delay(450)
            faceGone = true
        }
    }
    val faceAlpha by animateFloatAsState(
        targetValue = if (faceFading) 0f else 1f,
        animationSpec = tween(durationMillis = 450),
        label = "homeFaceAlpha"
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (!showFace || faceFading) 1f else 0f,
        animationSpec = tween(durationMillis = 450),
        label = "homeContentAlpha"
    )

    // Error (1.14.0, spec §5.2 — a judgment call, not spec
    // text): with no local frame at all, the shipped
    // ErrorView with its retry stands in for the bands.
    // With local content, the local frame stands and the
    // empty catalogue rows simply don't render — the spec
    // defines no error line there.
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val L = remember(maxWidth, maxHeight) { HomeLayout.compute(maxWidth, maxHeight) }
        if (error && !hasLocalContent) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                ErrorView("Couldn't load anime. Check your connection.") { onRetry() }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = contentAlpha }
            ) {
                TvNavBar(
                    L = L,
                    selectedRoute = selectedRoute,
                    onNavigate = onNavigate,
                    navRequesters = navRequesters,
                    heroMemRequester = heroRequesters[heroMem],
                    stopHook = stopHook
                )
                if (hero != null) {
                    val h = hero
                    TvHero(
                        media = h,
                        L = L,
                        inList = heroInList,
                        onPlay = { onPlay(h.id, 1) },
                        onMoreInfo = { onOpenDetails(h.id) },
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
                        onPrevious = if (trending.size > 1) {
                            {
                                val idx = trending.indexOfFirst { it.id == h.id }.coerceAtLeast(0)
                                heroMedia = trending[(idx - 1 + trending.size) % trending.size]
                            }
                        } else {
                            null
                        },
                        onNext = if (trending.size > 1) {
                            {
                                val idx = trending.indexOfFirst { it.id == h.id }.coerceAtLeast(0)
                                heroMedia = trending[(idx + 1) % trending.size]
                            }
                        } else {
                            null
                        },
                        heroRequesters = heroRequesters,
                        heroDownTarget = heroDownTarget,
                        navHomeRequester = navRequesters[0],
                        stopHook = stopHook
                    )
                } else {
                    // No show anywhere yet: the hero band
                    // keeps its engine height so the rows
                    // viewport never shifts when the hero
                    // lands.
                    Box(modifier = Modifier.fillMaxWidth().height(L.heroH))
                }
                TvRows(
                    L = L,
                    cwItems = cwItems,
                    cwLoaded = cwLoaded,
                    localLoaded = localLoaded,
                    topAiring = topAiring,
                    trending = trending,
                    popularSeason = popularSeason,
                    loading = loading,
                    allSourcesDown = allSourcesDown,
                    updateAvailable = updateAvailable,
                    updateCurrentLabel = updateCurrentLabel,
                    onOpenDiagnostics = onOpenDiagnostics,
                    onDismissUpdate = onDismissUpdate,
                    onOpenDetails = onOpenDetails,
                    onPosterFocused = { heroMedia = it },
                    onPosterLongClick = onPosterLongClick,
                    bannerRequester = bannerRequester,
                    noticeRequester = noticeRequester,
                    bannerDownTarget = bannerDownTarget,
                    noticeUpTarget = noticeUpTarget,
                    firstRowUpTarget = firstRowUpTarget,
                    heroMemRequester = heroRequesters[heroMem],
                    firstRowEntryRequester = firstRowEntryRequester,
                    onFirstRowEntry = { firstRowEntryRequester = it },
                    focusedStop = focusedStop,
                    stopHook = stopHook
                )
            }
            if (showFace) {
                TvHomeLoading(
                    L = L,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = faceAlpha }
                )
            }
        }
    }
}


/**
 * The pack hero (1.14.0, spec §3): the show's title,
 * meta, synopsis and five action pills, bottom-anchored
 * in the engine's hero band over the root backdrop.
 * Nothing in it animates on a show change — text cuts
 * instantly; the backdrop's Crossfade is the only
 * motion on Home. The five buttons are a stable subtree
 * outside any content keyed on the show (1.11.0), so a
 * show change can never dispose a focused stop.
 *
 * The veils are the pack's own, band-scoped: a
 * horizontal veil (left 42% → 0), a vertical veil
 * (bottom 55% → 0 over the bottom 45% of the band),
 * and the uniform veil layer reading
 * HomeBackdropState.veilTarget on its own 400 ms tween
 * (the same signal FullBleedBackdrop measures — the
 * hero's band gets the bright-art wash the backdrop
 * gets, so the text column never reads thinner than
 * the backdrop's own treatment). The root backdrop's
 * left/bottom scrims (FullBleedBackdrop) still stand
 * under these — the hero's veils are additional, in
 * the hero's band only.
 *
 * [heroRequesters] is null in the gates' direct
 * compositions (they claim Play through
 * [claimInitialFocus] instead, the FullBleedHero seam
 * kept); TvHomeScreen passes its five.
 */
@Composable
fun TvHero(
    media: Media,
    L: HomeLayout,
    inList: Boolean,
    onPlay: () -> Unit,
    onMoreInfo: () -> Unit,
    onToggleList: () -> Unit,
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    heroRequesters: List<FocusRequester>? = null,
    heroDownTarget: FocusRequester? = null,
    navHomeRequester: FocusRequester? = null,
    stopHook: (Modifier.(FocusedStop) -> Modifier)? = null,
    claimInitialFocus: Boolean = false,
    onInitialFocusClaimed: () -> Unit = {}
) {
    val t = L.t
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val title = media.titleText()
    // The title fit (spec §3.2, the pack's fitTitle):
    // a MEASUREMENT, not a recomposition loop — the
    // size steps down 0.5dp from the engine's start
    // size until the title fits in 2 lines at 0.97 of
    // the hero column, and never below 0.7x the floor.
    // Remembered per title + column: a show change
    // re-measures once, recomposition never does.
    val titleSize = remember(title, L.heroCol, measurer) {
        fitHeroTitleSize(
            text = title,
            heroColPx = with(density) { L.heroCol.roundToPx() },
            startSize = t.heroTitleMax.value.sp,
            floorSize = t.heroTitleMin.value.sp,
            measurer = measurer
        )
    }
    val veilTarget = HomeBackdropState.veilTarget
    val veil by animateFloatAsState(
        targetValue = veilTarget,
        animationSpec = tween(durationMillis = 400),
        label = "heroVeil"
    )
    // Play's own requester (1.9.0, A5): held here so the
    // direct-composition claim seam works without
    // TvHomeScreen; the production claim uses the same
    // node through heroRequesters[1].
    val internalPlayRequester = remember { FocusRequester() }
    if (claimInitialFocus) {
        LaunchedEffect(Unit) {
            runCatching { internalPlayRequester.requestFocus() }
            onInitialFocusClaimed()
        }
    }
    val meta = heroMetaAnnotated(media)
    val synopsis = media.description?.trim().orEmpty()

    Box(modifier = Modifier.fillMaxWidth().height(L.heroH)) {
        // The uniform veil layer (band-scoped): the
        // bright-art wash, over the art, under the
        // pack's own veils.
        if (veil > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = veil))
            )
        }
        // The pack's horizontal veil: left 42% fading
        // to transparent at the band's right edge.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.42f),
                            1f to Color.Transparent
                        )
                    )
                )
        )
        // The pack's vertical veil: transparent above
        // the bottom 45% of the band, 55% black at the
        // band's bottom edge.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.55f)
                        )
                    )
                )
        )
        // The content: bottom-anchored, so a one-line
        // title's slack goes ABOVE it (the pack's
        // answer to "what moves below the title" —
        // nothing: meta, synopsis and buttons never
        // move).
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomStart
        ) {
            Column(
                modifier = Modifier
                    .padding(start = t.side, bottom = t.heroPadBottom)
                    .width(L.heroCol)
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = titleSize,
                    lineHeight = titleSize * 1.1f,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    // NO ellipsis ever — a title that
                    // overflows two lines steps down
                    // (see fitHeroTitleSize above) before
                    // ever truncating.
                    overflow = TextOverflow.Clip,
                    style = TextStyle(
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.55f),
                            offset = androidx.compose.ui.geometry.Offset(0f, 2f),
                            blurRadius = 18f
                        )
                    )
                )
                Spacer(modifier = Modifier.height(t.heroGapA))
                // The meta line in a FIXED-HEIGHT box
                // (one line at the engine's meta size):
                // an absent meta leaves the gap exactly
                // where a present one would be.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(t.heroMeta * 1.4f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (meta.text.isNotEmpty()) {
                        Text(
                            text = meta,
                            fontSize = t.heroMeta.value.sp,
                            lineHeight = (t.heroMeta * 1.4f).value.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(t.heroGapB))
                // The synopsis in a FIXED-HEIGHT box (two
                // lines at the engine's synopsis size): an
                // absent synopsis leaves the buttons exactly
                // where a present one would.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(t.heroSyn * 1.4f * 2f),
                    contentAlignment = Alignment.TopStart
                ) {
                    if (synopsis.isNotBlank()) {
                        Text(
                            text = synopsis,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = t.heroSyn.value.sp,
                            lineHeight = (t.heroSyn * 1.4f).value.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(t.heroGapC))
                Row(horizontalArrangement = Arrangement.spacedBy(t.heroBtnGap)) {
                    if (onPrevious != null) {
                        HeroPillButton(
                            icon = Icons.Filled.ChevronLeft,
                            label = "Prev",
                            L = L,
                            primary = false,
                            requester = heroRequesters?.getOrNull(0),
                            upTarget = navHomeRequester,
                            downTarget = heroDownTarget,
                            stop = FocusedStop.HeroPrev,
                            stopHook = stopHook,
                            onClick = onPrevious
                        )
                    }
                    HeroPillButton(
                        icon = Icons.Filled.PlayArrow,
                        label = "Play",
                        L = L,
                        primary = true,
                        requester = heroRequesters?.getOrNull(1) ?: internalPlayRequester,
                        upTarget = navHomeRequester,
                        downTarget = heroDownTarget,
                        stop = FocusedStop.HeroPlay,
                        stopHook = stopHook,
                        onClick = onPlay
                    )
                    if (onNext != null) {
                        HeroPillButton(
                            icon = Icons.Filled.ChevronRight,
                            label = "Next",
                            L = L,
                            primary = false,
                            requester = heroRequesters?.getOrNull(2),
                            upTarget = navHomeRequester,
                            downTarget = heroDownTarget,
                            stop = FocusedStop.HeroNext,
                            stopHook = stopHook,
                            onClick = onNext
                        )
                    }
                    HeroPillButton(
                        icon = if (inList) Icons.Filled.Check else Icons.Filled.Add,
                        label = if (inList) "In My List" else "My List",
                        L = L,
                        primary = false,
                        requester = heroRequesters?.getOrNull(3),
                        upTarget = navHomeRequester,
                        downTarget = heroDownTarget,
                        stop = FocusedStop.HeroMyList,
                        stopHook = stopHook,
                        onClick = onToggleList
                    )
                    HeroPillButton(
                        icon = Icons.Filled.Info,
                        label = "More Info",
                        L = L,
                        primary = false,
                        requester = heroRequesters?.getOrNull(4),
                        upTarget = navHomeRequester,
                        downTarget = heroDownTarget,
                        stop = FocusedStop.HeroMoreInfo,
                        stopHook = stopHook,
                        onClick = onMoreInfo
                    )
                }
            }
        }
    }
}

/**
 * One hero pill (1.14.0, spec §3.1): the pack's pill —
 * white 17% fill, 1dp white 22% border, white 88% label
 * and icon at the engine's button size; focused it goes
 * solid white with a black label, the pack ring and the
 * 1.06 scale. Play is the primary: solid white at rest
 * with a black label.
 */
@Composable
private fun HeroPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    L: HomeLayout,
    primary: Boolean,
    requester: FocusRequester?,
    upTarget: FocusRequester?,
    downTarget: FocusRequester?,
    stop: FocusedStop,
    stopHook: (Modifier.(FocusedStop) -> Modifier)?,
    onClick: () -> Unit
) {
    val t = L.t
    var focused by remember { mutableStateOf(false) }
    // The pack's 1.06 scale, animated (140 ms) like the
    // poster card's — the ring helper below contributes
    // the ring alone (focusedScale = 1f).
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.06f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "pillScale"
    )
    val btnH = t.heroBtnH
    val btnPad = if (primary) t.heroBtnPad * 1.35f else t.heroBtnPad
    val btnF = t.heroBtnF
    val shape = CircleShape
    Box(
        modifier = Modifier
            .height(btnH)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(
                if (primary) Color.White
                else if (focused) Color.White
                else Color.White.copy(alpha = 0.17f)
            )
            .border(
                width = 1.dp,
                color = if (primary || focused) Color.Transparent else Color.White.copy(alpha = 0.22f),
                shape = shape
            )
            .tvPackFocusRing(focused = focused, ring = t.ring, ringOffset = t.ringOffset, shape = shape, focusedScale = 1f)
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .then(stopHook?.invoke(Modifier, stop) ?: Modifier)
            .focusLink(upTarget = upTarget, downTarget = downTarget)
            .clickable(onClick = onClick)
            .onFocusChanged { focused = it.isFocused }
            .padding(horizontal = btnPad),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(btnF * 0.45f)
        ) {
            androidx.compose.material3.Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (primary || focused) Color.Black else Color.White.copy(alpha = 0.88f),
                modifier = Modifier.size(btnF * 1.2f)
            )
            Text(
                text = label,
                color = if (primary || focused) Color.Black else Color.White.copy(alpha = 0.88f),
                fontSize = btnF.value.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

/**
 * The pack's title fit (spec §3.2): step the size down
 * 0.5dp from [startSize] until the title fits in 2 lines
 * at 0.97 of the hero column (the pack's usable width),
 * line height 1.1, Roboto Bold — and never below 0.7x
 * the floor. A MEASUREMENT (TextMeasurer), not a
 * recomposition loop: the size is computed once per
 * title + column and remembered by the caller.
 */
internal fun fitHeroTitleSize(
    text: String,
    heroColPx: Int,
    startSize: androidx.compose.ui.unit.TextUnit,
    floorSize: androidx.compose.ui.unit.TextUnit,
    measurer: androidx.compose.ui.text.TextMeasurer
): androidx.compose.ui.unit.TextUnit {
    val usable = (heroColPx * 0.97f).toInt().coerceAtLeast(1)
    val floor = floorSize.value * 0.7f
    var size = startSize.value
    while (size >= floor) {
        val result = measurer.measure(
            text = text,
            style = TextStyle(
                fontSize = size.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = (size * 1.1f).sp
            ),
            constraints = Constraints(maxWidth = usable),
            maxLines = 2
        )
        if (result.lineCount <= 2 && !result.hasVisualOverflow) return size.sp
        size -= 0.5f
    }
    return floor.sp
}

/**
 * The hero's meta line (spec §3.2): bold white star +
 * score, 55%-white separators, white facts — the same
 * facts as [mediaMetaLine] (the phone's plain string),
 * restyled as an AnnotatedString at the engine's meta
 * size with the engine's meta spacing.
 */
private fun heroMetaAnnotated(media: Media): AnnotatedString {
    val score = media.scoreText()
    val facts = listOfNotNull(
        media.genres?.firstOrNull(),
        media.seasonYear?.toString(),
        media.episodes?.let { "$it episodes" }
    )
    return buildAnnotatedString {
        if (score != null) {
            withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) {
                append("★ $score")
            }
        }
        val separator = " · "
        for ((index, fact) in facts.withIndex()) {
            if (score != null || index > 0) {
                withStyle(SpanStyle(color = Color.White.copy(alpha = 0.55f))) {
                    append(separator)
                }
            }
            withStyle(SpanStyle(color = Color.White)) { append(fact) }
        }
    }
}


/**
 * One row in the TV viewport (1.14.0, spec §4.2):
 * its key (the order is the pack's — Continue Watching,
 * Top Airing, Trending, Popular), its heading, its
 * items, and — for Continue Watching — each show's
 * saved progress, so the card can draw the progress
 * bar and the "E{n} · {time left}" line.
 */
private data class TvRowBlock(
    val key: String,
    val title: String,
    val items: List<Media>,
    val progressById: Map<Int, WatchProgress>? = null
)

/**
 * The rows viewport (1.14.0, spec §4): a translating
 * Column inside a Box exactly rowBlock tall (clip on).
 * The rows do NOT scroll — the viewport translates so
 * the ACTIVE block (the one holding focus) sits at the
 * viewport's top, and the rail translates so the
 * focused card is fully visible. Rows 2–4 are not cut,
 * they are simply not in the viewport until focused.
 *
 * The head blocks — the all-sources-down banner and the
 * update notice — are the viewport's first blocks, above
 * the rows, in the shipped order and wording; they are
 * focusable stops in the same chain (banner ▲ Play,
 * banner ▼ notice / first row; notice ▲ banner / Play,
 * notice ▼ first row).
 *
 * A catalogue row whose list has not landed yet shows a
 * skeleton row at engine geometry (spec §5.2, case A);
 * a list that settled empty simply doesn't render.
 */
@Composable
private fun TvRows(
    L: HomeLayout,
    cwItems: List<Pair<Media, WatchProgress>>,
    cwLoaded: Boolean,
    localLoaded: Boolean,
    topAiring: List<Media>,
    trending: List<Media>,
    popularSeason: List<Media>,
    loading: Boolean,
    allSourcesDown: Boolean,
    updateAvailable: String?,
    updateCurrentLabel: String,
    onOpenDiagnostics: () -> Unit,
    onDismissUpdate: () -> Unit,
    onOpenDetails: (Int) -> Unit,
    onPosterFocused: (Media) -> Unit,
    onPosterLongClick: (Media, Boolean) -> Unit,
    bannerRequester: FocusRequester,
    noticeRequester: FocusRequester,
    bannerDownTarget: FocusRequester?,
    noticeUpTarget: FocusRequester,
    firstRowUpTarget: FocusRequester,
    // The hero button the viewer last used (1.13.0
    // heroMem): the banner's Up link — the banner is
    // the first head block, and above it is the hero.
    heroMemRequester: FocusRequester,
    // The first poster row's entry card (1.13.0 entry
    // memory): the notice's Down link.
    firstRowEntryRequester: FocusRequester?,
    onFirstRowEntry: (FocusRequester) -> Unit,
    focusedStop: FocusedStop,
    stopHook: Modifier.(FocusedStop) -> Modifier
) {
    val t = L.t
    // The head blocks' measured heights (spec §4.4):
    // the viewport's translate accounts for them, so a
    // banner or notice standing above the rows never
    // pushes a row's heading under the hero.
    var bannerH by remember { mutableStateOf(0) }
    var noticeH by remember { mutableStateOf(0) }
    // The block holding focus (spec §4.3): a poster
    // focus reports its row's key; the banner / notice
    // report theirs. The viewport translates to bring
    // the active block to its top.
    var focusedRowKey by remember { mutableStateOf<String?>(null) }
    // Each row's first-visible index (spec §4.3): the
    // rail translates so the focused card is fully
    // visible, by the firstFor rule.
    var rowFirst by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }

    // The blocks, in order: head blocks, then the rows
    // (real, or skeleton while their list is in flight).
    // Continue Watching's skeleton shows while either
    // its network load or the local join is still in
    // flight and neither has produced a card.
    val cwBlock: TvRowBlock? = if (cwItems.isNotEmpty()) {
        TvRowBlock(
            key = "cw",
            title = "Continue Watching",
            items = cwItems.map { it.first },
            progressById = cwItems.associate { it.first.id to it.second }
        )
    } else {
        null
    }
    val showCwSkeleton = cwBlock == null && (!cwLoaded || !localLoaded)
    val catalogue = listOf(
        Triple("airing", "Top Airing", topAiring),
        Triple("trending", "Trending", trending),
        Triple("season", "Popular", popularSeason)
    )
    // The block offsets: the banner / notice heights
    // (measured) + rowBlock per row block, in order.
    // The active block's offset is what the viewport
    // translates by.
    val density = LocalDensity.current
    val blockOffsets = remember(allSourcesDown, updateAvailable, cwBlock, showCwSkeleton, catalogue, bannerH, noticeH, density) {
        val offsets = mutableListOf<Pair<String, Int>>()
        var y = 0
        if (allSourcesDown) {
            offsets += "banner" to y
            y += bannerH
        }
        if (updateAvailable != null) {
            offsets += "notice" to y
            y += noticeH
        }
        val rowBlockPx = with(density) { L.rowBlock.roundToPx() }
        if (cwBlock != null) {
            offsets += "cw" to y
            y += rowBlockPx
        } else if (showCwSkeleton) {
            offsets += "cw-skeleton" to y
            y += rowBlockPx
        }
        for ((key, _, items) in catalogue) {
            if (items.isNotEmpty()) {
                offsets += key to y
                y += rowBlockPx
            } else if (loading) {
                offsets += "$key-skeleton" to y
                y += rowBlockPx
            }
        }
        offsets
    }
    val activeKey = when (focusedStop) {
        FocusedStop.Banner -> "banner"
        FocusedStop.Notice -> "notice"
        else -> focusedRowKey
    }
    // At rest — focus on the nav or the hero having never
    // touched a row (activeKey null) — the viewport sits
    // at the top (offset 0): the banner and notice stay
    // visible, they are never scrolled away before the
    // viewer has even entered the rows. Once a row has
    // held focus, the viewport stays on that row while
    // the viewer goes up to the hero, so Down returns
    // to the same row. A focused row that no longer
    // exists (a list reload) also falls back to the top.
    val activeOffset = activeKey?.let { key ->
        blockOffsets.firstOrNull { it.first == key }?.second
    } ?: 0
    val translatePx by animateFloatAsState(
        targetValue = -activeOffset.toFloat(),
        animationSpec = tween(
            durationMillis = 300,
            easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
        ),
        label = "rowsViewportTranslate"
    )
    val firstRowKey = cwBlock?.key
        ?: catalogue.firstOrNull { it.third.isNotEmpty() }?.first

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(L.rowBlock)
            .clip(RoundedCornerShape(0.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationY = translatePx }
        ) {
            // The all-sources-down banner (1.2.0, R4 — wording
            // and Diagnostics door unchanged): when every loaded
            // source failed its last check, Home says so in plain
            // words instead of quietly failing one tap at a time.
            if (allSourcesDown) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = t.side)
                        .onSizeChanged { bannerH = it.height }
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceDark)
                        .padding(20.dp)
                ) {
                    Text(
                        "Your sources aren't answering right now",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Every installed source failed its last check. You can see what each one said in Diagnostics.",
                        color = TextSecondary,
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
                            .focusRequester(bannerRequester)
                            .then(Modifier.stopHook(FocusedStop.Banner))
                            .focusLink(upTarget = heroMemRequester, downTarget = bannerDownTarget)
                            .tvFocus(true, RoundedCornerShape(24.dp))
                    ) {
                        Text("See Diagnostics", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            // The new-version notice (1.3.0 — one slim
            // dismissible line; dismissing silences this
            // version only).
            if (updateAvailable != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = t.side, vertical = 6.dp)
                        .onSizeChanged { noticeH = it.height }
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceDark)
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
                            .focusRequester(noticeRequester)
                            .then(Modifier.stopHook(FocusedStop.Notice))
                            .focusLink(upTarget = noticeUpTarget, downTarget = firstRowEntryRequester)
                            .tvFocus(true, RoundedCornerShape(20.dp))
                    ) {
                        Text("Dismiss", color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            // The rows, in the pack's order.
            if (cwBlock != null) {
                TvRow(
                    L = L,
                    block = cwBlock,
                    isFirstRow = firstRowKey == "cw",
                    firstRowUpTarget = firstRowUpTarget,
                    rowFirst = rowFirst["cw"] ?: 0,
                    onRowFirstChange = { rowFirst = rowFirst + ("cw" to it) },
                    onPosterFocused = { media ->
                        focusedRowKey = "cw"
                        onPosterFocused(media)
                    },
                    onPosterLongClick = { onPosterLongClick(it, true) },
                    onFirstRowEntry = onFirstRowEntry,
                    onOpenDetails = onOpenDetails,
                    stopHook = stopHook
                )
            } else if (showCwSkeleton) {
                TvSkeletonRow(L = L, title = "Continue Watching")
            }
            for ((key, title, items) in catalogue) {
                if (items.isNotEmpty()) {
                    TvRow(
                        L = L,
                        block = TvRowBlock(key = key, title = title, items = items),
                        isFirstRow = firstRowKey == key,
                        firstRowUpTarget = firstRowUpTarget,
                        rowFirst = rowFirst[key] ?: 0,
                        onRowFirstChange = { rowFirst = rowFirst + (key to it) },
                        onPosterFocused = { media ->
                            focusedRowKey = key
                            onPosterFocused(media)
                        },
                        onPosterLongClick = { onPosterLongClick(it, false) },
                        onFirstRowEntry = onFirstRowEntry,
                        onOpenDetails = onOpenDetails,
                        stopHook = stopHook
                    )
                } else if (loading) {
                    TvSkeletonRow(L = L, title = title)
                }
            }
        }
    }
}

/**
 * One row in the viewport (1.14.0, spec §4.2–§4.3):
 * the engine-sized heading and a translating rail of
 * TvPosterCards. The rail translates so the focused
 * card is fully visible (the firstFor rule); the row
 * itself never scrolls.
 */
@Composable
private fun TvRow(
    L: HomeLayout,
    block: TvRowBlock,
    isFirstRow: Boolean,
    firstRowUpTarget: FocusRequester,
    rowFirst: Int,
    onRowFirstChange: (Int) -> Unit,
    onPosterFocused: (Media) -> Unit,
    onPosterLongClick: (Media) -> Unit,
    onFirstRowEntry: (FocusRequester) -> Unit,
    onOpenDetails: (Int) -> Unit,
    stopHook: Modifier.(FocusedStop) -> Modifier
) {
    val t = L.t
    val density = LocalDensity.current
    val posterW = L.posterW
    val posterH = L.posterH
    val gap = t.gap
    val visible = maxOf(1, L.visibleFull)
    val railShiftPx = with(density) {
        (-((posterW + gap) * rowFirst.toFloat())).roundToPx()
    }
    val railShift by animateFloatAsState(
        targetValue = railShiftPx.toFloat(),
        animationSpec = tween(
            durationMillis = 260,
            easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
        ),
        label = "railTranslate"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(L.rowBlock)
            .padding(top = t.rowPadTop)
    ) {
        Text(
            text = block.title,
            color = Color.White,
            fontSize = t.rowTitleF.value.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = t.side, bottom = t.rowTitleGap)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(posterH + L.capH)
                .clip(RoundedCornerShape(0.dp))
        ) {
            Row(
                modifier = Modifier
                    .graphicsLayer { translationX = railShift }
                    .padding(start = t.side),
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                for ((index, media) in block.items.withIndex()) {
                    val cardRequester = remember(media.id) { FocusRequester() }
                    // The first row's entry memory (1.13.0,
                    // kept): the first card reports at
                    // composition; every card re-reports on
                    // focus gain, so Down re-enters the row
                    // where the viewer left it.
                    if (isFirstRow && index == 0) {
                        LaunchedEffect(Unit) { onFirstRowEntry(cardRequester) }
                    }
                    val progress = block.progressById?.get(media.id)
                    TvPosterCard(
                        media = media,
                        L = L,
                        progress = progress?.let {
                            if (it.durationMs > 0) it.positionMs.toFloat() / it.durationMs else null
                        },
                        subtitle = if (progress != null) {
                            buildString {
                                append("E${progress.episode}")
                                timeLeftText(progress.positionMs, progress.durationMs)
                                    ?.let { append(" · $it") }
                            }
                        } else {
                            media.seasonYear?.toString()
                        },
                        focusRequester = cardRequester,
                        upTarget = if (isFirstRow) firstRowUpTarget else null,
                        stopHook = stopHook,
                        onFocused = {
                            if (isFirstRow) onFirstRowEntry(cardRequester)
                            // The rail's first-visible index
                            // (the firstFor rule, spec §4.3):
                            // the focused card is fully visible,
                            // and the rail never scrolls back
                            // past what the viewer has seen.
                            val first = when {
                                index < rowFirst -> index
                                index > rowFirst + visible - 1 -> index - visible + 1
                                else -> rowFirst
                            }
                            if (first != rowFirst) onRowFirstChange(first)
                            onPosterFocused(media)
                        },
                        onClick = { onOpenDetails(media.id) },
                        onLongClick = { onPosterLongClick(media) }
                    )
                }
            }
        }
    }
}

/**
 * One TV poster card (1.14.0, spec §4.1): the pack's
 * card — engine poster, 1px white 10% inner border,
 * caption line 1 (title, 1 line, white, bolds on
 * focus) + caption line 2 (subtitle, 1 line, 72%
 * white), a 3px white 35% progress bar under the art
 * for Continue Watching. Focus: the whole card scales
 * 1.06 (140 ms), the art takes the pack ring + a soft
 * shadow; the card never leaves the rail (the ring and
 * the scale are drawn, not laid out — the gap check in
 * the spec's §4.1 holds).
 *
 * Long-press / Menu-key opens the poster actions
 * (the same dialog as the phone rows).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TvPosterCard(
    media: Media,
    L: HomeLayout,
    progress: Float?,
    subtitle: String?,
    focusRequester: FocusRequester,
    upTarget: FocusRequester?,
    stopHook: Modifier.(FocusedStop) -> Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val t = L.t
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.06f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "posterScale"
    )
    val artShape = RoundedCornerShape(t.radius)
    Column(
        modifier = Modifier
            .width(L.posterW)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .focusRequester(focusRequester)
            .then(Modifier.stopHook(FocusedStop.Poster))
            .focusLink(upTarget = upTarget)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (nowFocused && !focused) onFocused()
                focused = nowFocused
            }
            .then(
                // The D-pad restore (1.13.0, kept): a
                // Details return reclaims this card when
                // it is the show the viewer came from.
                Modifier.tvRestoreFocus(media.id)
            )
    ) {
        Box(
            modifier = Modifier
                .size(L.posterW, L.posterH)
                .clip(artShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF2A2A33), Color(0xFF17171C))
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.10f), artShape)
                .tvPackFocusRing(focused = focused, ring = t.ring, ringOffset = t.ringOffset, shape = artShape, focusedScale = 1f)
                .then(
                    if (focused) {
                        Modifier.graphicsLayer {
                            shadowElevation = 32.dp.toPx()
                            shape = artShape
                            ambientShadowColor = Color.Black.copy(alpha = 0.6f)
                            spotShadowColor = Color.Black.copy(alpha = 0.6f)
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            val artUrl = media.coverUrl()
            if (artUrl != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(artUrl)
                        .crossfade(false)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // The Continue Watching progress bar (the
            // pack's 3px white 35% bar, under the art):
            // shown only while there is progress to show.
            if (progress != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.35f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .background(Color.White)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(t.capGap))
        Text(
            text = media.titleText(),
            color = Color.White,
            fontSize = t.capTitleF.value.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.72f),
                fontSize = t.capSubF.value.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * A skeleton row (1.14.0, spec §5.2, case A): the
 * heading + engine-sized poster skeletons at the
 * row's geometry, shimmering, while the list is in
 * flight. Never focusable — the row simply doesn't
 * hold focus until its list lands.
 */
@Composable
private fun TvSkeletonRow(L: HomeLayout, title: String) {
    val t = L.t
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(L.rowBlock)
            .padding(top = t.rowPadTop)
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = t.rowTitleF.value.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = t.side, bottom = t.rowTitleGap)
        )
        Row(
            modifier = Modifier.padding(start = t.side),
            horizontalArrangement = Arrangement.spacedBy(t.gap)
        ) {
            repeat(L.visibleFull + 1) { index ->
                Box(
                    modifier = Modifier
                        .size(L.posterW, L.posterH)
                        .clip(RoundedCornerShape(t.radius))
                        .background(Color.White.copy(alpha = 0.07f))
                        .tvShimmer(delayMillis = index * 90)
                )
            }
        }
    }
}

/**
 * The loading face (1.14.0, spec §5.1): case B only —
 * a fresh install with no local content. The skeleton
 * nav + the lockup in the hero zone + the skeleton
 * first row, over the page background. The lockup
 * pulses (1.8 s, 1.00→1.06, 0.92→1.00, ease-in-out)
 * above a 0.38-wide loading bar that sweeps
 * -110%→290% in 1.3 s (cubic-bezier(0.5,0,0.3,1));
 * the skeleton posters shimmer with a 90 ms stagger.
 * The face lifts by crossfade (450 ms) once the first
 * list has landed AND 2 s have passed since it first
 * painted (see TvHomeScreen).
 */
@Composable
fun TvHomeLoading(L: HomeLayout, modifier: Modifier = Modifier) {
    val t = L.t
    Column(modifier = modifier.background(BackgroundDark)) {
        // The skeleton nav: the wordmark slot + the tab
        // pills, at the nav's engine geometry.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(L.navH)
                .padding(horizontal = t.side),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(t.navTabGap)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.07f))
                    .tvShimmer()
            )
            repeat(6) { index ->
                Box(
                    modifier = Modifier
                        .width(72.dp)
                        .height(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.07f))
                        .tvShimmer(delayMillis = index * 90)
                )
            }
        }
        // The lockup, centred in the hero zone: the
        // pulsing mark above the sweeping bar.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(L.heroH),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val pulse = rememberInfiniteTransition(label = "lockupPulse")
                val pulseScale by pulse.animateFloat(
                    initialValue = 1f,
                    targetValue = 1.06f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1800, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "pulseScale"
                )
                val pulseAlpha by pulse.animateFloat(
                    initialValue = 0.92f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1800, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "pulseAlpha"
                )
                Image(
                    painter = androidx.compose.ui.res.painterResource(com.xanyme.app.R.drawable.splash_mark),
                    contentDescription = null,
                    modifier = Modifier
                        .size(72.dp)
                        .graphicsLayer {
                            scaleX = pulseScale
                            scaleY = pulseScale
                            alpha = pulseAlpha
                        }
                )
                Spacer(modifier = Modifier.height(24.dp))
                val trackW = 240.dp
                var trackPx by remember { mutableStateOf(0) }
                Box(
                    modifier = Modifier
                        .width(trackW)
                        .height(4.dp)
                        .onSizeChanged { trackPx = it.width }
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.07f))
                ) {
                    val bar = rememberInfiniteTransition(label = "lockupBar")
                    val barT by bar.animateFloat(
                        initialValue = 0f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(1300, easing = CubicBezierEasing(0.5f, 0f, 0.3f, 1f))
                        ),
                        label = "barT"
                    )
                    val segmentPx = trackPx * 0.38f
                    Box(
                        modifier = Modifier
                            .width(trackW * 0.38f)
                            .fillMaxHeight()
                            .offset {
                                IntOffset(
                                    (segmentPx * (-1.10f + 4.00f * barT)).roundToInt(),
                                    0
                                )
                            }
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.35f))
                    )
                }
            }
        }
        // The skeleton first row.
        TvSkeletonRow(L = L, title = "Trending")
    }
}

/**
 * The pack shimmer (1.14.0, spec §5.1): a 220%-wide
 * white gradient (7% → 16% → 7%) sliding from +120%
 * to -120% of the element's width in 1.4 s, linear,
 * with an optional per-item stagger [delayMillis].
 */
@Composable
private fun Modifier.tvShimmer(delayMillis: Int = 0): Modifier {
    val transition = rememberInfiniteTransition(label = "tvShimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, delayMillis = delayMillis, easing = LinearEasing)
        ),
        label = "tvShimmerT"
    )
    return this.drawWithCache {
        val w = size.width
        val span = w * 2.2f
        val x = w * 1.2f - progress * (w * 2.4f)
        val brush = Brush.linearGradient(
            colorStops = arrayOf(
                0f to Color.White.copy(alpha = 0.07f),
                0.5f to Color.White.copy(alpha = 0.16f),
                1f to Color.White.copy(alpha = 0.07f)
            ),
            start = androidx.compose.ui.geometry.Offset(x - span, 0f),
            end = androidx.compose.ui.geometry.Offset(x, 0f)
        )
        onDrawBehind { drawRect(brush) }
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
 *
 * 1.14.0 (spec §3): the UNIFORM veil layer is GONE from here —
 * the bright-art wash is band-scoped now and lives in TvHero,
 * which reads the same HomeBackdropState.veilTarget this
 * function still measures and publishes (the measurement and
 * the publication are unchanged; only the layer moved). The
 * text-column floor (1.13.3) is deleted with it — its zone
 * was re-derived to y 15–51% and its floor layer no longer
 * exists (BackdropVeil's column functions are deleted).
 * What stays here is the art (BackdropArtwork) + the two
 * scrims, exactly as shipped.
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
    // banner. The target is published to HomeBackdropState so
    // TvHero (its band-scoped veil layer) and MainActivity
    // (the TopBar's scrim peak) read the same signal. A failed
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
    Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
        // The artwork itself (banner crop-fill, or the portrait
        // treatment for cover-only shows) lives in BackdropArtwork
        // (1.7.0 shape rule — see its KDoc); the scrims below
        // are unchanged and sit over either shape.
        BackdropArtwork(media = media)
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
 * (420 ms on the target URL — 1.14.0, spec §3: the hero's
 * 400 ms veil tween and the art's 420 ms crossfade step
 * together, so the veil never leads the art).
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
    androidx.compose.animation.Crossfade(
        targetState = targetUrl,
        modifier = Modifier.fillMaxSize(),
        animationSpec = tween(durationMillis = 420),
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
 * The facts line (1.14.0, spec §3.2): "★ 8.4 · 2024 ·
 * 24 episodes · Action, Adventure, Fantasy" — the
 * separator is the middot and the count reads
 * "episodes". The hero's AnnotatedString
 * ([heroMetaAnnotated]) carries the same facts
 * restyled; the phone banner reads this string.
 */
private fun mediaMetaLine(media: Media): String = listOfNotNull(
    media.scoreText()?.let { "★ $it" },
    media.seasonYear?.toString(),
    media.episodes?.let { "$it episodes" },
    media.genres?.take(3)?.joinToString(", ")
).joinToString(" · ")

/**
 * The phone hero (1.11.0, mobile beauty pass), verbatim:
 * composed FOR portrait instead of carrying the TV
 * banner's shape at a smaller size. A tall art block
 * (340dp) melting into the page background, content
 * bottom-anchored on the 16dp text line — FEATURED
 * eyebrow, the title at phone scale, one meta line, a
 * two-line synopsis, and the two settled pills (Play
 * filled, More Info outline). The top of the art
 * carries a light scrim for the phone top bar
 * (MainActivity overlays the wordmark + Settings gear
 * on the hero). 1.12.0: Home's phone branch pages this
 * banner over the whole trending list — swipe to change
 * it by hand, or it advances by itself every 7 seconds
 * — and the button row trails the page dots
 * (mobile-pass design) so the reader can see where
 * they are in the set. HeroBanner's only caller is
 * Home's phone branch; the TV hero is TvHero.
 */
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

/**
 * Continue Watching (1.14.0 — PHONE ONLY): the TV rail
 * is gone with the fixed stage (TvRows owns the TV
 * row now). What stays is the phone's landscape row
 * (1.11.0, mobile beauty pass), verbatim: a 172x97 art
 * card with the progress bar pinned to the art's bottom
 * edge and the words under it (the show's name, then
 * "Episode N • time left"). A tap opens Details and a
 * long press opens the same actions dialog as the
 * poster cards — the doors are the same; only the card
 * shape is the phone's.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ContinueWatchingRow(
    items: List<Pair<Media, WatchProgress>>,
    cardW: androidx.compose.ui.unit.Dp,
    cardH: androidx.compose.ui.unit.Dp,
    sidePad: androidx.compose.ui.unit.Dp,
    onOpen: (Int) -> Unit,
    onPosterFocused: (Media) -> Unit = {},
    onPosterLongClick: (Media) -> Unit = {}
) {
    Column {
        SectionTitle(
            text = "Continue Watching",
            isTv = false,
            modifier = Modifier.padding(start = sidePad, bottom = 16.dp)
        )
        val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
        androidx.compose.foundation.lazy.LazyRow(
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

/**
 * One catalogue row (1.14.0 — PHONE ONLY): the TV rail
 * is gone with the fixed stage (TvRows owns the TV rows
 * now). What stays is the phone's LazyRow of PosterCards,
 * verbatim: the heading, the 16dp rail, the focus
 * system's own bring-into-view as the only scroll
 * driver (1.9.0, A4).
 */
@Composable
fun HomeRow(
    title: String,
    items: List<Media>,
    cardW: androidx.compose.ui.unit.Dp,
    cardH: androidx.compose.ui.unit.Dp,
    sidePad: androidx.compose.ui.unit.Dp,
    onOpenDetails: (Int) -> Unit,
    onPosterFocused: (Media) -> Unit = {},
    onPosterLongClick: (Media) -> Unit = {}
) {
    Column {
        SectionTitle(
            text = title,
            isTv = false,
            modifier = Modifier.padding(start = sidePad, bottom = 16.dp)
        )
        val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
        androidx.compose.foundation.lazy.LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = sidePad, end = sidePad)
        ) {
            itemsIndexed(items, key = { _, it -> it.id }) { _, m ->
                PosterCard(
                    media = m,
                    width = cardW,
                    height = cardH,
                    onClick = { onOpenDetails(m.id) },
                    // Home's rows: the focus system's own
                    // bring-into-view is the only scroll driver
                    // (1.9.0, A4).
                    bringIntoViewOnFocus = false,
                    isTv = false,
                    onFocused = { onPosterFocused(m) },
                    onLongClick = { onPosterLongClick(m) }
                )
            }
        }
    }
}

/**
 * Home's shared rows block (1.14.0 — PHONE ONLY): the
 * all-sources-down banner, the update notice, Continue
 * Watching and the three catalogue rows, in the shipped
 * order — composed by the phone's single column (after
 * its pager hero). The TV face no longer calls this:
 * TvRows owns the TV rows, the banner and the notice
 * (with their focus wiring). Top Rated is gone from
 * both faces (spec §4.2): the load, the seam and the
 * row are deleted, and the last row (Popular This
 * Season) keeps the shipped 48dp bottom breathing
 * room. The 32dp spacer before Continue Watching is
 * the shipped phone shape.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.homeRowsItems(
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
    onOpenDiagnostics: () -> Unit,
    onDismissUpdate: () -> Unit,
    onOpenDetails: (Int) -> Unit,
    onPosterLongClick: (Media, Boolean) -> Unit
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
                    fontSize = 17.sp,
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
                        .tvFocus(false, RoundedCornerShape(24.dp))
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
                    modifier = Modifier.tvFocus(false, RoundedCornerShape(20.dp))
                ) {
                    Text("Dismiss", color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    item { Spacer(modifier = Modifier.height(32.dp)) }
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
                onOpen = onOpenDetails,
                onPosterLongClick = { onPosterLongClick(it, true) }
            )
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
    // Rows
    if (trending.isNotEmpty()) {
        item {
            HomeRow(
                "Trending Now", trending, cardW, cardH, sidePad, onOpenDetails,
                onPosterLongClick = { onPosterLongClick(it, false) }
            )
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
    if (topAiring.isNotEmpty()) {
        item {
            HomeRow(
                "Top Airing", topAiring, cardW, cardH, sidePad, onOpenDetails,
                onPosterLongClick = { onPosterLongClick(it, false) }
            )
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
    if (popularSeason.isNotEmpty()) {
        item {
            HomeRow(
                "Popular This Season", popularSeason, cardW, cardH, sidePad, onOpenDetails,
                onPosterLongClick = { onPosterLongClick(it, false) }
            )
        }
        item { Spacer(modifier = Modifier.height(48.dp)) }
    }
}
