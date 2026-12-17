package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.graphics.Color
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.ExtensionLoader
import com.xanyme.app.data.InstalledSource
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.REPO_BUILTIN
import com.xanyme.app.data.REPO_SALMAN
import com.xanyme.app.data.REPO_YUZONO
import com.xanyme.app.data.RepoIndex
import com.xanyme.app.data.SourceHealth
import com.xanyme.app.data.SourceInfo
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.data.SourceUpdates
import com.xanyme.app.data.V1_SHORTLIST
import com.xanyme.app.data.catalogueAvailable
import com.xanyme.app.data.sourceIdentityKey
import com.xanyme.app.data.userReason
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.tv.LocalTvFocusReporter
import com.xanyme.app.ui.tv.LocalTvSafeFrame
import com.xanyme.app.ui.tv.LocalTvShellFocus
import com.xanyme.app.ui.tv.TvPageFocusHost
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.DividerDark
import com.xanyme.app.ui.theme.SurfaceDark
import com.xanyme.app.ui.theme.SurfaceFill
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Display name for a source language code, for section headers. */
fun languageName(code: String): String = when (code.lowercase()) {
    "en" -> "English"
    "hi" -> "Hindi"
    "ja" -> "Japanese"
    "ko" -> "Korean"
    "zh" -> "Chinese"
    "es" -> "Spanish"
    "ar" -> "Arabic"
    "de" -> "German"
    "fr" -> "French"
    "id" -> "Indonesian"
    "pt" -> "Portuguese"
    "ru" -> "Russian"
    "tr" -> "Turkish"
    "vi" -> "Vietnamese"
    "th" -> "Thai"
    "it" -> "Italian"
    "multi" -> "Multiple languages"
    else -> code.uppercase()
}

/** Short repo label for a row, so the viewer knows which repo a
 *  source installs from (plan Step 2). */
fun repoDisplayName(repoUrl: String): String = when {
    repoUrl == REPO_BUILTIN -> "Built-in"
    repoUrl.contains("yuzono", ignoreCase = true) -> "Yuzono"
    repoUrl.contains("salmanbappi", ignoreCase = true) -> "Salman"
    else -> {
        // Custom repo: host alone collides when two repos
        // share a host — name owner/repo path parts too.
        val clean = repoUrl.substringBefore('?').substringBefore('#')
            .removePrefix("https://").removePrefix("http://")
            .removeSuffix("index.min.json").trim('/')
        val parts = clean.split('/').filter { it.isNotBlank() }
        when {
            parts.size >= 3 -> parts[1] + "/" + parts[2]
            parts.size == 2 -> parts[0] + "/" + parts[1]
            parts.isNotEmpty() -> parts[0]
            else -> "Added repo"
        }
    }
}

/**
 * Repo URL as shown in the Add Repo dialog: scheme, host
 * and path only. A pasted repo link can carry a token in
 * its query (or userinfo) — that secret must not sit on
 * screen in plain text (reviewer P2); the stored URL
 * itself is untouched.
 */
internal fun maskRepoUrlForDisplay(url: String): String {
    val noFragment = url.substringBefore('#')
    val hasQuery = '?' in noFragment
    var base = noFragment.substringBefore('?')
    // Strip userinfo: https://user:pass@host/… -> https://host/…
    val schemeEnd = base.indexOf("://")
    if (schemeEnd >= 0) {
        val rest = base.substring(schemeEnd + 3)
        val slash = rest.indexOf('/')
        val authority = if (slash >= 0) rest.substring(0, slash) else rest
        if ('@' in authority) {
            val host = authority.substringAfterLast('@')
            val tail = if (slash >= 0) rest.substring(slash) else ""
            base = base.substring(0, schemeEnd + 3) + host + tail
        }
    }
    return if (hasQuery) "$base?…hidden" else base
}

/**
 * TV text-field OK key (search + Add Repo fields): focus
 * alone never opens the keyboard, OK/Enter/NumPadEnter
 * KeyDown starts editing — and the matching KeyUp is
 * consumed too (reviewer P2), so the release cannot fall
 * through to a click/default action on the now-editing
 * field. KeyDown while already editing is left to the
 * field/IME.
 */
private fun Modifier.tvFieldOkKey(
    editing: Boolean,
    onStartEditing: () -> Unit
): Modifier = onPreviewKeyEvent { event ->
    val ok = event.key ==
        androidx.compose.ui.input.key.Key.DirectionCenter ||
        event.key == androidx.compose.ui.input.key.Key.Enter ||
        event.key == androidx.compose.ui.input.key.Key.NumPadEnter
    when {
        !ok -> false
        event.type ==
            androidx.compose.ui.input.key.KeyEventType.KeyDown &&
            !editing -> {
            onStartEditing()
            true
        }
        event.type ==
            androidx.compose.ui.input.key.KeyEventType.KeyUp -> true
        else -> false
    }
}

/**
 * The two "Start here" picks (owner, 1.1.1): the recommended first
 * source in each repo — 123Anime in Yuzono, 1MinDrama in Salman.
 * Matched by the source's real name as the repo index reports it.
 */
private val START_HERE_NAMES = setOf("123Anime", "1MinDrama")

private fun isStartHere(src: SourceInfo): Boolean =
    START_HERE_NAMES.any { it.equals(src.name, ignoreCase = true) }

/**
 * The fetched repo catalogue, cached for the process
 * (1.22.9): entering Sources used to re-fetch both repo
 * indexes on EVERY entry — on TV that ran on every
 * Anime/Source pill switch, so the switch felt stuck and
 * then jumped. A fresh cache (under [STALE_MS]) is shown
 * as-is with no fetch; a stale or empty cache fetches on
 * entry exactly as before, and the manual Refresh button
 * / pull-to-refresh always fetch. Only a COMPLETE fetch
 * (every repo answered, rows in hand) stamps the cache
 * fresh and replaces the catalogue — a partial fetch
 * (one repo down) never replaces a full catalogue with
 * half of one and never stamps, so the next entry
 * retries (1.22.9 fresh review). The stranded-extension
 * heal and the update check run on EVERY entry, fresh
 * cache included: the cache skips the fetch, nothing else.
 */
private object SourcesCatalogueCache {
    const val STALE_MS: Long = 10 * 60_000L
    var available: List<SourceInfo> = emptyList()
    var fetchedAtMs: Long = 0L

    fun isFresh(nowMs: Long): Boolean =
        available.isNotEmpty() && nowMs - fetchedAtMs < STALE_MS
}

/**
 * Pull-to-refresh for the phone Sources lists (1.22.8, row
 * 79: owner's "It should be pull to refresh" — the Refresh
 * button alone, a screen deep in Manage sources, was not
 * enough). Phone only: TV keeps its D-pad Refresh button and
 * this wrapper composes the list exactly as before, so no TV
 * focus path moves. The pull calls the SAME refresh the
 * button calls; the button stays. PullToRefreshBox is in
 * the material3 this BOM resolves (2024.12.01 -> 1.3.1,
 * verified in the cached AAR), experimental opt-in here.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun PhonePullToRefresh(
    isTv: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    content: @Composable () -> Unit
) {
    if (isTv) {
        content()
    } else {
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            content()
        }
    }
}

/**
 * Sources catalogue (1.22.11: a TV rail door / tab route —
 * the Home Anime/Source pill is removed). On TV inside the
 * shell the page is wrapped in [TvPageFocusHost] like every
 * other tab page: rail Right / re-select enters on Refresh
 * (or the last row the viewer left, scroll-then-claim),
 * Left from the page exits to the rail's Sources item, and
 * Back pops to wherever the viewer came from (Home from the
 * rail). Reopening the app starts on Home — no restored tab
 * can strand the viewer here (row 100). Phone is unwrapped,
 * exactly as shipped.
 */
@Composable
fun SourcesScreen(
    isTv: Boolean,
    db: AppDatabase,
    onOpenSourcePage: (Long) -> Unit,
    highlightGuidance: Boolean = false,
    onBack: (() -> Unit)? = null,
    entryGate: com.xanyme.app.ui.components.FocusGate? = null,
    claimInitialFocus: Boolean = true
) {
    val shellFocus = LocalTvShellFocus.current
    val gate = entryGate ?: remember { FocusGate() }
    // First-install guidance claims the first Install instead
    // of Refresh (body reports it); the host stands down then
    // so the two claims never race.
    var installClaimsFocus by remember { mutableStateOf(false) }
    if (isTv && shellFocus != null) {
        TvPageFocusHost(
            route = "sources",
            coordinator = shellFocus,
            preferredTargetGate = gate,
            fallbackAnchorGate = gate,
            claimEnabled = !installClaimsFocus
        ) { _ ->
            SourcesScreenBody(
                isTv = isTv,
                db = db,
                onOpenSourcePage = onOpenSourcePage,
                highlightGuidance = highlightGuidance,
                onBack = onBack,
                entryGate = gate,
                claimInitialFocus = claimInitialFocus,
                onInstallClaimsFocus = { installClaimsFocus = it }
            )
        }
    } else {
        SourcesScreenBody(
            isTv = isTv,
            db = db,
            onOpenSourcePage = onOpenSourcePage,
            highlightGuidance = highlightGuidance,
            onBack = onBack,
            entryGate = entryGate,
            claimInitialFocus = claimInitialFocus
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun SourcesScreenBody(
    isTv: Boolean,
    db: AppDatabase,
    onOpenSourcePage: (Long) -> Unit,
    highlightGuidance: Boolean = false,
    onBack: (() -> Unit)? = null,
    entryGate: com.xanyme.app.ui.components.FocusGate? = null,
    claimInitialFocus: Boolean = true,
    onInstallClaimsFocus: (Boolean) -> Unit = {}
) {
    // Own Back handling (1.17.11, audit B3): registered ONLY
    // when a caller passes onBack (the route caller passes
    // the pop). On TV this registers after the shell's
    // tab-route handler, so Back pops to the previous screen
    // — Home when Sources was opened from the rail, Details/
    // player when opened from there. The search-editing and
    // uninstall-dialog handlers register later still and win
    // while they are up.
    if (onBack != null) {
        androidx.activity.compose.BackHandler { onBack() }
    }
    val context = LocalContext.current
    // Null until Room first emits: guidance must not flash
    // "install a source" at a viewer who has sources (1.22.4).
    val installedOrNull by db.source().all().collectAsState(initial = null)
    val installed = installedOrNull ?: emptyList()
    // The Enabled/Disabled switches take effect immediately
    // (1.17.11, audit B1): every row change re-applies the flags
    // to the live registry, so a source switched off here stops
    // matching / resolving / playing without an app restart.
    LaunchedEffect(installed) {
        LoadedExtensions.applyEnabledStates(installed)
    }
    val healthStatuses by SourceHealth.statuses.collectAsState()
    // 1.22.9: start from the process catalogue cache so a
    // re-entry paints the list immediately; loading only
    // when there is nothing cached to show.
    var available by remember { mutableStateOf(SourcesCatalogueCache.available) }
    var loading by remember { mutableStateOf(SourcesCatalogueCache.available.isEmpty()) }
    // Pull indicator only for an actual pull (1.22.8): the
    // initial catalogue load also runs through loading, and
    // the pull spinner must not greet the viewer on entry.
    var pullRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(loading) {
        if (!loading) pullRefreshing = false
    }
    var lastChecked by remember {
        mutableStateOf(
            when {
                SourcesCatalogueCache.available.isEmpty() -> "Not checked yet"
                System.currentTimeMillis() - SourcesCatalogueCache.fetchedAtMs < 60_000L ->
                    "Last checked: just now"
                else -> "Last checked: recently"
            }
        )
    }
    // Round 1: installs/updates in flight are SETS, not single
    // slots — one source installing or checking never disables
    // another row's buttons (selection is never blocked by
    // another source's work).
    var installingIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var installErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // Source updates (1.1.4): the package currently being updated,
    // per-package update failures, and the versionCodes read from
    // the APK files on disk (for installs whose DB record predates
    // versionCode recording — detection reads the file itself).
    var updatingPkgs by remember { mutableStateOf<Set<String>>(emptySet()) }
    var updateErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var diskCodes by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    // The installed row whose Uninstall is being confirmed.
    var uninstallTarget by remember { mutableStateOf<InstalledSource?>(null) }
    // Catalogue search (1.2.0, item 6c): the standard TV pattern —
    // tap the box, the system keyboard opens, typing filters BOTH
    // the installed rows and the available catalogue (across both
    // repos while a search is active).
    var query by remember { mutableStateOf("") }
    val searching = query.isNotBlank()
    val loadErrors by LoadedExtensions.loadErrors.collectAsState()
    val scope = rememberCoroutineScope()
    // Compact premium (1.22.11): inside the TV shell the
    // shell already insets this tab page clear of the rail
    // and safe frame — adding SafeMargins again (the old
    // embedded-under-the-pill shape) squeezed the rows into
    // a narrow, tall column (owner photo: huge). In-shell
    // TV therefore adds no side pad; direct/phone keep theirs.
    // 1.22.24: Manage is full-screen over the installed
    // tab (no rail, no shell inset) — it owns SafeMargins.
    val inTvShell = isTv &&
        (LocalTvShellFocus.current?.currentRoute
            ?.let { it in com.xanyme.app.ui.tv.TV_TAB_ROUTES }
            ?: false)
    val sidePad = if (inTvShell) {
        0.dp
    } else {
        com.xanyme.app.ui.components.SafeMargins.margin(context, isTv)
    }
    // Deep-scroll return (1.22.11): the list place survives
    // a drill into a source page and back (saveable per nav
    // entry), instead of resetting to the top every return.
    val listState = androidx.compose.runtime.saveable.rememberSaveable(
        saver = androidx.compose.foundation.lazy.LazyListState.Saver
    ) { androidx.compose.foundation.lazy.LazyListState() }

    // Source update detection (1.1.4): the repo index rows by
    // package — every source of one extension shares the extension's
    // version — compared against what is installed. Detection runs
    // off the index this screen already fetches when it opens; no
    // background service, no notifications.
    val repoByPkg = remember(available) {
        available.filter { it.pkg.isNotBlank() }
            .groupBy { it.pkg }
            .mapValues { it.value.first() }
    }
    fun installedCodeOf(row: InstalledSource): Int =
        if (row.versionCode > 0) row.versionCode else diskCodes[row.pkg] ?: 0
    fun updateRepoFor(row: InstalledSource): SourceInfo? {
        val repo = repoByPkg[row.pkg] ?: return null
        return if (
            SourceUpdates.isUpdateAvailable(row.version, installedCodeOf(row), repo.version, repo.versionCode)
        ) {
            repo
        } else {
            null
        }
    }
    val updatePkgs = installed.mapNotNull { row -> updateRepoFor(row)?.let { row.pkg } }.toSet()

    // Heal stranded extensions (next-patch fix, 1.4.0 box
    // proof): an extension installed while the record was
    // only written for a passing check (DesiDubAnime,
    // AnimeWorld India) lives in the registry and on disk
    // with NO database row — and this screen's installed
    // list renders rows, so it was invisible and
    // undeletable here. Rebuild the missing record from
    // the catalogue entry for its package (the registry's
    // own facts when the catalogue has none), so every
    // installed extension is listed — and removable —
    // here too. Extensions that HAVE a row are never
    // touched, and a heal failure must not break the
    // catalogue: it just waits for the next entry/refresh
    // (the Sources tab's door works from the registry
    // either way). Runs on EVERY entry (1.22.9 fresh
    // review: a fresh catalogue cache used to skip the
    // whole refresh, heal included), reading the recorded
    // packages from Room itself — never the composition's
    // possibly-still-loading installed list.
    suspend fun healStranded(catalogue: List<SourceInfo>) {
        if (installingIds.isNotEmpty()) return
        try {
            val recordedPkgs = db.source().all().first()
                .map { it.pkg }.toSet()
            val loadedPkgs = LoadedExtensions.all()
                .mapNotNull { LoadedExtensions.pkgOf(it.id) }
                .distinct()
            for (pkg in loadedPkgs) {
                if (pkg in recordedPkgs) continue
                val loadedOfPkg = LoadedExtensions.sourcesOfPkg(pkg)
                val sharedName = loadedOfPkg.firstOrNull()?.name ?: continue
                val cat = catalogue.firstOrNull {
                    it.pkg == pkg &&
                        sourceIdentityKey(it.pkg, it.name) ==
                        sourceIdentityKey(pkg, sharedName)
                } ?: catalogue.firstOrNull { it.pkg == pkg }
                db.source().upsert(
                    InstalledSource(
                        id = cat?.id ?: "pkg:$pkg",
                        name = sharedName,
                        language = cat?.language
                            ?: loadedOfPkg.firstOrNull()?.lang ?: "",
                        version = cat?.version ?: "",
                        repoUrl = cat?.repoUrl ?: "",
                        enabled = true,
                        pkg = pkg,
                        apkUrl = cat?.apkUrl ?: "",
                        versionCode = cat?.versionCode ?: 0
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Heal failure waits for the next entry/refresh.
        }
    }

    fun refresh() {
        scope.launch {
            loading = true
            val outcome = withContext(Dispatchers.IO) { RepoIndex.fetchAll(com.xanyme.app.data.CustomRepos.list(context), context) }
            val fetched = outcome.rows
            // Show the V1 shortlist first, then the rest from the repos.
            // A shortlist entry only survives if a repo really has it —
            // merged with that repo's own pkg/apkUrl/id/language/version
            // (and its repoUrl, so the row lists under the tab it
            // really installs from) so the row is installable;
            // otherwise it is left out entirely rather than shown as
            // a dead grey Install. The shortlist's own repo wins the
            // name match; a same-named source in ANOTHER repo (the
            // built-in WatchAnimeWorld beside Salman's) is a
            // different extension and stays in its own tab — the
            // rest-filter therefore excludes only the exact rows
            // the shortlist claimed, never a bare name.
            val shortlist = V1_SHORTLIST.mapNotNull { s ->
                val fromRepo = fetched.firstOrNull {
                    it.name.equals(s.name, ignoreCase = true) &&
                        it.repoUrl == s.repoUrl
                } ?: fetched.firstOrNull {
                    it.name.equals(s.name, ignoreCase = true)
                } ?: return@mapNotNull null
                s.copy(
                    id = fromRepo.id,
                    language = fromRepo.language,
                    version = fromRepo.version,
                    repoUrl = fromRepo.repoUrl,
                    pkg = fromRepo.pkg,
                    apkUrl = fromRepo.apkUrl,
                    versionCode = fromRepo.versionCode
                )
            }
            val shortlistKeys = shortlist.map {
                sourceIdentityKey(it.pkg, it.name) + "|" + it.repoUrl
            }.toSet()
            val rest = fetched.filter {
                sourceIdentityKey(it.pkg, it.name) + "|" + it.repoUrl !in shortlistKeys
            }
            // A failed or PARTIAL check must not replace the
            // catalogue the viewer already had with half of
            // one (1.22.9 fresh review): only a complete
            // fetch replaces it. With nothing cached yet, a
            // partial fetch still shows what answered —
            // half a catalogue beats an empty screen — but
            // it never stamps the cache fresh, so the next
            // entry retries the missing repo.
            when {
                outcome.complete && fetched.isNotEmpty() -> {
                    available = shortlist + rest
                    SourcesCatalogueCache.available = available
                    SourcesCatalogueCache.fetchedAtMs =
                        System.currentTimeMillis()
                }
                fetched.isNotEmpty() &&
                    SourcesCatalogueCache.fetchedAtMs == 0L -> {
                    // No complete catalogue has ever landed
                    // this process: show (and cache) the half
                    // that answered, stamp untouched so
                    // isFresh stays false and the next entry
                    // retries. A partial may replace a
                    // partial, never a complete catalogue.
                    available = shortlist + rest
                    SourcesCatalogueCache.available = available
                }
                else -> {
                    // Keep the old catalogue and the old stamp.
                }
            }
            healStranded(available)
            lastChecked = when {
                fetched.isEmpty() && outcome.complete ->
                    "Check failed — repos returned no sources"
                fetched.isEmpty() ->
                    "Check failed — repos didn't answer"
                !outcome.complete ->
                    "One repo didn't answer — update check " +
                        "incomplete, tap Refresh"
                else -> "Last checked: just now"
            }
            loading = false
        }
    }

    // Update one installed extension (1.1.4): download the repo's
    // newer APK over the installed one, reload it, re-register its
    // sources, and re-run the Step 1b self-test. The package's DB
    // rows move to the new version (the row then shows Working at
    // the new version, or the self-test's failure reason); a source
    // the new version no longer contains loses its row — with its
    // picks and health cleared — so nothing points at a ghost.
    // Other installed sources are untouched.
    // The update itself, as a suspend function so "Update all"
    // (1.2.0, item 6b) can run several packages one after another
    // in a single coroutine — each row shows its own Updating…
    // state in turn.
    suspend fun doUpdateNow(pkg: String) {
        val repo = repoByPkg[pkg] ?: return
        val rows = installed.filter { it.pkg == pkg }
        if (rows.isEmpty()) return
        run {
            updatingPkgs = updatingPkgs + pkg
            updateErrors = updateErrors - pkg
            try {
                val apk = withContext(Dispatchers.IO) {
                    ExtensionLoader.obtainApk(context, pkg, repo.apkUrl)
                }
                val newCode = withContext(Dispatchers.IO) {
                    ExtensionLoader.apkVersionCode(context, apk)
                }.takeIf { it > 0 } ?: repo.versionCode
                val loaded = withContext(Dispatchers.IO) {
                    ExtensionLoader.loadApk(context, apk)
                }
                if (loaded.isEmpty()) {
                    updateErrors = updateErrors + (pkg to
                        "Couldn't load the updated extension — no working source inside it.")
                } else {
                    val oldSources = rows.mapNotNull { LoadedExtensions.byName(it.name) }
                    LoadedExtensions.unregister(oldSources)
                    LoadedExtensions.register(loaded, pkg)
                    // Round 1: sections check in parallel — one
                    // slow section never holds the others (or
                    // this row's update) behind it.
                    coroutineScope {
                        loaded.map { s ->
                            async(Dispatchers.IO) { SourceHealth.selfTest(s, db) }
                        }.awaitAll()
                    }
                    for (row in rows) {
                        val match = loaded.firstOrNull { it.name.equals(row.name, ignoreCase = true) }
                        if (match != null) {
                            db.source().upsert(row.copy(version = repo.version, versionCode = newCode))
                        } else {
                            db.source().delete(row.id)
                            db.source().deletePick(row.id)
                            row.id.toLongOrNull()?.let { SourceHealth.remove(it) }
                        }
                    }
                    LoadedExtensions.clearLoadError(pkg)
                }
            } catch (e: Exception) {
                com.xanyme.app.data.Diagnostics.record(db, pkg, pkg, "Source update", e)
                updateErrors = updateErrors + (pkg to e.userReason())
            } finally {
                updatingPkgs = updatingPkgs - pkg
            }
        }
    }

    fun doUpdate(pkg: String) {
        scope.launch { doUpdateNow(pkg) }
    }

    // Uninstall one extension (1.1.4): the work lives in
    // [uninstallExtensionEverywhere] so the Installed Sources page
    // removes through the exact same routine — one implementation,
    // no drift between the two doors.
    fun doUninstall(target: InstalledSource) {
        scope.launch { uninstallExtensionEverywhere(context, db, installed, target) }
    }

    // 1.22.9: entry fetches only when the cached
    // catalogue is missing or stale; manual Refresh /
    // pull-to-refresh call refresh() directly, always.
    // A fresh cache skips the FETCH only (fresh review):
    // the heal still runs against the cached catalogue,
    // and the update check still derives from it
    // (repoByPkg / updatePkgs above, disk codes below) —
    // neither is skipped by a fresh entry.
    LaunchedEffect(Unit) {
        if (SourcesCatalogueCache.isFresh(System.currentTimeMillis())) {
            healStranded(SourcesCatalogueCache.available)
        } else {
            refresh()
        }
    }

    // Installed versionCodes read from the APK files themselves, for
    // installs whose DB record predates versionCode recording.
    LaunchedEffect(installed) {
        val pkgs = installed.map { it.pkg }.filter { it.isNotBlank() }.distinct()
        if (pkgs.isNotEmpty()) {
            diskCodes = withContext(Dispatchers.IO) {
                pkgs.associateWith { ExtensionLoader.installedApkVersionCode(context, it) }
            }
        }
    }

    // Routed here from a failed playback attempt (no working source):
    // make sure the guidance at the top is what the viewer lands on.
    LaunchedEffect(highlightGuidance) {
        if (highlightGuidance) runCatching { listState.scrollToItem(0) }
    }

    // Installed-state is keyed on source IDENTITY (package + name),
    // never the repo index id — the id drifts per extension build,
    // which is how a working AniDB came to be offered as "Install"
    // again in 1.2.0 (investigation #7). `installed` is a Room Flow,
    // so this recomputes the moment an install lands: the row
    // refreshes in place, no page re-entry needed.
    val availableShown = catalogueAvailable(available, installed)

    // Repo is the TOP-LEVEL split (owner, 1.1.1): the repos never
    // merge into one list. Built-in first (the owner's test
    // extensions, installable offline), then Yuzono, then Salman,
    // then any other repo in the order it first appears. The
    // default selected tab stays Yuzono (below). Within a repo, the
    // start-here pick leads, the shortlist order is preserved after
    // it, and the language grouping that already existed is kept as
    // the sub-grouping inside the repo section.
    val byRepo = availableShown.groupBy { it.repoUrl }
    val repoOrder = listOf(REPO_BUILTIN, REPO_YUZONO, REPO_SALMAN).filter { byRepo.containsKey(it) } +
        byRepo.keys.filter { it != REPO_BUILTIN && it != REPO_YUZONO && it != REPO_SALMAN }
    val repoSections: List<Pair<String, List<SourceInfo>>> = repoOrder.map { repo ->
        repo to byRepo.getValue(repo).sortedBy { if (isStartHere(it)) 0 else 1 }
    }

    // Repo tabs (1.1.4): the list shows ONE repo at a time — the
    // viewer switches repos with the tabs at the top of Available
    // instead of D-padding past one repo's hundreds of rows to reach
    // the next. The last-selected repo is remembered; on a first
    // visit the selected repo is Yuzono's (it holds the start-here
    // source), falling back to the first section present.
    val repoPrefs = remember {
        @Suppress("DEPRECATION")
        android.preference.PreferenceManager.getDefaultSharedPreferences(context)
    }
    var selectedRepo by remember { mutableStateOf(repoPrefs.getString("sources_last_repo", null)) }
    // Add Repo (paste link): dialog state + the saved custom
    // repo list, refreshed whenever the dialog changes it.
    var showAddRepo by remember { mutableStateOf(false) }
    // Add Repo flicker fix (owner proof: tap flickered,
    // nothing happened): the dialog used to open from the
    // Button's clickable on the SAME D-pad press whose
    // release half then landed in the freshly-opened dialog
    // window and dismissed/acted in it. The Details status
    // sheet's proven road is used here: on TV the Centre
    // Down is consumed and armed by press identity, the
    // matching Up is consumed and only THEN opens — no half
    // of the opening press can reach the dialog. Touch still
    // opens through clickable. Closing returns focus to the
    // Add Repo button's gate, never nowhere.
    val addRepoGate = remember { FocusGate() }
    var addRepoArmedPressDownTime by remember { mutableStateOf(-1L) }
    fun openAddRepo() { showAddRepo = true }
    fun closeAddRepo() {
        showAddRepo = false
        addRepoArmedPressDownTime = -1L
        if (isTv) {
            // Framework focus return usually lands here
            // anyway; the bounded claim covers the miss.
            scope.launch { addRepoGate.claim(1_000L) }
        }
    }
    fun addRepoOpenKeyModifier(): Modifier =
        if (!isTv) {
            Modifier
        } else {
            Modifier.onPreviewKeyEvent { event ->
                val isCentre = event.key ==
                    androidx.compose.ui.input.key.Key.DirectionCenter ||
                    event.key == androidx.compose.ui.input.key.Key.Enter ||
                    event.key == androidx.compose.ui.input.key.Key.NumPadEnter
                if (!isCentre) {
                    false
                } else {
                    when (event.type) {
                        androidx.compose.ui.input.key.KeyEventType.KeyDown -> {
                            if (event.nativeKeyEvent.repeatCount == 0) {
                                addRepoArmedPressDownTime =
                                    event.nativeKeyEvent.downTime
                            }
                            true
                        }
                        androidx.compose.ui.input.key.KeyEventType.KeyUp -> {
                            val armed = addRepoArmedPressDownTime
                            addRepoArmedPressDownTime = -1L
                            if (armed != -1L &&
                                armed == event.nativeKeyEvent.downTime
                            ) {
                                openAddRepo()
                            }
                            true
                        }
                        else -> true
                    }
                }
            }
        }
    var customRepos by remember {
        mutableStateOf(com.xanyme.app.data.CustomRepos.list(context))
    }
    val selectedRepoUrl = selectedRepo?.takeIf { url -> repoSections.any { it.first == url } }
        ?: repoSections.firstOrNull { it.first == REPO_YUZONO }?.first
        ?: repoSections.firstOrNull()?.first
    // While searching, the catalogue list is the matches across
    // BOTH repos (the repo tabs step aside); otherwise it's the
    // selected repo's sources, as before.
    val visibleRepoSources = if (searching) {
        availableShown.filter { it.name.contains(query.trim(), ignoreCase = true) }
    } else {
        repoSections.firstOrNull { it.first == selectedRepoUrl }?.second ?: emptyList()
    }
    val installedShown = if (searching) {
        installed.filter { it.name.contains(query.trim(), ignoreCase = true) }
    } else {
        installed
    }
    // Neighbour focus (1.17.9): uninstalling the row that
    // held focus lands focus on the nearest surviving row,
    // not on the nav rail — the same rule as the Installed
    // Sources page, through the shared NeighbourFocus
    // mechanism (Common.kt).
    val neighbourFocus = remember { com.xanyme.app.ui.components.NeighbourFocus() }
    com.xanyme.app.ui.components.rememberNeighbourFocusClaim(
        neighbourFocus,
        // While searching, the list is a FILTER, not a
        // removal — the claim stands down (empty keys), so
        // typing can never have focus stolen to a row.
        if (searching) emptyList() else installedShown.map { it.id }
    )

    // Start-here guidance leads the screen whenever nothing is
    // installed yet, and whenever the viewer was routed here because
    // playback had no working source.
    // Guidance follows loaded/installed TRUTH, never Room
    // alone: an extension loaded from disk whose record is
    // still being healed (no Room row yet) IS installed, so
    // "install a source" must not show. All-disabled is its
    // own explanation, not "none installed". Before Room
    // first emits, neither shows (loading state below).
    val loadedCount = LoadedExtensions.all().size
    val nothingInstalled = installed.isEmpty() && loadedCount == 0
    val allDisabled = installed.isNotEmpty() &&
        installed.none { it.enabled } &&
        LoadedExtensions.enabled().isEmpty()
    val guidanceVisible = installedOrNull != null &&
        (nothingInstalled || allDisabled)
    val firstStartHereId = visibleRepoSources.firstOrNull { isStartHere(it) }?.id
    // First focus: on a guidance visit, the first start-here Install
    // is the primary action and claims it; otherwise Refresh does
    // (the behaviour the screen shipped with).
    val installClaimsFocus = claimInitialFocus && isTv && guidanceVisible && nothingInstalled && firstStartHereId != null
    LaunchedEffect(installClaimsFocus) {
        onInstallClaimsFocus(installClaimsFocus)
    }

    // 1.22.10 catalogue focus (rows 85-86): the header is
    // FIXED outside the LazyColumn, Refresh is the entry
    // gate (never the search field — no keyboard on entry),
    // search is reached deliberately and only OK/tap opens
    // the keyboard, and every row reports its gate (with a
    // scroll-then-claim restore) as the page's last-focused.
    val focusReporter = LocalTvFocusReporter.current
    val refreshGate = entryGate ?: remember { FocusGate() }
    val searchGate = remember { FocusGate() }
    var searchEditing by remember { mutableStateOf(false) }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    if (isTv && searchEditing) {
        androidx.activity.compose.BackHandler {
            searchEditing = false
            keyboard?.hide()
        }
    }
    // Show order (fresh review): OK flips searchEditing,
    // readOnly drops on recomposition, THEN show() — the
    // old same-frame show() ran against a still-readOnly
    // field and could no-op.
    LaunchedEffect(isTv, searchEditing) {
        if (isTv && searchEditing) keyboard?.show()
    }
    val rowGates = remember { mutableMapOf<String, FocusGate>() }
    fun rowGate(key: String): FocusGate = rowGates.getOrPut(key) { FocusGate() }
    // Restore liveness (1.22.15, the Home alive-holder
    // pattern): a catalogue row gate can outlive this page
    // in the coordinator's place memory; after a tab switch
    // disposes Sources its restore scrolls a dead list and
    // claims in a dead scope, so the host must not wait on
    // it. Within the page (row scrolled out of the column)
    // this composition is alive and the restore stands.
    val sourcesAlive = remember { booleanArrayOf(true) }
    DisposableEffect(sourcesAlive) {
        sourcesAlive[0] = true
        onDispose { sourcesAlive[0] = false }
    }
    var restoreInFlight by remember { mutableStateOf(false) }
    fun reportRow(gate: FocusGate, lazyIndex: Int) {
        gate.restoreLive = { sourcesAlive[0] }
        gate.restoreAction = {
            // No throttle that silently DROPS the restore
            // (fresh review): coalesce only while one is
            // actually running, and a failed restore lands
            // on the fixed Refresh header — never stranded.
            if (!restoreInFlight) {
                restoreInFlight = true
                scope.launch {
                    try {
                        runCatching {
                            listState.scrollToItem(lazyIndex.coerceAtLeast(0))
                        }
                        gate.claim(1_500L)
                        if (!gate.isFocused) {
                            // One retry, then Refresh.
                            gate.tryRequestFocus()
                            kotlinx.coroutines.delay(200L)
                        }
                        if (!gate.isFocused && isTv) {
                            refreshGate.claim(1_000L)
                        }
                    } finally {
                        restoreInFlight = false
                    }
                }
            }
        }
        focusReporter?.invoke(gate)
    }
    // Lazy index of the first installed row / available row,
    // for scroll-then-claim restores.
    val installedBase = (if (loadErrors.isNotEmpty()) 1 else 0) +
        (if (guidanceVisible) 1 else 0) + 1 +
        (if (updatePkgs.isNotEmpty()) 1 else 0)

    // 1.22.8 (row 79): pull down = the same refresh() the
    // Refresh button calls (button kept, both faces; TV
    // wrapper is a pass-through). Guarded while a check is
    // already running, like the disabled button. A failed
    // check keeps the catalogue (refresh() already holds
    // that line) and the status line above the search says
    // so. Row-65 list keys below are untouched.
    PhonePullToRefresh(
        isTv = isTv,
        isRefreshing = pullRefreshing,
        onRefresh = {
            if (!loading) {
                pullRefreshing = true
                refresh()
            }
        }
    ) {
    // Manage is full-screen (no shell inset): the header
    // must clear the TV overscan safe frame itself. The old
    // 6dp top sat inside the crop, cutting Refresh's top
    // off (owner proof); focus scale needs the air too.
    val manageTopPad = if (isTv && !inTvShell) {
        LocalTvSafeFrame.current.insetVDp.dp + 12.dp
    } else {
        0.dp
    }
    Column(
        modifier = Modifier.fillMaxSize()
            .padding(horizontal = sidePad)
            .padding(top = manageTopPad)
    ) {
            if (isTv) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Title takes the leftover width and
                    // ellipsises inside it (reviewer P2):
                    // unbounded, it could push Add Repo /
                    // Refresh off the safe frame.
                    Text(
                        "Manage Sources",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text
                            .style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.size(10.dp))
                    // One clean header row (owner: Add Repo's
                    // old lone row under the status line was
                    // awkward, Refresh cut at the top):
                    // Title | Add Repo | Refresh, all inside
                    // the safe frame. Down from either action
                    // goes to search; Left/Right walk the row.
                    Button(
                        onClick = { openAddRepo() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.height(40.dp)
                            .focusGate(addRepoGate)
                            .then(addRepoOpenKeyModifier())
                            .focusProperties {
                                down = searchGate.requester
                                up = FocusRequester.Cancel
                            }
                            .tvFocus(true, RoundedCornerShape(24.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Text(
                            "+ Add Repo",
                            fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            maxLines = 1, softWrap = false
                        )
                    }
                    Spacer(modifier = Modifier.size(10.dp))
                    Button(
                        // Never disabled (1.22.8): this is the
                        // page's initial-focus claimant — a
                        // disabled claimant strands the D-pad
                        // while a check runs. Busy = dimmed +
                        // guarded in onClick, still focusable.
                        onClick = { if (!loading) refresh() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                                .copy(alpha = if (loading) 0.55f else 1f),
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.height(40.dp)
                            .focusGate(refreshGate)
                            .onFocusChanged { state ->
                                if (state.isFocused) {
                                    focusReporter?.invoke(refreshGate)
                                }
                            }
                            .focusProperties {
                                // Entry chain: Down to search,
                                // Up stays (top of page; Left
                                // exits to the rail via the
                                // host, Back returns Home/pop —
                                // never a trap, row 100).
                                // Raw requester: attachment
                                // is not snapshot state, so
                                // Refresh composing before the
                                // field kept Cancel (Down dead)
                                // until an unrelated recompose
                                // (1.22.11 fresh review).
                                down = searchGate.requester
                                up = FocusRequester.Cancel
                            }
                            .tvInitialFocusIf(claimInitialFocus && !installClaimsFocus && !inTvShell)
                            .tvFocus(true, RoundedCornerShape(24.dp))
                    ) {
                        Text(
                            if (loading) "Checking…" else "↻ Refresh",
                            fontWeight = FontWeight.Bold, fontSize = 15.sp
                        )
                    }
                }
            } else {
                // Phone, same design as TV: title, then ONE
                // clean actions row — Add Repo and Refresh
                // side by side, equal weight, plain labels.
                // (Both pills beside the 30sp title squeezed
                // it into ellipsis on a phone width.)
                com.xanyme.app.ui.components.MobileHeader(
                    title = "Manage Sources",
                    subtitle = "Browse source lists and install",
                    chip = if (installedOrNull == null) "Loading sources…" else "${installed.size} installed"
                )
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.weight(1f).height(44.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable { openAddRepo() }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "+ Add Repo",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, softWrap = false
                        )
                    }
                    Box(
                        modifier = Modifier.weight(1f).height(44.dp)
                            .focusGate(refreshGate)
                            .clip(RoundedCornerShape(50))
                            .background(
                                MaterialTheme.colorScheme.primary
                                    .copy(alpha = if (loading) 0.55f else 1f)
                            )
                            .clickable { if (!loading) refresh() }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (loading) "Checking…" else "↻ Refresh",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, softWrap = false
                        )
                    }
                }
            }
            // Refresh result, plainly (1.22.7): checking / updates
            // waiting / up to date / failed — never silent.
            Text(
                when {
                    loading -> "Checking for source updates…"
                    lastChecked.startsWith("Check failed") ->
                        "Couldn't check for updates — check the " +
                            "connection and tap Refresh"
                    lastChecked.startsWith("One repo") -> lastChecked
                    updatePkgs.isNotEmpty() ->
                        "${updatePkgs.size} source update" +
                            (if (updatePkgs.size == 1) "" else "s") +
                            " available — tap Update on the row"
                    installed.isNotEmpty() ->
                        "All sources up to date · $lastChecked"
                    else -> lastChecked
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 2.dp)
            )
            if (customRepos.isNotEmpty()) {
                Text(
                    "${customRepos.size} added repo" +
                        (if (customRepos.size == 1) "" else "s") +
                        " — manage in Add Repo",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            if (showAddRepo) {
                var repoLink by remember { mutableStateOf("") }
                var repoError by remember { mutableStateOf<String?>(null) }
                // Paste field focus + TV editing road (the
                // search field's proven pattern): the field
                // holds focus when the dialog opens, focus
                // alone never opens the keyboard, OK starts
                // editing (paste/type), Back closes the
                // keyboard first and only the next Back
                // dismisses the dialog. D-pad Down reaches
                // Remove/Add/Cancel without the keyboard
                // trapping travel.
                val repoFieldRequester = remember { FocusRequester() }
                var repoEditing by remember { mutableStateOf(false) }
                val repoKeyboard =
                    androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                LaunchedEffect(Unit) {
                    // One frame for the dialog window to
                    // attach before claiming the field.
                    kotlinx.coroutines.delay(80)
                    runCatching { repoFieldRequester.requestFocus() }
                }
                LaunchedEffect(isTv, repoEditing) {
                    if (isTv && repoEditing) repoKeyboard?.show()
                }
                if (isTv && repoEditing) {
                    androidx.activity.compose.BackHandler {
                        repoEditing = false
                        repoKeyboard?.hide()
                    }
                }
                AlertDialog(
                    onDismissRequest = { closeAddRepo() },
                    title = { Text("Add Repo") },
                    text = {
                        Column {
                            Text(
                                "Paste the repo link (https://). Its " +
                                    "sources appear in a new repo tab " +
                                    "below, ready to install — same as " +
                                    "the built-in lists. A folder link " +
                                    "works too; the index name is added.",
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            androidx.compose.material3.OutlinedTextField(
                                value = repoLink,
                                onValueChange = { repoLink = it; repoError = null },
                                placeholder = { Text("https://…/index.min.json") },
                                singleLine = true,
                                readOnly = isTv && !repoEditing,
                                modifier = Modifier.fillMaxWidth()
                                    .focusRequester(repoFieldRequester)
                                    .onFocusChanged { state ->
                                        if (!state.isFocused && isTv) {
                                            repoEditing = false
                                        }
                                    }
                                    .then(
                                        if (isTv) {
                                            Modifier.tvFieldOkKey(repoEditing) {
                                                repoEditing = true
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                            )
                            if (isTv && !repoEditing) {
                                Text(
                                    "Press OK to paste or type the link",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                            repoError?.let {
                                Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.5.sp)
                            }
                            // Scroll-capped (reviewer P2): an
                            // unbounded repo list pushed the
                            // dialog's Add/Cancel off screen.
                            // Query/userinfo masked on display
                            // — a token in the link is not
                            // shown in plain text.
                            Column(
                                modifier = Modifier
                                    .heightIn(max = 240.dp)
                                    .verticalScroll(
                                        rememberScrollState()
                                    )
                            ) {
                            customRepos.forEach { url ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        maskRepoUrlForDisplay(url),
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.weight(1f), maxLines = 2
                                    )
                                    OutlinedButton(
                                        modifier = Modifier.height(40.dp)
                                            .tvFocus(isTv, RoundedCornerShape(20.dp)),
                                        onClick = {
                                        com.xanyme.app.data.CustomRepos.remove(context, url)
                                        customRepos =
                                            com.xanyme.app.data.CustomRepos.list(context)
                                        if (selectedRepo == url) selectedRepo = null
                                        refresh()
                                    }) { Text("Remove") }
                                }
                            }
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            modifier = Modifier.height(48.dp)
                                .tvFocus(isTv, RoundedCornerShape(24.dp), ringColor = MaterialTheme.colorScheme.onPrimary),
                            onClick = {
                            val added =
                                com.xanyme.app.data.CustomRepos.add(context, repoLink)
                            if (added == null) {
                                repoError =
                                    "That link doesn't look like a repo link — " +
                                        "it must start with https://"
                            } else {
                                customRepos =
                                    com.xanyme.app.data.CustomRepos.list(context)
                                selectedRepo = added
                                closeAddRepo()
                                refresh()
                            }
                        }) { Text("Add Repo", fontWeight = FontWeight.Bold) }
                    },
                    dismissButton = {
                        OutlinedButton(
                            onClick = { closeAddRepo() },
                            modifier = Modifier.height(48.dp)
                                .tvFocus(isTv, RoundedCornerShape(24.dp))
                        ) { Text("Cancel") }
                    }
                )
            }
        // Catalogue search (1.2.0, item 6c): a standard text
        // field — tapping it opens the TV's own keyboard, the
        // way every Android TV app searches. Typing filters the
        // installed rows and the catalogue below.
            androidx.compose.material3.OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                // TV: focus alone never opens the keyboard;
                // OK on the field starts editing (row 86).
                readOnly = isTv && !searchEditing,
                placeholder = { Text("Search sources…") },
                leadingIcon = {
                    androidx.compose.material3.Icon(
                        Icons.Filled.Search,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        androidx.compose.material3.IconButton(onClick = { query = "" }) {
                            androidx.compose.material3.Icon(
                                Icons.Filled.Clear,
                                contentDescription = "Clear search"
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(32.dp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    cursorColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .heightIn(min = 52.dp)
                    .focusGate(searchGate)
                    .onFocusChanged { state ->
                        if (state.isFocused) {
                            focusReporter?.invoke(searchGate)
                        } else if (isTv) {
                            searchEditing = false
                        }
                    }
                    .then(
                        if (isTv) {
                            Modifier.tvFieldOkKey(searchEditing) {
                                searchEditing = true
                            }
                        } else {
                            Modifier
                        }
                    )
                    .focusProperties {
                        // Wired chain (1.22.10): Up to Refresh,
                        // Down into the list (geometric first
                        // row), Left stays deliberate-exit via
                        // the host. Keyboard opens only on
                        // OK/tap on this field itself.
                        up = refreshGate.requester
                    }
            )
    LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            bottom = if (isTv) 0.dp else 130.dp
        )
    ) {
        // Sources that are on disk but failed to load at startup.
        if (loadErrors.isNotEmpty()) {
            item {
                val first = loadErrors.entries.first()
                val more = loadErrors.size - 1
                Text(
                    "Some installed sources couldn't load — ${first.key}: ${first.value}" +
                        if (more > 0) " (+$more more)" else "",
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
        // Start-here guidance: what a source is, in plain words, and
        // what to do first. Shown when zero sources are installed,
        // and highlighted when routed here from a failed play.
        if (guidanceVisible) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 2.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceFill)
                        .then(
                            if (highlightGuidance) {
                                Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                            } else {
                                Modifier
                            }
                        )
                        .padding(12.dp)
                ) {
                    Text(
                        "Start here",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (highlightGuidance && nothingInstalled) {
                        Text(
                            "You were sent here because no source is installed yet.",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 13.5.sp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    Text(
                        if (allDisabled) {
                            "Every installed source is switched off, so nothing can play. Turn one on below to start watching."
                        } else {
                            "Sources are where the anime comes from. Install one to start watching — 123Anime is a good first source."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
        // Installed — always the top section. The count names
        // BOTH units (1.3.0 fix): extensions (the files that were
        // installed) and sources (what those files provide). A
        // bare number here said "4" while the Sources tab listed
        // the same install's 11+ sections — two true numbers that
        // read as a contradiction because neither named its unit.
        item {
            Text(
                if (installedOrNull == null) {
                    "Installed  •  loading…"
                } else {
                    "Installed  •  " + installedCountText(
                    installed.map { it.pkg.ifBlank { "row:${it.id}" } }.distinct().size,
                        LoadedExtensions.all().size
                    )
                },
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
            )
        }
        if (updatePkgs.isNotEmpty()) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    Text(
                        "${updatePkgs.size} source update${if (updatePkgs.size == 1) "" else "s"} available",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    // Update all (1.2.0, item 6b): one tap updates
                    // every waiting extension, one after another.
                    if (updatePkgs.size >= 2) {
                        Spacer(modifier = Modifier.size(16.dp))
                        Button(
                            onClick = {
                                scope.launch {
                                    for (pkg in updatePkgs) doUpdateNow(pkg)
                                }
                            },
                            enabled = updatingPkgs.isEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                disabledContentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .height(40.dp)
                                .tvFocus(isTv, RoundedCornerShape(24.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                        ) {
                            Text(
                                "Update all (${updatePkgs.size})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                    }
                }
            }
        }
        if (installedShown.isEmpty()) {
            item {
                Text(
                    when {
                        installedOrNull == null -> "Loading your sources…"
                        searching -> "No installed source matches '$query'."
                        loadedCount > 0 ->
                            "Your sources are loaded — their records are still being restored."
                        else ->
                            "No sources installed yet. Pick one below to start watching."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }
        } else {
            itemsIndexed(installedShown, key = { i, it -> "inst-" + sourceIdentityKey(it.pkg, it.name) + "|" + it.id + "|" + i }) { instIndex, src ->
                // 1.17.9: the wrapper reports this row's focus
                // to the neighbour-focus memory; the row
                // registers its claim target with it (below).
                // 1.22.10: also the page host's last-focused,
                // with scroll-then-claim restore.
                val rowIndex = installedBase + instIndex
                Box(
                    modifier = Modifier.onFocusChanged { state ->
                        if (state.hasFocus) {
                            neighbourFocus.focusedKey = src.id
                            if (isTv) {
                                reportRow(
                                    neighbourFocus.gateFor(src.id),
                                    rowIndex
                                )
                            }
                        }
                    }
                ) {
                val loadedSource = LoadedExtensions.byName(src.name)
                // Every loaded section of this row's extension
                // (1.3.0 fix): a multi-source extension's row used
                // to speak for only the first same-named section —
                // its other sections were rendered NOWHERE on this
                // screen, so the sections the viewer saw failing
                // on the Sources tab were invisible and
                // unactionable here. They are listed under the
                // row below, each with its own check words and
                // its own Browse door.
                val sectionsOfRow = LoadedExtensions.all()
                    .filter { it.name.equals(src.name, ignoreCase = true) }
                val health = loadedSource?.let { healthStatuses[it.id] } ?: SourceStatus.Unknown
                val storedTest = com.xanyme.app.data.SourceTestStore
                    .of(loadedSource?.id ?: -1)
                val updateRepo = updateRepoFor(src)
              Column {
                // The row itself is InstalledSourceRow (1.2.0):
                // extracted so its focus structure — no clickable
                // container around the buttons — is contract-
                // tested. See its own comment.
                InstalledSourceRow(
                    name = src.name,
                    metaLine = "${src.language.uppercase()}  \u2022  v${src.version}  \u2022  ${repoDisplayName(src.repoUrl)}  \u2022  ${if (src.enabled) "Enabled" else "Disabled"}",
                    health = health,
                    // The stored verdict speaks whenever one
                    // exists (Round 1): after a FIRST failed
                    // check the health status returns to Unknown
                    // (slow-source grace), and the row must still
                    // show that check's honest result instead of
                    // "Not checked yet".
                    healthSummary = storedTest?.summaryLine(),
                    healthPassed = storedTest?.allOk,
                    loaded = loadedSource != null,
                    updateLine = updateRepo?.let { repo ->
                        "Update available — v${src.version} → v${repo.version}"
                    },
                    updating = src.pkg in updatingPkgs,
                    anyBusy = src.pkg in updatingPkgs || src.id in installingIds,
                    uninstallEnabled = src.pkg !in updatingPkgs,
                    updateError = updateErrors[src.pkg],
                    enabled = src.enabled,
                    isTv = isTv,
                    claimGate = neighbourFocus.gateFor(src.id),
                    onOpen = loadedSource?.let { ls -> { onOpenSourcePage(ls.id) } },
                    onUpdate = { doUpdate(src.pkg) },
                    onTest = {
                        // Every section of the extension, not just
                        // the first — the row represents all of
                        // them, so its "Test again" checks all of
                        // them (1.3.0 fix).
                        val toTest = sectionsOfRow.ifEmpty {
                            listOfNotNull(loadedSource)
                        }
                        if (toTest.isNotEmpty()) {
                            scope.launch {
                                coroutineScope {
                                    toTest.map { s ->
                                        async(Dispatchers.IO) {
                                            // "Test again" is the
                                            // viewer's own tap:
                                            // manual, never gated.
                                            SourceHealth.selfTest(s, db, manual = true)
                                        }
                                    }.awaitAll()
                                }
                            }
                        }
                    },
                    onUnlock = loadedSource
                        ?.takeIf {
                            com.xanyme.app.data.SourceWebUnlock
                                .unlockUrlFor(it) != null
                        }
                        ?.let { ls ->
                            {
                                com.xanyme.app.data.SourceWebUnlock
                                    .request(ls)
                                Unit
                            }
                        },
                    onToggleEnabled = { en ->
                        scope.launch { db.source().upsert(src.copy(enabled = en)) }
                    },
                    onUninstall = { uninstallTarget = src }
                )
                // The extension's sections, filed under its row
                // (1.3.0 fix): each section keeps its own name/
                // language, its own four-leg check words and its
                // own Browse door — the same arrangement as the
                // Sources tab's grouped entry, so both screens
                // show the same install the same way. Extension-
                // level actions (Update / Test / Uninstall) stay
                // on the row above: a section is not separately
                // removable — it is one file.
                if (sectionsOfRow.size > 1) {
                    for (section in sectionsOfRow) {
                        val sHealth = healthStatuses[section.id] ?: SourceStatus.Unknown
                        val sLine = when (sHealth) {
                            is SourceStatus.Working ->
                                com.xanyme.app.data.SourceTestStore.of(section.id)?.summaryLine() ?: "Working"
                            is SourceStatus.Failed -> sHealth.reason
                            is SourceStatus.Testing -> "Checking…"
                            // Stored verdict speaks (Round 1):
                            // a first failed check returns the
                            // status to Unknown (grace) but its
                            // result still shows.
                            SourceStatus.Unknown ->
                                com.xanyme.app.data.SourceTestStore
                                    .of(section.id)?.summaryLine()
                                    ?: "Not checked yet"
                        }
                        val sFailed = sHealth is SourceStatus.Failed ||
                            (com.xanyme.app.data.SourceTestStore.of(section.id)?.allOk == false)
                        val sectionText: @Composable (Modifier) -> Unit = { blockModifier ->
                            Column(modifier = blockModifier) {
                                Text(
                                    "${src.name}  •  ${languageName(section.lang)}",
                                    color = MaterialTheme.colorScheme.onBackground,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    sLine,
                                    color = if (sFailed) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                        val browseLabel: @Composable () -> Unit = {
                            Text(
                                "Browse ›",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (isTv) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                // Indent (gridlines pass, 1.4.0):
                                // the section card's leading edge
                                // sits on the row's text line —
                                // sidePad + the card's own 16dp
                                // padding = 64dp — the same line the
                                // Sources tab's sections use, not an
                                // arbitrary 24dp step (edge at 72dp,
                                // on no line at all).
                                .padding(start = 16.dp, top = 4.dp, bottom = 4.dp)
                                .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .background(SurfaceFill)
                                .clickable { onOpenSourcePage(section.id) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            sectionText(Modifier.weight(1f))
                            browseLabel()
                        }
                        } else {
                            // Phone (Round 1): text full width,
                            // "Browse ›" below it at the end —
                            // never crowding the text lines.
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, top = 4.dp, bottom = 4.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SurfaceFill)
                                    .clickable { onOpenSourcePage(section.id) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                sectionText(Modifier.fillMaxWidth())
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                    contentAlignment = Alignment.CenterEnd
                                ) { browseLabel() }
                            }
                        }
                    }
                }
              }
                }
            }
        }
        // Available — one clearly separated section PER REPO.
        if (loading) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        } else if (repoSections.isEmpty()) {
            item {
                Text(
                    "No sources available right now. Check the connection and tap Refresh.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 16.dp, bottom = 10.dp)
                )
            }
        } else {
            // Repo tabs (1.1.4): two big pills, one per repo, with
            // its source count. The selected repo's tab is the solid
            // violet pill; the list below shows ONLY that repo.
            if (searching) {
                // While searching, the tabs step aside (1.2.0,
                // item 6c): results come from BOTH repos, and the
                // language grouping below still applies.
                item(key = "search-results-head") {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(DividerDark)
                        )
                        Text(
                            "Results for '$query'  •  ${visibleRepoSources.size} available",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                }
            } else {
            item(key = "repo-tabs") {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Text(
                        "Browse & install — pick a source list",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(DividerDark)
                    )
                    Row(
                        modifier = Modifier.padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for ((repoUrl, repoSources) in repoSections) {
                            val tabLabel = "${repoDisplayName(repoUrl)}  •  ${repoSources.size}"
                            if (repoUrl == selectedRepoUrl) {
                                Button(
                                    onClick = { selectedRepo = repoUrl },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier
                                        .then(
                                            if (isTv) Modifier
                                            else Modifier.weight(1f)
                                        )
                                        .height(38.dp)
                                        .onFocusChanged { state -> if (state.isFocused && isTv) focusReporter?.invoke(refreshGate) }
                                        .tvFocus(isTv, RoundedCornerShape(24.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                                ) {
                                    Text(
                                        tabLabel,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text
                                            .style.TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        selectedRepo = repoUrl
                                        repoPrefs.edit()
                                            .putString("sources_last_repo", repoUrl)
                                            .apply()
                                    },
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier
                                        .then(
                                            if (isTv) Modifier
                                            else Modifier.weight(1f)
                                        )
                                        .height(38.dp)
                                        .onFocusChanged { state -> if (state.isFocused && isTv) focusReporter?.invoke(refreshGate) }
                                        .tvFocus(isTv, RoundedCornerShape(24.dp))
                                ) {
                                    Text(
                                        tabLabel,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text
                                            .style.TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
            // Language grouping kept WITHIN the selected repo —
            // English first, then A–Z.
            val byLanguage = visibleRepoSources.groupBy { it.language.lowercase() }
                .entries
                .sortedWith(compareBy({ if (it.key == "en") 0 else 1 }, { languageName(it.key) }))
            // EXACT lazy index of the first language header
            // (fresh review): installed block + repo-tabs/
            // search-head item. Each group then adds its
            // header + rows — later groups no longer
            // undershoot by the groups before them.
            var langGroupStart = installedBase +
                (if (installedShown.isEmpty()) 1 else installedShown.size) + 1
            for ((lang, langSources) in byLanguage) {
                    val groupStart = langGroupStart
                    langGroupStart += 1 + langSources.size
                    item(key = "lang-$selectedRepoUrl-$lang") {
                        Text(
                            "${languageName(lang)}  •  ${langSources.size}",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                        )
                    }
                    itemsIndexed(langSources, key = { i, it -> "avail-" + sourceIdentityKey(it.pkg, it.name) + "|" + it.repoUrl + "|" + it.id + "|" + i }) { availIndex, src ->
                        val availGate = rowGate(
                            "avail-" + sourceIdentityKey(src.pkg, src.name) +
                                "|" + src.repoUrl + "|" + src.id
                        )
                        val doInstall: () -> Unit = {
                            scope.launch {
                                installingIds = installingIds + src.id
                                installErrors = installErrors - src.id
                                try {
                                    val apk = withContext(Dispatchers.IO) {
                                        ExtensionLoader.obtainApk(context, src.pkg, src.apkUrl)
                                    }
                                    val loaded = withContext(Dispatchers.IO) {
                                        ExtensionLoader.loadApk(context, apk)
                                    }
                                    if (loaded.isEmpty()) {
                                        installErrors = installErrors + (src.id to "Couldn't load this extension — no working source inside it.")
                                    } else {
                                        LoadedExtensions.register(loaded, src.pkg)
                                        // Step 1b: "Installed" must mean PROVEN
                                        // working — the new source has to pass
                                        // its self-test before the row counts.
                                        val results = coroutineScope {
                                            loaded.map { s ->
                                                async(Dispatchers.IO) {
                                                    s to SourceHealth.selfTest(s, db)
                                                }
                                            }.awaitAll().toMap()
                                        }
                                        val matched = loaded.firstOrNull { it.name.equals(src.name, ignoreCase = true) }
                                        val working = if (matched != null) {
                                            results[matched] is SourceStatus.Working
                                        } else {
                                            results.values.any { it is SourceStatus.Working }
                                        }
                                        // The record is written WHETHER
                                        // OR NOT the check passed
                                        // (next-patch fix, 1.4.0 box
                                        // proof). It used to sit inside
                                        // `if (working)`: an extension
                                        // whose site failed the check
                                        // (DesiDubAnime behind a
                                        // Cloudflare challenge,
                                        // AnimeWorld India's mirrors
                                        // timing out) got NO row —
                                        // while its file and sources
                                        // lived on in the registry.
                                        // The management list renders
                                        // database rows, so both were
                                        // invisible and undeletable
                                        // there, and the Sources tab
                                        // could not name their package
                                        // either. "Installed" means
                                        // the file is in the app; the
                                        // check is a verdict the row
                                        // SHOWS, never a gate on the
                                        // record existing.
                                        // Record the extension's own
                                        // versionCode, read from the
                                        // APK just downloaded, so
                                        // update detection compares
                                        // numbers, not names.
                                        val apkCode = withContext(Dispatchers.IO) {
                                            ExtensionLoader.apkVersionCode(context, apk)
                                        }.takeIf { it > 0 } ?: src.versionCode
                                        // Identity heal (#7): an older
                                        // record for this SAME source
                                        // under a drifted index id is
                                        // replaced, not joined by a
                                        // twin — one source, one row.
                                        val myKey = sourceIdentityKey(src.pkg, src.name)
                                        installed.filter {
                                            it.id != src.id &&
                                                sourceIdentityKey(it.pkg, it.name) == myKey
                                        }.forEach { db.source().delete(it.id) }
                                        db.source().upsert(
                                            InstalledSource(
                                                id = src.id,
                                                name = src.name,
                                                language = src.language,
                                                version = src.version,
                                                repoUrl = src.repoUrl,
                                                enabled = true,
                                                pkg = src.pkg,
                                                apkUrl = src.apkUrl,
                                                versionCode = apkCode
                                            )
                                        )
                                        if (!working) {
                                            val reason = when (val st = matched?.let { results[it] }) {
                                                is SourceStatus.Failed -> st.reason
                                                else -> results.values.filterIsInstance<SourceStatus.Failed>()
                                                    .firstOrNull()?.reason ?: "No answer came back"
                                            }
                                            installErrors = installErrors + (src.id to
                                                "The file installed, but this source didn't answer its check: $reason")
                                        }
                                    }
                                } catch (e: Exception) {
                                    com.xanyme.app.data.Diagnostics.record(
                                        db, src.name, src.id, "Install", e
                                    )
                                    installErrors = installErrors + (src.id to e.userReason())
                                } finally {
                                    installingIds = installingIds - src.id
                                }
                            }
                        }
                        val rowInstalling = src.id in installingIds
                        val rowError = installErrors[src.id]
                        val cardText: @Composable (Modifier) -> Unit = { blockModifier ->
                            Row(
                                modifier = blockModifier,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Initial tile (1.22.7): rows scan
                                // by letter, less empty space.
                                Box(
                                    modifier = Modifier.size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            MaterialTheme.colorScheme
                                                .surfaceVariant
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        src.name.take(1).uppercase(),
                                        color = MaterialTheme.colorScheme
                                            .onBackground,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            Column(modifier = Modifier.weight(1f)
                                .padding(start = 12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(src.name, color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    if (isStartHere(src)) {
                                        Box(
                                            modifier = Modifier
                                                .padding(start = 10.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(MaterialTheme.colorScheme.onBackground)
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text("Start here", fontSize = 12.sp, color = MaterialTheme.colorScheme.background, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Text(
                                    "${src.language.uppercase()}  •  v${src.version}  •  ${repoDisplayName(src.repoUrl)}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                                // Progress lives ON THE ROW while it
                                // installs — spinner + words, in the
                                // same place the Install button sits.
                                if (rowInstalling) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(top = 6.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Text(
                                            "Installing…",
                                            color = MaterialTheme.colorScheme.onBackground,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(start = 8.dp)
                                        )
                                    }
                                }
                                rowError?.let { err ->
                                    Text(
                                        err,
                                        color = MaterialTheme.colorScheme.error,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                }
                            }
                            }
                        }
                        val installButton: @Composable () -> Unit = {
                            // Install is the row's ONE focus stop and
                            // its big primary action: a solid violet
                            // pill on TV and phone alike. A failed
                            // install leaves its Retry right here.
                            Button(
                                // Never disabled (reviewer P2,
                                // the Refresh rule): disabling
                                // while installing dropped TV
                                // focus off the row's one focus
                                // stop mid-install. Busy /
                                // unavailable = dimmed + guarded
                                // in onClick, still focusable.
                                enabled = true,
                                onClick = {
                                    if (!rowInstalling &&
                                        src.apkUrl.isNotBlank()
                                    ) {
                                        doInstall()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme
                                        .colorScheme.primary.copy(
                                            alpha = if (rowInstalling ||
                                                src.apkUrl.isBlank()
                                            ) {
                                                0.45f
                                            } else {
                                                1f
                                            }
                                        ),
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                    disabledContentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .height(if (isTv) 40.dp else 38.dp)
                                    .focusGate(availGate)
                                    .onFocusChanged { state ->
                                        if (state.isFocused && isTv) {
                                            // Exact lazy index:
                                            // group header at
                                            // groupStart, rows after.
                                            reportRow(
                                                availGate,
                                                groupStart + 1 + availIndex
                                            )
                                        }
                                    }
                                    .tvInitialFocusIf(isTv && installClaimsFocus && src.id == firstStartHereId)
                                    .tvFocus(isTv, RoundedCornerShape(24.dp))
                            ) {
                                if (rowInstalling) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        "Installing…",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                } else {
                                    Text(
                                        when {
                                            src.apkUrl.isBlank() -> "Unavailable"
                                            rowError != null -> "Retry"
                                            else -> "Install"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        if (isTv) {
                            Row(
                                modifier = Modifier
                                    .animateItem()
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .tvRowFocus(isTv, RoundedCornerShape(16.dp))
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(SurfaceFill)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                cardText(Modifier.weight(1f))
                                installButton()
                            }
                        } else {
                            // Phone (1.18.2, owner: cards took
                            // too much space): compact row —
                            // name/lang/version left, Install
                            // inline right, minimal height.
                            Row(
                                modifier = Modifier
                                    .animateItem(
                                        placementSpec = androidx.compose.animation.core.spring(
                                            dampingRatio = 0.8f, stiffness = 380f
                                        )
                                    )
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(SurfaceFill)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                cardText(Modifier.weight(1f))
                                installButton()
                            }
                        }
                    }
            }
        }
        // Repo info footer
        item {
            Column(modifier = Modifier.padding(top = 10.dp, bottom = if (isTv) 24.dp else 40.dp)) {
                Text(lastChecked, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                TextButton(
                    onClick = { refresh() },
                    modifier = Modifier.tvFocus(isTv, RoundedCornerShape(24.dp))
                ) { Text("Check for source updates", color = MaterialTheme.colorScheme.onBackground) }
            }
        }
    }
    } // fixed-header Column
    } // PhonePullToRefresh

    // Uninstall confirmation (1.1.4): two big choices, and focus
    // starts on Cancel — removing a source is never one stray press
    // from the couch.
    uninstallTarget?.let { target ->
        val pkgRows = if (target.pkg.isBlank()) {
            listOf(target)
        } else {
            installed.filter { it.pkg == target.pkg }
        }
        AlertDialog(
            onDismissRequest = { uninstallTarget = null },
            containerColor = SurfaceDark,
            title = {
                Text(
                    "Uninstall ${target.name}?",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = if (isTv) 22.sp else 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        if (pkgRows.size > 1) {
                            "This extension provides ${pkgRows.size} sources. All of them are removed from the app, and the extension file is deleted. You can install it again any time from the list below."
                        } else {
                            "The source is removed from the app and its extension file is deleted. You can install it again any time from the list below."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp
                    )
                    Button(
                        onClick = { uninstallTarget = null },
                        shape = RoundedCornerShape(28.dp),
                        modifier = (if (isTv) Modifier.tvInitialFocus() else Modifier)
                            .fillMaxWidth().height(50.dp)
                            .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.03f, ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text("Cancel", fontSize = 16.sp) }
                    Button(
                        onClick = {
                            uninstallTarget = null
                            doUninstall(target)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier
                            .fillMaxWidth().height(50.dp)
                            .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.03f, ringColor = Color.White)
                    ) { Text("Uninstall", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }
}

/**
 * Remove one extension completely (1.1.4, shared 1.3.0 fix): the
 * APK file is deleted from private storage, ALL of the package's
 * sources leave the loaded registry, and its DB rows, health
 * entries, stored picks, pairings, four-leg verdicts and load
 * errors are cleared. Afterwards the app behaves exactly as if it
 * was never installed — the source reappears under its repo in
 * Available, and a reinstall starts with no verdict, no pick and
 * no pairing left over from the previous install.
 *
 * The verdict/pairing cleanup is the 1.3.0 fix's addition: the
 * original routine cleared health and picks only, so a removed
 * source's "Failed its check…" verdict survived in
 * [com.xanyme.app.data.SourceTestStore] and in the
 * source_test_results table (both keyed by the source's id, which
 * a reinstall of the same extension reproduces exactly — the
 * stale verdict reappeared against the fresh install), and its
 * source_show_ref pairings survived with it. [target] is any one
 * of the package's DB rows; the removal expands to every row of
 * the package, because the package is the file that was installed.
 */
internal suspend fun uninstallExtensionEverywhere(
    context: android.content.Context,
    db: AppDatabase,
    installed: List<InstalledSource>,
    target: InstalledSource
) {
    val pkg = target.pkg
    val rows = if (pkg.isBlank()) {
        listOf(target)
    } else {
        installed.filter { it.pkg == pkg }
    }
    // Every loaded source of the package — for a multi-source
    // extension that is every section, not just the first the
    // by-name lookup happens to return. The registry's own
    // package record is one of the expansions (next-patch fix):
    // an extension stranded without database rows (its
    // install-time check failed, back when the row was only
    // written for a pass) has no rows to expand THROUGH, and a
    // row-only expansion would delete its file while leaving
    // every section registered and every verdict in place.
    val loadedOfPkg = (
        rows.flatMap { row ->
            LoadedExtensions.all().filter { it.name.equals(row.name, ignoreCase = true) }
        } + if (pkg.isNotBlank()) LoadedExtensions.sourcesOfPkg(pkg) else emptyList()
        ).distinctBy { it.id }
    if (pkg.isNotBlank()) {
        withContext(Dispatchers.IO) { ExtensionLoader.uninstall(context, pkg) }
        LoadedExtensions.clearLoadError(pkg)
    }
    LoadedExtensions.unregister(loadedOfPkg)
    for (s in loadedOfPkg) {
        SourceHealth.remove(s.id)
        com.xanyme.app.data.SourceTestStore.remove(s.id)
        db.sourceTests().delete(s.id)
        db.source().deletePick(s.id.toString())
        db.sourceShow().deleteAllForSource(s.id)
    }
    for (row in rows) {
        db.source().delete(row.id)
        db.source().deletePick(row.id)
        row.id.toLongOrNull()?.let { SourceHealth.remove(it) }
    }
}

/**
 * One installed source's row on the Sources page (extracted in
 * 1.2.0 so its focus structure is contract-tested).
 *
 * THE 1.2.0 FIX (hygiene item 6a, owner's words: "not only the
 * Test button — TEST AND ALL THE BUTTONS"): pre-1.2.0 this row
 * was itself `.clickable` across its full width, with the Update
 * button, "Test again", the enable Switch and Uninstall INSIDE
 * it. A focusable child inside a focused container's bounds is
 * unreachable by directional focus search — focus lands on the
 * row, OK opens the source page, and no button on the row can
 * ever be selected by remote. Now the row container takes NO
 * click and NO focus; the name/status column is its own clickable
 * stop (it opens the source page), and Update / Test again / the
 * Switch / Uninstall are individual stops beside it. tvRowFocus
 * still rings the whole row whenever any stop inside it holds
 * focus, so the viewer always sees where they are.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InstalledSourceRow(
    name: String,
    metaLine: String,
    health: SourceStatus,
    healthSummary: String?,
    // The stored verdict behind healthSummary: true = passed,
    // false = failed, null = no stored verdict. Colours the
    // summary line by verdict, not by its mere presence.
    healthPassed: Boolean? = null,
    loaded: Boolean,
    updateLine: String?,
    updating: Boolean,
    anyBusy: Boolean,
    uninstallEnabled: Boolean,
    updateError: String?,
    enabled: Boolean,
    isTv: Boolean,
    // Neighbour focus (1.17.9): the claim target for this
    // row's primary stop (the name column) — see
    // InstalledSourcesScreen's copy of the same wiring.
    claimGate: com.xanyme.app.ui.components.FocusGate? = null,
    onOpen: (() -> Unit)?,
    onUpdate: () -> Unit,
    onTest: () -> Unit,
    // WebView unlock door (Cloudflare/gateway): null when
    // the source is not loaded or has no web address.
    onUnlock: (() -> Unit)? = null,
    onToggleEnabled: (Boolean) -> Unit,
    onUninstall: () -> Unit
) {
    val testing = health is SourceStatus.Testing
    // Round 1 phone shape: text full width, actions in a
    // wrapping row BELOW it — in the old single Row the buttons
    // + switch crushed the name/meta/health lines to a sliver.
    // TV keeps the shipped side-by-side row (focus order and
    // stops unchanged); both faces share these two blocks.
    val textBlock: @Composable (Modifier) -> Unit = { blockModifier ->
        Column(
            modifier = blockModifier
                .then(
                    if (onOpen != null) {
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (claimGate != null) {
                                    Modifier.focusGate(claimGate)
                                } else {
                                    Modifier
                                }
                            )
                            .clickable { onOpen() }
                            .padding(end = 4.dp)
                    } else {
                        Modifier
                    }
                )
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        name.take(1).uppercase(),
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    Text(name, color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(
                        metaLine,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.5.sp, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
            // The row's proven state, in words, always visible —
            // never only in a toast. With a four-leg verdict
            // stored (1.1.9), Working speaks the verdict's line.
            when (health) {
                is SourceStatus.Working -> Text(
                    "● " + (healthSummary ?: "Working"),
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
                is SourceStatus.Testing -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        "Testing…",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                is SourceStatus.Failed -> Text(
                    "● " + health.reason,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
                SourceStatus.Unknown -> Text(
                    "● " + when {
                        !loaded ->
                            "Not loaded right now — reopen the app, or reinstall it below."
                        healthSummary != null -> healthSummary
                        else -> "Not checked yet"
                    },
                    // Error colour only for a FAILED stored
                    // verdict — a passed check shown here (health
                    // back at Unknown) reads muted, not as an error.
                    color = if (loaded && healthPassed == false) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            // Source update (1.1.4): the repo carries a newer
            // version of this extension. Progress and failure
            // live on the row, like install.
            if (updating) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        "Updating…",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            } else if (updateLine != null) {
                Text(
                    updateLine,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            updateError?.let { err ->
                Text(
                    err,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
    val actions: @Composable () -> Unit = {
        // Update (1.1.4): while a newer repo version exists, it is
        // the row's big primary action — the same solid violet
        // pill as Install.
        if (updateLine != null) {
            Button(
                onClick = onUpdate,
                enabled = !anyBusy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                    disabledContentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .padding(end = 8.dp)
                    .height(40.dp)
                    .tvFocus(isTv, RoundedCornerShape(24.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
            ) {
                if (updating) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        "Updating…",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                } else {
                    Text("Update", fontWeight = FontWeight.Bold, fontSize = 14.5.sp, maxLines = 1, softWrap = false)
                }
            }
        }
        // Test again: re-runs the four-leg check live (1.1.9); the
        // row's state updates when it finishes, and the verdict is
        // stored.
        OutlinedButton(
            onClick = onTest,
            enabled = loaded && !testing,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .padding(end = 8.dp)
                .height(38.dp)
                .tvFocus(isTv, RoundedCornerShape(24.dp))
        ) { Text(if (testing) "Testing…" else "Test again", maxLines = 1, softWrap = false) }
        // Unlock site: opens the source's own page in-app
        // so a Cloudflare/gateway check can be passed once;
        // the cookies are then reused by the source itself
        // (SourceWebUnlock). Visible on the row, not buried
        // in a menu — a blocked source is exactly when the
        // viewer comes looking here.
        if (onUnlock != null) {
            OutlinedButton(
                onClick = onUnlock,
                enabled = loaded,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .padding(end = 8.dp)
                    .height(38.dp)
                    .tvFocus(isTv, RoundedCornerShape(24.dp))
            ) { Text("Unlock site", maxLines = 1, softWrap = false) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = enabled,
                onCheckedChange = onToggleEnabled,
                // Round 1: readable in BOTH states — before, only
                // the checked thumb was coloured and the off
                // state all but vanished on the dark card.
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    checkedBorderColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier.tvFocus(isTv, RoundedCornerShape(24.dp))
            )
            if (!isTv) {
                Text(
                    if (enabled) "Enabled" else "Disabled",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
        // Uninstall (1.1.4): asks first — the confirmation's focus
        // starts on Cancel, never on the destructive choice.
        OutlinedButton(
            onClick = onUninstall,
            enabled = uninstallEnabled,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .padding(start = 8.dp)
                .height(38.dp)
                .tvFocus(isTv, RoundedCornerShape(24.dp))
        ) { Text("Uninstall", maxLines = 1, softWrap = false) }
    }
    if (isTv) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 5.dp)
                .tvRowFocus(isTv, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceFill)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            textBlock(Modifier.weight(1f))
            actions()
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 5.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(com.xanyme.app.ui.components.Pack.Card)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            textBlock(Modifier.fillMaxWidth())
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                actions()
            }
        }
    }
}
