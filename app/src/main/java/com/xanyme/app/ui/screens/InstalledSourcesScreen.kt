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
    // One extension = ONE installed entry (1.3.0, owner addition:
    // "It should be one — why so many"). A multi-source extension
    // (AnimeWorld India and its nine language sections) used to
    // splinter into one row + one check verdict per section, so
    // one site's bad day read as nine failures. Sources now group
    // under their EXTENSION (the package that was installed);
    // the sections live inside the entry, each keeping its own
    // check verdict, summarised on the entry itself. A source
    // whose extension package is unknown keeps its own entry.
    val groups = remember(rows) {
        val byKey = LinkedHashMap<String, MutableList<Pair<eu.kanade.tachiyomi.animesource.AnimeCatalogueSource, com.xanyme.app.data.InstalledSource?>>>()
        for (r in rows) {
            val pkg = r.second?.pkg?.takeIf { it.isNotBlank() }
            val key = if (pkg != null) "pkg:$pkg" else "src:${r.first.id}"
            byKey.getOrPut(key) { mutableListOf() } += r
        }
        byKey.entries.map { (key, sections) ->
            val names = sections.map { (it.second?.name ?: it.first.name) }.distinct()
            val displayName = when {
                names.size == 1 -> names.first()
                else -> {
                    // Distinct-named sections: the shared name
                    // prefix when there is a real one, else the
                    // first section's name (every section row
                    // below carries its own name regardless).
                    val prefix = names.reduce { a, b ->
                        a.commonPrefixWith(b, ignoreCase = true)
                    }.trim().trim('-', ':', '·').trim()
                    if (prefix.length >= 4) prefix else names.first()
                }
            }
            ExtensionGroup(
                key = key,
                name = displayName,
                pkg = sections.first().second?.pkg ?: "",
                sections = sections.sortedWith(
                    compareBy(
                        { languageName(it.second?.language ?: it.first.lang) },
                        { it.second?.name ?: it.first.name }
                    )
                )
            )
        }.sortedBy { it.name.lowercase() }
    }

    // One section's health, in plain words: the four-leg verdict
    // when one exists, else the live registry state. (Extracted
    // from the 1.1.9 row body — same words, same colours.)
    @Composable
    fun sectionHealth(source: eu.kanade.tachiyomi.animesource.AnimeCatalogueSource): Pair<String, Color> {
        val health = healthStatuses[source.id] ?: SourceStatus.Unknown
        val test = testResults[source.id]
        return when {
            test != null && test.allOk ->
                "Working — passed its check" to Color.White
            test != null ->
                test.summaryLine() to MaterialTheme.colorScheme.error
            health is SourceStatus.Working ->
                "Working" to Color.White
            health is SourceStatus.Failed ->
                health.reason to MaterialTheme.colorScheme.error
            health is SourceStatus.Testing ->
                "Checking…" to MaterialTheme.colorScheme.onSurfaceVariant
            else ->
                "Not checked yet" to MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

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
                        "${groups.size} installed — tap one to browse what it carries",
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
        for (group in groups) {
            item(key = "ext-${group.key}") {
                val single = group.sections.singleOrNull()
                val iconBitmap = remember(group.pkg) {
                    group.pkg.takeIf { it.isNotBlank() }?.let { pkg ->
                        runCatching {
                            ExtensionLoader.sourceIcon(context, pkg)?.toBitmap(96, 96)?.asImageBitmap()
                        }.getOrNull()
                    }
                }
                // The entry's own lines. A single-section entry
                // reads exactly as the 1.1.9 row did (language,
                // version, the section's health). A multi-section
                // entry names its size and SUMMARISES the sections'
                // checks — the per-section words live on the
                // section rows inside, one tap down.
                val firstRow = group.sections.firstOrNull()?.second
                val subLine: String
                val healthText: String
                val healthColor: Color
                if (single != null) {
                    val (source, row) = single
                    subLine = "${languageName(row?.language ?: source.lang)}  •  v${row?.version ?: "?"}"
                    val h = sectionHealth(source)
                    healthText = h.first
                    healthColor = h.second
                } else {
                    subLine = "v${firstRow?.version ?: "?"}  •  ${group.sections.size} sections"
                    var working = 0
                    var failed = 0
                    for ((s, _) in group.sections) {
                        val t = testResults[s.id]
                        val h = healthStatuses[s.id]
                        when {
                            (t != null && t.allOk) || (t == null && h is SourceStatus.Working) -> working++
                            (t != null && !t.allOk) || (t == null && h is SourceStatus.Failed) -> failed++
                        }
                    }
                    healthText = extensionCheckSummary(group.sections.size, working, failed)
                    healthColor = when {
                        failed > 0 && working == 0 -> MaterialTheme.colorScheme.error
                        failed > 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> Color.White
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp, bottom = 4.dp)
                        .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceFill)
                        .then(
                            if (single != null) {
                                Modifier.clickable { onOpenSourcePage(single.first.id) }
                            } else {
                                Modifier
                            }
                        )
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
                                group.name.trim().firstOrNull()?.uppercase() ?: "?",
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.size(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            group.name,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            subLine,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        Text(
                            healthText,
                            color = healthColor,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    if (single != null) {
                        Text(
                            "Browse ›",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            // The sections inside a multi-source entry: each
            // keeps its own name/language, its own check words
            // and its own Browse door — grouped, not merged.
            if (group.sections.size > 1) {
                items(group.sections, key = { "sec-${it.first.id}" }) { (source, row) ->
                    val (healthText, healthColor) = sectionHealth(source)
                    val sectionName = row?.name ?: source.name
                    val langName = languageName(row?.language ?: source.lang)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 24.dp, top = 4.dp, bottom = 4.dp)
                            .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceFill)
                            .clickable { onOpenSourcePage(source.id) }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (sectionName == group.name) langName
                                else "$sectionName  •  $langName",
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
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

/** One installed entry = one extension (1.3.0 owner addition). */
internal data class ExtensionGroup(
    val key: String,
    val name: String,
    val pkg: String,
    val sections: List<Pair<eu.kanade.tachiyomi.animesource.AnimeCatalogueSource, com.xanyme.app.data.InstalledSource?>>
)

/**
 * The one-line summary of a multi-section extension's checks,
 * in plain words. Counts come from the sections' verdicts /
 * health states; an untested section is neither working nor
 * failed — it is "not checked yet", said honestly.
 */
internal fun extensionCheckSummary(total: Int, working: Int, failed: Int): String {
    if (total <= 1) return ""
    val unchecked = total - working - failed
    return when {
        working == total -> "All $total sections passed their checks"
        failed == total -> "All $total sections failed their last check — see the sections below"
        working > 0 && failed > 0 ->
            "$working of $total sections working  •  $failed couldn't check"
        working > 0 ->
            "$working of $total sections working  •  the rest aren't checked yet"
        failed > 0 ->
            "$failed of $total sections couldn't check  •  the rest aren't checked yet"
        else -> "$total sections  •  not checked yet"
    }.also {
        // unchecked is part of the wording above, not a separate
        // line; referenced so the count stays honest in tests.
        @Suppress("UNUSED_EXPRESSION")
        unchecked
    }
}
