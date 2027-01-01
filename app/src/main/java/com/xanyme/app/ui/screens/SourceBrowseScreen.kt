package com.xanyme.app.ui.screens

import com.xanyme.app.ui.theme.motionIncoming
import com.xanyme.app.ui.theme.motionStagger

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.itemsIndexed as listItemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.LibraryStore
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.SourceBrowseSessionStore
import com.xanyme.app.data.SourceHealth
import com.xanyme.app.data.SourceShowStore
import com.xanyme.app.data.filtersAreNonDefault
import com.xanyme.app.data.restoreFilterStates
import com.xanyme.app.data.snapshotFilterStates
import com.xanyme.app.data.triStateLabel
import com.xanyme.app.data.triStateNext
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.data.fullReason
import com.xanyme.app.data.userReason
import com.xanyme.app.ui.components.PosterActionsDialog
import com.xanyme.app.ui.components.cardGlowShadow
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import com.xanyme.app.ui.components.tvRestoreFocusKey
import eu.kanade.tachiyomi.animesource.model.AnimeFilter
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.SAnime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/**
 * Poster card for a source's own show (SAnime). One card language
 * with Browse's PosterCard (investigation #4, 2026-12-02): the
 * title sits BELOW the art on the same solid backed block
 * (SurfaceVariantDark — a visible step over the page; the
 * pre-fix card had NO block at all, its 17sp Medium title sat on
 * the page background), same 14dp shape, same 19sp SemiBold
 * title with the block's inset, sized image request on TV,
 * accent ring + grow on focus.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SourcePosterCard(
    anime: SAnime,
    width: Dp,
    height: Dp,
    isTv: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    // AniList art found for this title after the
    // results landed (Seanime background fills).
    // Provider-stated art on the anime itself
    // always wins; this only fills a blank.
    posterOverride: String? = null,
    staggerIndex: Int = -1,
    staggerKey: String? = null
) {
    var focused by remember { mutableStateOf(false) }
    // Card roundness reaches source cards too (was fixed
    // 14dp, ignoring the Appearance pick on both faces).
    val cardShape = RoundedCornerShape(
        com.xanyme.app.ui.theme.AppearanceStore.cardRoundnessDp.dp
    )
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val cardScope = rememberCoroutineScope()
    // Patch D focus grow on the token spring (was an
    // instant snap that also scaled in Reduced).
    val focusScale by androidx.compose.animation.core
        .animateFloatAsState(
            targetValue = if (isTv && focused &&
                com.xanyme.app.ui.theme.XMotion.isOn
            ) {
                when (
                    com.xanyme.app.ui.theme
                        .AppearanceStore.tvFocusStyle
                ) {
                    com.xanyme.app.ui.theme
                        .AppearanceStore
                        .TV_FOCUS_BORDER_ONLY -> 1f
                    com.xanyme.app.ui.theme
                        .AppearanceStore
                        .TV_FOCUS_SCALE_UP -> 1.10f
                    else -> 1.05f
                }
            } else {
                1f
            },
            animationSpec = if (com.xanyme.app.ui.components
                        .TvEntryMotionFreeze.frozen()
                ) {
                    androidx.compose.animation.core.snap()
                } else {
                    com.xanyme.app.ui.theme.XMotion
                        .springFocus()
                },
            label = "sourcePosterFocusScale"
        )
    Column(
        modifier = modifier
            .then(
                if (staggerIndex >= 0) {
                    Modifier.motionStagger(
                        staggerIndex,
                        staggerKey ?: "src:${anime.url}",
                        isTv
                    )
                } else {
                    Modifier
                }
            )
            .width(width)
            .then(
                // The backed block is the TV treatment, exactly
                // like PosterCard's `backed` (phones keep the
                // plain floating title).
                if (isTv) {
                    // Patch E: glow shadow + ring OUTSIDE the
                    // backed clip, around the whole block —
                    // inside the clip it was shaved to the
                    // card bounds and never showed. Focused
                    // only on TV, as shipped.
                    Modifier
                        .cardGlowShadow(
                            cardShape,
                            active = focused,
                            elevation = 20.dp,
                            alpha = 0.75f
                        )
                        .clip(cardShape)
                        .background(com.xanyme.app.ui.theme.SurfaceVariantDark)
                        // On-poster title needs no block
                        // under the art (Patch F1).
                        .padding(
                            bottom = if (com.xanyme.app.ui.theme
                                    .AppearanceStore.cardStyle ==
                                com.xanyme.app.ui.theme
                                    .AppearanceStore
                                    .CARD_STYLE_ON_POSTER
                            ) {
                                0.dp
                            } else {
                                12.dp
                            }
                        )
                } else {
                    Modifier
                }
            )
            .bringIntoViewRequester(bringIntoViewRequester)
            .onFocusChanged { state ->
                val nowFocused = state.isFocused || state.hasFocus
                if (nowFocused && !focused && isTv) {
                    cardScope.launch { runCatching { bringIntoViewRequester.bringIntoView() } }
                }
                focused = nowFocused
            }
            .then(
                if (onLongClick != null) {
                    Modifier
                        .onPreviewKeyEvent { event ->
                            // Remote Menu key, or a long-press of the
                            // centre/OK button, opens poster actions —
                            // the same recipe as PosterCard.
                            val isMenu = event.key == Key.Menu &&
                                event.type == KeyEventType.KeyDown
                            val isLongCenter = event.type == KeyEventType.KeyUp &&
                                (event.key == Key.DirectionCenter ||
                                    event.key == Key.Enter ||
                                    event.key == Key.NumPadEnter) &&
                                event.nativeKeyEvent.isLongPress
                            if (isMenu || isLongCenter) {
                                onLongClick()
                                true
                            } else {
                                false
                            }
                        }
                        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                } else {
                    Modifier.clickable { onClick() }
                }
            )
    ) {
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .graphicsLayer {
                    scaleX = focusScale
                    scaleY = focusScale
                }
                .then(
                    // Patch E ring replaces the plain focus
                    // border (no double outline); on TV the
                    // ring rides the backed block above.
                    if (isTv && focused &&
                        !com.xanyme.app.ui.theme
                            .AppearanceStore.cardGlowRing &&
                        com.xanyme.app.ui.theme.AppearanceStore
                            .tvFocusStyle !=
                        com.xanyme.app.ui.theme.AppearanceStore
                            .TV_FOCUS_SCALE_UP
                    ) {
                        Modifier.border(
                            3.dp,
                            MaterialTheme.colorScheme.primary,
                            cardShape
                        )
                    } else {
                        Modifier
                    }
                )
                // Card glow + ring (Patch E): phone cards
                // carry theirs on the art; TV's backed
                // block carries it above.
                .then(
                    if (isTv) {
                        Modifier
                    } else {
                        Modifier.cardGlowShadow(
                            cardShape,
                            active = true,
                            elevation = 20.dp,
                            alpha = 0.75f
                        )
                    }
                )
                .clip(cardShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            val density = LocalDensity.current
            // Sized + EXACT + size-keyed on BOTH faces
            // (1.22.13): the phone's bare-URL model let a
            // small constraint-sized decode poison Coil's
            // URL-only memory cache for larger slots.
            val thumbUrl = com.xanyme.app.data
                .upgradeAniListCoverUrl(
                    anime.thumbnail_url
                        ?.takeIf { it.isNotBlank() }
                        ?: posterOverride
                ).orEmpty()
            val thumbWpx = with(density) { width.roundToPx() }
            val thumbHpx = with(density) { height.roundToPx() }
            val imageModel: Any =
                ImageRequest.Builder(LocalContext.current)
                    .data(thumbUrl)
                    .size(thumbWpx, thumbHpx)
                    .precision(Precision.EXACT)
                    .memoryCacheKey("$thumbUrl@${thumbWpx}x$thumbHpx")
                    .crossfade(false)
                    .build()
            AsyncImage(
                model = imageModel,
                contentDescription = anime.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(height)
            )
            // Visible actions door (1.5.0) — the same cure as
            // PosterCard's: this card's long-press is dead on
            // the TV remote, so while the card holds focus a
            // real button opens the same actions.
            if (isTv && onLongClick != null && focused) {
                com.xanyme.app.ui.components.PosterActionsButton(
                    onClick = { onLongClick() },
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                )
            }
            // Title on poster (Patch F1).
            if (com.xanyme.app.ui.theme.AppearanceStore
                    .cardStyle ==
                com.xanyme.app.ui.theme.AppearanceStore
                    .CARD_STYLE_ON_POSTER &&
                com.xanyme.app.ui.theme.AppearanceStore.cardTitle
            ) {
                com.xanyme.app.ui.components.CardTitleOverlay(
                    title = anime.title,
                    meta = null,
                    titleFontSize = if (isTv) 19.sp else 14.sp,
                    metaFontSize = 12.sp,
                    modifier = Modifier.align(Alignment.BottomStart)
                )
            }
        }
        if (com.xanyme.app.ui.theme.AppearanceStore.cardTitle &&
            com.xanyme.app.ui.theme.AppearanceStore.cardStyle !=
            com.xanyme.app.ui.theme.AppearanceStore
                .CARD_STYLE_ON_POSTER
        ) {
            val ad = com.xanyme.app.ui.components
                .rememberPhoneAdaptive()
            val compactCard = com.xanyme.app.ui.theme
                .AppearanceStore.cardStyle ==
                com.xanyme.app.ui.theme.AppearanceStore
                    .CARD_STYLE_COMPACT
            Spacer(modifier = Modifier.height(
                // Compact rows (Patch F1): tighter gap.
                if (compactCard) {
                    4.dp
                } else if (isTv) {
                    10.dp
                } else {
                    ad.dp(10f)
                }
            ))
            Text(
                text = anime.title,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = if (isTv) 19.sp else ad.sp(14f),
                fontWeight = FontWeight.SemiBold,
                maxLines = if (compactCard) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = if (isTv) Modifier.padding(horizontal = 10.dp) else Modifier
            )
        }
    }
}

/**
 * Whether another browse page is worth asking for (1.2.0,
 * hygiene item 4). A source's own hasNextPage flag UNDER-REPORTS
 * on real sources (the host's MangasPage flag is only as honest
 * as the source's parser), so the walk keeps going while pages
 * return NEW items even when the flag says stop — and stops the
 * moment a page adds nothing new, whatever the flag claims.
 * Pure, so the contract tests drive it directly.
 */
internal fun nextPageExists(
    reportedHasNext: Boolean,
    pageItemCount: Int,
    newItemCount: Int
): Boolean =
    if (newItemCount == 0) false else (reportedHasNext || pageItemCount > 0)

/**
 * Copyable browse-failure report (Patch A): the plain
 * problem first (it carries the HTTP status when there
 * is one), then the call ledger naming the source and
 * every host/status actually called. Pure, so the
 * contract tests drive it directly.
 */
internal fun browseReportCopyText(
    sourceName: String,
    problem: String,
    ledgerReport: String?
): String {
    val ledger = ledgerReport?.trim().orEmpty()
    return if (ledger.isNotEmpty()) {
        "Problem: $problem\n\n$ledger"
    } else {
        "Xanyme browse report\n" +
            "Source: $sourceName\n" +
            "Problem: $problem"
    }
}

/**
 * Browse inside one installed source (plan Step 1c): Popular and
 * Latest tabs fed by the source itself, plus a search box that
 * searches inside this source only. A show opened here already
 * knows its source — it hands off through [SourceShowStore].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceBrowseScreen(
    sourceId: Long,
    isTv: Boolean,
    db: AppDatabase,
    onOpenShow: (String) -> Unit,
    onPlaySession: (String, Int) -> Unit,
    onBack: () -> Unit,
    onOpenSources: () -> Unit = {}
) {
    // Own Back handling (1.17.9): see DiagnosticsScreen —
    // full-screen routes carry their own handler instead of
    // relying on the NavController's dispatcher callback
    // alone. The handler itself sits below the state it
    // reads (sheet open? searching/filtering? then Back
    // closes/clears before it ever exits the source).
    val source = remember(sourceId) { LoadedExtensions.byId(sourceId) }
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val navClearance =
        com.xanyme.app.ui.components.rememberPhoneNavClearance()
    val sidePad = if (isTv) {
        com.xanyme.app.ui.components.SafeMargins.margin(LocalContext.current, isTv)
    } else {
        ad.gutter
    }

    if (source == null) {
        BackHandler { onBack() }
        Column(
            modifier = Modifier.fillMaxSize().padding(
                start = 32.dp, end = 32.dp, top = 32.dp,
                bottom = if (isTv) 32.dp else navClearance
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                "This source isn't loaded right now. It may have failed its start-up check — see the Sources screen.",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(shape = RoundedCornerShape(12.dp), 
                    onClick = onOpenSources,
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.tvInitialFocusIf(isTv)
                ) { Text("Go to Sources", fontWeight = FontWeight.Bold) }
                Button(shape = RoundedCornerShape(12.dp), onClick = onBack) { Text("Back") }
            }
        }
        return
    }

    // Observable AniList poster fills (Seanime
    // search): background chunks publish a new map
    // and the grid below recomposes with the art —
    // no scroll needed, phone and TV alike. The
    // same list instance of results is never the
    // signal any more.
    val posterArt by com.xanyme.app.data
        .SeanimePosterArt.art.collectAsState()
    // Row 307: only this source's slice is derived, so
    // other sources' checks never recompose this page.
    val healthState = SourceHealth.statuses.collectAsState()
    val health by remember(sourceId) {
        derivedStateOf {
            healthState.value[sourceId] ?: SourceStatus.Unknown
        }
    }

    // Seanime providers (Patch 3) have no Popular /
    // Latest catalogue — search only, plainly noted.
    val isSeanime =
        source is com.xanyme.app.data.SeanimeSource
    // Session preservation: drilling into a show / the
    // player disposes this composition, so the visit's
    // state lives in the holder and seeds the screen on
    // return — Back from Details lands on the same
    // search/tab/filters/pages/scroll place, no refetch
    // wipe. A changed extension instance invalidates it
    // inside the store.
    val session = remember(sourceId) {
        SourceBrowseSessionStore.sessionFor(source)
    }
    val restoredItems = remember(sourceId) { session.items }
    var searchText by remember {
        mutableStateOf(session.searchText)
    }
    var activeQuery by remember {
        mutableStateOf(session.activeQuery)
    }
    var tab by remember { mutableStateOf(session.tab) }
    var items by remember {
        mutableStateOf(session.items)
    }
    var page by remember { mutableStateOf(session.page) }
    var hasNext by remember {
        mutableStateOf(session.hasNext)
    }
    var filterList by remember {
        mutableStateOf(session.filterList)
    }
    var filterDefaults by remember {
        mutableStateOf(session.filterDefaults)
    }
    var filtersApplied by remember {
        mutableStateOf(session.filtersApplied)
    }
    var filterSheetOpen by remember { mutableStateOf(false) }
    // Bumped on filter Apply so the reload effect fires
    // even when the applied flag itself did not flip
    // (genre changed while already filtering).
    var filterReloadNonce by remember { mutableStateOf(0) }
    val filtersFocusRequester = remember { FocusRequester() }
    var loading by remember {
        mutableStateOf(!isSeanime && restoredItems.isEmpty())
    }
    var loadingMore by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var moreError by remember { mutableStateOf<String?>(null) }
    // CallLedger report for the empty/failed state
    // (Patch 3): hosts actually called, copyable.
    var ledgerReport by remember {
        mutableStateOf<String?>(null)
    }
    var reportCopied by remember {
        mutableStateOf(false)
    }
    val gridState = remember(sourceId) {
        LazyGridState(session.gridIndex, session.gridOffset)
    }
    val scope = rememberCoroutineScope()

    /** Write the live visit back into the holder. Called
     *  on every state change and on dispose, so whichever
     *  road leaves this screen (show, player, Back) the
     *  return finds the same place. */
    fun saveSession() {
        session.searchText = searchText
        session.activeQuery = activeQuery
        session.tab = tab
        session.items = items
        session.page = page
        session.hasNext = hasNext
        session.filterList = filterList
        session.filterDefaults = filterDefaults
        session.filtersApplied = filtersApplied
        session.gridIndex = gridState.firstVisibleItemIndex
        session.gridOffset =
            gridState.firstVisibleItemScrollOffset
    }
    LaunchedEffect(
        searchText, activeQuery, tab, items, page,
        hasNext, filterList, filtersApplied
    ) { saveSession() }
    DisposableEffect(sourceId) {
        onDispose { saveSession() }
    }
    // Scroll place rides the holder live (no recompose:
    // the holder is plain state), so a drill-in from
    // deep in the grid returns to that row.
    LaunchedEffect(gridState) {
        snapshotFlow {
            gridState.firstVisibleItemIndex to
                gridState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            session.gridIndex = index
            session.gridOffset = offset
        }
    }
    // Long-press / Menu-key poster actions target, and a plain note
    // line for when a poster action itself fails (its real reason).
    var actionAnime by remember { mutableStateOf<SAnime?>(null) }
    var actionNote by remember { mutableStateOf<String?>(null) }
    // Returning from a show's page: focus goes back to its poster
    // (TvFocusMemory), not to the search box.
    val returningToPoster = remember {
        com.xanyme.app.ui.components.TvFocusMemory.lastFocusKey?.startsWith("srcbrowse:") == true
    }

    /** Play a poster straight from here: episodes through the
     *  source itself, then the shared session player — the same
     *  road SourceDetailsScreen's Play takes. */
    fun playAnime(anime: SAnime) {
        scope.launch {
            try {
                val eps = com.xanyme.app.data.ExtensionBridge.episodes(source, anime, manual = true)
                    .sortedWith(
                        compareBy<eu.kanade.tachiyomi.animesource.model.SEpisode> {
                            com.xanyme.app.data.episodeSeasonOf(it) ?: 1
                        }.thenBy { it.episode_number }
                    )
                if (eps.isEmpty()) {
                    actionNote = "${source.name} lists no episodes for ${anime.title}."
                    return@launch
                }
                val token = com.xanyme.app.data.PlaybackStore.put(
                    com.xanyme.app.data.PlaybackRequest(
                        source = source,
                        anime = anime,
                        episodes = eps,
                        mediaId = null,
                        title = anime.title,
                        coverUrl = anime.thumbnail_url
                    )
                )
                onPlaySession(token, eps.first().episode_number.toInt())
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                com.xanyme.app.data.Diagnostics.record(
                    db, source.name, source.id.toString(), "Episodes", t
                )
                actionNote = t.userReason()
            }
        }
    }

    /** Add a poster to the Library from here: resolve the AniList
     *  id when one matches (the SourceDetailsScreen rule), else a
     *  synthetic source-only id; either way the entry links back to
     *  this exact source show. */
    fun addToLibrary(anime: SAnime) {
        scope.launch {
            try {
                val existingRef = db.sourceShow().refByShow(source.id, anime.url)
                if (existingRef != null && db.library().get(existingRef.mediaId) != null) {
                    actionNote = "${anime.title} is already in your Library."
                    return@launch
                }
                val (results, _) = com.xanyme.app.data.AniListApi.search(anime.title, 1, 10)
                val best = results.firstOrNull {
                    it.title?.english.equals(anime.title, ignoreCase = true) ||
                        it.title?.romaji.equals(anime.title, ignoreCase = true)
                } ?: results.firstOrNull()
                if (best != null) {
                    val existing = db.library().get(best.id)
                    LibraryStore(db).upsert(
                        com.xanyme.app.data.LibraryEntry(
                            mediaId = best.id,
                            title = best.titleText(),
                            coverUrl = best.coverUrl(),
                            status = existing?.status ?: "PLANNING",
                            watchedEpisode = existing?.watchedEpisode ?: 0,
                            totalEpisodes = best.episodes ?: existing?.totalEpisodes,
                            score = existing?.score,
                            lastWatched = existing?.lastWatched ?: 0L
                        )
                    )
                    db.source().setPick(
                        com.xanyme.app.data.AnimeSourcePick(best.id, source.id.toString())
                    )
                    db.sourceShow().upsert(
                        com.xanyme.app.data.SourceShowRef(best.id, source.id, anime.url, anime.title)
                    )
                } else {
                    val synthetic = -1 - ((source.id.toString() + "|" + anime.url).hashCode() and 0x3FFFFFFF)
                    LibraryStore(db).upsert(
                        com.xanyme.app.data.LibraryEntry(
                            mediaId = synthetic,
                            title = anime.title,
                            coverUrl = anime.thumbnail_url,
                            status = "PLANNING",
                            totalEpisodes = null
                        )
                    )
                    db.sourceShow().upsert(
                        com.xanyme.app.data.SourceShowRef(synthetic, source.id, anime.url, anime.title)
                    )
                }
                actionNote = "Added ${anime.title} to your Library."
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                com.xanyme.app.data.Diagnostics.record(
                    db, source.name, source.id.toString(), "Add to Library", t
                )
                actionNote = t.userReason()
            }
        }
    }

    var browseGeneration by remember { mutableStateOf(0) }
    suspend fun loadPage(p: Int, reset: Boolean) {
        // Generation guard: a slow Popular must never
        // overwrite Latest/search the viewer moved to.
        val generation = if (reset) ++browseGeneration else browseGeneration
        val queryAtStart = activeQuery
        val tabAtStart = tab
        val appliedAtStart = filtersApplied
        val filtersAtStart = filterList
        fun stale() = generation != browseGeneration ||
            queryAtStart != activeQuery || tabAtStart != tab ||
            appliedAtStart != filtersApplied
        if (isSeanime && activeQuery.isBlank()) {
            items = emptyList()
            hasNext = false
            loading = false
            loadError = null
            ledgerReport = null
            return
        }
        if (reset) {
            loading = true; loadError = null; moreError = null
            // A page-2 load this reset supersedes must
            // not leave loadingMore standing: its stale
            // exit rightly touches nothing, and the
            // fresh list would then never paginate.
            loadingMore = false
            ledgerReport = null; reportCopied = false
        } else {
            if (loadingMore) return
            loadingMore = true; moreError = null
        }
        // Arm the call ledger for this browse only
        // (Patch 3): empty/failed gets a copyable
        // per-call report; a good page records
        // nothing beyond this bounded session and
        // playback is never armed.
        val ledgerStage = when {
            activeQuery.isNotBlank() -> "browse search"
            filtersApplied -> "browse filters"
            tab != 0 -> "browse Latest"
            else -> "browse Popular"
        } + if (reset) "" else " page $p"
        com.xanyme.app.data.CallLedger.arm(
            source.id, ledgerStage
        )
        try {
            // Through the bridge on IO, manual: straight to
            // the extension like Aniyomi, never gated.
            // Direct calls here ran on the main thread and
            // synchronous-network sources failed with
            // NetworkOnMainThreadException.
            val result = com.xanyme.app.data.ExtensionBridge.browsePage(
                source = source,
                page = p,
                query = queryAtStart.ifBlank { null },
                latest = tabAtStart != 0,
                // The session's one filter instance on
                // every search page (query or applied
                // filters), so pagination walks the same
                // filter page 1 used.
                filters = if (appliedAtStart ||
                    queryAtStart.isNotBlank()
                ) {
                    filtersAtStart
                } else {
                    null
                },
                filtersApplied = appliedAtStart
            )
            if (stale()) return
            if (reset) {
                // Blank-title / blank-url rows never
                // collapse into one ghost card and
                // never list (reviewer P1): dedupe
                // only real identities.
                val first = result.animes
                    .filter {
                        it.title.isNotBlank() &&
                            it.url.isNotBlank()
                    }
                    .distinctBy { it.url.trim() }
                items = first
                loading = false
                // Manual browse listed shows: Working,
                // whatever an older check said (owner
                // 2026-12-18, status must not lie).
                if (first.isNotEmpty()) {
                    com.xanyme.app.data.SourceHealth
                        .markProvenWorking(
                            source.id, source.name, db,
                            "browsed on this device"
                        )
                }
                // Pagination follows nextPageExists, not the
                // source's flag alone (1.2.0, item 4).
                hasNext = nextPageExists(result.hasNextPage, result.animes.size, first.size)
            } else {
                val known = items.map { it.url.trim() }
                    .toHashSet()
                val fresh = result.animes.filter {
                    it.title.isNotBlank() &&
                        it.url.isNotBlank() &&
                        it.url.trim() !in known
                }.distinctBy { it.url.trim() }
                items = items + fresh
                loadingMore = false
                hasNext = nextPageExists(result.hasNextPage, result.animes.size, fresh.size)
            }
            page = p
            // Empty first page is evidence too
            // (Patch 3): record it with the ledger
            // so Diagnostics holds the hosts called.
            // A blank Seanime search box is not a
            // failure and records nothing; an empty
            // SEARCH is copyable below but not
            // recorded (no spam per search word).
            if (reset && items.isEmpty() &&
                activeQuery.isBlank() && !filtersApplied
            ) {
                com.xanyme.app.data.Diagnostics.record(
                    db, source.name,
                    source.id.toString(),
                    "Source browse",
                    "Source returned nothing here",
                    com.xanyme.app.data.CallLedger
                        .reportFor(
                            source.id, source.name,
                            ledgerStage,
                            com.xanyme.app.data
                                .SourceDomain
                                .ledgerProfileLineFor(
                                    source.id
                                )
                        )
                )
            }
        } catch (e: CancellationException) {
            // Cancellation with no replacement load
            // (unlock-effect superseded, an internal
            // source cancellation the bridge could not
            // convert) must not strand the skeleton:
            // when this generation still owns the
            // screen, surface a plain error with Retry
            // before rethrowing. A stale cancellation
            // (tab/query moved on) touches nothing —
            // the newer load owns loading.
            if (!stale()) {
                if (reset) {
                    loading = false
                    if (loadError == null) {
                        loadError =
                            "The site took too long " +
                                "to answer"
                    }
                } else {
                    loadingMore = false
                    if (moreError == null) {
                        moreError =
                            "The site took too long " +
                                "to answer"
                    }
                }
            }
            throw e
        } catch (t: Throwable) {
            if (stale()) return
            com.xanyme.app.data.Diagnostics.record(
                db, source.name,
                source.id.toString(),
                "Source browse",
                t.userReason(),
                t.fullReason() + "\n" +
                    com.xanyme.app.data.CallLedger
                        .reportFor(
                            source.id, source.name,
                            ledgerStage,
                            com.xanyme.app.data
                                .SourceDomain
                                .ledgerProfileLineFor(
                                    source.id
                                )
                        )
            )
            if (reset) {
                loading = false
                loadError = t.userReason()
            } else {
                loadingMore = false
                moreError = t.userReason()
            }
        } finally {
            // Skeleton safety net (1.23.20): every
            // non-stale exit — success, error,
            // cancellation, an evidence-recording
            // throw — leaves loading cleared. Only a
            // stale exit skips this, because the
            // newer generation owns the screen and
            // its own exit clears it.
            if (!stale()) {
                if (reset) loading = false
                else loadingMore = false
            }
            if (!stale()) {
            com.xanyme.app.data.CallLedger.disarm(
                source.id
            )
            }
            if (!stale() && reset &&
                (loadError != null || items.isEmpty())
            ) {
                ledgerReport =
                    com.xanyme.app.data.CallLedger
                        .reportFor(
                            source.id, source.name,
                            ledgerStage,
                            com.xanyme.app.data
                                .SourceDomain
                                .ledgerProfileLineFor(
                                    source.id
                                )
                        )
            }
        }
    }

    /** Clear search + applied filters back to the plain
     *  catalogue (filter states return to the source's
     *  defaults, so the sheet and badge agree). The
     *  reload rides the tab/query/applied effect below. */
    fun clearSearchAndFilters() {
        searchText = ""
        activeQuery = ""
        val filters = filterList
        val defaults = filterDefaults
        if (filters != null && defaults != null) {
            restoreFilterStates(filters, defaults)
        }
        filtersApplied = false
    }

    /** Popular/Latest tap: the plain catalogue doors.
     *  Tapping one clears any search and applied
     *  filters; tapping the standing tab with nothing
     *  to clear is a plain refresh. */
    fun onTabSelected(index: Int) {
        val hadSearchOrFilters = searchText.isNotBlank() ||
            activeQuery.isNotBlank() || filtersApplied
        if (hadSearchOrFilters) clearSearchAndFilters()
        if (tab == index && !hadSearchOrFilters) {
            scope.launch { loadPage(1, true) }
        }
        tab = index
    }

    // Filter states as they stood when the sheet
    // opened: Cancel (button, scrim, or Back, either
    // face) restores exactly these — the sheet edits
    // the live instance, so an un-restored cancel would
    // silently change what pagination walks.
    var filterSnapshotOnOpen by remember {
        mutableStateOf<List<Any?>?>(null)
    }

    fun openFilterSheet() {
        val filters = filterList ?: return
        filterSnapshotOnOpen = snapshotFilterStates(filters)
        filterSheetOpen = true
    }

    fun closeFilterSheet() {
        filterSheetOpen = false
        filterSnapshotOnOpen = null
        if (isTv) {
            // Focus returns to the Filters button the
            // viewer opened the panel from, never dumped
            // to the nav rail.
            scope.launch {
                delay(60)
                runCatching {
                    filtersFocusRequester.requestFocus()
                }
            }
        }
    }

    fun cancelFilterSheet() {
        val filters = filterList
        val snapshot = filterSnapshotOnOpen
        if (filters != null && snapshot != null) {
            restoreFilterStates(filters, snapshot)
        }
        closeFilterSheet()
    }

    fun applyFilterSheet() {
        val filters = filterList
        // Applying untouched defaults is the plain
        // catalogue again, not a blank-query search.
        filtersApplied = filters != null &&
            filtersAreNonDefault(filters, filterDefaults)
        filterReloadNonce++
        closeFilterSheet()
        saveSession()
    }

    fun resetFilterSheet() {
        val filters = filterList
        val defaults = filterDefaults
        if (filters != null && defaults != null) {
            restoreFilterStates(filters, defaults)
        }
    }

    /** Back, in order: close the filter sheet with
     *  Cancel semantics (the phone sheet's own dialog
     *  Back lands in the same cancel), then clear an
     *  active search/filters to Popular (Aniyomi-like),
     *  and only then exit the source. Back from a
     *  show/player never reaches here — the session
     *  holder restores this page instead. */
    fun handleBack() {
        when {
            filterSheetOpen -> cancelFilterSheet()
            searchText.isNotBlank() ||
                activeQuery.isNotBlank() ||
                filtersApplied -> {
                clearSearchAndFilters()
                tab = 0
            }
            else -> onBack()
        }
    }
    BackHandler { handleBack() }

    // The source's filter list, fetched ONCE per visit
    // (the session keeps the instance across drill-ins),
    // off the first frame and off the main thread: some
    // sources build it from preferences. A source with
    // no filters — or one whose getFilterList throws —
    // simply shows no Filters button. Seanime has no
    // catalogue filters at all.
    LaunchedEffect(sourceId) {
        if (isSeanime || filterList != null) {
            return@LaunchedEffect
        }
        val fetched = withContext(Dispatchers.IO) {
            runCatching { source.getFilterList() }
                .getOrNull()
        }
        if (fetched != null) {
            filterList = fetched
            filterDefaults = snapshotFilterStates(fetched)
            saveSession()
        }
    }

    // Debounce the in-source search box (400 ms).
    LaunchedEffect(searchText) {
        delay(400)
        activeQuery = searchText.trim()
    }

    // (Re)load the first page whenever the tab, the
    // search, or the applied filters change — except
    // the first run after a session restore with items
    // standing: those pages ARE the result, and a
    // refetch would wipe the viewer's place (the whole
    // point of the holder). An empty restore (error /
    // empty search last visit) loads normally.
    var firstLoadPending by remember {
        mutableStateOf(restoredItems.isNotEmpty())
    }
    LaunchedEffect(tab, activeQuery, filtersApplied, filterReloadNonce) {
        if (firstLoadPending) {
            firstLoadPending = false
            return@LaunchedEffect
        }
        loadPage(1, true)
    }

    // WebView unlock: when this source's check was just
    // passed in the overlay, retry the blocked load by
    // itself — the viewer solved it to see this page, not
    // to hunt for Retry. The nonce guard keeps an unlock
    // finished on an earlier visit from re-firing here.
    val unlockDone by com.xanyme.app.data.SourceWebUnlock
        .completed.collectAsState()
    var handledUnlockNonce by remember {
        mutableStateOf(unlockDone?.nonce ?: 0L)
    }
    LaunchedEffect(unlockDone) {
        val done = unlockDone ?: return@LaunchedEffect
        // A second-domain video-server unlock is not a
        // catalog unlock: it must not retry this page or
        // record itself as one. The player owns its retry.
        if (done.videoServerHost == null &&
            done.sourceId == source.id &&
            done.nonce != handledUnlockNonce
        ) {
            handledUnlockNonce = done.nonce
            // Unlock evidence for Diagnostics (1.22.37):
            // cookie count + clearance yes/no + host —
            // never a cookie value or secret.
            com.xanyme.app.data.Diagnostics.record(
                db, source.name, source.id.toString(),
                "Unlock site",
                "Unlock finished — retrying catalog " +
                    "(forced network)",
                "host=${done.host} cookies=${done.cookieCount} " +
                    "clearance=${if (done.clearance) "yes" else "no"}"
            )
            // Retry the SAME browse (tab + search the
            // viewer was on), always: gating on an
            // error/empty list left a stale page
            // standing after a successful Unlock.
            loadPage(1, true)
        }
    }

    // Infinite scroll: load the next page near the end of the grid.
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .filter { idx -> hasNext && !loading && !loadingMore && loadError == null && idx >= items.size - 6 }
            .collect { loadPage(page + 1, false) }
    }

    // The grid's sizing is COMPACT and height-aware, computed
    // inside SourceResultsGrid from its measured viewport — see
    // compactGridSizing. The width-only math it replaces made
    // this grid's rows even taller relative to their viewport
    // than Browse's (this screen's header was ~220dp before
    // the slim one-row header — see SourceBrowseHeader).
    // Primary action on a fresh visit is the search box; on a return
    // from a show, the remembered poster takes focus instead.
    val searchFocus = if (isTv && !returningToPoster) Modifier.tvInitialFocus() else Modifier
    val clipboard = androidx.compose.ui.platform
        .LocalClipboardManager.current
    // Filters door: only when the source actually
    // offers an actionable filter (a list of bare
    // headers/separators is no door), never for Seanime.
    val hasFilters = !isSeanime && filterList?.any {
        it !is AnimeFilter.Header &&
            it !is AnimeFilter.Separator
    } == true
    val filtersActive = remember(
        filterList, filtersApplied, filterSheetOpen
    ) {
        filtersApplied && filterList != null &&
            filtersAreNonDefault(filterList!!, filterDefaults)
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize()
            .background(com.xanyme.app.ui.theme.BackgroundDark)
    ) {
        SourceBrowseHeader(
            sourceName = source.name,
            health = health,
            actionNote = actionNote,
            searchText = searchText,
            onSearchChange = { searchText = it },
            activeQuery = activeQuery,
            tab = tab,
            onTabChange = { onTabSelected(it) },
            itemCount = items.size,
            hasNext = hasNext,
            loading = loading,
            sidePad = sidePad,
            isTv = isTv,
            searchModifier = searchFocus,
            onBack = { handleBack() },
            showTabs = !isSeanime,
            showFilters = hasFilters,
            filtersActive = filtersActive,
            onOpenFilters = { openFilterSheet() },
            filtersModifier = Modifier
                .focusRequester(filtersFocusRequester)
        )

        when {
            loading -> {
                // Patch D skeleton at grid geometry
                // (shimmer On only); results fade in.
                com.xanyme.app.ui.theme.MotionSkeletonGrid(
                    modifier = Modifier.fillMaxSize()
                        .padding(
                            start = sidePad, end = sidePad,
                            top = 16.dp,
                            bottom = if (isTv) 0.dp else navClearance
                        ),
                    columns = if (isTv) 6 else 3,
                    rows = 2
                )
            }
            loadError != null -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(
                        start = 32.dp, end = 32.dp, top = 32.dp,
                        bottom = if (isTv) 32.dp else navClearance
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        loadError!!,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(
                            12.dp, Alignment.CenterHorizontally
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(shape = RoundedCornerShape(12.dp), onClick = { scope.launch { loadPage(1, true) } }) { Text("Retry") }
                        // A blocked source (Cloudflare check,
                        // gateway wall) is passed on the
                        // site's own page, once; the cookies
                        // are reused here and this page
                        // retries itself when done.
                        // 429 never Unlock on the
                        // catalog road (reviewer fix):
                        // a rate limit is waited out.
                        if (!com.xanyme.app.data.Diagnostics
                                .isRateLimitedText(
                                    loadError.orEmpty()
                                ) &&
                            com.xanyme.app.data.SourceWebUnlock
                                .unlockUrlFor(source) != null
                        ) {
                            OutlinedButton(shape = RoundedCornerShape(12.dp), 
                                onClick = {
                                    com.xanyme.app.data.SourceWebUnlock
                                        .request(source)
                                },
                                modifier = Modifier.tvFocus(
                                    isTv, RoundedCornerShape(12.dp)
                                )
                            ) { Text("Unlock site") }
                        }
                        // Copy report (Patch A): the ledger
                        // was already computed for this
                        // failure — now the viewer can
                        // actually copy it (source + HTTP
                        // status + hosts called).
                        OutlinedButton(
                            shape = RoundedCornerShape(12.dp),
                            onClick = {
                                clipboard.setText(
                                    androidx.compose.ui.text
                                        .AnnotatedString(
                                            browseReportCopyText(
                                                source.name,
                                                loadError!!,
                                                ledgerReport
                                            )
                                        )
                                )
                                reportCopied = true
                            },
                            modifier = Modifier.tvFocus(
                                isTv, RoundedCornerShape(12.dp)
                            )
                        ) {
                            Text(
                                if (reportCopied) "Copied"
                                else "Copy report"
                            )
                        }
                    }
                }
            }
            items.isEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(
                        start = 32.dp, end = 32.dp, top = 32.dp,
                        bottom = if (isTv) 32.dp else navClearance
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        if (isSeanime &&
                            activeQuery.isBlank()
                        ) {
                            // One plain line (row 329):
                            // long explanatory text
                            // reads as a problem.
                            "Search above — AniList " +
                                "posters/details, no " +
                                "Popular/Latest list."
                        } else if (filtersApplied &&
                            activeQuery.isBlank()
                        ) {
                            "Nothing matches these " +
                                "filters. Back clears " +
                                "them."
                        } else {
                            "This source returned " +
                                "nothing here."
                        },
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    // Seanime blank search is a plain
                    // instruction, not a failure: no
                    // report button there.
                    if (!(isSeanime &&
                            activeQuery.isBlank())
                    ) {
                        Spacer(
                            modifier = Modifier
                                .height(16.dp)
                        )
                        FlowRow(
                            horizontalArrangement =
                                Arrangement.spacedBy(
                                    12.dp,
                                    Alignment.CenterHorizontally
                                ),
                            verticalArrangement =
                                Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                shape = RoundedCornerShape(
                                    12.dp
                                ),
                                onClick = {
                                    scope.launch {
                                        // True reload (Patch A):
                                        // reset, not a page-1
                                        // append behind the
                                        // empty state.
                                        loadPage(1, true)
                                    }
                                },
                                modifier = Modifier.tvFocus(
                                    isTv,
                                    RoundedCornerShape(
                                        12.dp
                                    )
                                )
                            ) {
                                Text("Retry")
                            }
                            // Copy report (Patch A): a
                            // catalog-0 empty state is
                            // evidence too — same ledger
                            // as the error screen.
                            OutlinedButton(
                                shape = RoundedCornerShape(
                                    12.dp
                                ),
                                onClick = {
                                    clipboard.setText(
                                        androidx.compose.ui
                                            .text.AnnotatedString(
                                                browseReportCopyText(
                                                    source.name,
                                                    "This source " +
                                                        "returned " +
                                                        "nothing " +
                                                        "here.",
                                                    ledgerReport
                                                )
                                            )
                                    )
                                    reportCopied = true
                                },
                                modifier = Modifier.tvFocus(
                                    isTv,
                                    RoundedCornerShape(
                                        12.dp
                                    )
                                )
                            ) {
                                Text(
                                    if (reportCopied) {
                                        "Copied"
                                    } else {
                                        "Copy report"
                                    }
                                )
                            }
                        }
                    }
                }
            }
            else -> {
                SourceResultsGrid(
                    items = items,
                    posterArt = posterArt,
                    gridState = gridState,
                    sidePad = sidePad,
                    isTv = isTv,
                    loadingMore = loadingMore,
                    moreError = moreError,
                    hasNext = hasNext,
                    sourceName = source.name,
                    onOpenShow = { anime ->
                        com.xanyme.app.ui.components.TvFocusMemory.lastFocusKey =
                            "srcbrowse:${anime.url}"
                        onOpenShow(SourceShowStore.put(source, anime))
                    },
                    onLongClick = { actionAnime = it },
                    onRetryMore = { scope.launch { loadPage(page + 1, false) } },
                    onEndReached = {
                        if (hasNext && !loading && !loadingMore && loadError == null) {
                            scope.launch { loadPage(page + 1, false) }
                        }
                    }
                )
            }
        }
        // Long-press poster actions — only what this screen can
        // really do: play through this source, open the show's
        // page, or add it to the Library.
        actionAnime?.let { anime ->
            PosterActionsDialog(
                title = anime.title,
                isTv = isTv,
                onDismiss = { actionAnime = null },
                onPlay = { playAnime(anime) },
                playLabel = "Play",
                libraryLabel = "Add to Library",
                onToggleLibrary = { addToLibrary(anime) },
                onDetails = {
                    com.xanyme.app.ui.components.TvFocusMemory.lastFocusKey =
                        "srcbrowse:${anime.url}"
                    onOpenShow(SourceShowStore.put(source, anime))
                },
                detailsLabel = "Details"
            )
        }
    }
    // Filter sheet/panel over the page. Phone: the
    // house motion bottom sheet (its dialog Back/scrim
    // land in Cancel). TV: a side panel in this
    // composition, so the screen BackHandler above owns
    // Back and D-pad focus stays in the panel rows.
    if (filterSheetOpen) {
        filterList?.let { filters ->
            SourceFilterSheet(
                sourceName = source.name,
                filters = filters,
                isTv = isTv,
                onApply = { applyFilterSheet() },
                onReset = { resetFilterSheet() },
                onCancel = { cancelFilterSheet() }
            )
        }
    }
    }
}

/**
 * The source page's header, extracted as a seam so the proof
 * tests compose the PRODUCTION header (the BrowseBody lesson:
 * a header no harness composes is a header nobody measures —
 * this one's "~220dp" lived only in comments until the owner's
 * photo convicted it).
 *
 * TV shape (screen-waste fix, 2026-12-02): ONE row, in the
 * spirit of the owner's Browse ruling (one slim row of controls,
 * the results own the rest of the screen). The shipped TV header
 * stacked THREE blocks — name/status row (~71dp), a 64dp search
 * field in 24dp of vertical padding (88), and the 52dp chips row
 * in its padding (60) — ~220dp, 41% of the 540dp screen, before
 * the grid saw a pixel. The grid's viewport was the remaining
 * ~248dp: exactly ONE poster row fit and the rest of the screen
 * read as dead space (owner: "Wasting so much screen"). The
 * one-row header is 72dp (12 top + the 52dp row the chips and
 * the slimmed search field share + 8 bottom): name + status
 * stacked at the left, Popular/Latest, the in-source search as
 * a compact 52dp field, the count with its end-of-list marker,
 * and Back. Every function the stacked header carried is on
 * the row; while searching, the chips give their place to the
 * results line, exactly as the shipped layout behaved. The
 * grid viewport grows ~248 → ~396dp, and the compact rule
 * answers with 6 across × 124dp and a second row half on
 * screen — no dead band. (Two FULL rows cannot exist at
 * 960×540 under the 72dp TopBar: even the 100dp-floor card
 * makes a 220dp row, and 16 + 220 + 24 + 220 = 480 > 468 —
 * the arithmetic is pinned in SourceBrowseHeaderProofTest.)
 *
 * Phone keeps the shipped stacked shape verbatim: the
 * conviction was the TV's fixed 540dp height taxing a
 * height-sized grid, not the phone's taller scrolling page.
 */
/** Source avatar: the source's initial in an accent
 *  ring — compact identity beside the name, both
 *  faces, no artwork fetch. */
@Composable
internal fun SourceHeaderAvatar(
    sourceName: String,
    isTv: Boolean
) {
    Box(
        modifier = Modifier
            .size(if (isTv) 40.dp else 36.dp)
            .clip(CircleShape)
            .background(
                MaterialTheme.colorScheme.primary
                    .copy(alpha = 0.16f)
            )
            .border(
                1.dp,
                MaterialTheme.colorScheme.primary
                    .copy(alpha = 0.45f),
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            sourceName.trim().firstOrNull()
                ?.uppercase() ?: "S",
            color = MaterialTheme.colorScheme.primary,
            fontSize = if (isTv) 17.sp else 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/** Status chip: dot + plain words in one pill —
 *  Working / Checking / Check failed / the action
 *  note — compact, ellipsised, never a banner. */
@Composable
internal fun SourceStatusChip(
    text: String,
    health: SourceStatus,
    modifier: Modifier = Modifier
) {
    val dotColor = when (health) {
        is SourceStatus.Working ->
            MaterialTheme.colorScheme.primary
        is SourceStatus.Failed ->
            MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(
                MaterialTheme.colorScheme.surfaceVariant
                    .copy(alpha = 0.65f)
            )
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text,
            color = if (health is SourceStatus.Failed) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontSize = 12.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun SourceBrowseHeader(
    sourceName: String,
    health: SourceStatus,
    actionNote: String?,
    searchText: String,
    onSearchChange: (String) -> Unit,
    activeQuery: String,
    tab: Int,
    onTabChange: (Int) -> Unit,
    itemCount: Int,
    hasNext: Boolean,
    loading: Boolean,
    sidePad: Dp,
    isTv: Boolean,
    searchModifier: Modifier,
    onBack: () -> Unit,
    showTabs: Boolean = true,
    showFilters: Boolean = false,
    filtersActive: Boolean = false,
    onOpenFilters: () -> Unit = {},
    filtersModifier: Modifier = Modifier
) {
    // One small plain line (owner, 1.22.27): the failed
    // check's full reason used to wrap into a huge banner
    // over this page on phone. The detail lives in Manage
    // (Test again) and Diagnostics, not here.
    val statusText = when (health) {
        is SourceStatus.Working -> if (health.proof.startsWith("Working ·")) health.proof else "Working"
        is SourceStatus.NotProven -> health.reason
        is SourceStatus.Failed -> "Check failed"
        SourceStatus.Testing -> "Checking…"
        SourceStatus.Unknown -> "Not checked yet"
    }
    // The count + end state, always on screen (investigation
    // #4): the grid's own end line sits below the last focusable
    // card, where D-pad scrolling can never reveal it — the
    // list just "stopped". Here the viewer can see how many
    // there are and that the end is real.
    val endMarker =
        if (!hasNext && itemCount > 0 && !loading) "  ·  End of list" else ""
    val searching = searchText.isNotBlank()
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()

    Column(modifier = Modifier.testTag("source_header")) {
        if (isTv) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(start = sidePad, end = sidePad, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SourceHeaderAvatar(sourceName, isTv = true)
                Column(modifier = Modifier.width(190.dp)) {
                    Text(
                        sourceName,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    SourceStatusChip(
                        text = statusText,
                        health = health,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
                if (!searching && showTabs) {
                    // While filters own the list neither
                    // chip is the standing page; tapping
                    // one clears the filters (screen side).
                    com.xanyme.app.ui.components.TvChip(
                        label = "Popular",
                        selected = tab == 0 && !filtersActive,
                        isTv = true,
                        onClick = { onTabChange(0) }
                    )
                    com.xanyme.app.ui.components.TvChip(
                        label = "Latest",
                        selected = tab == 1 && !filtersActive,
                        isTv = true,
                        onClick = { onTabChange(1) }
                    )
                }
                OutlinedTextField(
                    value = searchText,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Search in $sourceName…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchText.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(52.dp).then(searchModifier)
                )
                if (!searching) {
                    Text(
                        text = "$itemCount anime$endMarker",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        maxLines = 1
                    )
                } else if (activeQuery.isNotBlank()) {
                    Text(
                        text = "Results for '$activeQuery'  ·  $itemCount anime$endMarker",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(170.dp)
                    )
                }
                if (showFilters) {
                    // Labelled Filters door on the one TV
                    // row (48dp+ target, dot when filters
                    // are applied) — genre/type filtering
                    // is the source's own list, rendered
                    // generically in the side panel.
                    Box {
                        OutlinedButton(
                            shape = RoundedCornerShape(12.dp),
                            onClick = onOpenFilters,
                            modifier = Modifier
                                .height(48.dp)
                                .then(filtersModifier)
                                .tvFocus(
                                    true,
                                    RoundedCornerShape(12.dp)
                                )
                        ) {
                            Icon(
                                Icons.Filled.Tune,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Filters", fontSize = 15.sp)
                        }
                        if (filtersActive) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        MaterialTheme
                                            .colorScheme.primary
                                    )
                            )
                        }
                    }
                }
                OutlinedButton(shape = RoundedCornerShape(12.dp),
                    onClick = onBack,
                    modifier = Modifier.tvFocus(true, RoundedCornerShape(12.dp))
                ) { Text("Back") }
            }
            // Outcome of a poster action (Play / Add to Library),
            // in plain words under the header — never a silent
            // failure. Conditional: costs nothing at rest.
            actionNote?.let { note ->
                Text(
                    note,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(start = sidePad, end = sidePad, bottom = 4.dp)
                )
            }
        } else {
            // Phone compact header (1.23.18): Row 1
            // 48dp Back + title + Working/status +
            // count; Row 2 search 52dp flexible +
            // Popular/Latest segmented 48dp. Same
            // height while searching (segmented stays
            // tappable — its tap clears the search), long
            // names ellipsise, every
            // target ≥48dp, first poster ~136dp.
            // TV branch above is byte-untouched.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 48dp target + 8dp top padding (P2):
                    // height(48) with top padding left the
                    // Back button 40dp of touch height.
                    .height(56.dp)
                    .padding(
                        start = sidePad, end = sidePad,
                        top = 8.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .width(48.dp).height(48.dp)
                ) {
                    Icon(
                        Icons.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                }
                SourceHeaderAvatar(sourceName, isTv = false)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    sourceName,
                    color = MaterialTheme.colorScheme
                        .onBackground,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                SourceStatusChip(
                    text = actionNote ?: statusText,
                    health = health,
                    modifier = Modifier
                        .width(112.dp)
                        .padding(start = 8.dp)
                )
                Text(
                    text = "$itemCount" +
                        if (endMarker.isNotBlank()) {
                            " · End"
                        } else {
                            ""
                        },
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant,
                    fontSize = 13.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = sidePad, end = sidePad,
                        top = 8.dp, bottom = 4.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement =
                    Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchText,
                    onValueChange = onSearchChange,
                    placeholder = {
                        Text(
                            "Search in $sourceName…",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = null
                        )
                    },
                    trailingIcon = {
                        if (searchText.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    onSearchChange("")
                                }
                            ) {
                                Icon(
                                    Icons.Filled.Clear,
                                    contentDescription = "Clear"
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .then(searchModifier)
                )
                if (showTabs) {
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                MaterialTheme.colorScheme
                                    .surfaceVariant
                            )
                            .padding(0.dp),
                        horizontalArrangement =
                            Arrangement.spacedBy(0.dp)
                    ) {
                        for ((index, label) in
                            listOf("Popular", "Latest")
                                .withIndex()
                        ) {
                            val selected = tab == index &&
                                !searching && !filtersActive
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(
                                        RoundedCornerShape(9.dp)
                                    )
                                    .background(
                                        if (selected) {
                                            MaterialTheme
                                                .colorScheme
                                                .primary
                                        } else {
                                            androidx.compose.ui
                                                .graphics.Color
                                                .Transparent
                                        }
                                    )
                                    // Always tappable: while
                                    // searching/filtering the
                                    // tap clears back to the
                                    // plain catalogue.
                                    .clickable {
                                        onTabChange(index)
                                    }
                                    .padding(
                                        horizontal = 14.dp
                                    ),
                                contentAlignment =
                                    Alignment.Center
                            ) {
                                Text(
                                    label,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    color = if (selected) {
                                        MaterialTheme
                                            .colorScheme
                                            .onPrimary
                                    } else {
                                        MaterialTheme
                                            .colorScheme
                                            .onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
                if (showFilters) {
                    // 48dp Filters door beside the
                    // segmented control; dot = filters
                    // applied. Icon-only so the search
                    // field keeps its width (compact,
                    // never small targets).
                    Box {
                        OutlinedButton(
                            shape = RoundedCornerShape(12.dp),
                            onClick = onOpenFilters,
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier
                                .width(48.dp).height(48.dp)
                                .then(filtersModifier)
                        ) {
                            Icon(
                                Icons.Filled.Tune,
                                contentDescription = "Filters",
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        if (filtersActive) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(5.dp)
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        MaterialTheme
                                            .colorScheme.primary
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The source-browse results grid, extracted verbatim from
 * SourceBrowseScreen (investigation #4, 2026-12-02) so the proof
 * tests compose the PRODUCTION grid — the real SourcePosterCard,
 * the real column/card math's output, the real footer items —
 * with source-shaped data, instead of a hand-built stand-in.
 * [onEndReached] is the pagination fix's composed-side trigger
 * hook: the screen passes its next-page load; the grid decides
 * when the end is near.
 */
@Composable
internal fun SourceResultsGrid(
    items: List<SAnime>,
    posterArt: Map<String, String> = emptyMap(),
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    sidePad: Dp,
    isTv: Boolean,
    loadingMore: Boolean,
    moreError: String?,
    hasNext: Boolean,
    sourceName: String,
    onOpenShow: (SAnime) -> Unit,
    onLongClick: (SAnime) -> Unit,
    onRetryMore: () -> Unit,
    onEndReached: () -> Unit
) {
    // Compact sizing from the MEASURED grid viewport (owner:
    // "Compact", 2026-12-02), the same rule as Browse. Under
    // the shipped ~220dp header this grid's viewport was only
    // ~248dp, where the rule landed on 7 across × 102dp (art
    // 153, row 223) — one full row and a 9dp sliver, the rest
    // of the screen dead (owner: "Wasting so much screen").
    // Under the slim one-row header (72dp, see
    // SourceBrowseHeader) the viewport is ~396dp and the same
    // rule lands on 6 across × 124dp (art 186, row 256) with
    // the second row half on screen.
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val navClearance =
        com.xanyme.app.ui.components.rememberPhoneNavClearance()
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
    ) {
        val density = LocalDensity.current
        val viewportWDp = with(density) { constraints.maxWidth.toDp() }.value.toInt()
        val viewportHDp = with(density) { constraints.maxHeight.toDp() }.value.toInt()
        // Glow room (Patch E): as Browse — phone spacing
        // widens with side padding compensating, TV gains
        // top/bottom padding; both off is shipped exactly.
        val sourceGlowRoom =
            com.xanyme.app.ui.theme.AppearanceStore.glowRoom
        val (gridColumns, gridCardW, gridCardH) = if (isTv) {
            val (cols, w) = com.xanyme.app.ui.components.compactGridSizing(
                availableWidthDp = viewportWDp,
                gridViewportHeightDp = viewportHDp,
                titleBlockDp = com.xanyme.app.ui.components.POSTER_BLOCK_TITLE_ONLY_DP,
                sidePadDp = sidePad.value.toInt(),
                baseColumns = com.xanyme.app.ui.components.compactBaseColumns(viewportWDp)
            )
            Triple(GridCells.Fixed(cols), w.dp, (w * 1.5f).dp)
        } else {
            val cols = com.xanyme.app.ui.components
                .phoneGridColumns(viewportWDp)
            val spacing = ad.dp(
                if (sourceGlowRoom) 18f else 12f
            ).value.toInt()
            val sideGlowDp = sidePad.value.toInt() -
                if (sourceGlowRoom) {
                    (ad.dp(3f).value * (cols - 1)).toInt()
                } else {
                    0
                }
            val w = (viewportWDp - sideGlowDp * 2 -
                spacing * (cols - 1)) / cols
            Triple(GridCells.Fixed(cols), w.dp, (w * 1.5f).dp)
        }
    val sourceCols = if (isTv) {
        0
    } else {
        com.xanyme.app.ui.components
            .phoneGridColumns(viewportWDp)
    }
    val sourceSidePad = if (sourceGlowRoom && !isTv) {
        sidePad - ad.dp(3f) * (sourceCols - 1)
    } else {
        sidePad
    }
    LazyVerticalGrid(
        columns = gridColumns,
        state = gridState,
        // TV safe margins on the sides (1.2.0): the
        // grid previously padded 16dp all round, which
        // put the outer columns under the TV's crop.
        contentPadding = PaddingValues(
            start = sourceSidePad, end = sourceSidePad,
            top = if (isTv) {
                if (sourceGlowRoom) 24.dp else 16.dp
            } else {
                ad.dp(if (sourceGlowRoom) 22f else 16f)
            },
            bottom = if (isTv) {
                if (sourceGlowRoom) 24.dp else 16.dp
            } else {
                navClearance
            }
        ),
        horizontalArrangement = Arrangement.spacedBy(
            if (isTv) {
                24.dp
            } else {
                ad.dp(if (sourceGlowRoom) 18f else 12f)
            }
        ),
        verticalArrangement = Arrangement.spacedBy(
            if (isTv) {
                24.dp
            } else {
                ad.dp(if (sourceGlowRoom) 18f else 12f)
            }
        ),
        modifier = Modifier.fillMaxSize()
            .testTag("source_grid")
    ) {
        gridItemsIndexed(items, key = { _, anime -> "srcbrowse-${anime.url}" }, contentType = { _, _ -> "poster" }) { index, anime ->
            // Pagination, composed-side trigger (investigation
            // #4): when the LAST cell composes — which is what
            // D-pad scrolling to the end of the list produces —
            // ask for the next page. The screen's scroll trigger
            // (snapshotFlow over visible items) stays as the
            // second leg; this leg cannot be stalled by a layout
            // flow that never re-emits, and it also fills a first
            // page too short to scroll. The screen guards the
            // call (hasNext / already loading), and the effect is
            // keyed on the list size so an errored page does not
            // retry in a loop.
            if (index == items.lastIndex) {
                LaunchedEffect(items.size) { onEndReached() }
            }
            SourcePosterCard(
                anime = anime,
                width = gridCardW,
                height = gridCardH,
                isTv = isTv,
                staggerIndex = index,
                staggerKey = "srcbrowse:$sourceName:${anime.url}",
                onClick = { onOpenShow(anime) },
                onLongClick = { onLongClick(anime) },
                posterOverride = posterArt[
                    com.xanyme.app.data
                        .seanimeTitleNorm(anime.title)
                ],
                modifier = if (isTv) {
                    Modifier.tvRestoreFocusKey("srcbrowse:${anime.url}")
                } else {
                    Modifier
                }
            )
        }
        if (loadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    com.xanyme.app.ui.theme.MotionProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (moreError != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        moreError!!,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(shape = RoundedCornerShape(12.dp), onClick = onRetryMore) {
                        Text("Retry")
                    }
                }
            }
        }
        if (!hasNext && !loadingMore && moreError == null && items.isNotEmpty()) {
            // The end of the list, in plain words
            // (1.2.0, item 4) — Popular and Latest
            // both land here instead of just stopping.
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "That's everything $sourceName lists here.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
    }
}

/**
 * The source's own filters (genre, type, status, sort —
 * whatever the extension declares; nothing is invented
 * here), rendered generically from the AnimeFilter API.
 * Phone: house motion bottom sheet. TV: side panel with
 * D-pad rows. The sheet edits the session's live filter
 * instance; Cancel restores the open-time snapshot,
 * Reset the source defaults, Apply reloads page 1 —
 * all owned by the screen, this is presentation only.
 */
@Composable
private fun SourceFilterSheet(
    sourceName: String,
    filters: AnimeFilterList,
    isTv: Boolean,
    onApply: () -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit
) {
    // Filter states are plain vars on the extension's
    // instances, not snapshot state: every edit bumps
    // this tick so rows repaint from the live values.
    var tick by remember { mutableStateOf(0) }
    val bump: () -> Unit = { tick++ }
    if (isTv) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        androidx.compose.ui.graphics.Color.Black
                            .copy(alpha = 0.55f)
                    )
                    .clickable { onCancel() }
            )
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(440.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(vertical = 16.dp)
            ) {
                FilterSheetContent(
                    sourceName = sourceName,
                    filters = filters,
                    isTv = true,
                    tick = tick,
                    bump = bump,
                    onApply = onApply,
                    onReset = { onReset(); bump() },
                    onCancel = onCancel,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    } else {
        com.xanyme.app.ui.theme.MotionBottomSheet(
            isTv = false,
            onDismiss = onCancel
        ) {
            FilterSheetContent(
                sourceName = sourceName,
                filters = filters,
                isTv = false,
                tick = tick,
                bump = bump,
                onApply = onApply,
                onReset = { onReset(); bump() },
                onCancel = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 620.dp)
                    .padding(bottom = 16.dp)
            )
        }
    }
}

@Composable
private fun FilterSheetContent(
    sourceName: String,
    filters: AnimeFilterList,
    isTv: Boolean,
    tick: Int,
    bump: () -> Unit,
    onApply: () -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = remember(filters, tick) {
        buildFilterRows(filters)
    }
    val firstActionable = rows.indexOfFirst {
        it !is FilterSheetRow.Label &&
            it !is FilterSheetRow.SeparatorRow &&
            it !is FilterSheetRow.TextRow
    }
    Column(modifier = modifier) {
        Text(
            "Filters",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = if (isTv) 22.sp else 19.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(
                start = 20.dp, end = 20.dp, top = 8.dp
            )
        )
        Text(
            sourceName,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                start = 20.dp, end = 20.dp, bottom = 8.dp
            )
        )
        LazyColumn(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .testTag("source_filter_list")
        ) {
            listItemsIndexed(
                rows,
                key = { index, _ -> "filter-row-$index" }
            ) { index, row ->
                FilterSheetRowView(
                    row = row,
                    isTv = isTv,
                    bump = bump,
                    modifier = if (isTv &&
                        index == firstActionable
                    ) {
                        Modifier.tvInitialFocus()
                    } else {
                        Modifier
                    }
                )
            }
        }
        // Sticky footer: always reachable without
        // scrolling the whole genre list back.
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp)
        ) {
            OutlinedButton(
                shape = RoundedCornerShape(12.dp),
                onClick = onCancel,
                modifier = Modifier
                    .weight(1f).height(52.dp)
                    .tvFocus(isTv, RoundedCornerShape(12.dp))
            ) { Text("Cancel", fontSize = 15.sp) }
            OutlinedButton(
                shape = RoundedCornerShape(12.dp),
                onClick = onReset,
                modifier = Modifier
                    .weight(1f).height(52.dp)
                    .tvFocus(isTv, RoundedCornerShape(12.dp))
            ) { Text("Reset", fontSize = 15.sp) }
            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = onApply,
                colors = androidx.compose.material3
                    .ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme
                            .colorScheme.primary,
                        contentColor = MaterialTheme
                            .colorScheme.onPrimary
                    ),
                modifier = Modifier
                    .weight(1f).height(52.dp)
                    .tvFocus(isTv, RoundedCornerShape(12.dp))
            ) {
                Text(
                    "Apply",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** One flattened sheet row. Select/Sort values flatten
 *  to one row each so a long value list stays lazy and
 *  every value is its own D-pad stop. */
private sealed interface FilterSheetRow {
    val depth: Int

    data class Label(
        val text: String,
        override val depth: Int = 0
    ) : FilterSheetRow

    data class SeparatorRow(
        val text: String,
        override val depth: Int = 0
    ) : FilterSheetRow

    data class TextRow(
        val filter: AnimeFilter.Text,
        override val depth: Int = 0
    ) : FilterSheetRow

    data class CheckRow(
        val filter: AnimeFilter.CheckBox,
        override val depth: Int = 0
    ) : FilterSheetRow

    data class TriRow(
        val filter: AnimeFilter.TriState,
        override val depth: Int = 0
    ) : FilterSheetRow

    data class SelectValueRow(
        val filter: AnimeFilter.Select<*>,
        val index: Int,
        override val depth: Int = 0
    ) : FilterSheetRow

    data class SortValueRow(
        val filter: AnimeFilter.Sort,
        val index: Int,
        override val depth: Int = 0
    ) : FilterSheetRow

    data class SortDirectionRow(
        val filter: AnimeFilter.Sort,
        override val depth: Int = 0
    ) : FilterSheetRow
}

private fun buildFilterRows(
    filters: AnimeFilterList
): List<FilterSheetRow> {
    val rows = ArrayList<FilterSheetRow>()
    fun add(filter: AnimeFilter<*>, depth: Int) {
        when (filter) {
            is AnimeFilter.Header ->
                rows.add(FilterSheetRow.Label(filter.name, depth))
            is AnimeFilter.Separator ->
                rows.add(
                    FilterSheetRow.SeparatorRow(filter.name, depth)
                )
            is AnimeFilter.Text ->
                rows.add(FilterSheetRow.TextRow(filter, depth))
            is AnimeFilter.CheckBox ->
                rows.add(FilterSheetRow.CheckRow(filter, depth))
            is AnimeFilter.TriState ->
                rows.add(FilterSheetRow.TriRow(filter, depth))
            is AnimeFilter.Select<*> -> {
                rows.add(FilterSheetRow.Label(filter.name, depth))
                filter.values.indices.forEach { index ->
                    rows.add(
                        FilterSheetRow.SelectValueRow(
                            filter, index, depth + 1
                        )
                    )
                }
            }
            is AnimeFilter.Sort -> {
                rows.add(FilterSheetRow.Label(filter.name, depth))
                filter.values.indices.forEach { index ->
                    rows.add(
                        FilterSheetRow.SortValueRow(
                            filter, index, depth + 1
                        )
                    )
                }
                rows.add(
                    FilterSheetRow.SortDirectionRow(
                        filter, depth + 1
                    )
                )
            }
            is AnimeFilter.Group<*> -> {
                // Genre lands here: a Group of TriState /
                // CheckBox children, rendered as-is.
                rows.add(FilterSheetRow.Label(filter.name, depth))
                if (depth == 0) {
                    for (child in filter.state) {
                        if (child is AnimeFilter<*>) {
                            add(child, depth + 1)
                        }
                    }
                }
            }
        }
    }
    for (filter in filters) add(filter, 0)
    return rows
}

@Composable
private fun FilterSheetRowView(
    row: FilterSheetRow,
    isTv: Boolean,
    bump: () -> Unit,
    modifier: Modifier = Modifier
) {
    val indent = (20 + row.depth * 20).dp
    val rowHeight = if (isTv) 52.dp else 48.dp
    when (row) {
        is FilterSheetRow.Label -> {
            if (row.text.isNotBlank()) {
                Text(
                    row.text,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = if (isTv) 17.sp else 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = modifier.padding(
                        start = indent, end = 20.dp,
                        top = 16.dp, bottom = 6.dp
                    )
                )
            }
        }
        is FilterSheetRow.SeparatorRow -> {
            Column(modifier = modifier) {
                if (row.text.isNotBlank()) {
                    Text(
                        row.text,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(
                            start = indent, end = 20.dp,
                            top = 14.dp, bottom = 4.dp
                        )
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = indent, end = 20.dp,
                            top = 6.dp, bottom = 6.dp
                        )
                        .height(1.dp)
                        .background(
                            MaterialTheme.colorScheme
                                .surfaceVariant
                        )
                )
            }
        }
        is FilterSheetRow.TextRow -> {
            OutlinedTextField(
                value = row.filter.state,
                onValueChange = {
                    row.filter.state = it
                    bump()
                },
                label = { Text(row.filter.name) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = modifier
                    .fillMaxWidth()
                    .padding(
                        start = indent, end = 20.dp,
                        top = 6.dp, bottom = 6.dp
                    )
            )
        }
        is FilterSheetRow.CheckRow -> {
            FilterChoiceRow(
                label = row.filter.name,
                trailing = if (row.filter.state) {
                    "On"
                } else {
                    "Off"
                },
                chosen = row.filter.state,
                isTv = isTv,
                indent = indent,
                rowHeight = rowHeight,
                modifier = modifier,
                onClick = {
                    row.filter.state = !row.filter.state
                    bump()
                }
            )
        }
        is FilterSheetRow.TriRow -> {
            // Plain words, tap cycles
            // Ignore → Include → Exclude.
            FilterChoiceRow(
                label = row.filter.name,
                trailing = triStateLabel(row.filter.state),
                chosen = row.filter.state !=
                    AnimeFilter.TriState.STATE_IGNORE,
                isTv = isTv,
                indent = indent,
                rowHeight = rowHeight,
                modifier = modifier,
                onClick = {
                    row.filter.state =
                        triStateNext(row.filter.state)
                    bump()
                }
            )
        }
        is FilterSheetRow.SelectValueRow -> {
            val chosen = row.filter.state == row.index
            FilterChoiceRow(
                label = row.filter.values[row.index]
                    ?.toString().orEmpty(),
                trailing = if (chosen) "Selected" else "",
                chosen = chosen,
                isTv = isTv,
                indent = indent,
                rowHeight = rowHeight,
                modifier = modifier,
                onClick = {
                    row.filter.state = row.index
                    bump()
                }
            )
        }
        is FilterSheetRow.SortValueRow -> {
            val selection = row.filter.state
            val chosen = selection?.index == row.index
            FilterChoiceRow(
                label = row.filter.values[row.index],
                trailing = when {
                    !chosen -> ""
                    selection?.ascending == true -> "Ascending"
                    else -> "Descending"
                },
                chosen = chosen,
                isTv = isTv,
                indent = indent,
                rowHeight = rowHeight,
                modifier = modifier,
                onClick = {
                    // Tap the standing value again to
                    // flip its direction (Aniyomi rule).
                    row.filter.state =
                        AnimeFilter.Sort.Selection(
                            index = row.index,
                            ascending = if (chosen &&
                                selection != null
                            ) {
                                !selection.ascending
                            } else {
                                selection?.ascending ?: false
                            }
                        )
                    bump()
                }
            )
        }
        is FilterSheetRow.SortDirectionRow -> {
            val selection = row.filter.state
            FilterChoiceRow(
                label = "Order",
                trailing = when {
                    selection == null -> "Default"
                    selection.ascending -> "Ascending"
                    else -> "Descending"
                },
                chosen = selection != null,
                isTv = isTv,
                indent = indent,
                rowHeight = rowHeight,
                modifier = modifier,
                onClick = {
                    if (selection != null) {
                        row.filter.state =
                            AnimeFilter.Sort.Selection(
                                selection.index,
                                !selection.ascending
                            )
                        bump()
                    }
                }
            )
        }
    }
}

/** One tappable filter row: plain label left, plain
 *  state word right, check when chosen, visible TV
 *  focus ring. Compact height, never a small target. */
@Composable
private fun FilterChoiceRow(
    label: String,
    trailing: String,
    chosen: Boolean,
    isTv: Boolean,
    indent: Dp,
    rowHeight: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(
                if (chosen) {
                    Modifier.background(
                        MaterialTheme.colorScheme.primary
                            .copy(alpha = 0.14f)
                    )
                } else {
                    Modifier
                }
            )
            .tvFocus(isTv, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .heightIn(min = rowHeight)
            .padding(start = indent - 8.dp, end = 12.dp)
    ) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = if (isTv) 16.sp else 15.sp,
            fontWeight = if (chosen) {
                FontWeight.SemiBold
            } else {
                FontWeight.Normal
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing.isNotEmpty()) {
            Text(
                trailing,
                color = if (chosen) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
        if (chosen) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
