package com.xanyme.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items as gridItems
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
import androidx.compose.ui.focus.onFocusChanged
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
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.Media
import com.xanyme.app.data.SourceHealth
import com.xanyme.app.data.SourceShowStore
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.data.userReason
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.xanyme.app.ui.components.PosterActionsDialog
import com.xanyme.app.ui.components.PosterCard
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvRestoreFocus
import com.xanyme.app.ui.components.tvRestoreFocusKey
import com.xanyme.app.ui.theme.Accent
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.SAnime
import kotlinx.coroutines.delay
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
    val cardShape = RoundedCornerShape(14.dp)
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
                    if (isTv && focused) {
                        scaleX = 1.06f
                        scaleY = 1.06f
                    }
                }
                .then(
                    if (isTv && focused) Modifier.border(3.dp, Accent, cardShape) else Modifier
                )
                .clip(cardShape)
                .background(com.xanyme.app.ui.theme.SurfaceFill)
        ) {
            val density = LocalDensity.current
            val imageModel: Any = if (isTv) {
                ImageRequest.Builder(LocalContext.current)
                    .data(anime.thumbnail_url.orEmpty())
                    .size(with(density) { width.roundToPx() }, with(density) { height.roundToPx() })
                    .crossfade(false)
                    .build()
            } else {
                anime.thumbnail_url.orEmpty()
            }
            AsyncImage(
                model = imageModel,
                contentDescription = anime.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(height)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = anime.title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = if (isTv) 17.sp else 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SearchScreen(
    isTv: Boolean,
    onOpenDetails: (Int) -> Unit,
    onOpenSourceShow: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Media>>(emptyList()) }
    var sourceResults by remember { mutableStateOf<List<Pair<AnimeCatalogueSource, List<SAnime>>>>(emptyList()) }
    var sourceErrors by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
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

    // Debounced live search: AniList plus every installed source that
    // has not failed its health check (plan Step 1d).
    LaunchedEffect(query) {
        if (query.isBlank()) {
            results = emptyList()
            sourceResults = emptyList()
            sourceErrors = emptyList()
            searching = false
            error = false
            return@LaunchedEffect
        }
        delay(300)
        searching = true; error = false
        val q = query.trim()
        val (list, _) = AniListApi.search(q, 1, 24)
        results = list

        val hits = mutableListOf<Pair<AnimeCatalogueSource, List<SAnime>>>()
        val failures = mutableListOf<Pair<String, String>>()
        for (source in LoadedExtensions.all()) {
            if (SourceHealth.statusOf(source.id) is SourceStatus.Failed) continue
            runCatching { ExtensionBridge.search(source, q) }
                .onSuccess { found -> if (found.isNotEmpty()) hits += source to found }
                .onFailure { t -> failures += source.name to t.userReason() }
        }
        sourceResults = hits
        sourceErrors = failures
        // "No results" only when AniList AND all sources came back empty.
        error = list.isEmpty() && hits.isEmpty()
        searching = false
    }

    val cardW = if (isTv) 280.dp else 112.dp
    val cardH = if (isTv) 420.dp else 168.dp
    val sidePad = if (isTv) 48.dp else 16.dp
    // Returning from a show: its poster reclaims focus instead of
    // the search box claiming initial focus again.
    val returningToPoster = remember {
        TvFocusMemory.lastDetailsId != null || TvFocusMemory.lastFocusKey != null
    }
    val searchFocus = if (isTv && !returningToPoster) Modifier.tvInitialFocus() else Modifier

    Column(modifier = Modifier.fillMaxSize()) {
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
            shape = RoundedCornerShape(32.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad, vertical = 12.dp)
                .height(64.dp)
                .then(searchFocus)
        )

        if (query.isBlank()) {
            // Recent searches (persisted) — one focus stop per entry,
            // tapping fills the field and runs the search.
            if (recent.isNotEmpty()) {
                SectionTitle("Recent searches", isTv, modifier = Modifier.padding(start = sidePad, top = 8.dp, bottom = 8.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = sidePad),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(recent) { r ->
                        FilterChip(selected = false, onClick = { query = r }, label = { Text(r, fontSize = 15.sp) })
                    }
                    item {
                        TextButton(onClick = { clearRecents() }) { Text("Clear", color = Accent) }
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
                    items(popular) { p ->
                        FilterChip(
                            selected = false,
                            onClick = { query = p },
                            label = { Text(p, fontSize = 15.sp) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent)
                        )
                    }
                }
            }
            SectionTitle("Browse by genre", isTv, modifier = Modifier.padding(start = sidePad, top = 16.dp, bottom = 8.dp))
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = sidePad),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(GENRE_LINKS) { g ->
                    FilterChip(
                        selected = false,
                        onClick = { query = g },
                        label = { Text(g, fontSize = 15.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent)
                    )
                }
            }
            return@Column
        }

        if (searching) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Accent)
            }
            return@Column
        }
        if (error) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("No results for '$query'", color = MaterialTheme.colorScheme.onBackground, fontSize = 18.sp)
                Text("Check the spelling or try a different title", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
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
                TextButton(onClick = { query = "" }) { Text("Browse instead", color = Accent) }
            }
            return@Column
        }
        LazyVerticalGrid(
            columns = if (isTv) GridCells.Fixed(6) else GridCells.Fixed(3),
            contentPadding = PaddingValues(horizontal = sidePad, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 24.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTv) 24.dp else 12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            gridItems(results, key = { it.id }) { m ->
                PosterCard(
                    media = m, width = cardW, height = cardH,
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
                    SectionTitle(
                        "From your sources",
                        isTv,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                    )
                }
                for ((source, shows) in sourceResults) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "src-header-${source.id}") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "From ${source.name}",
                                color = Accent,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
                            )
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(if (isTv) 24.dp else 12.dp)
                            ) {
                                items(shows) { anime ->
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
                onDetails = { onOpenDetails(am.id) }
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
