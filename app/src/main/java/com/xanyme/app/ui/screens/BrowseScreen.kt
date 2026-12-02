package com.xanyme.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.data.AniListApi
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
import com.xanyme.app.ui.theme.Accent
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
fun BrowseScreen(isTv: Boolean, initialGenre: String? = null, onOpenDetails: (Int) -> Unit) {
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

    // Portrait grid (1.2.0, hygiene item 3 — settled Q3): the
    // column count and card size derive from the REAL screen
    // width, so the cards are true portrait posters at any TV
    // density. Pre-1.2.0 the grid was Fixed(6) with a fixed
    // 280x420dp card: on a density-2 TV (960dp across) each cell
    // is ~124dp wide and the card was crushed into it — the
    // owner's "can't read can't see" Browse video.
    val context = androidx.compose.ui.platform.LocalContext.current
    val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val sidePad = SafeMargins.margin(context, isTv)
    val tvColumns = when {
        screenWidthDp >= 1600 -> 6
        screenWidthDp >= 1100 -> 5
        screenWidthDp >= 800 -> 4
        else -> 3
    }
    val columns = if (isTv) GridCells.Fixed(tvColumns) else GridCells.Fixed(3)
    val cardW = if (isTv) {
        val gaps = (tvColumns - 1) * 24
        ((screenWidthDp - SafeMargins.storedDp(context) * 2 - gaps) / tvColumns).dp
    } else {
        112.dp
    }
    val cardH = if (isTv) cardW * 1.5f else 168.dp
    // Long-press / Menu-key poster actions target. Browse's only
    // callback is Details, so the dialog offers that one big action.
    var actionMedia by remember { mutableStateOf<Media?>(null) }
    // Returning from Details: the remembered poster reclaims focus
    // (tvRestoreFocus on the grid cards), so the first genre chip
    // must not also claim initial focus on that visit.
    val returningToPoster = remember { TvFocusMemory.lastDetailsId != null }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Browse",
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = if (isTv) 32.sp else 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = sidePad, top = 16.dp, bottom = 4.dp)
        )
        // Genre chips
        androidx.compose.foundation.lazy.LazyRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = sidePad, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(GENRES) { index, g ->
                val selected = genre == g
                // TvChip, not FilterChip (1.2.0): a 52dp D-pad
                // target with a visible focus ring — the Material
                // chip is pointer-sized with a near-invisible
                // focus state at couch distance.
                TvChip(
                    label = g,
                    selected = selected,
                    isTv = isTv,
                    onClick = { genre = if (selected) null else g },
                    modifier = if (isTv && index == 0 && !returningToPoster) Modifier.tvInitialFocus() else Modifier
                )
            }
            item {
                TextButton(
                    onClick = { genre = null; sort = "TRENDING_DESC" },
                    modifier = Modifier.tvFocus(isTv, androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                ) {
                    Text("Clear filters", color = Accent)
                }
            }
        }
        // Sort chips
        androidx.compose.foundation.lazy.LazyRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = sidePad, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(SORTS) { (value, label) ->
                TvChip(
                    label = label,
                    selected = sort == value,
                    isTv = isTv,
                    onClick = { sort = value }
                )
            }
        }
        Text(
            text = "${items.size} results",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            modifier = Modifier.padding(start = sidePad, top = 8.dp, bottom = 8.dp)
        )
        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Accent)
            }
            return@Column
        }
        if (error) {
            ErrorView("Couldn't load anime. Check your connection.") { genre = genre }
            return@Column
        }
        if (items.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("No anime match these filters", color = MaterialTheme.colorScheme.onBackground, fontSize = 18.sp)
                Text("Try a different genre or clear the filters", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                Spacer(modifier = Modifier.height(16.dp))
                TextButton(onClick = { genre = null; sort = "TRENDING_DESC" }) { Text("Clear filters", color = Accent) }
            }
            return@Column
        }
        LazyVerticalGrid(
            columns = columns,
            state = gridState,
            contentPadding = PaddingValues(horizontal = sidePad, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 24.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTv) 24.dp else 12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            gridItems(items, key = { it.id }) { m ->
                PosterCard(
                    media = m, width = cardW, height = cardH,
                    onClick = { onOpenDetails(m.id) },
                    onLongClick = { actionMedia = m },
                    isTv = isTv,
                    // Portrait card with its title on a solid
                    // block under the art (1.2.0, item 3).
                    backed = isTv,
                    modifier = if (isTv) Modifier.tvRestoreFocus(m.id) else Modifier
                )
            }
            if (loadingMore) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Accent)
                    }
                }
            }
        }
        actionMedia?.let { am ->
            PosterActionsDialog(
                title = am.titleText(),
                isTv = isTv,
                onDismiss = { actionMedia = null },
                onDetails = { onOpenDetails(am.id) }
            )
        }
    }
}
