package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import com.xanyme.app.data.userReason
import com.xanyme.app.ui.components.ErrorView
import com.xanyme.app.ui.components.PosterActionsDialog
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.theme.Accent
import com.xanyme.app.ui.theme.AccentDarkText
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.SurfaceFill
import com.xanyme.app.ui.theme.SurfaceFillRaised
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
        val episodes: List<SEpisode>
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
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val autoRowFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val healthStatuses by SourceHealth.statuses.collectAsState()
    val scope = rememberCoroutineScope()
    val sidePad = if (isTv) 48.dp else 16.dp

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

        // Match every installed source against this title (plan Step 1).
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
            val result: SourceMatch = try {
                val shows = ExtensionBridge.search(source, m.titleText())
                    .ifEmpty {
                        val romaji = m.title?.romaji
                        if (!romaji.isNullOrBlank() && romaji != m.titleText()) {
                            ExtensionBridge.search(source, romaji)
                        } else {
                            emptyList()
                        }
                    }
                val best = shows.firstOrNull {
                    it.title.equals(m.titleText(), ignoreCase = true) ||
                        it.title.equals(m.title?.romaji ?: "", ignoreCase = true)
                } ?: shows.firstOrNull()
                if (best == null) {
                    SourceMatch.NoMatch(source)
                } else {
                    val eps = ExtensionBridge.episodes(source, best)
                        .sortedBy { it.episode_number }
                    if (eps.isEmpty()) SourceMatch.NoMatch(source)
                    else SourceMatch.Has(source, best, eps)
                }
            } catch (t: Throwable) {
                SourceMatch.Errored(source, t.userReason())
            }
            matches = matches.map { if (it.source.id == source.id) result else it }
        }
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

    // LazyColumn index of the "Watch from" header item: poster item,
    // genres item (when present), synopsis item (when present),
    // actions item, then the header.
    val cleanDesc = m.description
        ?.replace(Regex("<[^>]*>"), "")
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        .orEmpty()
    val watchFromItemIndex = 1 +
        (if (!m.genres.isNullOrEmpty()) 1 else 0) +
        (if (cleanDesc.isNotBlank()) 1 else 0) +
        1

    LaunchedEffect(focusPickerTick) {
        if (focusPickerTick > 0) {
            listState.animateScrollToItem(watchFromItemIndex)
            autoRowFocus.requestFocus()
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
            // picked source no longer has this title): scroll to the
            // Watch-from picker and put focus on it — never pick a
            // source for him.
            focusPickerTick++
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
        // Full Bleed backdrop (DESIGN-V1 Details): the show's art as a
        // blurred, faded wash behind everything — the cover requested
        // tiny (96x54) and stretched, which reads as blur on the box —
        // with a left-to-right scrim so the left side stays calm
        // behind the poster and text never sits on raw art.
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
                        0f to BackgroundDark.copy(alpha = 0.92f),
                        0.55f to BackgroundDark.copy(alpha = 0.72f),
                        1f to BackgroundDark.copy(alpha = 0.45f)
                    )
                )
            )
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to Color.Transparent,
                        0.6f to Color.Transparent,
                        1f to BackgroundDark
                    )
                )
            )
        )
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        // Poster + titles — the poster sits over the backdrop wash,
        // large, corner 20, with a real shadow (DESIGN-V1 Details).
        item {
            Row(modifier = Modifier.padding(start = sidePad, end = sidePad, top = 32.dp)) {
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
                            .background(SurfaceFill)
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
                            trackColor = SurfaceFillRaised,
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
                                    .background(SurfaceFillRaised)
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
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Accent.copy(alpha = 0.18f))
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Text("★ $sc", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        m.seasonYear?.let { yr ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(SurfaceFillRaised)
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Text(yr.toString(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Text(m.titleText(), color = Color.White, fontSize = if (isTv) 48.sp else 24.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
                    val romaji = m.title?.romaji
                    if (!romaji.isNullOrBlank() && romaji != m.titleText()) {
                        Text(romaji, color = TextSecondary, fontSize = if (isTv) 18.sp else 15.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    val info = listOfNotNull(
                        m.episodes?.let { "$it Episodes" },
                        m.duration?.let { "$it min" },
                        m.format
                    ).joinToString("  •  ")
                    if (info.isNotEmpty()) {
                        Text(info, color = TextSecondary, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
        // Genres
        if (!m.genres.isNullOrEmpty()) {
            item {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(start = sidePad, top = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(m.genres) { g ->
                        FilterChip(
                            selected = false,
                            onClick = { /* opens Browse filtered — wired in v1.1 */ },
                            label = { Text(g) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent)
                        )
                    }
                }
            }
        }
        // Synopsis
        m.description?.let { desc ->
            val clean = desc.replace(Regex("<[^>]*>"), "").replace(Regex("\\s+"), " ").trim()
            if (clean.isNotBlank()) {
                item {
                    Column(modifier = Modifier.padding(start = sidePad, end = sidePad, top = 24.dp)) {
                        SectionTitle("Synopsis", isTv)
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
                            TextButton(onClick = { expanded = !expanded }) {
                                Text(if (expanded) "Show less" else "Read more", color = Accent)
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
                modifier = Modifier.padding(start = sidePad, end = sidePad, top = 24.dp),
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
                    Text(if (watchedEp > 0) "Continue Episode $nextEp" else "Play Episode $nextEp", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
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
        // "Watch from" picker — one row per installed source (Step 1).
        item {
            SectionTitle(
                "Watch from",
                isTv,
                modifier = Modifier.padding(start = sidePad, end = sidePad, top = 24.dp, bottom = 8.dp)
            )
        }
        if (LoadedExtensions.all().isEmpty()) {
            item {
                Column(modifier = Modifier.padding(start = sidePad, end = sidePad, top = 4.dp)) {
                    Text(
                        "No sources are installed yet. Install a source from the Sources screen to play this anime.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp
                    )
                    Button(
                        onClick = onOpenSources,
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = AccentDarkText),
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
                var autoFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = sidePad, vertical = 4.dp)
                        .onFocusChanged { state -> autoFocused = state.isFocused || state.hasFocus }
                        .then(
                            if (isTv && autoFocused) {
                                Modifier.border(3.dp, Accent, RoundedCornerShape(12.dp))
                            } else {
                                Modifier
                            }
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            when {
                                autoSelected -> SurfaceFillRaised
                                isTv && autoFocused -> SurfaceFillRaised
                                else -> SurfaceFill
                            }
                        )
                        .focusRequester(autoRowFocus)
                        .clickable {
                            pickChoice = "auto"
                            scope.launch {
                                db.source().setPick(AnimeSourcePick(mediaId, "auto"))
                            }
                        }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Auto",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                        Text(
                            if (autoResolved != null) {
                                "Plays from ${autoResolved.source.name} — the first source that has this anime"
                            } else {
                                "No source has this anime yet"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    if (autoSelected) {
                        Text("Selected", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            items(displayMatches, key = { it.source.id }) { match ->
                val isSelected = pickChoice == match.source.id.toString()
                var rowFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = sidePad, vertical = 4.dp)
                        .onFocusChanged { state -> rowFocused = state.isFocused || state.hasFocus }
                        .then(
                            if (isTv && rowFocused) {
                                Modifier.border(3.dp, Accent, RoundedCornerShape(12.dp))
                            } else {
                                Modifier
                            }
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            when {
                                isSelected -> SurfaceFillRaised
                                isTv && rowFocused -> SurfaceFillRaised
                                else -> SurfaceFill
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
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            match.source.name,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val stateText: String
                        val stateColor: Color
                        when (match) {
                            is SourceMatch.Has -> {
                                stateText = "${match.episodes.size} episodes"
                                stateColor = MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            is SourceMatch.NoMatch -> {
                                stateText = "Doesn't have this anime"
                                stateColor = MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            is SourceMatch.Errored -> {
                                stateText = match.reason
                                stateColor = MaterialTheme.colorScheme.error
                            }
                            is SourceMatch.HealthFailed -> {
                                stateText = "Didn't pass its check: ${match.reason}"
                                stateColor = MaterialTheme.colorScheme.error
                            }
                            is SourceMatch.Checking -> {
                                stateText = "Checking…"
                                stateColor = MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        }
                        Text(stateText, color = stateColor, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                    if (isSelected) {
                        Text("Selected", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    if (pickChoice == "auto" && selected?.source?.id == match.source.id) {
                        Text("Auto's pick", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        // Episodes — always from the selected source.
        if (selected != null) {
            item {
                SectionTitle(
                    if (pickChoice == "auto") {
                        "Episodes  •  ${selected.episodes.size} episodes  •  via Auto (${selected.source.name})"
                    } else {
                        "Episodes  •  ${selected.episodes.size} episodes  •  ${selected.source.name}"
                    },
                    isTv,
                    modifier = Modifier.padding(start = sidePad, end = sidePad, top = 24.dp, bottom = 8.dp)
                )
            }
            items(selected.episodes, key = { it.url }) { ep ->
                val epNum = ep.episode_number.toInt()
                val isNext = epNum == watchedEp + 1
                var epFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = sidePad, vertical = 4.dp)
                        .onFocusChanged { state -> epFocused = state.isFocused || state.hasFocus }
                        .then(
                            if (isTv && epFocused) {
                                Modifier.border(3.dp, Accent, RoundedCornerShape(12.dp))
                            } else {
                                Modifier
                            }
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isTv && epFocused) SurfaceFillRaised else SurfaceFill
                        )
                        .clickable { playEpisode(epNum) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Episode $epNum", color = Color.White, fontSize = if (isTv) 18.sp else 16.sp, fontWeight = FontWeight.Medium)
                        val prog = epProgress[epNum]
                        if (prog != null && prog.positionMs > 0 && prog.durationMs > 0) {
                            val leftSec = (prog.positionMs / 1000).toInt()
                            Text(
                                "Left at ${leftSec / 60}:${"%02d".format(leftSec % 60)}",
                                color = TextSecondary,
                                fontSize = 15.sp,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { (prog.positionMs.toFloat() / prog.durationMs.toFloat()).coerceIn(0f, 1f) },
                                color = Accent,
                                trackColor = SurfaceFillRaised,
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .fillMaxWidth(0.5f)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                        }
                        val epName = ep.name.trim()
                        if (epName.isNotBlank() && !epName.equals("Episode $epNum", ignoreCase = true)) {
                            Text(
                                epName,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 15.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                    if (isNext) {
                        Text("NEXT UP", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    if (epNum <= watchedEp && watchedEp > 0) {
                        Text("✓", color = Accent, fontSize = 16.sp, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        } else {
            item {
                Text(
                    "Episodes appear here once a working source has this anime.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(start = sidePad, end = sidePad, top = 8.dp)
                )
            }
        }
        item { Spacer(modifier = Modifier.height(48.dp)) }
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
    }
}
