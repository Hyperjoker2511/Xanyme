package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.material3.TextButton
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.xanyme.app.data.AniListApi
import com.xanyme.app.data.AnimeSourcePick
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.FillerGuide
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.LibraryStore
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.Media
import com.xanyme.app.data.PlaybackRequest
import com.xanyme.app.data.PlaybackStore
import com.xanyme.app.data.SourceHealth
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.data.plainUserReason
import com.xanyme.app.data.userReason
import com.xanyme.app.ui.components.ErrorView
import com.xanyme.app.ui.components.PosterActionsDialog
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.SurfaceDark
import com.xanyme.app.ui.theme.SurfaceVariantDark
import com.xanyme.app.ui.theme.TextSecondary
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import kotlinx.coroutines.launch

/** Per-source match state for the "Watch from" picker (plan Step 1). */
sealed interface SourceMatch {
    val source: AnimeCatalogueSource

    data class Checking(override val source: AnimeCatalogueSource) : SourceMatch
    data class Has(
        override val source: AnimeCatalogueSource,
        val anime: SAnime,
        val episodes: List<SEpisode>,
        // True when a stored pairing produced this match (1.1.9):
        // the card says so, and offers re-pair / unpair.
        val paired: Boolean = false,
        // True when the source FAILED its install self-test but
        // matched this title live anyway (1.2.0, hygiene item 8):
        // the check is advisory — it can fail on a transient
        // network/CDN hiccup — so the source stays selectable with
        // its warning on the row instead of being locked out of
        // manual picking entirely (the 1.1.9 behaviour the owner
        // hit on 123Anime).
        val checkFailed: Boolean = false
    ) : SourceMatch

    data class NoMatch(override val source: AnimeCatalogueSource) : SourceMatch
    data class Errored(override val source: AnimeCatalogueSource, val reason: String) : SourceMatch
    data class HealthFailed(override val source: AnimeCatalogueSource, val reason: String) : SourceMatch
}

/**
 * Auto's pick among the sources that HAVE a title (1.2.0,
 * hygiene item 8): the index of the first whose self-test did
 * NOT fail; when every candidate failed its check, the first
 * candidate (Auto still needs a route, and a failed check is
 * advisory). -1 when there are no candidates. Pure, so the
 * contract tests drive it directly. [failedFlags] is parallel to
 * the candidate list.
 */
internal fun autoPickIndex(failedFlags: List<Boolean>): Int {
    if (failedFlags.isEmpty()) return -1
    val passed = failedFlags.indexOfFirst { !it }
    return if (passed >= 0) passed else 0
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DetailsScreen(
    isTv: Boolean,
    mediaId: Int,
    db: AppDatabase,
    onPlay: (Int) -> Unit,
    onPlaySession: (String, Int) -> Unit,
    onOpenDetails: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenSources: () -> Unit = {}
) {
    var media by remember { mutableStateOf<Media?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var retryTick by remember { mutableStateOf(0) }
    var inLibrary by remember { mutableStateOf(false) }
    var watchedEp by remember { mutableStateOf(0) }
    var expanded by remember { mutableStateOf(false) }
    // Saved per-episode positions, for the "Left at mm:ss" rows.
    var epProgress by remember { mutableStateOf<Map<Int, com.xanyme.app.data.WatchProgress>>(emptyMap()) }
    // Long-press on the poster opens the actions dialog.
    var posterActionsOpen by remember { mutableStateOf(false) }
    // Episode-row actions (1.2.0, R2): the episode number whose
    // actions dialog is open (Menu key / long-press on the row).
    var epActionFor by remember { mutableStateOf<Int?>(null) }
    // Per-source match state for the "Watch from" picker.
    var matches by remember { mutableStateOf<List<SourceMatch>>(emptyList()) }
    // The user's Watch-from choice for this title, exactly as stored:
    // null = he has not picked anything yet; "auto" = the Auto choice;
    // otherwise the picked source's id. Nothing is ever defaulted into
    // this — a value appears only from his saved pick or his tap.
    var pickChoice by remember { mutableStateOf<String?>(null) }
    // Bumped to send focus to the Watch-from picker (Play pressed with
    // a choice still to make).
    var focusPickerTick by remember { mutableStateOf(0) }
    // Manual pairing (1.1.9): the source whose "Find it on X" flow
    // is open, and a tick that re-runs matching after a pairing
    // changes (pair / re-pair / unpair).
    var pairingSource by remember { mutableStateOf<AnimeCatalogueSource?>(null) }
    var pairTick by remember { mutableStateOf(0) }
    // Details tabs: Overview (synopsis + genres) / Episodes
    // (episodes ONLY) / Sources (the Watch-from picker) / Related
    // (AniList relations; the tab exists only when relations data
    // came back — never a fake tab). Sources got its own tab in
    // 1.1.7 on the owner's word: tapping Episodes used to land on
    // the installed-sources list, which belongs in its own place.
    // Episodes is the DEFAULT tab (1.2.0, hygiene item 5): the
    // page opens on the episodes — the primary surface — with the
    // Play button directly under the header and the source strip
    // one stop below the tab bar. Pre-1.2.0 the page opened on
    // Overview, with genres + synopsis pushing even the actions
    // down the screen (owner: "UI is not good showing ep and all
    // that bottom screen").
    var tab by remember { mutableStateOf(1) }
    // Episode range chunk state (1.1.7): which 50-episode block the
    // Episodes tab shows (-1 = the block holding the next unwatched
    // episode), and the jump-to-episode field's text.
    var epRangeIdx by remember { mutableStateOf(-1) }
    var jumpText by remember { mutableStateOf("") }
    // Episode search (1.3.0): the query + the plain-words result
    // line. Search never filters the list — it JUMPS through the
    // same range-switch + pendingJumpEp path as go-to-episode,
    // so clearing it leaves the full list exactly as it was.
    var epSearchText by remember { mutableStateOf("") }
    var epSearchNote by remember { mutableStateOf<String?>(null) }
    // Filler labels (1.7.0): the verified filler episode set for
    // this show (AnimeFillerList, cross-validated and cached by
    // FillerGuide). Empty until — and unless — a verified set
    // exists; a show with no verified data simply shows no
    // labels, and the fetch never blocks the page.
    var fillerEpisodes by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val fillerContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(media?.id) {
        val m = media ?: return@LaunchedEffect
        fillerEpisodes = FillerGuide.load(fillerContext, m)
    }
    // Minute-granularity clock for the next-episode countdown.
    var nowSec by remember { mutableStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(media?.nextAiringEpisode?.airingAt) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            nowSec = System.currentTimeMillis() / 1000
        }
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val autoRowFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val healthStatuses by SourceHealth.statuses.collectAsState()
    val scope = rememberCoroutineScope()
    val sidePad = com.xanyme.app.ui.components.SafeMargins.margin(
        androidx.compose.ui.platform.LocalContext.current, isTv
    )

    // The per-source matching pass, shared by the page load and by
    // pairing changes (a pair / re-pair / unpair re-runs ONLY this,
    // not the whole page load).
    suspend fun runMatching(mm: Media) {
        val sources = LoadedExtensions.all()
        // Every source starts as Checking — including one whose
        // self-test failed (1.2.0, hygiene item 8): the check is
        // advisory, so a failed source is matched live like any
        // other and stays selectable with its warning if it has
        // the title. Only a check still RUNNING (Testing) waits.
        matches = sources.map { source -> SourceMatch.Checking(source) }
        for (source in sources) {
            val health = SourceHealth.statusOf(source.id)
            if (health is SourceStatus.Testing) continue
            val result: SourceMatch =
                when (val out = com.xanyme.app.data.TitleMatcher.match(source, mm, db)) {
                    is com.xanyme.app.data.TitleMatcher.Outcome.Found ->
                        SourceMatch.Has(
                            source, out.anime, out.episodes, paired = out.paired,
                            checkFailed = health is SourceStatus.Failed
                        )
                    is com.xanyme.app.data.TitleMatcher.Outcome.NotFound ->
                        SourceMatch.NoMatch(source)
                    is com.xanyme.app.data.TitleMatcher.Outcome.Errored ->
                        SourceMatch.Errored(source, out.error.plainUserReason())
                }
            matches = matches.map { if (it.source.id == source.id) result else it }
        }
    }

    LaunchedEffect(pairTick) {
        if (pairTick > 0) {
            media?.let { runMatching(it) }
        }
    }

    LaunchedEffect(mediaId, retryTick) {
        loading = true; error = false
        val m = AniListApi.mediaById(mediaId)
        media = m
        loading = false
        error = m == null
        if (m == null) return@LaunchedEffect
        val entry = db.library().get(mediaId)
        inLibrary = entry != null
        watchedEp = entry?.watchedEpisode ?: 0
        epProgress = try {
            db.progress().forMedia(mediaId).associateBy { it.episode }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyMap()
        }

        // Match every installed source against this title (plan
        // Step 1; 1.1.9 matching rules live in runMatching).
        runMatching(m)
        // Load the saved Watch-from choice for this title — and ONLY
        // that. The previous shape silently fell back to the first
        // source that had the anime when no pick existed; the owner's
        // rule is that the choice is his tap (Auto included), so an
        // unpicked title stays unpicked until he chooses.
        pickChoice = db.source().pick(mediaId)?.sourceId
    }

    if (loading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }
    if (error || media == null) {
        ErrorView("Couldn't load this anime.") { retryTick++ }
        return
    }
    val m = media!!

    // A source whose health check failed (at match time or since)
    // keeps its live match and gains the warning flag (1.2.0,
    // item 8) — pre-1.2.0 this mapping REPLACED any match with a
    // HealthFailed dead-end, which is what locked 123Anime out of
    // the picker in the owner's proof video.
    // Remembered (investigation #3, lag): runMatching writes
    // `matches` once per source and SourceHealth emits per phase,
    // so this derivation — and the chunking/counting below — must
    // not re-run on every unrelated recomposition of the body.
    val displayMatches = remember(matches, healthStatuses) {
        matches.map { match ->
            if (match is SourceMatch.Has &&
                healthStatuses[match.source.id] is SourceStatus.Failed &&
                !match.checkFailed
            ) {
                match.copy(checkFailed = true)
            } else {
                match
            }
        }
    }
    // The effective source — what the episode list shows and Play
    // uses, derived ONLY from the user's choice:
    //  - manual pick: exactly that source, no substitution (a
    //    failed check does not substitute it either — item 8);
    //  - Auto: the first source (in match order) that returned
    //    episodes for this title AND passed its check; if every
    //    candidate failed its check, the first candidate — a
    //    source that fails to return episodes is skipped, which
    //    is Auto's failover;
    //  - no pick yet: no effective source, and Play takes him to the
    //    picker instead of choosing for him.
    val hasList = displayMatches.filterIsInstance<SourceMatch.Has>()
    val autoResolvedMatch = hasList.getOrNull(
        autoPickIndex(
            hasList.map {
                it.checkFailed || healthStatuses[it.source.id] is SourceStatus.Failed
            }
        )
    )
    val selected = when {
        pickChoice == null -> null
        pickChoice == "auto" -> autoResolvedMatch
        else -> hasList.firstOrNull { it.source.id.toString() == pickChoice }
    }

    // Related titles from AniList's relations graph (ANIME nodes
    // only — manga sources are filtered by the fetched `type`).
    val related = m.relations?.edges.orEmpty().mapNotNull { e ->
        val n = e.node ?: return@mapNotNull null
        if (n.id == 0 || n.id == mediaId || n.type != "ANIME") null else e to n
    }
    val hasRelated = related.isNotEmpty()

    // AniList per-episode titles + thumbnails (1.1.7), mapped by
    // episode number. AniList's titles arrive as "Episode 12 - The
    // Real Title"; the number is parsed out and the prefix stripped
    // so rows can show "Episode 12" and the real title separately.
    // Entries whose title carries no number fall back to their list
    // position. Coverage is AniList's — partial, and absence is
    // graceful (the rows fall back to the source's own title).
    // The mapping itself lives in data/buildStreamEpisodeMap
    // (1.8.0): it MERGES duplicate entries per number instead of
    // keeping the first outright — AniList's list can carry the
    // same episode from several streaming sites, and a first
    // entry with no thumbnail used to poison the number for the
    // duplicate that had one (the owner's One Piece rows: plain
    // titles, empty thumbnail boxes, on episodes AniList does
    // carry). The map builder is pure, so the gates drive it
    // with One Piece-shaped fixtures directly.
    val streamEps: Map<Int, com.xanyme.app.data.StreamingEpisode> = remember(m.streamingEpisodes) {
        com.xanyme.app.data.buildStreamEpisodeMap(m.streamingEpisodes)
    }

    // Episode ranges: blocks of 50, so a 1,000-episode show stays
    // navigable. The effective block defaults to the one holding
    // the next unwatched episode; watched/progress state lives
    // outside the blocks (epProgress / watchedEp), so it survives
    // switching.
    //
    // AniList-anchored (owner ruling, 1.1.9): the blocks chunk the
    // ANCHORED list — AniList's count and numbering, the selected
    // source's episodes matched on by number, gaps visible as
    // unavailable, the source's extras appended at the end. When
    // AniList reports no episode count, the anchor falls back to
    // the source's own list exactly as it stands.
    val anchoredEps: List<com.xanyme.app.data.AnchoredEpisode> =
        remember(selected?.source?.id, selected?.episodes, m.episodes, streamEps) {
            com.xanyme.app.data.anchorEpisodes(
                m.episodes, streamEps, selected?.episodes ?: emptyList()
            )
        }
    val epChunks: List<List<com.xanyme.app.data.AnchoredEpisode>> =
        remember(anchoredEps) { anchoredEps.chunked(50) }
    // The ranges as (first, last) number pairs for the rail item.
    val epRanges: List<Pair<Int, Int>> =
        remember(epChunks) { epChunks.map { it.first().number to it.last().number } }
    // How many of the anchored episodes the selected source
    // actually has — the coverage the strip and headers speak
    // ("9 of 12 episodes"). Extras don't count toward it.
    val matchedCount = remember(anchoredEps) {
        anchoredEps.count { it.sourceEpisode != null && !it.isExtra }
    }
    val autoChunkIdx = if (epChunks.isEmpty()) 0 else {
        val nextNum = watchedEp + 1
        epChunks.indexOfFirst { chunk -> chunk.any { it.number == nextNum } }
            .takeIf { it >= 0 } ?: 0
    }
    val activeChunkIdx = if (epRangeIdx in epChunks.indices) epRangeIdx else autoChunkIdx
    val activeChunk = epChunks.getOrNull(activeChunkIdx) ?: emptyList()

    // LazyColumn index of the "Watch from" header item in the
    // tabbed layout (1.1.5): header item, actions item, tabs item,
    // then the header — constant, since genres/synopsis now live
    // under the Overview tab instead of preceding the picker.
    val watchFromItemIndex = 3

    LaunchedEffect(focusPickerTick) {
        if (focusPickerTick > 0) {
            listState.animateScrollToItem(watchFromItemIndex)
            autoRowFocus.requestFocus()
        }
    }

    // A new title (or a new effective source) starts the Episodes
    // tab back on its automatic range.
    LaunchedEffect(mediaId, selected?.source?.id) {
        epRangeIdx = -1
        jumpText = ""
        epSearchText = ""
        epSearchNote = null
    }

    // Jump-to-episode: once the target's range is active, scroll
    // the target ROW into view. Since the lag restructure
    // (2026-12-02) every episode row is its own LazyColumn item,
    // so the scroll target is the row's own index: header,
    // actions, tabs, the source strip (when matches exist), the
    // episodes header, and — on multi-range shows, the only ones
    // a jump can target — the jump row and the range rail precede
    // the first row. The target row itself takes focus and clears
    // [pendingJumpEp] once composed.
    // (Pre-restructure this scrolled to the two-pane item, index
    // 6; pre-1.2.0 to 5 — the jump row, not the pane: the count
    // forgot the strip item.)
    var pendingJumpEp by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(pendingJumpEp, activeChunkIdx) {
        val n = pendingJumpEp ?: return@LaunchedEffect
        val pos = activeChunk.indexOfFirst { it.number == n }
        if (pos >= 0) {
            val firstRowIndex = 3 +
                (if (displayMatches.isNotEmpty()) 1 else 0) +
                1 +
                (if (epChunks.size > 1) 2 else 0)
            listState.animateScrollToItem(firstRowIndex + pos)
        }
    }

    fun playEpisode(epNum: Int) {
        if (selected != null) {
            // Play through the effective source — the one he picked,
            // or the one Auto resolved to.
            val token = PlaybackStore.put(
                PlaybackRequest(
                    source = selected.source,
                    anime = selected.anime,
                    episodes = selected.episodes,
                    mediaId = mediaId,
                    title = m.titleText(),
                    coverUrl = m.coverUrl()
                )
            )
            onPlaySession(token, epNum)
        } else if (LoadedExtensions.all().isEmpty()) {
            // Nothing is installed at all: route to Sources with
            // the start-here guidance instead of ending on a bare
            // player error. (Pre-1.2.0 this branch also fired when
            // every installed source had FAILED its check — with
            // item 8 a failed check no longer locks a source out,
            // so installed-but-failed sources go to the picker,
            // where they can be picked and tried.)
            onOpenSources()
        } else {
            // A choice is his to make (nothing picked yet, or his
            // picked source no longer has this title): switch to the
            // Sources tab (the picker has its own tab since 1.1.7),
            // scroll to the Watch-from picker and put focus on it —
            // never pick a source for him.
            tab = 2
            focusPickerTick++
        }
    }

    // Mark watched / unwatched from the episode row (1.2.0, R2).
    // Watched: the library's watched count advances to at least
    // this episode (never backwards), the episode's saved position
    // is cleared, and reaching the show's total completes it.
    // Unwatched: the count retreats to just before this episode
    // and its saved position is cleared. Continue Watching and the
    // rows' states all read these same stores, so they follow.
    fun markEpisode(n: Int, watched: Boolean) {
        scope.launch {
            val entry = db.library().get(mediaId)
            val total = m.episodes
            if (watched) {
                val newWatched = maxOf(watchedEp, n)
                val base = entry ?: LibraryEntry(
                    mediaId = mediaId,
                    title = m.titleText(),
                    coverUrl = m.coverUrl(),
                    status = "WATCHING",
                    watchedEpisode = 0,
                    totalEpisodes = total,
                    lastWatched = System.currentTimeMillis()
                )
                LibraryStore(db).upsert(
                    base.copy(
                        watchedEpisode = newWatched,
                        status = if (total != null && total > 0 && newWatched >= total) {
                            "COMPLETED"
                        } else if (base.status == "PLANNING") {
                            "WATCHING"
                        } else {
                            base.status
                        },
                        lastWatched = System.currentTimeMillis()
                    )
                )
                if (entry == null) inLibrary = true
                watchedEp = newWatched
            } else {
                if (n <= watchedEp) {
                    val newWatched = n - 1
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
            db.progress().deleteForEpisode(mediaId, n)
            epProgress = epProgress - n
        }
    }

    Box(modifier = Modifier.fillMaxSize().graphicsLayer().background(BackgroundDark)) {
        // Full Bleed backdrop (DESIGN-V1 Details): the show's art as a
        // blurred, faded wash behind the HEADER — the cover requested
        // tiny (96x54) and stretched, which reads as blur on the box.
        // 1.1.8: the scrims are stronger and the wash dies out by
        // mid-screen, because everything below the header now sits
        // on the opaque content sheet (see detailsSheet) — on 1.1.7
        // the art stayed at 45% under the tab content and bled
        // through the translucent rows, which is half of why the
        // owner called the page "very bad".
        // Lag investigation (2026-12-02): the stack draws in its
        // OWN graphics layer (the modifier above). Everything
        // below the header item sits on the opaque sheet
        // (SurfaceDark is a solid colour), so while the list
        // scrolls, these three full-screen draws — the stretched
        // image plus both gradient fills, ~6.2 Mpx of raster per
        // frame at 1080p — are fully covered by the sheet and
        // contribute nothing visible; without a layer of their
        // own they still re-rasterized on every scroll-frame
        // invalidation of the root. In a layer, the compositor
        // re-uses the cached texture and only the list re-draws.
        AsyncImage(
            model = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                .data(m.bannerImage ?: m.coverUrl())
                .size(96, 54)
                .crossfade(false)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0f to BackgroundDark.copy(alpha = 0.95f),
                        0.55f to BackgroundDark.copy(alpha = 0.84f),
                        1f to BackgroundDark.copy(alpha = 0.68f)
                    )
                )
            )
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to Color.Transparent,
                        0.45f to Color.Transparent,
                        0.75f to BackgroundDark,
                        1f to BackgroundDark
                    )
                )
            )
        )
    // Initial focus, LATCHED (1.5.0 rider — the SourceDetails
    // focus-escape fix's discipline applied here): Play's claim
    // used to ride INSIDE the actions item via tvInitialFocus(),
    // whose LaunchedEffect(Unit) re-fires whenever that item is
    // disposed and recomposed during scroll — focus teleports
    // back to Play mid-travel, the same disease SourceDetails
    // was convicted of (milder here only because Play is where
    // Up-travel ends anyway). The latch lives in the screen body:
    // the claim fires exactly once, when the media first loads.
    // (The episode-action dialog's tvInitialFocus at its Play
    // button is NOT this disease — a dialog is a fresh
    // composition per open, so claim-on-open is its correct
    // behaviour; it stays.)
    var initialFocusClaimed by remember { mutableStateOf(false) }
    val playFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(media?.id) {
        if (isTv && !initialFocusClaimed && media != null) {
            initialFocusClaimed = true
            runCatching { playFocusRequester.requestFocus() }
        }
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        // Poster + titles — the poster sits over the backdrop wash,
        // large, corner 20, with a real shadow (DESIGN-V1 Details).
        item {
            Column(modifier = Modifier.padding(start = sidePad, end = sidePad, top = 16.dp)) {
            Row {
                Column {
                    // The header poster's actions (Play / library
                    // / status) sat behind a long-press ONLY —
                    // dead on the TV remote like every other
                    // long-press door this patch cures (1.5.0).
                    // While the poster holds focus, the shared
                    // visible actions button sits at its top-end
                    // corner and opens the same dialog.
                    var posterFocused by remember { mutableStateOf(false) }
                    Box {
                        AsyncImage(
                            // Sized request (investigation #3, lag):
                            // the bare URL decoded AniList's full-size
                            // cover (up to ~1000px wide) into a 156dp
                            // slot on a 2 GB box. 2x the slot is
                            // indistinguishable and far cheaper.
                            model = coil.request.ImageRequest.Builder(
                                androidx.compose.ui.platform.LocalContext.current
                            ).data(m.coverUrl()).size(320, 480).crossfade(false).build(),
                            contentDescription = m.titleText(),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(if (isTv) 156.dp else 140.dp)
                                .height(if (isTv) 234.dp else 210.dp)
                                .shadow(24.dp, RoundedCornerShape(20.dp))
                                .clip(RoundedCornerShape(20.dp))
                                .background(SurfaceVariantDark)
                                .onFocusChanged { posterFocused = it.isFocused || it.hasFocus }
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = { posterActionsOpen = true }
                                )
                        )
                        if (isTv && posterFocused) {
                            com.xanyme.app.ui.components.PosterActionsButton(
                                onClick = { posterActionsOpen = true },
                                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                            )
                        }
                    }
                    // "Your progress — X of Y" slim bar under the poster.
                    val totalEps = m.episodes ?: 0
                    if (watchedEp > 0 && totalEps > 0) {
                        Text(
                            "Your progress — $watchedEp of $totalEps",
                            color = TextSecondary,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(top = 14.dp).width(if (isTv) 156.dp else 140.dp)
                        )
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { watchedEp.toFloat() / totalEps },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = SurfaceVariantDark,
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .width(if (isTv) 156.dp else 140.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }
                }
                Column(modifier = Modifier.padding(start = 32.dp).weight(1f)) {
                    // Fact pills first: airing dot · format · rating · year.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        m.status?.let { st ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(SurfaceVariantDark)
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (st.equals("RELEASING", ignoreCase = true)) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(Color(0xFF4ADE80))
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text(st.replace("_", " "), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        m.scoreText()?.let { sc ->
                            // Neutral pill (accent discipline,
                            // 1.1.8): violet is reserved for the
                            // primary CTA, the active tab, progress
                            // fills and focus — a score is none of
                            // those, so it sits on the solid card
                            // colour like the status pill beside it.
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(SurfaceVariantDark)
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Text("★ $sc", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Text(m.titleText(), color = Color.White, fontSize = if (isTv) 40.sp else 24.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
                    val romaji = m.title?.romaji
                    if (!romaji.isNullOrBlank() && romaji != m.titleText()) {
                        Text(romaji, color = TextSecondary, fontSize = if (isTv) 18.sp else 15.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    // Synopsis excerpt in the header itself
                    // (investigation #3, first-screen density): the
                    // Crunchyroll shape carries the synopsis beside
                    // the poster — pre-fix the text column ended a
                    // third of the way down the poster and the rest
                    // of the header was faint wash over emptiness,
                    // with the full synopsis locked under Overview.
                    // Same cleaned text the Overview tab shows in
                    // full; this is its 3-line excerpt.
                    val headerSynopsis = remember(m.description) {
                        m.description
                            ?.replace(Regex("<[^>]*>"), "")
                            ?.replace(Regex("\\s+"), " ")
                            ?.trim()
                    }
                    if (!headerSynopsis.isNullOrBlank()) {
                        Text(
                            headerSynopsis,
                            color = TextSecondary,
                            fontSize = if (isTv) 16.sp else 15.sp,
                            lineHeight = if (isTv) 23.sp else 21.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                }
            }
            // Stats row + next-episode countdown (1.1.5, Anilumos
            // Details adoption): Status · Format · Year · Episodes
            // (+ Duration) as labelled stats under the header, and a
            // live countdown for releasing titles.
            StatsRow(m, isTv)
            CountdownLine(m, nowSec)
            }
        }
        // Actions
        item {
            val nextEp = (watchedEp + 1).coerceAtLeast(1)
            var playFocused by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 16.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Button(
                    onClick = { playEpisode(nextEp) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier
                        .height(56.dp)
                        .then(if (isTv) Modifier.focusRequester(playFocusRequester) else Modifier)
                        .onFocusChanged { playFocused = it.isFocused || it.hasFocus }
                        .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.05f)
                        // The focused primary's ring must NOT be
                        // the fill's own colour (investigation #3):
                        // tvFocus rings in the primary colour, and on a
                        // primary-filled button that ring is the
                        // same colour as the pill it surrounds —
                        // the app's most important button had the
                        // weakest focus cue it gives (a 5% scale
                        // alone). A white ring drawn over it reads
                        // against the violet fill AND the dark page.
                        .then(
                            if (isTv && playFocused) {
                                Modifier.border(3.dp, Color.White, RoundedCornerShape(28.dp))
                            } else {
                                Modifier
                            }
                        )
                ) {
                    // Resume-aware label (owner ruling, 1.1.8): a
                    // saved position on the episode this button
                    // plays names the resume point; some episodes
                    // watched but nothing saved on the next one
                    // still names the episode; a fresh title just
                    // says Play. The click target never changes —
                    // it always plays the next unwatched episode.
                    val nextProg = epProgress[nextEp]
                    val playLabel = when {
                        nextProg != null && nextProg.positionMs > 0 -> {
                            val s = (nextProg.positionMs / 1000).toInt()
                            "Resume Episode $nextEp · Left at ${s / 60}:${"%02d".format(s % 60)}"
                        }
                        watchedEp > 0 -> "Resume Episode $nextEp"
                        else -> "Play"
                    }
                    // Label colour pinned explicitly (it rode
                    // the Button's LocalContentColor before): the
                    // focused primary's fill/label pair is now a
                    // stated fact — violet fill, near-black label,
                    // white ring — not an inheritance.
                    Text(playLabel, color = MaterialTheme.colorScheme.onPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceVariantDark),
                    onClick = {
                        scope.launch {
                            if (inLibrary) {
                                LibraryStore(db).delete(mediaId)
                                inLibrary = false
                            } else {
                                LibraryStore(db).upsert(
                                    LibraryEntry(
                                        mediaId = mediaId,
                                        title = m.titleText(),
                                        coverUrl = m.coverUrl(),
                                        status = "PLANNING",
                                        watchedEpisode = watchedEp,
                                        totalEpisodes = m.episodes,
                                        lastWatched = System.currentTimeMillis()
                                    )
                                )
                                inLibrary = true
                                // The Watch-from pick is NOT written
                                // here: it is stored at the moment he
                                // taps a picker row, and adding to the
                                // library must not manufacture a pick
                                // he never made.
                            }
                        }
                    },
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.height(56.dp).tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.05f)
                ) {
                    Text(if (inLibrary) "In Library" else "Add to Library", fontSize = 16.sp)
                }
            }
        }
        // Tabs: Overview / Episodes / Sources / Related — one
        // segmented bar on the sheet (1.1.8): equal-width segments,
        // big D-pad targets, the selected segment filled with the
        // accent. Sources has its own tab since 1.1.7 (the picker
        // used to sit inside Episodes). Related exists only when
        // relations data came back.
        item {
            Row(
                modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(SurfaceVariantDark)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DetailsTabButton("Overview", tab == 0, isTv, Modifier.weight(1f)) { tab = 0 }
                    DetailsTabButton("Episodes", tab == 1, isTv, Modifier.weight(1f)) { tab = 1 }
                    DetailsTabButton("Sources", tab == 2, isTv, Modifier.weight(1f)) { tab = 2 }
                    if (hasRelated) {
                        DetailsTabButton("Related", tab == 3, isTv, Modifier.weight(1f)) { tab = 3 }
                    }
                }
            }
        }
        if (tab == 0) {
        // Genres — solid label pills on the sheet (1.1.8). They are
        // labels, not controls: the old FilterChip carried a dead
        // no-op click, a touch-shaped target that did nothing when
        // the viewer landed on it. (Home's genre chips DO navigate;
        // they live on Home's hero, not here.)
        if (!m.genres.isNullOrEmpty()) {
            item {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, top = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(m.genres) { g ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(SurfaceVariantDark)
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text(g, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
        // Synopsis
        m.description?.let { desc ->
            val clean = desc.replace(Regex("<[^>]*>"), "").replace(Regex("\\s+"), " ").trim()
            if (clean.isNotBlank()) {
                item {
                    Column(modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 24.dp)) {
                        DetailsSectionTitle("Synopsis", isTv)
                        Text(
                            text = clean,
                            color = TextSecondary,
                            fontSize = if (isTv) 18.sp else 16.sp,
                            lineHeight = 26.sp,
                            maxLines = if (expanded) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        if (clean.length > 300) {
                            OutlinedButton(
                                onClick = { expanded = !expanded },
                                shape = RoundedCornerShape(24.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = SurfaceVariantDark,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .padding(top = 12.dp)
                                    .height(48.dp)
                                    .tvFocus(isTv, RoundedCornerShape(24.dp))
                            ) {
                                Text(if (expanded) "Show less" else "Read more", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        }
        if (tab == 2) {
        // "Watch from" picker — one row per installed source (Step 1).
        item {
            DetailsSectionTitle(
                "Watch from",
                isTv,
                modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 24.dp, bottom = 8.dp)
            )
        }
        if (LoadedExtensions.all().isEmpty()) {
            item {
                Column(modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 4.dp)) {
                    Text(
                        "No sources are installed yet. Install a source from the Sources screen to play this anime.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp
                    )
                    Button(
                        onClick = onOpenSources,
                        // Neutral, not the accent (accent discipline,
                        // 1.1.8): this is a navigation button, not
                        // the page's primary CTA.
                        colors = ButtonDefaults.buttonColors(containerColor = SurfaceVariantDark, contentColor = Color.White),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .height(48.dp)
                            .tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) {
                        Text("Go to Sources", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            // Auto — always the first choice in the list. Picking it
            // is a real, persisted choice like any other: Auto means
            // "the first source that returns episodes for this title,
            // else the next" — and the row names the source Auto
            // currently resolves to, so he can see what it picked.
            item {
                val autoSelected = pickChoice == "auto"
                val autoResolved = autoResolvedMatch
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .detailsSheet()
                        .padding(horizontal = sidePad, vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceVariantDark)
                        .tvRowFocus(isTv, RoundedCornerShape(16.dp))
                        .then(
                            if (autoSelected) {
                                Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                            } else {
                                Modifier
                            }
                        )
                        .focusRequester(autoRowFocus)
                        .clickable {
                            pickChoice = "auto"
                            scope.launch {
                                db.source().setPick(AnimeSourcePick(mediaId, "auto"))
                            }
                        }
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Auto",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            if (autoResolved != null) {
                                "Plays from ${autoResolved.source.name} — the first source that has this anime"
                            } else {
                                "No match found yet"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    if (autoSelected) {
                        DetailsTag("Selected")
                    }
                }
            }
            items(displayMatches, key = { it.source.id }) { match ->
                val isSelected = pickChoice == match.source.id.toString()
                // Card = a Column (1.2.0 sweep): the pick area is
                // its own clickable Row and the pairing buttons
                // are SIBLINGS below it, never children of the
                // clickable — focusable controls inside a focused
                // container's bounds are unreachable by D-pad (the
                // focus trap, same family as the player's panel).
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .detailsSheet()
                        .padding(horizontal = sidePad, vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceVariantDark)
                        .then(
                            if (isSelected) {
                                Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                            } else {
                                Modifier
                            }
                        )
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvRowFocus(isTv, RoundedCornerShape(16.dp))
                        .then(
                            if (match is SourceMatch.Has) {
                                Modifier.clickable {
                                    pickChoice = match.source.id.toString()
                                    scope.launch {
                                        db.source().setPick(
                                            AnimeSourcePick(mediaId, match.source.id.toString())
                                        )
                                    }
                                }
                            } else {
                                Modifier
                            }
                        )
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            match.source.name,
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val stateText: String
                        val stateColor: Color
                        when (match) {
                            is SourceMatch.Has -> {
                                if (match.checkFailed) {
                                    // Item 8 (1.2.0): the warning
                                    // rides the row, and the row
                                    // stays tappable — the check is
                                    // advisory, not a lock.
                                    stateText = "Didn't pass its check — you can still try it"
                                    stateColor = MaterialTheme.colorScheme.error
                                } else {
                                    // Coverage, not a bare count
                                    // (1.1.9): how much of AniList's
                                    // list this source carries.
                                    stateText = com.xanyme.app.data.coverageText(
                                        match.episodes.count { ep ->
                                            ep.episode_number % 1f == 0f &&
                                                (m.episodes == null ||
                                                    ep.episode_number.toInt() in 1..(m.episodes ?: Int.MAX_VALUE))
                                        },
                                        m.episodes
                                    )
                                    stateColor = MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            }
                            is SourceMatch.NoMatch -> {
                                // Honest state (owner ruling,
                                // 1.1.9): a search that finds
                                // nothing does NOT prove the source
                                // lacks the show — and the pairing
                                // action below is the answer to it.
                                stateText = "Couldn't find it on ${match.source.name}"
                                stateColor = MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            is SourceMatch.Errored -> {
                                // Plain words, never the raw
                                // exception (1.1.7 showed
                                // "NetworkOnMainThreadException"
                                // verbatim — the owner's photo).
                                // The probe itself now runs on IO
                                // via ExtensionBridge, so this state
                                // is for genuine check failures.
                                stateText = "Couldn't check"
                                stateColor = MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            is SourceMatch.HealthFailed -> {
                                val r = showableReason(match.reason)
                                stateText = if (r != null) {
                                    "Didn't pass its check: $r"
                                } else {
                                    "Didn't pass its check"
                                }
                                stateColor = MaterialTheme.colorScheme.error
                            }
                            is SourceMatch.Checking -> {
                                stateText = "Checking…"
                                stateColor = MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        }
                        Text(stateText, color = stateColor, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
                        // The source's own title for this show,
                        // shown when it differs from AniList's
                        // (owner ruling, 1.1.9): "some have
                        // different name in different sources" —
                        // the difference is on screen, not hidden.
                        if (match is SourceMatch.Has && match.anime.title.isNotBlank() &&
                            !match.anime.title.equals(m.titleText(), ignoreCase = true)
                        ) {
                            Text(
                                "Listed as “${match.anime.title}”",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        // A paired source says so on the row; its
                        // re-pair / unpair buttons live BELOW the
                        // pick row as siblings (1.2.0 — see the
                        // card-structure note above).
                        if (match is SourceMatch.Has && match.paired) {
                            Text(
                                "Paired by you",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                    if (isSelected) {
                        DetailsTag("Selected")
                    }
                    if (pickChoice == "auto" && selected?.source?.id == match.source.id) {
                        DetailsTag("Auto's pick")
                    }
                }
                // Pairing controls (1.1.9; restructured 1.2.0 as
                // siblings of the pick row — see the card note):
                // a paired source can be re-paired or unpaired; an
                // unmatched source offers "Find it on X" — offered
                // on failure only, never forced.
                if (match is SourceMatch.Has && match.paired) {
                    Row(
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { pairingSource = match.source },
                            shape = RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = SurfaceVariantDark,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.height(44.dp).tvFocus(isTv, RoundedCornerShape(24.dp))
                        ) { Text("Change pairing", fontSize = 14.sp) }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    db.sourceShow().deletePair(mediaId, match.source.id)
                                    pairTick++
                                }
                            },
                            shape = RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = SurfaceVariantDark,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.height(44.dp).tvFocus(isTv, RoundedCornerShape(24.dp))
                        ) { Text("Remove pairing", fontSize = 14.sp) }
                    }
                }
                if (match is SourceMatch.NoMatch || match is SourceMatch.Errored) {
                    Button(
                        onClick = { pairingSource = match.source },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SurfaceVariantDark,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .padding(start = 18.dp, bottom = 14.dp)
                            .height(44.dp)
                            .tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) { Text("Find it on ${match.source.name}", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                }
                }
            }
        }
        }
        if (tab == 1) {
        // The source strip (owner ruling, 1.1.9): the count-and-
        // choose job lives HERE, above the panes — one focusable
        // card per source with its coverage of THIS show, Auto
        // first. His words: "I don't know the anime have how many
        // sources have separate ep some have more some have less —
        // it's not user friendly for tv." D-pad up from the episode
        // rows reaches it; switching reloads the panes below.
        if (displayMatches.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().detailsSheet()
                        .padding(start = sidePad, end = sidePad, top = 24.dp)
                ) {
                    DetailsSectionTitle("Watch from", isTv)
                    // The strip's cards (1.12.0): built ONCE as
                    // composable lambdas, because the TV and
                    // phone branches below render the exact same
                    // cards in different containers. TV keeps its
                    // LazyRow as shipped. On phone the fixed-
                    // width cards in a LazyRow ran the second
                    // card off the screen's right edge, so the
                    // phone stacks them full-width in a Column.
                    val autoCard: @Composable () -> Unit = {
                            val autoResolved = autoResolvedMatch
                            SourceStripCard(
                                name = "Auto",
                                line1 = if (autoResolved != null) {
                                    "Plays from ${autoResolved.source.name}"
                                } else {
                                    "No match found yet"
                                },
                                line2 = null,
                                selected = pickChoice == "auto",
                                isTv = isTv,
                                onClick = {
                                    pickChoice = "auto"
                                    scope.launch {
                                        db.source().setPick(AnimeSourcePick(mediaId, "auto"))
                                    }
                                }
                            )
                    }
                    val matchCard: @Composable (SourceMatch) -> Unit = { match ->
                            val cardSelected = pickChoice == match.source.id.toString() ||
                                (pickChoice == "auto" && selected?.source?.id == match.source.id)
                            when (match) {
                                is SourceMatch.Has -> SourceStripCard(
                                    name = match.source.name,
                                    line1 = com.xanyme.app.data.coverageText(
                                        match.episodes.count { ep ->
                                            ep.episode_number % 1f == 0f &&
                                                (m.episodes == null ||
                                                    ep.episode_number.toInt() in 1..(m.episodes ?: Int.MAX_VALUE))
                                        },
                                        m.episodes
                                    ),
                                    line2 = when {
                                        // Item 8 (1.2.0): the failed
                                        // check warns on the card too —
                                        // and the card stays tappable.
                                        match.checkFailed -> "Didn't pass its check — you can still try it"
                                        match.paired -> "Paired by you"
                                        match.anime.title.isNotBlank() &&
                                            !match.anime.title.equals(m.titleText(), ignoreCase = true) ->
                                            "Listed as “${match.anime.title}”"
                                        else -> null
                                    },
                                    selected = cardSelected,
                                    isTv = isTv,
                                    onClick = {
                                        pickChoice = match.source.id.toString()
                                        scope.launch {
                                            db.source().setPick(
                                                AnimeSourcePick(mediaId, match.source.id.toString())
                                            )
                                        }
                                    }
                                )
                                is SourceMatch.NoMatch -> SourceStripCard(
                                    name = match.source.name,
                                    line1 = "Couldn't find it on ${match.source.name}",
                                    line2 = null,
                                    selected = false,
                                    isTv = isTv,
                                    onClick = null,
                                    actionLabel = "Find it on ${match.source.name}",
                                    onAction = { pairingSource = match.source }
                                )
                                is SourceMatch.Errored -> SourceStripCard(
                                    name = match.source.name,
                                    line1 = "Couldn't check",
                                    line2 = null,
                                    selected = false,
                                    isTv = isTv,
                                    onClick = null,
                                    actionLabel = "Find it on ${match.source.name}",
                                    onAction = { pairingSource = match.source }
                                )
                                is SourceMatch.HealthFailed -> SourceStripCard(
                                    name = match.source.name,
                                    line1 = "Didn't pass its check",
                                    line2 = showableReason(match.reason),
                                    selected = false,
                                    isTv = isTv,
                                    onClick = null
                                )
                                is SourceMatch.Checking -> SourceStripCard(
                                    name = match.source.name,
                                    line1 = "Checking…",
                                    line2 = null,
                                    selected = false,
                                    isTv = isTv,
                                    onClick = null
                                )
                            }
                    }
                    if (isTv) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item { autoCard() }
                            items(displayMatches, key = { it.source.id }) { match ->
                                matchCard(match)
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            autoCard()
                            displayMatches.forEach { match -> matchCard(match) }
                        }
                    }
                }
            }
        }
        // Episodes — AniList-anchored (1.1.9), in ranges of 50,
        // each row carrying the real episode title + thumbnail
        // AniList has for it when it has them.
        if (selected != null) {
            item {
                DetailsSectionTitle(
                    if (pickChoice == "auto") {
                        "Episodes  •  ${com.xanyme.app.data.coverageText(matchedCount, m.episodes)}  •  via Auto (${selected.source.name})"
                    } else {
                        "Episodes  •  ${com.xanyme.app.data.coverageText(matchedCount, m.episodes)}  •  ${selected.source.name}"
                    },
                    isTv,
                    modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 24.dp, bottom = 8.dp)
                )
            }
            // Jump row, only when the show is long enough to need
            // it (more than one block of 50 — the blocks themselves
            // are the two-pane block's left rail, below).
            if (epChunks.size > 1) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 12.dp)
                    ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = jumpText,
                            onValueChange = { jumpText = it.filter { c -> c.isDigit() }.take(5) },
                            label = { Text("Go to episode") },
                            singleLine = true,
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SurfaceVariantDark,
                                unfocusedContainerColor = SurfaceVariantDark,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = SurfaceVariantDark
                            ),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                            ),
                            modifier = Modifier.width(200.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Button(
                            onClick = {
                                val n = jumpText.toIntOrNull() ?: return@Button
                                val ci = epChunks.indexOfFirst { ch ->
                                    ch.any { it.number == n }
                                }
                                if (ci >= 0) {
                                    epRangeIdx = ci
                                    pendingJumpEp = n
                                }
                            },
                            // Neutral fill (accent discipline,
                            // 1.1.8): a utility button, not the
                            // page's primary CTA — its focus ring
                            // carries the accent, as focus does.
                            colors = ButtonDefaults.buttonColors(containerColor = SurfaceVariantDark, contentColor = Color.White),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.height(48.dp).tvFocus(isTv, RoundedCornerShape(24.dp))
                        ) {
                            Text("Go", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    // Episode search (1.3.0 owner addition, for
                    // 1000+-episode shows): the field opens the
                    // platform TV keyboard, like the Sources-page
                    // search. A numeric query matches the episode
                    // number; anything else matches the anchored
                    // titles. The FIRST match is jumped to through
                    // the exact go-to-episode path (range switch +
                    // pendingJumpEp → scroll + focus); the count
                    // is said in plain words under the row. No
                    // match says so in plain words. Search never
                    // filters the list, so clearing it leaves the
                    // full list untouched.
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = epSearchText,
                            onValueChange = { epSearchText = it.take(60) },
                            label = { Text("Search episodes") },
                            singleLine = true,
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SurfaceVariantDark,
                                unfocusedContainerColor = SurfaceVariantDark,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = SurfaceVariantDark
                            ),
                            modifier = Modifier.width(320.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Button(
                            onClick = {
                                val q = epSearchText.trim()
                                if (q.isEmpty()) {
                                    epSearchNote = null
                                } else {
                                    val matches = com.xanyme.app.data.episodeSearchMatches(q, anchoredEps)
                                    val first = matches.firstOrNull()
                                    if (first == null) {
                                        epSearchNote = "No episode matches \"$q\""
                                    } else {
                                        val ci = epChunks.indexOfFirst { ch ->
                                            ch.any { it.number == first.number }
                                        }
                                        if (ci >= 0) {
                                            epRangeIdx = ci
                                            pendingJumpEp = first.number
                                        }
                                        epSearchNote = when {
                                            matches.size == 1 ->
                                                "Episode ${first.number} — tap it to watch"
                                            else ->
                                                "${matches.size} episodes match \"$q\" — showing the first, Episode ${first.number}"
                                        }
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SurfaceVariantDark, contentColor = Color.White),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.height(48.dp).tvFocus(isTv, RoundedCornerShape(24.dp))
                        ) {
                            Text("Search", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                        if (epSearchText.isNotEmpty() || epSearchNote != null) {
                            Spacer(modifier = Modifier.width(12.dp))
                            Button(
                                onClick = {
                                    epSearchText = ""
                                    epSearchNote = null
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SurfaceVariantDark, contentColor = Color.White),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.height(48.dp).tvFocus(isTv, RoundedCornerShape(24.dp))
                            ) {
                                Text("Clear", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (epSearchNote != null) {
                        Text(
                            epSearchNote!!,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    }
                }
            }
            // Range rail (restructured — Details lag investigation,
            // 2026-12-02): the ranges of 50 are their OWN item now,
            // a horizontal strip above the rows, because the rows
            // below are individual LazyColumn items. Pre-fix, the
            // rail and all 50 rows of the active range lived inside
            // ONE item as a Row of two Columns (the 1.1.8 two-pane):
            // the outer column could not recycle inside it, so
            // entering the tab, switching range, or any
            // recomposition of that item composed and measured all
            // 50 rows and queued up to 50 thumbnail decodes in one
            // burst on a 2 GB box — the lag the owner still felt in
            // 1.2.1 after the decode sizes and the remembered
            // derivations were fixed (investigation #3 named this
            // the structural follow-up if jank persisted; it
            // persisted). The strip keeps the rail entries' exact
            // styling and selection colours; only the orientation
            // changed, which is the price of rows-as-items in a
            // single LazyColumn.
            if (epChunks.size > 1) {
                item {
                    EpisodeRangeRail(
                        ranges = epRanges,
                        activeIndex = activeChunkIdx,
                        isTv = isTv,
                        onSelect = { epRangeIdx = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .detailsSheet()
                            .padding(start = sidePad, end = sidePad, top = 8.dp)
                    )
                }
            }
            // Episodes — AniList-anchored (1.1.9), in ranges of 50,
            // ONE LAZY ITEM PER ROW (lag investigation, 2026-12-02):
            // the list composes and measures only the rows in and
            // near the viewport — about 5 at the box's 540dp —
            // instead of all 50 of the range, and a recomposition
            // touches only the rows whose own inputs changed. Each
            // row keeps the study spec the pane carried: a 16:9
            // thumbnail with a duration chip where data provides
            // one, a bold "E# - Title" line, a two-line grey
            // synopsis where the source provides a real one, the
            // progress bar pinned to the thumbnail's bottom edge,
            // the watched / left-at state in the row, and a
            // hairline between rows.
            itemsIndexed(
                activeChunk,
                key = { _, aep ->
                    "ep-${aep.number}-${aep.isExtra}-${aep.sourceEpisode?.episode_number}"
                }
            ) { rowIdx, aep ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .detailsSheet()
                        .padding(start = sidePad, end = sidePad)
                        .then(
                            if (rowIdx == 0 && epChunks.size <= 1) {
                                // The pane's old 8dp top gap, kept
                                // for the single-range shape (with a
                                // rail, the rail item carries it).
                                Modifier.padding(top = 8.dp)
                            } else {
                                Modifier
                            }
                        )
                ) {
                    DetailsEpisodeRow(
                        aep = aep,
                        isTv = isTv,
                        coverUrl = m.coverUrl(),
                        watchedEp = watchedEp,
                        prog = epProgress[aep.number],
                        showDurationMins = m.duration,
                        sourceName = selected.source.name,
                        isFiller = aep.number in fillerEpisodes,
                        isJumpTarget = pendingJumpEp == aep.number,
                        onJumpTargetReady = { pendingJumpEp = null },
                        onPlay = { playEpisode(it) },
                        onActions = { epActionFor = it },
                        // The visible toggle and the dialog's
                        // mark action call the SAME markEpisode —
                        // one store path, two doors (1.6.0).
                        onToggleWatched = { n ->
                            markEpisode(n, watched = !(n <= watchedEp))
                        }
                    )
                    if (rowIdx < activeChunk.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp)
                                .height(1.dp)
                                .background(com.xanyme.app.ui.theme.DividerDark)
                        )
                    }
                }
            }
            // Bottom range rail (1.8.0, owner at episode 50 of a
            // ranged list: "Bottom should also next page
            // selection — I need to go back top and select 2
            // page"): the SAME EpisodeRangeRail as the top of the
            // range, mirrored after the last row, writing the
            // SAME epRangeIdx state. The top rail's selection
            // lands the viewer at the top of the new range
            // because he is already at the top when he uses it
            // (the top path scrolls nowhere); the bottom mirror
            // reproduces that landing explicitly — selecting a
            // range here switches the range and scrolls the list
            // back to the top rail item, so the new range opens
            // on its first rows exactly as a top selection does.
            // Focus order: the rail is the item immediately after
            // the last row, so Down past the last row reaches it
            // and Up from it returns to the rows; after a
            // selection the scroll carries the view to the top
            // rail, whose entries are the same stops.
            if (epChunks.size > 1) {
                item {
                    EpisodeRangeRail(
                        ranges = epRanges,
                        activeIndex = activeChunkIdx,
                        isTv = isTv,
                        onSelect = { ci ->
                            epRangeIdx = ci
                            scope.launch {
                                // The top rail's own item index:
                                // the jump path's first-row index
                                // minus the first row itself.
                                val railIndex = 3 +
                                    (if (displayMatches.isNotEmpty()) 1 else 0) +
                                    1 +
                                    1
                                listState.animateScrollToItem(railIndex)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .detailsSheet()
                            .padding(start = sidePad, end = sidePad, top = 8.dp)
                    )
                }
            }
        } else {
            if (isTv) {
                item {
                    Text(
                        "Episodes appear here once a source is picked for this anime — pick one in the strip above.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 8.dp)
                    )
                }
            } else {
                item {
                    PhoneEpisodesEmptyState(
                        displayMatches = displayMatches,
                        autoResolvedMatch = autoResolvedMatch,
                        pickChoice = pickChoice,
                        onPick = { choice ->
                            pickChoice = choice
                            scope.launch {
                                db.source().setPick(AnimeSourcePick(mediaId, choice))
                            }
                        },
                        modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 8.dp)
                    )
                }
            }
        }
        }
        // Related tab content (1.1.5): AniList relations as poster
        // cards; a tap opens that title's Details.
        if (tab == 3 && hasRelated) {
            item {
                DetailsSectionTitle(
                    "Related",
                    isTv,
                    modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 24.dp, bottom = 8.dp)
                )
            }
            item {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(related, key = { it.second.id }) { (edge, node) ->
                        Column {
                            com.xanyme.app.ui.components.PosterCard(
                                media = node,
                                width = if (isTv) 150.dp else 110.dp,
                                height = if (isTv) 225.dp else 165.dp,
                                isTv = isTv,
                                onClick = { onOpenDetails(node.id) }
                            )
                            Text(
                                edge.relationType?.replace("_", " ")?.lowercase()
                                    ?.replaceFirstChar { it.uppercase() } ?: "",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.fillMaxWidth().detailsSheet().height(48.dp)) }
    }
    // Long-press poster actions: Play / library toggle (Details is
    // where the viewer already is, so no Details action here).
    if (posterActionsOpen) {
        PosterActionsDialog(
            title = m.titleText(),
            isTv = isTv,
            onDismiss = { posterActionsOpen = false },
            onPlay = { playEpisode((watchedEp + 1).coerceAtLeast(1)) },
            playLabel = "Play Episode ${(watchedEp + 1).coerceAtLeast(1)}",
            libraryLabel = if (inLibrary) "Remove from Library" else "Add to Library",
            onToggleLibrary = {
                scope.launch {
                    if (inLibrary) {
                        LibraryStore(db).delete(mediaId)
                        inLibrary = false
                    } else {
                        LibraryStore(db).upsert(
                            LibraryEntry(
                                mediaId = mediaId,
                                title = m.titleText(),
                                coverUrl = m.coverUrl(),
                                status = "PLANNING",
                                watchedEpisode = watchedEp,
                                totalEpisodes = m.episodes,
                                lastWatched = System.currentTimeMillis()
                            )
                        )
                        inLibrary = true
                    }
                }
            }
        )
    }
    // Episode actions (1.2.0, R2): Play, or mark this episode
    // watched / unwatched — the library state, the rows' watched
    // markers and Continue Watching all follow (markEpisode).
    epActionFor?.let { n ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { epActionFor = null },
            containerColor = SurfaceDark,
            title = {
                Text(
                    "Episode $n",
                    color = Color.White,
                    fontSize = if (isTv) 24.sp else 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            epActionFor = null
                            playEpisode(n)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .then(if (isTv) Modifier.tvInitialFocus() else Modifier)
                            .tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) {
                        Text("Play episode $n", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            val wasWatched = n <= watchedEp
                            epActionFor = null
                            markEpisode(n, watched = !wasWatched)
                        },
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = SurfaceVariantDark,
                            contentColor = Color.White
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
                    TextButton(
                        onClick = { epActionFor = null },
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) {
                        Text("Cancel", color = Color.White, fontSize = 16.sp)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }
    // Manual pairing (1.1.9): "Find it on X" — the source's own
    // search, prefilled with AniList's names; the viewer's pick is
    // stored as the pairing and matching re-runs.
    pairingSource?.let { src ->
        PairingSearchDialog(
            isTv = isTv,
            source = src,
            media = m,
            db = db,
            onDismiss = { pairingSource = null },
            onPaired = {
                pairingSource = null
                pairTick++
            }
        )
    }
    }
}

/**
 * The Details content sheet (1.1.8): every LazyColumn item below
 * the header carries this opaque surface, edge to edge, so the
 * page reads as one designed surface — art hero on top, solid
 * sheet under it — and content NEVER sits on the backdrop wash.
 * On 1.1.7 the rows were white-at-6% fills over art that stayed
 * at 45% under the content; bright banner art bled straight
 * through them (the owner's Episodes/Sources photos). Apply
 * BEFORE the item's own padding so the surface is full-bleed;
 * the item's cards then inset inside it.
 */
private fun Modifier.detailsSheet(): Modifier = background(SurfaceDark)

/**
 * A stored failure reason, fit to show on a picker row — or null
 * when it isn't. [userReason] returns the bare exception class
 * name when the exception carried no message, and a raw class
 * name is never fit to show the viewer (1.1.7's Sources tab
 * literally displayed "NetworkOnMainThreadException"). Rows fall
 * back to plain words instead.
 */
private fun showableReason(reason: String): String? {
    val r = reason.trim()
    if (r.isEmpty()) return null
    val looksRaw = !r.contains(' ') &&
        (r.endsWith("Exception") || r.endsWith("Error") || r.contains('.'))
    return if (looksRaw) null else r
}

/** AniList status, in plain words for the stats row. */
private fun prettyStatus(s: String?): String = when (s?.uppercase()) {
    "RELEASING" -> "Releasing"
    "FINISHED" -> "Finished"
    "NOT_YET_RELEASED" -> "Not yet released"
    "CANCELLED" -> "Cancelled"
    else -> s?.replace("_", " ") ?: "—"
}

/** AniList format, in plain words for the stats row. */
private fun prettyFormat(f: String?): String = when (f?.uppercase()) {
    "TV" -> "TV"
    "TV_SHORT" -> "TV Short"
    "MOVIE" -> "Movie"
    "SPECIAL" -> "Special"
    "OVA" -> "OVA"
    "ONA" -> "ONA"
    "MUSIC" -> "Music"
    else -> f?.replace("_", " ") ?: "—"
}

/**
 * The Episodes stat's value (investigation #3): AniList's total
 * when it gives one. For a RELEASING title the total is usually
 * null — the owner's Black Clover Season 2 showed "—" while the
 * same screen's countdown already knew Episode 10 was next: the
 * airing schedule IS fetched (AniListApi selects
 * nextAiringEpisode { episode }), so episodes aired so far is
 * that number minus one and is shown as "N so far" instead of a
 * dash that claims nothing is known. Nothing aired yet and no
 * total: the dash stays — it is the honest value.
 */
internal fun episodesStatText(total: Int?, nextAiringEpisode: Int?): String = when {
    total != null -> total.toString()
    nextAiringEpisode != null && nextAiringEpisode > 1 -> "${nextAiringEpisode - 1} so far"
    else -> "—"
}

/**
 * The stats strip (1.1.5, Anilumos Details adoption): Status ·
 * Format · Year · Episodes (+ Duration when AniList gives one) as
 * labelled stats in one surface card under the header.
 */
@Composable
private fun StatsRow(m: Media, isTv: Boolean) {
    if (!isTv) {
        Box(modifier = Modifier.padding(top = 22.dp)) {
            PhoneStatsStrip(m)
        }
        return
    }
    val stats = mutableListOf<Pair<String, String>>()
    stats += "Status" to prettyStatus(m.status)
    stats += "Format" to prettyFormat(m.format)
    val yearText = when {
        m.seasonYear != null && !m.season.isNullOrBlank() ->
            "${m.season.lowercase().replaceFirstChar { it.uppercase() }} ${m.seasonYear}"
        m.seasonYear != null -> m.seasonYear.toString()
        else -> "—"
    }
    stats += "Year" to yearText
    stats += "Episodes" to episodesStatText(m.episodes, m.nextAiringEpisode?.episode)
    m.duration?.let { stats += "Duration" to "$it min" }
    Row(
        modifier = Modifier
            .padding(top = 22.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceVariantDark)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        for ((label, value) in stats) {
            Column {
                Text(label.uppercase(), color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(value, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

/**
 * The phone stats strip (1.11.0; wrap-to-fit since 1.12.0): the
 * same four/five stats as [StatsRow]'s TV card, in the same card.
 * 1.11.0 laid them out as weighted columns, and a long value in a
 * narrow column truncated — the owner's phone showed the season
 * as "Fall 2…". 1.12.0: each stat is intrinsic-width and the
 * strip is a FlowRow — a value always renders WHOLE (one line,
 * no ellipsis), and when the values need more room than the
 * phone's width the strip wraps to a second row instead of
 * cutting a value off.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PhoneStatsStrip(m: Media) {
    val yearText = when {
        m.seasonYear != null && !m.season.isNullOrBlank() ->
            "${m.season.lowercase().replaceFirstChar { it.uppercase() }} ${m.seasonYear}"
        m.seasonYear != null -> m.seasonYear.toString()
        else -> "—"
    }
    val stats = mutableListOf<Pair<String, String>>()
    stats += "Status" to prettyStatus(m.status)
    stats += "Format" to prettyFormat(m.format)
    stats += "Year" to yearText
    stats += "Episodes" to episodesStatText(m.episodes, m.nextAiringEpisode?.episode)
    m.duration?.let { stats += "Duration" to "$it min" }
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceVariantDark)
            .testTag("detailsStatsStrip")
            .padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        for ((label, value) in stats) {
            Column {
                Text(
                    label.uppercase(),
                    color = TextSecondary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    maxLines = 1
                )
                Text(
                    value,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
    }
}

/**
 * The phone Episodes empty state (1.11.0): when no source is
 * picked yet, the phone layout has no source strip above the
 * episodes, so this state carries the picker itself — an Auto
 * row and one row per source that has this anime, in the Sources
 * tab's card shape. Picking a row performs the same write the
 * Sources tab performs, via [onPick] ("auto" for Auto, otherwise
 * the source's id as a string). When no installed source has
 * this anime, only the heading and the body are shown.
 */
@Composable
internal fun PhoneEpisodesEmptyState(
    displayMatches: List<SourceMatch>,
    autoResolvedMatch: SourceMatch.Has?,
    pickChoice: String?,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasMatches = displayMatches.filterIsInstance<SourceMatch.Has>()
    val showRows = hasMatches.isNotEmpty() || autoResolvedMatch != null
    Column(modifier = modifier) {
        Text(
            "No source picked yet",
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            if (showRows) {
                "Pick a source for this anime and its episodes will appear here."
            } else {
                "Episodes will appear here once a source is picked for this anime — sources live in the Sources tab."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 6.dp)
        )
        if (showRows) {
            Spacer(modifier = Modifier.height(14.dp))
            PhonePickRow(
                title = "Auto",
                sub = if (autoResolvedMatch != null) {
                    "Plays from ${autoResolvedMatch.source.name} — the first source that has this anime"
                } else {
                    "The first source that has this anime"
                },
                selected = pickChoice == "auto",
                onClick = { onPick("auto") }
            )
            for (match in hasMatches) {
                Spacer(modifier = Modifier.height(10.dp))
                PhonePickRow(
                    title = match.source.name,
                    sub = "Installed source",
                    selected = pickChoice == match.source.id.toString(),
                    onClick = { onPick(match.source.id.toString()) }
                )
            }
            Text(
                "You can change the source for this anime any time in the Sources tab.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}

@Composable
private fun PhonePickRow(
    title: String,
    sub: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceVariantDark)
            .then(
                if (selected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                } else {
                    Modifier
                }
            )
            .clickable { onClick() }
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                sub,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 15.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Text(
            if (selected) "Selected" else "Pick",
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * The next-episode countdown (1.1.5): for a RELEASING title with
 * AniList airing data, "Episode N in D days H hrs M mins" against
 * the screen's minute-granularity clock. Absent for finished
 * titles and when AniList gives no airing time.
 */
@Composable
private fun CountdownLine(m: Media, nowSec: Long) {
    if (!m.status.equals("RELEASING", ignoreCase = true)) return
    val next = m.nextAiringEpisode ?: return
    val airingAt = next.airingAt ?: return
    val ep = next.episode ?: return
    val remain = airingAt - nowSec
    if (remain <= 0) return
    val days = remain / 86400
    val hrs = (remain % 86400) / 3600
    val mins = (remain % 3600) / 60
    val parts = mutableListOf<String>()
    if (days > 0) parts += "$days ${if (days == 1L) "day" else "days"}"
    if (hrs > 0 || days > 0) parts += "$hrs ${if (hrs == 1L) "hr" else "hrs"}"
    parts += "$mins ${if (mins == 1L) "min" else "mins"}"
    Text(
        "Episode $ep in ${parts.joinToString(" ")}",
        color = Color.White,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 14.dp)
    )
}

/**
 * A Details section title (1.1.8): PLAIN WHITE, per the owner's
 * accent discipline — section titles are not one of the accent's
 * four jobs (primary CTA, active tab, progress fill, focus), so
 * the shared violet SectionTitle is not used on this page. (This
 * supersedes DESIGN-V1's violet section titles here.)
 */
@Composable
private fun DetailsSectionTitle(text: String, isTv: Boolean, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Color.White,
        fontSize = if (isTv) 24.sp else 19.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
    )
}

/**
 * A small state pill on a Details row ("Selected", "Auto's pick",
 * "NEXT UP"). WHITE, not violet (accent discipline, 1.1.8): the
 * accent has exactly four jobs on this page — the primary CTA,
 * the active tab, progress fills and focus — and a state marker
 * is none of them. White on the dark card reads at TV distance
 * without spending the accent.
 */
@Composable
private fun DetailsTag(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        // One line, never wrapped (1.12.0): a state pill is a
        // pill — "NEXT UP" splitting across two lines broke
        // the shape on narrow phone rows.
        Text(
            text,
            color = MaterialTheme.colorScheme.onPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * The "Filler" pill on an episode row (1.7.0): the same pill
 * shape as [DetailsTag], but deliberately MUTED — a dark
 * surface-variant fill with grey text, never the accent and
 * never the white state pill. Filler is a quiet heads-up, not
 * a state the viewer acted on, and the accent has its four
 * jobs already. Plain Box + Text: no click, no focus — the
 * row's two sibling stops are unchanged by its presence.
 */
@Composable
private fun DetailsFillerTag(insetStart: Boolean = true) {
    // The 6dp start inset (1.12.0: now optional) was designed
    // for the tag's place in the episode row's outer Row, where
    // it separates the pill from the title column. The phone
    // tag row inside the title column (1.12.0) spaces its tags
    // itself, so it passes insetStart = false — with the inset
    // kept, a Filler-first row would sit 6dp off the title's
    // left edge.
    Box(
        modifier = Modifier
            .padding(start = if (insetStart) 6.dp else 0.dp)
            .clip(RoundedCornerShape(50))
            .background(SurfaceVariantDark)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text("Filler", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * One segment of the Details tab bar (1.1.8; focus behaviour
 * rebuilt in investigation #3). An equal-width, full-height D-pad
 * target inside the segmented container — accent-filled when
 * selected, plain when not.
 *
 * Two shipped defects are fixed here, both convicted from this
 * function's own modifier chain:
 *  1. THE FOCUS VISUAL WAS DEAD. The chain ran
 *     `.clickable{}.tvFocus(...)` — clickable is OUTER, so the
 *     focus target it creates sits OUTSIDE (before) tvFocus's
 *     onFocusChanged in the same modifier chain, and focus events
 *     dispatch from a target outward through the elements that
 *     WRAP it: an observer placed inside the target never fires.
 *     tvFocus's own doc states the pairing it needs ("the focus
 *     state is read from the focusable child"), and every working
 *     call site honours it — TvChip puts tvFocus BEFORE clickable;
 *     Material Buttons carry their focusable in a child node.
 *     Only this Box inverted it, so the ring + scale never
 *     rendered and the viewer could not see where he was.
 *  2. SWITCHING WAS CLICK-ONLY. Nothing switched the tab on
 *     focus (the file contained no onFocusChanged at all), so
 *     D-padding across Overview/Episodes/Sources/Related changed
 *     nothing until OK — against the TV convention the owner
 *     navigates by (Crunchyroll/Aniyomi TV switch as you move).
 *
 * Now: tvFocus precedes clickable (the TvChip order); focus
 * landing on a segment SELECTS it on TV (OK remains as a no-op
 * confirmation); and the focused ring is white on the selected
 * (accent-filled) segment, accent on an unselected one — so
 * "I am resting here" and "this tab is open" are two different,
 * both-visible facts.
 */
@Composable
internal fun DetailsTabButton(
    label: String,
    selected: Boolean,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .height(if (isTv) 52.dp else 44.dp)
            .tvFocus(isTv, shape, focusedScale = 1.04f)
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .onFocusChanged { state ->
                focused = state.isFocused
                if (isTv && state.isFocused) onClick()
            }
            .clickable { onClick() }
            .then(
                if (isTv && focused) {
                    Modifier.border(
                        3.dp,
                        if (selected) Color.White else MaterialTheme.colorScheme.primary,
                        shape
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
            fontSize = if (isTv) 17.sp else 15.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * The Episodes range rail (1.1.8 as the two-pane's left column;
 * restructured 2026-12-02, Details lag investigation): the
 * ranges of 50 as entries — selected bright white, the rest
 * grey — now a horizontal strip item above the episode rows,
 * because the rows are individual LazyColumn items and a
 * vertical rail cannot sit beside lazy items in one column.
 * Entry styling is the old rail's, unchanged.
 *
 * One in-passing correction: the old rail chained
 * `.clickable{}.tvRowFocus(...)` — the focus observer INSIDE
 * the focus target, the inversion investigation #3 convicted
 * on the tab bar, so the rail's ring could never render (its
 * selection colours still showed, which is why nobody flagged
 * the rail itself). Here tvRowFocus precedes clickable — the
 * order every working call site uses.
 */
@Composable
internal fun EpisodeRangeRail(
    ranges: List<Pair<Int, Int>>,
    activeIndex: Int,
    isTv: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(ranges.size) { ci ->
            val (first, last) = ranges[ci]
            val rangeSelected = ci == activeIndex
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                    .clickable { onSelect(ci) }
                    .padding(horizontal = 14.dp, vertical = 13.dp)
            ) {
                Text(
                    "$first – $last",
                    color = if (rangeSelected) Color.White else TextSecondary,
                    fontSize = 16.sp,
                    fontWeight = if (rangeSelected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

/**
 * One episode row of the Details Episodes tab (extracted from
 * the two-pane block in the lag restructure, 2026-12-02 — the
 * seam the recycling census test composes, the same pattern as
 * BrowseBody / PlayerRootBox). The row's shape is the 1.1.8
 * study spec, unchanged: a 16:9 thumbnail slot that is ALWAYS
 * present, a bold "E# - Title" line, a two-line grey synopsis
 * where the SOURCE provides a real one, the progress bar
 * pinned to the thumbnail's bottom edge, the watched marker
 * and duration chip on the art, and the watched / left-at
 * state in the row. A row AniList lists but the selected
 * source lacks stays visible and says so, dimmed, with no
 * click — the list never silently shrinks to one source.
 */
/**
 * The designed placeholder for an episode with no thumbnail of
 * its own (1.8.0): the slot is ALWAYS present at 16:9, so what
 * fills it must read as a design, not as a missing image. When
 * the show's cover art exists it fills the slot — requested at
 * the same sized 300x168 as a real thumbnail, so Coil decodes
 * it once and every placeholder row reuses the cached bitmap
 * (no per-row heavy decode; the lag history in the row comments
 * is real) — darkened under a scrim, with the episode number
 * set over it as a deliberate label. With no cover either, the
 * slot keeps its surface-variant block and the number is set
 * larger and brighter than the old faint "EP n" ghost text.
 * Shared by both Details row shapes and by SourceDetails'
 * SourceEpisodeRow (same package), so every episode surface
 * placeholders identically.
 */
@Composable
internal fun EpisodeThumbnailPlaceholder(
    epNum: Int,
    coverUrl: String?,
    isTv: Boolean
) {
    if (!coverUrl.isNullOrBlank()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = coil.request.ImageRequest.Builder(
                    androidx.compose.ui.platform.LocalContext.current
                ).data(coverUrl).size(300, 168).crossfade(false).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f))
            )
            Text(
                "EP $epNum",
                color = Color.White,
                fontSize = if (isTv) 17.sp else 15.sp,
                fontWeight = FontWeight.Bold
            )
        }
    } else {
        Text(
            "EP $epNum",
            color = TextSecondary,
            fontSize = if (isTv) 17.sp else 15.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun DetailsEpisodeRow(
    aep: com.xanyme.app.data.AnchoredEpisode,
    isTv: Boolean,
    coverUrl: String? = null,
    watchedEp: Int,
    prog: com.xanyme.app.data.WatchProgress?,
    showDurationMins: Int?,
    sourceName: String,
    isFiller: Boolean = false,
    isJumpTarget: Boolean,
    onJumpTargetReady: () -> Unit,
    onPlay: (Int) -> Unit,
    onActions: (Int) -> Unit,
    onToggleWatched: (Int) -> Unit
) {
    val epNum = aep.number
    val sep = aep.sourceEpisode
    if (sep == null) {
        // On AniList's list but NOT on the selected source
        // (1.1.9 anchor): the row stays visible and says so —
        // the list never silently shrinks to what one source
        // carries. Not focusable, not clickable: there is
        // nothing to play from this source for it.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .alpha(0.62f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(if (isTv) 150.dp else 112.dp)
                    .height(if (isTv) 84.dp else 63.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceVariantDark),
                contentAlignment = Alignment.Center
            ) {
                if (!aep.thumbnail.isNullOrBlank()) {
                    AsyncImage(
                        // Sized request (investigation #3, lag): a bare URL
                        // here decoded the thumbnail full-size (AniList
                        // stills run 640px+) into a 150x84dp slot, per row,
                        // during D-pad scroll. 2x the slot is plenty.
                        model = coil.request.ImageRequest.Builder(
                            androidx.compose.ui.platform.LocalContext.current
                        ).data(aep.thumbnail).size(300, 168).crossfade(false).build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    EpisodeThumbnailPlaceholder(epNum, coverUrl, isTv)
                }
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                val aniTitle = aep.anilistTitle?.trim()
                Text(
                    if (!aniTitle.isNullOrBlank()) "E$epNum - $aniTitle" else "Episode $epNum",
                    color = TextSecondary,
                    fontSize = if (isTv) 17.sp else 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Not on $sourceName",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
            // Filler is a fact about the EPISODE, not about this
            // source's coverage of it — the label shows on the
            // unavailable row too.
            if (isFiller) {
                DetailsFillerTag()
            }
        }
        return
    }
    val isNext = epNum == watchedEp + 1
    val rowFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    // Go-to-episode landing: once the jump target's row is
    // composed (its range made active and the list scrolled to
    // it first), focus moves to it and the target clears.
    if (isJumpTarget) {
        LaunchedEffect(isJumpTarget) {
            runCatching { rowFocus.requestFocus() }
            onJumpTargetReady()
        }
    }
    // FOCUS STRUCTURE (1.6.0 restructure — the InstalledSources
    // sibling-stop pattern, mirrored on SourceDetails): the
    // container Row takes NO click and NO focus. Inside it are
    // TWO SIBLING stops: (1) the content stop — thumbnail,
    // titles, markers and tags; OK plays exactly as before,
    // Menu/long-OK opens the actions dialog (kept as a
    // courtesy), and the go-to-episode jump target's
    // FocusRequester lives here — and (2) the watched toggle
    // (DetailsWatchedToggle) at the trailing side, reached by
    // pressing Right from the content stop. Pre-1.6.0 the whole
    // row was the single clickable stop and mark
    // watched/unwatched lived ONLY behind that dialog, because
    // a focusable inside the clickable row recreates the focus
    // trap; siblings are the cure, not nesting. tvRowFocus sits
    // on the container as an observer only (rings the whole row
    // while either stop holds focus). Focus travel is spatial
    // and column-preserving: Right/Left move between a row's
    // two stops; Up/Down from the content stop lands on the
    // adjacent row's content stop, and from the toggle on the
    // adjacent row's toggle — each column walks rows in order.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .tvRowFocus(isTv, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
      Row(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(8.dp))
            .focusRequester(rowFocus)
            // Episode actions (1.2.0, R2): the remote Menu key,
            // or a long-press of OK, opens this episode's
            // actions (Play / Mark watched).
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
                    onActions(epNum)
                    true
                } else {
                    false
                }
            }
            .clickable { onPlay(epNum) }
            .padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        // 16:9 thumbnail: AniList's still when it has one, else
        // the source's own preview image, else a clean "EP n"
        // placeholder block — the slot is ALWAYS present (on
        // 1.1.7 it existed only when a URL did, so whole shows
        // collapsed to bare text bars). The anchor already
        // merged the two sources of art.
        val thumb = aep.thumbnail
        Box(
            modifier = Modifier
                .width(if (isTv) 150.dp else 112.dp)
                .height(if (isTv) 84.dp else 63.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceVariantDark),
            contentAlignment = Alignment.Center
        ) {
            if (!thumb.isNullOrBlank()) {
                AsyncImage(
                    // Sized request (investigation #3, lag): see the
                    // unavailable-row twin above — full-size decodes
                    // per row were the episodes pane's scroll cost.
                    model = coil.request.ImageRequest.Builder(
                        androidx.compose.ui.platform.LocalContext.current
                    ).data(thumb).size(300, 168).crossfade(false).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                EpisodeThumbnailPlaceholder(epNum, coverUrl, isTv)
            }
            // Watched marker on the art.
            if (epNum <= watchedEp && watchedEp > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text("✓", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            // Duration chip, bottom-right — only where data
            // provides one: the exact runtime of an episode
            // already started (its saved WatchProgress duration),
            // else AniList's per-episode duration for the show.
            val chipMins = prog?.durationMs?.takeIf { it > 0 }?.let { maxOf(1L, it / 60000) }
                ?: showDurationMins?.takeIf { it > 0 }?.toLong()
            if (chipMins != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("${chipMins}m", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            // Progress pinned to the thumbnail's bottom edge.
            if (prog != null && prog.positionMs > 0 && prog.durationMs > 0) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { (prog.positionMs.toFloat() / prog.durationMs.toFloat()).coerceIn(0f, 1f) },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.Black.copy(alpha = 0.5f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                )
            }
        }
        // Narrower gap on phone (1.12.0): the title column
        // needs the room more than the gap does.
        Spacer(modifier = Modifier.width(if (isTv) 16.dp else 12.dp))
        Column(modifier = Modifier.weight(1f)) {
            // Phone tags (1.12.0): on the phone the EXTRA /
            // NEXT UP / Filler pills live HERE, in a small row
            // directly above the title — in the outer Row they
            // squeezed the title column until real titles
            // truncated to a few letters. On TV they stay in
            // the outer Row exactly as shipped (below).
            if (!isTv && (aep.isExtra || isNext || isFiller)) {
                Row(
                    modifier = Modifier.padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (aep.isExtra) {
                        DetailsTag("EXTRA")
                    }
                    if (isNext) {
                        DetailsTag("NEXT UP")
                    }
                    if (isFiller) {
                        DetailsFillerTag(insetStart = false)
                    }
                }
            }
            // Bold "E# - Title" (study spec): the real title is
            // AniList's first, then the source's own episode
            // name; a title-less episode reads "Episode n".
            val aniTitle = aep.anilistTitle?.trim()
            val srcName = sep.name.trim()
            val epTitle = aniTitle?.takeIf { it.isNotBlank() }
                ?: srcName.takeIf { it.isNotBlank() && !it.equals("Episode $epNum", ignoreCase = true) }
            Text(
                if (epTitle != null) "E$epNum - $epTitle" else "Episode $epNum",
                color = Color.White,
                fontSize = if (isTv) 17.sp else 16.sp,
                fontWeight = FontWeight.Bold,
                // Two lines on phone (1.12.0): with the tags
                // moved above, a long title wraps instead of
                // truncating. TV keeps its single line.
                maxLines = if (isTv) 1 else 2,
                overflow = TextOverflow.Ellipsis
            )
            // Two-line grey synopsis — only when the SOURCE
            // provides one for this episode (AniList has no
            // per-episode synopsis field; an invented one would
            // be a fabrication).
            val epSummary = sep.summary?.trim()
            if (!epSummary.isNullOrBlank()) {
                Text(
                    epSummary,
                    color = TextSecondary,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
            if (prog != null && prog.positionMs > 0 && prog.durationMs > 0) {
                val leftSec = (prog.positionMs / 1000).toInt()
                Text(
                    "Left at ${leftSec / 60}:${"%02d".format(leftSec % 60)}",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
        // TV tags (1.12.0): the pills stay in the outer Row on
        // TV, exactly as shipped; on phone they moved into the
        // title column above (see the column's tag row).
        if (isTv) {
            if (aep.isExtra) {
                DetailsTag("EXTRA")
            }
            if (isNext) {
                DetailsTag("NEXT UP")
            }
            if (isFiller) {
                DetailsFillerTag()
            }
        }
      }
      DetailsWatchedToggle(
          isWatched = watchedEp > 0 && epNum <= watchedEp,
          isTv = isTv,
          onToggle = { onToggleWatched(epNum) }
      )
    }
}

/**
 * The episode row's visible watched toggle (1.6.0): its OWN
 * focus stop, a SIBLING of the row's content stop — never
 * nested inside the clickable content (that nesting is the
 * focus trap the gates assert against). It reflects the same
 * watched state the thumbnail's ✓ marker reads
 * (`watchedEp > 0 && epNum <= watchedEp` at the call site, so
 * the two can never disagree): watched shows a filled primary
 * pill with a check glyph and the "Mark unwatched" action
 * label; unwatched shows a muted outline pill with an eye
 * glyph and "Mark watched". Pressing it calls the screen's
 * shared markEpisode — the exact function the Menu/long-press
 * dialog's mark action calls — so the toggle and the dialog
 * can never fork. (The unavailable row above — an episode
 * AniList lists but the selected source lacks — keeps no
 * toggle and no focus, exactly as before: there is no row
 * action of any kind on it.)
 */
@Composable
internal fun DetailsWatchedToggle(
    isWatched: Boolean,
    isTv: Boolean,
    onToggle: () -> Unit
) {
    // Compact on phone (1.12.0): 38dp tall, a 16dp glyph, a
    // 13sp label and tighter side padding — the full TV pill
    // (44/18/14) ate the phone row's width and starved the
    // title beside it. TV keeps its shipped size untouched.
    val toggleHeight = if (isTv) 44.dp else 38.dp
    val toggleIcon = if (isTv) 18.dp else 16.dp
    val toggleLabel = if (isTv) 14.sp else 13.sp
    val togglePadding = if (isTv) {
        ButtonDefaults.ContentPadding
    } else {
        androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp)
    }
    if (isWatched) {
        Button(
            onClick = onToggle,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            shape = RoundedCornerShape(24.dp),
            contentPadding = togglePadding,
            modifier = Modifier
                .padding(start = 12.dp)
                .height(toggleHeight)
                .tvFocus(isTv, RoundedCornerShape(24.dp))
        ) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                modifier = Modifier.size(toggleIcon)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Mark unwatched", fontSize = toggleLabel, fontWeight = FontWeight.Bold)
        }
    } else {
        OutlinedButton(
            onClick = onToggle,
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = SurfaceVariantDark,
                contentColor = Color.White
            ),
            shape = RoundedCornerShape(24.dp),
            contentPadding = togglePadding,
            modifier = Modifier
                .padding(start = 12.dp)
                .height(toggleHeight)
                .tvFocus(isTv, RoundedCornerShape(24.dp))
        ) {
            Icon(
                Icons.Filled.Visibility,
                contentDescription = null,
                modifier = Modifier.size(toggleIcon)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Mark watched", fontSize = toggleLabel, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * One card of the Episodes source strip (1.1.9): the source's
 * name, its coverage of this show in one line ("9 of 12
 * episodes" for a match, "Couldn't find it on X" for an honest
 * non-match), and a second small line when there's more to say
 * (the source's own title for the show, or "Paired by you"). The
 * selected card carries the accent border — the active-tab job.
 * An unmatched card carries its "Find it on X" action instead of
 * a pick action.
 */
@Composable
private fun SourceStripCard(
    name: String,
    line1: String,
    line2: String?,
    selected: Boolean,
    isTv: Boolean,
    onClick: (() -> Unit)?,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            // Width (1.12.0): TV keeps its fixed 250dp in the
            // strip's LazyRow. On phone the strip is now a
            // full-width stacked Column, so the card fills the
            // width its container gives it instead of the old
            // fixed 210dp that left the row half-empty. (This
            // strip is the card's only caller.)
            .then(if (isTv) Modifier.width(250.dp) else Modifier.fillMaxWidth())
            .clip(shape)
            .background(SurfaceVariantDark)
            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .then(
                if (onClick != null) {
                    Modifier.tvRowFocus(isTv, shape).clickable { onClick() }
                } else {
                    Modifier
                }
            )
            .padding(14.dp)
    ) {
        Text(
            name,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            line1,
            color = TextSecondary,
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 3.dp)
        )
        if (line2 != null) {
            Text(
                line2,
                color = TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        if (actionLabel != null && onAction != null) {
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SurfaceDark,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .padding(top = 8.dp)
                    .height(40.dp)
                    .tvFocus(isTv, RoundedCornerShape(24.dp))
            ) { Text(actionLabel, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        }
        if (selected) {
            Text(
                "Selected",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}
