package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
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
import com.xanyme.app.data.RepoIndex
import com.xanyme.app.data.SourceUpdates
import com.xanyme.app.data.SourceHealth
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.data.SourceTestStore
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.tv.LocalTvFocusReporter
import com.xanyme.app.ui.tv.LocalTvShellFocus
import com.xanyme.app.ui.tv.TvPageFocusHost
import com.xanyme.app.ui.tv.du
import com.xanyme.app.ui.theme.SurfaceDark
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
 * (the Manage sources card at the TOP of this page since
 * 1.22.44, owner order — one calm card under the header,
 * not the 1.22.24 huge primary card). UNINSTALL also lives
 * HERE: the original split stranded it — this page listed every
 * installed source with no remove action anywhere (the owner's
 * "Can't uninstall" standing on this very list), and the one
 * door that existed sat a screen away on a row whose count
 * ("4 installed") didn't match this page's sections.
 *
 * The door's shape (next-patch fix, 1.4.0 box proof): 1.3.0 put
 * Uninstall behind a long-press — PosterCard's mechanism, a
 * key-preview long-OK detector in front of a combinedClickable.
 * On the owner's Jio remote NEITHER half fires: a held OK
 * arrives as key repeats (and the detector's single read of the
 * framework's long-press flag waits on a KeyUp form the box
 * does not deliver), and combinedClickable's long-press is a
 * pointer-gesture detector a remote cannot feed at all. He
 * long-pressed and nothing showed — and for the two extensions
 * whose install-time check failed there was not even a target
 * behind the gesture (no database row, no package to name; see
 * [ExtensionGroup.uninstallTarget]). The rows now follow the
 * management row's proven structure instead: no clickable
 * container, the content is its own stop (browse / fold), and
 * Uninstall is a real button below it, right-aligned —
 * always visible, its own focus stop, reached by pressing
 * Down. The remote Menu
 * key still opens the same confirmation on remotes that have
 * the key, as a courtesy; nothing depends on it. Removal runs
 * through the management screen's own routine
 * ([uninstallExtensionEverywhere]) so both doors remove the
 * same things. A section is never removed alone: an extension
 * is one file, and the confirmation says so.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun InstalledSourcesScreen(
    isTv: Boolean,
    db: AppDatabase,
    onOpenSourcePage: (Long) -> Unit,
    onManageSources: () -> Unit,
    onBack: (() -> Unit)? = null,
    onOpenRepositories: (() -> Unit)? = null,
    onOpenAddSite: (() -> Unit)? = null
) {
    // Own Back handling (1.17.11, audit B3): see
    // DiagnosticsScreen — full-screen routes carry their own
    // handler instead of relying on the NavController's
    // dispatcher callback alone (the single point of failure
    // that exited the app from Diagnostics in 1.17.8). This
    // screen was one of the three the 1.17.9 round missed.
    // The uninstall dialog's own callback registers after
    // this one, so it still gets Back first while it is up.
    if (onBack != null) {
        androidx.activity.compose.BackHandler { onBack() }
    }
    val context = LocalContext.current
    val installed by db.source().all().collectAsState(initial = emptyList())
    // Row 307 per-row collection: the whole-map States are
    // held WITHOUT reading them at screen root (a `by` read
    // here recomposed the entire screen — every row and
    // image — on any single source's status change). Each
    // row derives only its own source's slice below, so one
    // source's update recomposes one row.
    val healthState = SourceHealth.statuses.collectAsState()
    val streamState = SourceHealth.streamStatuses.collectAsState()
    val testState = SourceTestStore.results.collectAsState()
    val scope = rememberCoroutineScope()
    // The extension whose Uninstall is being confirmed — opened
    // by the row's visible Uninstall button, or by the remote
    // Menu key on remotes that have one (next-patch fix).
    var uninstallGroup by remember { mutableStateOf<ExtensionGroup?>(null) }
    // Group entries whose sections are folded away. The group
    // header is a real door: a tap folds/opens its sections
    // (they start open, exactly as they rendered before the fix).
    var collapsedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    // In-shell TV: the shell insets tab pages already —
    // no second SafeMargins pad (1.22.11 compact Sources).
    // 1.22.24: this page is the TV Sources tab door now —
    // shell inset applies only while it IS the tab route.
    val shellFocus = LocalTvShellFocus.current
    val manageGate = remember { com.xanyme.app.ui.components.FocusGate() }
    val checkGate = remember { com.xanyme.app.ui.components.FocusGate() }
    val reposGate = remember { com.xanyme.app.ui.components.FocusGate() }
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val navClearance =
        com.xanyme.app.ui.components.rememberPhoneNavClearance()
    val sidePad = when {
        isTv && shellFocus?.currentRoute == "installed" -> 0.dp
        isTv -> com.xanyme.app.ui.components.SafeMargins.margin(context, isTv)
        else -> ad.gutter
    }
    // Pull-to-refresh (1.22.8, row 79): pulling this list down
    // runs the same catalogue/update check the Manage-sources
    // Refresh button runs (RepoIndex.fetchAll + the shared
    // SourceUpdates verdict), with the same plain status line
    // — the owner no longer has to open Manage sources just
    // to check. Phone only (TV keeps the D-pad button there);
    // Check all above is untouched. A failed check changes
    // nothing on screen but the status words: the installed
    // list is Room/registry truth and is never wiped by a
    // refresh, here or in Manage sources.
    var pullRefreshing by remember { mutableStateOf(false) }
    var pullStatus by remember { mutableStateOf<String?>(null) }
    fun refreshForUpdates() {
        if (pullRefreshing) return
        scope.launch {
            pullRefreshing = true
            pullStatus = "Checking for source updates…"
            val outcome = withContext(Dispatchers.IO) { RepoIndex.fetchAll(com.xanyme.app.data.CustomRepos.list(context), context) }
            // Seanime update check rides the same pull
            // when its repo is ON (Patch 3); off = no
            // fetch, like everywhere else.
            val seanimeRows = if (
                com.xanyme.app.data.RepoSettings.isEnabled(
                    context,
                    com.xanyme.app.data.RepoId.SEANIME
                )
            ) {
                withContext(Dispatchers.IO) {
                    com.xanyme.app.data.SeanimeStore
                        .fetchCatalogue()
                }.orEmpty()
            } else {
                emptyList()
            }
            val fetched = outcome.rows + seanimeRows
            // Patch 1: a CloudStream (or other
            // non-Aniyomi) repo is named plainly here
            // too, never as a generic check failure.
            val formatNotice =
                outcome.unsupportedRepoFormats.entries
                    .firstOrNull()?.let { (url, format) ->
                        com.xanyme.app.data.RepoIndex
                            .unsupportedRepoMessage(
                                format, repoDisplayName(url)
                            )
                    }
            pullStatus = if (fetched.isEmpty()) {
                formatNotice
                    ?: "Couldn't check for updates — check the connection and pull down again"
            } else {
                val repoByPkg = fetched.filter { it.pkg.isNotBlank() }
                    .groupBy { it.pkg }
                    .mapValues { it.value.first() }
                val updates = withContext(Dispatchers.IO) {
                    installed.filter { it.pkg.isNotBlank() }
                        .distinctBy { it.pkg }
                        .count { row ->
                            val repo = repoByPkg[row.pkg]
                            repo != null && SourceUpdates.isUpdateAvailable(
                                row.version,
                                if (row.versionCode > 0) {
                                    row.versionCode
                                } else {
                                    ExtensionLoader.installedApkVersionCode(
                                        context, row.pkg
                                    )
                                },
                                repo.version,
                                repo.versionCode
                            )
                        }
                }
                when {
                    updates > 0 ->
                        "$updates source update" +
                            (if (updates == 1) "" else "s") +
                            " available — open Manage sources to update"
                    formatNotice != null -> formatNotice
                    // One repo down: never claim up-to-date
                    // on half a check (1.22.9 fresh review).
                    !outcome.complete ->
                        "One repo didn't answer — update check " +
                            "incomplete, pull down again"
                    installed.isNotEmpty() -> "All sources up to date"
                    else -> "No sources installed yet"
                }
            }
            pullRefreshing = false
        }
    }

    // Loaded registry as STATE, never a remember(installed)
    // snapshot (owner 2026-12-18: Sources showed 0 after
    // returning from chat while Manage had them). The registry
    // is a plain in-memory object filled asynchronously at
    // startup; on a cold return straight to this page it was
    // still empty when `installed` last changed, and the empty
    // snapshot was cached forever — Manage reads the database
    // directly, so it told the truth this page didn't. Re-read
    // on every resume, on every installed change, and keep
    // re-checking (bounded) while the database says sources
    // exist but the registry hasn't filled yet. An empty
    // registry is never cached as the final word.
    var loaded by remember {
        mutableStateOf(LoadedExtensions.all())
    }
    LaunchedEffect(installed) {
        // Learned sources visible here like every
        // installed source (owner 1.22.63): a saved
        // learned row whose instance is missing
        // (load race / twin state) registers now,
        // so its row, Browse and Uninstall show.
        val missing = installed.filter { row ->
            com.xanyme.app.data.isLearnedPkg(row.pkg) &&
                LoadedExtensions.sourcesOfPkg(row.pkg)
                    .isEmpty()
        }
        if (missing.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                for (row in missing) {
                    val domain = row.repoUrl
                        .removePrefix(
                            com.xanyme.app.data
                                .REPO_LEARNED_PREFIX)
                    com.xanyme.app.data.LearnedStore
                        .load(context, domain)
                        ?.let { profile ->
                            LoadedExtensions.register(
                                listOf(
                                    com.xanyme.app.data
                                        .LearnedSource(
                                            context, profile)
                                ), row.pkg)
                        }
                }
            }
        }
        loaded = LoadedExtensions.all()
    }
    LaunchedEffect(installed.isNotEmpty(), loaded.isEmpty()) {
        if (installed.isNotEmpty() && loaded.isEmpty()) {
            repeat(40) {
                kotlinx.coroutines.delay(500)
                val now = LoadedExtensions.all()
                if (now.isNotEmpty()) {
                    loaded = now
                    return@LaunchedEffect
                }
            }
        }
    }
    DisposableEffect(context) {
        val activity =
            context as? androidx.activity.ComponentActivity
        if (activity == null) {
            onDispose {}
        } else {
            val observer =
                androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event ==
                        androidx.lifecycle.Lifecycle.Event.ON_RESUME
                    ) {
                        loaded = LoadedExtensions.all()
                    }
                }
            activity.lifecycle.addObserver(observer)
            onDispose {
                activity.lifecycle.removeObserver(observer)
            }
        }
    }
    // Installed DB row per loaded source, matched by name (the same
    // join the management screen uses) for version/language/icon.
    // Patch 2: sources from a switched-off repository
    // vanish from this page (data kept; Repositories
    // turns them back on).
    val enabledRepos = com.xanyme.app.data.RepoSettings
        .enabledRepos(context)
    val rows = loaded.distinctBy { it.id }.map { source ->
        // Join by IDENTITY (registry package + name),
        // never name-first (Patch 4 reviewer): a pack
        // twin and a repo twin share a name, and the
        // wrong row decided visibility, origin and the
        // "Installed from storage" label. Name-only is
        // the last resort, and only when unique.
        val pkg = LoadedExtensions.pkgOf(source.id)
        val row = installed.firstOrNull {
            !pkg.isNullOrBlank() && it.pkg == pkg &&
                it.name.equals(source.name, true) &&
                com.xanyme.app.data.identityLanguage(
                    it.language
                ) == com.xanyme.app.data
                    .identityLanguage(source.lang)
        } ?: installed.firstOrNull {
            !pkg.isNullOrBlank() && it.pkg == pkg &&
                it.name.equals(source.name, true)
        } ?: installed.firstOrNull {
            it.id == source.id.toString() &&
                (pkg.isNullOrBlank() || it.pkg == pkg ||
                    it.pkg.isBlank())
        } ?: installed.filter {
            it.name.equals(source.name, true)
        }.singleOrNull()
        source to row
    }.filter { (_, row) ->
        row == null || com.xanyme.app.data.RepoSettings
            .isRowVisible(context, row)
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
            // Package from the matched database row, else from
            // the registry's record of the load (next-patch fix):
            // without the second source, an extension with no row
            // keyed per-section and splintered into one entry per
            // section — the "so many" wall the grouping exists to
            // prevent.
            val pkg = r.second?.pkg?.takeIf { it.isNotBlank() }
                ?: LoadedExtensions.pkgOf(r.first.id)?.takeIf { it.isNotBlank() }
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
                // The group's package: a database row's when one
                // matches, else the registry's own record of
                // where the source was loaded from (next-patch
                // fix — an extension whose install-time check
                // failed has no row, and keying the group on
                // "src:<id>" splintered it into one entry per
                // section and left it with no uninstall target).
                pkg = sections.firstNotNullOfOrNull { (_, row) ->
                    row?.pkg?.takeIf { it.isNotBlank() }
                } ?: sections.firstNotNullOfOrNull { (source, _) ->
                    LoadedExtensions.pkgOf(source.id)?.takeIf { it.isNotBlank() }
                } ?: "",
                sections = sections.sortedWith(
                    compareBy(
                        { languageName(it.second?.language ?: it.first.lang) },
                        { it.second?.name ?: it.first.name }
                    )
                )
            )
        }.sortedBy { it.name.lowercase() }
    }

    // Neighbour focus (1.17.9): when the group that held
    // focus is uninstalled, focus lands on the nearest
    // surviving group's row instead of dumping to the nav
    // rail (owner's 1.17.8 box test). Every row reports its
    // group key on focus; entry rows register the claim
    // target. See NeighbourFocus in Common.kt.
    val neighbourFocus = remember { com.xanyme.app.ui.components.NeighbourFocus() }
    com.xanyme.app.ui.components.rememberNeighbourFocusClaim(
        neighbourFocus,
        groups.map { it.key }
    )

    // One section's health, in plain words: the four-leg verdict
    // when one exists, else the live registry state. (Extracted
    // from the 1.1.9 row body — same words, same colours.)
    @Composable
    fun sectionHealth(source: eu.kanade.tachiyomi.animesource.AnimeCatalogueSource): Pair<String, Color> {
        val health by remember(source.id) {
            derivedStateOf {
                healthState.value[source.id] ?: SourceStatus.Unknown
            }
        }
        val test by remember(source.id) {
            derivedStateOf { testState.value[source.id] }
        }
        val stream by remember(source.id) {
            derivedStateOf { streamState.value[source.id] }
        }
        // Local copy: smart cast cannot see through the
        // delegated property below.
        val testNow = test
        return when {
            // Round 1: a check RUNNING now outranks the stored
            // verdict — the row must say "Checking…" while it
            // checks and land on the new verdict when it ends,
            // never sit on the old words (or spin forever).
            health is SourceStatus.Testing ->
                "Checking…" to MaterialTheme.colorScheme.onSurfaceVariant
            // Live proven Working (played/browsed/opened
            // on this device) outranks any older stored
            // failed check — status never lies against
            // proven use (owner 2026-12-18).
            health is SourceStatus.Working -> {
                // Catalog Working != stream ready (1.22.44).
                val streamWords = (
                    stream as?
                        com.xanyme.app.data.StreamStatus.Failing
                    )?.let { "Working · stream failing" }
                (streamWords ?: if ((health as? SourceStatus.Working)?.proof?.startsWith("Working ·") == true) (health as SourceStatus.Working).proof else "Working") to
                    MaterialTheme.colorScheme.onBackground
            }
            health is SourceStatus.NotProven ->
                (health as SourceStatus.NotProven)
                    .reason to
                    MaterialTheme.colorScheme.onSurfaceVariant
            testNow != null && testNow.allOk &&
                source !is com.xanyme.app.data.LearnedSource -> {
                // Stored verdict + stream mark together
                // (1.22.45 P2): a passed check never hides
                // a failing stream road.
                val streamWords = (
                    stream as?
                        com.xanyme.app.data.StreamStatus.Failing
                    )?.let { " · stream failing" }.orEmpty()
                ("Working — passed its check$streamWords") to
                    MaterialTheme.colorScheme.onBackground
            }
            testNow != null ->
                // One short plain line, muted not a long
                // red paragraph (owner 2026-12-18).
                testNow.summaryLine() to
                    MaterialTheme.colorScheme.onSurfaceVariant
            health is SourceStatus.Failed ->
                "Couldn't check — tap Browse to try it" to
                    MaterialTheme.colorScheme.onSurfaceVariant
            health is SourceStatus.Testing ->
                "Checking…" to MaterialTheme.colorScheme.onSurfaceVariant
            else ->
                "Not checked yet" to MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

    // Patch 1 (rows 340-341, owner 1.22.52 verdict):
    // the page top is ONE block used two ways. Phone
    // keeps it as the sticky header (owner: top fixed,
    // only the list scrolls = GOOD, keep exactly). TV
    // gets it as a plain first list item: no sticky /
    // overlay top, so sources can never hide behind
    // Manage/Repositories and D-pad scroll geometry is
    // the real list order (Down top buttons -> sources,
    // Up the reverse, no bounce).
    val sourcesTop: @Composable () -> Unit = {
          Column(
            modifier = Modifier.fillMaxWidth().background(
                if (isTv) com.xanyme.app.ui.tv.TvColors.Bg
                else com.xanyme.app.ui.components.Pack.Bg
            )
          ) {
            val reporter = LocalTvFocusReporter.current
            Row(
                modifier = Modifier.fillMaxWidth().padding(
                    top = if (isTv) 10.dp else 10.dp, bottom = 2.dp
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Sources",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = if (isTv) 26.sp else ad.sp(26f),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        // Both units named (1.3.0 fix): extensions
                        // (files installed) and sources (what they
                        // provide) — a bare count contradicted the
                        // management screen's number.
                        // Row 340 (owner 1.22.52): no
                        // explanation clutter at the top —
                        // the count alone, both faces.
                        installedCountText(groups.size, rows.size),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = if (isTv) 13.5.sp else ad.sp(15f),
                        modifier = Modifier.padding(top = if (isTv) 2.dp else 4.dp)
                    )
                }
                OutlinedButton(shape = RoundedCornerShape(12.dp), 
                    onClick = {
                        if (loaded.isEmpty()) {
                            // Patch 5 sweep: tap with
                            // nothing loaded was silent.
                            android.widget.Toast
                                .makeText(
                                    context,
                                    "No sources are " +
                                        "loaded yet — " +
                                        "install one " +
                                        "from Manage " +
                                        "sources.",
                                    android.widget.Toast
                                        .LENGTH_LONG
                                ).show()
                            return@OutlinedButton
                        }
                        if (healthState.value.values.any {
                                it is SourceStatus.Testing
                            }
                        ) {
                            return@OutlinedButton
                        }
                        // Re-run the four-leg check on every
                        // source. "Check all" is the viewer's
                        // own tap: manual (patch6) — Testing…
                        // on every row at once, checks in
                        // PARALLEL again (Round 1 shape; row
                        // 307's 1-wide pacing is for
                        // BACKGROUND checks only), each with
                        // its own hard timeout, app-scoped so
                        // leaving this page strands nothing.
                        SourceHealth.launchSelfTests(
                            LoadedExtensions.all(), db,
                            manual = true
                        )
                    },
                    // Round 1: while any check runs the button
                    // says so and waits; checking visibly ends
                    // when every check lands. Rows stay tappable
                    // throughout: selection is never blocked.
                    // Never disabled (1.22.8): this button is
                    // the page's initial-focus claimant, and a
                    // disabled claimant (empty list / checking)
                    // strands the D-pad. Guarded in onClick
                    // instead, always focusable.
                    modifier = Modifier
                        .then(
                            if (isTv) Modifier.height(48.dp)
                            else Modifier
                        )
                        .focusGate(checkGate)
                        .onFocusChanged { state ->
                            if (state.isFocused) {
                                reporter?.invoke(checkGate)
                            }
                        }
                        .then(
                            if (isTv) {
                                Modifier.focusProperties {
                                    // Row 341: Down from
                                    // Check all lands on
                                    // Manage, never jumps
                                    // past the top buttons;
                                    // Up stays (page top).
                                    // Left exits to the
                                    // rail via the host.
                                    down = manageGate.requester
                                    up = FocusRequester.Cancel
                                }
                            } else {
                                Modifier
                            }
                        )
                        .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1f)
                ) {
                    // Derived boolean: this label recomposes
                    // only when checking starts/stops, not on
                    // every source's status change (row 307).
                    val anyTesting by remember {
                        derivedStateOf {
                            healthState.value.values.any {
                                it is SourceStatus.Testing
                            }
                        }
                    }
                    Text(
                        if (anyTesting) {
                            "Checking…"
                        } else {
                            "Check all"
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        // Pull-to-refresh status (1.22.8, row 79), phone
        // only: the gesture's own hint until first pulled,
        // then checking / updates / up to date / failed —
        // the same words as Manage sources, never silent.
        if (!isTv && pullStatus != null) {
                Text(
                    pullStatus.orEmpty(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
        }
        // The management door at the TOP (owner,
        // 1.22.44): install/update/remove + repos, one
        // calm card right under the header, phone + TV —
        // beautiful, no clutter, same proved card design
        // and stationary geometry (fixed padding, one
        // title line, one subtitle line; nothing in it
        // resizes as health/update words change). Its box
        // shares the rows' card line (sidePad both sides)
        // and "Open \u203a" sits on the same trailing line
        // as Browse \u203a / Uninstall. TV D-pad order is
        // the list order: header, this card, then rows;
        // Left from the first item exits to the rail and
        // Right returns to the same place (page host).
        // Add source from files inside Manage stays at
        // Manage's top, unchanged.
            if (isTv) {
                // Row 341 (owner TV verdict 1.22.52): the
                // two doors are Manage-style buttons side
                // by side at a comfortable TV size — not
                // giant full-width banners with long
                // subtitles, nothing sticky over the
                // list. Down from either lands on the
                // first source below (real list order);
                // Up from the first source returns here;
                // Left from Manage exits to the rail
                // (host), Right from the rail returns to
                // the same place (reporter + host memory).
                Row(
                    modifier = Modifier.fillMaxWidth().padding(
                        top = 10.dp, bottom = 12.dp
                    ),
                    horizontalArrangement =
                        Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f).height(56.dp)
                            .focusGate(manageGate)
                            .onFocusChanged { state ->
                                if (state.isFocused) {
                                    reporter?.invoke(manageGate)
                                }
                            }
                            .focusProperties {
                                up = checkGate.requester
                                right = if (
                                    onOpenRepositories != null
                                ) {
                                    reposGate.requester
                                } else {
                                    FocusRequester.Cancel
                                }
                            }
                            .tvFocus(
                                true, RoundedCornerShape(14.dp),
                                focusedScale = 1f
                            )
                            .clip(RoundedCornerShape(14.dp))
                            .background(manageCardColor(false))
                            .clickable { onManageSources() }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Manage sources",
                            color = MaterialTheme.colorScheme
                                .onBackground,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1, softWrap = false,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "Open \u203a",
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1, softWrap = false
                        )
                    }
                    if (onOpenRepositories != null) {
                        Row(
                            modifier = Modifier.weight(1f)
                                .height(56.dp)
                                .focusGate(reposGate)
                                .onFocusChanged { state ->
                                    if (state.isFocused) {
                                        reporter?.invoke(reposGate)
                                    }
                                }
                                .focusProperties {
                                    up = checkGate.requester
                                    left = manageGate.requester
                                }
                                .tvFocus(
                                    true,
                                    RoundedCornerShape(14.dp),
                                    focusedScale = 1f
                                )
                                .clip(RoundedCornerShape(14.dp))
                                .background(manageCardColor(false))
                                .clickable {
                                    onOpenRepositories()
                                }
                                .padding(horizontal = 16.dp),
                            verticalAlignment =
                                Alignment.CenterVertically
                        ) {
                            Text(
                                "Repositories",
                                color = MaterialTheme.colorScheme
                                    .onBackground,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1, softWrap = false,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "Open \u203a",
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1, softWrap = false
                            )
                        }
                    }
                }
            } else {
            Column(
                modifier = Modifier.padding(
                    top = ad.dp(10f),
                    bottom = ad.dp(12f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGate(manageGate)
                        .onFocusChanged { state ->
                            if (state.isFocused) {
                                reporter?.invoke(manageGate)
                            }
                        }
                        .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .background(manageCardColor(false))
                        .clickable { onManageSources() }
                        .padding(if (isTv) 14.dp else ad.dp(12f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f)
                            .padding(
                                end = if (isTv) 12.dp else ad.dp(12f)
                            )
                    ) {
                        Text(
                            "Manage sources",
                            color = MaterialTheme.colorScheme
                                .onBackground,
                            fontSize = if (isTv) 17.sp else ad.sp(17f),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (isTv) {
                                "Install, update, remove, repositories."
                            } else {
                                "Install, update or remove sources, and browse the source lists"
                            },
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                            fontSize = if (isTv) 13.5.sp else ad.sp(14f),
                            // Fixed two-line geometry: the
                            // card never jumps as the
                            // subtitle wraps (1.22.45 P2).
                            maxLines = 1,
                            minLines = 1,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Text(
                        "Open \u203a",
                        // TV: small neutral chip, never white
                        // text on the primary pill (default
                        // accent is white = invisible, owner
                        // 1.22.31). No forced colour; the
                        // Settings accent is not spent here.
                        color = if (isTv) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontSize = if (isTv) 14.sp else ad.sp(15f),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = if (isTv) {
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    MaterialTheme.colorScheme
                                        .onBackground
                                        .copy(alpha = 0.10f)
                                )
                                .padding(
                                    horizontal = 10.dp,
                                    vertical = 5.dp
                                )
                        } else {
                            Modifier
                        }
                    )
                }
            }
        if (onOpenAddSite != null) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(bottom = if (isTv) 10.dp else ad.dp(12f))
                        .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .background(manageCardColor(false))
                        .clickable { onOpenAddSite() }
                        .padding(if (isTv) 14.dp else ad.dp(12f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Add site · Beta",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = if (isTv) 17.sp else ad.sp(17f),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Paste any anime site — Xanyme learns it",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = if (isTv) 13.5.sp else ad.sp(14f),
                            maxLines = 1, minLines = 1,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Text(
                        "Open \u203a",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = ad.sp(15f),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1, softWrap = false
                    )
                }
        }
        if (onOpenRepositories != null) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(bottom = if (isTv) 10.dp else ad.dp(12f))
                        .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .background(manageCardColor(false))
                        .clickable { onOpenRepositories() }
                        .padding(if (isTv) 14.dp else ad.dp(12f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Repositories",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = if (isTv) 17.sp else ad.sp(17f),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Yuzono · Salman · Seanime — turn a whole list on or off",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = if (isTv) 13.5.sp else ad.sp(14f),
                            maxLines = 1, minLines = 1,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Text(
                        "Open \u203a",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = ad.sp(15f),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1, softWrap = false
                    )
                }
        }
            }
          }
    }
    val installedBody: @Composable () -> Unit = {
    PhonePullToRefresh(
        isTv = isTv,
        isRefreshing = pullRefreshing,
        onRefresh = { refreshForUpdates() }
    ) {
    LazyColumn(
        // Opaque page background before the padding: no
        // white/transparent break at the gutters (owner,
        // 1.22.27), same colour the shell paints behind us.
        modifier = Modifier.fillMaxSize()
            .background(
                if (isTv) {
                    com.xanyme.app.ui.tv.TvColors.Bg
                } else {
                    com.xanyme.app.ui.components.Pack.Bg
                }
            )
            .padding(horizontal = sidePad),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            // TV stable alignment (owner 2026-12-18): the
            // shell insets left du(78) / right du(24), so
            // the cards hugged the right edge. +du(54) end
            // makes both page lines equal at EVERY window
            // scale (1.22.55 patch 1: fixed 54dp matched
            // only at the 960x540 reference, so the column
            // jumped against Manage elsewhere — the zoom
            // the owner reported). Phone unchanged.
            end = if (isTv && shellFocus?.currentRoute == "installed") {
                du(54f)
            } else {
                0.dp
            },
            bottom = if (isTv) 24.dp else navClearance
        )
    ) {
        // Rows 340-341: phone top stays FIXED (sticky,
        // owner GOOD); TV top is a normal first item
        // that scrolls away with the list — no overlay,
        // no source hiding behind the top buttons.
        if (isTv) {
            item(key = "sources-top") { sourcesTop() }
        } else {
            stickyHeader { sourcesTop() }
        }
        if (loaded.isEmpty()) {
            item {
                Column(modifier = Modifier.padding(top = 24.dp)) {
                    Text(
                        // Database has rows but the registry
                        // is still loading (cold return): say
                        // loading, never "none installed".
                        if (installed.isNotEmpty()) {
                            "Loading your sources…"
                        } else {
                            "No sources are installed yet. Sources are where the anime comes from — open Manage sources above and install one to start watching."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp
                    )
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
                    // Row 350: provenance under every
                    // name — Seanime / Yuzono / Salman /
                    // Installed from storage / Sources
                    // pack — so same-name twins from
                    // different origins never read as
                    // duplicates. Health stays keyed by
                    // this source's own id.
                    subLine = "${languageName(row?.language ?: source.lang)}  \u00b7  v${row?.version ?: "?"}  \u00b7  " +
                        com.xanyme.app.data
                            .sourceProvenanceLabel(
                                row?.repoUrl,
                                row?.origin,
                                row?.pkg
                                    ?: LoadedExtensions
                                        .pkgOf(source.id)
                            ) + ((source as?
                                com.xanyme.app.data
                                    .LearnedSource)
                                ?.profile?.domain
                                ?.let { "  \u00b7  " + it }
                                .orEmpty())
                    val h = sectionHealth(source)
                    val learned = source as?
                        com.xanyme.app.data.LearnedSource
                    healthText = learned?.profile
                        ?.statusLabel ?: h.first
                    healthColor = h.second
                } else {
                    subLine = "v${firstRow?.version ?: "?"}  \u00b7  ${group.sections.size} sections  \u00b7  " +
                        com.xanyme.app.data
                            .sourceProvenanceLabel(
                                firstRow?.repoUrl,
                                firstRow?.origin,
                                firstRow?.pkg
                                    ?: group.pkg
                                        .takeIf {
                                            it.isNotBlank()
                                        }
                            )
                    // This group's slice only (row 307): the
                    // summary recomposes when THIS group's
                    // counts change, not on any source update.
                    val sectionIds = group.sections.map { it.first.id }
                    val summary by remember(sectionIds) {
                        derivedStateOf {
                            var working = 0
                            var failed = 0
                            for (id in sectionIds) {
                                val t = testState.value[id]
                                val h = healthState.value[id]
                                when {
                                    h is SourceStatus.NotProven -> Unit
                                    h is SourceStatus.Working ||
                                        (t != null && t.allOk) -> working++
                                    (t != null && !t.allOk) ||
                                        h is SourceStatus.Failed -> failed++
                                }
                            }
                            val streamFailing = sectionIds.count {
                                streamState.value[it] is
                                    com.xanyme.app.data.StreamStatus.Failing
                            }
                            Triple(working, failed, streamFailing)
                        }
                    }
                    val (working, failed, streamFailing) = summary
                    healthText = extensionCheckSummary(
                        group.sections.size, working, failed
                    ) + if (streamFailing > 0) {
                        " · stream failing"
                    } else {
                        ""
                    }
                    healthColor = when {
                        failed > 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onBackground
                    }
                }
                // The row itself is InstalledEntryRow (next-patch
                // fix): extracted so its focus structure — no
                // clickable container, the content its own stop,
                // Uninstall a real button beside it — is
                // contract-tested. See its own comment.
                // 1.17.9: the wrapper reports the group's focus
                // for the neighbour-focus memory, and the row
                // registers its claim target with it.
                val reporter = LocalTvFocusReporter.current
                Box(
                    modifier = Modifier.onFocusChanged { state ->
                        if (state.hasFocus) {
                            neighbourFocus.focusedKey = group.key
                            if (isTv) reporter?.invoke(
                                neighbourFocus.gateFor(group.key)
                            )
                        }
                    }
                ) {
                InstalledEntryRow(
                    // Package half included: a healed row
                    // with repoUrl "" still marks OUR
                    // SOURCE (reviewer P2).
                    isOurSource = group.sections.any {
                        isOurSource(it.second?.repoUrl, group.pkg, it.second?.origin)
                    },
                    name = group.name,
                    subLine = subLine,
                    healthText = healthText,
                    healthColor = healthColor,
                    iconBitmap = iconBitmap,
                    browseLabel = if (single != null) "Browse ›" else null,
                    isTv = isTv,
                    claimGate = neighbourFocus.gateFor(group.key),
                    onContentClick = {
                        if (single != null) {
                            onOpenSourcePage(single.first.id)
                        } else if (group.key in collapsedKeys) {
                            collapsedKeys = collapsedKeys - group.key
                        } else {
                            collapsedKeys = collapsedKeys + group.key
                        }
                    },
                    // No target (no row and no package anywhere)
                    // means nothing removable can be named: the
                    // row then carries no Uninstall button at all,
                    // honestly, instead of a dead one.
                    onUninstallRequest = group.uninstallTarget()?.let {
                        { uninstallGroup = group }
                    }
                )
                }
            }
            // The sections inside a multi-source entry: each
            // keeps its own name/language, its own check words
            // and its own Browse door — grouped, not merged.
            // Filed under the entry, not hidden by it: the entry
            // folds them away only when the viewer taps it shut.
            if (group.sections.size > 1 && group.key !in collapsedKeys) {
                itemsIndexed(group.sections, key = { _, it -> "sec-${group.key}-${it.first.id}" }) { _, (source, row) ->
                    val (healthText, healthColor) = sectionHealth(source)
                    val sectionName = row?.name ?: source.name
                    val langName = languageName(row?.language ?: source.lang)
                    // The row itself is InstalledSectionRow
                    // (next-patch fix): the same focus structure
                    // as the entry row — content its own stop,
                    // Uninstall a real button beside it. Its
                    // button removes the WHOLE extension (a
                    // section is not removed alone — one file),
                    // and the confirmation says so.
                    // 1.17.9: focus on a section row reports
                    // its GROUP's key to the neighbour-focus
                    // memory (the group is the removable unit).
                    Box(
                        modifier = Modifier.onFocusChanged { state ->
                            if (state.hasFocus) neighbourFocus.focusedKey = group.key
                        }
                    ) {
                    InstalledSectionRow(
                        isOurSource = isOurSource(
                            row?.repoUrl, group.pkg, row?.origin
                        ),
                        title = if (sectionName == group.name) langName
                        else "$sectionName  \u00b7  $langName",
                        healthText = healthText,
                        healthColor = healthColor,
                        isTv = isTv,
                        onBrowse = { onOpenSourcePage(source.id) },
                        onUninstallRequest = group.uninstallTarget()?.let {
                            { uninstallGroup = group }
                        }
                    )
                    }
                }
            }
        }
    }
    } // PhonePullToRefresh
    }
    // TV tab door (1.22.24): page host owns entry/return
    // focus like every tab page — entry lands on the first
    // installed source (Manage sources when none), Left
    // exits to the rail Sources door, Right returns to the
    // same row, Back goes Home (shell) / pops (own handler).
    if (isTv && shellFocus != null) {
        TvPageFocusHost(
            route = "installed",
            coordinator = shellFocus,
            // Entry lands on the first installed row (Manage
            // sources when none — it now sits right under
            // the header and is always composed, so it is
            // also the honest fallback anchor's neighbour;
            // the header's Check all stays the anchor).
            preferredTargetGate = groups.firstOrNull()
                ?.let { neighbourFocus.gateFor(it.key) } ?: manageGate,
            fallbackAnchorGate = checkGate,
            modifier = Modifier.fillMaxSize()
        ) { _ -> installedBody() }
    } else {
        installedBody()
    }

    // Uninstall confirmation: the same shape and the same
    // safety as the management screen's — focus starts on
    // Cancel, and the words name exactly what goes. For a
    // multi-section extension that is the WHOLE extension, every
    // section, because the file is one file. Opened directly by
    // the rows' Uninstall button (or the Menu key) — the
    // intermediate actions menu of 1.3.0 is gone with the
    // long-press that fed it; its one action was Uninstall, and
    // the button now asks the same question in one step, exactly
    // as the management screen's button does.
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = (if (isTv) Modifier.tvInitialFocus() else Modifier)
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.03f, ringColor = MaterialTheme.colorScheme.onPrimary)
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.03f, ringColor = Color.White)
                    ) { Text("Uninstall", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }
}

/**
 * The remote Menu key, as a courtesy path to a row's actions:
 * a discrete KeyDown event — no repeats, no timing window — so
 * it cannot misfire the way a long-press detector can. Nothing
 * depends on it (many remotes have no Menu key): the visible
 * Uninstall button on the row is the door; this only saves a
 * Right-press for remotes that carry the key.
 */
internal fun Modifier.menuKeyAction(onMenu: () -> Unit): Modifier =
    onPreviewKeyEvent { event ->
        if (event.key == Key.Menu && event.type == KeyEventType.KeyDown) {
            onMenu()
            true
        } else {
            false
        }
    }

/**
 * One extension's entry row on this page (extracted as a seam,
 * next-patch fix, so its focus structure is contract-tested —
 * the InstalledSourceRow / SourceBrowseHeader pattern).
 *
 * WHY IT IS SHAPED THIS WAY — the removal history, so nobody
 * re-adds the trap: the row used to be ONE press target for its
 * whole width (a key-preview long-press detector in front of a
 * combinedClickable, copied from PosterCard), and Uninstall hid
 * behind the long-press. On the owner's Jio remote neither half
 * of that mechanism fires: a held OK arrives as key repeats and
 * the detector's read of the framework long-press flag waits on
 * a KeyUp form the box does not deliver, while
 * combinedClickable's long-press is a pointer-gesture detector
 * and a remote sends no pointer events at all. He long-pressed
 * and nothing showed ("It didn't show — can't delete"). The
 * wiring is REMOVED, not kept beside the button: dead wiring
 * that fires on touch devices and never on the remote is a
 * trap for the next reader, and a late-firing long-press under
 * a focused row could double-open the confirmation.
 *
 * The structure now mirrors the management row (the 1.2.0 item
 * 6a fix, box-proven): the container takes NO click and NO
 * focus, so no focusable child is trapped inside it; the
 * leading content is its own clickable stop (browse for a
 * single-section entry, fold/open for a group); Uninstall is a
 * real OutlinedButton beside it — always composed when the
 * extension has a removable target, always visible, its own
 * focus stop reached by pressing Right. Browse stays the
 * primary press: the content stop is the wide first stop and
 * OK on it does what the row always did. tvRowFocus rings the
 * whole row while any stop inside holds focus.
 */
@Composable
internal fun InstalledEntryRow(
    name: String,
    subLine: String,
    healthText: String,
    healthColor: Color,
    iconBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    browseLabel: String?,
    isTv: Boolean,
    onContentClick: () -> Unit,
    onUninstallRequest: (() -> Unit)?,
    claimGate: com.xanyme.app.ui.components.FocusGate? = null,
    // Pack sources show like any other source,
    // same as Manage.
    isOurSource: Boolean = false
) {
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    // Previous design restored (owner, 2026-12-18), both
    // faces one shape. Gridlines (normal phone tier; the
    // ad scale shrinks every value together on smaller
    // phones, TV uses the same dp inside its safe frame):
    //   page text / card box   sidePad (20dp normal)
    //   card inner padding     12dp
    //   icon column            44dp, centre sidePad + 34dp
    //   label line             sidePad + 12 + 44 + 16dp
    //   trailing line          card right edge - 12dp,
    //     shared by Browse \u203a and Uninstall below it.
    // Three full lines, never cut: name (17sp), language
    // \u00b7 version (14sp), health (13sp) — each wraps in
    // full, no ellipsis, no merged meta line. Uninstall
    // sits BELOW, right-aligned on the trailing line; it
    // never squeezes the text lines. TV D-pad: Down from
    // the content stop reaches Uninstall, Down again the
    // next row, Manage sources last at the page bottom.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = if (isTv) 10.dp else ad.dp(14f),
                bottom = 4.dp
            )
            .tvRowFocus(
                isTv,
                RoundedCornerShape(if (isTv) 20.dp else 28.dp)
            )
            .clip(
                RoundedCornerShape(if (isTv) 20.dp else 28.dp)
            )
            .background(manageCardColor(isOurSource))
            .padding(if (isTv) 14.dp else ad.dp(12f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .then(
                    if (claimGate != null) {
                        Modifier.focusGate(claimGate)
                    } else {
                        Modifier
                    }
                )
                .then(
                    if (onUninstallRequest != null) {
                        Modifier.menuKeyAction { onUninstallRequest() }
                    } else {
                        Modifier
                    }
                )
                .clickable { onContentClick() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            // The extension's own icon (Aniyomi shows it
            // too); a letter tile when it can't be read.
            Box(
                modifier = Modifier
                    .size(if (isTv) 44.dp else ad.dp(44f))
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        MaterialTheme.colorScheme.onBackground
                            .copy(alpha = 0.10f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (iconBitmap != null) {
                    androidx.compose.foundation.Image(
                        bitmap = iconBitmap,
                        contentDescription = null,
                        modifier = Modifier.size(
                            if (isTv) 40.dp else ad.dp(40f)
                        )
                    )
                } else {
                    Text(
                        name.trim().firstOrNull()
                            ?.uppercase() ?: "?",
                        color = MaterialTheme.colorScheme
                            .onBackground,
                        fontSize = if (isTv) 20.sp else ad.sp(20f),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f)
                    .padding(
                        start = if (isTv) 14.dp else ad.dp(16f)
                    )
            ) {
                // Full name on its own line, wraps whole.
                Text(
                    name,
                    color = MaterialTheme.colorScheme
                        .onBackground,
                    fontSize = if (isTv) 17.sp else ad.sp(17f),
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    // Language \u00b7 version in full; the
                    // small Ours mark rides this short line
                    // so it never squeezes the name.
                    Text(
                        subLine,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant,
                        fontSize = if (isTv) 13.sp else ad.sp(14f),
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                // Health on its own third line, wraps in
                // full — "Working \u2014 passed its check"
                // / the failure reason, never ellipsised.
                Text(
                    healthText,
                    color = healthColor,
                    fontSize = if (isTv) 13.sp else ad.sp(13f),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (browseLabel != null) {
                Text(
                    browseLabel,
                    color = if (isTv) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontSize = if (isTv) 14.sp else ad.sp(15f),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .padding(
                            start = if (isTv) 16.dp else ad.dp(12f)
                        )
                        .then(
                            if (isTv) {
                                // Small neutral chip (see
                                // Open above): no white-on-
                                // white primary pill.
                                Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        MaterialTheme.colorScheme
                                            .onBackground
                                            .copy(alpha = 0.10f)
                                    )
                                    .padding(
                                        horizontal = 10.dp,
                                        vertical = 5.dp
                                    )
                            } else {
                                Modifier
                            }
                        )
                )
            }
        }
        if (onUninstallRequest != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (isTv) 8.dp else ad.dp(8f)),
                contentAlignment = Alignment.CenterEnd
            ) {
                OutlinedButton(
                    onClick = onUninstallRequest,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1f)
                ) {
                    Text(
                        "Uninstall",
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * One section's row inside a multi-source entry (extracted as a
 * seam with [InstalledEntryRow], next-patch fix). Same focus
 * structure, same reasoning: the content is its own clickable
 * stop (it browses THIS section — the row's primary press), and
 * the Uninstall button below it removes the WHOLE extension —
 * a section is one file with its siblings, and the
 * confirmation it opens says exactly that. The row shares
 * the entry row's gridlines exactly (card box, icon column,
 * label line, trailing line) — see InstalledSectionRow.
 */
@Composable
internal fun InstalledSectionRow(
    title: String,
    healthText: String,
    healthColor: Color,
    isTv: Boolean,
    onBrowse: () -> Unit,
    onUninstallRequest: (() -> Unit)?,
    isOurSource: Boolean = false
) {
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    // Same gridlines as the entry row (owner, 2026-12-18):
    // the card box shares the entry's left/right lines (no
    // indent step), a centred dot holds the 44dp icon
    // column so the label line matches the entry's exactly,
    // Browse \u203a and Uninstall below it share the
    // trailing line (card right edge - 12dp). Title and
    // health wrap in full, never cut.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp)
            .tvRowFocus(
                isTv,
                RoundedCornerShape(if (isTv) 20.dp else 12.dp)
            )
            .clip(
                RoundedCornerShape(if (isTv) 20.dp else 12.dp)
            )
            .background(manageCardColor(isOurSource))
            .padding(if (isTv) 14.dp else ad.dp(12f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .then(
                    if (onUninstallRequest != null) {
                        Modifier.menuKeyAction { onUninstallRequest() }
                    } else {
                        Modifier
                    }
                )
                .clickable { onBrowse() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(if (isTv) 44.dp else ad.dp(44f)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isTv) 8.dp else ad.dp(8f))
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            MaterialTheme.colorScheme
                                .onSurfaceVariant
                        )
                )
            }
            Column(
                modifier = Modifier.weight(1f)
                    .padding(
                        start = if (isTv) 14.dp else ad.dp(16f)
                    )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title,
                        color = MaterialTheme.colorScheme
                            .onBackground,
                        fontSize = if (isTv) 16.sp else ad.sp(16f),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                Text(
                    healthText,
                    color = healthColor,
                    fontSize = if (isTv) 13.sp else ad.sp(13f),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Text(
                "Browse \u203a",
                color = if (isTv) {
                    MaterialTheme.colorScheme.onBackground
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                fontSize = if (isTv) 14.sp else ad.sp(15f),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .padding(
                        start = if (isTv) 16.dp else ad.dp(12f)
                    )
                    .then(
                        if (isTv) {
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    MaterialTheme.colorScheme
                                        .onBackground
                                        .copy(alpha = 0.10f)
                                )
                                .padding(
                                    horizontal = 10.dp,
                                    vertical = 5.dp
                                )
                        } else {
                            Modifier
                        }
                    )
            )
        }
        if (onUninstallRequest != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (isTv) 8.dp else ad.dp(8f)),
                contentAlignment = Alignment.CenterEnd
            ) {
                OutlinedButton(
                    onClick = onUninstallRequest,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1f)
                ) {
                    Text(
                        "Uninstall",
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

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
 * matched no DB row still gets a target, synthesised from its
 * package alone: the routine then deletes the file, unregisters
 * the sections and clears their verdicts/picks/pairings, and
 * its row expansion finds any rows the package does have. That
 * fallback used to be dead code in practice (next-patch fix):
 * the group's package itself came from a matched row, so a
 * row-less group had package "" and this returned null — no
 * Uninstall button could ever be composed for exactly the
 * extensions that needed it most (the two whose install-time
 * checks failed). The package now also comes from the
 * registry's record of the load, so the synthesis is live.
 * Only a group with neither a row nor a package anywhere has
 * nothing removable to name.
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
