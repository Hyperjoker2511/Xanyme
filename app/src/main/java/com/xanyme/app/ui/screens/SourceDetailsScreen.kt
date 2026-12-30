package com.xanyme.app.ui.screens

import com.xanyme.app.ui.theme.motionScrollToItem

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.xanyme.app.data.episodeSeasonOf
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
import com.xanyme.app.ui.components.PhoneAdaptiveScope
import com.xanyme.app.ui.components.rememberPhoneAdaptive
import com.xanyme.app.ui.components.rememberPhoneNavClearance
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.AccentStore
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.SurfaceFill
import com.xanyme.app.ui.theme.SurfaceFillRaised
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
    // Any-phone adaptive (owner design add): the phone gutter
    // follows the shared PhoneAdaptive tiers (20 normal /
    // 16 compact / 14 very compact) instead of one fixed pad,
    // so a small or large-font phone gets the same easy page
    // at its own size. TV keeps its 64dp overscan gutter.
    val phoneAdaptive = rememberPhoneAdaptive()
    val sidePad = if (isTv) 64.dp else phoneAdaptive.gutter
    val scope = rememberCoroutineScope()

    if (entry == null) {
        Column(
            modifier = Modifier.fillMaxSize().background(BackgroundDark).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                "This page expired. Go back and open the show again.",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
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
    // "Open in Anime Details" (owner 2026-12-18): the button
    // is ALWAYS shown. A known AniList id opens directly;
    // otherwise the tap resolves by AniList title search (the
    // same road Add to Library uses) and stores the pairing,
    // so the next tap is direct. No match says so plainly
    // under the buttons instead of the button vanishing.
    var openingDetails by remember { mutableStateOf(false) }
    var openDetailsNote by remember { mutableStateOf<String?>(null) }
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
        // Parallel, not serial (owner long-loading proof):
        // episodes, full details and the paired-AniList lookup
        // used to queue behind each other, so a slow details
        // fetch (Miruro mirror walk) left the episode list
        // spinning long after the source could answer. Each
        // road now runs on its own; episodes use the handed-in
        // show (same URL) and never wait for details/AniList.
        epsLoading = true
        epsError = null
        detailsNote = null
        launch {
            try {
                val detailed = ExtensionBridge.details(
                    source, anime, manual = true
                )
                // Keep the handed-in title/poster if the
                // detailed answer lost them.
                fullAnime = detailed.apply {
                    if (title.isBlank()) title = anime.title
                    if (thumbnail_url.isNullOrBlank()) {
                        thumbnail_url = anime.thumbnail_url
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Diagnostics.record(
                    db, source.name, source.id.toString(),
                    "Full details", t
                )
                // Short, muted, no red banner and no mirror
                // URL (owner: ugly red error text). The page
                // still shows everything it was handed.
                detailsNote =
                    "Details didn't load — showing what we have."
            }
        }
        launch {
            // Library link + paired AniList entry: enrichment
            // only, never in the episodes' way.
            val ref = db.sourceShow().refByShow(source.id, anime.url)
            val candidateIds = listOfNotNull(
                ref?.mediaId,
                syntheticMediaId(source.id, anime.url)
                    .takeIf { it != ref?.mediaId }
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
            pairedMedia = if (ref != null && ref.mediaId > 0) {
                AniListApi.mediaById(ref.mediaId)
            } else {
                null
            }
        }
        launch {
            try {
                episodes = ExtensionBridge.episodes(
                    source, anime, manual = true
                )
                    // Exact-duplicate rows show once; distinct
                    // parts/languages keep their own rows.
                    .distinctBy { it.url.trimEnd('/').lowercase() }
                    // Season first, then number: sorting by
                    // number alone interleaved S1E1, S2E1,
                    // S1E2, S2E2 — the owner's "duplicate
                    // Bleach E1" rows. Unstated season = 1.
                    .sortedWith(
                        compareBy<SEpisode> {
                            episodeSeasonOf(it) ?: 1
                        }.thenBy { it.episode_number }
                    )
                epsLoading = false
                if (episodes.isNotEmpty()) {
                    com.xanyme.app.data.SourceHealth
                        .markProvenWorking(
                            source.id, source.name, db,
                            "opened on this device"
                        )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Diagnostics.record(
                    db, source.name, source.id.toString(),
                    "Episodes", t
                )
                epsLoading = false
                epsError = t.userReason()
            }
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

    fun openInAnimeDetails() {
        if (openingDetails) return
        val known = resolvedId
        if (known != null && known > 0) {
            onOpenDetails(known)
            return
        }
        openingDetails = true
        openDetailsNote = null
        scope.launch {
            try {
                val ref = db.sourceShow().refByShow(source.id, anime.url)
                if (ref != null && ref.mediaId > 0) {
                    resolvedId = ref.mediaId
                    onOpenDetails(ref.mediaId)
                    return@launch
                }
                val (results, _) = AniListApi.search(fullAnime.title, 1, 10)
                // Exact match only (1.22.34): a first-hit
                // guess stored as the pairing is the
                // wrong-anime defect. No exact title =
                // plain note below, nothing stored.
                val best = results.firstOrNull {
                    it.title?.english.equals(fullAnime.title, ignoreCase = true) ||
                        it.title?.romaji.equals(fullAnime.title, ignoreCase = true)
                }
                if (best != null) {
                    // Store the pairing (not a library add):
                    // filler labels, banner art and the next
                    // tap all key on this same record.
                    db.sourceShow().upsert(
                        SourceShowRef(best.id, source.id, anime.url, anime.title)
                    )
                    pairedMedia = best
                    resolvedId = best.id
                    com.xanyme.app.data.DetailsPartialSeedCache
                        .put(best)
                    onOpenDetails(best.id)
                } else {
                    openDetailsNote =
                        "Couldn't find this anime on AniList — it stays on this source page."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                openDetailsNote =
                    "Couldn't open Anime Details: ${t.userReason()}"
            } finally {
                openingDetails = false
            }
        }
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
                        // Re-add preserves progress
                        // (1.22.34): the old upsert reset
                        // watched/score/status to zero.
                        val existing = db.library().get(id)
                        LibraryStore(db).upsert(
                            LibraryEntry(
                                mediaId = id,
                                title = fullAnime.title,
                                coverUrl = fullAnime.thumbnail_url,
                                status = existing?.status
                                    ?: "PLANNING",
                                watchedEpisode =
                                    existing?.watchedEpisode ?: 0,
                                totalEpisodes = episodes.size,
                                score = existing?.score,
                                lastWatched =
                                    existing?.lastWatched ?: 0L
                            )
                        )
                        watchedEp =
                            existing?.watchedEpisode ?: 0
                    } else {
                        val (results, _) = AniListApi.search(anime.title, 1, 10)
                        // Exact only (1.22.34, see above):
                        // no exact title falls to the
                        // synthetic source-only entry,
                        // never a guessed AniList show.
                        val best = results.firstOrNull {
                            it.title?.english.equals(anime.title, ignoreCase = true) ||
                                it.title?.romaji.equals(anime.title, ignoreCase = true)
                        }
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
                // 1.22.36 owner: Library explicit Add only.
                // Marking/watching never creates a Library row.
                if (entry != null) LibraryStore(db).upsert(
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
    val sourceIdStr = source.id.toString()
    val sourceDownloadsByEp = remember(downloadItems, sourceIdStr) {
        downloadItems.filter { it.sourceId == sourceIdStr }
            .associateBy { it.episodeNumber }
    }
    val sourceCoverUrl = remember(fullAnime.thumbnail_url, anime.thumbnail_url, pairedMedia?.id) {
        fullAnime.thumbnail_url?.takeIf { it.isNotBlank() }
            ?: anime.thumbnail_url?.takeIf { it.isNotBlank() }
            ?: pairedMedia?.coverUrl()
    }
    // Font-scale cap for small/large-font phones (shared
    // PhoneAdaptiveScope; pass-through on TV). This route is
    // not wrapped in MainActivity, so the screen wraps itself.
    PhoneAdaptiveScope(isTv) {
    LazyColumn(
        state = listState,
        // Opaque page from frame one (ghosting fix): no
        // previous page prints through while art/episodes
        // load. TV top pad clears overscan so the poster
        // top is never cut (owner 2026-12-18).
        modifier = Modifier.fillMaxSize()
            .background(BackgroundDark),
        contentPadding = androidx.compose.foundation.layout
            .PaddingValues(top = if (isTv) 28.dp else 0.dp)
    ) {
        // Header (premium v2, owner approved): compact banner
        // + source badge, whole poster overlapping it, full
        // title/chips beside — ONE item, no focusable inside,
        // so Play stays the first D-pad stop on the first
        // screen (the 2026-12-02 focus-escape lesson: never a
        // 360dp focus-free wall above the actions again).
        item(key = "sd-header") {
            SourceDetailsHeader(
                title = fullAnime.title,
                sourceName = source.name,
                genre = cleanSourceGenres(
                    fullAnime.genre
                ) ?: cleanSourceGenres(
                    pairedMedia?.genres?.joinToString(", ")
                ),
                description = fullAnime.description
                    ?.takeIf { it.isNotBlank() }
                    ?: pairedMedia?.description,
                detailsNote = detailsNote,
                // Poster: catalog art first (owner
                // 1.22.39: detailed answer carried the
                // site logo), logo-like URLs rejected at
                // every step, paired AniList cover next.
                posterUrl = firstRealArt(
                    anime.thumbnail_url,
                    fullAnime.thumbnail_url,
                    pairedMedia?.coverUrl(),
                    anime.background_url,
                    fullAnime.background_url
                ),
                status = if (fullAnime.status != SAnime.UNKNOWN) {
                    fullAnime.status
                } else {
                    pairedStatusConstant(pairedMedia?.status)
                },
                // True count: rows loaded can be a first
                // chunk (10 shown vs 381 real) — the
                // highest episode number in the list is
                // evidence too; never below the row count.
                episodeCount = maxOf(
                    episodes.size,
                    episodes.maxOfOrNull {
                        kotlin.math.ceil(
                            it.episode_number.toDouble()
                        ).toInt()
                    } ?: 0
                ).takeIf { it > 0 }
                    ?: pairedMedia?.episodes ?: 0,
                // Rating/year are shown only when a real value
                // exists: the confidently paired AniList entry
                // (same association the filler labels use), else
                // a labelled value in the source's own meta
                // dump. Never guessed from the synopsis text.
                rating = pairedMedia?.scoreText()
                    ?: sourceMetaRating(fullAnime.description, fullAnime.genre),
                year = pairedMedia?.let { it.startDate?.year ?: it.seasonYear }
                    ?: sourceMetaYear(fullAnime.description, fullAnime.genre),
                // The full story sits AFTER Play/Add (its own
                // item below) so the buttons stay on the first
                // screen however long the synopsis is.
                synopsisInHeader = false,
                // Premium v2 banner: the source's own backdrop
                // first, then the paired AniList banner; the
                // header falls back to the poster art itself.
                bannerUrl = firstRealArt(
                    fullAnime.background_url,
                    anime.background_url,
                    pairedMedia?.bannerImage
                ),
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
        item(key = "sd-actions") {
            val playButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                if (playTarget != null) {
                    Button(
                        onClick = { play(playTarget) },
                        // Owner design add: normal rounded
                        // VIOLET Play on the AMOLED page, white
                        // ink, white focus ring (a violet ring
                        // on a violet fill would be invisible
                        // on TV). Fixed pair, so no accent pick
                        // can wash the label out (1.22.2 photo).
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentStore.current.color,
                            contentColor = AccentStore.onColor
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = buttonModifier
                            .height(if (isTv) 60.dp else 54.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.05f, ringColor = AccentStore.onColor)
                            .focusGate(playGate)
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (watchedEp > 0) {
                                "Continue Episode ${episodeLabel(playTarget.episode_number)}"
                            } else {
                                "Play Episode ${episodeLabel(playTarget.episode_number)}"
                            },
                            fontSize = if (isTv) 18.sp else 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            val libraryButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                // Frosted Add: translucent raised fill +
                // live accent edge and TV focus ring.
                OutlinedButton(
                    onClick = { toggleLibrary() },
                    enabled = !adding,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = SurfaceFillRaised,
                        contentColor = TextPrimary
                    ),
                    border = BorderStroke(1.dp, AccentStore.current.color.copy(alpha = 0.55f)),
                    modifier = buttonModifier
                        .height(if (isTv) 56.dp else 52.dp)
                        .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.05f, ringColor = AccentStore.current.color)
                ) {
                    Icon(
                        if (inLibrary) Icons.Filled.Check else Icons.Filled.Add,
                        contentDescription = null,
                        tint = AccentStore.current.color,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(if (inLibrary) "In Library" else "Add to Library", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }
            // Always shown (owner 2026-12-18): a known AniList
            // id opens directly, an unknown one resolves by
            // title search on tap (openInAnimeDetails) — the
            // button never vanishes just because no pairing
            // exists yet.
            val fullDetailsButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                    OutlinedButton(
                        onClick = { openInAnimeDetails() },
                        enabled = !openingDetails,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = SurfaceFillRaised,
                            contentColor = TextPrimary
                        ),
                        border = BorderStroke(1.dp, AccentStore.current.color.copy(alpha = 0.55f)),
                        modifier = buttonModifier
                            .height(if (isTv) 56.dp else 52.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.05f, ringColor = AccentStore.current.color)
                    ) {
                        // Premium v2 (owner): the existing
                        // full-details road, renamed plainly —
                        // same onOpenDetails(fullId) wiring.
                        Text(
                            if (openingDetails) "Opening…" else "Open in Anime Details",
                            fontSize = if (isTv) 16.sp else 15.sp,
                            fontWeight = FontWeight.SemiBold,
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
                    // No Back button (premium v2, owner):
                    // system Back / BackHandler above is the
                    // way back, on TV and phone alike.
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
                    // Add, then Open in Anime Details on its
                    // own full-width line so its long plain
                    // label is never squeezed or cut on a
                    // narrow phone. No Back button here
                    // either — system Back still works.
                    libraryButton(Modifier.fillMaxWidth())
                    fullDetailsButton(Modifier.fillMaxWidth())
                }
            }
        }
        openDetailsNote?.let { note ->
            item {
                Text(
                    note,
                    color = TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(
                        start = sidePad, end = sidePad, top = 10.dp
                    )
                )
            }
        }
        // Full story (owner design add): the complete
        // synopsis, never clamped or cut — the page itself
        // scrolls, on phone by touch and on TV as focus
        // travels Play/Add -> episodes. Placed after the
        // buttons so Play/Add are always on the first screen.
        item(key = "sd-synopsis") {
            SourceSynopsisBlock(
                description = fullAnime.description
                    ?.takeIf { it.isNotBlank() }
                    ?: pairedMedia?.description,
                detailsNote = detailsNote,
                isTv = isTv,
                sidePad = sidePad
            )
        }
        // Episodes
        when {
            epsLoading -> {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            com.xanyme.app.ui.theme.MotionProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Text(
                                "Loading episodes…",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 12.dp)
                            )
                        }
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
                item(key = "sd-episodes-head") {
                    Text(
                        "Episodes  •  ${episodes.size}",
                        color = TextPrimary,
                        fontSize = if (isTv) 21.sp else 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = sidePad, end = sidePad, top = 20.dp, bottom = 4.dp)
                    )
                }
                // Range rail, top (1.8.0): the same
                // EpisodeRangeRail the AniList Details page
                // uses (internal, same package), shown only
                // when the show actually spans ranges.
                if (epChunks.size > 1) {
                    item(key = "sd-range-top") {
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
                var lastSeasonLabel: String? = null
                for (ep in activeChunk) {
                    val seasonLabel = episodeSeasonLabel(ep.name)
                    if (seasonLabel != null &&
                        seasonLabel != lastSeasonLabel
                    ) {
                        lastSeasonLabel = seasonLabel
                        item(key = "season-$seasonLabel-${ep.url}") {
                            Text(
                                seasonLabel,
                                color = TextPrimary,
                                fontSize = if (isTv) 16.sp else 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(
                                    start = sidePad, end = sidePad,
                                    top = 16.dp, bottom = 4.dp
                                )
                            )
                        }
                    }
                    item(
                        key = "ep-${ep.episode_number}-${ep.url}",
                        contentType = "source-episode"
                    ) {
                    val epNumInt = ep.episode_number.toInt()
                    SourceEpisodeRow(
                        ep = ep,
                        isTv = isTv,
                        coverUrl = sourceCoverUrl,
                        sidePad = sidePad,
                        watchedEp = watchedEp,
                        isNext = epNumInt == watchedEp + 1,
                        isFiller = ep.episode_number % 1f == 0f &&
                            epNumInt in fillerEpisodes,
                        onPlay = { play(ep) },
                        onActions = { epActionFor = ep },
                        // The visible toggle and the dialog's
                        // mark action call the SAME markEpisode —
                        // one store path, two doors (1.6.0).
                        onToggleWatched = {
                            markEpisode(epNumInt, watched = !(epNumInt <= watchedEp))
                        },
                        downloadItem = sourceDownloadsByEp[epNumInt],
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
                                    listState.motionScrollToItem(3)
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
        item {
            // Last row rests clear of the floating nav on any
            // phone (shared clearance); TV keeps 48dp.
            val navClearance = if (isTv) 48.dp else rememberPhoneNavClearance()
            Spacer(modifier = Modifier.height(maxOf(48.dp, navClearance)))
        }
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
                com.xanyme.app.ui.theme.MotionDialogWindow()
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .then(if (isTv) Modifier.tvInitialFocus() else Modifier)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = AccentStore.onColor)
                    ) {
                        Text("Play episode $n", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            val wasWatched = n <= watchedEp
                            epActionFor = null
                            markEpisode(n, watched = !wasWatched)
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            if (n <= watchedEp) "Mark as unwatched" else "Mark as watched",
                            fontSize = 16.sp
                        )
                    }
                    androidx.compose.material3.TextButton(shape = RoundedCornerShape(12.dp), 
                        onClick = { epActionFor = null },
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp))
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
}

/**
 * The SourceDetails header — premium v2 (owner approved),
 * distinct from the AniList DetailsScreen: a compact full-bleed
 * banner across the top carrying a frosted source badge
 * ("From <source>"), the poster overlapping its lower edge
 * WHOLE (Fit, never cut), then the full wrapping title, meta
 * chips and genre beside it. The banner stays compact
 * (148dp TV / adaptive phone) and holds NO focusable, so Play
 * remains the page's first D-pad stop near the top — the
 * 2026-12-02 focus-escape lesson (no 360dp focus-free wall)
 * still holds. Fed with the data this page actually has (the
 * source's own SAnime, paired AniList art only as fallback).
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
    author: String? = null,
    rating: String? = null,
    year: Int? = null,
    // The screen renders the full story after Play/Add via
    // [SourceSynopsisBlock]; direct callers (tests) keep the
    // synopsis inside the header by default.
    synopsisInHeader: Boolean = true,
    // Premium v2 banner art (source backdrop / paired AniList
    // banner); null falls back to the poster art, then to a
    // violet gradient — the badge shows either way.
    bannerUrl: String? = null
) {
    val ad = rememberPhoneAdaptive()
    val bannerH = if (isTv) 216.dp else ad.dp(150f)
    val overlap = if (isTv) 84.dp else ad.dp(54f)
    Box(modifier = Modifier.fillMaxWidth()) {
        // Banner top: artwork cropped to the band (the POSTER
        // below is the whole, uncropped art), a bottom scrim
        // melting into the page, and the source badge. No
        // click, no focus — Play stays the first D-pad stop.
        val liveAccent = AccentStore.current.color
        val headerContext = androidx.compose.ui.platform.LocalContext.current
        val bannerBgBrush = remember(liveAccent) {
            Brush.linearGradient(
                listOf(
                    liveAccent.copy(alpha = 0.45f),
                    SurfaceVariantDark
                )
            )
        }
        val bannerScrimBrush = remember(isTv) {
            Brush.verticalGradient(
                listOf(
                    Color.Black.copy(
                        alpha = if (isTv) 0.22f else 0.38f
                    ),
                    Color.Black.copy(
                        alpha = if (isTv) 0.08f else 0.18f
                    ),
                    BackgroundDark
                )
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(bannerH)
                .background(bannerBgBrush)
        ) {
            val bannerArt = remember(bannerUrl, posterUrl) {
                com.xanyme.app.data.upgradeAniListCoverUrl(bannerUrl ?: posterUrl)
            }
            var bannerFailed by remember(bannerArt) { mutableStateOf(false) }
            if (!bannerArt.isNullOrBlank() && !bannerFailed) {
                // TV banner is real art at real size, not
                // a tiny stretched decode (owner: black /
                // cut poster background, 2026-12-18).
                val reqW = if (isTv) 960 else 240
                val reqH = if (isTv) 288 else 72
                val bannerReq = remember(bannerArt, reqW, reqH) {
                    coil.request.ImageRequest.Builder(headerContext)
                        .data(bannerArt)
                        .size(reqW, reqH)
                        .precision(coil.size.Precision.EXACT)
                        .memoryCacheKey("$bannerArt@${reqW}x$reqH")
                        .crossfade(false).build()
                }
                AsyncImage(
                    model = bannerReq,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onError = { bannerFailed = true },
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bannerScrimBrush)
            )
            // Source badge: frosted dark pill, live accent edge,
            // white ink — readable on any artwork, inside the
            // TV overscan / phone gutter. This page's identity:
            // the show came from THIS source.
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(
                        start = sidePad, end = sidePad,
                        top = if (isTv) 30.dp else 20.dp
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .border(
                        1.dp,
                        liveAccent.copy(alpha = 0.75f),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 13.dp, vertical = 6.dp)
            ) {
                Text(
                    "From $sourceName",
                    color = Color.White,
                    fontSize = if (isTv) 14.sp else 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    Row(
        modifier = Modifier.padding(
            start = sidePad, end = sidePad,
            top = bannerH - overlap
        ),
        verticalAlignment = Alignment.Top
    ) {
        // Poster LEFT, whole (Fit, never cropped), clean 2:3
        // frame with a quiet live accent edge on the AMOLED page.
        // Phone size follows the adaptive tier so a small
        // phone never gets an oversized poster crushing the
        // title column. Sized + EXACT + size-keyed like every
        // other poster slot.
        // TV poster full size like Anime Details
        // (190x285), Fit, never cut (owner 2026-12-18).
        val posterW = if (isTv) 190.dp else ad.dp(116f)
        val posterH = if (isTv) 285.dp else ad.dp(174f)
        Box(
            modifier = Modifier
                .width(posterW)
                .height(posterH)
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceVariantDark)
                .border(
                    1.dp,
                    liveAccent.copy(alpha = 0.35f),
                    RoundedCornerShape(16.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            val realPoster = remember(posterUrl) {
                com.xanyme.app.data.upgradeAniListCoverUrl(posterUrl)
            }
            var posterFailed by remember(realPoster) { mutableStateOf(false) }
            if (!realPoster.isNullOrBlank() && !posterFailed) {
                val reqW = if (isTv) 475 else 290
                val reqH = if (isTv) 713 else 435
                val posterReq = remember(realPoster, reqW, reqH) {
                    coil.request.ImageRequest.Builder(headerContext)
                        .data(realPoster)
                        .size(reqW, reqH)
                        .precision(coil.size.Precision.EXACT)
                        .memoryCacheKey("$realPoster@${reqW}x$reqH")
                        .crossfade(false).build()
                }
                AsyncImage(
                    model = posterReq,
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
        Spacer(modifier = Modifier.width(if (isTv) 20.dp else 14.dp))
        Column(
            modifier = Modifier.weight(1f)
                .padding(top = overlap + 14.dp)
        ) {
            // Title FULL: wraps to as many lines as it needs,
            // never cut, never ellipsised (owner design add).
            Text(
                title,
                color = TextPrimary,
                fontSize = if (isTv) 36.sp else ad.sp(24f),
                fontWeight = FontWeight.Bold,
                lineHeight = if (isTv) 41.sp else ad.sp(29f)
            )
            // One clean meta row: rating / status / year /
            // episodes (then author). Known facts only — an
            // unknown value simply isn't shown, no "UNKNOWN",
            // no "?", no empty labels. Frosted chips: raised
            // translucent fill, hairline edge; the rating
            // chip carries the live accent star.
            val chips = remember(rating, status, year, episodeCount, author) {
                listOfNotNull(
                    rating?.takeIf { it.isNotBlank() }?.let { "★ $it" },
                    sourceStatusLabel(status),
                    year?.takeIf { it > 0 }?.toString(),
                    episodeCount.takeIf { it > 0 }
                        ?.let { if (it == 1) "1 episode" else "$it episodes" },
                    author?.let { cleanSourceMeta(it) }
                        ?.takeIf { it.isNotBlank() }
                )
            }
            if (chips.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (chip in chips) {
                        val isRating = chip.startsWith("★")
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(SurfaceFillRaised)
                                .border(
                                    1.dp,
                                    if (isRating) {
                                        liveAccent.copy(alpha = 0.55f)
                                    } else {
                                        TextPrimary.copy(alpha = 0.14f)
                                    },
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(
                                chip,
                                color = if (isRating) liveAccent else TextPrimary,
                                fontSize = if (isTv) 13.sp else 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
            val cleanGenre = remember(genre) {
                genre?.let { cleanSourceMeta(it) }?.takeIf { it.isNotBlank() }
            }
            cleanGenre?.let { g ->
                // Genres wrap in full too — a long list is
                // information, not clutter to cut.
                Text(
                    g,
                    color = TextSecondary,
                    fontSize = if (isTv) 14.sp else 13.sp,
                    lineHeight = if (isTv) 20.sp else 18.sp,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
            if (synopsisInHeader) {
                val cleanHeaderDesc = remember(description) {
                    description?.let { cleanSourceMeta(cleanSynopsisText(it)) }
                        ?.takeIf { it.isNotBlank() }
                }
                cleanHeaderDesc?.let { clean ->
                    Text(
                        text = clean,
                        color = TextSecondary,
                        fontSize = if (isTv) 15.sp else 14.sp,
                        lineHeight = if (isTv) 22.sp else 20.sp,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                detailsNote?.let { note ->
                    Text(
                        note,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
    }
    }
}

/**
 * The full story under Play/Add (owner design add): the
 * complete synopsis at a readable size, never clamped — the
 * page scrolls. No synopsis from the source (and none from a
 * paired entry) means no block at all, never an empty label.
 */
@Composable
internal fun SourceSynopsisBlock(
    description: String?,
    detailsNote: String?,
    isTv: Boolean,
    sidePad: Dp
) {
    val clean = remember(description) {
        description
            ?.let { cleanSourceMeta(cleanSynopsisText(it)) }
            ?.takeIf { it.isNotBlank() }
    }
    if (clean == null && detailsNote == null) return
    // Plain text on the page (owner 2026-12-18: synopsis
    // was a huge box) — same left line as the buttons,
    // readable measure on TV, no card, no border. Not
    // focusable: D-pad travel goes buttons -> episodes.
    Column(
        modifier = Modifier
            .padding(start = sidePad, end = sidePad, top = 22.dp)
            .fillMaxWidth(if (isTv) 0.82f else 1f)
    ) {
        if (clean != null) {
            Text(
                "About",
                color = TextPrimary,
                fontSize = if (isTv) 19.sp else 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = clean,
                color = TextSecondary,
                fontSize = if (isTv) 15.5.sp else 15.sp,
                lineHeight = if (isTv) 23.sp else 22.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        detailsNote?.let { note ->
            Text(
                note,
                color = TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

/** AniList status words -> the SAnime constant the chip
 *  label reads; UNKNOWN (hidden chip) for anything else. */
internal fun pairedStatusConstant(status: String?): Int = when (status) {
    "RELEASING" -> SAnime.ONGOING
    "FINISHED" -> SAnime.COMPLETED
    "CANCELLED" -> SAnime.CANCELLED
    "HIATUS" -> SAnime.ON_HIATUS
    "NOT_YET_RELEASED" -> SAnime.UPCOMING
    else -> SAnime.UNKNOWN
}

/**
 * A labelled value from a source's own metadata dump
 * ("Rating: 8.5 | Released: 2023"), or null. Only
 * label-shaped segments count — a year or number that merely
 * appears inside synopsis prose is never promoted to a fact.
 */
private fun sourceMetaValue(
    labels: List<String>,
    vararg raws: String?
): String? {
    for (raw in raws) {
        if (raw.isNullOrBlank()) continue
        for (segment in raw.split('|', '•', '\n')) {
            val seg = segment.trim()
            val colon = seg.indexOf(':')
            if (colon <= 0) continue
            val label = seg.substring(0, colon).trim().lowercase()
            if (label in labels) {
                val value = seg.substring(colon + 1).trim()
                if (value.isNotBlank() &&
                    value.lowercase() !in setOf("?", "unknown", "n/a", "-")
                ) {
                    return value
                }
            }
        }
    }
    return null
}

/** "8.5" from a labelled Rating/Score segment, else null. */
internal fun sourceMetaRating(vararg raws: String?): String? {
    val value = sourceMetaValue(
        listOf("rating", "score", "mal score", "anilist score"), *raws
    ) ?: return null
    val number = Regex("""\d+(?:\.\d+)?""").find(value)?.value ?: return null
    val parsed = number.toFloatOrNull() ?: return null
    // A 0-100 score reads as 8.5-style, matching AniList.
    val scaled = if (parsed > 10f) parsed / 10f else parsed
    return if (scaled in 0.1f..10f) "%.1f".format(scaled) else null
}

/** A 4-digit year from a labelled Released/Year segment. */
internal fun sourceMetaYear(vararg raws: String?): Int? {
    val value = sourceMetaValue(
        listOf("released", "release", "year", "aired", "premiered"), *raws
    ) ?: return null
    return Regex("""\b(19|20)\d{2}\b""").find(value)?.value?.toIntOrNull()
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
        val rowAdaptive = rememberPhoneAdaptive()
        Box(
            modifier = Modifier
                .width(if (isTv) 132.dp else rowAdaptive.dp(76f))
                .height(if (isTv) 74.dp else rowAdaptive.dp(43f))
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceVariantDark),
            contentAlignment = Alignment.Center
        ) {
            val preview = ep.preview_url
            var previewFailed by remember(preview) { mutableStateOf(false) }
            if (!preview.isNullOrBlank() && !previewFailed) {
                val previewContext = androidx.compose.ui.platform.LocalContext.current
                val previewRequest = remember(preview) {
                    coil.request.ImageRequest.Builder(previewContext)
                        .data(preview).size(300, 168)
                        .precision(coil.size.Precision.EXACT)
                        .memoryCacheKey("$preview@300x168")
                        .crossfade(false).build()
                }
                AsyncImage(
                    // Sized request, as on the Details rows: 2x
                    // the slot is plenty, and a bare URL here
                    // would decode full-size stills per row
                    // during D-pad scroll.
                    model = previewRequest,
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
                fontSize = if (isTv) 17.sp else 14.sp,
                lineHeight = if (isTv) 22.sp else 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val rawSummary = ep.summary
            val cleanEpSummary = remember(rawSummary) {
                rawSummary?.let { cleanSourceMeta(cleanSynopsisText(it)) }
                    ?.takeIf { it.isNotBlank() }
            }
            if (cleanEpSummary != null) {
                EpisodeSynopsis(cleanEpSummary, isTv)
            }
        }
        if (isNext) {
            Text("Next", color = AccentStore.current.color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceVariantDark)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text("Filler", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (epNum in 1..watchedEp) {
            Text("✓", color = AccentStore.current.color, fontSize = 16.sp, modifier = Modifier.padding(start = 8.dp))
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
                .padding(horizontal = sidePad, vertical = 4.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceFill)
                .tvRowFocus(isTv, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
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
                .background(SurfaceFill)
                .padding(horizontal = 8.dp, vertical = 4.dp),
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
                .padding(start = 6.dp)
                .size(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    if (isWatched) AccentStore.current.color
                    else SurfaceFillRaised
                )
        ) {
            Icon(
                if (isWatched) Icons.Filled.Check else Icons.Filled.Visibility,
                contentDescription = if (isWatched) "Mark unwatched" else "Mark watched",
                tint = if (isWatched) AccentStore.onColor else TextPrimary,
                modifier = Modifier.size(18.dp)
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
            .size(46.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (isWatched) AccentStore.current.color
                else SurfaceFillRaised
            )
            .tvFocus(
                isTv,
                RoundedCornerShape(20.dp),
                ringColor = if (isWatched) AccentStore.onColor else AccentStore.current.color
            )
    ) {
        Icon(
            if (isWatched) Icons.Filled.Check else Icons.Filled.Visibility,
            contentDescription = if (isWatched) "Mark unwatched" else "Mark watched",
            tint = if (isWatched) AccentStore.onColor else TextPrimary,
            modifier = Modifier.size(20.dp)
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


/**
 * Real-art guard (owner 1.22.39 Source Details): a
 * detailed answer can carry the SITE LOGO as its
 * thumbnail/background. Logo/icon/placeholder-shaped
 * URLs are rejected; the first real art wins.
 */
internal fun firstRealArt(vararg urls: String?): String? {
    val logoMarks = listOf(
        "logo", "favicon", "/icon", "icon.", "placeholder",
        "no-image", "noimage", "default-cover",
        "default_cover", "blank.", "avatar"
    )
    return urls.firstOrNull { url ->
        val u = url?.trim().orEmpty()
        u.isNotBlank() && logoMarks.none {
            u.lowercase().contains(it)
        }
    }?.trim()
}

/**
 * Clean limited genres (owner: genre dump on Source
 * Details): split, drop metadata-dump segments
 * (label: value, episode/status/rating words, long
 * sentences), dedupe, cap at five plain genre names.
 */
internal fun cleanSourceGenres(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isBlank()) return null
    val dumpWords = listOf(
        "episode", "status", "rating", "score", "aired",
        "duration", "studio", "season", "released",
        "type", "year", "unknown", "views", "quality"
    )
    val genres = text
        .split(',', ';', '|', '•', '\n')
        .map { it.trim().trim('.', ' ') }
        .filter { seg ->
            seg.isNotBlank() && seg.length <= 24 &&
                !seg.contains(':') &&
                seg.none { it.isDigit() } &&
                dumpWords.none { w ->
                    seg.lowercase().contains(w)
                }
        }
        .distinctBy { it.lowercase() }
        .take(5)
    return genres.joinToString(", ")
        .takeIf { it.isNotBlank() }
}

/**
 * Explicit season marker in a source episode name
 * ("Season 2 Episode 3", "S02E03") as a plain header
 * label, else null — seasons are never invented for
 * names that don't state one.
 */
internal fun episodeSeasonLabel(name: String): String? {
    val m = Regex(
        "(?i)\\b(?:season\\s*(\\d+)|s(\\d{1,2})\\s*e\\d+)\\b"
    ).find(name) ?: return null
    val n = (m.groupValues[1].ifBlank { m.groupValues[2] })
        .toIntOrNull() ?: return null
    return if (n > 0) "Season $n" else null
}
