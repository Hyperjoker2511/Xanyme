package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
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
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.LibraryStore
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.SourceShowStore
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.PosterActionsDialog
import com.xanyme.app.ui.tv.LocalTvFocusReporter
import com.xanyme.app.ui.tv.LocalTvShellFocus
import com.xanyme.app.ui.tv.TvPageFocusHost
import com.xanyme.app.ui.components.PosterCard
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.TvFocusMemory
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.theme.AccentStore
import com.xanyme.app.ui.tv.LocalTvScale
import com.xanyme.app.ui.tv.TvColors
import com.xanyme.app.ui.tv.du
import com.xanyme.app.ui.tv.su
import com.xanyme.app.ui.tv.tvFloatFocus
import eu.kanade.tachiyomi.animesource.model.SAnime
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    isTv: Boolean,
    db: AppDatabase,
    onOpenDetails: (Int) -> Unit,
    onPlay: (Int, Int) -> Unit,
    onBrowse: () -> Unit,
    onOpenSourceShow: (String) -> Unit,
    // The Airing Schedule door (1.7.0): defaulted so every
    // existing call site compiles untouched; MainActivity wires
    // it to the "schedule" route.
    onOpenSchedule: () -> Unit = {}
) {
    val library by db.library().all().collectAsState(initial = emptyList())
    val history by db.history().all().collectAsState(initial = emptyList())
    // Auto tracker pull on library open (1.20.1): throttled
    // + backoff-gated inside the sync facades, IO only —
    // no UI, no focus work, never blocks the screen.
    val libraryContext = LocalContext.current
    LaunchedEffect(Unit) {
        com.xanyme.app.data.AniListSync.onLibraryOpen(libraryContext)
    }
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
    // Round 1: the AIRED counts themselves, kept beside the
    // phone's NEW set so the TV grid's chip can do the same
    // maths (aired − watched). The TV chip used to read
    // planned-total − watched, over-claiming unaired episodes
    // as "new" on releasing shows. Fetched for every library
    // entry with an AniList id (the TV grid shows every status
    // family); the phone badge still only renders on its
    // Watching rows, exactly as before. Unknown aired count →
    // absent from the map → no chip and no claim either way.
    var airedById by remember { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    LaunchedEffect(library) {
        val ids = library
            .filter { it.mediaId > 0 }
            .map { it.mediaId }
            .distinct()
        if (ids.isEmpty()) {
            newEpisodeIds = emptySet()
            airedById = emptyMap()
            return@LaunchedEffect
        }
        val aired = com.xanyme.app.data.AniListApi.latestAiredByIds(ids)
        airedById = aired
        newEpisodeIds = library
            .filter { e -> aired[e.mediaId]?.let { it > e.watchedEpisode } == true }
            .map { it.mediaId }
            .toSet()
    }

    val continueWatching = library.filter { it.watchedEpisode > 0 && it.status == "WATCHING" }
    val watchlist = library.filter { it.status == "PLANNING" }
    val watching = library.filter { it.status == "WATCHING" }
    val completed = library.filter { it.status == "COMPLETED" }
    // On hold / Dropped rows (1.10.0, AniList sync spec §5.3
    // gap 4): these two statuses had no row anywhere, so an
    // entry in either — e.g. one imported from AniList's
    // PAUSED / DROPPED lists — was invisible. Same sections,
    // same row component as Watching / Completed below.
    val onHold = library.filter { it.status == "ON_HOLD" }
    val dropped = library.filter { it.status == "DROPPED" }

    // TV focus claim, LATCHED (1.6.0, workstream L). Pre-fix, the
    // first card of the first row carried tvRestoreFocus /
    // tvInitialFocus INSIDE its LazyRow item: those helpers'
    // LaunchedEffects re-ran every time the item was disposed and
    // recomposed (scroll it away and back), teleporting focus to
    // the top mid-travel — the defect every other screen was cured
    // of in 1.5.0. The claim now lives HERE, in the screen body,
    // outside every list (the SourceDetailsScreen / DetailsScreen
    // latch discipline):
    //
    //  - [focusClaimed] is a plain `remember`, so it is scoped to
    //    THIS entry into Library: leaving disposes it, returning
    //    is a fresh entry whose claim consults TvFocusMemory
    //    again — exactly the contract the in-item claim served.
    //  - [rememberedFocusKey] snapshots TvFocusMemory at entry.
    //    MainActivity writes lastDetailsId right before navigating
    //    to Details (unchanged), so on return the snapshot names
    //    the card the viewer came from; it is cleared below at
    //    the moment this screen reclaims it, as tvRestoreFocus
    //    cleared it before.
    //  - Cards register their counted FocusGate by mediaId in
    //    [cardFocusGates] (first composed occurrence wins —
    //    a show can sit in two rows, e.g. Continue Watching and
    //    Watching); the pure [libraryFocusClaimKey] decides which
    //    key claims, and the effect fires only when that key's
    //    card is actually composed (its gate is an effect key,
    //    so registration re-runs the effect).
    // TV My List (1.15.0, spec §3.6): the five status families
    // become filter chips over ONE poster grid, and the screen
    // opens on Watching. The selection lives in the body so the
    // latched focus claim below keys on the visible grid's cards.
    // Phone ignores it — its rows are unchanged.
    var selectedStatus by remember { mutableStateOf("WATCHING") }
    // Phone status filter (1.21.0 redesign chips).
    var phoneFilter by remember { mutableStateOf("ALL") }
    val statusGroups = listOf(
        Triple("WATCHING", "Watching", watching),
        Triple("PLANNING", "Watchlist", watchlist),
        Triple("COMPLETED", "Completed", completed),
        Triple("ON_HOLD", "On hold", onHold),
        Triple("DROPPED", "Dropped", dropped)
    )
    val selectedEntries = statusGroups.firstOrNull { it.first == selectedStatus }?.third ?: watching

    val rememberedFocusKey = remember { TvFocusMemory.lastDetailsId }
    val cardKeysInOrder = if (isTv) {
        selectedEntries.map { it.mediaId }
    } else {
        (continueWatching + watchlist + watching + completed + onHold + dropped)
            .map { it.mediaId }
    }
    var focusClaimed by remember { mutableStateOf(false) }
    // 1.17.10: cards register ONE counted FocusGate each
    // (the card tracks its own attachment through it), and
    // the latched claim below goes through that gate like
    // every other claim in the app.
    val cardFocusGates = remember { mutableStateMapOf<Int, FocusGate>() }
    val claimKey = libraryFocusClaimKey(rememberedFocusKey, cardKeysInOrder, focusClaimed)
    LaunchedEffect(
        claimKey,
        claimKey?.let { cardFocusGates[it] }
    ) {
        val key = claimKey ?: return@LaunchedEffect
        if (!isTv || focusClaimed) return@LaunchedEffect
        val gate = cardFocusGates[key] ?: return@LaunchedEffect
        focusClaimed = true
        if (key == rememberedFocusKey) TvFocusMemory.lastDetailsId = null
        gate.claim()
    }

    // Neighbour focus (1.17.11, audit D7): removing the show
    // that holds focus — the long-press dialog's Remove — used
    // to strand focus (the deleted card's gate unregistered on
    // dispose and nothing claimed its neighbour). The shared
    // NeighbourFocus mechanism (Common.kt) now watches the
    // visible order: the cards' own gates are mirrored into it
    // (mediaId keys as strings) so its claim lands on the gate
    // the surviving card actually carries, and focus reports
    // (below, and the TV grid's cells) keep its focusedKey
    // current. Two stand-downs, by the Sources pattern: on the
    // phone the key list is empty (touch has no focus to
    // strand), and switching the TV status group clears the
    // key (a filter change is not a removal — the claim must
    // never steal focus from the chip the viewer just tapped).
    val neighbourFocus = remember { com.xanyme.app.ui.components.NeighbourFocus() }
    val cardGateMirror = cardFocusGates.mapKeys { it.key.toString() }
    LaunchedEffect(cardGateMirror) {
        neighbourFocus.gates.clear()
        neighbourFocus.gates.putAll(cardGateMirror)
    }
    LaunchedEffect(focusedEntry) {
        focusedEntry?.let {
            neighbourFocus.focusedKey = it.mediaId.toString()
        }
    }
    com.xanyme.app.ui.components.rememberNeighbourFocusClaim(
        neighbourFocus,
        if (isTv) cardKeysInOrder.map { it.toString() } else emptyList()
    )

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
        // 1.17.10: on TV the page host owns this state's
        // entry focus — the Browse button is its preferred
        // AND fallback target (always composed, visible).
        val browseGate = remember { FocusGate() }
        val shellFocus = LocalTvShellFocus.current
        val emptyBody: @Composable () -> Unit = {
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
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                modifier = if (isTv) Modifier.focusGate(browseGate) else Modifier
            ) { Text("Browse anime") }
            Spacer(modifier = Modifier.height(12.dp))
            // The schedule door stands even with an empty
            // library: the week's airings are worth seeing
            // before anything has been added.
            Button(
                onClick = { onOpenSchedule() },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onBackground),
                modifier = Modifier.tvFocus(isTv, RoundedCornerShape(24.dp))
            ) { Text("Airing this week") }
        }
        }
        if (isTv && shellFocus != null) {
            TvPageFocusHost(
                route = "library",
                coordinator = shellFocus,
                preferredTargetGate = browseGate,
                fallbackAnchorGate = browseGate,
                modifier = Modifier.fillMaxSize()
            ) { _ ->
                emptyBody()
            }
        } else {
            emptyBody()
        }
        return
    }

    if (isTv) {
        // TV My List in the Zangetsu frame (spec §3.6): chips +
        // one grid inside the shell's content inset (the rail and
        // the inset are the shell's; no left inset is added here).
        // The phone rows below are untouched.
        TvLibraryContent(
            statusGroups = statusGroups,
            selectedStatus = selectedStatus,
            onSelectStatus = {
                selectedStatus = it
                neighbourFocus.focusedKey = null
            },
            onCardFocused = { e ->
                neighbourFocus.focusedKey = e.mediaId.toString()
            },
            entries = selectedEntries,
            airedById = airedById,
                    cardFocusGates = cardFocusGates,
            hostPreferredGate = claimKey?.let { cardFocusGates[it] }
                ?: selectedEntries.firstOrNull()?.let { cardFocusGates[it.mediaId] },
            onClick = { e -> openEntry(e) },
            onLongClick = { e -> actionEntry = e }
        )
        actionEntry?.let { ae ->
            PosterActionsDialog(
                title = ae.title,
                isTv = isTv,
                onDismiss = { actionEntry = null },
                libraryLabel = "Remove from Library",
                onToggleLibrary = {
                    scope.launch { LibraryStore(db).delete(ae.mediaId) }
                },
                onDetails = { openEntry(ae) },
                detailsLabel = "Open"
            )
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (isTv) {
            com.xanyme.app.ui.components.TvBackdrop(
                url = backdropUrl ?: library.firstOrNull()?.coverUrl
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout
                .PaddingValues(bottom = 104.dp)
        ) {
        // The Airing Schedule door (1.7.0): the first item of the
        // list, above every row, so D-pad Up from the first row's
        // cards lands on it and it is the first thing read on the
        // screen. It carries no focus claim of its own — the
        // latched card claim below still owns first focus, and
        // the door is reached by steering up to it.
        item {
            // Mobile redesign (1.21.0): big header, count
            // chip, status filter chips, schedule door.
            Column(modifier = Modifier.padding(horizontal = sidePad)) {
                com.xanyme.app.ui.components.MobileHeader(
                    title = "My Library",
                    subtitle = "Your shows, by where you left them",
                    chip = "${library.size} shows",
                    modifier = Modifier.padding(top = 20.dp)
                )
                LazyRow(
                    modifier = Modifier.padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val filters = listOf(
                        "ALL" to "All",
                        "WATCHING" to "Watching",
                        "PLANNING" to "Watchlist",
                        "COMPLETED" to "Completed",
                        "ON_HOLD" to "On hold",
                        "DROPPED" to "Dropped"
                    )
                    items(filters.size) { i ->
                        val (key, label) = filters[i]
                        com.xanyme.app.ui.components.MobileChip(
                            label = label,
                            selected = phoneFilter == key,
                            onClick = { phoneFilter = key }
                        )
                    }
                }
                Button(
                    onClick = { onOpenSchedule() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onBackground),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .padding(top = 14.dp)
                        .height(44.dp)
                ) { Text("Airing this week", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        item { Spacer(modifier = Modifier.height(24.dp)) }
        if (continueWatching.isNotEmpty() && phoneFilter in listOf("ALL", "WATCHING")) {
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
                    cardFocusGates = cardFocusGates,
                    onPosterFocused = { focusedEntry = it },
                    onPosterLongClick = { actionEntry = it }
                )
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (watchlist.isNotEmpty() && phoneFilter in listOf("ALL", "PLANNING")) {
            item {
                LibraryRow("Watchlist", watchlist, cardW, cardH, sidePad, onClick = { e -> openEntry(e) }, isTv = isTv, cardFocusGates = cardFocusGates, onPosterFocused = { focusedEntry = it }, onPosterLongClick = { actionEntry = it })
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (watching.isNotEmpty() && phoneFilter in listOf("ALL", "WATCHING")) {
            item {
                LibraryRow("Watching", watching, cardW, cardH, sidePad, onClick = { e -> openEntry(e) }, badgeOf = { e -> if (e.mediaId in newEpisodeIds) "NEW" else null }, isTv = isTv, cardFocusGates = cardFocusGates, onPosterFocused = { focusedEntry = it }, onPosterLongClick = { actionEntry = it })
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (completed.isNotEmpty() && phoneFilter in listOf("ALL", "COMPLETED")) {
            item {
                LibraryRow("Completed", completed, cardW, cardH, sidePad, onClick = { e -> openEntry(e) }, isTv = isTv, cardFocusGates = cardFocusGates, onPosterFocused = { focusedEntry = it }, onPosterLongClick = { actionEntry = it })
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (onHold.isNotEmpty() && phoneFilter in listOf("ALL", "ON_HOLD")) {
            item {
                LibraryRow("On hold", onHold, cardW, cardH, sidePad, onClick = { e -> openEntry(e) }, isTv = isTv, cardFocusGates = cardFocusGates, onPosterFocused = { focusedEntry = it }, onPosterLongClick = { actionEntry = it })
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (dropped.isNotEmpty() && phoneFilter in listOf("ALL", "DROPPED")) {
            item {
                LibraryRow("Dropped", dropped, cardW, cardH, sidePad, onClick = { e -> openEntry(e) }, isTv = isTv, cardFocusGates = cardFocusGates, onPosterFocused = { focusedEntry = it }, onPosterLongClick = { actionEntry = it })
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        // Re-check fix (1.21.0): a status filter with no
        // shows says so in plain words instead of showing
        // a blank page (History used to fill that blank
        // under every filter — it now shows under All
        // only; Continue Watching stays under All +
        // Watching, where it belongs).
        val phoneFilterEntries = when (phoneFilter) {
            "WATCHING" -> watching
            "PLANNING" -> watchlist
            "COMPLETED" -> completed
            "ON_HOLD" -> onHold
            "DROPPED" -> dropped
            else -> library
        }
        if (phoneFilter != "ALL" && phoneFilterEntries.isEmpty()) {
            item {
                val label = when (phoneFilter) {
                    "WATCHING" -> "Watching"
                    "PLANNING" -> "Watchlist"
                    "COMPLETED" -> "Completed"
                    "ON_HOLD" -> "On hold"
                    "DROPPED" -> "Dropped"
                    else -> phoneFilter
                }
                Text(
                    text = "Nothing here yet — no shows in $label.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = sidePad, vertical = 8.dp)
                )
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        if (history.isNotEmpty() && phoneFilter == "ALL") {
            item {
                SectionTitle("History", isTv, modifier = Modifier.padding(start = sidePad, bottom = 16.dp))
                Column(modifier = Modifier.padding(horizontal = sidePad)) {
                    history.take(20).forEach { h ->
                        Text(
                            text = "${h.title}  •  Episode ${h.episode}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style
                                .TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .then(
                                    if (h.mediaId > 0) {
                                        Modifier.clickable {
                                            onOpenDetails(h.mediaId)
                                        }
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(vertical = 8.dp)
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
                    scope.launch { LibraryStore(db).delete(ae.mediaId) }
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
    cardFocusGates: MutableMap<Int, FocusGate> = mutableMapOf(),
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
                // No focus CLAIM lives in this item any more
                // (1.6.0, workstream L): the card only REGISTERS
                // its FocusRequester, by mediaId, in the screen
                // body's map — the latched claim in LibraryScreen
                // decides whether (and which) a registered card
                // takes focus, exactly once per entry. An item
                // leaving and re-entering composition while the
                // viewer scrolls therefore re-registers (first
                // composed occurrence of an id wins) but can never
                // re-fire a claim and teleport focus.
                val cardGate = remember(e.mediaId) { FocusGate() }
                DisposableEffect(cardGate) {
                    if (cardFocusGates[e.mediaId] == null) {
                        cardFocusGates[e.mediaId] = cardGate
                    }
                    onDispose {
                        if (cardFocusGates[e.mediaId] == cardGate) {
                            cardFocusGates.remove(e.mediaId)
                        }
                    }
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
                    modifier = Modifier.focusGate(cardGate)
                )
            }
        }
    }
}

/**
 * The Library focus-claim decision, pure (1.6.0, workstream L —
 * the PlayerNextDerivationContractTest house pattern: the claim
 * wiring in [LibraryScreen] routes through this one function, so
 * the return-focus rules are pinned exactly, off-device).
 *
 * Rules, in order:
 *  1. This entry already claimed → claim nothing (the latch:
 *     focus is the viewer's after the one claim, never stolen
 *     back by a recomposition or a scroll-away-and-back).
 *  2. The remembered key (TvFocusMemory's, snapshotted at entry)
 *     is among the cards → claim THAT card, wherever it sits —
 *     returning from Details restores the card the viewer came
 *     from, not the top of the screen.
 *  3. Otherwise (fresh visit, or the remembered card is gone
 *     from the library) → claim the first card in display order,
 *     so the first D-pad press is never dead.
 * An empty list claims nothing.
 */
internal fun libraryFocusClaimKey(
    rememberedKey: Int?,
    cardKeys: List<Int>,
    alreadyClaimed: Boolean
): Int? {
    if (alreadyClaimed) return null
    if (cardKeys.isEmpty()) return null
    return if (rememberedKey != null && rememberedKey in cardKeys) {
        rememberedKey
    } else {
        cardKeys.first()
    }
}

// ---- TV My List (1.15.0, spec §3.6 + C-N5) ----

/**
 * The ONE column rule (spec C-N5, as corrected): the poster-size
 * setting's count is a CAP, the frame's min-cell rule is a FLOOR
 * on cell size — actual columns = min(setting count, the count
 * that fits at min cell 100u in the available width). Pure, so
 * the rule is shared exactly by the Library grid and the Search
 * results grid.
 */
internal fun tvGridColumns(
    settingCount: Int,
    availableWidthU: Float,
    spacingU: Float = 18f,
    minCellU: Float = 100f
): Int {
    if (availableWidthU <= 0f) return 1
    val fits = ((availableWidthU + spacingU) / (minCellU + spacingU)).toInt()
    return minOf(settingCount, fits).coerceAtLeast(1)
}

/**
 * The poster-size setting's Library column count (C-N5):
 * Small 7 / Standard 6 / Large 5. Read through the Settings
 * build's [PosterSizeSetting] (the Settings → Interface picker
 * is its writer; default prefs, key "poster_size", values
 * SMALL / STANDARD / LARGE, default STANDARD).
 */
internal fun posterSizeSettingCount(context: android.content.Context): Int =
    when (PosterSizeSetting.current(context)) {
        PosterSizeSetting.SMALL -> 7
        PosterSizeSetting.LARGE -> 5
        else -> 6
    }

@Composable
private fun TvLibraryContent(
    statusGroups: List<Triple<String, String, List<LibraryEntry>>>,
    selectedStatus: String,
    onSelectStatus: (String) -> Unit,
    entries: List<LibraryEntry>,
    // Aired counts by AniList id (Round 1): the chip maths
    // reads these, never the planned total.
    airedById: Map<Int, Int> = emptyMap(),
    cardFocusGates: MutableMap<Int, FocusGate>,
    hostPreferredGate: FocusGate? = null,
    onClick: (LibraryEntry) -> Unit,
    onLongClick: (LibraryEntry) -> Unit,
    // Neighbour focus (1.17.11, audit D7): a cell's focus gain
    // names it as the page's focused card, so a removal can
    // hand focus to its neighbour.
    onCardFocused: (LibraryEntry) -> Unit = {}
) {
    val context = LocalContext.current
    val accent = AccentStore.current.color
    // 1.17.10: the first status chip's counted gate — the
    // page host's always-composed fallback anchor.
    val firstChipGate = remember { FocusGate() }
    val focusReporter = LocalTvFocusReporter.current
    val shellFocus = LocalTvShellFocus.current
    val libraryBody: @Composable () -> Unit = {
    Column(modifier = Modifier.fillMaxSize().background(TvColors.Bg)) {
        // Header: status filter chips, spec §3.6 metrics —
        // padding L48 T24 R48 B16 (inside the shell inset).
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = du(48f), top = du(24f), end = du(48f), bottom = du(16f)),
            horizontalArrangement = Arrangement.spacedBy(du(12f))
        ) {
            itemsIndexed(statusGroups, key = { _, g -> g.first }) { index, (status, label, group) ->
                val selected = status == selectedStatus
                val chipShape = RoundedCornerShape(du(20f))
                Box(
                    modifier = Modifier
                        .clip(chipShape)
                        .background(if (selected) accent else TvColors.Surface2)
                        .tvFloatFocus(1.0f)
                        .then(if (index == 0) Modifier.focusGate(firstChipGate) else Modifier)
                        .onFocusChanged { state ->
                            if (index == 0 && state.isFocused) {
                                focusReporter?.invoke(firstChipGate)
                            }
                        }
                        .clickable { onSelectStatus(status) }
                        .padding(horizontal = du(20f), vertical = du(10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "$label (${group.size})",
                        color = if (selected) androidx.compose.ui.graphics.Color.Black else TvColors.Text,
                        fontSize = su(15f),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        if (entries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Nothing here yet",
                    color = TvColors.Secondary,
                    fontSize = su(16f)
                )
            }
            return@Column
        }
        // Grid: padding L40 T12 R40 B40, cross spacing 18u, main
        // spacing 22u; columns by the one column rule.
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val scale = LocalTvScale.current
            val gridWidthU = maxWidth.value / scale - 80f
            val columns = tvGridColumns(posterSizeSettingCount(context), gridWidthU)
            val cellWidthU = (gridWidthU - (columns - 1) * 18f) / columns
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(
                    start = du(40f), top = du(12f), end = du(40f), bottom = du(40f)
                ),
                horizontalArrangement = Arrangement.spacedBy(du(18f)),
                verticalArrangement = Arrangement.spacedBy(du(22f)),
                modifier = Modifier.fillMaxSize()
            ) {
                gridItems(entries, key = { e -> e.mediaId }) { e ->
                    // Cells only REGISTER their requester in the
                    // screen body's map (the LibraryRow discipline):
                    // the latched claim in the body decides focus.
                    val cellGate = remember(e.mediaId) { FocusGate() }
                    DisposableEffect(cellGate) {
                        if (cardFocusGates[e.mediaId] == null) {
                            cardFocusGates[e.mediaId] = cellGate
                        }
                        onDispose {
                            if (cardFocusGates[e.mediaId] == cellGate) {
                                cardFocusGates.remove(e.mediaId)
                            }
                        }
                    }
                    // Aired-but-unwatched only (Round 1): a
                    // releasing show's unaired episodes are not
                    // "new". No aired data → no chip.
                    val unwatched = airedById[e.mediaId]
                        ?.let { aired -> aired - e.watchedEpisode } ?: 0
                    TvMediaPosterCell(
                        media = Media(
                            id = e.mediaId,
                            title = MediaTitle(english = e.title),
                            coverImage = CoverImage(large = e.coverUrl),
                            episodes = e.totalEpisodes
                        ),
                        cellWidthU = cellWidthU,
                        chipText = if (unwatched > 0) "$unwatched new" else null,
                        onClick = { onClick(e) },
                        onLongClick = { onLongClick(e) },
                        modifier = Modifier
                            .focusGate(cellGate)
                            .onFocusChanged { state ->
                                if (state.isFocused) onCardFocused(e)
                            }
                    )
                }
            }
        }
    }
}

    // 1.17.10: the page host owns entry focus — the body's
    // preferred card (the return claim's gate, else the
    // first entry's) with the first chip as the anchor.
    if (shellFocus != null) {
        TvPageFocusHost(
            route = "library",
            coordinator = shellFocus,
            preferredTargetGate = hostPreferredGate,
            fallbackAnchorGate = firstChipGate,
            modifier = Modifier.fillMaxSize()
        ) { _ ->
            libraryBody()
        }
    } else {
        libraryBody()
    }
}

/**
 * One portrait grid cell in the TV frame: poster art over a
 * one-line title strip, the whole cell at aspect ≈ 0.56
 * (width / height, title strip included). Shared by the Library
 * grid and the Search results grid — the My List poster grid the
 * spec's Search paragraph points at. [chipText], when present,
 * rides the poster's top-left as a small dark pill (Library's
 * unwatched-count chip).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TvMediaPosterCell(
    media: Media,
    cellWidthU: Float,
    chipText: String? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val posterShape = RoundedCornerShape(du(12f))
    Column(
        modifier = Modifier
            .width(du(cellWidthU))
            .aspectRatio(0.56f)
    ) {
        // The poster Box carries focus + click (the PosterCard
        // chain shape): tvFloatFocus's focus listener must sit
        // on or above the focusable node, so the caller's
        // modifier (the Library claim's requester) lands here,
        // ahead of the clickable, not on the outer Column.
        Box(
            modifier = modifier
                .fillMaxWidth()
                .weight(1f)
                .tvFloatFocus(1.06f)
                .clip(posterShape)
                .background(TvColors.Surface2)
                .then(
                    if (onLongClick != null) {
                        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    } else {
                        Modifier.clickable { onClick() }
                    }
                )
        ) {
            val density = LocalDensity.current
            val posterW = du(cellWidthU)
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(media.coverUrl().orEmpty())
                    .size(with(density) { posterW.roundToPx() }, with(density) { (posterW * 1.5f).roundToPx() })
                    .crossfade(false)
                    .build(),
                contentDescription = media.titleText(),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (chipText != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(du(6f))
                        .clip(RoundedCornerShape(du(4f)))
                        .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.60f))
                        .padding(horizontal = du(7f), vertical = du(3f))
                ) {
                    Text(
                        chipText,
                        color = TvColors.Text,
                        fontSize = su(9f),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(du(10f)))
        Text(
            text = media.titleText(),
            color = TvColors.Secondary,
            fontSize = su(14f),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
