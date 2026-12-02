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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.SourceShowStore
import com.xanyme.app.ui.components.PosterActionsDialog
import com.xanyme.app.ui.components.PosterCard
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvRestoreFocus
import com.xanyme.app.ui.theme.Accent
import com.xanyme.app.ui.theme.AccentDarkText
import eu.kanade.tachiyomi.animesource.model.SAnime
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    isTv: Boolean,
    db: AppDatabase,
    onOpenDetails: (Int) -> Unit,
    onPlay: (Int, Int) -> Unit,
    onBrowse: () -> Unit,
    onOpenSourceShow: (String) -> Unit
) {
    val library by db.library().all().collectAsState(initial = emptyList())
    val history by db.history().all().collectAsState(initial = emptyList())
    // TV ambient backdrop follows the focused poster (debounced).
    var focusedEntry by remember { mutableStateOf<LibraryEntry?>(null) }
    var backdropUrl by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(focusedEntry) {
        val target = focusedEntry
        if (target != null) {
            kotlinx.coroutines.delay(150)
            backdropUrl = target.coverUrl
        }
    }
    val cardW = if (isTv) 180.dp else 120.dp
    val cardH = if (isTv) 270.dp else 180.dp
    val sidePad = com.xanyme.app.ui.components.SafeMargins.margin(
        androidx.compose.ui.platform.LocalContext.current, isTv
    )
    // Long-press / Menu-key poster actions target.
    var actionEntry by remember { mutableStateOf<LibraryEntry?>(null) }

    // "New episode" badge (1.3.0, C2): the Watching entries whose
    // AIRED count (AniList, one batched query) has passed the
    // viewer's watched count. AniList unreachable or a show's
    // airing data incomplete → the show is simply absent from
    // this set: no badge, and no claim either way.
    var newEpisodeIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    LaunchedEffect(library) {
        val watchingIds = library
            .filter { it.status == "WATCHING" && it.mediaId > 0 }
            .map { it.mediaId }
        if (watchingIds.isEmpty()) {
            newEpisodeIds = emptySet()
            return@LaunchedEffect
        }
        val aired = com.xanyme.app.data.AniListApi.latestAiredByIds(watchingIds)
        newEpisodeIds = library
            .filter { e -> aired[e.mediaId]?.let { it > e.watchedEpisode } == true }
            .map { it.mediaId }
            .toSet()
    }

    val continueWatching = library.filter { it.watchedEpisode > 0 && it.status == "WATCHING" }
    val watchlist = library.filter { it.status == "PLANNING" }
    val watching = library.filter { it.status == "WATCHING" }
    val completed = library.filter { it.status == "COMPLETED" }

    // Which row renders first — its first card carries the TV focus
    // treatment (restore-after-Details, else initial focus).
    val firstRow = when {
        continueWatching.isNotEmpty() -> "continue"
        watchlist.isNotEmpty() -> "watchlist"
        watching.isNotEmpty() -> "watching"
        completed.isNotEmpty() -> "completed"
        else -> null
    }

    // A library entry that came from a source (it has a stored source
    // ref) opens on the source road; anything else opens AniList Details.
    val scope = rememberCoroutineScope()
    fun openEntry(e: LibraryEntry) {
        scope.launch {
            val ref = db.sourceShow().refForTitle(e.mediaId)
            val source = ref?.let { LoadedExtensions.byId(it.sourceId) }
            if (ref != null && source != null) {
                val token = SourceShowStore.put(
                    source,
                    SAnime.create().apply {
                        url = ref.animeUrl
                        if (ref.animeTitle.isNotBlank()) title = ref.animeTitle
                    }
                )
                onOpenSourceShow(token)
            } else {
                onOpenDetails(e.mediaId)
            }
        }
    }

    if (library.isEmpty() && history.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("No anime yet", color = MaterialTheme.colorScheme.onBackground, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            Text("Browse and add some to your library", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { onBrowse() },
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = AccentDarkText),
                // The empty state's one action is the screen's
                // primary action — it takes first focus on TV.
                modifier = if (isTv) Modifier.tvInitialFocus() else Modifier
            ) { Text("Browse anime") }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (isTv) {
            com.xanyme.app.ui.components.TvBackdrop(
                url = backdropUrl ?: library.firstOrNull()?.coverUrl
            )
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
        if (continueWatching.isNotEmpty()) {
            item {
                LibraryRow(
                    title = "Continue Watching",
                    entries = continueWatching,
                    cardW = cardW, cardH = cardH, sidePad = sidePad,
                    // Continue Watching opens the show's page,
                    // never direct play (owner ruling, 1.1.9) —
                    // playback continues from the page's own
                    // resume-aware button.
                    onClick = { e -> openEntry(e) },
                    progressOf = { e ->
                        val total = e.totalEpisodes ?: 0
                        if (total > 0) e.watchedEpisode.toFloat() / total else null
                    },
                    subtitleOf = { e -> "Ep ${e.watchedEpisode} of ${e.totalEpisodes ?: "?"}" },
                    badgeOf = { e -> if (e.mediaId in newEpisodeIds) "NEW" else null },
                    isTv = isTv,
                    isFirstRow = firstRow == "continue",
                    onPosterFocused = { focusedEntry = it },
                    onPosterLongClick = { actionEntry = it }
                )
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (watchlist.isNotEmpty()) {
            item {
                LibraryRow("Watchlist", watchlist, cardW, cardH, sidePad, onClick = { e -> openEntry(e) }, isTv = isTv, isFirstRow = firstRow == "watchlist", onPosterFocused = { focusedEntry = it }, onPosterLongClick = { actionEntry = it })
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (watching.isNotEmpty()) {
            item {
                LibraryRow("Watching", watching, cardW, cardH, sidePad, onClick = { e -> openEntry(e) }, badgeOf = { e -> if (e.mediaId in newEpisodeIds) "NEW" else null }, isTv = isTv, isFirstRow = firstRow == "watching", onPosterFocused = { focusedEntry = it }, onPosterLongClick = { actionEntry = it })
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (completed.isNotEmpty()) {
            item {
                LibraryRow("Completed", completed, cardW, cardH, sidePad, onClick = { e -> openEntry(e) }, isTv = isTv, isFirstRow = firstRow == "completed", onPosterFocused = { focusedEntry = it }, onPosterLongClick = { actionEntry = it })
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (history.isNotEmpty()) {
            item {
                SectionTitle("History", isTv, modifier = Modifier.padding(start = sidePad, bottom = 16.dp))
                Column(modifier = Modifier.padding(horizontal = sidePad)) {
                    history.take(20).forEach { h ->
                        Text(
                            text = "${h.title}  •  Episode ${h.episode}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(48.dp)) }
        }
        }
        // Long-press poster actions: Open / Remove from Library.
        actionEntry?.let { ae ->
            PosterActionsDialog(
                title = ae.title,
                isTv = isTv,
                onDismiss = { actionEntry = null },
                libraryLabel = "Remove from Library",
                onToggleLibrary = {
                    scope.launch { db.library().delete(ae.mediaId) }
                },
                onDetails = { openEntry(ae) },
                detailsLabel = "Open"
            )
        }
    }
}

@Composable
private fun LibraryRow(
    title: String,
    entries: List<LibraryEntry>,
    cardW: androidx.compose.ui.unit.Dp,
    cardH: androidx.compose.ui.unit.Dp,
    sidePad: androidx.compose.ui.unit.Dp,
    onClick: (LibraryEntry) -> Unit,
    progressOf: ((LibraryEntry) -> Float?)? = null,
    subtitleOf: ((LibraryEntry) -> String?)? = null,
    badgeOf: ((LibraryEntry) -> String?)? = null,
    isTv: Boolean = false,
    isFirstRow: Boolean = false,
    onPosterFocused: (LibraryEntry) -> Unit = {},
    onPosterLongClick: (LibraryEntry) -> Unit = {}
) {
    Column {
        SectionTitle(title, isTv, modifier = Modifier.padding(start = sidePad, bottom = 16.dp))
        // A kept row state is the list-level focus restorer: when
        // the row rebuilds (return from Details, library change),
        // its scroll position — and with it the focused card's
        // place — survives instead of snapping back to the start.
        val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(start = sidePad, end = sidePad)
        ) {
            itemsIndexed(entries, key = { _, e -> e.mediaId }) { index, e ->
                val media = Media(
                    id = e.mediaId,
                    title = MediaTitle(english = e.title),
                    coverImage = CoverImage(large = e.coverUrl),
                    episodes = e.totalEpisodes
                )
                // First card of the first visible row: returning from
                // Details restores focus to it; with nothing remembered
                // it takes initial focus on TV so the first D-pad press
                // is never dead.
                val focusModifier = if (isFirstRow && index == 0) {
                    Modifier.tvRestoreFocus(e.mediaId).then(
                        if (isTv && TvFocusMemory.lastDetailsId == null) {
                            Modifier.tvInitialFocus()
                        } else {
                            Modifier
                        }
                    )
                } else {
                    Modifier
                }
                PosterCard(
                    media = media,
                    width = cardW, height = cardH,
                    onClick = { onClick(e) },
                    progress = progressOf?.invoke(e),
                    badge = badgeOf?.invoke(e),
                    subtitle = subtitleOf?.invoke(e),
                    isTv = isTv,
                    onFocused = { onPosterFocused(e) },
                    onLongClick = { onPosterLongClick(e) },
                    modifier = focusModifier
                )
            }
        }
    }
}
