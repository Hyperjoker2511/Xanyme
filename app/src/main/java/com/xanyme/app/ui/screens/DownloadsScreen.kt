package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.size.Precision
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.DownloadEngine
import com.xanyme.app.data.DownloadItem
import com.xanyme.app.data.DownloadState
import com.xanyme.app.data.DownloadStore
import com.xanyme.app.data.downloadBadges
import com.xanyme.app.data.LocalEpisode
import com.xanyme.app.data.LocalPlaybackRequest
import com.xanyme.app.data.LocalPlaybackStore
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.cardGlowShadow
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.tv.LocalTvFocusReporter
import com.xanyme.app.ui.tv.LocalTvShellFocus
import com.xanyme.app.ui.tv.TvPageFocusHost
import com.xanyme.app.ui.components.tvInitialFocusIf
import com.xanyme.app.ui.tv.TvColors
import com.xanyme.app.ui.tv.du
import com.xanyme.app.ui.tv.su
import com.xanyme.app.ui.tv.tvBoxFocus
import java.io.File

/**
 * The Downloads screen (1.16.0): route "downloads" on both
 * faces. The header carries ONE plain storage line — how many
 * episodes are on this box, how much they use, how much room is
 * left — and below it the queue itself, live from
 * [DownloadEngine.items]: each row names its state in plain
 * words and carries its own actions (Play for a finished
 * download, Cancel for a live one, Retry + Delete for a failed
 * one, Delete everywhere — one press, no confirm, per the
 * build's delete rule).
 *
 * TV renders in frame metrics (du/su, TvColors) inside the
 * shell's tab-route content box, like the other tab screens;
 * the phone renders the same content as a plain functional
 * list in the phone's own idiom — functional, not redesigned.
 * [db] rides the route wiring for parity with the other tab
 * screens; the engine already holds the database it records
 * diagnostics to, so the screen itself never touches it.
 */
@Composable
fun DownloadsScreen(
    isTv: Boolean,
    db: AppDatabase,
    onPlayLocal: (String) -> Unit,
    // 1.17.10: the TV empty state's door — wired by
    // MainActivity to the Home tab.
    onBrowseHome: () -> Unit = {}
) {
    val context = LocalContext.current
    val items by DownloadEngine.items.collectAsState()
    // Patch 5 sweep: Play on a DONE row whose file is
    // gone (localPath blank) returned silently — a dead
    // button. The reason shows at the top of the list.
    var playNote by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<String?>(null)
    }

    // Play offline: hand the local player EVERY downloaded
    // episode of this show (so Next/Prev work offline too),
    // starting at the tapped one.
    fun play(item: DownloadItem) {
        val episodes = items
            .filter {
                it.mediaId == item.mediaId && it.state == DownloadState.DONE &&
                    !it.localPath.isNullOrBlank()
            }
            .sortedBy { it.episodeNumber }
            .map {
                LocalEpisode(
                    number = it.episodeNumber,
                    title = it.episodeTitle,
                    path = it.localPath!!,
                    subtitlePaths = it.subtitlePaths
                )
            }
        if (episodes.isEmpty()) {
            playNote = "That downloaded file is gone " +
                "from this device — delete this row " +
                "and download the episode again."
            return
        }
        playNote = null
        val startIndex = episodes.indexOfFirst { it.number == item.episodeNumber }
            .coerceAtLeast(0)
        val token = LocalPlaybackStore.put(
            LocalPlaybackRequest(
                mediaId = item.mediaId,
                title = item.title,
                coverUrl = item.coverUrl,
                episodes = episodes,
                startIndex = startIndex
            )
        )
        onPlayLocal(token)
    }

    val doneCount = items.count { it.state == DownloadState.DONE }
    val usedBytes = DownloadStore.totalDownloadedBytes(context)
    val freeBytes = File(context.filesDir.absolutePath).usableSpace
    val storageLine = "$doneCount episode${if (doneCount == 1) "" else "s"} downloaded · " +
        "${humanBytes(usedBytes)} used · ${humanBytes(freeBytes)} free on this ${if (isTv) "box" else "device"}"

    Column(modifier = Modifier.fillMaxSize()) {
        playNote?.let { note ->
            Text(
                note,
                color = MaterialTheme.colorScheme.error,
                fontSize = 14.sp,
                modifier = Modifier.padding(
                    horizontal = 20.dp, vertical = 8.dp
                )
            )
        }
        if (isTv) {
            DownloadsTv(items, storageLine, onPlay = { play(it) }, onBrowseHome = onBrowseHome)
        } else {
            DownloadsPhone(
                items, storageLine,
                onPlay = { play(it) },
                onBrowseHome = onBrowseHome
            )
        }
    }
}

/** Plain-words state line for one row, shared by both faces. */
private fun stateLine(item: DownloadItem): String = when (item.state) {
    DownloadState.QUEUED -> "Queued"
    DownloadState.DOWNLOADING -> {
        val pct = when {
            item.progressPercent >= 0 -> item.progressPercent
            item.totalBytes > 0 -> (item.downloadedBytes * 100 / item.totalBytes).toInt()
            else -> -1
        }
        val base = if (pct >= 0) {
            "Downloading · $pct% · ${humanBytes(item.downloadedBytes)}"
        } else {
            "Downloading · ${humanBytes(item.downloadedBytes)}"
        }
        // Auto-retry note (connection dropped — retrying…)
        // rides the state line in plain words.
        item.plainError?.let { "$base\n$it" } ?: base
    }
    DownloadState.DONE -> "Downloaded"
    DownloadState.FAILED -> "Failed — ${item.plainError ?: "Something went wrong while loading this"}"
}

/** Visible transfer progress (1.18.4): a bar under the state
 *  line whenever a download is queued/downloading — percent
 *  when the engine knows it, a thin indeterminate-looking
 *  sliver while preparing. */
@Composable
private fun DownloadProgressBar(item: DownloadItem, track: androidx.compose.ui.graphics.Color, fill: androidx.compose.ui.graphics.Color) {
    if (item.state != DownloadState.DOWNLOADING &&
        item.state != DownloadState.QUEUED
    ) return
    val pct = when {
        item.progressPercent >= 0 -> item.progressPercent
        item.totalBytes > 0 -> (item.downloadedBytes * 100 / item.totalBytes).toInt()
        else -> -1
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(track)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(if (pct >= 0) pct.coerceIn(2, 100) / 100f else 0.08f)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(fill)
        )
    }
}

private fun humanBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
}

// ── TV face ───────────────────────────────────────────────────

@Composable
private fun DownloadsTv(
    items: List<DownloadItem>,
    storageLine: String,
    onPlay: (DownloadItem) -> Unit,
    onBrowseHome: () -> Unit = {}
) {
    val context = LocalContext.current
    // 1.17.10: the page host's targets — the first row's
    // first action button, or the empty state's Go to Home
    // button (the old focusable-page-itself trick is
    // deleted: an empty page now has a REAL focusable,
    // in plain words, like every other page).
    val emptyGate = remember { FocusGate() }
    // Neighbour focus (1.17.11, audit D6): cancelling or
    // deleting the row that holds focus lands focus on the
    // row that slid into its place — the shared NeighbourFocus
    // mechanism the sources pages got in 1.17.9. Every row's
    // first action carries the row's neighbour gate (the host
    // below targets the first row's), and each row reports
    // its focus by item id.
    val neighbourFocus = remember { com.xanyme.app.ui.components.NeighbourFocus() }
    com.xanyme.app.ui.components.rememberNeighbourFocusClaim(
        neighbourFocus,
        items.map { it.id }
    )
    // Deleting the LAST row: the neighbour claim has nowhere
    // to land, so the empty state's button claims instead.
    LaunchedEffect(items.isEmpty()) {
        if (items.isEmpty()) emptyGate.claim()
    }
    val shellFocus = LocalTvShellFocus.current
    val downloadsBody: @Composable () -> Unit = {
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        Text(
            text = "Downloads",
            color = TvColors.Text,
            fontSize = su(22f),
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(du(6f)))
        Text(
            text = storageLine,
            color = TvColors.Secondary,
            fontSize = su(14f)
        )
        Spacer(modifier = Modifier.height(du(16f)))
        if (items.isEmpty()) {
            Text(
                text = "Nothing downloaded yet. Open a show and tap Download on an episode.",
                color = TvColors.Secondary,
                fontSize = su(15f)
            )
            Spacer(modifier = Modifier.height(du(16f)))
            TvActionButton("Go to Home", gate = emptyGate, onClick = onBrowseHome)
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                    Box(
                        modifier = Modifier.onFocusChanged { state ->
                            if (state.hasFocus) neighbourFocus.focusedKey = item.id
                        }
                    ) {
                        TvDownloadRow(
                            item = item,
                            first = index == 0,
                            actionGate = neighbourFocus.gateFor(item.id),
                            onPlay = { onPlay(item) },
                            onCancel = { DownloadEngine.cancel(item.id) },
                            onRetry = { DownloadEngine.retry(item.id) },
                            onDelete = { DownloadEngine.deleteItem(context, item.id) }
                        )
                    }
                    Spacer(modifier = Modifier.height(du(10f)))
                }
            }
        }
    }
    }
    // 1.17.10: the page host owns entry focus.
    if (shellFocus != null) {
        TvPageFocusHost(
            route = "downloads",
            coordinator = shellFocus,
            preferredTargetGate = if (items.isEmpty()) emptyGate
                else neighbourFocus.gateFor(items.first().id),
            fallbackAnchorGate = if (items.isEmpty()) emptyGate
                else neighbourFocus.gateFor(items.first().id),
            modifier = Modifier.fillMaxSize()
        ) { _ ->
            downloadsBody()
        }
    } else {
        downloadsBody()
    }
}

@Composable
private fun TvDownloadRow(
    item: DownloadItem,
    first: Boolean,
    actionGate: FocusGate? = null,
    onPlay: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .cardGlowShadow(RoundedCornerShape(du(10f)))
            .background(TvColors.Surface, RoundedCornerShape(du(10f)))
            .padding(du(12f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = coil.request.ImageRequest.Builder(
                androidx.compose.ui.platform.LocalContext.current
            ).data(com.xanyme.app.data.upgradeAniListCoverUrl(item.coverUrl))
                .size(216, 312)
                .precision(coil.size.Precision.EXACT)
                .memoryCacheKey(
                    "${com.xanyme.app.data.upgradeAniListCoverUrl(item.coverUrl)}@216x312"
                ).crossfade(false).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(width = du(46f), height = du(68f))
                .clip(RoundedCornerShape(du(6f)))
                .background(TvColors.Surface2)
        )
        Spacer(modifier = Modifier.width(du(14f)))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = TvColors.Text,
                fontSize = su(16f),
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Text(
                text = "Episode ${item.episodeNumber}" +
                    downloadBadges(item).takeIf { it.isNotEmpty() }
                        ?.joinToString(" · ", prefix = " · ")
                        .orEmpty(),
                color = TvColors.Secondary,
                fontSize = su(13f)
            )
            Text(
                text = stateLine(item),
                color = if (item.state == DownloadState.FAILED) TvColors.Text else TvColors.Secondary,
                fontSize = su(13f)
            )
            DownloadProgressBar(item, TvColors.Surface2, TvColors.Text)
        }
        // The first row's first action takes initial focus, so
        // the D-pad lands somewhere real on entry.
        when (item.state) {
            DownloadState.DONE -> {
                TvActionButton("Play", claimFocus = first && actionGate == null, gate = actionGate, onClick = onPlay)
                Spacer(modifier = Modifier.width(du(8f)))
                TvActionButton("Delete", onClick = onDelete)
            }
            DownloadState.DOWNLOADING, DownloadState.QUEUED -> {
                TvActionButton("Cancel", claimFocus = first && actionGate == null, gate = actionGate, onClick = onCancel)
            }
            DownloadState.FAILED -> {
                TvActionButton("Retry", claimFocus = first && actionGate == null, gate = actionGate, onClick = onRetry)
                Spacer(modifier = Modifier.width(du(8f)))
                TvActionButton("Delete", onClick = onDelete)
            }
        }
    }
}

@Composable
private fun TvActionButton(
    text: String,
    claimFocus: Boolean = false,
    gate: FocusGate? = null,
    onClick: () -> Unit
) {
    val focusReporter = LocalTvFocusReporter.current
    Box(
        modifier = Modifier
            .then(if (claimFocus) Modifier.tvInitialFocusIf(true) else Modifier)
            .then(if (gate != null) Modifier.focusGate(gate) else Modifier)
            .onFocusChanged { state ->
                if (state.isFocused && gate != null) focusReporter?.invoke(gate)
            }
            .clip(RoundedCornerShape(du(10f)))
            .background(TvColors.Surface2)
            .tvBoxFocus()
            .clickable { onClick() }
            .padding(horizontal = du(16f), vertical = du(8f)),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = TvColors.Text, fontSize = su(14f))
    }
}

// ── Phone face ────────────────────────────────────────────────

/** Pack Downloads (1.22.0, phone): ScreenTitle, storage card,
 *  plain-streams banner, In progress / Ready sections,
 *  landscape-thumb cards r24, progress + plain state words,
 *  soft/danger actions. Engine actions unchanged. */
@Composable
private fun DownloadsPhone(
    items: List<DownloadItem>,
    storageLine: String,
    onPlay: (DownloadItem) -> Unit,
    onBrowseHome: () -> Unit = {}
) {
    val context = LocalContext.current
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val navClearance =
        com.xanyme.app.ui.components.rememberPhoneNavClearance()
    val active = items.filter { it.state != DownloadState.DONE }
    val done = items.filter { it.state == DownloadState.DONE }
    LazyColumn(
        modifier = Modifier.fillMaxSize()
            .background(com.xanyme.app.ui.components.Pack.Bg),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = ad.gutter, end = ad.gutter, bottom = navClearance
        ),
        verticalArrangement = androidx.compose.foundation.layout
            .Arrangement.spacedBy(ad.dp(12f))
    ) {
        item {
            com.xanyme.app.ui.components.MobileHeader(
                title = "Downloads",
                subtitle = "${items.size} episodes"
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(com.xanyme.app.ui.components.Pack.Card)
                    .padding(ad.dp(16f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(ad.dp(48f))
                        .clip(RoundedCornerShape(16.dp))
                        .background(com.xanyme.app.ui.components.Pack.Card2),
                    contentAlignment = Alignment.Center
                ) {
                    Text("▤", color = androidx.compose.ui.graphics.Color.White,
                        fontSize = ad.sp(22f))
                }
                Column(modifier = Modifier.padding(start = 14.dp)) {
                    Text(storageLine,
                        color = com.xanyme.app.ui.components.Pack.Text,
                        fontSize = ad.sp(15f),
                        fontWeight = FontWeight.Bold, lineHeight = ad.sp(20f))
                    Text(
                        "${done.size} ready offline",
                        color = com.xanyme.app.ui.components.Pack.Muted,
                        fontSize = ad.sp(13f), modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusCard))
                    .background(com.xanyme.app.ui.theme.SemanticColors.WarningBg)
                    .padding(ad.dp(16f))
            ) {
                Text("⚠", color = com.xanyme.app.ui.theme.SemanticColors.WarningText,
                    fontSize = ad.sp(17f))
                Text(
                    "Xanyme only saves plain, unprotected streams. " +
                        "If a stream is protected, the download is refused " +
                        "and you can still watch it online. Subtitles are " +
                        "saved with each episode.",
                    color = com.xanyme.app.ui.theme.SemanticColors.WarningText,
                    fontSize = ad.sp(13f), lineHeight = ad.sp(19f),
                    modifier = Modifier.padding(start = 10.dp)
                )
            }
        }
        if (items.isEmpty()) {
            item {
                com.xanyme.app.ui.components.MobileEmpty(
                    title = "No downloads yet",
                    text = "Open an anime, go to Episodes and tap the " +
                        "download button next to an episode.",
                    actionLabel = "Find an anime",
                    onAction = onBrowseHome
                )
            }
        }
        if (active.isNotEmpty()) {
            item {
                Text("In progress",
                    color = com.xanyme.app.ui.components.Pack.Text,
                    fontSize = ad.sp(17f), fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = ad.dp(8f)))
            }
            itemsIndexed(active, key = { _, item -> "active-" + item.id }) { _, item ->
                DownloadPhoneCard(item, onPlay) {
                    when (item.state) {
                        DownloadState.FAILED ->
                            DownloadEngine.retry(item.id)
                        else -> DownloadEngine.cancel(item.id)
                    }
                }
            }
        }
        if (done.isNotEmpty()) {
            item {
                Text("Ready to watch offline",
                    color = com.xanyme.app.ui.components.Pack.Text,
                    fontSize = ad.sp(17f), fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = ad.dp(8f)))
            }
            itemsIndexed(done, key = { _, item -> "done-" + item.id }) { _, item ->
                DownloadPhoneCard(item, onPlay) {
                    DownloadEngine.deleteItem(context, item.id)
                }
            }
        }
    }
}

@Composable
private fun DownloadPhoneCard(
    item: DownloadItem,
    onPlay: (DownloadItem) -> Unit,
    onAction: () -> Unit
) {
    val context = LocalContext.current
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val isDone = item.state == DownloadState.DONE
    val cardShape = RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusCard)
    Column(
        modifier = Modifier.fillMaxWidth()
            .cardGlowShadow(cardShape)
            .clip(cardShape)
            .background(com.xanyme.app.ui.components.Pack.Card)
            .padding(ad.dp(12f))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.width(ad.dp(112f)).height(ad.dp(63f))
                    .clip(RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium))
                    .background(com.xanyme.app.ui.components.Pack.Card2)
                    .then(
                        if (isDone) Modifier.clickable { onPlay(item) }
                        else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = coil.request.ImageRequest.Builder(
                        androidx.compose.ui.platform.LocalContext.current
                    ).data(
                        com.xanyme.app.data.upgradeAniListCoverUrl(item.coverUrl)
                    ).size(336, 189)
                        .precision(coil.size.Precision.EXACT)
                        .memoryCacheKey(
                            "${com.xanyme.app.data.upgradeAniListCoverUrl(item.coverUrl)}@336x189"
                        ).crossfade(false).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (isDone) {
                    Box(
                        modifier = Modifier.size(ad.dp(36f))
                            .clip(RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium))
                            .background(
                                com.xanyme.app.ui.components.Pack.Text
                                    .copy(alpha = 0.9f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("▶",
                            color = androidx.compose.ui.graphics.Color.Black,
                            fontSize = ad.sp(14f))
                    }
                }
            }
            Column(modifier = Modifier.weight(1f).padding(start = ad.dp(12f))) {
                Text(item.title,
                    color = com.xanyme.app.ui.components.Pack.Text,
                    fontSize = ad.sp(14.5f), fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(
                    "Episode ${item.episodeNumber}" +
                        (item.episodeTitle.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                    color = com.xanyme.app.ui.components.Pack.Text
                        .copy(alpha = 0.7f),
                    fontSize = ad.sp(12.5f), maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(stateLine(item),
                    color = if (item.state == DownloadState.FAILED)
                        com.xanyme.app.ui.theme.SemanticColors.Error
                    else com.xanyme.app.ui.components.Pack.Muted,
                    fontSize = ad.sp(12f), maxLines = 2,
                    modifier = Modifier.padding(top = 4.dp))
                // Quality/CC badges (Aperture adopt).
                val badges = downloadBadges(item)
                if (badges.isNotEmpty()) {
                    Row(
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        badges.forEach { badge ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(percent = 50))
                                    .background(com.xanyme.app.ui.components.Pack.Card2)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    badge,
                                    color = com.xanyme.app.ui.components.Pack.Text,
                                    fontSize = ad.sp(11f),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
        if (!isDone) {
            Spacer(modifier = Modifier.height(ad.dp(12f)))
            DownloadProgressBar(
                item,
                com.xanyme.app.ui.components.Pack.Card2,
                MaterialTheme.colorScheme.primary
            )
        }
        Row(
            modifier = Modifier.padding(top = ad.dp(12f)),
            horizontalArrangement = androidx.compose.foundation.layout
                .Arrangement.spacedBy(8.dp)
        ) {
            when (item.state) {
                DownloadState.DONE -> {
                    com.xanyme.app.ui.components.MobilePrimaryButton(
                        "Play", { onPlay(item) },
                        modifier = Modifier.weight(1f)
                    )
                    com.xanyme.app.ui.components.MobileSoftButton(
                        "Delete", onAction,
                        modifier = Modifier.weight(1f),
                        danger = true, heightDp = 52
                    )
                }
                DownloadState.FAILED -> {
                    com.xanyme.app.ui.components.MobilePrimaryButton(
                        "Retry", onAction, modifier = Modifier.weight(1f)
                    )
                    com.xanyme.app.ui.components.MobileSoftButton(
                        "Delete",
                        { DownloadEngine.deleteItem(context, item.id) },
                        modifier = Modifier.weight(1f),
                        danger = true, heightDp = 52
                    )
                }
                else -> {
                    com.xanyme.app.ui.components.MobileSoftButton(
                        "Cancel", onAction,
                        modifier = Modifier.weight(1f), heightDp = 52
                    )
                }
            }
        }
    }
}
