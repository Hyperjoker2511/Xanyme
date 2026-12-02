package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.ExtensionLoader
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.SourceHealth
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.data.SourceTestStore
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.Accent
import com.xanyme.app.ui.theme.SurfaceFill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Installed Sources page (owner ruling, 1.1.9 — "just like
 * Aniyomi"): the USE-side door for sources. Every installed source
 * is listed, grouped by language (Aniyomi's arrangement), with its
 * icon, name, language, version and its plain-words health state
 * from the four-leg check. Tapping a source opens THAT SOURCE'S
 * OWN page (its popular/latest lists and its own search).
 *
 * Install / update / uninstall and the repos stay on the
 * management screen (the "Manage sources" row at the bottom) —
 * this page's job is using sources, not administering them.
 */
@Composable
fun InstalledSourcesScreen(
    isTv: Boolean,
    db: AppDatabase,
    onOpenSourcePage: (Long) -> Unit,
    onManageSources: () -> Unit
) {
    val context = LocalContext.current
    val installed by db.source().all().collectAsState(initial = emptyList())
    val healthStatuses by SourceHealth.statuses.collectAsState()
    val testResults by SourceTestStore.results.collectAsState()
    val scope = rememberCoroutineScope()
    val sidePad = com.xanyme.app.ui.components.SafeMargins.margin(context, isTv)

    val loaded = remember(installed) { LoadedExtensions.all() }
    // Installed DB row per loaded source, matched by name (the same
    // join the management screen uses) for version/language/icon.
    val rows = loaded.map { source ->
        source to installed.firstOrNull { it.name.equals(source.name, ignoreCase = true) }
    }
    val byLanguage = rows.groupBy { (it.second?.language ?: "en").lowercase() }
        .entries
        .sortedWith(compareBy({ if (it.key == "en") 0 else 1 }, { languageName(it.key) }))

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = sidePad)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Sources",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${loaded.size} installed — tap one to browse what it carries",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                OutlinedButton(
                    onClick = {
                        // Re-run the four-leg check on every source.
                        scope.launch {
                            for (source in LoadedExtensions.all()) {
                                withContext(Dispatchers.IO) {
                                    SourceHealth.selfTest(source, db)
                                }
                            }
                        }
                    },
                    enabled = loaded.isNotEmpty(),
                    modifier = Modifier
                        .then(if (isTv) Modifier.tvInitialFocus() else Modifier)
                        .tvFocus(isTv, RoundedCornerShape(24.dp))
                ) { Text("Check all") }
            }
        }
        if (loaded.isEmpty()) {
            item {
                Column(modifier = Modifier.padding(top = 24.dp)) {
                    Text(
                        "No sources are installed yet. Sources are where the anime comes from — install one to start watching.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp
                    )
                    Button(
                        onClick = onManageSources,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Accent,
                            contentColor = com.xanyme.app.ui.theme.AccentDarkText
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .padding(top = 16.dp)
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) { Text("Install a source", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                }
            }
        }
        for ((lang, langRows) in byLanguage) {
            item(key = "lang-$lang") {
                SectionTitle(
                    "${languageName(lang)}  •  ${langRows.size}",
                    isTv,
                    modifier = Modifier.padding(top = 20.dp, bottom = 8.dp)
                )
            }
            items(langRows, key = { it.first.id }) { (source, row) ->
                val health = healthStatuses[source.id] ?: SourceStatus.Unknown
                val test = testResults[source.id]
                val iconBitmap = remember(source.id, row?.pkg) {
                    row?.pkg?.takeIf { it.isNotBlank() }?.let { pkg ->
                        runCatching {
                            ExtensionLoader.sourceIcon(context, pkg)?.toBitmap(96, 96)?.asImageBitmap()
                        }.getOrNull()
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceFill)
                        .clickable { onOpenSourcePage(source.id) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // The extension's own icon (Aniyomi shows it
                    // too); a letter tile when it can't be read.
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(com.xanyme.app.ui.theme.SurfaceVariantDark),
                        contentAlignment = Alignment.Center
                    ) {
                        if (iconBitmap != null) {
                            androidx.compose.foundation.Image(
                                bitmap = iconBitmap,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp)
                            )
                        } else {
                            Text(
                                source.name.trim().firstOrNull()?.uppercase() ?: "?",
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.size(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            source.name,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "${languageName(row?.language ?: source.lang)}  •  v${row?.version ?: "?"}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        // Health, in plain words: the four-leg
                        // verdict when one exists, else the live
                        // registry state.
                        val healthText: String
                        val healthColor: Color
                        when {
                            test != null && test.allOk -> {
                                healthText = "Working — passed its check"
                                healthColor = Color.White
                            }
                            test != null -> {
                                healthText = test.summaryLine()
                                healthColor = MaterialTheme.colorScheme.error
                            }
                            health is SourceStatus.Working -> {
                                healthText = "Working"
                                healthColor = Color.White
                            }
                            health is SourceStatus.Failed -> {
                                healthText = health.reason
                                healthColor = MaterialTheme.colorScheme.error
                            }
                            health is SourceStatus.Testing -> {
                                healthText = "Checking…"
                                healthColor = MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            else -> {
                                healthText = "Not checked yet"
                                healthColor = MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        }
                        Text(
                            healthText,
                            color = healthColor,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Text(
                        "Browse ›",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        // The management door: install/update/uninstall + repos.
        item {
            Column(modifier = Modifier.padding(top = 28.dp, bottom = 48.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(com.xanyme.app.ui.theme.DividerDark)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceFill)
                        .clickable { onManageSources() }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Manage sources",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Install, update or remove sources, and browse the repos",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Text(
                        "Open ›",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
