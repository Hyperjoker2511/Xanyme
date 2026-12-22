package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.Media
import com.xanyme.app.data.SourceShowRef
import com.xanyme.app.data.TitleMatcher
import com.xanyme.app.data.plainUserReason
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.SurfaceDark
import com.xanyme.app.ui.theme.SurfaceVariantDark
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.SAnime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Manual pairing (owner ruling, 1.1.9): "Find it on X". A search
 * that finds nothing does NOT prove a source lacks a show — names
 * differ per source — so an unmatched source offers this: the
 * source's OWN search, prefilled with the show's AniList names
 * (english / romaji / native / synonyms as one-tap query chips,
 * the field itself editable). The viewer picks the right entry;
 * the pairing (AniList title ↔ that source's entry) is stored in
 * source_show_ref and used by matching, episodes, playback, Auto
 * and the self-test from then on. Offered on failure only, never
 * forced.
 */
@Composable
fun PairingSearchDialog(
    isTv: Boolean,
    source: AnimeCatalogueSource,
    media: Media,
    db: AppDatabase,
    onDismiss: () -> Unit,
    onPaired: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val variants = remember(media.id) { TitleMatcher.nameVariants(media) }
    var query by remember { mutableStateOf(variants.firstOrNull() ?: media.titleText()) }
    var results by remember { mutableStateOf<List<SAnime>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun runSearch() {
        val q = query.trim()
        if (q.isBlank() || searching) return
        searching = true
        errorText = null
        scope.launch {
            try {
                results = ExtensionBridge.search(source, q, manual = true)
                searched = true
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                results = emptyList()
                searched = true
                errorText = t.plainUserReason()
            } finally {
                searching = false
            }
        }
    }

    // Open with the first name already searched — the common case
    // is the show sitting right there under a different name.
    LaunchedEffect(Unit) { runSearch() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = {
            Text(
                "Find it on ${source.name}",
                color = com.xanyme.app.ui.theme.TextPrimary,
                fontSize = if (isTv) 24.sp else 20.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            com.xanyme.app.ui.theme.MotionDialogWindow()
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Search ${source.name} for this show and pick the right one. " +
                        "Your pick is remembered — episodes, playback and Auto use it from now on.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp
                )
                // AniList's names for the show, one tap each.
                if (variants.size > 1) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(variants) { v ->
                            FilterChip(shape = RoundedCornerShape(12.dp), 
                                selected = query == v,
                                onClick = {
                                    query = v
                                    // Re-run with the tapped name.
                                    scope.launch {
                                        searching = true
                                        errorText = null
                                        try {
                                            results = ExtensionBridge.search(source, v, manual = true)
                                            searched = true
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (t: Throwable) {
                                            results = emptyList()
                                            searched = true
                                            errorText = t.plainUserReason()
                                        } finally {
                                            searching = false
                                        }
                                    }
                                },
                                label = { Text(v, fontSize = 13.sp, maxLines = 1) }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        label = { Text("Search ${source.name}") },
                        modifier = Modifier
                            .weight(1f)
                            .then(if (isTv) Modifier.tvInitialFocus() else Modifier)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { runSearch() },
                        enabled = !searching,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(52.dp).tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text("Search", fontWeight = FontWeight.Bold) }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = if (isTv) 380.dp else 300.dp)
                        .padding(top = 12.dp)
                ) {
                    when {
                        searching -> {
                            com.xanyme.app.ui.theme.MotionProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        errorText != null -> {
                            Text(
                                "The search couldn't run: $errorText",
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 14.sp,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        searched && results.isEmpty() -> {
                            Text(
                                "Nothing came back for that name. Try another of AniList's names above, or type the name ${source.name} uses.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(results, key = { i, it -> "pair-${it.url}-$i" }) { _, anime ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(SurfaceVariantDark)
                                            .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                                            .clickable(enabled = !saving) {
                                                saving = true
                                                scope.launch {
                                                    try {
                                                        db.sourceShow().upsert(
                                                            SourceShowRef(
                                                                mediaId = media.id,
                                                                sourceId = source.id,
                                                                animeUrl = anime.url,
                                                                animeTitle = anime.title
                                                            )
                                                        )
                                                        onPaired()
                                                    } catch (e: CancellationException) {
                                                        throw e
                                                    } catch (t: Throwable) {
                                                        saving = false
                                                        errorText = t.plainUserReason()
                                                    }
                                                }
                                            }
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(45.dp)
                                                .height(64.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(SurfaceDark)
                                        ) {
                                            if (!anime.thumbnail_url.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = anime.thumbnail_url,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxWidth().height(64.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            anime.title,
                                            color = com.xanyme.app.ui.theme.TextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(shape = RoundedCornerShape(12.dp), onClick = onDismiss) { Text("Cancel", color = com.xanyme.app.ui.theme.TextPrimary) }
        },
        dismissButton = {}
    )
}
