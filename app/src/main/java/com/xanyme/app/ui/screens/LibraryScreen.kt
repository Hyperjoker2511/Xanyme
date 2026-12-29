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
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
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
import coil.size.Precision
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
import com.xanyme.app.ui.components.cardGlowShadow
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

/**
 * Library quick-play decision (1.22.5 doubt-review). The
 * episode is clamped to what exists: the lower of the
 * planned total and the AIRED count, when either is known.
 * A completed show (or one watched to its known end under
 * COMPLETED) replays episode 1 and the label says so. A
 * show caught up with airing — or with nothing aired yet —
 * has no episode to play: [episode] is null and [label] /
 * [plainNote] say why in plain words instead of launching
 * an unaired episode number at the sources.
 */
internal data class LibraryQuickPlay(
    val episode: Int?,
    val label: String,
    val plainNote: String?
)

internal fun libraryQuickPlay(
    status: String,
    watchedEpisode: Int,
    totalEpisodes: Int?,
    airedEpisodes: Int?
): LibraryQuickPlay {
    val caps = listOfNotNull(
        totalEpisodes?.takeIf { it > 0 },
        airedEpisodes?.takeIf { it > 0 }
    )
    val cap = caps.minOrNull()
    if (airedEpisodes != null && airedEpisodes <= 0) {
        return LibraryQuickPlay(
            episode = null,
            label = "No episodes aired yet",
            plainNote = "No episodes of this show have aired yet."
        )
    }
    if (status == "COMPLETED") {
        return LibraryQuickPlay(
            episode = 1,
            label = "Play episode 1 again",
            plainNote = null
        )
    }
    if (cap != null && watchedEpisode >= cap) {
        return LibraryQuickPlay(
            episode = null,
            label = "You're caught up — episode ${cap + 1} hasn't aired yet",
            plainNote = "You're caught up. Episode ${cap + 1} hasn't aired yet."
        )
    }
    val next = (watchedEpisode + 1).coerceAtLeast(1)
        .let { if (cap != null) it.coerceAtMost(cap) else it }
    return LibraryQuickPlay(
        episode = next,
        label = "Play episode $next",
        plainNote = null
    )
}

internal object LibraryStateCache {
    var library: List<LibraryEntry>? = null
    var history: List<com.xanyme.app.data.HistoryEntry>? = null
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun sortLibraryEntries(
    entries: List<LibraryEntry>,
    sort: String
): List<LibraryEntry> = when (sort) {
    "az" -> entries.sortedBy { it.title.lowercase() }
    "score" -> entries.sortedByDescending { it.score ?: 0 }
    else -> entries.sortedByDescending {
        maxOf(it.updatedAt, it.lastWatched)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    isTv: Boolean,
    db: AppDatabase,
    onOpenDetails: (Int) -> Unit,
    onBrowse: () -> Unit,
    onOpenSourceShow: (String) -> Unit,
    // The Airing Schedule door (1.7.0): defaulted so every
    // existing call site compiles untouched; MainActivity wires
    // it to the "schedule" route.
    onOpenSchedule: () -> Unit = {},
    onPlay: (Int, Int) -> Unit = { _, _ -> }
) {
    // Hoisted replay: returning to Library paints the
    // last known rows at once; loading is cold-only.
    val libraryFlow by remember(db) { db.library().all() }
        .collectAsState(initial = LibraryStateCache.library)
    val historyFlow by remember(db) { db.history().all() }
        .collectAsState(initial = LibraryStateCache.history)
    androidx.compose.runtime.SideEffect {
        if (libraryFlow != null) LibraryStateCache.library = libraryFlow
        if (historyFlow != null) LibraryStateCache.history = historyFlow
    }
    // Flicker fix (1.22.1): never show empty state before first DB emission.
    val libraryLoaded = libraryFlow != null && historyFlow != null
    val library = libraryFlow.orEmpty()
    val history = historyFlow.orEmpty()
    // Auto tracker pull on library open (1.20.1): throttled
    // + backoff-gated inside the sync facades, IO only —
    // no UI, no focus work, never blocks the screen.
    val libraryContext = LocalContext.current
    LaunchedEffect(Unit) {
        com.xanyme.app.data.AniListSync.onLibraryOpen(libraryContext)
    }
    // (Audit fix: a focusedEntry/backdropUrl pair lived here,
    // but nothing ever assigned focusedEntry and nothing read
    // backdropUrl — the neighbour-focus wiring below runs
    // through TvLibraryContent's onCardFocused instead.)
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

    // Quick-play door (1.22.5): one decision for the phone
    // row button and both faces' long-press Play; an
    // unaired/caught-up show gets a plain line, no launch.
    fun quickPlay(entry: LibraryEntry) {
        val decision = libraryQuickPlay(
            status = entry.status,
            watchedEpisode = entry.watchedEpisode,
            totalEpisodes = entry.totalEpisodes,
            airedEpisodes = airedById[entry.mediaId]
        )
        val episode = decision.episode
        if (episode != null) {
            onPlay(entry.mediaId, episode)
        } else {
            android.widget.Toast.makeText(
                libraryContext,
                decision.plainNote ?: decision.label,
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }
    fun quickPlayLabel(entry: LibraryEntry): String = libraryQuickPlay(
        status = entry.status,
        watchedEpisode = entry.watchedEpisode,
        totalEpisodes = entry.totalEpisodes,
        airedEpisodes = airedById[entry.mediaId]
    ).label

    // Same rule as Home's Continue Watching: watching /
    // repeating with episodes left — finished shows leave
    // the continue set even if the status still says
    // WATCHING. The list itself observes the library table,
    // so a landing pull refreshes it in place.
    val continueWatching = library.filter {
        it.watchedEpisode > 0 &&
            (it.status == "WATCHING" || it.status == "REPEATING") &&
            (it.totalEpisodes == null || it.totalEpisodes <= 0 ||
                it.watchedEpisode < it.totalEpisodes)
    }
    val watchlist = library.filter { it.status == "PLANNING" }
    val watching = library.filter { it.status == "WATCHING" }
    val completed = library.filter { it.status == "COMPLETED" }
    // On hold / Dropped rows (1.10.0, AniList sync spec §5.3
    // gap 4): these two statuses had no row anywhere, so an
    // entry in either — e.g. one imported from AniList's
    // PAUSED / DROPPED lists — was invisible. Same sections,
    // same row component as Watching / Completed below.
    val onHold = library.filter { it.status == "ON_HOLD" }
    val rewatching = library.filter { it.status == "REPEATING" }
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
    var phoneFilter by remember { mutableStateOf("WATCHING") }
    // In-list filter (Aperture adopt): title filter, shown
    // on phone only when the library is big enough to need it.
    var phoneTitleFilter by remember { mutableStateOf("") }
    // Live from the store: a Settings pick applies here
    // without waiting for this screen to be recreated.
    val phoneSort =
        com.xanyme.app.ui.theme.AppearanceStore.librarySort
    val statusGroups = listOf(
        Triple("WATCHING", "Watching", watching),
        Triple("PLANNING", "Watchlist", watchlist),
        Triple("COMPLETED", "Completed", completed),
        Triple("REPEATING", "Rewatching", rewatching),
        Triple("ON_HOLD", "On hold", onHold),
        Triple("DROPPED", "Dropped", dropped)
    )
    val selectedEntries = sortLibraryEntries(
        statusGroups.firstOrNull { it.first == selectedStatus }?.third
            ?: watching,
        com.xanyme.app.ui.theme.AppearanceStore.librarySort
    )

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
                // Instant shell (1.22.74): stash the
                // library row as a partial seed so
                // Details paints poster/title frame 0.
                if (e.mediaId > 0) {
                    com.xanyme.app.data.DetailsPartialSeedCache.put(
                        com.xanyme.app.data.Media(
                            id = e.mediaId,
                            title = com.xanyme.app.data.MediaTitle(
                                english = e.title
                            ),
                            coverImage = com.xanyme.app.data.CoverImage(
                                large = e.coverUrl
                            ),
                            episodes = e.totalEpisodes,
                            averageScore = e.score
                        )
                    )
                }
                onOpenDetails(e.mediaId)
            }
        }
    }

    if (!libraryLoaded) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Loading your library…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
        }
        return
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
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = { onBrowse() },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                // Primary fill: on-primary focus ring, and a
                // ring at all — this button had none on TV.
                modifier = (if (isTv) Modifier.focusGate(browseGate) else Modifier)
                    .tvFocus(
                        isTv, RoundedCornerShape(12.dp),
                        ringColor = MaterialTheme.colorScheme.onPrimary
                    )
            ) { Text("Browse anime") }
            Spacer(modifier = Modifier.height(12.dp))
            // The schedule door stands even with an empty
            // library: the week's airings are worth seeing
            // before anything has been added.
            Button(shape = RoundedCornerShape(12.dp), 
                onClick = { onOpenSchedule() },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onBackground),
                modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp))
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
                onPlay = { quickPlay(ae) },
                playLabel = quickPlayLabel(ae),
                onDetails = { openEntry(ae) },
                detailsLabel = "Open"
            )
        }
        return
    }

    // Pack Library (1.22.0): ScreenTitle, AniList sync card,
    // status chips with counts, sort row, vertical cards
    // (72x104 cover, progress, Ep x/y, NEW badge). Real data
    // only; long-press keeps Open/Remove; schedule door kept.
    Box(modifier = Modifier.fillMaxSize().background(com.xanyme.app.ui.components.Pack.Bg)) {
        val filters = listOf(
            "ALL" to "All", "WATCHING" to "Watching",
            "PLANNING" to "Watchlist", "COMPLETED" to "Completed",
            "REPEATING" to "Rewatching",
            "ON_HOLD" to "On hold", "DROPPED" to "Dropped"
        )
        val counts = mapOf(
            "ALL" to library.size, "WATCHING" to watching.size,
            "PLANNING" to watchlist.size, "COMPLETED" to completed.size,
            "REPEATING" to rewatching.size,
            "ON_HOLD" to onHold.size, "DROPPED" to dropped.size
        )
        val baseEntries = when (phoneFilter) {
            "WATCHING" -> watching
            "PLANNING" -> watchlist
            "COMPLETED" -> completed
            "REPEATING" -> rewatching
            "ON_HOLD" -> onHold
            "DROPPED" -> dropped
            else -> library
        }
        val titleFiltered = if (phoneTitleFilter.isBlank()) {
            baseEntries
        } else {
            baseEntries.filter {
                it.title.contains(phoneTitleFilter.trim(), ignoreCase = true)
            }
        }
        val shownEntries = sortLibraryEntries(titleFiltered, phoneSort)
        val phoneGrid =
            com.xanyme.app.ui.theme.AppearanceStore.libraryView == "grid"
        // Poster size on phone (was dead here): grid density
        // and list thumbnail follow the same pick as TV.
        val phonePoster = PosterSizeSetting.current(LocalContext.current)
        val phoneGridCols = when (phonePoster) {
            PosterSizeSetting.SMALL -> 4
            PosterSizeSetting.LARGE -> 2
            else -> 3
        }
        val phoneThumbScale = PosterSizeSetting.scaleFactor(phonePoster)
        val libContext = LocalContext.current
        var aniTick by remember { mutableStateOf(0) }
        var aniPanelOpen by remember { mutableStateOf(false) }
        val aniSignedIn = aniTick.let {
            com.xanyme.app.data.AniListAuth.isSignedIn(libContext)
        }
        var syncing by remember { mutableStateOf(false) }
        var syncNote by remember { mutableStateOf<String?>(null) }
        // Glow room (1.22.21 P2): card glow shadows were
        // clipped/overdrawn by neighbouring items at the
        // shipped 12dp spacing. Glow on widens the item
        // spacing; off is the shipped layout exactly.
        val libraryGlow =
            com.xanyme.app.ui.theme.AppearanceStore.glowRoom
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = sidePad, end = sidePad, bottom = if (isTv) 48.dp else com.xanyme.app.ui.components.rememberPhoneNavClearance()
            ),
            verticalArrangement = Arrangement.spacedBy(
                if (libraryGlow) 20.dp else 12.dp
            )
        ) {
            item {
                com.xanyme.app.ui.components.MobileHeader(
                    title = "Library",
                    subtitle = "${library.size} titles"
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(com.xanyme.app.ui.components.Pack.Card)
                        .clickable {
                            if (!aniSignedIn) {
                                // Signed out: the card is the
                                // sign-in door, not a dead end.
                                aniPanelOpen = true
                            } else if (!syncing) {
                                syncing = true
                                scope.launch {
                                    syncNote = runCatching {
                                        com.xanyme.app.data.AniListSync
                                            .syncNow(libContext, full = true)
                                    }.getOrNull()
                                        ?: "Sync didn't finish — check " +
                                            "your connection and try again"
                                    syncing = false
                                }
                            }
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.width(48.dp).height(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(com.xanyme.app.ui.theme.SemanticColors.AnilistBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("AL", color = Color.White, fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold)
                    }
                    Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(
                            if (aniSignedIn) "AniList · two-way sync"
                            else "Connect AniList",
                            color = com.xanyme.app.ui.components.Pack.Text, fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            when {
                                syncing -> "Sending and receiving changes…"
                                syncNote != null -> syncNote!!
                                aniSignedIn -> "Tap to sync now"
                                else -> "Tap to sign in and keep your list in sync"
                            },
                            color = com.xanyme.app.ui.components.Pack.Muted,
                            fontSize = 13.sp, maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    if (aniSignedIn) {
                        Box(
                            modifier = Modifier.height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (syncing) "Syncing…" else "Sync",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, softWrap = false
                            )
                        }
                    }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filters.size, key = { filters[it] }, contentType = { "library-filter" }) { i ->
                        val (key, label) = filters[i]
                        com.xanyme.app.ui.components.MobileChip(
                            label = label,
                            selected = phoneFilter == key,
                            onClick = { phoneFilter = key },
                            count = counts[key] ?: 0
                        )
                    }
                }
                Row(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Sort:", color = com.xanyme.app.ui.components.Pack.Muted,
                        fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    listOf(
                        "recent" to "Recently updated",
                        "az" to "A to Z", "score" to "Score"
                    ).forEach { (key, label) ->
                        Box(
                            modifier = Modifier.height(32.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (phoneSort == key) com.xanyme.app.ui.components.Pack.Text.copy(alpha = 0.20f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    com.xanyme.app.ui.theme
                                        .AppearanceStore
                                        .setLibrarySort(libContext, key)
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label,
                                color = if (phoneSort == key) com.xanyme.app.ui.components.Pack.Text
                                else com.xanyme.app.ui.components.Pack.Muted,
                                fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, softWrap = false
                            )
                        }
                    }
                }
                if (library.size > 24) {
                    androidx.compose.material3.OutlinedTextField(
                        value = phoneTitleFilter,
                        onValueChange = { phoneTitleFilter = it },
                        singleLine = true,
                        placeholder = { Text("Filter this list…") },
                        modifier = Modifier.fillMaxWidth()
                            .padding(top = 12.dp)
                    )
                }
                com.xanyme.app.ui.components.MobileSoftButton(
                    label = "Airing this week",
                    onClick = { onOpenSchedule() },
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
            if (shownEntries.isEmpty()) {
                item {
                    val label = filters.firstOrNull { it.first == phoneFilter }?.second
                        ?: phoneFilter
                    com.xanyme.app.ui.components.MobileEmpty(
                        title = "Nothing in $label yet",
                        text = "Open any anime and tap Add to Library. It will show up here.",
                        actionLabel = "Find something to watch",
                        onAction = { onBrowse() }
                    )
                }
            }
            if (phoneGrid) {
                itemsIndexed(
                    shownEntries.chunked(phoneGridCols),
                    key = { i, _ -> "libgrid-$i" }
                ) { rowIndex, rowEntries ->
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val gridGap = if (libraryGlow) 18.dp else 12.dp
                        val cellW = (maxWidth - gridGap * (phoneGridCols - 1)) / phoneGridCols
                        Row(
                            horizontalArrangement =
                                Arrangement.spacedBy(gridGap)
                        ) {
                            rowEntries.forEachIndexed { colIndex, e ->
                                PosterCard(
                                    staggerIndex = rowIndex * phoneGridCols + colIndex,
                                    staggerKey = "library:${e.mediaId}",
                                    media = Media(
                                        id = e.mediaId,
                                        title = MediaTitle(
                                            english = e.title
                                        ),
                                        coverImage = CoverImage(
                                            large = e.coverUrl
                                        ),
                                        episodes = e.totalEpisodes,
                                        averageScore = e.score
                                    ),
                                    width = cellW,
                                    height = cellW * 1.5f,
                                    onClick = { openEntry(e) },
                                    onLongClick = { actionEntry = e },
                                    badge = if (
                                        e.mediaId in newEpisodeIds
                                    ) {
                                        "NEW"
                                    } else {
                                        null
                                    }
                                )
                            }
                        }
                    }
                }
            } else {
            itemsIndexed(shownEntries, key = { _, e -> e.mediaId }) { _, e ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                        // Card glow + ring (Patch E), outside
                        // the clip below.
                        .cardGlowShadow(
                            RoundedCornerShape(
                                com.xanyme.app.ui.theme
                                    .AppearanceStore.cardRoundnessDp.dp
                            )
                        )
                        .clip(
                            RoundedCornerShape(
                                com.xanyme.app.ui.theme.AppearanceStore
                                    .cardRoundnessDp.dp
                            )
                        )
                        .background(com.xanyme.app.ui.components.Pack.Card)
                        .combinedClickable(
                            onClick = { openEntry(e) },
                            onLongClick = { actionEntry = e }
                        )
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        val rowUrl = com.xanyme.app.data
                            .upgradeAniListCoverUrl(e.coverUrl).orEmpty()
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(rowUrl).size(216, 312)
                                .precision(Precision.EXACT)
                                .memoryCacheKey("$rowUrl@216x312")
                                .crossfade(false).build(),
                            contentDescription = e.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.width(72.dp * phoneThumbScale).height(104.dp * phoneThumbScale)
                                .clip(
                                    RoundedCornerShape(
                                        com.xanyme.app.ui.theme
                                            .AppearanceStore
                                            .cardRoundnessDp.dp
                                    )
                                )
                                .background(com.xanyme.app.ui.components.Pack.Card2)
                        )
                        if (e.mediaId in newEpisodeIds) {
                            Box(
                                modifier = Modifier.align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text("NEW", color = MaterialTheme.colorScheme.onPrimary,
                                    fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
                        if (com.xanyme.app.ui.theme.AppearanceStore
                                .cardTitle
                        ) {
                            Text(e.title, color = com.xanyme.app.ui.components.Pack.Text, fontSize = 15.sp,
                                fontWeight = FontWeight.Bold, lineHeight = 19.sp,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            filters.firstOrNull { it.first == e.status }?.second
                                ?: e.status,
                            color = com.xanyme.app.ui.components.Pack.Muted,
                            fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp)
                        )
                        // Episodes and score are independent
                        // toggles (score used to nest inside
                        // episodes, so hiding episodes hid it).
                        val showEps = com.xanyme.app.ui.theme
                            .AppearanceStore.cardEpisodes
                        val listScore = if (com.xanyme.app.ui.theme
                                .AppearanceStore.cardScore
                        ) e.score else null
                        if (showEps || listScore != null) {
                        Row(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showEps) {
                                Text(
                                    "Ep ${e.watchedEpisode}",
                                    color = com.xanyme.app.ui.components.Pack.Text, fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    " / ${e.totalEpisodes ?: "?"}",
                                    color = com.xanyme.app.ui.components.Pack.Muted,
                                    fontSize = 13.sp
                                )
                            }
                            listScore?.let { sc ->
                                Text(
                                    (if (showEps) "   " else "") +
                                        "★ ${"%.1f".format(sc / 10.0)}",
                                    color = com.xanyme.app.ui.components.Pack.Text.copy(alpha = 0.8f),
                                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        }
                        val total = e.totalEpisodes ?: 0
                        if (total > 0) {
                            Box(
                                modifier = Modifier.fillMaxWidth()
                                    .padding(top = 8.dp).height(6.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(com.xanyme.app.ui.components.Pack.Text.copy(alpha = 0.20f))
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxWidth(
                                        (e.watchedEpisode.toFloat() / total)
                                            .coerceIn(0f, 1f)
                                    ).height(6.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                    }
                    // Quick-play (1.22.5): straight to the next
                    // episode, no Details stop.
                    Box(
                        modifier = Modifier.padding(start = 8.dp)
                            .size(44.dp).clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable { quickPlay(e) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("▶", color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            }
            if (history.isNotEmpty() && phoneFilter == "ALL") {
                item {
                    com.xanyme.app.ui.components.MobileSectionTitle(
                        "History", modifier = Modifier.padding(top = 16.dp)
                    )
                    Column(
                        modifier = Modifier.clip(RoundedCornerShape(12.dp))
                            .background(com.xanyme.app.ui.components.Pack.Card)
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        history.take(20).forEach { h ->
                            Text(
                                text = "${h.title}  •  Episode ${h.episode}",
                                color = com.xanyme.app.ui.components.Pack.Text.copy(alpha = 0.85f),
                                fontSize = 14.5.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                                    .then(
                                        if (h.mediaId > 0) {
                                            Modifier.clickable {
                                                com.xanyme.app.data.DetailsPartialSeedCache.put(
                                                    com.xanyme.app.data.Media(
                                                        id = h.mediaId,
                                                        title = com.xanyme.app.data.MediaTitle(
                                                            english = h.title
                                                        ),
                                                        coverImage = com.xanyme.app.data.CoverImage(
                                                            large = h.coverUrl
                                                        )
                                                    )
                                                )
                                                onOpenDetails(h.mediaId)
                                            }
                                        } else Modifier
                                    )
                                    .padding(vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }
        actionEntry?.let { ae ->
            PosterActionsDialog(
                title = ae.title,
                isTv = isTv,
                onDismiss = { actionEntry = null },
                libraryLabel = "Remove from Library",
                onToggleLibrary = {
                    scope.launch { LibraryStore(db).delete(ae.mediaId) }
                },
                onPlay = { quickPlay(ae) },
                playLabel = quickPlayLabel(ae),
                onDetails = { openEntry(ae) },
                detailsLabel = "Open"
            )
        }
        if (aniPanelOpen) {
            AniListSignInPanel(
                isTv = false,
                onDismiss = { aniPanelOpen = false },
                onSignedIn = {
                    aniPanelOpen = false
                    aniTick++
                }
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
                    episodes = e.totalEpisodes,
                    averageScore = e.score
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
                    staggerIndex = index,
                    staggerKey = "library-tv:${e.mediaId}",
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

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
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
                .padding(start = du(0f), top = du(8f), end = du(0f), bottom = du(16f)),
            horizontalArrangement = Arrangement.spacedBy(du(12f))
        ) {
            itemsIndexed(statusGroups, key = { _, g -> g.first }) { index, (status, label, group) ->
                val selected = status == selectedStatus
                val chipShape = RoundedCornerShape(du(20f))
                Box(
                    modifier = Modifier
                        .clip(chipShape)
                        .background(if (selected) accent else TvColors.Surface2)
                        // Selected fill is the accent: on-accent ring.
                        .tvFloatFocus(
                            1.0f,
                            ringColor = if (selected) {
                                AccentStore.onColor
                            } else {
                                accent
                            }
                        )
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
                        color = if (selected) AccentStore.onColor else TvColors.Text,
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
        // List view (1.22.7): same entries/gates/doors, one
        // compact row each. Default stays the grid.
        if (com.xanyme.app.ui.theme.AppearanceStore.libraryView ==
            "list"
        ) {
            // Glow room (1.22.21 P2): the focused row's
            // glow was clipped at the list edges (no
            // start/end padding, 10du spacing). Glow on
            // pads every side; off is shipped exactly.
            val tvListGlow =
                com.xanyme.app.ui.theme.AppearanceStore.glowRoom
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = if (tvListGlow) du(14f) else du(0f),
                    top = if (tvListGlow) du(20f) else du(12f),
                    end = if (tvListGlow) du(14f) else du(0f),
                    bottom = du(40f)
                ),
                verticalArrangement = Arrangement.spacedBy(
                    if (tvListGlow) du(18f) else du(10f)
                )
            ) {
                items(entries, key = { e -> e.mediaId }) { e ->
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
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .focusGate(cellGate)
                            .onFocusChanged { state ->
                                if (state.isFocused) onCardFocused(e)
                            }
                            .tvFloatFocus(
                                1.02f,
                                RoundedCornerShape(
                                    du(
                                        com.xanyme.app.ui.theme
                                            .AppearanceStore
                                            .cardRoundnessDp.toFloat()
                                    )
                                ),
                                glowRing = true
                            )
                            .clip(
                                RoundedCornerShape(
                                    du(
                                        com.xanyme.app.ui.theme
                                            .AppearanceStore
                                            .cardRoundnessDp.toFloat()
                                    )
                                )
                            )
                            .background(TvColors.Card)
                            .combinedClickable(
                                onClick = { onClick(e) },
                                onLongClick = { onLongClick(e) }
                            )
                            .padding(du(10f)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val listUrl = com.xanyme.app.data
                            .upgradeAniListCoverUrl(e.coverUrl).orEmpty()
                        AsyncImage(
                            model = ImageRequest.Builder(
                                LocalContext.current
                            ).data(listUrl).size(216, 304)
                                .precision(Precision.EXACT)
                                .memoryCacheKey("$listUrl@216x304")
                                .crossfade(false).build(),
                            contentDescription = e.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.width(
                                du(
                                    54f * PosterSizeSetting.scaleFactor(
                                        PosterSizeSetting.current(
                                            LocalContext.current
                                        )
                                    )
                                )
                            )
                                .height(
                                    du(
                                        76f * PosterSizeSetting.scaleFactor(
                                            PosterSizeSetting.current(
                                                LocalContext.current
                                            )
                                        )
                                    )
                                )
                                .clip(
                                    RoundedCornerShape(
                                        du(
                                            com.xanyme.app.ui.theme
                                                .AppearanceStore
                                                .cardRoundnessDp.toFloat()
                                        )
                                    )
                                )
                                .background(TvColors.Surface2)
                        )
                        Column(
                            modifier = Modifier.weight(1f)
                                .padding(start = du(16f))
                        ) {
                            if (com.xanyme.app.ui.theme
                                    .AppearanceStore.cardTitle
                            ) {
                                Text(
                                    e.title, color = TvColors.Text,
                                    fontSize = su(17f),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val tvListMeta = listOfNotNull(
                                if (com.xanyme.app.ui.theme
                                        .AppearanceStore.cardEpisodes
                                ) {
                                    "Ep ${e.watchedEpisode}" +
                                        " / ${e.totalEpisodes ?: "?"}"
                                } else null,
                                if (com.xanyme.app.ui.theme
                                        .AppearanceStore.cardScore
                                ) {
                                    e.score?.let {
                                        "★ ${"%.1f".format(it / 10.0)}"
                                    }
                                } else null
                            ).joinToString("   ")
                            if (tvListMeta.isNotEmpty()) {
                                Text(
                                    tvListMeta,
                                    color = TvColors.Secondary,
                                    fontSize = su(14f),
                                    modifier = Modifier
                                        .padding(top = du(4f))
                                )
                            }
                        }
                    }
                }
            }
            return@Column
        }
        // Grid: padding L40 T12 R40 B40, cross spacing 18u, main
        // spacing 22u; columns by the one column rule.
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val scale = LocalTvScale.current
            val gridWidthU = maxWidth.value / scale
            val columns = tvGridColumns(posterSizeSettingCount(context), gridWidthU)
            // Glow room (1.22.21 P2): edge cells' focused
            // glow was clipped by the grid viewport (zero
            // start/end padding). Glow on pads the grid
            // and the cell width accounts for it; off is
            // the shipped geometry exactly.
            val tvGridGlow =
                com.xanyme.app.ui.theme.AppearanceStore.glowRoom
            val gridPadU = if (tvGridGlow) 14f else 0f
            val cellWidthU = (gridWidthU - gridPadU * 2f -
                (columns - 1) * 18f) / columns
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(
                    start = du(gridPadU),
                    top = if (tvGridGlow) du(20f) else du(12f),
                    end = du(gridPadU), bottom = du(40f)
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
                            episodes = e.totalEpisodes,
                            averageScore = e.score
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
    // du()-scaled radius, consistent with TvPosterCard
    // and this cell's du() width (fresh review).
    val posterShape = RoundedCornerShape(
        du(
            com.xanyme.app.ui.theme.AppearanceStore
                .cardRoundnessDp.toFloat()
        )
    )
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
                // Card glow follows dynamic poster colour
                // here too (1.22.11 fresh review: Library/
                // Search cells glowed picked-accent while
                // Home followed the poster).
                .tvFloatFocus(
                    1.05f, posterShape,
                    glowColor = com.xanyme.app.ui.theme
                        .heroAccentColor(media.coverImage?.color),
                    glowRing = true
                )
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
            val cellUrl = media.coverUrl().orEmpty()
            val cellWpx = with(density) { posterW.roundToPx() }
            val cellHpx = with(density) { (posterW * 1.5f).roundToPx() }
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(cellUrl)
                    .size(cellWpx, cellHpx)
                    .precision(Precision.EXACT)
                    .memoryCacheKey("$cellUrl@${cellWpx}x$cellHpx")
                    .crossfade(false)
                    .build(),
                contentDescription = media.titleText(),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // Title on poster (Patch F1).
            if (com.xanyme.app.ui.theme.AppearanceStore
                    .cardStyle ==
                com.xanyme.app.ui.theme.AppearanceStore
                    .CARD_STYLE_ON_POSTER &&
                com.xanyme.app.ui.theme.AppearanceStore.cardTitle
            ) {
                com.xanyme.app.ui.components.CardTitleOverlay(
                    title = media.titleText(),
                    meta = listOfNotNull(
                        if (com.xanyme.app.ui.theme
                                .AppearanceStore.cardScore
                        ) {
                            media.scoreText()?.let { "★ $it" }
                        } else {
                            null
                        },
                        if (com.xanyme.app.ui.theme
                                .AppearanceStore.cardEpisodes &&
                            media.episodes != null
                        ) {
                            "${media.episodes} Ep"
                        } else {
                            null
                        }
                    ).joinToString("  ").ifEmpty { null },
                    titleFontSize = su(14f),
                    metaFontSize = su(12f),
                    modifier = Modifier.align(Alignment.BottomStart)
                )
            }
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
                        // Black pill in both themes: white words.
                        color = androidx.compose.ui.graphics.Color.White,
                        fontSize = su(9f),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        // Title / episodes / score: three independent
        // toggles (score was missing on this cell entirely,
        // so TV Library/Search never showed it).
        val cellScore = if (com.xanyme.app.ui.theme
                .AppearanceStore.cardScore
        ) media.scoreText() else null
        val cellEps = if (com.xanyme.app.ui.theme
                .AppearanceStore.cardEpisodes
        ) media.episodes else null
        if (com.xanyme.app.ui.theme.AppearanceStore.cardStyle !=
            com.xanyme.app.ui.theme.AppearanceStore
                .CARD_STYLE_ON_POSTER &&
            (com.xanyme.app.ui.theme.AppearanceStore.cardTitle ||
            cellEps != null || cellScore != null)
        ) {
            Spacer(
                modifier = Modifier.height(
                    du(
                        // Compact rows (Patch F1).
                        if (com.xanyme.app.ui.theme
                                .AppearanceStore.cardStyle ==
                            com.xanyme.app.ui.theme
                                .AppearanceStore
                                .CARD_STYLE_COMPACT
                        ) {
                            4f
                        } else {
                            10f
                        }
                    )
                )
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (com.xanyme.app.ui.theme.AppearanceStore.cardTitle) {
                    Text(
                        text = media.titleText(),
                        color = TvColors.Secondary,
                        fontSize = su(14f),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                val cellMeta = listOfNotNull(
                    cellScore?.let { "★ $it" },
                    cellEps?.let { "$it Ep" }
                ).joinToString("  ")
                if (cellMeta.isNotEmpty()) {
                    Text(
                        text = cellMeta,
                        color = TvColors.Tertiary,
                        fontSize = su(12f),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1, softWrap = false
                    )
                }
            }
        }
    }
}
