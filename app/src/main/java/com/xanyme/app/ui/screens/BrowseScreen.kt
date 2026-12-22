package com.xanyme.app.ui.screens

import com.xanyme.app.ui.theme.motionIncoming

import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.draw.clip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.DetailsPartialSeedCache
import com.xanyme.app.data.Media
import com.xanyme.app.ui.components.ErrorView
import com.xanyme.app.ui.components.PosterActionsDialog
import com.xanyme.app.ui.components.PosterCard
import com.xanyme.app.ui.components.SafeMargins
import com.xanyme.app.ui.components.TvChip
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvRestoreFocus
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.focusGate
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

private val GENRES = listOf(
    "Action", "Adventure", "Comedy", "Drama", "Fantasy", "Horror",
    "Mystery", "Romance", "Sci-Fi", "Slice of Life", "Sports", "Supernatural", "Thriller"
)
private val SORTS = listOf(
    "TRENDING_DESC" to "Trending",
    "POPULARITY_DESC" to "Popular",
    "SCORE_DESC" to "Score",
    "START_DATE_DESC" to "Newest",
    "TITLE_ROMAJI" to "Title A–Z"
)

@Composable
fun BrowseScreen(
    isTv: Boolean,
    initialGenre: String? = null,
    onOpenDetails: (Int) -> Unit,
    onBack: (() -> Unit)? = null
) {
    // Own Back handling (1.17.11, audit B3): see
    // DiagnosticsScreen. Browse is not a TV tab route, so the
    // shell's handler never covered it — Back here rested on
    // the NavController's dispatcher callback alone. The
    // filter panel's own dismiss handler registers after this
    // one (it composes later), so an open panel still gets
    // Back first.
    if (onBack != null) {
        androidx.activity.compose.BackHandler { onBack() }
    }
    // Arriving from a Home hero genre chip (1.1.5) starts Browse
    // filtered to that genre; the plain tab starts unfiltered.
    var genre by remember(initialGenre) { mutableStateOf(initialGenre) }
    var sort by remember { mutableStateOf("TRENDING_DESC") }
    var items by remember { mutableStateOf<List<Media>>(emptyList()) }
    var page by remember { mutableStateOf(1) }
    var hasNext by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val browseScope = rememberCoroutineScope()

    suspend fun loadPage(p: Int, reset: Boolean) {
        if (reset) { loading = true; error = false } else loadingMore = true
        val (list, next) = AniListApi.browse(
            page = p, perPage = 24, genre = genre, sort = sort
        )
        if (reset) {
            items = list
            error = list.isEmpty()
            loading = false
        } else {
            items = (items + list).distinctBy { it.id }
            loadingMore = false
        }
        hasNext = next
        page = p
    }

    LaunchedEffect(genre, sort) { loadPage(1, true) }

    // Infinite scroll: load more near the end
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .filter { idx -> hasNext && !loadingMore && idx >= items.size - 6 }
            .collect { loadPage(page + 1, false) }
    }

    // The grid's sizing is COMPACT and height-aware (owner:
    // "Compact", 2026-12-02) and is computed inside BrowseBody
    // from the grid's measured viewport — see compactGridSizing.
    // The 1.2.0/1.2.1 width-only math (4 across × 198dp at the
    // box) made a row taller than the viewport under the header,
    // so the first row's titles sat on the screen's cut line.
    val context = androidx.compose.ui.platform.LocalContext.current
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val sidePad = if (isTv) {
        SafeMargins.margin(context, isTv)
    } else {
        ad.gutter
    }
    // Long-press / Menu-key poster actions target. Browse's only
    // callback is Details, so the dialog offers that one big action.
    var actionMedia by remember { mutableStateOf<Media?>(null) }
    // Returning from Details: the remembered poster reclaims focus
    // (tvRestoreFocus on the grid cards), so the Genre button
    // must not also claim initial focus on that visit.
    val returningToPoster = remember { TvFocusMemory.lastDetailsId != null }

    BrowseBody(
        isTv = isTv,
        sidePad = sidePad,
        genre = genre,
        sort = sort,
        items = items,
        loading = loading,
        loadingMore = loadingMore,
        error = error,
        hasNext = hasNext,
        gridState = gridState,
        returningToPoster = returningToPoster,
        actionMedia = actionMedia,
        onGenreChange = { genre = it },
        onSortChange = { sort = it },
        onClearFilters = { genre = null; sort = "TRENDING_DESC" },
        onRetry = { browseScope.launch { loadPage(1, true) } },
        onOpenDetails = onOpenDetails,
        onActionMedia = { actionMedia = it },
        onDismissAction = { actionMedia = null }
    )
}

/**
 * Everything BrowseScreen renders, with the state hoisted out
 * (investigation #4, 2026-12-02): the screen itself fetches from
 * AniList inside its effects, which no render harness can drive,
 * so the production composition lives here where the proof tests
 * compose THIS — the real header, the real grid math's output,
 * the real PosterCard — with AniList-shaped data.
 */
@Composable
internal fun BrowseBody(
    isTv: Boolean,
    sidePad: Dp,
    genre: String?,
    sort: String,
    items: List<Media>,
    loading: Boolean,
    loadingMore: Boolean,
    error: Boolean,
    hasNext: Boolean,
    gridState: LazyGridState,
    returningToPoster: Boolean,
    actionMedia: Media?,
    onGenreChange: (String?) -> Unit,
    onSortChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onRetry: () -> Unit,
    onOpenDetails: (Int) -> Unit,
    onActionMedia: (Media) -> Unit,
    onDismissAction: () -> Unit
) {
    // Which picker is open, if any (owner's pattern, 2026-12-02):
    // the header carries ONE Genre button and ONE Sort button;
    // each opens its full list as a picker panel instead of the
    // permanent chip rows that ate the top half of the screen.
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val navClearance =
        com.xanyme.app.ui.components.rememberPhoneNavClearance()
    var picker by remember { mutableStateOf<String?>(null) }
    // Return claim (1.22.8): closing the picker lands focus
    // back on the chip that opened it, never stranded.
    val genreGate = remember { FocusGate() }
    val sortGate = remember { FocusGate() }
    val pickerScope = androidx.compose.runtime.rememberCoroutineScope()
    fun closePicker() {
        val was = picker
        picker = null
        if (isTv) {
            pickerScope.launch {
                when (was) {
                    "genre" -> genreGate.claim()
                    "sort" -> sortGate.claim()
                }
            }
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.testTag("browse_header")) {
            // Title row: the screen title + the results count
            // (with the end-of-list marker — on TV the grid's own
            // end line sits below the last focusable card where
            // D-pad scrolling can never reveal it, so the end
            // state also lives here where it is always visible).
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(start = sidePad, end = sidePad, top = if (isTv) 16.dp else ad.dp(16f), bottom = 4.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "Browse",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = if (isTv) 32.sp else ad.sp(24f),
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "${items.size} results" +
                        if (!hasNext && items.isNotEmpty()) "  ·  End of list" else "",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (isTv) 15.sp else ad.sp(15f)
                )
            }
            // Controls row: Genre button + Sort button (+ Clear
            // while any filter is non-default). One row, 52dp —
            // the results own the rest of the screen.
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = sidePad, vertical = if (isTv) 8.dp else ad.dp(8f)),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvChip(
                    label = "Genre: ${genre ?: "All"}",
                    selected = genre != null,
                    isTv = isTv,
                    onClick = { picker = "genre" },
                    modifier = (if (isTv && !returningToPoster) Modifier.tvInitialFocus() else Modifier)
                        .then(if (isTv) Modifier.focusGate(genreGate) else Modifier)
                )
                TvChip(
                    label = "Sort: ${SORTS.firstOrNull { it.first == sort }?.second ?: "Trending"}",
                    selected = sort != "TRENDING_DESC",
                    isTv = isTv,
                    onClick = { picker = "sort" },
                    modifier = if (isTv) Modifier.focusGate(sortGate) else Modifier
                )
                if (genre != null || sort != "TRENDING_DESC") {
                    TextButton(
                        onClick = onClearFilters,
                        modifier = Modifier.tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                    ) {
                        Text("Clear filters", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        when {
            loading -> {
                Box(
                    modifier = Modifier.fillMaxSize()
                        .padding(bottom = if (isTv) 0.dp else navClearance),
                    contentAlignment = Alignment.Center
                ) {
                    com.xanyme.app.ui.theme.MotionProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            error -> {
                ErrorView("Couldn't load anime. Check your connection.") { onRetry() }
            }
            items.isEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxSize()
                        .padding(
                            start = 32.dp, end = 32.dp, top = 32.dp,
                            bottom = if (isTv) 32.dp else navClearance
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("No anime match these filters", color = MaterialTheme.colorScheme.onBackground, fontSize = if (isTv) 18.sp else ad.sp(18f))
                    Text("Try a different genre or clear the filters", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                    Spacer(modifier = Modifier.height(16.dp))
                    TextButton(shape = RoundedCornerShape(12.dp), onClick = onClearFilters) { Text("Clear filters", color = MaterialTheme.colorScheme.primary) }
                }
            }
            else -> {
                // Compact sizing from the MEASURED grid viewport
                // (owner: "Compact", 2026-12-02): the constraints
                // here are what's actually left under the header
                // inside the Scaffold — the 1.2.1 width-only math
                // never saw this height, which is why its first
                // row overflowed the screen. Box config lands on
                // 6 across × 124dp (art 186) with the next row
                // peeking; see compactGridSizing for the rule.
                androidx.compose.foundation.layout.BoxWithConstraints(
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val viewportWDp = with(density) { constraints.maxWidth.toDp() }.value.toInt()
                    val viewportHDp = with(density) { constraints.maxHeight.toDp() }.value.toInt()
                    // Glow room (Patch E, Library pattern):
                    // phone spacing 12 -> 18 with the side
                    // padding giving the extra width back,
                    // so card size/row height are unchanged;
                    // TV keeps its 24dp spacing and gains
                    // top/bottom padding (below). Both
                    // toggles off is shipped exactly.
                    val browseGlowRoom =
                        com.xanyme.app.ui.theme
                            .AppearanceStore.glowRoom
                    val (gridColumns, gridCardW, gridCardH) = if (isTv) {
                        val (cols, w) = com.xanyme.app.ui.components.compactGridSizing(
                            availableWidthDp = viewportWDp,
                            gridViewportHeightDp = viewportHDp,
                            titleBlockDp = com.xanyme.app.ui.components.POSTER_BLOCK_WITH_META_DP,
                            sidePadDp = sidePad.value.toInt(),
                            baseColumns = com.xanyme.app.ui.components.compactBaseColumns(viewportWDp)
                        )
                        Triple(GridCells.Fixed(cols), w.dp, (w * 1.5f).dp)
                    } else {
                        // Any-phone: columns follow width so
                        // cards never balloon on a wide phone;
                        // spacing shrinks with the tier.
                        val cols = com.xanyme.app.ui.components
                            .phoneGridColumns(viewportWDp)
                        val spacing = ad.dp(
                            if (browseGlowRoom) 18f else 12f
                        ).value.toInt()
                        // Side padding gives back exactly
                        // the gaps' extra width.
                        val sideGlowDp = sidePad.value.toInt() -
                            if (browseGlowRoom) {
                                (ad.dp(3f).value * (cols - 1)).toInt()
                            } else {
                                0
                            }
                        val w = (viewportWDp - sideGlowDp * 2 -
                            spacing * (cols - 1)) / cols
                        Triple(GridCells.Fixed(cols), w.dp, (w * 1.5f).dp)
                    }
                val browseCols = if (isTv) {
                    0
                } else {
                    com.xanyme.app.ui.components
                        .phoneGridColumns(viewportWDp)
                }
                val browseSidePad = if (browseGlowRoom && !isTv) {
                    sidePad - ad.dp(3f) * (browseCols - 1)
                } else {
                    sidePad
                }
                LazyVerticalGrid(
                    columns = gridColumns,
                    state = gridState,
                    contentPadding = PaddingValues(
                        start = browseSidePad, end = browseSidePad,
                        top = if (isTv) {
                            if (browseGlowRoom) 24.dp else 16.dp
                        } else {
                            ad.dp(if (browseGlowRoom) 22f else 16f)
                        },
                        bottom = if (isTv) {
                            if (browseGlowRoom) 24.dp else 16.dp
                        } else {
                            navClearance
                        }
                    ),
                    horizontalArrangement = Arrangement.spacedBy(
                        if (isTv) {
                            24.dp
                        } else {
                            ad.dp(if (browseGlowRoom) 18f else 12f)
                        }
                    ),
                    verticalArrangement = Arrangement.spacedBy(
                        if (isTv) {
                            24.dp
                        } else {
                            ad.dp(if (browseGlowRoom) 18f else 12f)
                        }
                    ),
                    modifier = Modifier.fillMaxSize().testTag("browse_grid")
                ) {
                    gridItemsIndexed(items, key = { i, it -> "browse-${it.id}-$i" }) { index, m ->
                        PosterCard(
                            media = m, width = gridCardW, height = gridCardH,
                            staggerIndex = index,
                            staggerKey = "browse:${m.id}",
                            onClick = { onOpenDetails(m.id) },
                            onLongClick = { onActionMedia(m) },
                            isTv = isTv,
                            // Portrait card with its title on a solid
                            // block under the art (1.2.0, item 3).
                            backed = isTv,
                            compactPhone = !isTv && ad.compact,
                            modifier = if (isTv) Modifier.tvRestoreFocus(m.id) else Modifier
                        )
                    }
                    if (loadingMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                com.xanyme.app.ui.theme.MotionProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                }
            }
        }
        }
        when (picker) {
            "genre" -> BrowsePickerOverlay(
                title = "Genre",
                options = listOf("All genres") + GENRES,
                selectedIndex = genre?.let { GENRES.indexOf(it) + 1 } ?: 0,
                columns = 3,
                isTv = isTv,
                onPick = { idx ->
                    onGenreChange(if (idx == 0) null else GENRES[idx - 1])
                    closePicker()
                },
                onDismiss = { closePicker() }
            )
            "sort" -> BrowsePickerOverlay(
                title = "Sort by",
                options = SORTS.map { it.second },
                selectedIndex = SORTS.indexOfFirst { it.first == sort }.coerceAtLeast(0),
                columns = 2,
                isTv = isTv,
                onPick = { idx ->
                    onSortChange(SORTS[idx].first)
                    closePicker()
                },
                onDismiss = { closePicker() }
            )
        }
        actionMedia?.let { am ->
            PosterActionsDialog(
                title = am.titleText(),
                isTv = isTv,
                onDismiss = onDismissAction,
                onDetails = {
                    DetailsPartialSeedCache.put(am)
                    onOpenDetails(am.id)
                }
            )
        }
    }
}

/**
 * The Browse filter picker (owner's pattern, 2026-12-02): one
 * button in the header opens the FULL list as a panel; a pick
 * applies and closes; Back closes without leaving Browse (the
 * BackHandler lives and dies with the panel). The current
 * selection carries initial focus and the accent fill, so the
 * viewer lands on where they are. Tapping the scrim dismisses.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun BrowsePickerOverlay(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    columns: Int,
    isTv: Boolean,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.65f))
            // Scrim is a tap target, never a D-pad stop
            // (1.22.8): focus belongs to the options only.
            .focusProperties { canFocus = false }
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isTv) 48.dp else 16.dp)
                .widthIn(max = 680.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                .background(com.xanyme.app.ui.theme.SurfaceDark)
                .border(
                    1.dp,
                    com.xanyme.app.ui.theme.SurfaceVariantDark,
                    androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
                )
                // Panel traps D-pad focus (1.22.8) and is
                // itself non-focusable: options are the stops.
                .focusGroup()
                .focusProperties {
                    canFocus = false
                    exit = { FocusRequester.Cancel }
                }
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null
                ) {}
                .padding(if (isTv) 24.dp else ad.dp(24f))
        ) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = if (isTv) 22.sp else ad.sp(22f),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(
                    if (isTv) columns else minOf(columns, 2)
                ),
                modifier = Modifier.heightIn(
                    // Phone: never taller than ~62% of the
                    // screen, so the panel + its footer stay
                    // clear of the floating nav on a short
                    // phone (440dp alone overflowed it).
                    max = if (isTv) 560.dp else minOf(
                        440.dp, (ad.heightDp * 0.62f).dp
                    )
                ),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                gridItemsIndexed(options) { idx, label ->
                    TvChip(
                        label = label,
                        selected = idx == selectedIndex,
                        isTv = isTv,
                        onClick = { onPick(idx) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (idx == selectedIndex) Modifier.tvInitialFocus() else Modifier)
                    )
                }
            }
            Text(
                "Back closes this list",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 14.dp)
            )
        }
    }
}
