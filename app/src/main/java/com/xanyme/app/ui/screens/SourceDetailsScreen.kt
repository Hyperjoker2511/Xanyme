package com.xanyme.app.ui.screens

import com.xanyme.app.ui.theme.AccentStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.AnimeSourcePick
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.Diagnostics
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.FillerGuide
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.LibraryStore
import com.xanyme.app.data.Media
import com.xanyme.app.data.PlaybackRequest
import com.xanyme.app.data.PlaybackStore
import com.xanyme.app.data.SourceShowRef
import com.xanyme.app.data.SourceShowStore
import com.xanyme.app.data.userReason
import com.xanyme.app.ui.components.ErrorView
import com.xanyme.app.ui.components.cleanSynopsisText
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.SurfaceVariantDark
import com.xanyme.app.ui.theme.TextPrimary
import com.xanyme.app.ui.theme.TextSecondary
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun episodeLabel(number: Float): String =
    if (number % 1f == 0f) number.toInt().toString() else number.toString()

/** The deterministic library id for a source-only show with no AniList match. */
private fun syntheticMediaId(sourceId: Long, animeUrl: String): Int =
    -1 - ((sourceId.toString() + "|" + animeUrl).hashCode() and 0x3FFFFFFF)

/**
 * A show opened on the source road (plan Step 1c): the show already
 * knows its source, so details, episodes and Play go straight
 * through it — no AniList title-matching on this road. Add to
 * Library resolves the AniList id when it can and links the library
 * entry back to this exact source show ([SourceShowRef]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceDetailsScreen(
    token: String,
    isTv: Boolean,
    db: AppDatabase,
    onPlaySession: (String, Int) -> Unit,
    onBack: () -> Unit,
    onOpenSources: () -> Unit = {},
    onOpenDetails: (Int) -> Unit = {}
) {
    // Own Back handling (1.17.9): see DiagnosticsScreen —
    // full-screen routes carry their own handler instead of
    // relying on the NavController's dispatcher callback
    // alone.
    BackHandler { onBack() }
    val entry = remember(token) { SourceShowStore.get(token) }
    val sidePad = if (isTv) 64.dp else 16.dp
    val scope = rememberCoroutineScope()

    if (entry == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                "This page expired. Go back and open the show again.",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onBack) { Text("Back") }
        }
        return
    }

    val source = entry.source
    val anime = entry.anime

    var fullAnime by remember { mutableStateOf<SAnime>(anime) }
    var detailsNote by remember { mutableStateOf<String?>(null) }
    var episodes by remember { mutableStateOf<List<SEpisode>>(emptyList()) }
    var epsLoading by remember { mutableStateOf(true) }
    var epsError by remember { mutableStateOf<String?>(null) }
    var retryKey by remember { mutableStateOf(0) }
    // Library state: the resolved library id (AniList id or synthetic),
    // whether the entry is in the library, and how far it was watched.
    var resolvedId by remember { mutableStateOf<Int?>(null) }
    var inLibrary by remember { mutableStateOf(false) }
    var watchedEp by remember { mutableStateOf(0) }
    // Episode range chunk state (1.8.0): which 50-episode block
    // the episodes list shows (-1 = the block holding the next
    // unwatched episode), mirroring the AniList Details page.
    // Pre-1.8.0 this screen listed every episode in one items()
    // run with no ranges at all, so a 1,000-episode show was one
    // endless scroll with no way to jump a block.
    var epRangeIdx by remember { mutableStateOf(-1) }
    var adding by remember { mutableStateOf(false) }
    // Filler labels (1.7.0): this screen works from a SOURCE's
    // show, which has no AniList entry of its own. Labels are
    // applied ONLY when a confident AniList association already
    // exists for this exact source show — a stored SourceShowRef
    // (the manual pairing / library link record for this source
    // + this show's URL) pointing at a real AniList id. That
    // record is a pairing a person (or the Details page's
    // matcher) already made; this screen never invents a match
    // by title for the sake of a label. No ref → no Media → no
    // labels, silently.
    var pairedMedia by remember { mutableStateOf<Media?>(null) }
    var fillerEpisodes by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val fillerContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(pairedMedia?.id) {
        val m = pairedMedia ?: return@LaunchedEffect
        fillerEpisodes = FillerGuide.load(fillerContext, m)
    }

    LaunchedEffect(token, retryKey) {
        // Full details through the source itself; on failure keep the
        // show we were handed and say so plainly.
        val detailed = try {
            ExtensionBridge.details(source, anime, manual = true)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Diagnostics.record(db, source.name, source.id.toString(), "Full details", t)
            detailsNote = "Full details couldn't load: ${t.userReason()}"
            anime
        }
        fullAnime = detailed

        // Which library entry (if any) is this show already linked to?
        val ref = db.sourceShow().refByShow(source.id, anime.url)
        val candidateIds = listOfNotNull(
            ref?.mediaId,
            syntheticMediaId(source.id, anime.url).takeIf { it != ref?.mediaId }
        )
        for (candidate in candidateIds) {
            val libEntry = db.library().get(candidate)
            if (libEntry != null) {
                resolvedId = candidate
                inLibrary = true
                watchedEp = libEntry.watchedEpisode
                break
            }
        }
        if (!inLibrary && ref != null) resolvedId = ref.mediaId

        // The filler association (1.7.0): ONLY the stored
        // pairing/link record for this exact source show counts
        // (see pairedMedia's declaration). A synthetic (negative)
        // id is a source-only show — no AniList entry exists.
        pairedMedia = if (ref != null && ref.mediaId > 0) {
            AniListApi.mediaById(ref.mediaId)
        } else {
            null
        }

        epsLoading = true
        epsError = null
        try {
            episodes = ExtensionBridge.episodes(source, detailed, manual = true)
                .sortedBy { it.episode_number }
            epsLoading = false
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Diagnostics.record(db, source.name, source.id.toString(), "Episodes", t)
            epsLoading = false
            epsError = t.userReason()
        }
    }

    fun play(ep: SEpisode) {
        // No-source routing: if this show's own source has failed
        // its health check and no other source is working either,
        // there is nothing to play through — send the viewer to the
        // Sources screen with its guidance instead of a bare error.
        // (An Unknown/Testing state is not a failure: this screen
        // just loaded episodes through the source, so it may play.)
        val ownFailed = com.xanyme.app.data.SourceHealth.statusOf(source.id) is
            com.xanyme.app.data.SourceStatus.Failed
        if (ownFailed && !com.xanyme.app.data.SourceHealth.hasWorkingSource()) {
            onOpenSources()
            return
        }
        val playToken = PlaybackStore.put(
            PlaybackRequest(
                source = source,
                anime = fullAnime,
                episodes = episodes,
                mediaId = resolvedId,
                title = fullAnime.title,
                coverUrl = fullAnime.thumbnail_url
            )
        )
        onPlaySession(playToken, ep.episode_number.toInt())
    }

    fun toggleLibrary() {
        if (adding) return
        adding = true
        scope.launch {
            try {
                if (inLibrary && resolvedId != null) {
                    // Remove only the library entry; the SourceShowRef
                    // row stays (harmless, and keeps the link if the
                    // show is re-added later).
                    LibraryStore(db).delete(resolvedId!!)
                    inLibrary = false
                    watchedEp = 0
                } else {
                    var id = resolvedId
                    if (id == null) {
                        val ref = db.sourceShow().refByShow(source.id, anime.url)
                        if (ref != null) id = ref.mediaId
                    }
                    if (id != null) {
                        // Already linked to a library id before: re-add
                        // with the source's own data.
                        LibraryStore(db).upsert(
                            LibraryEntry(
                                mediaId = id,
                                title = fullAnime.title,
                                coverUrl = fullAnime.thumbnail_url,
                                status = "PLANNING",
                                totalEpisodes = episodes.size
                            )
                        )
                    } else {
                        val (results, _) = AniListApi.search(anime.title, 1, 10)
                        val best = results.firstOrNull {
                            it.title?.english.equals(anime.title, ignoreCase = true) ||
                                it.title?.romaji.equals(anime.title, ignoreCase = true)
                        } ?: results.firstOrNull()
                        if (best != null) {
                            val existing = db.library().get(best.id)
                            LibraryStore(db).upsert(
                                LibraryEntry(
                                    mediaId = best.id,
                                    title = best.titleText(),
                                    coverUrl = best.coverUrl(),
                                    status = existing?.status ?: "PLANNING",
                                    watchedEpisode = existing?.watchedEpisode ?: 0,
                                    totalEpisodes = best.episodes ?: episodes.size,
                                    score = existing?.score,
                                    lastWatched = existing?.lastWatched ?: 0L
                                )
                            )
                            db.source().setPick(
                                AnimeSourcePick(best.id, source.id.toString())
                            )
                            db.sourceShow().upsert(
                                SourceShowRef(best.id, source.id, anime.url, anime.title)
                            )
                            // The pairing this just stored is
                            // the confident association the
                            // filler labels key on (1.7.0).
                            pairedMedia = best
                            id = best.id
                            watchedEp = existing?.watchedEpisode ?: 0
                        } else {
                            val synthetic = syntheticMediaId(source.id, anime.url)
                            LibraryStore(db).upsert(
                                LibraryEntry(
                                    mediaId = synthetic,
                                    title = anime.title,
                                    coverUrl = anime.thumbnail_url,
                                    status = "PLANNING",
                                    totalEpisodes = episodes.size
                                )
                            )
                            db.sourceShow().upsert(
                                SourceShowRef(synthetic, source.id, anime.url, anime.title)
                            )
                            id = synthetic
                        }
                    }
                    resolvedId = id
                    inLibrary = true
                }
            } finally {
                adding = false
            }
        }
    }

    // Episode-row actions (1.2.0, R2 — parity with the AniList
    // Details page): Menu / long-press on a row opens Play / Mark
    // watched for that episode, writing the same library stores.
    var epActionFor by remember { mutableStateOf<SEpisode?>(null) }

    fun markEpisode(epNum: Int, watched: Boolean) {
        scope.launch {
            var id = resolvedId
            if (id == null) {
                id = syntheticMediaId(source.id, anime.url)
                db.sourceShow().upsert(
                    com.xanyme.app.data.SourceShowRef(id, source.id, anime.url, anime.title)
                )
                resolvedId = id
            }
            val entry = db.library().get(id)
            // Source episode count is the AIRED count, not a
            // verified total (1.22.21): marking the latest
            // aired episode must never auto-complete the
            // show — a pushed COMPLETED inflates tracker
            // progress to the full total and ticks all.
            val total: Int? = null
            if (watched) {
                val newWatched = maxOf(watchedEp, epNum)
                val base = entry ?: LibraryEntry(
                    mediaId = id,
                    title = fullAnime.title,
                    coverUrl = fullAnime.thumbnail_url,
                    status = "WATCHING",
                    watchedEpisode = 0,
                    totalEpisodes = total,
                    lastWatched = System.currentTimeMillis()
                )
                LibraryStore(db).upsert(
                    base.copy(
                        watchedEpisode = newWatched,
                        status = if (total != null && newWatched >= total) {
                            "COMPLETED"
                        } else if (base.status == "PLANNING" ||
                            (base.status == "COMPLETED" &&
                                (base.totalEpisodes ?: 0) > newWatched)
                        ) {
                            "WATCHING"
                        } else {
                            base.status
                        },
                        lastWatched = System.currentTimeMillis()
                    )
                )
                if (entry == null) inLibrary = true
                watchedEp = newWatched
                // Delete watched downloads (Round 1): manual
                // mark outside the player — safe to delete this
                // episode's download now when the switch is on.
                // (Downloads key on the AniList id; a synthetic
                // source-only id simply matches nothing.)
                com.xanyme.app.data.DownloadEngine
                    .deleteWatchedIfEnabled(fillerContext, id, epNum)
            } else {
                if (epNum <= watchedEp) {
                    val newWatched = epNum - 1
                    if (entry != null) {
                        LibraryStore(db).upsert(
                            entry.copy(
                                watchedEpisode = newWatched,
                                status = if (entry.status == "COMPLETED") "WATCHING" else entry.status,
                                lastWatched = System.currentTimeMillis()
                            )
                        )
                    }
                    watchedEp = newWatched
                }
            }
            db.progress().deleteForEpisode(id, epNum)
        }
    }

    val playTarget = episodes.firstOrNull { it.episode_number.toInt() == watchedEp + 1 }
        ?: episodes.firstOrNull { it.episode_number.toInt() > watchedEp }
        ?: episodes.firstOrNull()
    // Episode ranges (1.8.0): blocks of 50 in list order, the
    // AniList Details page's chunking mirrored. The active block
    // defaults to the one holding the NEXT UNWATCHED episode —
    // playTarget IS that episode (watchedEp + 1, else the first
    // beyond it, else the first episode), so the auto block
    // holds playTarget by construction. That is also the focus
    // latch's hard guard: the latch below claims initial focus
    // for the Play BUTTON in the actions item, which is composed
    // on every chunk, and the episode it plays sits in the
    // default chunk — the claim and its target can never be
    // separated by the chunking. (The Details pattern: its
    // autoChunkIdx likewise defaults to the next unwatched
    // episode's block before any focus claim reads the list.)
    val epChunks: List<List<SEpisode>> =
        remember(episodes) { episodes.chunked(50) }
    val epRanges: List<Pair<Int, Int>> =
        remember(epChunks) {
            epChunks.map {
                it.first().episode_number.toInt() to it.last().episode_number.toInt()
            }
        }
    val autoChunkIdx = if (epChunks.isEmpty() || playTarget == null) {
        0
    } else {
        epChunks.indexOfFirst { chunk -> chunk.any { it === playTarget } }
            .takeIf { it >= 0 } ?: 0
    }
    val activeChunkIdx = if (epRangeIdx in epChunks.indices) epRangeIdx else autoChunkIdx
    val activeChunk = epChunks.getOrNull(activeChunkIdx) ?: emptyList()
    // A fresh episode list (a new show, a retry) starts back on
    // its automatic range, exactly as Details resets on a new
    // title. Clicking a rail never touches `episodes`, so this
    // cannot fight a selection.
    LaunchedEffect(episodes) { epRangeIdx = -1 }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Initial focus, LATCHED (focus-escape investigation,
    // 2026-12-02): Play claims focus exactly once, when the
    // episodes first give it a target. The latch and the effect
    // live HERE — in the screen body, outside the LazyColumn —
    // so an item leaving and re-entering composition while the
    // viewer scrolls can never re-fire the claim. Pre-fix, Play
    // carried tvInitialFocus() INSIDE the actions item: its
    // LaunchedEffect(Unit) re-ran every time that item was
    // disposed and recomposed (scroll down past it, travel back
    // up), teleporting focus straight back to Play mid-travel —
    // the owner's "tap up goes direct…", after which one more
    // Up exits the page from its first focusable. HomeScreen's
    // hero carries the same latch idea (initialFocusClaimed);
    // this is that discipline applied to this page.
    var initialFocusClaimed by remember { mutableStateOf(false) }
    val playGate = remember { FocusGate() }
    LaunchedEffect(playTarget) {
        if (isTv && !initialFocusClaimed && playTarget != null) {
            initialFocusClaimed = true
            playGate.claim()
        }
    }

    val downloadItems by com.xanyme.app.data.DownloadEngine.items
        .collectAsState()
    val downloadContext = androidx.compose.ui.platform.LocalContext.current
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        // Header (restructured — screen-waste + focus-escape
        // investigation, 2026-12-02): poster + title + clamped
        // synopsis in ONE item, the main Details page's header
        // shape. Pre-fix the page opened with a 360dp banner
        // item (76% of the TV viewport, a 1920x720 decode) and a
        // separate title/synopsis item whose 6-line synopsis ran
        // ~280dp — together ~640dp of focus-free content above
        // the first focusable (Play), so the page could never be
        // scrolled back to its top by remote and at rest showed
        // ZERO episodes and no actions. Now the header costs
        // ~185dp, Play sits ~200dp into the page (on screen at
        // rest), and the episodes begin within the first screen.
        item {
            SourceDetailsHeader(
                title = fullAnime.title,
                sourceName = source.name,
                genre = fullAnime.genre,
                description = fullAnime.description,
                detailsNote = detailsNote,
                // 1.22.2 poster fallback chain: detailed ->
                // handed-in -> paired AniList cover.
                posterUrl = fullAnime.thumbnail_url?.takeIf { it.isNotBlank() }
                    ?: anime.thumbnail_url?.takeIf { it.isNotBlank() }
                    ?: pairedMedia?.coverUrl()
                    ?: fullAnime.background_url?.takeIf { it.isNotBlank() }
                    ?: anime.background_url?.takeIf { it.isNotBlank() },
                status = fullAnime.status,
                episodeCount = episodes.size,
                author = fullAnime.author?.takeIf { it.isNotBlank() }
                    ?: fullAnime.artist?.takeIf { it.isNotBlank() },
                isTv = isTv,
                sidePad = sidePad
            )
        }
        // Actions: Play first and readable (1.22.13) — on
        // phone it takes the full width with the secondary
        // doors sharing the line below; on TV the same doors
        // sit in one row, Play keeping its latched focus gate.
        item {
            val playButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                if (playTarget != null) {
                    Button(
                        onClick = { play(playTarget) },
                        // Explicit accent pair — accent primary
                        // can be white and washed the label out
                        // white-on-white (owner photo, 1.22.2).
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentStore.current.color,
                            contentColor = AccentStore.onColor
                        ),
                        shape = RoundedCornerShape(28.dp),
                        modifier = buttonModifier
                            .height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.05f, ringColor = AccentStore.onColor)
                            .focusGate(playGate)
                    ) {
                        Text(
                            if (watchedEp > 0) {
                                "Continue Episode ${episodeLabel(playTarget.episode_number)}"
                            } else {
                                "Play Episode ${episodeLabel(playTarget.episode_number)}"
                            },
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            val libraryButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                OutlinedButton(
                    onClick = { toggleLibrary() },
                    enabled = !adding,
                    shape = RoundedCornerShape(28.dp),
                    modifier = buttonModifier
                        .height(52.dp)
                        .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.05f)
                ) {
                    Text(if (inLibrary) "In Library" else "Add to Library", fontSize = 15.sp, maxLines = 1, softWrap = false)
                }
            }
            // When this title resolved to a real AniList
            // entry, its full Details page is one tap away —
            // this source-carried page stays the home for
            // source-only titles.
            val fullId = resolvedId
            val fullDetailsButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                if (fullId != null && fullId > 0) {
                    OutlinedButton(
                        onClick = { onOpenDetails(fullId) },
                        shape = RoundedCornerShape(28.dp),
                        modifier = buttonModifier
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.05f)
                    ) {
                        Text("Full details", fontSize = 15.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
            val backButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                TextButton(
                    onClick = onBack,
                    modifier = buttonModifier
                        .height(52.dp)
                        .tvFocus(isTv, RoundedCornerShape(28.dp))
                ) {
                    Text(
                        "Back",
                        // Theme token, not white: white on the
                        // Light page was invisible (fresh review).
                        color = TextPrimary,
                        fontSize = 15.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (isTv) {
                FlowRow(
                    modifier = Modifier.padding(start = sidePad, end = sidePad, top = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    playButton(Modifier)
                    libraryButton(Modifier)
                    fullDetailsButton(Modifier)
                    backButton(Modifier)
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = sidePad, end = sidePad, top = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (playTarget != null) {
                        playButton(Modifier.fillMaxWidth())
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        libraryButton(Modifier.weight(1f))
                        if (fullId != null && fullId > 0) {
                            fullDetailsButton(Modifier.weight(1f))
                        }
                        backButton(Modifier)
                    }
                }
            }
        }
        // Episodes
        when {
            epsLoading -> {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            epsError != null -> {
                item {
                    ErrorView(epsError!!) { retryKey++ }
                }
            }
            episodes.isEmpty() -> {
                item {
                    Text(
                        "This source lists no episodes for this show.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(start = sidePad, end = sidePad, top = 24.dp)
                    )
                }
            }
            else -> {
                item {
                    Text(
                        "Episodes  •  ${episodes.size}",
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = sidePad, end = sidePad, top = 20.dp, bottom = 4.dp)
                    )
                }
                // Range rail, top (1.8.0): the same
                // EpisodeRangeRail the AniList Details page
                // uses (internal, same package), shown only
                // when the show actually spans ranges.
                if (epChunks.size > 1) {
                    item {
                        EpisodeRangeRail(
                            ranges = epRanges,
                            activeIndex = activeChunkIdx,
                            isTv = isTv,
                            onSelect = { epRangeIdx = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = sidePad, end = sidePad, top = 8.dp)
                        )
                    }
                }
                items(activeChunk) { ep ->
                    SourceEpisodeRow(
                        ep = ep,
                        isTv = isTv,
                        coverUrl = fullAnime.thumbnail_url?.takeIf { it.isNotBlank() }
                            ?: anime.thumbnail_url?.takeIf { it.isNotBlank() }
                            ?: pairedMedia?.coverUrl(),
                        sidePad = sidePad,
                        watchedEp = watchedEp,
                        isNext = ep.episode_number.toInt() == watchedEp + 1,
                        isFiller = ep.episode_number % 1f == 0f &&
                            ep.episode_number.toInt() in fillerEpisodes,
                        onPlay = { play(ep) },
                        onActions = { epActionFor = ep },
                        // The visible toggle and the dialog's
                        // mark action call the SAME markEpisode —
                        // one store path, two doors (1.6.0).
                        onToggleWatched = {
                            val n = ep.episode_number.toInt()
                            markEpisode(n, watched = !(n <= watchedEp))
                        },
                        downloadItem = downloadItems.firstOrNull {
                            it.episodeNumber == ep.episode_number.toInt() &&
                                it.sourceId == source.id.toString()
                        },
                        onDownload = if (isTv) {
                            null
                        } else {
                            {
                                com.xanyme.app.data.DownloadEngine.enqueue(
                                    context = downloadContext,
                                    mediaId = resolvedId
                                        ?: syntheticMediaId(source.id, anime.url),
                                    title = fullAnime.title,
                                    coverUrl = fullAnime.thumbnail_url,
                                    episodeNumber = ep.episode_number.toInt(),
                                    episodeTitle = ep.name.trim()
                                        .takeIf { it.isNotBlank() }
                                        ?: "Episode ${ep.episode_number.toInt()}",
                                    source = source,
                                    anime = fullAnime,
                                    episode = ep
                                )
                            }
                        }
                    )
                }
                // Range rail, bottom (1.8.0): the mirror of the
                // top rail, after the last row of the active
                // range — the owner's "Bottom should also next
                // page selection". Same rail, same epRangeIdx
                // state. A top-rail selection lands at the top
                // of the new range because the viewer is already
                // at the top; the bottom mirror reproduces that
                // landing by scrolling back to the top rail's
                // item (index 3: header, actions, episodes
                // header, rail) once the range switches. Focus
                // order: Down past the last row reaches this
                // rail; Up from it returns to the rows.
                if (epChunks.size > 1) {
                    item {
                        EpisodeRangeRail(
                            ranges = epRanges,
                            activeIndex = activeChunkIdx,
                            isTv = isTv,
                            onSelect = { ci ->
                                epRangeIdx = ci
                                scope.launch {
                                    listState.animateScrollToItem(3)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = sidePad, end = sidePad, top = 8.dp)
                        )
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(48.dp)) }
    }
    // Episode actions dialog (1.2.0, R2).
    epActionFor?.let { ep ->
        val n = ep.episode_number.toInt()
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { epActionFor = null },
            containerColor = com.xanyme.app.ui.theme.SurfaceDark,
            title = {
                Text(
                    "Episode $n",
                    color = com.xanyme.app.ui.theme.TextPrimary,
                    fontSize = if (isTv) 24.sp else 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    androidx.compose.material3.Button(
                        onClick = {
                            epActionFor = null
                            play(ep)
                        },
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = AccentStore.current.color,
                            contentColor = AccentStore.onColor
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .then(if (isTv) Modifier.tvInitialFocus() else Modifier)
                            .tvFocus(isTv, RoundedCornerShape(24.dp), ringColor = AccentStore.onColor)
                    ) {
                        Text("Play episode $n", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            val wasWatched = n <= watchedEp
                            epActionFor = null
                            markEpisode(n, watched = !wasWatched)
                        },
                        shape = RoundedCornerShape(24.dp),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) {
                        Text(
                            if (n <= watchedEp) "Mark as unwatched" else "Mark as watched",
                            fontSize = 16.sp
                        )
                    }
                    androidx.compose.material3.TextButton(
                        onClick = { epActionFor = null },
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) {
                        Text("Cancel", color = TextPrimary, fontSize = 16.sp)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }
}

/**
 * The SourceDetails header (restructured 2026-12-02): the show's
 * own poster beside its title, source line, genre and a synopsis
 * clamped to three lines — the main Details page's header shape,
 * fed with the data this page actually has (the source's own
 * SAnime). Replaces the 360dp banner item + separate synopsis
 * wall: the header now costs ~185dp instead of ~640dp, so the
 * actions and the first episodes share the first screen and the
 * page's first focusable sits near its top.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SourceDetailsHeader(
    title: String,
    sourceName: String,
    genre: String?,
    description: String?,
    detailsNote: String?,
    posterUrl: String?,
    isTv: Boolean,
    sidePad: Dp,
    status: Int = SAnime.UNKNOWN,
    episodeCount: Int = 0,
    author: String? = null
) {
    Row(
        modifier = Modifier.padding(start = sidePad, end = sidePad, top = 18.dp),
        verticalAlignment = Alignment.Top
    ) {
        // The real poster, whole (Fit, never cropped), in a
        // clean 2:3 frame. Sized + EXACT + size-keyed like
        // every other poster slot.
        val posterW = if (isTv) 120.dp else 96.dp
        val posterH = if (isTv) 180.dp else 144.dp
        Box(
            modifier = Modifier
                .width(posterW)
                .height(posterH)
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceVariantDark)
                .border(
                    1.dp,
                    TextPrimary.copy(alpha = 0.14f),
                    RoundedCornerShape(14.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            val realPoster = com.xanyme.app.data
                .upgradeAniListCoverUrl(posterUrl)
            var posterFailed by remember(realPoster) { mutableStateOf(false) }
            if (!realPoster.isNullOrBlank() && !posterFailed) {
                val reqW = if (isTv) 300 else 240
                val reqH = if (isTv) 450 else 360
                AsyncImage(
                    model = coil.request.ImageRequest.Builder(
                        androidx.compose.ui.platform.LocalContext.current
                    ).data(realPoster)
                        .size(reqW, reqH)
                        .precision(coil.size.Precision.EXACT)
                        .memoryCacheKey("$realPoster@${reqW}x$reqH")
                        .crossfade(false).build(),
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    onError = { posterFailed = true },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Designed placeholder, never a bare blue box.
                Text(
                    title.trim().take(1).uppercase().ifBlank { "?" },
                    color = TextPrimary.copy(alpha = 0.85f),
                    fontSize = if (isTv) 44.sp else 36.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                color = TextPrimary,
                fontSize = if (isTv) 30.sp else 25.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = if (isTv) 34.sp else 29.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "From $sourceName",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = if (isTv) 14.sp else 13.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
            // Known facts only, as quiet chips: an unknown
            // status / count / author simply isn't shown —
            // no "UNKNOWN", no "?", no empty labels.
            val chips = listOfNotNull(
                sourceStatusLabel(status),
                episodeCount.takeIf { it > 0 }
                    ?.let { if (it == 1) "1 episode" else "$it episodes" },
                author?.let { cleanSourceMeta(it) }
                    ?.takeIf { it.isNotBlank() }
            )
            if (chips.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (chip in chips) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(SurfaceVariantDark)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                chip,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            genre?.let { cleanSourceMeta(it) }?.takeIf { it.isNotBlank() }?.let { g ->
                Text(
                    g,
                    color = TextSecondary,
                    fontSize = if (isTv) 14.sp else 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            description?.let { raw ->
                val clean = cleanSourceMeta(cleanSynopsisText(raw))
                if (clean.isNotBlank()) {
                    Text(
                        text = clean,
                        color = TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
            detailsNote?.let { note ->
                Text(
                    note,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

/** Plain status words for a source show; null (hidden) when
 *  the source doesn't know — never "UNKNOWN" on screen. */
internal fun sourceStatusLabel(status: Int): String? = when (status) {
    SAnime.ONGOING -> "Ongoing"
    SAnime.COMPLETED, SAnime.PUBLISHING_FINISHED -> "Completed"
    SAnime.LICENSED -> "Licensed"
    SAnime.CANCELLED -> "Cancelled"
    SAnime.ON_HIATUS -> "On hiatus"
    SAnime.UPCOMING -> "Upcoming"
    else -> null
}

/**
 * One episode row on the source road — the main Details page's
 * row shape (DetailsEpisodeRow) fed with an [SEpisode]: a 16:9
 * thumbnail slot that is ALWAYS present (the source's
 * preview_url when it provides one, else a clean "EP n" block),
 * the "E# - Title" line, the episode's own summary where the
 * source provides a real one, and the watched / Next markers
 * this page already tracked. Menu / long-OK opens the episode
 * actions, exactly as before.
 *
 * FOCUS STRUCTURE (1.6.0 restructure — the InstalledSources
 * sibling-stop pattern): pre-1.6.0 the whole row was ONE
 * clickable stop and per-episode mark watched/unwatched lived
 * ONLY behind the Menu/long-press dialog, because a focusable
 * button INSIDE the clickable row recreates the focus trap.
 * The row is now TWO SIBLING stops and the container takes no
 * click and no focus: (1) the content stop — thumbnail, titles
 * and markers; OK plays, Menu/long-OK opens the actions dialog
 * (kept as a courtesy) — and (2) the watched toggle
 * ([SourceWatchedToggle]) at the trailing side, reached by
 * pressing Right from the content stop. The shared [tvRowFocus]
 * sits on the CONTAINER as an observer only (it rings the whole
 * row while either stop holds focus; it is not itself
 * focusable). Focus travel is spatial and column-preserving,
 * identical on the main Details page: Right/Left move between
 * a row's two stops; Up/Down from the content stop lands on
 * the adjacent row's content stop, and from the toggle on the
 * adjacent row's toggle — each column walks the rows in order.
 */
@Composable
internal fun SourceEpisodeRow(
    ep: SEpisode,
    isTv: Boolean,
    coverUrl: String? = null,
    sidePad: Dp,
    watchedEp: Int,
    isNext: Boolean,
    isFiller: Boolean = false,
    onPlay: () -> Unit,
    onActions: () -> Unit,
    onToggleWatched: () -> Unit,
    // 1.18.3: phone download door, same as Details rows.
    downloadItem: com.xanyme.app.data.DownloadItem? = null,
    onDownload: (() -> Unit)? = null
) {
    val epNum = ep.episode_number.toInt()
    // The content stop (thumbnail + titles + markers), shared by
    // both faces. Round 1 phone shape: the Mark watched pill
    // moves BELOW this row (see the layout below), so the title
    // column gets the full remaining width instead of being
    // crushed beside the pill; the title may take two lines on
    // the phone rather than truncating to a few letters.
    val content: @Composable (Modifier) -> Unit = { contentModifier ->
      Row(
        modifier = contentModifier
            .clip(RoundedCornerShape(8.dp))
            .onPreviewKeyEvent { event ->
                val isMenu = event.key == Key.Menu &&
                    event.type == KeyEventType.KeyDown
                val isLongCenter =
                    event.type == KeyEventType.KeyUp &&
                        (event.key == Key.DirectionCenter ||
                            event.key == Key.Enter ||
                            event.key == Key.NumPadEnter) &&
                        event.nativeKeyEvent.isLongPress
                if (isMenu || isLongCenter) {
                    onActions()
                    true
                } else {
                    false
                }
            }
            .clickable { onPlay() }
            .padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
            modifier = Modifier
                .width(if (isTv) 112.dp else 96.dp)
                .height(if (isTv) 63.dp else 54.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceVariantDark),
            contentAlignment = Alignment.Center
        ) {
            val preview = ep.preview_url
            var previewFailed by remember(preview) { mutableStateOf(false) }
            if (!preview.isNullOrBlank() && !previewFailed) {
                AsyncImage(
                    // Sized request, as on the Details rows: 2x
                    // the slot is plenty, and a bare URL here
                    // would decode full-size stills per row
                    // during D-pad scroll.
                    model = coil.request.ImageRequest.Builder(
                        androidx.compose.ui.platform.LocalContext.current
                    ).data(preview).size(300, 168)
                        .precision(coil.size.Precision.EXACT)
                        .memoryCacheKey("$preview@300x168")
                        .crossfade(false).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onError = { previewFailed = true },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // No preview of its own: the shared designed
                // placeholder (1.8.0) — the show's cover art
                // darkened in the slot, or the styled EP block —
                // never the old bare faint "EP n" on an empty box.
                EpisodeThumbnailPlaceholder(epNum, coverUrl, isTv)
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            val epName = ep.name.trim()
            Text(
                if (epName.isNotBlank() &&
                    !epName.equals("Episode ${episodeLabel(ep.episode_number)}", ignoreCase = true)
                ) {
                    "E$epNum - $epName"
                } else {
                    "Episode ${episodeLabel(ep.episode_number)}"
                },
                color = TextPrimary,
                fontSize = if (isTv) 16.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (isTv) 1 else 2,
                overflow = TextOverflow.Ellipsis
            )
            ep.summary?.let { raw ->
                val clean = cleanSourceMeta(cleanSynopsisText(raw))
                if (clean.isNotBlank()) {
                    EpisodeSynopsis(clean, isTv)
                }
            }
        }
        if (isNext) {
            Text("Next", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        if (isFiller) {
            // The "Filler" pill (1.7.0): the main Details page's
            // muted pill in this row's idiom — a dark
            // surface-variant fill with grey text, never the
            // accent. Plain Box + Text: no click, no focus, so
            // the row's two sibling stops are unchanged.
            Box(
                modifier = Modifier
                    .padding(start = 8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(SurfaceVariantDark)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text("Filler", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (epNum in 1..watchedEp) {
            Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 16.sp, modifier = Modifier.padding(start = 8.dp))
        }
      }
    }
    if (isTv) {
        // TV: the shipped two-stop row, unchanged — content stop
        // and toggle stop side by side, spatial focus between
        // them (see the KDoc above).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad, vertical = 2.dp)
                .clip(RoundedCornerShape(14.dp))
                .tvRowFocus(isTv, RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            content(Modifier.weight(1f))
            SourceWatchedToggle(
                isWatched = epNum in 1..watchedEp,
                isTv = isTv,
                onToggle = onToggleWatched
            )
        }
    } else {
        // Phone (1.18.3): same trailing column as the
        // Details rows — eye over download in one 40dp
        // column, aligned with every other episode row
        // (the old below-the-row eye wasted a row of
        // height and sat on no shared edge).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad, vertical = 2.dp)
                .clip(RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            content(Modifier.weight(1f))
            Column(
                modifier = Modifier.padding(start = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                SourceWatchedToggle(
                    isWatched = epNum in 1..watchedEp,
                    isTv = isTv,
                    onToggle = onToggleWatched
                )
                if (onDownload != null) {
                    PhoneEpisodeDownloadButton(
                        item = downloadItem,
                        onDownload = onDownload
                    )
                }
            }
        }
    }
}

/**
 * The episode row's visible watched toggle (1.6.0): its OWN
 * focus stop, a SIBLING of the row's content stop — never
 * nested inside the clickable content (that nesting is the
 * focus trap the gates assert against). It reflects the same
 * watched state the row's ✓ marker reads (`epNum in
 * 1..watchedEp` at the call site, so the two can never
 * disagree): watched shows a filled primary pill with a check
 * glyph and the "Mark unwatched" action label; unwatched shows
 * a muted outline pill with an eye glyph and "Mark watched".
 * Pressing it calls the screen's shared markEpisode — the
 * exact function the Menu/long-press dialog's mark action
 * calls — so the toggle and the dialog can never fork.
 */
@Composable
internal fun SourceWatchedToggle(
    isWatched: Boolean,
    isTv: Boolean,
    onToggle: () -> Unit
) {
    if (!isTv) {
        // Icon only on phone (1.18.2, owner ruling).
        androidx.compose.material3.IconButton(
            onClick = onToggle,
            modifier = Modifier
                .padding(start = 8.dp)
                .size(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    if (isWatched) MaterialTheme.colorScheme.primary
                    else SurfaceVariantDark
                )
        ) {
            Icon(
                if (isWatched) Icons.Filled.Check else Icons.Filled.Visibility,
                contentDescription = if (isWatched) "Mark unwatched" else "Mark watched",
                tint = if (isWatched) MaterialTheme.colorScheme.onPrimary else TextPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
        return
    }
    // 1.22.2 owner rule: icon-only on TV too (no big
    // "Mark watched" words); contentDescription keeps the
    // plain-words label for accessibility/tests.
    androidx.compose.material3.IconButton(
        onClick = onToggle,
        modifier = Modifier
            .padding(start = 12.dp)
            .size(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                // Primary, not white: a white pill vanished
                // on the Light page (fresh review); in Dark
                // the default accent IS white, unchanged.
                if (isWatched) MaterialTheme.colorScheme.primary
                else SurfaceVariantDark
            )
            .tvFocus(isTv, RoundedCornerShape(24.dp))
    ) {
        Icon(
            if (isWatched) Icons.Filled.Check else Icons.Filled.Visibility,
            contentDescription = if (isWatched) "Mark unwatched" else "Mark watched",
            tint = if (isWatched) MaterialTheme.colorScheme.onPrimary else TextPrimary,
            modifier = Modifier.size(22.dp)
        )
    }
}

/**
 * 1.22.2: clean a source's raw metadata dump
 * ("Duration ? | Episodes ? | UNKNOWN") into plain meta —
 * segments whose value is unknown (?, UNKNOWN, N/A, -) are
 * dropped, known segments keep their words, and a dump with
 * nothing known becomes empty so the caller hides it.
 */
internal fun cleanSourceMeta(raw: String): String {
    // A whole value that just says "unknown" (genre,
    // author, synopsis alike) is hidden, not shown.
    val wholeUnknown = setOf(
        "?", "unknown", "n/a", "na", "-", "null", "none",
        "no description", "no synopsis", "no synopsis available",
        "description unknown", "not available", "tba", "tbd"
    )
    if (raw.trim().trim('.', ' ').lowercase() in wholeUnknown) return ""
    // Only a metadata-shaped dump is cleaned; a real
    // synopsis passes through untouched.
    val looksMeta = raw.contains('|') ||
        Regex("(?i)(duration|episodes|status|type|released)\\s*[:?]").containsMatchIn(raw)
    if (!looksMeta) return raw.trim()
    val unknown = setOf("?", "unknown", "n/a", "na", "-", "null", "none")
    return raw.split('|', '•', '\n')
        .map { it.trim().trim(',', ';') }
        .filter { seg ->
            if (seg.isBlank()) return@filter false
            val value = seg.substringAfter(':', seg)
                .substringAfter(' ', seg).trim()
            val whole = seg.lowercase()
            whole !in unknown &&
                value.lowercase() !in unknown &&
                !seg.endsWith("?") &&
                !(whole.contains("unknown") && seg.length < 40)
        }
        .joinToString("  •  ")
}
