package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import com.xanyme.app.ui.components.FocusAttachGate
import com.xanyme.app.ui.components.claimWhenAttached
import com.xanyme.app.ui.components.trackFocusAttach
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
    onPlayLocal: (String) -> Unit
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
        "${humanBytes(usedBytes)} used · ${humanBytes(freeBytes)} free on this box"

    if (isTv) {
        DownloadsTv(items, storageLine, onPlay = { play(it) })
    } else {
        DownloadsPhone(items, storageLine, onPlay = { play(it) })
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
        if (pct >= 0) {
            "Downloading · $pct% · ${humanBytes(item.downloadedBytes)}"
        } else {
            "Downloading · ${humanBytes(item.downloadedBytes)}"
        }
    }
    DownloadState.DONE -> "Downloaded"
    DownloadState.FAILED -> "Failed — ${item.plainError ?: "Something went wrong while loading this"}"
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
    onPlay: (DownloadItem) -> Unit
) {
    val context = LocalContext.current
    val pageFocus = remember { FocusRequester() }
    val pageGate = remember { FocusAttachGate() }
    // With no rows there is no action to land on: the page
    // itself takes focus (the placeholder's discipline), so
    // Back — handled by the shell — always has somewhere to be
    // pressed from.
    LaunchedEffect(items.isEmpty()) {
        if (items.isEmpty()) pageFocus.claimWhenAttached(pageGate)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (items.isEmpty()) {
                    Modifier.focusRequester(pageFocus).trackFocusAttach(pageGate).focusable()
                } else {
                    Modifier
                }
            )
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
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                    TvDownloadRow(
                        item = item,
                        first = index == 0,
                        onPlay = { onPlay(item) },
                        onCancel = { DownloadEngine.cancel(item.id) },
                        onRetry = { DownloadEngine.retry(item.id) },
                        onDelete = { DownloadEngine.deleteItem(context, item.id) }
                    )
                    Spacer(modifier = Modifier.height(du(10f)))
                }
            }
        }
    }
}

@Composable
private fun TvDownloadRow(
    item: DownloadItem,
    first: Boolean,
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
        }
        // The first row's first action takes initial focus, so
        // the D-pad lands somewhere real on entry.
        when (item.state) {
            DownloadState.DONE -> {
                TvActionButton("Play", claimFocus = first, onClick = onPlay)
                Spacer(modifier = Modifier.width(du(8f)))
                TvActionButton("Delete", onClick = onDelete)
            }
            DownloadState.DOWNLOADING, DownloadState.QUEUED -> {
                TvActionButton("Cancel", claimFocus = first, onClick = onCancel)
            }
            DownloadState.FAILED -> {
                TvActionButton("Retry", claimFocus = first, onClick = onRetry)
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
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .then(if (claimFocus) Modifier.tvInitialFocusIf(true) else Modifier)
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
    onPlay: (DownloadItem) -> Unit
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(
            text = "Downloads",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = storageLine,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(16.dp))
        if (items.isEmpty()) {
            Text(
                text = "Nothing downloaded yet. Open a show and tap Download on an episode.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                itemsIndexed(items, key = { _, item -> item.id }) { _, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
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
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1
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
