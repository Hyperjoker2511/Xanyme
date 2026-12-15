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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.DownloadEngine
import com.xanyme.app.data.DownloadItem
import com.xanyme.app.data.DownloadState
import com.xanyme.app.data.DownloadStore
import com.xanyme.app.data.LocalEpisode
import com.xanyme.app.data.LocalPlaybackRequest
import com.xanyme.app.data.LocalPlaybackStore
import com.xanyme.app.ui.components.FocusGate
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
        if (episodes.isEmpty()) return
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
            .background(TvColors.Surface, RoundedCornerShape(du(10f)))
            .padding(du(12f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = item.coverUrl,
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
                text = "Episode ${item.episodeNumber}",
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

@Composable
private fun DownloadsPhone(
    items: List<DownloadItem>,
    storageLine: String,
    onPlay: (DownloadItem) -> Unit,
    onBrowseHome: () -> Unit = {}
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        // Mobile redesign (1.21.0): header + storage card.
        com.xanyme.app.ui.components.MobileHeader(
            title = "Downloads",
            subtitle = "Episodes saved on this phone",
            chip = "${items.size} episodes",
            modifier = Modifier.padding(top = 20.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp)
        ) {
            Text(
                text = storageLine,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        if (items.isEmpty()) {
            Text(
                text = "Nothing downloaded yet. Open a show and tap Download on an episode.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onBrowseHome) { Text("Go to Home") }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout
                    .PaddingValues(bottom = 104.dp)
            ) {
                itemsIndexed(items, key = { _, item -> item.id }) { _, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = item.coverUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 46.dp, height = 68.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style
                                    .TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Episode ${item.episodeNumber}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stateLine(item),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            DownloadProgressBar(
                                item,
                                MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.colorScheme.primary
                            )
                            Row(modifier = Modifier.padding(top = 6.dp)) {
                                when (item.state) {
                                    DownloadState.DONE -> {
                                        Button(onClick = { onPlay(item) }) { Text("Play") }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        OutlinedButton(
                                            onClick = { DownloadEngine.deleteItem(context, item.id) }
                                        ) { Text("Delete") }
                                    }
                                    DownloadState.DOWNLOADING, DownloadState.QUEUED -> {
                                        OutlinedButton(
                                            onClick = { DownloadEngine.cancel(item.id) }
                                        ) { Text("Cancel") }
                                    }
                                    DownloadState.FAILED -> {
                                        Button(onClick = { DownloadEngine.retry(item.id) }) { Text("Retry") }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        OutlinedButton(
                                            onClick = { DownloadEngine.deleteItem(context, item.id) }
                                        ) { Text("Delete") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
