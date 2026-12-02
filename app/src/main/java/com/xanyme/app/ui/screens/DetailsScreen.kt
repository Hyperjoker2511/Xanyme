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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.xanyme.app.data.LibraryEntry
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
import com.xanyme.app.ui.theme.Accent
import com.xanyme.app.ui.theme.AccentDarkText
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
        val paired: Boolean = false
    ) : SourceMatch

    data class NoMatch(override val source: AnimeCatalogueSource) : SourceMatch
    data class Errored(override val source: AnimeCatalogueSource, val reason: String) : SourceMatch
    data class HealthFailed(override val source: AnimeCatalogueSource, val reason: String) : SourceMatch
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
    var tab by remember { mutableStateOf(0) }
    // Episode range chunk state (1.1.7): which 50-episode block the
    // Episodes tab shows (-1 = the block holding the next unwatched
    // episode), and the jump-to-episode field's text.
    var epRangeIdx by remember { mutableStateOf(-1) }
    var jumpText by remember { mutableStateOf("") }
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
    val sidePad = if (isTv) 48.dp else 16.dp

    // The per-source matching pass, shared by the page load and by
    // pairing changes (a pair / re-pair / unpair re-runs ONLY this,
    // not the whole page load).
    suspend fun runMatching(mm: Media) {
        val sources = LoadedExtensions.all()
        matches = sources.map { source ->
            when (val st = SourceHealth.statusOf(source.id)) {
                is SourceStatus.Failed -> SourceMatch.HealthFailed(source, st.reason)
                else -> SourceMatch.Checking(source)
            }
        }
        for (source in sources) {
            val health = SourceHealth.statusOf(source.id)
            if (health is SourceStatus.Failed || health is SourceStatus.Testing) continue
            val result: SourceMatch =
                when (val out = com.xanyme.app.data.TitleMatcher.match(source, mm, db)) {
                    is com.xanyme.app.data.TitleMatcher.Outcome.Found ->
                        SourceMatch.Has(source, out.anime, out.episodes, paired = out.paired)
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
            CircularProgressIndicator(color = Accent)
        }
        return
    }
    if (error || media == null) {
        ErrorView("Couldn't load this anime.") { retryTick++ }
        return
    }
    val m = media!!

    // A source that failed its health check since matching shows its
    // real reason in the picker instead of stale match state.
    val displayMatches = matches.map { match ->
        val st = healthStatuses[match.source.id]
        if (st is SourceStatus.Failed && match !is SourceMatch.HealthFailed) {
            SourceMatch.HealthFailed(match.source, st.reason)
        } else {
            match
        }
    }
    // The effective source — what the episode list shows and Play
    // uses, derived ONLY from the user's choice:
    //  - manual pick: exactly that source, no substitution;
    //  - Auto: the first source (in match order) that returned
    //    episodes for this title — a source that fails to return
    //    episodes is skipped, which is Auto's failover;
    //  - no pick yet: no effective source, and Play takes him to the
    //    picker instead of choosing for him.
    val hasList = displayMatches.filterIsInstance<SourceMatch.Has>()
    val selected = when {
        pickChoice == null -> null
        pickChoice == "auto" -> hasList.firstOrNull()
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
    val streamEps: Map<Int, com.xanyme.app.data.StreamingEpisode> = remember(m.streamingEpisodes) {
        val out = mutableMapOf<Int, com.xanyme.app.data.StreamingEpisode>()
        val numRe = Regex("""^Episode\s+(\d+)\s*(?:[-:–—]\s*)?(.*)$""", RegexOption.IGNORE_CASE)
        m.streamingEpisodes.orEmpty().forEachIndexed { idx, se ->
            val raw = se.title?.trim().orEmpty()
            val match = numRe.matchEntire(raw)
            val num = match?.groupValues?.get(1)?.toIntOrNull() ?: (idx + 1)
            val clean = match?.groupValues?.get(2)?.trim()?.takeIf { it.isNotBlank() }
                ?: raw.takeIf { it.isNotBlank() && !it.equals("Episode $num", ignoreCase = true) }
            if (!out.containsKey(num)) {
                out[num] = com.xanyme.app.data.StreamingEpisode(title = clean, thumbnail = se.thumbnail)
            }
        }
        out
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
        anchoredEps.chunked(50)
    // How many of the anchored episodes the selected source
    // actually has — the coverage the strip and headers speak
    // ("9 of 12 episodes"). Extras don't count toward it.
    val matchedCount = anchoredEps.count { it.sourceEpisode != null && !it.isExtra }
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
    }

    // Jump-to-episode: once the target's range is active, scroll
    // the two-pane block into view (on this tab the items are:
    // header, actions, tabs, episodes header, jump row, pane —
    // the pane is index 5 whenever the jump row exists, and the
    // jump row only exists on multi-range shows, which are the
    // only shows a jump can target). The target row itself takes
    // focus and clears [pendingJumpEp] once composed.
    var pendingJumpEp by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(pendingJumpEp, activeChunkIdx) {
        val n = pendingJumpEp ?: return@LaunchedEffect
        if (activeChunk.any { it.number == n }) {
            listState.animateScrollToItem(5)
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
        } else if (!SourceHealth.hasWorkingSource()) {
            // No working source exists (none installed, or every
            // installed source failed its check): route to Sources
            // with the start-here guidance instead of ending on a
            // bare player error.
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

    Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
        // Full Bleed backdrop (DESIGN-V1 Details): the show's art as a
        // blurred, faded wash behind the HEADER — the cover requested
        // tiny (96x54) and stretched, which reads as blur on the box.
        // 1.1.8: the scrims are stronger and the wash dies out by
        // mid-screen, because everything below the header now sits
        // on the opaque content sheet (see detailsSheet) — on 1.1.7
        // the art stayed at 45% under the tab content and bled
        // through the translucent rows, which is half of why the
        // owner called the page "very bad".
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
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        // Poster + titles — the poster sits over the backdrop wash,
        // large, corner 20, with a real shadow (DESIGN-V1 Details).
        item {
            Column(modifier = Modifier.padding(start = sidePad, end = sidePad, top = 32.dp)) {
            Row {
                Column {
                    AsyncImage(
                        model = m.coverUrl(),
                        contentDescription = m.titleText(),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(if (isTv) 180.dp else 140.dp)
                            .height(if (isTv) 270.dp else 210.dp)
                            .shadow(24.dp, RoundedCornerShape(20.dp))
                            .clip(RoundedCornerShape(20.dp))
                            .background(SurfaceVariantDark)
                            .combinedClickable(
                                onClick = {},
                                onLongClick = { posterActionsOpen = true }
                            )
                    )
                    // "Your progress — X of Y" slim bar under the poster.
                    val totalEps = m.episodes ?: 0
                    if (watchedEp > 0 && totalEps > 0) {
                        Text(
                            "Your progress — $watchedEp of $totalEps",
                            color = TextSecondary,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(top = 14.dp).width(if (isTv) 180.dp else 140.dp)
                        )
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { watchedEp.toFloat() / totalEps },
                            color = Accent,
                            trackColor = SurfaceVariantDark,
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .width(if (isTv) 180.dp else 140.dp)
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
                    Text(m.titleText(), color = Color.White, fontSize = if (isTv) 48.sp else 24.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
                    val romaji = m.title?.romaji
                    if (!romaji.isNullOrBlank() && romaji != m.titleText()) {
                        Text(romaji, color = TextSecondary, fontSize = if (isTv) 18.sp else 15.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            // Stats row + next-episode countdown (1.1.5, Anilumos
            // Details adoption): Status · Format · Year · Episodes
            // (+ Duration) as labelled stats under the header, and a
            // live countdown for releasing titles.
            StatsRow(m)
            CountdownLine(m, nowSec)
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
        // Actions
        item {
            val nextEp = (watchedEp + 1).coerceAtLeast(1)
            Row(
                modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 24.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Button(
                    onClick = { playEpisode(nextEp) },
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = AccentDarkText),
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier
                        .height(56.dp)
                        .then(if (isTv) Modifier.tvInitialFocus() else Modifier)
                        .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.05f)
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
                    Text(playLabel, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceVariantDark),
                    onClick = {
                        scope.launch {
                            if (inLibrary) {
                                db.library().delete(mediaId)
                                inLibrary = false
                            } else {
                                db.library().upsert(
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
                modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 26.dp)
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
                val autoResolved = hasList.firstOrNull()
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
                                Modifier.border(2.dp, Accent, RoundedCornerShape(16.dp))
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .detailsSheet()
                        .padding(horizontal = sidePad, vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceVariantDark)
                        .tvRowFocus(isTv, RoundedCornerShape(16.dp))
                        .then(
                            if (isSelected) {
                                Modifier.border(2.dp, Accent, RoundedCornerShape(16.dp))
                            } else {
                                Modifier
                            }
                        )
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
                        // Pairing controls (1.1.9): a paired source
                        // says so and can be re-paired or unpaired
                        // from this same card; an unmatched source
                        // offers "Find it on X" — offered on
                        // failure only, never forced.
                        if (match is SourceMatch.Has && match.paired) {
                            Text(
                                "Paired by you",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            Row(
                                modifier = Modifier.padding(top = 8.dp),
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
                                    .padding(top = 8.dp)
                                    .height(44.dp)
                                    .tvFocus(isTv, RoundedCornerShape(24.dp))
                            ) { Text("Find it on ${match.source.name}", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                    if (isSelected) {
                        DetailsTag("Selected")
                    }
                    if (pickChoice == "auto" && selected?.source?.id == match.source.id) {
                        DetailsTag("Auto's pick")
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
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            val autoResolved = hasList.firstOrNull()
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
                        items(displayMatches, key = { it.source.id }) { match ->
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
                    Row(
                        modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 12.dp),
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
                                focusedBorderColor = Accent,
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
                }
            }
            item {
                // Episodes two-pane (owner ruling, 1.1.8 — the
                // Crunchyroll study's lead adoption): a range RAIL
                // on the left (the ranges of 50 as plain text
                // entries — selected bright white, the rest grey,
                // one D-pad column) and the episode rows on the
                // right. Rows follow the study's spec: a 16:9
                // thumbnail with a duration chip where data
                // provides one, a bold "E# - Title" line, a
                // two-line grey synopsis where the source provides
                // a real one, the progress bar pinned to the
                // thumbnail's bottom edge, and the watched /
                // left-at state in the row. Rows sit directly on
                // the sheet, separated by hairlines and space
                // rather than boxes — the sheet is the solid
                // surface, so art never bleeds through (the
                // owner's photo-2 complaint), and focus is the
                // shared tvRowFocus ring + lift.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .detailsSheet()
                        .padding(start = sidePad, end = sidePad, top = 8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    if (epChunks.size > 1) {
                        Column(modifier = Modifier.width(if (isTv) 168.dp else 124.dp)) {
                            epChunks.indices.forEach { ci ->
                                val first = epChunks[ci].first().number
                                val last = epChunks[ci].last().number
                                val rangeSelected = ci == activeChunkIdx
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { epRangeIdx = ci }
                                        .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 14.dp, vertical = 13.dp)
                                ) {
                                    Text(
                                        "$first – $last",
                                        color = if (rangeSelected) Color.White else TextSecondary,
                                        fontSize = 16.sp,
                                        fontWeight = if (rangeSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(20.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        activeChunk.forEachIndexed { rowIdx, aep ->
                            val epNum = aep.number
                            val sep = aep.sourceEpisode
                            val isNext = epNum == watchedEp + 1
                            val prog = epProgress[epNum]
                            if (sep == null) {
                                // On AniList's list but NOT on the
                                // selected source (1.1.9 anchor): the
                                // row stays visible and says so — the
                                // list never silently shrinks to what
                                // one source carries. Not focusable,
                                // not clickable: there is nothing to
                                // play from this source for it.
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
                                                model = aep.thumbnail,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(
                                                "EP $epNum",
                                                color = com.xanyme.app.ui.theme.TextFaint,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold
                                            )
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
                                            "Not on ${selected.source.name}",
                                            color = TextSecondary,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(top = 3.dp)
                                        )
                                    }
                                }
                            } else {
                            val rowFocus = remember { androidx.compose.ui.focus.FocusRequester() }
                            // Go-to-episode landing: once the jump
                            // target's row is composed (its range
                            // made active first), focus moves to it.
                            if (pendingJumpEp == epNum) {
                                LaunchedEffect(pendingJumpEp) {
                                    runCatching { rowFocus.requestFocus() }
                                    pendingJumpEp = null
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .tvRowFocus(isTv, RoundedCornerShape(14.dp))
                                    .focusRequester(rowFocus)
                                    .clickable { playEpisode(epNum) }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 16:9 thumbnail: AniList's still
                                // when it has one, else the source's
                                // own preview image, else a clean
                                // "EP n" placeholder block — the slot
                                // is ALWAYS present (on 1.1.7 it
                                // existed only when a URL did, so
                                // whole shows collapsed to bare text
                                // bars). The anchor already merged
                                // the two sources of art.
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
                                            model = thumb,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            "EP $epNum",
                                            color = com.xanyme.app.ui.theme.TextFaint,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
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
                                    // Duration chip, bottom-right —
                                    // only where data provides one:
                                    // the exact runtime of an episode
                                    // already started (its saved
                                    // WatchProgress duration), else
                                    // AniList's per-episode duration
                                    // for the show.
                                    val chipMins = prog?.durationMs?.takeIf { it > 0 }?.let { maxOf(1L, it / 60000) }
                                        ?: m.duration?.takeIf { it > 0 }?.toLong()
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
                                    // Progress pinned to the
                                    // thumbnail's bottom edge.
                                    if (prog != null && prog.positionMs > 0 && prog.durationMs > 0) {
                                        androidx.compose.material3.LinearProgressIndicator(
                                            progress = { (prog.positionMs.toFloat() / prog.durationMs.toFloat()).coerceIn(0f, 1f) },
                                            color = Accent,
                                            trackColor = Color.Black.copy(alpha = 0.5f),
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .fillMaxWidth()
                                                .height(4.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    // Bold "E# - Title" (study
                                    // spec): the real title is
                                    // AniList's first, then the
                                    // source's own episode name; a
                                    // title-less episode reads
                                    // "Episode n".
                                    val aniTitle = aep.anilistTitle?.trim()
                                    val srcName = sep.name.trim()
                                    val epTitle = aniTitle?.takeIf { it.isNotBlank() }
                                        ?: srcName.takeIf { it.isNotBlank() && !it.equals("Episode $epNum", ignoreCase = true) }
                                    Text(
                                        if (epTitle != null) "E$epNum - $epTitle" else "Episode $epNum",
                                        color = Color.White,
                                        fontSize = if (isTv) 17.sp else 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    // Two-line grey synopsis — only
                                    // when the SOURCE provides one
                                    // for this episode (AniList has
                                    // no per-episode synopsis field;
                                    // an invented one would be a
                                    // fabrication).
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
                                if (aep.isExtra) {
                                    DetailsTag("EXTRA")
                                }
                                if (isNext) {
                                    DetailsTag("NEXT UP")
                                }
                            }
                            }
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
                }
            }
        } else {
            item {
                Text(
                    "Episodes appear here once a source is picked for this anime — pick one in the strip above.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth().detailsSheet().padding(start = sidePad, end = sidePad, top = 8.dp)
                )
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
                        db.library().delete(mediaId)
                        inLibrary = false
                    } else {
                        db.library().upsert(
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
 * The stats strip (1.1.5, Anilumos Details adoption): Status ·
 * Format · Year · Episodes (+ Duration when AniList gives one) as
 * labelled stats in one surface card under the header.
 */
@Composable
private fun StatsRow(m: Media) {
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
    stats += "Episodes" to (m.episodes?.toString() ?: "—")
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
        Text(text, color = AccentDarkText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * One segment of the Details tab bar (1.1.8): an equal-width,
 * full-height D-pad target inside the segmented container —
 * accent-filled when selected, plain when not, focus ring via
 * tvFocus. (Pre-1.1.8 these were two different button shapes —
 * a filled pill beside outline pills — sized by their labels.)
 */
@Composable
private fun DetailsTabButton(
    label: String,
    selected: Boolean,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(if (isTv) 52.dp else 44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) Accent else Color.Transparent)
            .clickable { onClick() }
            .tvFocus(isTv, RoundedCornerShape(22.dp), focusedScale = 1.04f),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) AccentDarkText else Color.White,
            fontSize = if (isTv) 17.sp else 15.sp,
            fontWeight = FontWeight.Bold
        )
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
            .width(if (isTv) 250.dp else 210.dp)
            .clip(shape)
            .background(SurfaceVariantDark)
            .then(if (selected) Modifier.border(2.dp, Accent, shape) else Modifier)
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
                color = Accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}
