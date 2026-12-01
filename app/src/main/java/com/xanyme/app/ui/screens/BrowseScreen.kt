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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import com.xanyme.app.ui.components.TvFocusMemory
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

    val columns = if (isTv) GridCells.Fixed(6) else GridCells.Fixed(3)
    val cardW = if (isTv) 280.dp else 112.dp
    val cardH = if (isTv) 420.dp else 168.dp
    // 48dp TV safe frame (DESIGN-V1 frame rule).
    val sidePad = if (isTv) 48.dp else 16.dp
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
                FilterChip(
                    selected = selected,
                    onClick = { genre = if (selected) null else g },
                    label = { Text(g) },
                    modifier = if (isTv && index == 0 && !returningToPoster) Modifier.tvInitialFocus() else Modifier,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Accent,
                        selectedLabelColor = com.xanyme.app.ui.theme.AccentDarkText
                    )
                )
            }
            item {
                TextButton(onClick = { genre = null; sort = "TRENDING_DESC" }) {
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
                val selected = sort == value
                FilterChip(
                    selected = selected,
                    onClick = { sort = value },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Accent,
                        selectedLabelColor = com.xanyme.app.ui.theme.AccentDarkText
                    )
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
