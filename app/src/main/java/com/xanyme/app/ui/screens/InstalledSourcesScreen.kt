package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import com.xanyme.app.ui.theme.SurfaceDark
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
 * Install / update and the repos stay on the management screen
 * (the "Manage sources" row at the bottom). UNINSTALL also lives
 * HERE since the 1.3.0 fix: the original split stranded it — this
 * page listed every installed source with no remove action
 * anywhere (the owner's "Can't uninstall" standing on this very
 * list), and the one door that existed sat a screen away on a
 * row whose count ("4 installed") didn't match this page's
 * sections. A long-press (remote Menu key, or a long press of
 * OK — PosterCard's exact mechanism) on any row of an extension
 * now opens that extension's actions with Uninstall inside, and
 * the removal runs through the management screen's own routine
 * ([uninstallExtensionEverywhere]) so both doors remove the same
 * things. A section is never removed alone: an extension is one
 * file, and the confirmation says so.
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
    // The extension whose long-press actions are open, and the
    // one whose Uninstall is being confirmed (1.3.0 fix).
    var actionGroup by remember { mutableStateOf<ExtensionGroup?>(null) }
    var uninstallGroup by remember { mutableStateOf<ExtensionGroup?>(null) }
    // Group entries whose sections are folded away. The group
    // header is a real door: a tap folds/opens its sections
    // (they start open, exactly as they rendered before the fix).
    var collapsedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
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
                        // Both units named (1.3.0 fix): extensions
                        // (files installed) and sources (what they
                        // provide) — a bare count contradicted the
                        // management screen's number.
                        "${installedCountText(groups.size, rows.size)} — tap one to browse what it carries",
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
                        // A tap browses (single-section entry) or
                        // folds/opens the sections (group entry);
                        // a long-press / Menu key opens the
                        // extension's actions, Uninstall inside
                        // (1.3.0 fix — this row previously took no
                        // press at all in its group form).
                        .rowPressActions(
                            onClick = {
                                if (single != null) {
                                    onOpenSourcePage(single.first.id)
                                } else if (group.key in collapsedKeys) {
                                    collapsedKeys = collapsedKeys - group.key
                                } else {
                                    collapsedKeys = collapsedKeys + group.key
                                }
                            },
                            onLongPress = { actionGroup = group }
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
            // Filed under the entry, not hidden by it: the entry
            // folds them away only when the viewer taps it shut.
            if (group.sections.size > 1 && group.key !in collapsedKeys) {
                items(group.sections, key = { "sec-${it.first.id}" }) { (source, row) ->
                    val (healthText, healthColor) = sectionHealth(source)
                    val sectionName = row?.name ?: source.name
                    val langName = languageName(row?.language ?: source.lang)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            // Indent (gridlines pass, 1.4.0): the
                            // section card's leading edge sits on
                            // the entry's icon line — sidePad + the
                            // card's own 16dp padding = 64dp — not
                            // on an arbitrary 24dp step (which put
                            // the edge at 72dp, on no line at all).
                            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp)
                            .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceFill)
                            // Tap browses this section; a
                            // long-press / Menu key opens the
                            // EXTENSION's actions (a section is
                            // not removed alone — one file).
                            .rowPressActions(
                                onClick = { onOpenSourcePage(source.id) },
                                onLongPress = { actionGroup = group }
                            )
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

    // Long-press actions for one extension (1.3.0 fix): the only
    // action is Uninstall — browsing is the rows' own tap. Focus
    // starts on Cancel: the menu's one substantive action is
    // destructive, so it is never the landing spot (the same
    // rule the management screen's confirmation follows).
    actionGroup?.let { group ->
        val target = group.uninstallTarget()
        AlertDialog(
            onDismissRequest = { actionGroup = null },
            containerColor = SurfaceDark,
            title = {
                Text(
                    group.name,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = if (isTv) 26.sp else 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (group.sections.size > 1) {
                        Text(
                            "One extension with ${group.sections.size} sections. " +
                                "It is removed as one file — a section can't be removed on its own.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 15.sp
                        )
                    }
                    Button(
                        onClick = { actionGroup = null },
                        shape = RoundedCornerShape(28.dp),
                        modifier = (if (isTv) Modifier.tvInitialFocus() else Modifier)
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                    ) { Text("Cancel", fontSize = 18.sp) }
                    if (target != null) {
                        Button(
                            onClick = {
                                actionGroup = null
                                uninstallGroup = group
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(28.dp),
                            modifier = Modifier
                                .fillMaxWidth().height(56.dp)
                                .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                        ) { Text("Uninstall ${group.name}", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }

    // Uninstall confirmation (1.3.0 fix): the same shape and the
    // same safety as the management screen's — focus starts on
    // Cancel, and the words name exactly what goes. For a
    // multi-section extension that is the WHOLE extension, every
    // section, because the file is one file.
    uninstallGroup?.let { group ->
        val target = group.uninstallTarget()
        val sectionLangs = group.sections
            .map { languageName(it.second?.language ?: it.first.lang) }
            .distinct()
        AlertDialog(
            onDismissRequest = { uninstallGroup = null },
            containerColor = SurfaceDark,
            title = {
                Text(
                    "Uninstall ${group.name}?",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = if (isTv) 26.sp else 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        if (group.sections.size > 1) {
                            "This extension provides ${group.sections.size} sections " +
                                "(${sectionLangs.joinToString(", ")}). All of them are removed " +
                                "from the app, and the extension file is deleted. " +
                                "You can install it again any time from Manage sources."
                        } else {
                            "The source is removed from the app and its extension file is deleted. " +
                                "You can install it again any time from Manage sources."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp
                    )
                    Button(
                        onClick = { uninstallGroup = null },
                        shape = RoundedCornerShape(28.dp),
                        modifier = (if (isTv) Modifier.tvInitialFocus() else Modifier)
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                    ) { Text("Cancel", fontSize = 18.sp) }
                    Button(
                        onClick = {
                            uninstallGroup = null
                            if (target != null) {
                                scope.launch {
                                    uninstallExtensionEverywhere(context, db, installed, target)
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                    ) { Text("Uninstall", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }
}

/**
 * PosterCard's press mechanism, for full-width rows (1.3.0 fix):
 * a normal press fires [onClick]; the remote Menu key, or a long
 * press of the centre/OK button, fires [onLongPress]. A plain
 * combinedClickable alone misses the Menu key — which is how a
 * TV remote actually asks for a menu — so the key handler rides
 * in front of it, exactly as on the poster cards.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun Modifier.rowPressActions(
    onClick: () -> Unit,
    onLongPress: () -> Unit
): Modifier = this
    .onPreviewKeyEvent { event ->
        val isMenu = event.key == Key.Menu && event.type == KeyEventType.KeyDown
        val isLongCenter = event.type == KeyEventType.KeyUp &&
            (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter) &&
            event.nativeKeyEvent.isLongPress
        if (isMenu || isLongCenter) {
            onLongPress()
            true
        } else {
            false
        }
    }
    .combinedClickable(onClick = onClick, onLongClick = onLongPress)

/**
 * The installed count with BOTH units named (1.3.0 fix):
 * extensions are the files that were installed, sources are
 * what those files provide. Either number alone contradicted
 * the other screen's count ("4 installed" in Manage against
 * 11+ sections on the Sources tab — both true, neither named).
 */
internal fun installedCountText(extensions: Int, sources: Int): String {
    val e = if (extensions == 1) "1 extension" else "$extensions extensions"
    val s = if (sources == 1) "1 source" else "$sources sources"
    return "$e  •  $s"
}

/**
 * The DB row an extension group's Uninstall targets (1.3.0 fix):
 * any of the group's recorded rows — the shared routine expands
 * it to the whole package. A group whose sections loaded but
 * matched no DB row (an install the record lost) still gets a
 * target, synthesised from its package alone: the routine then
 * deletes the file, unregisters the sections and clears their
 * verdicts/picks/pairings, and its row expansion finds any rows
 * the package does have. Only a group with neither a row nor a
 * package has nothing removable to name.
 */
internal fun ExtensionGroup.uninstallTarget(): com.xanyme.app.data.InstalledSource? =
    sections.firstNotNullOfOrNull { it.second }
        ?: pkg.takeIf { it.isNotBlank() }?.let { p ->
            com.xanyme.app.data.InstalledSource(
                id = "",
                name = name,
                language = "",
                version = "",
                repoUrl = "",
                pkg = p
            )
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
