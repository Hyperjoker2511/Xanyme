package com.xanyme.app.ui.screens

import com.xanyme.app.ui.theme.motionIncoming

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.MalApi
import com.xanyme.app.data.MalAuth
import com.xanyme.app.data.DetailsPartialSeedCache
import com.xanyme.app.data.Media
import com.xanyme.app.data.SourceHealth
import com.xanyme.app.data.SourceShowStore
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.data.plainUserReason
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.xanyme.app.ui.components.PosterActionsDialog
import com.xanyme.app.ui.components.PosterCard
import com.xanyme.app.ui.components.cardGlowShadow
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.components.tvRestoreFocus
import com.xanyme.app.ui.components.tvRestoreFocusKey
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.components.trackFocusGate
import com.xanyme.app.ui.tv.LocalTvFocusReporter
import com.xanyme.app.ui.tv.LocalTvShellFocus
import com.xanyme.app.ui.tv.TvPageFocusHost
import com.xanyme.app.ui.theme.AccentStore
import com.xanyme.app.ui.tv.LocalTvScale
import com.xanyme.app.ui.tv.TvColors
import com.xanyme.app.ui.tv.du
import com.xanyme.app.ui.tv.su
import com.xanyme.app.ui.tv.tvFloatFocus
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.SAnime
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val GENRE_LINKS = listOf("Action", "Romance", "Comedy", "Fantasy", "Drama", "Sci-Fi")

// Recent searches persist in DataStore preferences (1.1.1) — one
// newline-joined string so the newest-first order survives, capped
// at 8. The screen's own store; nothing else reads it.
private val android.content.Context.searchStore: DataStore<Preferences> by preferencesDataStore(name = "xanyme_search")
private val RECENT_KEY = stringPreferencesKey("recent_queries")

/**
 * Poster card for one source-search hit, mirroring PosterCard's
 * treatment (sized request on TV, accent ring + grow on focus,
 * title at most 2 lines).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SourceHitCard(
    anime: SAnime,
    width: Dp,
    height: Dp,
    isTv: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    // Card roundness reaches source cards too (was fixed
    // 14dp, ignoring the Appearance pick on both faces).
    val cardShape = RoundedCornerShape(
        com.xanyme.app.ui.theme.AppearanceStore.cardRoundnessDp.dp
    )
    // Patch D focus grow on the token spring (was an
    // instant snap that also scaled in Reduced).
    val hitFocusScale by androidx.compose.animation.core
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
            label = "sourceHitFocusScale"
        )
    Column(
        modifier = modifier
            .width(width)
            .onFocusChanged { state -> focused = state.isFocused || state.hasFocus }
            .then(
                if (onLongClick != null) {
                    Modifier
                        .onPreviewKeyEvent { event ->
                            val isMenu = event.key == Key.Menu && event.type == KeyEventType.KeyDown
                            val isLongCenter = event.type == KeyEventType.KeyUp &&
                                (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter) &&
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
                    scaleX = hitFocusScale
                    scaleY = hitFocusScale
                }
                .then(
                    // Patch E ring replaces the plain focus
                    // border (no double outline).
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
                // Card glow + ring (Patch E): every card on
                // phone, the focused one on TV.
                .cardGlowShadow(
                    cardShape,
                    active = !isTv || focused,
                    elevation = 20.dp,
                    alpha = 0.75f
                )
                .clip(cardShape)
                .background(com.xanyme.app.ui.theme.SurfaceFill)
        ) {
            val density = LocalDensity.current
            // Sized + EXACT + size-keyed on BOTH faces
            // (1.22.13): the phone's bare-URL model let a
            // small constraint-sized decode poison Coil's
            // URL-only memory cache for larger slots.
            val thumbUrl = com.xanyme.app.data
                .upgradeAniListCoverUrl(anime.thumbnail_url).orEmpty()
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
                    titleFontSize = if (isTv) 17.sp else 14.sp,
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
            Spacer(
                modifier = Modifier.height(
                    // Compact rows (Patch F1): tighter gap.
                    if (com.xanyme.app.ui.theme.AppearanceStore
                            .cardStyle ==
                        com.xanyme.app.ui.theme.AppearanceStore
                            .CARD_STYLE_COMPACT
                    ) {
                        4.dp
                    } else {
                        10.dp
                    }
                )
            )
            Text(
                text = anime.title,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = if (isTv) 17.sp else 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (com.xanyme.app.ui.theme
                        .AppearanceStore.cardStyle ==
                    com.xanyme.app.ui.theme.AppearanceStore
                        .CARD_STYLE_COMPACT
                ) {
                    1
                } else {
                    2
                },
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SearchScreen(
    isTv: Boolean,
    db: com.xanyme.app.data.AppDatabase,
    onOpenDetails: (Int) -> Unit,
    onOpenSourceShow: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Media>>(emptyList()) }
    var sourceResults by remember { mutableStateOf<List<Pair<AnimeCatalogueSource, List<SAnime>>>>(emptyList()) }
    var sourceErrors by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    // Row 350: provenance under source names in
    // search — a Seanime Anikoto and a repo Anikoto
    // are different origins, never identical
    // "From Anikoto" headings. Joined by package +
    // name identity, Seanime by its package shape.
    val installedRows by db.source().all()
        .collectAsState(initial = emptyList())
    fun provenanceSuffix(
        source: AnimeCatalogueSource
    ): String {
        val pkg = LoadedExtensions.pkgOf(source.id)
        val row = installedRows.firstOrNull {
            !pkg.isNullOrBlank() && it.pkg == pkg &&
                it.name.equals(source.name, true)
        }
        val label = com.xanyme.app.data
            .sourceProvenanceLabel(
                row?.repoUrl, row?.origin, pkg
            )
        return if (row == null &&
            !com.xanyme.app.data.isSeanimePkg(pkg)
        ) {
            ""
        } else {
            " · $label"
        }
    }
    var searching by remember { mutableStateOf(false) }
    // The query whose PRIMARY search has actually
    // completed. "No results" may only show for this
    // exact query — never for a query still debouncing
    // or in flight (owner: "No AniList results" showed,
    // then results arrived late under it).
    var completedQuery by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(false) }
    // Search honesty (1.17.11, audit D6): true when the
    // AniList search itself FAILED, as opposed to succeeding
    // with no matches - the empty state below says which.
    var searchFailed by remember { mutableStateOf(false) }
    // 1.22.13: search's PRIMARY is the viewer's primary
    // tracker (AniList or MyAnimeList, Settings) — sources
    // are a separate secondary section below, never the
    // search itself. The label/failure line name whichever
    // tracker actually answered (or didn't).
    var primaryLabel by remember {
        mutableStateOf(
            if (MalAuth.primaryTracker(context) == MalAuth.TRACKER_MAL) {
                "MyAnimeList"
            } else {
                "AniList"
            }
        )
    }
    var primaryFailureLine by remember { mutableStateOf<String?>(null) }
    var sourcesSearching by remember { mutableStateOf(false) }
    // Result kind (Crunchyroll study A9, 1.1.9): Series (posters,
    // as before) or Episodes (episode-title matches with their
    // S# E# context). Swapping kinds is instant — no animation.
    var kind by remember { mutableStateOf(0) }
    // Recent searches, persisted in DataStore (newest first).
    val recent by context.searchStore.data
        .map { prefs -> prefs[RECENT_KEY]?.split("\n")?.filter { it.isNotBlank() } ?: emptyList() }
        .collectAsState(initial = emptyList())
    // "Popular" row: the current trending titles — each chip fills
    // the field and runs that search in one focus stop.
    var popular by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) {
        popular = try {
            AniListApi.trending(1, 8).map { it.titleText() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    // Long-press action targets.
    var actionMedia by remember { mutableStateOf<Media?>(null) }
    var actionSourceHit by remember { mutableStateOf<Pair<AnimeCatalogueSource, SAnime>?>(null) }

    fun recordSearch(raw: String) {
        val q = raw.trim()
        if (q.isBlank()) return
        scope.launch {
            context.searchStore.edit { prefs ->
                val current = prefs[RECENT_KEY]?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
                prefs[RECENT_KEY] = (listOf(q) + current.filter { !it.equals(q, ignoreCase = true) })
                    .take(8)
                    .joinToString("\n")
            }
        }
    }

    fun clearRecents() {
        scope.launch { context.searchStore.edit { it.remove(RECENT_KEY) } }
    }

    // Debounced live search (1.22.13): the PRIMARY tracker
    // first — AniList, or MyAnimeList when the viewer picked
    // it as primary in Settings — published on its own under
    // its own heading. Installed sources are searched only
    // AFTER, and land in their separate secondary section;
    // they never stand in for the tracker search, and a
    // tracker failure/empty is said out loud above them
    // instead of being hidden by source hits (the owner's
    // "search searches sources, not AniList/MAL").
    LaunchedEffect(query) {
        if (query.isBlank()) {
            completedQuery = null
            results = emptyList()
            sourceResults = emptyList()
            sourceErrors = emptyList()
            searching = false
            sourcesSearching = false
            error = false
            searchFailed = false
            primaryFailureLine = null
            return@LaunchedEffect
        }
        // Searching IMMEDIATELY, before the debounce: the
        // old order waited 300 ms with the previous
        // query's empty/error state still on screen, so a
        // fresh query flashed "No AniList results" before
        // its search even started.
        searching = true; error = false; searchFailed = false
        primaryFailureLine = null
        sourcesSearching = false
        sourceResults = emptyList()
        sourceErrors = emptyList()
        val q = query.trim()
        delay(300)
        // A newer query cancels this run (LaunchedEffect
        // key); if a call below swallowed that
        // cancellation, ensureActive rethrows it here and
        // after every publish point, so stale results
        // never land under the new query.
        currentCoroutineContext().ensureActive()
        val primaryIsMal =
            MalAuth.primaryTracker(context) == MalAuth.TRACKER_MAL
        primaryLabel = if (primaryIsMal) "MyAnimeList" else "AniList"
        val list: List<Media> = if (primaryIsMal) {
            val hits = MalApi.searchAnime(context, q, 24)
            currentCoroutineContext().ensureActive()
            when {
                hits == null -> {
                    searchFailed = true
                    primaryFailureLine = "Couldn't reach MyAnimeList"
                    emptyList()
                }
                hits.isEmpty() -> emptyList()
                else -> {
                    // MAL order is the ranking; AniList only
                    // supplies the id Details/library key on.
                    val lookup = AniListApi.mediaByMalIds(hits.map { it.malId })
                    currentCoroutineContext().ensureActive()
                    val byMalId = lookup.media
                        .mapNotNull { m -> m.idMal?.let { it to m } }
                        .toMap()
                    val mapped = hits.mapNotNull { byMalId[it.malId] }
                        .distinctBy { it.id }
                    if (mapped.isEmpty() && lookup.lookupFailed) {
                        searchFailed = true
                        primaryFailureLine =
                            "MyAnimeList found matches, but they " +
                                "couldn't be opened just now"
                    }
                    mapped
                }
            }
        } else {
            val detailed = AniListApi.searchDetailed(q, 1, 24)
            currentCoroutineContext().ensureActive()
            searchFailed = detailed == null
            if (searchFailed) {
                primaryFailureLine = "Couldn't reach AniList"
            }
            (detailed?.first ?: emptyList()).distinctBy { it.id }
        }
        currentCoroutineContext().ensureActive()
        results = list
        completedQuery = q
        // Primary results show now, under their heading;
        // sources stream into their own section after.
        searching = false
        sourcesSearching = true

        val hits = mutableListOf<Pair<AnimeCatalogueSource, List<SAnime>>>()
        val failures = mutableListOf<Pair<String, String>>()
        for (source in LoadedExtensions.enabled()) {
            // Manual search tries every enabled source, even one whose
            // background self-test failed (Aniyomi shape).
            try {
                // Manual: the viewer's own search goes straight
                // to the source (Aniyomi shape), never gated.
                val found = ExtensionBridge.search(source, q, manual = true)
                // A newer query supersedes this run: never let
                // a slow source write its hits under it.
                currentCoroutineContext().ensureActive()
                if (found.isNotEmpty()) {
                    // Secondary section: a capped row per
                    // source, not a second catalogue.
                    hits += source to found.take(12)
                    sourceResults = hits.toList()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                run {
                    // Plain words on screen (1.1.9); the full
                    // error is saved to Diagnostics.
                    failures += (source.name + provenanceSuffix(source)) to t.plainUserReason()
                    com.xanyme.app.data.Diagnostics.record(
                        db, source.name, source.id.toString(), "Searching from Search", t
                    )
                }
            }
        }
        currentCoroutineContext().ensureActive()
        sourceResults = hits
        sourceErrors = failures
        sourcesSearching = false
        // Full-screen empty only when the primary AND every
        // source came back empty; otherwise the primary's own
        // empty/failure line sits above the sources section.
        error = list.isEmpty() && hits.isEmpty()
    }

    // Phone card width fills its grid cell exactly
    // (1.18.3 alignment: fixed 112dp left a ragged gap
    // in every cell). 3 columns, sidePad + 12dp gaps.
    val phoneCardW = (
        (androidx.compose.ui.platform.LocalConfiguration.current
            .screenWidthDp - 32 - 24) / 3
        ).dp
    val cardW = if (isTv) 280.dp else phoneCardW
    val cardH = if (isTv) 420.dp else phoneCardW * 1.5f
    val sidePad = com.xanyme.app.ui.components.SafeMargins.margin(context, isTv)
    // Returning from a show: its poster reclaims focus instead of
    // the search box claiming initial focus again.
    val returningToPoster = remember {
        TvFocusMemory.lastDetailsId != null || TvFocusMemory.lastFocusKey != null
    }
    val searchFocus = if (isTv && !returningToPoster) Modifier.tvInitialFocus() else Modifier

    Column(modifier = Modifier.fillMaxSize()) {
        if (isTv) {
            // TV Search in the Zangetsu frame (spec §3.6 as
            // corrected by C-B11): keyboard zone + results zone.
            // The data path above (AniList + sources, debounced)
            // is unchanged — presentation only. The phone layout
            // below is untouched.
            TvSearchContent(
                query = query,
                onQueryChange = { query = it },
                searching = searching,
                completedQuery = completedQuery,
                error = error,
                searchFailed = searchFailed,
                primaryLabel = primaryLabel,
                primaryFailureLine = primaryFailureLine,
                sourcesSearching = sourcesSearching,
                kind = kind,
                onKindChange = { kind = it },
                results = results,
                sourceResults = sourceResults,
                sourceErrors = sourceErrors,
                provenanceSuffix = { provenanceSuffix(it) },
                recent = recent,
                popular = popular,
                onClearRecents = { clearRecents() },
                onOpenDetails = { m ->
                    recordSearch(query)
                    DetailsPartialSeedCache.put(m)
                    onOpenDetails(m.id)
                },
                onOpenSourceHit = { (source, anime) ->
                    recordSearch(query)
                    TvFocusMemory.lastFocusKey = "searchsrc:${anime.url}"
                    onOpenSourceShow(SourceShowStore.put(source, anime))
                },
                onLongClickMedia = { actionMedia = it },
                onLongClickSourceHit = { actionSourceHit = it },
                actionMedia = actionMedia,
                actionSourceHit = actionSourceHit,
                onDismissActions = { actionMedia = null; actionSourceHit = null },
                onActionOpenMedia = {
                    actionMedia?.let { m ->
                        DetailsPartialSeedCache.put(m)
                        onOpenDetails(m.id)
                    }
                },
                onActionOpenSource = {
                    actionSourceHit?.let { (source, anime) ->
                        recordSearch(query)
                        onOpenSourceShow(SourceShowStore.put(source, anime))
                    }
                }
            )
            return@Column
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search anime…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            // The field's focus is a thick violet outline
            // (Crunchyroll study A9): the focused border is the
            // accent's focus job, at the field's full 2dp weight.
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.25f),
                focusedTextColor = MaterialTheme.colorScheme.onBackground,
                unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                cursorColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad, vertical = 12.dp)
                .height(64.dp)
                .then(searchFocus)
        )

        // Kind tabs (A9): Series / Episodes, filled-block style
        // like the Details tab bar; the swap below is instant.
        if (query.isNotBlank()) {
            androidx.compose.foundation.layout.Row(
                modifier = Modifier
                    .padding(horizontal = sidePad)
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(com.xanyme.app.ui.theme.SurfaceVariantDark)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for ((index, label) in listOf("Series", "Episodes").withIndex()) {
                    val selected = kind == index
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(22.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                            // Visible focus + a taller D-pad
                            // target (1.2.0 sweep): this custom
                            // tab previously had NO focus treatment
                            // at all.
                            .tvFocus(isTv, RoundedCornerShape(22.dp))
                            .clickable { kind = index }
                            .padding(horizontal = 22.dp, vertical = if (isTv) 13.dp else 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else androidx.compose.ui.graphics.Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (query.isBlank()) {
            // Recent searches (persisted) — one focus stop per entry,
            // tapping fills the field and runs the search.
            if (recent.isNotEmpty()) {
                SectionTitle("Recent searches", isTv, modifier = Modifier.padding(start = sidePad, top = 8.dp, bottom = 8.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = sidePad),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(recent, key = { it }, contentType = { "recent" }) { r ->
                        FilterChip(shape = RoundedCornerShape(12.dp), selected = false, onClick = { query = r }, label = { Text(r, fontSize = 15.sp) })
                    }
                    item {
                        TextButton(shape = RoundedCornerShape(12.dp), onClick = { clearRecents() }) { Text("Clear", color = MaterialTheme.colorScheme.onBackground) }
                    }
                }
            }
            // Popular right now (trending titles as one-stop searches).
            if (popular.isNotEmpty()) {
                SectionTitle("Popular", isTv, modifier = Modifier.padding(start = sidePad, top = 16.dp, bottom = 8.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = sidePad),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(popular, key = { it }, contentType = { "popular" }) { p ->
                        FilterChip(shape = RoundedCornerShape(12.dp), 
                            selected = false,
                            onClick = { query = p },
                            label = { Text(p, fontSize = 15.sp) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
            SectionTitle("Browse by genre", isTv, modifier = Modifier.padding(start = sidePad, top = 16.dp, bottom = 8.dp))
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = sidePad),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(GENRE_LINKS, key = { it }, contentType = { "genre" }) { g ->
                    FilterChip(shape = RoundedCornerShape(12.dp), 
                        selected = false,
                        onClick = { query = g },
                        label = { Text(g, fontSize = 15.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary)
                    )
                }
            }
            return@Column
        }

        if (searching || completedQuery != query.trim()) {
            // Patch D skeleton (shimmer On only, static
            // Reduced/Off) at the results grid's geometry;
            // results fade in over it via motionIncoming.
            com.xanyme.app.ui.theme.MotionSkeletonGrid(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = sidePad, vertical = 16.dp),
                columns = if (isTv) 6 else 3,
                rows = 2
            )
            return@Column
        }
        if (error) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (searchFailed) {
                    Text(primaryFailureLine ?: "Couldn't reach $primaryLabel", color = MaterialTheme.colorScheme.onBackground, fontSize = 18.sp)
                    Text("Check the connection, then try again", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                } else {
                    Text("No $primaryLabel results for '$query'", color = MaterialTheme.colorScheme.onBackground, fontSize = 18.sp)
                    Text("Check the spelling or try a different title", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                }
                if (sourceErrors.isNotEmpty()) {
                    Text(
                        "Some sources couldn't be searched: " +
                            sourceErrors.joinToString("; ") { (name, reason) -> "$name: $reason" },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                TextButton(shape = RoundedCornerShape(12.dp), onClick = { query = "" }) { Text("Browse instead", color = MaterialTheme.colorScheme.onBackground) }
            }
            return@Column
        }
        if (kind == 1) {
            // Episode results (A9): AniList's own episode titles
            // (streamingEpisodes) of the series hits, matched
            // against the query, each carrying its S# E# context
            // line. Real data only — a series without AniList
            // episode titles simply contributes nothing. AniList
            // carries no season data; its episode list is the
            // show's first season by contract, so S1 is honest.
            val needle = query.trim().lowercase()
            val episodeHits = remember(results, needle) {
                val out = mutableListOf<Triple<Media, Int, com.xanyme.app.data.StreamingEpisode>>()
                if (needle.isNotBlank()) {
                    for (m in results) {
                        val eps = m.streamingEpisodes ?: continue
                        eps.forEachIndexed { idx, ep ->
                            val title = ep.title ?: return@forEachIndexed
                            if (title.lowercase().contains(needle)) {
                                val num = Regex("(?i)episode\\s+(\\d+)").find(title)
                                    ?.groupValues?.get(1)?.toIntOrNull() ?: (idx + 1)
                                out += Triple(m, num, ep)
                            }
                        }
                    }
                }
                out.take(12)
            }
            if (episodeHits.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        "No episode titles match '$query'",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 18.sp
                    )
                    Text(
                        "Episode search uses the episode titles $primaryLabel lists — try the Series tab for this one",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            } else {
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = sidePad, end = sidePad, top = 12.dp,
                        bottom = if (isTv) 12.dp else com.xanyme.app.ui.components.rememberPhoneNavClearance()
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(episodeHits, key = { _, it -> "ephit-${it.first.id}-${it.second}" }, contentType = { _, _ -> "episode-hit" }) { _, (m, num, ep) ->
                        androidx.compose.foundation.layout.Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .background(com.xanyme.app.ui.theme.SurfaceFill)
                                .clickable {
                                    recordSearch(query)
                                    DetailsPartialSeedCache.put(m)
                                    onOpenDetails(m.id)
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(112.dp)
                                    .height(63.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(com.xanyme.app.ui.theme.SurfaceVariantDark),
                                contentAlignment = Alignment.Center
                            ) {
                                val thumb = ep.thumbnail ?: m.bannerImage ?: m.coverImage?.extraLarge
                                if (thumb != null) {
                                    val thumbCtx = LocalContext.current
                                    val thumbW = if (com.xanyme.app.ui.theme.DeviceTier.weak) 240 else 360
                                    val thumbH = if (com.xanyme.app.ui.theme.DeviceTier.weak) 135 else 202
                                    val thumbRequest = remember(thumb, thumbW, thumbH) {
                                        ImageRequest.Builder(thumbCtx)
                                            .data(thumb).size(thumbW, thumbH)
                                            .precision(Precision.EXACT)
                                            .memoryCacheKey("$thumb@360x202")
                                            .crossfade(false).build()
                                    }
                                    AsyncImage(
                                        model = thumbRequest,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text("EP $num", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "S1 E$num",
                                    color = MaterialTheme.colorScheme.onBackground,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    ep.title ?: "Episode $num",
                                    color = MaterialTheme.colorScheme.onBackground,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                                Text(
                                    m.titleText(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
            return@Column
        }
        // Glow room (Patch E, Library pattern): spacing
        // 12 -> 18 so every card's glow shows whole; the
        // side padding gives the extra width back
        // (20 -> 14 each side, two gaps x 6) so card size
        // and row height are unchanged. Both toggles off
        // is the shipped geometry exactly.
        val searchGlowRoom =
            com.xanyme.app.ui.theme.AppearanceStore.glowRoom
        LazyVerticalGrid(
            columns = if (isTv) GridCells.Fixed(6) else GridCells.Fixed(3),
            contentPadding = PaddingValues(
                start = if (searchGlowRoom && !isTv) {
                    sidePad - 6.dp
                } else {
                    sidePad
                },
                end = if (searchGlowRoom && !isTv) {
                    sidePad - 6.dp
                } else {
                    sidePad
                },
                top = if (searchGlowRoom && !isTv) 22.dp else 16.dp,
                bottom = if (isTv) 16.dp else com.xanyme.app.ui.components.rememberPhoneNavClearance()
            ),
            horizontalArrangement = Arrangement.spacedBy(
                if (isTv) 24.dp else if (searchGlowRoom) 18.dp else 12.dp
            ),
            verticalArrangement = Arrangement.spacedBy(
                if (isTv) 24.dp else if (searchGlowRoom) 18.dp else 12.dp
            ),
            modifier = Modifier.fillMaxSize()
        ) {
            // The primary tracker's own section, named — its
            // results are the search; sources below are not.
            item(span = { GridItemSpan(maxLineSpan) }, key = "primary-header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SectionTitle(primaryLabel, isTv)
                    when {
                        searchFailed -> Text(
                            (primaryFailureLine
                                ?: "Couldn't reach $primaryLabel") +
                                " — source results are below",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        results.isEmpty() &&
                            completedQuery == query.trim() -> Text(
                            "No $primaryLabel results for '$query'" +
                                if (sourcesSearching) {
                                    " — checking your sources…"
                                } else {
                                    " — source results are below"
                                },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        sourcesSearching -> Text(
                            "Checking your sources…",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
            gridItemsIndexed(results, key = { i, it -> "search-${it.id}-$i" }) { index, m ->
                PosterCard(
                    media = m, width = cardW, height = cardH,
                    staggerIndex = index,
                    staggerKey = "search:$completedQuery:${m.id}",
                    onClick = {
                        recordSearch(query)
                        onOpenDetails(m.id)
                    },
                    onLongClick = { actionMedia = m },
                    isTv = isTv,
                    modifier = if (isTv) Modifier.tvRestoreFocus(m.id) else Modifier
                )
            }
            if (sourceResults.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SectionTitle(
                            "From your sources",
                            isTv,
                            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                        )
                        Text(
                            "Secondary results from your installed sources",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                }
                for ((srcIdx, sourceShows) in sourceResults.withIndex()) {
                    val (source, shows) = sourceShows
                    item(span = { GridItemSpan(maxLineSpan) }, key = "src-header-${source.id}-$srcIdx") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "From ${source.name}${provenanceSuffix(source)}",
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
                            )
                            // Glow room (Patch E): wider gap
                            // and top padding so source
                            // cards' glow is not clipped by
                            // the row viewport; the offset
                            // keeps the first card aligned
                            // with the header while the
                            // viewport widens into the grid's
                            // side padding.
                            LazyRow(
                                modifier = Modifier.fillMaxWidth()
                                    .then(
                                        if (searchGlowRoom) {
                                            Modifier.offset(x = (-14).dp)
                                        } else {
                                            Modifier
                                        }
                                    ),
                                contentPadding = PaddingValues(
                                    start = if (searchGlowRoom) 14.dp else 0.dp,
                                    top = if (searchGlowRoom) 14.dp else 0.dp,
                                    end = if (searchGlowRoom) 14.dp else 0.dp,
                                    // Bottom room is the title
                                    // block under the art.
                                    bottom = 0.dp
                                ),
                                horizontalArrangement = Arrangement.spacedBy(
                                    if (isTv) 24.dp else if (searchGlowRoom) 18.dp else 12.dp
                                )
                            ) {
                                items(shows.distinctBy { it.url + "|" + it.title }, key = { it.url + "|" + it.title }, contentType = { "source-show" }) { anime ->
                                    SourceHitCard(
                                        anime = anime,
                                        width = cardW,
                                        height = cardH,
                                        isTv = isTv,
                                        onClick = {
                                            recordSearch(query)
                                            TvFocusMemory.lastFocusKey = "searchsrc:${anime.url}"
                                            onOpenSourceShow(SourceShowStore.put(source, anime))
                                        },
                                        onLongClick = { actionSourceHit = source to anime },
                                        modifier = if (isTv) {
                                            Modifier.tvRestoreFocusKey("searchsrc:${anime.url}")
                                        } else {
                                            Modifier
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (sourceErrors.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "Some sources couldn't be searched: " +
                            sourceErrors.joinToString("; ") { (name, reason) -> "$name: $reason" },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                }
            }
        }
        // Long-press poster actions.
        actionMedia?.let { am ->
            PosterActionsDialog(
                title = am.titleText(),
                isTv = isTv,
                onDismiss = { actionMedia = null },
                onDetails = {
                    DetailsPartialSeedCache.put(am)
                    onOpenDetails(am.id)
                }
            )
        }
        actionSourceHit?.let { (src, anime) ->
            PosterActionsDialog(
                title = anime.title,
                isTv = isTv,
                onDismiss = { actionSourceHit = null },
                onDetails = {
                    recordSearch(query)
                    onOpenSourceShow(SourceShowStore.put(src, anime))
                },
                detailsLabel = "Open"
            )
        }
    }
}

// ---- TV Search (1.15.0, spec §3.6 + C-B11) ----

/**
 * Whether hiding the TV keyboard may claim the first-result
 * gate (fresh-review fix): the gate exists ONLY in the
 * branch the results zone actually composes, so existence
 * must mirror that branch order exactly — searching / error
 * / blank query compose no result gate at all, Episodes
 * (kind 1) composes it only when an episode TITLE matches
 * the needle (streamingEpisodes merely existing composed
 * the "No episode titles match" box), Series (kind 0) only
 * with a non-empty grid. Anything else claims the reopen
 * pill, which is always composed while the keyboard hides.
 */
internal fun searchHideClaimsFirstResult(
    searching: Boolean,
    error: Boolean,
    query: String,
    kind: Int,
    resultsCount: Int,
    episodeTitles: List<String>
): Boolean {
    if (searching || error || query.isBlank()) return false
    return if (kind == 1) {
        val needle = query.trim().lowercase()
        needle.isNotEmpty() && episodeTitles.any {
            it.lowercase().contains(needle)
        }
    } else {
        resultsCount > 0
    }
}

/** One small filter chip under the keyboard: height 24u, radius 8u, 12u text. */
@Composable
private fun TvSearchChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accent = AccentStore.current.color
    val chipShape = RoundedCornerShape(du(8f))
    Box(
        modifier = Modifier
            .height(du(24f))
            .clip(chipShape)
            .background(if (selected) accent else TvColors.Surface2)
            // Selected fill is the accent: ring in on-accent.
            .tvFloatFocus(
                1.0f,
                ringColor = if (selected) AccentStore.onColor else accent
            )
            .clickable { onClick() }
            .padding(horizontal = du(10f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) AccentStore.onColor else TvColors.Text,
            fontSize = su(12f),
            fontWeight = FontWeight.SemiBold
        )
    }
}

/**
 * TV Search layout (C-B11): two zones in a row inside the shell
 * inset — keyboard zone 300u + gap 24u + results zone (the
 * rest). The results grid follows the ONE column rule inside
 * its own zone (4 columns at 960 with the keyboard open); Done
 * or Back dismisses the keyboard zone and the results take the
 * full width (6 columns at 960). Focus order is the layout
 * order — query field → keyboard → chips → results — and Left
 * from the results' first column returns to the keyboard zone
 * by ordinary D-pad travel; the keyboard never traps focus.
 * 1.22.10 (owner correction): ONE keyboard only — the
 * SYSTEM keyboard. The in-app keyboard is removed; the
 * query field is a normal editable field, focus/OK opens
 * the system IME, Back closes it and returns to the field.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TvSearchContent(
    query: String,
    onQueryChange: (String) -> Unit,
    searching: Boolean,
    completedQuery: String? = null,
    error: Boolean,
    searchFailed: Boolean = false,
    primaryLabel: String = "AniList",
    primaryFailureLine: String? = null,
    sourcesSearching: Boolean = false,
    kind: Int,
    onKindChange: (Int) -> Unit,
    results: List<Media>,
    sourceResults: List<Pair<AnimeCatalogueSource, List<SAnime>>>,
    sourceErrors: List<Pair<String, String>>,
    // Row 350 reviewer P0: the provenance label is
    // computed in SearchScreen (installed rows join);
    // TV content receives it, never re-derives by name.
    provenanceSuffix: (AnimeCatalogueSource) -> String =
        { "" },
    recent: List<String>,
    popular: List<String>,
    onClearRecents: () -> Unit,
    onOpenDetails: (Media) -> Unit,
    onOpenSourceHit: (Pair<AnimeCatalogueSource, SAnime>) -> Unit,
    onLongClickMedia: (Media) -> Unit,
    onLongClickSourceHit: (Pair<AnimeCatalogueSource, SAnime>) -> Unit,
    actionMedia: Media?,
    actionSourceHit: Pair<AnimeCatalogueSource, SAnime>?,
    onDismissActions: () -> Unit,
    onActionOpenMedia: () -> Unit,
    onActionOpenSource: () -> Unit
) {
    val context = LocalContext.current
    val accent = AccentStore.current.color
    var keyboardVisible by remember { mutableStateOf(true) }
    var fieldFocused by remember { mutableStateOf(false) }
    // 1.17.10: the search field's counted gate — the page
    // host's preferred AND fallback target (the field is
    // always composed on this page).
    val fieldGate = remember { FocusGate() }
    // Keyboard-hide landing (1.22.8): hiding the zone
    // disposed the focused node and stranded the D-pad,
    // with no door back. Hide now claims the first result
    // (or the reopen pill when there is none), and the
    // pill reopens the zone claiming the field.
    val firstResultGate = remember { FocusGate() }
    val reopenGate = remember { FocusGate() }
    var hideTick by remember { mutableStateOf(0) }
    var reopenTick by remember { mutableStateOf(0) }
    var hideReturnsToField by remember { mutableStateOf(false) }
    fun hideKeyboard(returnToField: Boolean = false) {
        hideReturnsToField = returnToField
        keyboardVisible = false
        hideTick++
    }
    val ime = androidx.compose.ui.platform
        .LocalSoftwareKeyboardController.current
    var imeOpen by remember { mutableStateOf(false) }
    LaunchedEffect(hideTick) {
        if (hideTick > 0 && !keyboardVisible) {
            // Gate existence mirrors the composed branch
            // (searchHideClaimsFirstResult); a claim that
            // still cannot land (results changed under it)
            // falls back to the reopen pill instead of
            // waiting out the gate timeout stranded.
            val claimFirst = searchHideClaimsFirstResult(
                searching = searching,
                error = error,
                query = query,
                kind = kind,
                resultsCount = results.size,
                episodeTitles = if (kind == 1) {
                    results.flatMap { m ->
                        m.streamingEpisodes.orEmpty()
                            .mapNotNull { it.title }
                    }
                } else {
                    emptyList()
                }
            )
            if (hideReturnsToField) {
                // Back: keyboard closes, focus returns to
                // the search field pill.
                reopenGate.claim()
            } else if (!claimFirst ||
                !firstResultGate.claim(timeoutMs = 1_500L)
            ) {
                reopenGate.claim()
            }
        }
    }
    LaunchedEffect(reopenTick) {
        if (reopenTick > 0 && keyboardVisible) {
            fieldGate.claim()
        }
    }
    val focusReporter = LocalTvFocusReporter.current
    val shellFocus = LocalTvShellFocus.current

    val searchBody: @Composable () -> Unit = {
    Box(modifier = Modifier.fillMaxSize().background(TvColors.Bg)) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { event ->
                    // Back dismisses the keyboard zone (C-B11);
                    // with the zone already gone, Back is the
                    // shell's again and is not consumed here.
                    if (imeOpen && event.key == Key.Back &&
                        event.type == KeyEventType.KeyDown
                    ) {
                        // Back closes the system keyboard and
                        // returns focus to the search field;
                        // a second Back is the shell's again.
                        imeOpen = false
                        ime?.hide()
                        fieldGate.tryRequestFocus()
                        true
                    } else {
                        false
                    }
                }
        ) {
            if (keyboardVisible) {
                Column(modifier = Modifier.width(du(300f)).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    // Query readout: 22u above the keyboard.
                    Text(
                        text = query.ifBlank { "Search anime…" },
                        color = if (query.isBlank()) TvColors.Tertiary else TvColors.Text,
                        fontSize = su(22f),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = du(10f))
                    )
                    // Query field: pill radius 999, 16u text,
                    // accent 2-wide border while active.
                    val fieldShape = RoundedCornerShape(du(12f))
                    val fieldFocusManager = LocalFocusManager.current
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text
                            .KeyboardOptions(
                                imeAction = androidx.compose.ui.text.input
                                    .ImeAction.Search
                            ),
                        keyboardActions = androidx.compose.foundation.text
                            .KeyboardActions(
                                onSearch = {
                                    imeOpen = false
                                    ime?.hide()
                                }
                            ),
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = TvColors.Text,
                            fontSize = su(16f)
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(accent),
                        modifier = Modifier
                            // Text-field D-pad exit (Aperture
                            // adopt): Up/Down leaves the field
                            // cleanly to the nearest focusable
                            // (chips below / readout above)
                            // instead of the field swallowing
                            // the remote. Consumed only when
                            // focus actually moves.
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) {
                                    false
                                } else when (event.key) {
                                    Key.DirectionDown ->
                                        fieldFocusManager.moveFocus(
                                            FocusDirection.Down
                                        )
                                    Key.DirectionUp ->
                                        fieldFocusManager.moveFocus(
                                            FocusDirection.Up
                                        )
                                    else -> false
                                }
                            }
                            .fillMaxWidth()
                            .clip(fieldShape)
                            .background(TvColors.Surface)
                            .border(
                                if (fieldFocused) du(2f) else du(1f),
                                if (fieldFocused) accent else TvColors.Text.copy(alpha = 0.25f),
                                fieldShape
                            )
                            .focusRequester(fieldGate.requester)
                            .trackFocusGate(fieldGate)
                            .onFocusChanged { state ->
                                fieldFocused = state.isFocused
                                // Steering back to the field reopens
                                // the keyboard zone.
                                if (state.isFocused) {
                                    keyboardVisible = true
                                    imeOpen = true
                                    ime?.show()
                                    focusReporter?.invoke(fieldGate)
                                }
                            }
                            .padding(horizontal = du(18f), vertical = du(12f)),
                        decorationBox = { inner ->
                            Box {
                                if (query.isEmpty()) {
                                    Text("Search anime…", color = TvColors.Tertiary, fontSize = su(16f))
                                }
                                inner()
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(du(16f)))
                    Text(
                        "Press OK on the search box to type with the TV keyboard. Back closes it.",
                        color = TvColors.Tertiary,
                        fontSize = su(13f),
                        modifier = Modifier.padding(bottom = du(12f))
                    )
                    // Filter chips under the keyboard (height
                    // 24u, radius 8u, 12u): the tree's existing
                    // search filters, re-homed — kind, genres,
                    // popular, recents.
                    Column(verticalArrangement = Arrangement.spacedBy(du(6f))) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(du(6f)),
                            verticalArrangement = Arrangement.spacedBy(du(6f))
                        ) {
                            TvSearchChip("Series", kind == 0) { onKindChange(0) }
                            TvSearchChip("Episodes", kind == 1) { onKindChange(1) }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(du(6f)),
                            verticalArrangement = Arrangement.spacedBy(du(6f))
                        ) {
                            for (g in GENRE_LINKS) {
                                TvSearchChip(g, query == g) { onQueryChange(g) }
                            }
                        }
                        if (popular.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(du(6f)),
                                verticalArrangement = Arrangement.spacedBy(du(6f))
                            ) {
                                for (p in popular.take(4)) {
                                    TvSearchChip(p, query == p) { onQueryChange(p) }
                                }
                            }
                        }
                        if (recent.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(du(6f)),
                                verticalArrangement = Arrangement.spacedBy(du(6f))
                            ) {
                                for (r in recent.take(4)) {
                                    TvSearchChip(r, query == r) { onQueryChange(r) }
                                }
                                TvSearchChip("Clear", false) { onClearRecents() }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.width(du(24f)))
            }

            // Results zone: the My List poster grid under the
            // one column rule, computed from the zone's own width.
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            if (!keyboardVisible) {
                // The reopen door: always composed while the
                // keyboard is hidden, so focus (and the
                // viewer) can always get back to typing.
                Box(
                    modifier = Modifier
                        .padding(bottom = du(12f))
                        .clip(RoundedCornerShape(du(12f)))
                        .background(TvColors.Surface2)
                        .tvFloatFocus(1.0f, RoundedCornerShape(du(12f)))
                        .focusGate(reopenGate)
                        .clickable {
                            keyboardVisible = true
                            reopenTick++
                        }
                        .padding(
                            horizontal = du(18f),
                            vertical = du(10f)
                        )
                ) {
                    Text(
                        if (query.isBlank()) {
                            "⌨  Search anime…"
                        } else {
                            "⌨  $query"
                        },
                        color = TvColors.Text,
                        fontSize = su(15f),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            BoxWithConstraints(
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                val scale = LocalTvScale.current
                val zoneWidthU = maxWidth.value / scale
                val columns = tvGridColumns(posterSizeSettingCount(context), zoneWidthU)
                // Glow room (Patch E, Library TV grid
                // pattern): edge cells' focused glow was
                // clipped by the grid viewport (zero
                // start/end padding). Glow/ring on pads
                // the grid and the cell width accounts
                // for it; both off is shipped exactly.
                val tvSearchGlowRoom =
                    com.xanyme.app.ui.theme
                        .AppearanceStore.glowRoom
                val gridPadU = if (tvSearchGlowRoom) 14f else 0f
                val cellWidthU = (zoneWidthU - gridPadU * 2f -
                    (columns - 1) * 18f) / columns
                when {
                    searching ||
                        (query.isNotBlank() &&
                            completedQuery != query.trim()) -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            com.xanyme.app.ui.theme.MotionProgressIndicator(color = accent)
                        }
                    }

                    error -> {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(du(32f)),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            if (searchFailed) {
                                Text(primaryFailureLine ?: "Couldn't reach $primaryLabel", color = TvColors.Text, fontSize = su(18f))
                                Text(
                                    "Check the connection, then try again",
                                    color = TvColors.Secondary,
                                    fontSize = su(15f),
                                    modifier = Modifier.padding(top = du(8f))
                                )
                            } else {
                                Text("No $primaryLabel results for '$query'", color = TvColors.Text, fontSize = su(18f))
                                Text(
                                    "Check the spelling or try a different title",
                                    color = TvColors.Secondary,
                                    fontSize = su(15f),
                                    modifier = Modifier.padding(top = du(8f))
                                )
                            }
                            if (sourceErrors.isNotEmpty()) {
                                Text(
                                    "Some sources couldn't be searched: " +
                                        sourceErrors.joinToString("; ") { (name, reason) -> "$name: $reason" },
                                    color = TvColors.Secondary,
                                    fontSize = su(15f),
                                    modifier = Modifier.padding(top = du(8f))
                                )
                            }
                        }
                    }

                    query.isBlank() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "Type to search $primaryLabel",
                                color = TvColors.Secondary,
                                fontSize = su(16f)
                            )
                        }
                    }

                    kind == 1 -> {
                        // Episode results: the same AniList
                        // episode-title matching the phone page
                        // runs, in frame metrics.
                        val needle = query.trim().lowercase()
                        val episodeHits = remember(results, needle) {
                            val out = mutableListOf<Triple<Media, Int, com.xanyme.app.data.StreamingEpisode>>()
                            if (needle.isNotBlank()) {
                                for (m in results) {
                                    val eps = m.streamingEpisodes ?: continue
                                    eps.forEachIndexed { idx, ep ->
                                        val title = ep.title ?: return@forEachIndexed
                                        if (title.lowercase().contains(needle)) {
                                            val num = Regex("(?i)episode\\s+(\\d+)").find(title)
                                                ?.groupValues?.get(1)?.toIntOrNull() ?: (idx + 1)
                                            out += Triple(m, num, ep)
                                        }
                                    }
                                }
                            }
                            out.take(12)
                        }
                        if (episodeHits.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    "No episode titles match '$query'",
                                    color = TvColors.Text,
                                    fontSize = su(18f)
                                )
                            }
                        } else {
                            androidx.compose.foundation.lazy.LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(vertical = du(12f)),
                                verticalArrangement = Arrangement.spacedBy(du(10f))
                            ) {
                                itemsIndexed(episodeHits, key = { _, it -> "ephit-${it.first.id}-${it.second}" }, contentType = { _, _ -> "episode-hit" }) { idx, (m, num, ep) ->
                                    Row(
                                        modifier = Modifier
                                            .then(
                                                if (idx == 0) {
                                                    Modifier.focusGate(
                                                        firstResultGate
                                                    )
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .fillMaxWidth()
                                            .tvRowFocus(true, RoundedCornerShape(du(12f)))
                                            .clip(RoundedCornerShape(du(12f)))
                                            .background(TvColors.Surface)
                                            .clickable { onOpenDetails(m) }
                                            .padding(du(12f)),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(du(168f))
                                                .height(du(94f))
                                                .clip(RoundedCornerShape(du(8f)))
                                                .background(TvColors.Surface2),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            val thumb = ep.thumbnail ?: m.bannerImage ?: m.coverImage?.extraLarge
                                            if (thumb != null) {
                                                val thumbCtx = LocalContext.current
                                                val thumbW = if (com.xanyme.app.ui.theme.DeviceTier.weak) 240 else 360
                                                val thumbH = if (com.xanyme.app.ui.theme.DeviceTier.weak) 135 else 202
                                                val thumbRequest = remember(thumb, thumbW, thumbH) {
                                                    ImageRequest.Builder(thumbCtx)
                                                        .data(thumb).size(thumbW, thumbH)
                                                        .precision(Precision.EXACT)
                                                        .memoryCacheKey("$thumb@360x202")
                                                        .crossfade(false).build()
                                                }
                                                AsyncImage(
                                                    model = thumbRequest,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Text("EP $num", color = TvColors.Text, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(du(16f)))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "S1 E$num",
                                                color = TvColors.Text,
                                                fontSize = su(14f),
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                ep.title ?: "Episode $num",
                                                color = TvColors.Text,
                                                fontSize = su(16f),
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(top = du(2f))
                                            )
                                            Text(
                                                m.titleText(),
                                                color = TvColors.Secondary,
                                                fontSize = su(14f),
                                                modifier = Modifier.padding(top = du(2f))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            contentPadding = PaddingValues(
                                start = du(gridPadU),
                                top = if (tvSearchGlowRoom) {
                                    du(20f)
                                } else {
                                    du(12f)
                                },
                                end = du(gridPadU),
                                bottom = if (tvSearchGlowRoom) {
                                    du(20f)
                                } else {
                                    du(12f)
                                }
                            ),
                            horizontalArrangement = Arrangement.spacedBy(du(18f)),
                            verticalArrangement = Arrangement.spacedBy(du(22f)),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "primary-header") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SectionTitle(primaryLabel, true)
                                    when {
                                        searchFailed -> Text(
                                            (primaryFailureLine
                                                ?: "Couldn't reach $primaryLabel") +
                                                " — source results are below",
                                            color = TvColors.Secondary,
                                            fontSize = su(14f),
                                            modifier = Modifier.padding(top = du(4f))
                                        )
                                        results.isEmpty() &&
                                            completedQuery ==
                                            query.trim() -> Text(
                                            "No $primaryLabel results for '$query'" +
                                                if (sourcesSearching) {
                                                    " — checking your sources…"
                                                } else {
                                                    " — source results are below"
                                                },
                                            color = TvColors.Secondary,
                                            fontSize = su(14f),
                                            modifier = Modifier.padding(top = du(4f))
                                        )
                                        sourcesSearching -> Text(
                                            "Checking your sources…",
                                            color = TvColors.Secondary,
                                            fontSize = su(14f),
                                            modifier = Modifier.padding(top = du(4f))
                                        )
                                    }
                                }
                            }
                            gridItemsIndexed(results, key = { i, it -> "search-${it.id}-$i" }) { idx, m ->
                                TvMediaPosterCell(
                                    media = m,
                                    cellWidthU = cellWidthU,
                                    onClick = { onOpenDetails(m) },
                                    onLongClick = { onLongClickMedia(m) },
                                    modifier = if (idx == 0) {
                                        Modifier.focusGate(firstResultGate)
                                    } else {
                                        Modifier
                                    }
                                )
                            }
                            if (sourceResults.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        SectionTitle(
                                            "From your sources",
                                            true,
                                            modifier = Modifier.padding(top = du(16f), bottom = du(4f))
                                        )
                                        Text(
                                            "Secondary results from your installed sources",
                                            color = TvColors.Secondary,
                                            fontSize = su(13f)
                                        )
                                    }
                                }
                                for ((srcIdx, sourceShows) in sourceResults.withIndex()) {
                    val (source, shows) = sourceShows
                                    item(span = { GridItemSpan(maxLineSpan) }, key = "src-header-${source.id}-$srcIdx") {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                "From ${source.name}${provenanceSuffix(source)}",
                                                color = TvColors.Text,
                                                fontSize = su(17f),
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(top = du(12f), bottom = du(8f))
                                            )
                                            // Glow room (Patch E):
                                            // as the phone source
                                            // row — wider gap, top
                                            // padding, offset keeps
                                            // the first card aligned
                                            // with the header.
                                            LazyRow(
                                                modifier = Modifier.fillMaxWidth()
                                                    .then(
                                                        if (tvSearchGlowRoom) {
                                                            Modifier.offset(
                                                                x = du(-14f)
                                                            )
                                                        } else {
                                                            Modifier
                                                        }
                                                    ),
                                                contentPadding = PaddingValues(
                                                    start = du(gridPadU),
                                                    top = du(gridPadU),
                                                    end = du(gridPadU)
                                                ),
                                                horizontalArrangement = Arrangement.spacedBy(
                                                    du(
                                                        if (tvSearchGlowRoom) {
                                                            24f
                                                        } else {
                                                            18f
                                                        }
                                                    )
                                                )
                                            ) {
                                                items(shows.distinctBy { it.url + "|" + it.title }, key = { it.url + "|" + it.title }, contentType = { "source-show" }) { anime ->
                                                    SourceHitCard(
                                                        anime = anime,
                                                        width = du(cellWidthU),
                                                        height = du(cellWidthU * 1.5f),
                                                        isTv = true,
                                                        onClick = { onOpenSourceHit(source to anime) },
                                                        onLongClick = { onLongClickSourceHit(source to anime) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (sourceErrors.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Text(
                                        "Some sources couldn't be searched: " +
                                            sourceErrors.joinToString("; ") { (name, reason) -> "$name: $reason" },
                                        color = TvColors.Secondary,
                                        fontSize = su(15f),
                                        modifier = Modifier.padding(top = du(16f))
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }
        // Long-press poster actions (same dialogs as phone).
        actionMedia?.let { am ->
            PosterActionsDialog(
                title = am.titleText(),
                isTv = true,
                onDismiss = onDismissActions,
                onDetails = onActionOpenMedia
            )
        }
        actionSourceHit?.let { (_, anime) ->
            PosterActionsDialog(
                title = anime.title,
                isTv = true,
                onDismiss = onDismissActions,
                onDetails = onActionOpenSource,
                detailsLabel = "Open"
            )
        }
    }
    }
    // 1.17.10: the page host owns entry focus (the field).
    if (shellFocus != null) {
        TvPageFocusHost(
            route = "search",
            coordinator = shellFocus,
            preferredTargetGate = fieldGate,
            // Distinct fallback (fresh review): the field
            // disposes with the keyboard zone; the reopen
            // pill is the always-composed anchor then.
            fallbackAnchorGate = reopenGate,
            modifier = Modifier.fillMaxSize()
        ) { _ ->
            searchBody()
        }
    } else {
        searchBody()
    }
}
