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
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.window.DialogWindowProvider
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.ExtensionLoader
import com.xanyme.app.data.InstalledSource
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.REPO_BUILTIN
import com.xanyme.app.data.REPO_SALMAN
import com.xanyme.app.data.REPO_YUZONO
import com.xanyme.app.data.RepoId
import com.xanyme.app.data.RepoIndex
import com.xanyme.app.data.RepoSettings
import com.xanyme.app.data.SourceHealth
import com.xanyme.app.data.SourceInfo
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.data.SourceUpdates
import com.xanyme.app.data.V1_SHORTLIST
import com.xanyme.app.data.catalogueAvailable
import com.xanyme.app.data.catalogueIdentityKey
import com.xanyme.app.data.dedupeCatalogueCards
import com.xanyme.app.data.identityKeysMatch
import com.xanyme.app.data.installedBelongsToRepoTab
import com.xanyme.app.data.installedIdentityKey
import com.xanyme.app.data.installedRowId
import com.xanyme.app.data.installedTwinsOf
import com.xanyme.app.data.loadedIdentityKey
import com.xanyme.app.data.searchCatalogueCards
import com.xanyme.app.data.searchInstalledCards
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
import com.xanyme.app.ui.theme.SurfaceVariantDark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
 *  source installs from (plan Step 2). Row 350: the
 *  words live in the data layer
 *  (sourceProvenanceLabel/repoProvenanceName) so
 *  Sources, Manage, Installed and Search all label
 *  provenance identically — Seanime beside a repo
 *  twin can never read as the same source. */
fun repoDisplayName(repoUrl: String): String =
    com.xanyme.app.data.repoProvenanceName(repoUrl)

/** Our own built-in sources (owner: indistinguishable in
 *  Manage) — one test, used by every row/pill/filter.
 *  Public release builds (BUILTIN_SOURCES_INCLUDED=false,
 *  owner order 2026-12-18) answer false for everything: no
 *  Ours pill, no Ours mark, no Built-in section — a built-in
 *  installed under an earlier proof build simply lists as a
 *  normal installed source there. */
internal fun isOurSourceRepo(repoUrl: String): Boolean =
    // No built-in repo rows exist any more (1.22.45).
    false

/** Packages shipped in the built-in repo (assets/builtin-repo
 *  index). A healed installed row can carry repoUrl = ""
 *  (catalogue had no match when the record was rebuilt), so
 *  repoUrl alone lost its Ours mark and place in
 *  the Our filter (reviewer P2) — the package is the other
 *  half of the test for every INSTALLED row. Keep in step
 *  with the bundled index when a built-in is added/removed. */
internal val BUILTIN_PACKAGES = setOf(
    "eu.kanade.tachiyomi.animeextension.all.animetadka",
    "eu.kanade.tachiyomi.animeextension.all.anihub",
    "eu.kanade.tachiyomi.animeextension.all.watchanimeworld",
    "eu.kanade.tachiyomi.animeextension.all.toonplay",
    "eu.kanade.tachiyomi.animeextension.all.animex",
    "eu.kanade.tachiyomi.animeextension.all.miruro",
    "eu.kanade.tachiyomi.animeextension.all.kickassanime"
)

/** Our-source test for an installed row: built-in repo, or a
 *  built-in package whose healed record lost its repoUrl. */
internal fun isOurSource(
    repoUrl: String?,
    pkg: String?,
    origin: String? = null
): Boolean = when (origin) {
    // Pack sources are ours in ANY build (1.22.43) — the
    // viewer installed our pack themselves; the Ours mark
    // and filter must not vanish in a public build.
    com.xanyme.app.data.SourceOrigin.PACK -> true
    com.xanyme.app.data.SourceOrigin.PRESERVED -> true
    com.xanyme.app.data.SourceOrigin.BUILTIN -> true
    // A repo/file source reusing one of our package names
    // is not ours, whatever its package says.
    com.xanyme.app.data.SourceOrigin.REPO,
    com.xanyme.app.data.SourceOrigin.FILE -> false
    else -> (repoUrl.isNullOrBlank() &&
        pkg in BUILTIN_PACKAGES)
}

/** Opaque card fill for Manage rows (ghosting fix): the old
 *  translucent SurfaceFill let text beneath print through
 *  while scrolling. One clean neutral fill for every row —
 *  pack sources show like any other source, no violet
 *  tinted row (owner: previous clean style, 1.22.27). The
 *  parameter stays so callers read the same either way. */
internal fun manageCardColor(isOur: Boolean): Color =
    SurfaceVariantDark

/** Manage filter — ONE pill row: All / Installed /
 *  From storage / Yuzono / Salman / Seanime (plus any
 *  added repo, full name), scrollable. No "Ours" tab
 *  (owner, Patch 3): pack sources list normal like
 *  every other source. Sources installed from a file
 *  in storage get their own section. Repo picks the
 *  repo named by selectedRepo. */
internal enum class ManageFilter { All, Installed, Storage, Repo }

/** One full-name repo/filter pill, 36dp, count badge — the
 *  old equal-weight Row crushed "Built-in/Yuzono/Salman"
 *  into "Built-i/Yuzono/Salma" on phone (owner proof).
 *  Pills size to their label and scroll sideways instead. */
@Composable
internal fun ManagePill(
    label: String,
    count: Int?,
    selected: Boolean,
    isTv: Boolean,
    heightDp: Int = 36,
    onClick: () -> Unit
) {
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val pillFocus = androidx.compose.runtime.remember {
        androidx.compose.ui.focus.FocusRequester()
    }
    var reclaim by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(false)
    }
    androidx.compose.runtime.LaunchedEffect(reclaim, selected) {
        if (reclaim && selected && isTv) {
            kotlinx.coroutines.delay(80)
            runCatching { pillFocus.requestFocus() }
            reclaim = false
        }
    }
    Box(
        modifier = Modifier
            .focusRequester(pillFocus)
            .height(
                // TV pill honours heightDp (1.22.34
                // breathing: Manage passes 42 on TV);
                // phone keeps its adaptive pill exactly.
                if (isTv) heightDp.dp
                else ad.dp(heightDp.toFloat())
            )
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else SurfaceVariantDark
            )
            // Row 343: ring only, no focus grow in
            // Manage — the grow catching a dropped frame
            // while the heavy list composes read as page
            // zoom/ghosting on open/close (owner TV).
            .tvFocus(
                isTv, RoundedCornerShape(14.dp),
                focusedScale = 1f,
                ringColor = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    null
                }
            )
            .clickable { reclaim = true; onClick() }
            .padding(horizontal = if (isTv) 12.dp else ad.dp(14f)),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                fontSize = if (isTv) 12.5.sp else ad.sp(14.5f),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
            if (count != null) {
                Box(
                    modifier = Modifier
                        .padding(start = 7.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                                    .copy(alpha = 0.28f)
                            } else {
                                MaterialTheme.colorScheme.primary
                                    .copy(alpha = 0.20f)
                            }
                        )
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        "$count",
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onBackground
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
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
// ===== File map (big file) =====
// Sections: screen state + dialog state machine,
// Manage/installed rows, repo catalogue rows,
// dialogs (settings/actions/uninstall/twin),
// InstalledSourceRow at the end. Split candidates:
// row composable, dialogs, catalogue sections.
// Not split in Patch 4 (behaviour-preserving).
/**
 * One dialog state machine for a source row
 * (Patch 4): actions sheet and Source settings
 * are two states of ONE value, never two dialogs
 * closing/opening in the same frame — that
 * crossfade was the ghost overlap. Window
 * animations are off on both, so the switch is
 * a clean replace.
 */
private sealed interface SourceDialogState {
    data object None : SourceDialogState
    data class Actions(
        val identity: String
    ) : SourceDialogState
    data class Settings(
        val name: String,
        val sourceId: Long
    ) : SourceDialogState
}

/** Kill the dialog window crossfade (Patch 4). */
@Composable
private fun NoDialogWindowAnimation() {
    val window = (androidx.compose.ui.platform
        .LocalView.current.parent as?
        DialogWindowProvider)?.window
    androidx.compose.runtime.SideEffect {
        window?.setWindowAnimations(0)
    }
}

@Composable
fun SourcesScreen(
    isTv: Boolean,
    db: AppDatabase,
    onOpenSourcePage: (Long) -> Unit,
    highlightGuidance: Boolean = false,
    onBack: (() -> Unit)? = null,
    entryGate: com.xanyme.app.ui.components.FocusGate? = null,
    claimInitialFocus: Boolean = true,
    initialRepo: RepoId? = null,
    onOpenRepositories: (() -> Unit)? = null,
    initialRepoUrl: String? = null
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
                onInstallClaimsFocus = { installClaimsFocus = it },
                initialRepo = initialRepo,
                onOpenRepositories = onOpenRepositories,
                initialRepoUrl = initialRepoUrl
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
            claimInitialFocus = claimInitialFocus,
            initialRepo = initialRepo,
            onOpenRepositories = onOpenRepositories,
            initialRepoUrl = initialRepoUrl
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
    onInstallClaimsFocus: (Boolean) -> Unit = {},
    initialRepo: RepoId? = null,
    onOpenRepositories: (() -> Unit)? = null,
    initialRepoUrl: String? = null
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
        LoadedExtensions.applyEnabledStates(installed, context)
    }
    // Registry re-read tick (owner 2026-12-18, Sources 0 on
    // return): LoadedExtensions is a plain object filled
    // asynchronously at startup, so a plain read during
    // composition can cache "0 loaded" on a cold return.
    // Bump on every resume and keep re-checking (bounded)
    // while the database has rows but the registry is empty;
    // loadedCount below keys on this tick.
    var registryTick by remember { mutableStateOf(0) }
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
                        registryTick++
                    }
                }
            activity.lifecycle.addObserver(observer)
            onDispose {
                activity.lifecycle.removeObserver(observer)
            }
        }
    }
    LaunchedEffect(installed.isNotEmpty(), registryTick) {
        if (installed.isNotEmpty() &&
            LoadedExtensions.all().isEmpty()
        ) {
            repeat(40) {
                kotlinx.coroutines.delay(500)
                if (LoadedExtensions.all().isNotEmpty()) {
                    registryTick++
                    return@LaunchedEffect
                }
            }
        }
    }
    // Row 307 per-row collection: whole-map States held
    // unread at screen root; each row derives only its own
    // source's health/test slice, so one source's update
    // recomposes one row, not the whole Manage screen.
    val healthState = SourceHealth.statuses.collectAsState()
    val testState = com.xanyme.app.data.SourceTestStore.results
        .collectAsState()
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
    // Patch 3 twin switch offer: (active identity,
    // just-installed inactive identity) after an
    // install beside a same-id copy. Plain labelled
    // choice, phone + TV; keeping the current copy
    // is always one tap and the other copy stays
    // installed either way.
    var twinOffer by remember {
        mutableStateOf<Pair<String, String>?>(null)
    }
    // One dialog state machine (Patch 4): actions
    // sheet XOR Source settings, never both.
    var sourceDialog by remember {
        mutableStateOf<SourceDialogState>(
            SourceDialogState.None
        )
    }
    // Full install-failure reason (row 325): the row
    // shows a short form; tapping it (or the Not
    // supported button) reads the whole plain reason,
    // never truncated into invisibility.
    var installErrorDetail by remember {
        mutableStateOf<Pair<String, String>?>(null)
    }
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
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val navClearance =
        com.xanyme.app.ui.components.rememberPhoneNavClearance()
    val sidePad = when {
        inTvShell -> 0.dp
        // 1.22.39 Manage balloon fix: full-screen Manage
        // keeps the Installed column edges (126dp at the
        // 960dp reference) so opening it never jumps
        // +22% wider in one frame.
        isTv -> maxOf(
            com.xanyme.app.ui.components.SafeMargins.margin(context, isTv),
            126.dp
        )
        else -> ad.gutter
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
        // Update by package + name identity: the same
        // package in two repos is one extension; the
        // newest listed copy is the update road.
        available.filter { it.pkg.isNotBlank() }
            .groupBy { it.pkg }
            .mapValues { (_, rows) ->
                rows.maxByOrNull { it.versionCode }
                    ?: rows.first()
            }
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

    // Self-test batches are launched through
    // SourceHealth.launchSelfTests (patch6 reviewer P1):
    // app-scoped, so leaving this screen cannot cancel a
    // queued batch and strand Checking…; background
    // batches never pre-set Testing (a paced/queued
    // source keeps its last verdict until its probe
    // actually starts) and run 1-wide paced (row 307);
    // a manual tap pre-sets Testing at once and runs
    // parallel, unpaced.

    // Heal stranded extensions (next-patch fix, 1.4.0 box
    // proof): an extension installed while the record was
    // only written for a passing check lives in the
    // registry and on disk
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
            val recordedRows = db.source().all().first()
            val recordedPkgs = recordedRows
                .map { it.pkg }.toSet()
            val packPkgs = db.sourcePacks().recordOnce()
                ?.sourcePkgs?.split(',')
                ?.map { it.trim() }?.filter { it.isNotEmpty() }
                ?.toSet() ?: emptySet()
            val loadedPkgs = LoadedExtensions
                .allRegistered()
                .mapNotNull { it.pkg }
                .distinct()
            for (pkg in loadedPkgs) {
                if (pkg in recordedPkgs) continue
                val loadedOfPkg = LoadedExtensions.sourcesOfPkg(pkg)
                val sharedName = loadedOfPkg.firstOrNull()?.name ?: continue
                val cat = catalogue.firstOrNull {
                    it.pkg == pkg &&
                        it.name.equals(sharedName, true) &&
                        com.xanyme.app.data
                            .identityLanguage(it.language) ==
                            com.xanyme.app.data
                                .identityLanguage(
                                    loadedOfPkg
                                        .firstOrNull()
                                        ?.lang ?: ""
                                )
                } ?: catalogue.firstOrNull {
                    it.pkg == pkg &&
                        it.name.equals(sharedName, true)
                } ?: catalogue.firstOrNull { it.pkg == pkg }
                db.source().upsert(
                    InstalledSource(
                        id = installedRowId(
                            cat?.id ?: "pkg:$pkg", pkg,
                            loadedIdentityKey(
                                pkg, sharedName,
                                cat?.language
                                    ?: loadedOfPkg
                                        .firstOrNull()
                                        ?.lang ?: "",
                                loadedOfPkg.firstOrNull()
                                    ?.id ?: 0L
                            ),
                            recordedRows
                        ),
                        name = sharedName,
                        language = cat?.language
                            ?: loadedOfPkg.firstOrNull()?.lang ?: "",
                        version = cat?.version ?: "",
                        // Healed built-in with no catalogue
                        // match still records its real repo,
                        // never "" (reviewer P2).
                        repoUrl = cat?.repoUrl ?: "",
                        enabled = true,
                        pkg = pkg,
                        apkUrl = cat?.apkUrl ?: "",
                        versionCode = cat?.versionCode ?: 0,
                        // Origin (1.22.43): a stranded pack
                        // source heals as pack, a catalogue
                        // match by its repo, a built-in
                        // package with no match as builtin.
                        origin = when {
                            // Stale-record guard (reviewer
                            // P1): the record alone never
                            // makes a stranded source ours;
                            // its APK must carry the pinned
                            // pack signer too.
                            pkg in packPkgs &&
                                ExtensionLoader
                                    .installedSignerDigests(
                                        context, pkg
                                    ) == setOf(
                                        com.xanyme.app.data
                                            .SourcePackImport
                                            .PACK_SIGNER_SHA256
                                    ) ->
                                com.xanyme.app.data.SourceOrigin.PACK
                            pkg in BUILTIN_PACKAGES &&
                                ExtensionLoader
                                    .installedSignerDigests(
                                        context, pkg
                                    ) == setOf(
                                        com.xanyme.app.data
                                            .SourcePackImport
                                            .PACK_SIGNER_SHA256
                                    ) ->
                                com.xanyme.app.data.SourceOrigin.PRESERVED
                            cat != null ->
                                com.xanyme.app.data.SourceOrigin
                                    .derive(cat.repoUrl, pkg)
                            pkg in BUILTIN_PACKAGES ->
                                com.xanyme.app.data.SourceOrigin.PRESERVED
                            else ->
                                com.xanyme.app.data.SourceOrigin.FILE
                        }
                    )
                )
            }
            com.xanyme.app.data.SourcePackImport
                .reconcilePackRecord(db)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Heal failure waits for the next entry/refresh.
        }
    }

    var refreshInFlight by remember { mutableStateOf(false) }
    // Patch 2 Add Repo: a refresh asked for while one is
    // running is QUEUED, never dropped (dropping it made
    // Add Repo look like nothing happened); the repo just
    // added is checked by name and reported plainly.
    var refreshQueued by remember { mutableStateOf(false) }
    var pendingRepoCheck by remember {
        mutableStateOf<String?>(null)
    }
    var repoNotice by remember { mutableStateOf<String?>(null) }
    fun refresh() {
        if (refreshInFlight) {
            refreshQueued = true
            return
        }
        refreshInFlight = true
        scope.launch {
            // Keep the cached list on screen while checking
            // (ghosting/jump fix): loading only blanks the
            // catalogue when there is nothing cached to show.
            loading = true
            val outcome = withContext(Dispatchers.IO) { RepoIndex.fetchAll(com.xanyme.app.data.CustomRepos.list(context), context) }
            // Seanime (Patch 3): fetched LIVE from the
            // marketplace raw URL, never bundled — and
            // only while its repo is ON, or when this
            // visit explicitly opened its list from
            // Repositories. Off + not opened = no fetch.
            val seanimeWanted =
                com.xanyme.app.data.RepoSettings.isEnabled(
                    context, RepoId.SEANIME
                ) || initialRepo == RepoId.SEANIME
            val seanimeRows = if (seanimeWanted) {
                withContext(Dispatchers.IO) {
                    com.xanyme.app.data.SeanimeStore
                        .fetchCatalogue()
                }
            } else {
                null
            }
            val seanimeAnswered =
                !seanimeWanted || seanimeRows != null
            val fetched = outcome.allRows +
                seanimeRows.orEmpty()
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
                catalogueIdentityKey(it) + "|" + it.repoUrl
            }.toSet()
            val rest = fetched.filter {
                catalogueIdentityKey(it) + "|" + it.repoUrl !in shortlistKeys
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
                outcome.complete && seanimeAnswered &&
                    fetched.isNotEmpty() -> {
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
                fetched.isNotEmpty() -> {
                    // Partial: answered repos replace their
                    // rows, unanswered keep cached rows, a
                    // just-added repo appears at once
                    // (Patch 2 — never silent nothing).
                    available = com.xanyme.app.data
                        .mergePartialCatalogue(
                            available,
                            shortlist + rest,
                            outcome.answeredRepoUrls +
                                if (seanimeRows != null) {
                                    listOf(
                                        com.xanyme.app.data
                                            .REPO_SEANIME
                                    )
                                } else {
                                    emptyList()
                                }
                        )
                    SourcesCatalogueCache.available = available
                }
                else -> {
                    // Nothing answered: keep old catalogue.
                }
            }
            // Plain Add Repo verdict, by name.
            pendingRepoCheck?.let { repoUrl ->
                pendingRepoCheck = null
                val name = repoDisplayName(repoUrl)
                // Patch 1: a CloudStream (or other
                // non-Aniyomi) shape is named plainly,
                // never as a generic load failure.
                val badFormat =
                    outcome.unsupportedRepoFormats[repoUrl]
                repoNotice = when {
                    badFormat != null ->
                        RepoIndex.unsupportedRepoMessage(
                            badFormat, name
                        )
                    repoUrl in outcome.failedRepoUrls ->
                        "Couldn't load the $name repo — " +
                            "check the link and connection, " +
                            "then tap Refresh. The repo is " +
                            "saved in Repositories."
                    outcome.allRows.none {
                        it.repoUrl == repoUrl
                    } ->
                        "The $name repo answered but " +
                            "listed no installable sources."
                    else -> {
                        val n = outcome.allRows.count {
                            it.repoUrl == repoUrl
                        }
                        "Added $name — $n source(s) below, " +
                            "ready to install."
                    }
                }
            }
            healStranded(available)
            lastChecked = when {
                // Patch 1 refresh error: name the format
                // (CloudStream above all) instead of a
                // generic couldn't-load line.
                outcome.unsupportedRepoFormats.isNotEmpty() ->
                    outcome.unsupportedRepoFormats.entries
                        .first().let { (url, format) ->
                            RepoIndex.unsupportedRepoMessage(
                                format, repoDisplayName(url)
                            )
                        }
                fetched.isEmpty() && outcome.complete &&
                    seanimeAnswered ->
                    "Check failed — repos returned no sources"
                fetched.isEmpty() ->
                    "Check failed — repos didn't answer"
                !seanimeAnswered && outcome.complete ->
                    "Couldn't load the Seanime marketplace" +
                        " — tap Refresh to try again"
                !outcome.complete ->
                    "Couldn't load " +
                        outcome.failedRepoUrls.joinToString(
                            ", "
                        ) { repoDisplayName(it) } +
                        " — tap Refresh to try again"
                else -> "Last checked: just now"
            }
            loading = false
            refreshInFlight = false
            if (refreshQueued) {
                refreshQueued = false
                refresh()
            }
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
        // Seanime update (Patch 3): re-install from
        // the author's manifest (hash-pinned again),
        // swap the registered source, move the rows.
        if (com.xanyme.app.data.isSeanimePkg(pkg)) {
            updatingPkgs = updatingPkgs + pkg
            updateErrors = updateErrors - pkg
            try {
                val installedNow = withContext(
                    Dispatchers.IO
                ) {
                    com.xanyme.app.data.SeanimeStore
                        .install(context, repo.apkUrl, pkg)
                }
                LoadedExtensions.unregister(
                    LoadedExtensions.sourcesOfPkg(pkg),
                    promoteTwin = false
                )
                LoadedExtensions.register(
                    listOf(installedNow.source), pkg
                )
                for (row in rows) {
                    db.source().upsert(
                        row.copy(
                            version = repo.version,
                            versionCode = repo.versionCode,
                            repoUrl = repo.repoUrl,
                            apkUrl = repo.apkUrl,
                            origin = com.xanyme.app.data
                                .SourceOrigin.REPO
                        )
                    )
                }
                LoadedExtensions.clearLoadError(pkg)
                LoadedExtensions.applyEnabledStates(
                    installed, context
                )
                SourceHealth.launchSelfTests(
                    listOf(installedNow.source),
                    db, manual = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t is OutOfMemoryError) throw t
                com.xanyme.app.data.Diagnostics.record(
                    db, pkg, pkg, "Source update", t
                )
                updateErrors =
                    updateErrors + (pkg to t.userReason())
            } finally {
                updatingPkgs = updatingPkgs - pkg
            }
            return
        }
        // Patch 3 twins: an inactive twin updates
        // normally beside the active copy — update is
        // by package + name identity, never blocked
        // by the other copy.
        run {
            updatingPkgs = updatingPkgs + pkg
            updateErrors = updateErrors - pkg
            try {
                val apk = withContext(Dispatchers.IO) {
                    ExtensionLoader.obtainApk(
                        context, pkg, repo.apkUrl
                    )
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
                    // Ownership by package, never by name:
                    // a same-named twin's source is not
                    // this package's to unregister.
                    val oldSources =
                        LoadedExtensions.sourcesOfPkg(pkg)
                    LoadedExtensions.unregister(
                        oldSources, promoteTwin = false
                    )
                    LoadedExtensions.register(loaded, pkg)
                    for (row in rows) {
                        val match = loaded.firstOrNull { it.name.equals(row.name, ignoreCase = true) }
                        if (match != null) {
                            db.source().upsert(
                                row.copy(
                                    version = repo.version,
                                    versionCode = newCode,
                                    // The update road becomes the
                                    // origin (1.22.43): a pack
                                    // source updated from the
                                    // built-in list is builtin
                                    // now, a file plugin updated
                                    // from a repo is repo now —
                                    // never a stale origin/repo.
                                    repoUrl = repo.repoUrl,
                                    apkUrl = repo.apkUrl,
                                    origin = com.xanyme.app.data
                                        .SourceOrigin.derive(
                                            repo.repoUrl, pkg
                                        )
                                )
                            )
                        } else {
                            db.source().delete(row.id)
                            row.id.toLongOrNull()?.let { id ->
                                val identity =
                                    loadedIdentityKey(
                                        pkg, row.name,
                                        row.language, id
                                    )
                                SourceHealth.removeIdentity(
                                    identity, id
                                )
                                com.xanyme.app.data
                                    .SourceTestStore
                                    .removeIdentity(
                                        identity, id
                                    )
                                if (!LoadedExtensions
                                        .isTwinAmbiguous(id)
                                ) {
                                    db.source()
                                        .deletePick(row.id)
                                    db.sourceTests()
                                        .delete(id)
                                    db.sourceShow()
                                        .deleteAllForSource(id)
                                }
                            } ?: db.source().deletePick(row.id)
                        }
                    }
                    LoadedExtensions.clearLoadError(pkg)
                    // Instant update (owner: install/update felt
                    // slow because the check ran inline): the
                    // record above is already the new version,
                    // so the row stops saying Updating… now
                    // (finally below) and the four-leg check
                    // runs behind it, app-scoped (patch6):
                    // no Testing pre-set — the row keeps its
                    // last verdict until the paced probe
                    // actually starts, then Testing… ->
                    // verdict when it lands.
                    LoadedExtensions.applyEnabledStates(
                        installed, context
                    )
                    SourceHealth.launchSelfTests(
                        loaded, db, manual = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t is OutOfMemoryError) throw t
                com.xanyme.app.data.Diagnostics.record(db, pkg, pkg, "Source update", t)
                updateErrors = updateErrors + (pkg to t.userReason())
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
        val seanimeWanted =
            com.xanyme.app.data.RepoSettings.isEnabled(
                context, RepoId.SEANIME
            ) || initialRepo == RepoId.SEANIME
        val cacheHasSeanime =
            SourcesCatalogueCache.available.any {
                it.repoUrl ==
                    com.xanyme.app.data.REPO_SEANIME
            }
        if (SourcesCatalogueCache.isFresh(System.currentTimeMillis()) &&
            (!seanimeWanted || cacheHasSeanime)
        ) {
            healStranded(SourcesCatalogueCache.available)
        } else {
            refresh()
        }
    }

    // Installed versionCodes read from the APK files themselves, for
    // installs whose DB record predates versionCode recording.
    LaunchedEffect(installed) {
        val pkgs = installed.map { it.pkg }
            .filter {
                it.isNotBlank() &&
                    !com.xanyme.app.data.isSeanimePkg(it)
            }.distinct()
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
    // Patch 2 repository switches: a switched-off repo's
    // catalogue hides (unless this visit explicitly opened
    // that repo's install list from Repositories) and its
    // installed sources vanish from this page too.
    val enabledRepos = RepoSettings.enabledRepos(context)
    // Row 327 recomposition: the catalogue derivations
    // below ran on EVERY recomposition over hundreds
    // of rows, including a SharedPreferences read
    // (CustomRepos.list) inside the per-row filter.
    // Hoist the repo state once and remember the
    // derived lists on their real inputs; repo
    // switches still apply at once because their
    // state is a key.
    val customRepoStates = com.xanyme.app.data.CustomRepos
        .list(context)
        .map { it to RepoSettings.isCustomEnabled(context, it) }
    val availableShown = remember(
        available, installed, enabledRepos,
        initialRepo, initialRepoUrl, customRepoStates
    ) {
        val customUrls = customRepoStates.map { it.first }
        val customEnabled = customRepoStates
            .filter { it.second }.map { it.first }.toSet()
        catalogueAvailable(available, installed)
            .filter { row ->
                RepoSettings.isCatalogueVisible(
                    row.repoUrl, enabledRepos, initialRepo
                ) && (
                    row.repoUrl == initialRepoUrl ||
                        row.repoUrl !in customUrls ||
                        row.repoUrl in customEnabled
                    )
            }
    }

    // Repo is the TOP-LEVEL split (owner, 1.1.1): the repos never
    // merge into one list. Built-in first (the owner's test
    // extensions, installable offline), then Yuzono, then Salman,
    // then any other repo in the order it first appears. The
    // default selected tab stays Yuzono (below). Within a repo, the
    // start-here pick leads, the shortlist order is preserved after
    // it, and the language grouping that already existed is kept as
    // the sub-grouping inside the repo section.
    val repoSections: List<Pair<String, List<SourceInfo>>> =
        remember(availableShown) {
            val byRepo = availableShown.groupBy { it.repoUrl }
            val repoOrder = listOf(
                REPO_BUILTIN, REPO_YUZONO, REPO_SALMAN,
                com.xanyme.app.data.REPO_SEANIME
            ).filter { byRepo.containsKey(it) } +
                byRepo.keys.filter {
                    it != REPO_BUILTIN && it != REPO_YUZONO &&
                        it != REPO_SALMAN &&
                        it != com.xanyme.app.data.REPO_SEANIME
                }
            repoOrder.map { repo ->
                repo to byRepo.getValue(repo)
                    .sortedBy { if (isStartHere(it)) 0 else 1 }
            }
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
    var selectedRepo by remember { mutableStateOf(initialRepoUrl ?: initialRepo?.repoUrl ?: repoPrefs.getString("sources_last_repo", null)) }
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
    // Patch 1 Add Repo format check: the link is
    // fetched once before it is saved, so a CloudStream
    // repo.json (or any non-Aniyomi shape) is refused
    // plainly in the dialog and never saved as a dead
    // repo that fails every refresh. Cancelling the
    // dialog cancels the check — nothing is added
    // behind the viewer's back.
    var addRepoChecking by remember { mutableStateOf(false) }
    var addRepoCheckJob by remember {
        mutableStateOf<kotlinx.coroutines.Job?>(null)
    }
    fun openAddRepo() { showAddRepo = true }
    fun closeAddRepo() {
        showAddRepo = false
        addRepoChecking = false
        addRepoCheckJob?.cancel()
        addRepoCheckJob = null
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

    // ---- Add source from files (1.22.43) ----
    // Our sources pack or one source plugin APK, picked
    // inside the app: phone system picker (SAF, no storage
    // permission), TV in-app Downloads/USB browser with the
    // system picker as backup. One sheet walks browser ->
    // preview (New/Update/Same/Older, checkboxes, downgrade
    // unticked) -> sequential install -> plain result.
    val packRecord by db.sourcePacks().record()
        .collectAsState(initial = null)
    val packInstalledCount = installed.count {
        it.origin == com.xanyme.app.data.SourceOrigin.PACK
    }
    var importPhase by remember { mutableStateOf<ImportPhase?>(null) }
    var importPreview by remember {
        mutableStateOf<com.xanyme.app.data.SourcePackImport.ImportPreview?>(null)
    }
    var importSelected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var importProgress by remember { mutableStateOf("") }
    var importResults by remember {
        mutableStateOf<List<com.xanyme.app.data.SourcePackImport.ImportResult>>(
            emptyList()
        )
    }
    var importError by remember { mutableStateOf<String?>(null) }
    var tvCandidates by remember {
        mutableStateOf<List<com.xanyme.app.data.SourcePackImport.ImportFileCandidate>>(
            emptyList()
        )
    }
    var tvCandidatesLoading by remember { mutableStateOf(false) }
    var showRemovePack by remember { mutableStateOf(false) }
    var removingPack by remember { mutableStateOf(false) }
    // Busy-sheet cancel/stop (reviewer P1): Reading can
    // be cancelled outright; Installing stops between
    // sources. The generation guard stops a cancelled
    // prepare that finishes late from resurrecting the
    // sheet the viewer already closed.
    var importJob by remember {
        mutableStateOf<kotlinx.coroutines.Job?>(null)
    }
    var importGeneration by remember { mutableStateOf(0) }
    var importStopRequested by remember { mutableStateOf(false) }
    var browserFocusEpoch by remember { mutableStateOf(0) }
    // Row 306: Android 11+ scoped storage can hide the
    // sent pack from the automatic scan; the sheet then
    // offers the all-files settings road and rescans on
    // return, focus landing back in the list.
    var needsStorageAccess by remember { mutableStateOf(false) }
    var storageFocusEpoch by remember { mutableStateOf(0) }
    var tvCandidatesGeneration by remember { mutableStateOf(0) }
    var tvCandidatesJob by remember {
        mutableStateOf<kotlinx.coroutines.Job?>(null)
    }
    val removePackGate = remember { FocusGate() }
    var removePackArmedPressDownTime by remember {
        mutableStateOf(-1L)
    }
    // Focus returns to this button when a sheet closes —
    // never nowhere (the Add Repo rule).
    val addFilesGate = remember { FocusGate() }
    var addFilesArmedPressDownTime by remember { mutableStateOf(-1L) }
    fun closeImport() {
        importGeneration++
        tvCandidatesGeneration++
        tvCandidatesJob?.cancel()
        tvCandidatesJob = null
        importJob?.cancel()
        importJob = null
        importStopRequested = false
        com.xanyme.app.data.SourcePackImport.cleanup(importPreview)
        importPreview = null
        importPhase = null
        importSelected = emptySet()
        importResults = emptyList()
        importError = null
        importProgress = ""
        addFilesArmedPressDownTime = -1L
        if (isTv) scope.launch { addFilesGate.claim(1_000L) }
    }
    fun startPrepare(
        prepare: suspend () -> com.xanyme.app.data.SourcePackImport.ImportPreview
    ) {
        importPhase = ImportPhase.Reading
        importError = null
        val generation = ++importGeneration
        importJob = scope.launch {
            try {
                val preview = prepare()
                if (generation != importGeneration) {
                    // Cancelled while reading: the sheet
                    // is closed; drop the staging and
                    // never resurrect it.
                    com.xanyme.app.data.SourcePackImport
                        .cleanup(preview)
                    return@launch
                }
                importPreview = preview
                importSelected = preview.items.filter {
                    com.xanyme.app.data.importDefaultChecked(
                        it.state,
                        damaged = it.damagedReason.isNotBlank()
                    )
                }.map { it.pkg }.toSet()
                importPhase = ImportPhase.Preview
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t is OutOfMemoryError) throw t
                if (generation != importGeneration) {
                    return@launch
                }
                com.xanyme.app.data.Diagnostics.record(
                    db, "Source file", "", "Add source from files", t
                )
                importError = t.userReason()
                importPhase = ImportPhase.Error
            }
        }
    }
    fun cancelBusyImport() {
        when (importPhase) {
            ImportPhase.Reading -> closeImport()
            ImportPhase.Installing -> {
                importStopRequested = true
                importProgress =
                    "Stopping after this source…"
            }
            else -> Unit
        }
    }
    val safPicker = androidx.activity.compose
        .rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts
                .OpenDocument()
        ) { uri ->
            if (uri == null) {
                // Picker cancelled: the browser sheet is
                // still open on TV — re-land focus on its
                // System picker button (reviewer P1);
                // on phone, back to Manage, focus home.
                if (importPhase == ImportPhase.Browser) {
                    browserFocusEpoch++
                } else {
                    closeImport()
                }
            } else {
                startPrepare {
                    com.xanyme.app.data.SourcePackImport
                        .prepareFromUri(context, uri, db)
                }
            }
        }
    fun launchSafPicker() {
        runCatching {
            safPicker.launch(
                arrayOf(
                    "application/vnd.android.package-archive",
                    "application/zip",
                    "application/octet-stream"
                )
            )
        }.onFailure {
            importError =
                "This device has no file picker. Put the file in Downloads and try again."
            importPhase = ImportPhase.Error
        }
    }
    fun loadTvCandidates() {
        tvCandidatesLoading = true
        needsStorageAccess = isTv &&
            !com.xanyme.app.data.SourcePackImport
                .hasAllFilesAccess()
        val generation = ++tvCandidatesGeneration
        // Patch6: a fresher rescan cancels the older
        // scan outright (the generation guard below
        // still stops a late finisher overwriting).
        tvCandidatesJob?.cancel()
        tvCandidatesJob = scope.launch {
            val found = withContext(Dispatchers.IO) {
                com.xanyme.app.data.SourcePackImport
                    .listTvCandidates(context)
            }
            // A slower older scan (open + permission grant
            // racing) never overwrites a fresher list.
            if (generation == tvCandidatesGeneration) {
                tvCandidates = found
                tvCandidatesLoading = false
                needsStorageAccess = isTv &&
                    !com.xanyme.app.data.SourcePackImport
                        .hasAllFilesAccess()
            }
        }
    }
    val allFilesSettings = androidx.activity.compose
        .rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts
                .StartActivityForResult()
        ) {
            // Back from settings: rescan, and the sheet
            // re-lands focus on the first file (or back
            // on Allow if still hidden).
            storageFocusEpoch++
            loadTvCandidates()
        }
    fun launchAllFilesSettings() {
        // TV only — phone keeps the system picker and is
        // never asked for storage access.
        if (!isTv) return
        val intents = listOf(
            android.content.Intent(
                android.provider.Settings
                    .ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                android.net.Uri.parse(
                    "package:" + context.packageName
                )
            ),
            android.content.Intent(
                android.provider.Settings
                    .ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION
            ),
            android.content.Intent(
                android.provider.Settings
                    .ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse(
                    "package:" + context.packageName
                )
            )
        )
        for (intent in intents) {
            if (runCatching {
                    allFilesSettings.launch(intent)
                }.isSuccess
            ) {
                return
            }
        }
        // No settings screen on this box: stay in the
        // sheet — Refresh and the system picker remain.
    }
    val storagePermission = androidx.activity.compose
        .rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts
                .RequestPermission()
        ) { loadTvCandidates() }
    fun openAddFiles() {
        if (!isTv) {
            launchSafPicker()
            return
        }
        importPhase = ImportPhase.Browser
        loadTvCandidates()
        // Pre-Android-13 boxes: reading Downloads/USB needs
        // the storage permission (D-pad system dialog). The
        // MediaStore road and system picker work either way.
        if (android.os.Build.VERSION.SDK_INT <= 32 &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_EXTERNAL_STORAGE
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                storagePermission.launch(
                    android.Manifest.permission.READ_EXTERNAL_STORAGE
                )
            }
        }
    }
    fun addFilesOpenKeyModifier(): Modifier =
        if (!isTv) {
            Modifier
        } else {
            // Same armed-press road as Add Repo: no half of
            // the opening press can reach the sheet.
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
                                addFilesArmedPressDownTime =
                                    event.nativeKeyEvent.downTime
                            }
                            true
                        }
                        androidx.compose.ui.input.key.KeyEventType.KeyUp -> {
                            val armed = addFilesArmedPressDownTime
                            addFilesArmedPressDownTime = -1L
                            if (armed != -1L &&
                                armed == event.nativeKeyEvent.downTime
                            ) {
                                openAddFiles()
                            }
                            true
                        }
                        else -> true
                    }
                }
            }
        }
    fun doImportInstall() {
        val preview = importPreview ?: return
        if (importSelected.isEmpty()) return
        importPhase = ImportPhase.Installing
        importStopRequested = false
        importProgress = "Installing…"
        val generation = ++importGeneration
        importJob = scope.launch {
            try {
                val results = com.xanyme.app.data.SourcePackImport
                    .installSelected(
                        context, db, preview, importSelected,
                        shouldStop = { importStopRequested }
                    ) { done, total, item ->
                        withContext(Dispatchers.Main) {
                            importProgress =
                                "Installing ${item.name}… ${done + 1} of $total"
                        }
                    }
                if (generation != importGeneration) {
                    return@launch
                }
                importResults = results
                LoadedExtensions.applyEnabledStates(
                    db.source().all().first(), context
                )
                // Patch 3: a pack/file twin installed
                // beside the active copy offers the
                // plain labelled switch (claiming of
                // legacy state already happened inside
                // installSelected).
                twinOffer = results.flatMap { it.loaded }
                    .firstNotNullOfOrNull { source ->
                        val entry = LoadedExtensions
                            .entryOf(source)
                        val active = LoadedExtensions
                            .activeIdentityForId(source.id)
                        if (entry != null && !entry.active &&
                            active != null
                        ) {
                            active to entry.identity
                        } else {
                            null
                        }
                    } ?: twinOffer
                // Background check behind the result, same
                // road as a repo install, app-scoped
                // (patch6): no Testing pre-set, verdict
                // when the paced probe lands.
                val loaded = results.flatMap { it.loaded }
                if (loaded.isNotEmpty()) {
                    SourceHealth.launchSelfTests(
                        loaded, db, manual = false
                    )
                }
                importPhase = ImportPhase.Result
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t is OutOfMemoryError) throw t
                if (generation != importGeneration) {
                    return@launch
                }
                importError = t.userReason()
                importPhase = ImportPhase.Error
            }
        }
    }
    fun doRemovePack() {
        if (removingPack) return
        removingPack = true
        scope.launch {
            try {
                // Stale-record guard (reviewer P1): only
                // rows that still say origin=pack are
                // removed. A package the record remembers
                // but a repo/built-in now owns is not the
                // pack's to delete.
                com.xanyme.app.data.SourcePackImport
                    .reconcilePackRecord(db)
                val rows = db.source().all().first()
                val targets = rows.filter {
                    it.origin == com.xanyme.app.data.SourceOrigin.PACK
                }.distinctBy { it.pkg }
                // Sequential, one extension at a time, same
                // removal routine as per-source Uninstall.
                for (target in targets) {
                    uninstallExtensionEverywhere(
                        context, db, db.source().all().first(), target
                    )
                }
                db.sourcePacks().clear()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t is OutOfMemoryError) throw t
                com.xanyme.app.data.Diagnostics.record(
                    db, "Sources pack", "", "Remove pack", t
                )
            } finally {
                removingPack = false
                showRemovePack = false
                if (isTv) {
                    // The pack row is gone; land on the
                    // Add source from files door after
                    // the dialog window has closed, never
                    // behind it (reviewer P1 focus).
                    scope.launch {
                        kotlinx.coroutines.delay(300L)
                        addFilesGate.claim(1_500L)
                    }
                }
            }
        }
    }
    val selectedRepoUrl = selectedRepo?.takeIf { url -> repoSections.any { it.first == url } }
        ?: repoSections.firstOrNull { it.first == REPO_YUZONO }?.first
        ?: repoSections.firstOrNull()?.first
    // Patch 1 mobile tabs are explicit doors (All /
    // Installed / From storage / Yuzono / Salman /
    // Seanime / added repos): tapping Seanime while it
    // is off must open the Seanime tab and say so, not
    // silently fall back to Yuzono's list. Phone uses
    // the tapped repo as-is; TV keeps its fallback.
    val effectiveRepoUrl = if (isTv) {
        selectedRepoUrl
    } else {
        selectedRepo ?: selectedRepoUrl
    }
    // While searching, the catalogue list is the matches across
    // BOTH repos (the repo tabs step aside); otherwise it's the
    // selected repo's sources, as before.
    var manageFilter by remember { mutableStateOf(if (initialRepoUrl != null || initialRepo?.repoUrl != null) ManageFilter.Repo else ManageFilter.All) }
    // One pill row, one list (owner, 1.22.27): All is every
    // repo together, Ours the built-in list, Yuzono/Salman
    // (or an added repo) that repo alone, Installed steps
    // the catalogue aside. Every list is deduped by stable
    // source identity — the same source listed by two repos
    // (or twice by one) is ONE card, never a duplicate
    // ghost; in All the first repo in repo order wins
    // (built-in, then Yuzono, then Salman).
    // Patch 3: one card per identity (same package
    // in two repos = one card); a different-package
    // same-name twin is a second labelled card. The
    // old built-in name+language pass is deleted.
    fun dedupeSources(rows: List<SourceInfo>): List<SourceInfo> =
        dedupeCatalogueCards(rows)
    val visibleRepoSources = remember(
        repoSections, availableShown, manageFilter,
        searching, query, effectiveRepoUrl
    ) {
        when {
            // Patch 3 search: full catalogue across
            // every tab/filter, never narrowed by the
            // tab the viewer stands on (kick search on
            // the Yuzono tab finds Yuzono + our pack
            // twin below, never 0). Repo-off rows are
            // already absent from availableShown.
            searching -> searchCatalogueCards(
                availableShown, query
            )
            manageFilter == ManageFilter.Installed ||
                manageFilter == ManageFilter.Storage ->
                emptyList()
            manageFilter == ManageFilter.Repo ->
                dedupeSources(
                    repoSections.firstOrNull {
                        it.first == effectiveRepoUrl
                    }?.second ?: emptyList()
                )
            else -> dedupeSources(
                repoSections.flatMap { it.second }
            )
        }
    }
    val installedShown = remember(
        installed, searching, query, manageFilter,
        effectiveRepoUrl, isTv, enabledRepos,
        customRepoStates, available
    ) {
        if (searching) {
            // Patch 3 search: installed copies across
            // every tab (the pack twin shows beside
            // the repo card), repo-off still vanishes
            // per identity.
            searchInstalledCards(installed, query) {
                RepoSettings.isRowVisible(context, it)
            }
        } else {
            installed.filter {
                RepoSettings.isRowVisible(context, it) &&
                    (manageFilter !=
                        ManageFilter.Storage ||
                        it.origin ==
                        com.xanyme.app.data
                            .SourceOrigin.FILE) &&
                    // Phone repo tab: that repo's
                    // installed sources, by identity —
                    // same package listed by this repo
                    // belongs here even when it
                    // installed from the other repo;
                    // a different-package twin never
                    // belongs by name. TV unchanged.
                    (isTv ||
                        manageFilter !=
                        ManageFilter.Repo ||
                        installedBelongsToRepoTab(
                            it, effectiveRepoUrl,
                            available
                        ))
            }.distinctBy {
                if (it.pkg.isBlank()) {
                    "id|" + it.id
                } else {
                    installedIdentityKey(it)
                }
            }
        }
    }
    // Neighbour focus (1.17.9): uninstalling the row that
    // held focus lands focus on the nearest surviving row,
    // not on the nav rail — the same rule as the Installed
    // Sources page, through the shared NeighbourFocus
    // mechanism (Common.kt).
    val neighbourFocus = remember { com.xanyme.app.ui.components.NeighbourFocus() }
    // A filter/search change is not a removal: rows vanish
    // because the list narrowed, and the stale last-focused
    // key must not let the claim yank focus off the pill /
    // search field onto a surviving row. Clearing it here
    // (declared BEFORE the claim, so this effect runs first
    // in the same frame) lets the claim stay live in EVERY
    // filter — the old stand-down in Our/search meant
    // uninstalling the focused Our row dumped focus on the
    // nav rail (reviewer P2). Focusing a row again re-arms
    // it through onFocusChanged below.
    LaunchedEffect(manageFilter, selectedRepoUrl, searching, query) {
        neighbourFocus.focusedKey = null
    }
    com.xanyme.app.ui.components.rememberNeighbourFocusClaim(
        neighbourFocus,
        // Identity keys, matching focusedKey and
        // each row's claim gate (reviewer P1):
        // bare ids never matched the identity
        // focusedKey, so the claim fired on every
        // list change and targeted a gate no row
        // owns — TV uninstall focus was lost.
        installedShown.map { installedIdentityKey(it) }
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
    // Keyed on registryTick: resume / registry-filled
    // re-reads this instead of trusting a stale 0.
    val loadedCount = remember(registryTick, installed) {
        LoadedExtensions.all().size
    }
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
    val packRowVisible = packRecord != null && packInstalledCount > 0
    val installedBase = (if (loadErrors.isNotEmpty()) 1 else 0) +
        (if (guidanceVisible) 1 else 0) +
        (if (packRowVisible) 1 else 0) + 1 +
        (if (updatePkgs.isNotEmpty()) 1 else 0)

    // 1.22.8 (row 79): pull down = the same refresh() the
    // Refresh button calls (button kept, both faces; TV
    // wrapper is a pass-through). Guarded while a check is
    // already running, like the disabled button. A failed
    // check keeps the catalogue (refresh() already holds
    // that line) and the status line above the search says
    // so. Row-65 list keys below are untouched.
    // ONE filter pill row (owner, 1.22.27): All / Ours /
    // Installed / Yuzono / Salman, plus any added repo by
    // its full name — scrollable, pills sized to their
    // label, never cut. There
    // is no second repo row under it.
    val manageFilterRow: @Composable () -> Unit = {
        if (isTv) {
        LazyRow(
            // TV breathing (1.22.34): pills/rows were
            // cramped on the box; phone spacing untouched.
            horizontalArrangement = Arrangement.spacedBy(
                if (isTv) 12.dp else 8.dp
            ),
            modifier = Modifier.fillMaxWidth()
                .padding(top = if (isTv) 14.dp else 8.dp)
        ) {
            item(key = "filter-all") {
                ManagePill(
                    "All", dedupeSources(availableShown).size +
                        installed.distinctBy {
                            installedIdentityKey(it)
                        }.size,
                    manageFilter == ManageFilter.All, isTv,
                    heightDp = if (isTv) 42 else 36
                ) { manageFilter = ManageFilter.All }
            }
            // From storage: sources installed from a
            // single-source APK in storage get their
            // own section (owner, Patch 3). The pill
            // appears only when such a source exists —
            // no empty tab, no clutter.
            val storageCount = installed.count {
                it.origin ==
                    com.xanyme.app.data.SourceOrigin.FILE
            }
            if (storageCount > 0) {
            item(key = "filter-storage") {
                ManagePill(
                    "From storage",
                    storageCount,
                    manageFilter == ManageFilter.Storage,
                    isTv,
                    heightDp = if (isTv) 42 else 36
                ) { manageFilter = ManageFilter.Storage }
            }
            }
            item(key = "filter-installed") {
                ManagePill(
                    "Installed", installed.distinctBy {
                        installedIdentityKey(it)
                    }.size,
                    manageFilter == ManageFilter.Installed, isTv,
                    heightDp = if (isTv) 42 else 36
                ) { manageFilter = ManageFilter.Installed }
            }
            for ((repoUrl, repoSources) in repoSections) {
                if (repoUrl == REPO_BUILTIN) continue
                item(key = "filter-repo-$repoUrl") {
                    ManagePill(
                        label = repoDisplayName(repoUrl),
                        count = repoSources.size,
                        selected = manageFilter == ManageFilter.Repo &&
                            repoUrl == selectedRepoUrl,
                        isTv = isTv,
                        heightDp = if (isTv) 42 else 36
                    ) {
                        selectedRepo = repoUrl
                        repoPrefs.edit()
                            .putString("sources_last_repo", repoUrl)
                            .apply()
                        manageFilter = ManageFilter.Repo
                    }
                }
            }
        }
            } else {
        // Patch 1 phone tabs, in the owner's order and
        // always present as doors: All / Installed /
        // From storage / Yuzono / Salman / Seanime,
        // then any added repo by name. Comfortable
        // 44dp pills, sideways scroll, never cut.
        val storageCount = installed.count {
            it.origin ==
                com.xanyme.app.data.SourceOrigin.FILE
        }
        val namedRepos = listOf(
            REPO_YUZONO, REPO_SALMAN,
            com.xanyme.app.data.REPO_SEANIME
        )
        val extraRepos = customRepos.filter { url ->
            namedRepos.none { it.equals(url, true) }
        }
        LazyRow(
            horizontalArrangement =
                Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
                .padding(top = 10.dp, bottom = 4.dp)
        ) {
            item(key = "filter-all") {
                ManagePill(
                    "All",
                    dedupeSources(availableShown).size +
                        installed.distinctBy {
                            installedIdentityKey(it)
                        }.size,
                    manageFilter == ManageFilter.All,
                    isTv = false, heightDp = 44
                ) { manageFilter = ManageFilter.All }
            }
            item(key = "filter-installed") {
                ManagePill(
                    "Installed", installed.distinctBy {
                        installedIdentityKey(it)
                    }.size,
                    manageFilter ==
                        ManageFilter.Installed,
                    isTv = false, heightDp = 44
                ) {
                    manageFilter = ManageFilter.Installed
                }
            }
            item(key = "filter-storage") {
                ManagePill(
                    "From storage", storageCount,
                    manageFilter == ManageFilter.Storage,
                    isTv = false, heightDp = 44
                ) { manageFilter = ManageFilter.Storage }
            }
            for (repoUrl in namedRepos + extraRepos) {
                item(key = "filter-repo-$repoUrl") {
                    val availableCount = repoSections
                        .firstOrNull { it.first == repoUrl }
                        ?.second?.size ?: 0
                    val installedCount = installed.count {
                        it.repoUrl.equals(
                            repoUrl, ignoreCase = true
                        ) && RepoSettings.isRowVisible(
                            context, it
                        )
                    }
                    val total =
                        availableCount + installedCount
                    ManagePill(
                        label = repoDisplayName(repoUrl),
                        count = total.takeIf { it > 0 },
                        selected = manageFilter ==
                            ManageFilter.Repo &&
                            repoUrl.equals(
                                effectiveRepoUrl, true
                            ),
                        isTv = false, heightDp = 44
                    ) {
                        selectedRepo = repoUrl
                        repoPrefs.edit()
                            .putString(
                                "sources_last_repo", repoUrl
                            )
                            .apply()
                        manageFilter = ManageFilter.Repo
                        // Enabled but never fetched this
                        // visit (Seanime just switched
                        // on): load it now instead of an
                        // empty tab until manual Refresh.
                        val named =
                            RepoSettings.repoOfUrl(repoUrl)
                        val repoEnabled = when {
                            named != null ->
                                RepoSettings.isEnabled(
                                    context, named
                                )
                            else ->
                                RepoSettings
                                    .isCustomEnabled(
                                        context, repoUrl
                                    )
                        }
                        if (repoEnabled && !loading &&
                            repoSections.none {
                                it.first == repoUrl
                            }
                        ) {
                            refresh()
                        }
                    }
                }
            }
        }
        }
    }
    // Plain empty words for a phone repo tab: an off
    // repo (Seanime by default) says so and where the
    // switch lives, never a bare empty list.
    fun repoEmptyText(repoUrl: String?): String {
        val name = repoUrl?.let { repoDisplayName(it) }
            ?: "This repo"
        val named = RepoSettings.repoOfUrl(repoUrl)
        return when {
            named != null && !RepoSettings.isEnabled(
                context, named
            ) ->
                "$name is off — turn it on in " +
                    "Repositories above."
            repoUrl != null && customRepos.any {
                it.equals(repoUrl, true)
            } && !RepoSettings.isCustomEnabled(
                context, repoUrl
            ) ->
                "$name is off — turn it on in " +
                    "Repositories above."
            installedShown.isNotEmpty() ->
                "No more sources to install from $name."
            else ->
                "No sources from $name right now — " +
                    "tap Refresh."
        }
    }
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
    // Patch 1: header as one block — fixed above the
    // list on TV (unchanged), first scrolling item
    // on phone (whole page scrolls, no fixed top).
    // Build version in the Manage header (row 328):
    // every proof photo self-identifies its build.
    val appVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(
                context.packageName, 0
            ).versionName.orEmpty()
        }.getOrDefault("")
    }
    val manageHeader: @Composable () -> Unit = {
            if (isTv) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(top = 10.dp, bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Title takes the leftover width and
                    // ellipsises inside it (reviewer P2):
                    // unbounded, it could push Add Repo /
                    // Refresh off the safe frame.
                    Text(
                        if (appVersion.isBlank()) {
                            "Manage Sources"
                        } else {
                            "Manage Sources  ·  v$appVersion"
                        },
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text
                            .style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.size(10.dp))
                    // Add source from files (1.22.43): our
                    // pack / one plugin APK from Downloads or
                    // USB — a big visible door, never buried.
                    Button(
                        onClick = { openAddFiles() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(40.dp)
                            .focusGate(addFilesGate)
                            .then(addFilesOpenKeyModifier())
                            .focusProperties {
                                down = searchGate.requester
                                up = FocusRequester.Cancel
                            }
                            .tvFocus(true, RoundedCornerShape(12.dp), focusedScale = 1f, ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Text(
                            "Add source from files",
                            fontWeight = FontWeight.Bold, fontSize = 13.5.sp,
                            maxLines = 1, softWrap = false
                        )
                    }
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(40.dp)
                            .focusGate(addRepoGate)
                            .then(addRepoOpenKeyModifier())
                            .focusProperties {
                                down = searchGate.requester
                                up = FocusRequester.Cancel
                            }
                            .tvFocus(true, RoundedCornerShape(12.dp), focusedScale = 1f, ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Text(
                            "+ Add Repo",
                            fontWeight = FontWeight.Bold, fontSize = 13.5.sp,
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
                        shape = RoundedCornerShape(12.dp),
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
                            .tvFocus(true, RoundedCornerShape(12.dp), focusedScale = 1f, ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Text(
                            if (loading) "Checking…" else "↻ Refresh",
                            fontWeight = FontWeight.Bold, fontSize = 13.5.sp
                        )
                    }
                }
            } else {
                // Phone, same design as TV: title, then ONE
                // clean actions row — Add Repo and Refresh
                // side by side, equal weight, plain labels.
                // (Both pills beside the 30sp title squeezed
                // it into ellipsis on a phone width.)
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(top = ad.dp(12f), bottom = ad.dp(12f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Manage Sources",
                        color = MaterialTheme.colorScheme
                            .onBackground,
                        fontSize = ad.sp(26f),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        if (installedOrNull == null) {
                            "Loading…"
                        } else if (appVersion.isBlank()) {
                            "${installed.distinctBy { installedIdentityKey(it) }.size} installed"
                        } else {
                            "${installed.distinctBy { installedIdentityKey(it) }.size} installed" +
                                "  ·  v$appVersion"
                        },
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant,
                        fontSize = ad.sp(13.5f),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1, softWrap = false
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.weight(1f).height(ad.dp(48f))
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable { openAddRepo() }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "+ Add Repo",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = ad.sp(15f), fontWeight = FontWeight.Bold,
                            maxLines = 1, softWrap = false
                        )
                    }
                    Box(
                        modifier = Modifier.weight(1f).height(ad.dp(48f))
                            .focusGate(refreshGate)
                            .clip(RoundedCornerShape(14.dp))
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
                            fontSize = ad.sp(15f), fontWeight = FontWeight.Bold,
                            maxLines = 1, softWrap = false
                        )
                    }
                }
            }
            if (!isTv) {
                // Add source from files (1.22.43): one clean
                // full-width door under the actions row —
                // plain label, what it does in small words,
                // no clutter.
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .heightIn(min = ad.dp(52f))
                        .focusGate(addFilesGate)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceVariantDark)
                        .clickable { openAddFiles() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Add source from files",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = ad.sp(15f),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "Pick ›",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = ad.sp(14f),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (onOpenRepositories != null) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .heightIn(min = if (isTv) 52.dp else ad.dp(52f))
                        .tvRowFocus(isTv, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceVariantDark)
                        .clickable { onOpenRepositories() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Repositories",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = if (isTv) 15.sp else ad.sp(15f),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1, softWrap = false
                        )
                        if (isTv) {
                            Text(
                                "Yuzono · Salman · Seanime — turn a whole list on or off",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.5.sp,
                                maxLines = 1
                            )
                        }
                    }
                    Text(
                        "Open \u203a",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = if (isTv) 13.5.sp else ad.sp(14f),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1, softWrap = false
                    )
                }
            }
            repoNotice?.let { notice ->
                Text(
                    notice,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = if (isTv) 13.5.sp else ad.sp(13.5f),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = if (isTv) Int.MAX_VALUE else 2,
                    overflow = androidx.compose.ui.text
                        .style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            // Refresh result, plainly (1.22.7): checking / updates
            // waiting / up to date / failed — never silent.
            Text(
                when {
                    // Patch 1 format verdict stands alone,
                    // never under an up-to-date line.
                    lastChecked.contains(
                        "not supported yet"
                    ) || lastChecked.contains(
                        "isn't an Aniyomi"
                    ) || lastChecked.contains(
                        "didn't return a repo list"
                    ) || lastChecked.contains(
                        "Seanime list"
                    ) -> lastChecked
                    loading -> if (isTv) {
                        "Checking for source updates…"
                    } else {
                        "Checking…"
                    }
                    lastChecked.startsWith("Check failed") ->
                        if (isTv) {
                            "Couldn't check for updates — check the " +
                                "connection and tap Refresh"
                        } else {
                            "Couldn't check — tap Refresh"
                        }
                    lastChecked.startsWith("One repo") -> lastChecked
                    updatePkgs.isNotEmpty() ->
                        if (isTv) {
                            "${updatePkgs.size} source update" +
                                (if (updatePkgs.size == 1) "" else "s") +
                                " available — tap Update on the row"
                        } else {
                            "${updatePkgs.size} update" +
                                (if (updatePkgs.size == 1) "" else "s") +
                                " available"
                        }
                    installed.isNotEmpty() ->
                        if (isTv) {
                            "All sources up to date · $lastChecked"
                        } else {
                            "Up to date"
                        }
                    else -> lastChecked
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = if (isTv) 12.5.sp else ad.sp(12.5f),
                fontWeight = FontWeight.Medium,
                maxLines = if (isTv) Int.MAX_VALUE else 2,
                overflow = androidx.compose.ui.text
                    .style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 2.dp)
            )
            if (customRepos.isNotEmpty() && isTv) {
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
                                if (isTv) {
                                    "Paste the repo link (https://). Its " +
                                        "sources appear in a new repo tab " +
                                        "below, ready to install — same as " +
                                        "the built-in lists. A folder link " +
                                        "works too; the index name is added."
                                } else {
                                    "Paste an Aniyomi repo link " +
                                        "(https://…/index.min.json). " +
                                        "CloudStream repos aren't " +
                                        "supported yet."
                                },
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
                                    OutlinedButton(shape = RoundedCornerShape(12.dp), 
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
                        Button(shape = RoundedCornerShape(12.dp), 
                            modifier = Modifier.height(48.dp)
                                .tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = MaterialTheme.colorScheme.onPrimary),
                            onClick = {
                            // Patch 1: check the link's shape
                            // BEFORE saving it. A CloudStream
                            // repo.json (object with
                            // pluginLists), a Seanime list or
                            // any other non-Aniyomi shape is
                            // refused plainly here and never
                            // saved; a link that simply does
                            // not answer still saves and the
                            // refresh verdict speaks (it may
                            // be a passing connection fault).
                            val normalized =
                                com.xanyme.app.data.CustomRepos
                                    .normalize(repoLink)
                            if (addRepoChecking) {
                                // One check at a time; the
                                // button stays focusable
                                // (the TV rule), taps guard.
                            } else if (normalized == null) {
                                repoError =
                                    "That link doesn't look like " +
                                        "a repo link. Paste the " +
                                        "https:// link to the " +
                                        "repo's index.min.json " +
                                        "(or its folder)."
                            } else {
                                addRepoChecking = true
                                repoError = null
                                addRepoCheckJob = scope.launch {
                                    val format = if (
                                        normalized.equals(
                                            REPO_YUZONO, true
                                        ) || normalized.equals(
                                            REPO_SALMAN, true
                                        )
                                    ) {
                                        null
                                    } else {
                                        withContext(
                                            Dispatchers.IO
                                        ) {
                                            RepoIndex
                                                .fetchWithFormat(
                                                    normalized
                                                ).format
                                        }
                                    }
                                    addRepoChecking = false
                                    addRepoCheckJob = null
                                    if (format != null &&
                                        format.definitive
                                    ) {
                                        // Definitive wrong shape:
                                        // drop any earlier saved
                                        // copy too, so refresh
                                        // stops failing on it.
                                        com.xanyme.app.data
                                            .CustomRepos.remove(
                                                context, normalized
                                            )
                                        customRepos =
                                            com.xanyme.app.data
                                                .CustomRepos
                                                .list(context)
                                        if (selectedRepo ==
                                            normalized
                                        ) {
                                            selectedRepo = null
                                            manageFilter =
                                                ManageFilter.All
                                        }
                                        repoError = RepoIndex
                                            .unsupportedRepoMessage(
                                                format,
                                                repoDisplayName(
                                                    normalized
                                                )
                                            ) + " Not added."
                                    } else if (format ==
                                        com.xanyme.app.data
                                            .RepoFormat.NotJson
                                    ) {
                                        repoError = RepoIndex
                                            .unsupportedRepoMessage(
                                                format,
                                                repoDisplayName(
                                                    normalized
                                                )
                                            ) + " Not added."
                                    } else {
                                        val added =
                                            com.xanyme.app.data
                                                .CustomRepos.add(
                                                    context, normalized
                                                ) ?: normalized
                                        customRepos =
                                            com.xanyme.app.data
                                                .CustomRepos
                                                .list(context)
                                        selectedRepo = added
                                        manageFilter =
                                            ManageFilter.Repo
                                        pendingRepoCheck = added
                                        repoNotice =
                                            "Loading " +
                                                repoDisplayName(
                                                    added
                                                ) + " repo…"
                                        closeAddRepo()
                                        refresh()
                                    }
                                }
                            }
                        }) {
                            Text(
                                if (addRepoChecking) {
                                    "Checking…"
                                } else {
                                    "Add Repo"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    dismissButton = {
                        OutlinedButton(shape = RoundedCornerShape(12.dp), 
                            onClick = { closeAddRepo() },
                            modifier = Modifier.height(48.dp)
                                .tvFocus(isTv, RoundedCornerShape(12.dp))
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
                shape = RoundedCornerShape(14.dp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    cursorColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .heightIn(min = if (isTv) 52.dp else ad.dp(52f))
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
            if (!isTv) {
                manageFilterRow()
            }
    }
    Column(
        // Opaque page background, painted BEFORE the padding
        // so the side gutters are the page colour too — no
        // white/transparent break at the edges while the
        // list scrolls under the fixed header (owner,
        // 1.22.27). Same colour the shell paints behind us.
        modifier = Modifier.fillMaxSize()
            .background(
                if (isTv) {
                    com.xanyme.app.ui.tv.TvColors.Bg
                } else {
                    com.xanyme.app.ui.components.Pack.Bg
                }
            )
            .padding(horizontal = sidePad)
            .padding(top = manageTopPad)
    ) {
            if (isTv) {
                manageHeader()
            }
    LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxWidth()
            .background(
                if (isTv) {
                    com.xanyme.app.ui.tv.TvColors.Bg
                } else {
                    com.xanyme.app.ui.components.Pack.Bg
                }
            ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            top = if (isTv) 14.dp else 0.dp,
            bottom = if (isTv) 48.dp else navClearance + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(
            if (isTv) 14.dp else 0.dp
        )
    ) {
        // Patch 1 phone: the whole page is ONE scroll —
        // title, actions, status, search and tabs are
        // this first item and scroll away with the
        // list; nothing is fixed on top. TV keeps the
        // header fixed above the list, exactly as
        // before (focus entry chain untouched).
        if (!isTv) {
            item(key = "mobile-header") {
                Column { manageHeader() }
            }
        }
        // Sources that are on disk but failed to load at startup.
        if (loadErrors.isNotEmpty()) {
            item(key = "load-errors") {
                val first = loadErrors.entries.first()
                val more = loadErrors.size - 1
                Text(
                    if (isTv) {
                        "Some installed sources couldn't load — ${first.key}: ${first.value}" +
                            if (more > 0) " (+$more more)" else ""
                    } else {
                        "Some sources couldn't load — " +
                            first.key +
                            if (more > 0) " (+$more more)" else ""
                    },
                    color = MaterialTheme.colorScheme.error,
                    fontSize = if (isTv) 12.sp else ad.sp(13.5f),
                    maxLines = if (isTv) Int.MAX_VALUE else 2,
                    overflow = androidx.compose.ui.text
                        .style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
        // Start-here guidance: what a source is, in plain words, and
        // what to do first. Shown when zero sources are installed,
        // and highlighted when routed here from a failed play.
        if (guidanceVisible &&
            (isTv || manageFilter == ManageFilter.All)
        ) {
            item(key = "guidance") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 2.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceVariantDark)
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
        // Our sources pack record (1.22.43): version +
        // how many of its sources are installed, and the
        // one Remove pack door. Per-source disable/remove
        // stays on each row below.
        if (packRowVisible &&
            (isTv || manageFilter == ManageFilter.All ||
                manageFilter == ManageFilter.Installed)
        ) {
            item(key = "pack-record") {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(top = 8.dp, bottom = 2.dp)
                        .heightIn(min = if (isTv) 60.dp else ad.dp(60f))
                        .tvRowFocus(isTv, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceVariantDark)
                        .padding(
                            horizontal = if (isTv) 14.dp else ad.dp(14f),
                            vertical = if (isTv) 10.dp else ad.dp(10f)
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (packRecord?.version
                                        .isNullOrBlank()
                                    ) {
                                        "Sources pack"
                                    } else {
                                        "Sources pack " +
                                            packRecord?.version
                                                .orEmpty()
                                    },
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = if (isTv) 14.5.sp else ad.sp(14.5f),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text
                                    .style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        Text(
                            "$packInstalledCount source" +
                                (if (packInstalledCount == 1) "" else "s") +
                                " installed from the pack",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = if (isTv) 12.sp else ad.sp(12f),
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (!isTv && !removingPack) {
                                showRemovePack = true
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(if (isTv) 40.dp else ad.dp(40f))
                            .focusGate(removePackGate)
                            .then(
                                if (!isTv) {
                                    Modifier
                                } else {
                                    // Armed-press road (the
                                    // Add Repo lesson): no
                                    // half of the opening
                                    // press reaches the
                                    // dialog's Cancel.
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
                                                        removePackArmedPressDownTime =
                                                            event.nativeKeyEvent.downTime
                                                    }
                                                    true
                                                }
                                                androidx.compose.ui.input.key.KeyEventType.KeyUp -> {
                                                    val armed =
                                                        removePackArmedPressDownTime
                                                    removePackArmedPressDownTime = -1L
                                                    if (armed != -1L &&
                                                        armed == event.nativeKeyEvent.downTime &&
                                                        !removingPack
                                                    ) {
                                                        showRemovePack = true
                                                    }
                                                    true
                                                }
                                                else -> true
                                            }
                                        }
                                    }
                                }
                            )
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1f)
                    ) {
                        Text(
                            if (removingPack) "Removing…" else "Remove pack",
                            fontSize = if (isTv) 12.5.sp else ad.sp(13f),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
        // Patch 1 phone: each tab is one clean list —
        // a repo tab with nothing installed from it
        // shows only that repo's available sources.
        val showInstalledSection = isTv ||
            manageFilter == ManageFilter.All ||
            manageFilter == ManageFilter.Installed ||
            manageFilter == ManageFilter.Storage ||
            installedShown.isNotEmpty()
        if (showInstalledSection) {
        item(key = "installed-head") {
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
                fontSize = if (isTv) 15.5.sp else ad.sp(16.5f),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(
                    top = if (isTv) 8.dp else 10.dp,
                    bottom = 4.dp
                )
            )
        }
        }
        if (updatePkgs.isNotEmpty() &&
            (isTv || installedShown.any {
                it.pkg in updatePkgs
            })
        ) {
            item(key = "update-head") {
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
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(if (isTv) 34.dp else 40.dp)
                                .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1f, ringColor = MaterialTheme.colorScheme.onPrimary)
                        ) {
                            Text(
                                "Update all (${updatePkgs.size})",
                                fontWeight = FontWeight.Bold,
                                fontSize = if (isTv) 13.5.sp else 15.sp
                            )
                        }
                    }
                }
            }
        }
        if (installedShown.isEmpty() &&
            showInstalledSection
        ) {
            item(key = "installed-empty") {
                Text(
                    when {
                        installedOrNull == null -> "Loading your sources…"
                        searching -> "No installed source matches '$query'."
                        !isTv && manageFilter ==
                            ManageFilter.Storage ->
                            "No sources from storage yet — " +
                                "use Add source from files above."
                        loadedCount > 0 && isTv ->
                            "Your sources are loaded — their records are still being restored."
                        !isTv && manageFilter ==
                            ManageFilter.Installed ->
                            "No sources installed yet."
                        else ->
                            "No sources installed yet. Pick one below to start watching."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (isTv) 14.sp else ad.sp(14.5f),
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }
        } else {
            itemsIndexed(installedShown, key = { _, it ->
                // Repo + id in the key (reviewer P1):
                // a built-in/repo twin
                // can never collide in the list.
                "inst-" + it.repoUrl + "|" + it.id +
                    "|" + if (it.pkg.isBlank()) {
                        it.name
                    } else {
                        sourceIdentityKey(it.pkg, it.name)
                    }
            }) { instIndex, src ->
                // 1.17.9: the wrapper reports this row's focus
                // to the neighbour-focus memory; the row
                // registers its claim target with it (below).
                // 1.22.10: also the page host's last-focused,
                // with scroll-then-claim restore.
                val rowIndex = installedBase + instIndex
                Box(
                    modifier = Modifier.onFocusChanged { state ->
                        if (state.hasFocus) {
                            // Patch 3: twins share the
                            // source id — focus memory
                            // keys on identity.
                            val focusKey =
                                installedIdentityKey(src)
                            neighbourFocus.focusedKey =
                                focusKey
                            if (isTv) {
                                reportRow(
                                    neighbourFocus
                                        .gateFor(focusKey),
                                    rowIndex
                                )
                            }
                        }
                    }
                ) {
                // Row 350 identity join: this row's loaded
                // source is its OWN package + name, never
                // the first same-named twin. A Seanime
                // Anikoto row beside a repo Anikoto row
                // used to bind health/open/test/unlock/
                // settings by bare name, so one twin
                // spoke for the other. Name-only is the
                // last resort, and only when unique.
                val sectionsOfRow = (
                    if (src.pkg.isNotBlank()) {
                        LoadedExtensions
                            .sourcesOfPkg(src.pkg)
                            .filter {
                                it.name.equals(
                                    src.name, true
                                )
                            }
                    } else {
                        emptyList()
                    }
                    ).ifEmpty {
                    // Id fallback only when the loaded
                    // source's package is this row's
                    // (or unknown): a same-id twin of
                    // another origin never binds here.
                    listOfNotNull(
                        src.id.toLongOrNull()?.let { id ->
                            LoadedExtensions.byId(id)
                                ?.takeIf { loaded ->
                                    val owner =
                                        LoadedExtensions
                                            .pkgOf(id)
                                    owner.isNullOrBlank() ||
                                        owner == src.pkg
                                }
                        }
                    )
                }.ifEmpty {
                    // Name-only only for a row with no
                    // package of its own, and only
                    // when the name is unique loaded.
                    if (src.pkg.isNotBlank()) {
                        emptyList()
                    } else {
                        LoadedExtensions.all().filter {
                            it.name.equals(src.name, true)
                        }.singleOrNull()
                            ?.let { listOf(it) }
                            ?: emptyList()
                    }
                }.distinctBy { it.id }
                val loadedSource = sectionsOfRow
                    .firstOrNull()
                // Patch 3 twin state for this row: its
                // own identity, whether it is the copy
                // in use, and whether a same-name twin
                // is installed beside it.
                val rowIdentity = installedIdentityKey(src)
                val rowEntry = loadedSource?.let {
                    LoadedExtensions.entryOf(it)
                }
                val isActiveCopy = rowEntry?.active ?: true
                val hasTwin = installedTwinsOf(
                    src, installed
                ).isNotEmpty() || (loadedSource?.let {
                    LoadedExtensions.identitiesForId(it.id)
                        .size > 1
                } ?: false)
                // Every loaded section of this row's extension
                // (1.3.0 fix): a multi-source extension's row used
                // to speak for only the first same-named section —
                // its other sections were rendered NOWHERE on this
                // screen, so the sections the viewer saw failing
                // on the Sources tab were invisible and
                // unactionable here. They are listed under the
                // row below, each with its own check words and
                // its own Browse door.
                val health by remember(
                    loadedSource?.id, rowIdentity,
                    isActiveCopy
                ) {
                    derivedStateOf {
                        // Reading the published flow
                        // keeps this row recomposing;
                        // the inactive twin reads its
                        // OWN identity health, never
                        // the active copy's.
                        healthState.value
                        if (isActiveCopy) {
                            loadedSource?.let {
                                healthState.value[it.id]
                            } ?: SourceStatus.Unknown
                        } else {
                            com.xanyme.app.data.SourceHealth
                                .statusOfIdentity(rowIdentity)
                        }
                    }
                }
                val storedTest by remember(
                    loadedSource?.id, rowIdentity,
                    isActiveCopy
                ) {
                    derivedStateOf {
                        testState.value
                        if (isActiveCopy) {
                            testState.value[
                                loadedSource?.id ?: -1
                            ]
                        } else {
                            com.xanyme.app.data
                                .SourceTestStore
                                .ofIdentity(rowIdentity)
                        }
                    }
                }
                val updateRepo = updateRepoFor(src)
              Column {
                // The row itself is InstalledSourceRow (1.2.0):
                // extracted so its focus structure — no clickable
                // container around the buttons — is contract-
                // tested. See its own comment.
                InstalledSourceRow(
                    name = src.name,
                    isOurSource = false,
                    // Normal labels for every origin
                    // (owner, Patch 3): pack sources
                    // like repo sources; a storage
                    // install says "Installed from
                    // storage" under its name.
                    metaLine = "${src.language.uppercase()}  \u2022  v${src.version}  \u2022  ${com.xanyme.app.data.sourceProvenanceLabel(src.repoUrl, src.origin, src.pkg)}" +
                        if (!hasTwin) {
                            ""
                        } else if (isActiveCopy) {
                            "  \u2022  Copy in use"
                        } else {
                            "  \u2022  Not the copy in use"
                        },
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
                    anyBusy = src.pkg in updatingPkgs ||
                        installedIdentityKey(src) in
                        installingIds,
                    uninstallEnabled = src.pkg !in updatingPkgs,
                    updateError = updateErrors[src.pkg],
                    enabled = src.enabled,
                    isTv = isTv,
                    // Patch 1 phone: same neat row as
                    // browse, tap opens the actions.
                    compactTapActions = !isTv,
                    claimGate = neighbourFocus.gateFor(
                        installedIdentityKey(src)
                    ),
                    isActiveCopy = isActiveCopy,
                    onUseThisCopy = if (hasTwin &&
                        !isActiveCopy && loadedSource != null
                    ) {
                        {
                            scope.launch {
                                com.xanyme.app.data
                                    .TwinSwitch.switchTo(
                                        context, rowIdentity
                                    )
                                LoadedExtensions
                                    .applyEnabledStates(
                                        db.source().all()
                                            .first(),
                                        context
                                    )
                                loadedSource.let { ls ->
                                    SourceHealth
                                        .launchSelfTests(
                                            listOf(ls), db,
                                            manual = false
                                        )
                                }
                            }
                            Unit
                        }
                    } else {
                        null
                    },
                    onOpen = loadedSource
                        ?.takeIf { isActiveCopy }
                        ?.let { ls ->
                            { onOpenSourcePage(ls.id) }
                        },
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
                            // Manual: the viewer's own tap,
                            // never gated — Testing… at once
                            // on every section, checks in
                            // parallel, app-scoped so leaving
                            // the screen strands nothing
                            // (patch6).
                            SourceHealth.launchSelfTests(
                                toTest, db, manual = true
                            )
                        }
                    },
                    onUnlock = loadedSource
                        ?.takeIf { isActiveCopy }
                        ?.takeIf {
                            // 429 never Unlock (catalog
                            // road): a rate-limited last
                            // verdict hides the door.
                            val failedReason =
                                (health as? com.xanyme.app
                                    .data.SourceStatus.Failed)
                                    ?.reason.orEmpty()
                            com.xanyme.app.data
                                .SourceWebUnlock
                                .unlockUrlFor(it) != null &&
                                !com.xanyme.app.data
                                    .Diagnostics
                                    .isRateLimitedText(
                                        failedReason
                                    )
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
                    onUninstall = { uninstallTarget = src },
                    // Source settings for EVERY loaded
                    // source (row 323): the panel's
                    // domain/mirror section is generic;
                    // a source with no preferences of
                    // its own says so plainly there.
                    // Gating on ConfigurableAnimeSource
                    // hid the door entirely for sources
                    // that don't declare prefs (owner
                    // TV: "source settings are not
                    // there").
                    actionsOpen = (sourceDialog as?
                        SourceDialogState.Actions)
                        ?.identity == rowIdentity,
                    onActionsOpenChange = { open ->
                        sourceDialog = if (open) {
                            SourceDialogState.Actions(
                                rowIdentity
                            )
                        } else if (sourceDialog is
                            SourceDialogState.Actions
                        ) {
                            SourceDialogState.None
                        } else {
                            sourceDialog
                        }
                    },
                    onSourceSettings = loadedSource
                        ?.takeIf { isActiveCopy }
                        ?.let { ls ->
                            {
                                sourceDialog =
                                    SourceDialogState
                                        .Settings(
                                            ls.name, ls.id
                                        )
                            }
                        }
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
                        val sectionEntry =
                            LoadedExtensions.entryOf(section)
                        val sectionActive =
                            sectionEntry?.active ?: true
                        val sectionIdentity =
                            sectionEntry?.identity
                        val sHealth by remember(
                            section.id, sectionIdentity,
                            sectionActive
                        ) {
                            derivedStateOf {
                                healthState.value
                                if (sectionActive) {
                                    healthState.value[section.id]
                                        ?: SourceStatus.Unknown
                                } else if (sectionIdentity != null) {
                                    com.xanyme.app.data
                                        .SourceHealth
                                        .statusOfIdentity(
                                            sectionIdentity
                                        )
                                } else {
                                    SourceStatus.Unknown
                                }
                            }
                        }
                        val sTest by remember(
                            section.id, sectionIdentity,
                            sectionActive
                        ) {
                            derivedStateOf {
                                testState.value
                                if (sectionActive) {
                                    testState.value[section.id]
                                } else {
                                    sectionIdentity?.let {
                                        com.xanyme.app.data
                                            .SourceTestStore
                                            .ofIdentity(it)
                                    }
                                }
                            }
                        }
                        // Local copy: smart cast cannot
                        // see through the delegated property.
                        val sHealthNow = sHealth
                        val sLine = when (sHealthNow) {
                            is SourceStatus.Working ->
                                sTest?.summaryLine() ?: "Working"
                            is SourceStatus.Failed -> sHealthNow.reason
                            is SourceStatus.Testing -> "Checking…"
                            // Stored verdict speaks (Round 1):
                            // a first failed check returns the
                            // status to Unknown (grace) but its
                            // result still shows.
                            SourceStatus.Unknown ->
                                sTest?.summaryLine()
                                    ?: "Not checked yet"
                        }
                        val sFailed = sHealth is SourceStatus.Failed ||
                            (sTest?.allOk == false)
                        // Section row: one
                        // row both faces, health merged into
                        // the meta line, opaque fill.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, top = 3.dp, bottom = 3.dp)
                                .heightIn(min = if (isTv) 48.dp else ad.dp(56f))
                                .tvRowFocus(isTv, RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    manageCardColor(
                                        isOurSource(src.repoUrl, src.pkg, src.origin)
                                    )
                                )
                                .clickable {
                                    if (sectionActive) {
                                        onOpenSourcePage(section.id)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                // Full name, never cut: wraps
                                // to a second line (owner).
                                Text(
                                    "${src.name}  •  ${languageName(section.lang)}",
                                    color = MaterialTheme.colorScheme.onBackground,
                                    fontSize = if (isTv) 14.sp else ad.sp(15f),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2
                                )
                                Text(
                                    "● $sLine",
                                    color = if (sFailed) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    },
                                    fontSize = 12.sp,
                                    // TV: the failure reason
                                    // wraps to 2 lines instead
                                    // of ellipsising unreadable
                                    // (reviewer P2).
                                    maxLines = if (isTv) 2 else 1,
                                    overflow = androidx.compose.ui.text
                                        .style.TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                "Browse ›",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(start = 10.dp)
                            )
                        }
                    }
                }
              }
                }
            }
        }
        // Available — the one filter row's list.
        // Patch 1 phone: Installed / From storage tabs
        // are installed-only, no browse list under them.
        val showBrowse = isTv ||
            manageFilter == ManageFilter.All ||
            manageFilter == ManageFilter.Repo
        if (showBrowse) {
        if (loading && available.isEmpty()) {
            item(key = "catalogue-loading") {
                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        } else if (repoSections.isEmpty() &&
            manageFilter != ManageFilter.Installed &&
            (isTv || manageFilter != ManageFilter.Storage)
        ) {
            item(key = "catalogue-empty") {
                Text(
                    if (isTv) {
                        "No sources available right now. Check the connection and tap Refresh."
                    } else if (manageFilter ==
                        ManageFilter.Repo
                    ) {
                        repoEmptyText(effectiveRepoUrl)
                    } else if (installed.isNotEmpty()) {
                        "Everything here is already installed."
                    } else {
                        "No sources right now — tap Refresh."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (isTv) 14.sp else ad.sp(14.5f),
                    modifier = Modifier.padding(top = 16.dp, bottom = 10.dp)
                )
            }
        } else {
            // The one filter row (All/Ours/Installed/repos).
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
                        if (isTv) {
                            manageFilterRow()
                        }
                        Text(
                            if (manageFilter ==
                                ManageFilter.Installed
                            ) {
                                "Results for '$query'  •  " +
                                    "${installedShown.size} installed"
                            } else {
                                "Results for '$query'  •  " +
                                    "${visibleRepoSources.size} available"
                            },
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                }
            } else if (isTv) {
            item(key = "repo-tabs") {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    // Installed filter: the installed section
                    // above IS the list, so the browse heading
                    // steps aside — only the one filter row
                    // stays, as the way back out.
                    if (manageFilter != ManageFilter.Installed) {
                        Text(
                            "Browse & install",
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
                    }
                    manageFilterRow()
                }
            }
            }
            if (!isTv && !searching &&
                visibleRepoSources.isEmpty() && !loading
            ) {
                item(key = "browse-empty") {
                    Text(
                        when {
                            manageFilter ==
                                ManageFilter.Repo ->
                                repoEmptyText(
                                    effectiveRepoUrl
                                )
                            installed.isNotEmpty() ->
                                "Everything here is " +
                                    "already installed."
                            else ->
                                "No sources right now — " +
                                    "tap Refresh."
                        },
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant,
                        fontSize = ad.sp(14.5f),
                        modifier = Modifier.padding(
                            top = 14.dp, bottom = 10.dp
                        )
                    )
                }
            }
            // Language grouping within the filtered list —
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
                    item(key = "lang-$manageFilter-$selectedRepoUrl-$lang") {
                        Text(
                            "${languageName(lang)}  •  ${langSources.size}",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = if (isTv) 15.sp else ad.sp(16f),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(
                                top = if (isTv) 10.dp else 14.dp,
                                bottom = if (isTv) 2.dp else 4.dp
                            )
                        )
                    }
                    // Key without repoUrl: the same card
                    // keeps its identity across All/repo
                    // filter switches (no duplicate ghost
                    // placement while scrolling).
                    itemsIndexed(langSources, key = { _, it -> "avail-" + it.repoUrl + "|" + it.id + "|" + sourceIdentityKey(it.pkg, it.name) + "|" + it.language.lowercase() }) { availIndex, src ->
                        // Patch 3: install state keys on
                        // identity — twins share the
                        // catalogue id and must not spin /
                        // error on each other's row.
                        val installKey =
                            catalogueIdentityKey(src)
                        val availGate = rowGate(
                            "avail-" + sourceIdentityKey(src.pkg, src.name) +
                                "|" + src.language.lowercase()
                        )
                        val doInstall: () -> Unit = {
                            scope.launch {
                                // Seanime install (Patch 3):
                                // manifest + payload into
                                // private storage, hash-
                                // pinned, compile-checked.
                                // Plain refusal (ChromeDP,
                                // un-runnable TypeScript)
                                // lands on the row.
                                if (com.xanyme.app.data
                                        .isSeanimePkg(src.pkg)
                                ) {
                                    installingIds =
                                        installingIds + installKey
                                    installErrors =
                                        installErrors - installKey
                                    try {
                                        val installedNow =
                                            withContext(
                                                Dispatchers.IO
                                            ) {
                                                com.xanyme.app
                                                    .data
                                                    .SeanimeStore
                                                    .install(
                                                        context,
                                                        src.apkUrl,
                                                        src.pkg
                                                    )
                                            }
                                        LoadedExtensions
                                            .register(
                                                listOf(
                                                    installedNow
                                                        .source
                                                ),
                                                src.pkg
                                            )
                                        twinOffer = com.xanyme
                                            .app.data.TwinSwitch
                                            .noteTwinInstalled(
                                                context,
                                                listOf(
                                                    installedNow
                                                        .source
                                                )
                                            ) ?: twinOffer
                                        val myKey =
                                            catalogueIdentityKey(
                                                src
                                            )
                                        installed.filter {
                                            it.id != src.id &&
                                                identityKeysMatch(
                                                    installedIdentityKey(
                                                        it
                                                    ),
                                                    myKey
                                                )
                                        }.forEach {
                                            db.source()
                                                .delete(it.id)
                                        }
                                        db.source().upsert(
                                            InstalledSource(
                                                id = installedRowId(
                                                    src.id,
                                                    src.pkg,
                                                    myKey,
                                                    installed
                                                ),
                                                name = src.name,
                                                language =
                                                    src.language,
                                                version =
                                                    src.version,
                                                repoUrl =
                                                    src.repoUrl,
                                                enabled = true,
                                                pkg = src.pkg,
                                                apkUrl =
                                                    src.apkUrl,
                                                versionCode =
                                                    src.versionCode,
                                                origin =
                                                    com.xanyme
                                                        .app.data
                                                        .SourceOrigin
                                                        .REPO
                                            )
                                        )
                                        installingIds =
                                            installingIds -
                                                installKey
                                        installErrors =
                                            installErrors -
                                                installKey
                                        if (isTv) {
                                            scope.launch {
                                                kotlinx
                                                    .coroutines
                                                    .delay(150L)
                                                refreshGate
                                                    .claim(
                                                        1_000L
                                                    )
                                            }
                                        }
                                        // Off-repo install
                                        // stays vanished:
                                        // apply switches
                                        // incl. the new row
                                        // before any probe.
                                        LoadedExtensions
                                            .applyEnabledStates(
                                                installed +
                                                    InstalledSource(
                                                        id = src.id,
                                                        name = src.name,
                                                        language =
                                                            src.language,
                                                        version =
                                                            src.version,
                                                        repoUrl =
                                                            src.repoUrl,
                                                        enabled = true,
                                                        pkg = src.pkg
                                                    ),
                                                context
                                            )
                                        SourceHealth
                                            .launchSelfTests(
                                                listOf(
                                                    installedNow
                                                        .source
                                                ),
                                                db,
                                                manual = false
                                            )
                                    } catch (
                                        e: CancellationException
                                    ) {
                                        throw e
                                    } catch (t: Throwable) {
                                        if (t is
                                            OutOfMemoryError
                                        ) {
                                            throw t
                                        }
                                        com.xanyme.app.data
                                            .Diagnostics
                                            .record(
                                                db, src.name,
                                                src.id,
                                                "Install", t
                                            )
                                        installErrors =
                                            installErrors +
                                                (installKey to
                                                    t.userReason())
                                    } finally {
                                        installingIds =
                                            installingIds -
                                                installKey
                                    }
                                    return@launch
                                }
                                // Patch 3 twins: install
                                // beside a same-name copy
                                // is always allowed. The
                                // registry keeps one ACTIVE
                                // copy per source id; the
                                // labelled switch is offered
                                // after install.
                                installingIds = installingIds + installKey
                                installErrors = installErrors - installKey
                                try {
                                    val apk = withContext(Dispatchers.IO) {
                                        ExtensionLoader.obtainApk(
                                            context, src.pkg,
                                            src.apkUrl
                                        )
                                    }
                                    val loaded = withContext(Dispatchers.IO) {
                                        ExtensionLoader.loadApk(context, apk)
                                    }
                                    if (loaded.isEmpty()) {
                                        installErrors = installErrors + (installKey to "Couldn't load this extension — no working source inside it.")
                                    } else {
                                        LoadedExtensions.register(loaded, src.pkg)
                                        twinOffer = com.xanyme
                                            .app.data.TwinSwitch
                                            .noteTwinInstalled(
                                                context, loaded
                                            ) ?: twinOffer
                                        // Instant install (owner:
                                        // install felt slow — the
                                        // four-leg check ran inline
                                        // before the row counted).
                                        // The record is written
                                        // FIRST and the Installing…
                                        // state clears at once; the
                                        // check then runs behind
                                        // the installed row (patch6:
                                        // Testing… only once its
                                        // paced probe starts). The
                                        // record is written whether
                                        // or not the check passes
                                        // (1.4.0 box proof: a failed
                                        // check must never leave an
                                        // invisible, undeletable
                                        // extension).
                                        val apkCode = withContext(Dispatchers.IO) {
                                            ExtensionLoader.apkVersionCode(context, apk)
                                        }.takeIf { it > 0 } ?: src.versionCode
                                        // Identity heal (#7): an older
                                        // record for this SAME source
                                        // under a drifted index id is
                                        // replaced, not joined by a
                                        // twin — one source, one row.
                                        val myKey =
                                            catalogueIdentityKey(src)
                                        installed.filter {
                                            it.id != src.id &&
                                                identityKeysMatch(
                                                    installedIdentityKey(it),
                                                    myKey
                                                )
                                        }.forEach { db.source().delete(it.id) }
                                        // Focus stays in the list
                                        // (TV): this row leaves
                                        // Available the moment the
                                        // record lands, so the
                                        // neighbour row's gate is
                                        // claimed below instead of
                                        // focus falling to the rail.
                                        val neighbourGate = if (isTv) {
                                            val idx = visibleRepoSources
                                                .indexOfFirst {
                                                    identityKeysMatch(
                                                        catalogueIdentityKey(it),
                                                        myKey
                                                    ) &&
                                                        it.repoUrl ==
                                                            src.repoUrl
                                                }
                                            val neighbour =
                                                visibleRepoSources
                                                    .getOrNull(idx + 1)
                                                    ?: visibleRepoSources
                                                        .getOrNull(idx - 1)
                                            neighbour?.let { n ->
                                                rowGate(
                                                    "avail-" +
                                                        sourceIdentityKey(
                                                            n.pkg, n.name
                                                        ) + "|" + n.repoUrl +
                                                        "|" + n.language
                                                            .lowercase()
                                                )
                                            }
                                        } else {
                                            null
                                        }
                                        db.source().upsert(
                                            InstalledSource(
                                                id = installedRowId(
                                                    src.id, src.pkg,
                                                    myKey, installed
                                                ),
                                                name = src.name,
                                                language = src.language,
                                                version = src.version,
                                                repoUrl = src.repoUrl,
                                                enabled = true,
                                                pkg = src.pkg,
                                                apkUrl = src.apkUrl,
                                                versionCode = apkCode,
                                                origin = com.xanyme.app.data
                                                    .SourceOrigin.derive(
                                                        src.repoUrl, src.pkg
                                                    )
                                            )
                                        )
                                        // Installed NOW: clear the
                                        // busy state before any
                                        // checking starts.
                                        installingIds =
                                            installingIds - installKey
                                        installErrors =
                                            installErrors - installKey
                                        if (isTv) {
                                            scope.launch {
                                                kotlinx.coroutines
                                                    .delay(150L)
                                                neighbourGate
                                                    ?.claim(1_000L)
                                                    ?: refreshGate
                                                        .claim(1_000L)
                                            }
                                        }
                                        // Background check,
                                        // app-scoped (patch6): no
                                        // Testing pre-set — the
                                        // row keeps its last
                                        // verdict until the paced
                                        // probe actually starts,
                                        // then Testing… -> verdict.
                                        // A failure shows on that
                                        // row, never as a stale
                                        // install error here.
                                        // Off-repo install
                                        // stays vanished:
                                        // apply switches
                                        // incl. the new row
                                        // before any probe.
                                        LoadedExtensions
                                            .applyEnabledStates(
                                                installed +
                                                    InstalledSource(
                                                        id = src.id,
                                                        name = src.name,
                                                        language =
                                                            src.language,
                                                        version =
                                                            src.version,
                                                        repoUrl =
                                                            src.repoUrl,
                                                        enabled = true,
                                                        pkg = src.pkg
                                                    ),
                                                context
                                            )
                                        SourceHealth.launchSelfTests(
                                            loaded, db, manual = false
                                        )
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (t: Throwable) {
                                    if (t is OutOfMemoryError) throw t
                                    com.xanyme.app.data.Diagnostics.record(
                                        db, src.name, src.id, "Install", t
                                    )
                                    installErrors = installErrors + (installKey to t.userReason())
                                } finally {
                                    installingIds = installingIds - installKey
                                }
                            }
                        }
                        val rowInstalling =
                            installKey in installingIds
                        val rowError = installErrors[installKey]
                        val isOur = false
                        val cardText: @Composable (Modifier) -> Unit = { blockModifier ->
                            Row(
                                modifier = blockModifier,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(
                                            if (isTv) 32.dp else ad.dp(40f)
                                        )
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            MaterialTheme.colorScheme
                                                .onBackground
                                                .copy(alpha = 0.10f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        src.name.take(1).uppercase(),
                                        color = MaterialTheme.colorScheme
                                            .onBackground,
                                        fontSize = if (isTv) 15.sp else ad.sp(17f),
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f)
                                        .padding(start = 10.dp)
                                ) {
                                    Row(
                                        verticalAlignment =
                                            Alignment.CenterVertically
                                    ) {
                                        // Full name, never cut:
                                        // wraps to 2 lines.
                                        Text(
                                            src.name,
                                            color = MaterialTheme
                                                .colorScheme.onBackground,
                                            fontSize = if (isTv) 13.5.sp else ad.sp(16f),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            modifier = Modifier
                                                .weight(1f, fill = false)
                                        )
                                        if (isStartHere(src)) {
                                            Box(
                                                modifier = Modifier
                                                    .padding(start = 8.dp)
                                                    .clip(
                                                        RoundedCornerShape(14.dp)
                                                    )
                                                    .background(
                                                        MaterialTheme
                                                            .colorScheme
                                                            .onBackground
                                                    )
                                                    .padding(
                                                        horizontal = 7.dp,
                                                        vertical = 2.dp
                                                    )
                                            ) {
                                                Text(
                                                    "Start here",
                                                    fontSize = 10.5.sp,
                                                    color = MaterialTheme
                                                        .colorScheme
                                                        .background,
                                                    fontWeight =
                                                        FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                    // One reserved meta line: the
                                    // row height never jumps when
                                    // state words change.
                                    Text(
                                        "${src.language.uppercase()}  •  v${src.version}  •  ${repoDisplayName(src.repoUrl)}" +
                                            if (src.note.isNotBlank()) {
                                                "  •  ${src.note}"
                                            } else {
                                                ""
                                            },
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                        fontSize = if (isTv) 11.5.sp else ad.sp(12.5f),
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text
                                            .style.TextOverflow.Ellipsis
                                    )
                                    rowError?.let { err ->
                                        Text(
                                            err + "  Tap to " +
                                                "read why.",
                                            color = MaterialTheme
                                                .colorScheme.error,
                                            fontSize = 12.sp,
                                            maxLines = 3,
                                            overflow = androidx.compose.ui
                                                .text.style.TextOverflow
                                                .Ellipsis,
                                            modifier = Modifier
                                                .clickable {
                                                    installErrorDetail =
                                                        src.name to err
                                                }
                                        )
                                    }
                                }
                            }
                        }
                        // A Seanime provider the app cannot
                        // run yet failed deterministically:
                        // retrying the same payload repeats
                        // the same refusal, so the phone
                        // row says Not supported instead of
                        // offering a meaningless Retry.
                        // Transient failures keep Retry;
                        // the TV row is unchanged.
                        val rowUnsupported =
                            rowError?.contains(
                                com.xanyme.app.data
                                    .SEANIME_CANNOT_RUN_YET
                            ) == true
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
                                    if (rowUnsupported &&
                                        rowError != null
                                    ) {
                                        // Full plain reason
                                        // on tap (row 325).
                                        installErrorDetail =
                                            src.name to rowError
                                    } else if (!rowInstalling &&
                                        src.apkUrl.isNotBlank()
                                    ) {
                                        doInstall()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme
                                        .colorScheme.primary.copy(
                                            alpha = if (rowInstalling ||
                                                rowUnsupported ||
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
                                shape = RoundedCornerShape(12.dp),
                                contentPadding =
                                    androidx.compose.foundation.layout
                                        .PaddingValues(
                                            horizontal = if (isTv) 11.dp else 14.dp,
                                            vertical = 0.dp
                                        ),
                                modifier = Modifier
                                    .height(
                                        if (isTv) 30.dp else ad.dp(44f)
                                    )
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
                                    .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1f)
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
                                        fontSize = if (isTv) 12.5.sp else ad.sp(14.5f),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(start = 6.dp)
                                    )
                                } else {
                                    Text(
                                        when {
                                            src.apkUrl.isBlank() -> "Unavailable"
                                            rowUnsupported -> "Not supported"
                                            rowError != null -> "Retry"
                                            else -> "Install"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = if (isTv) 12.5.sp else ad.sp(14.5f),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        // One clean row both faces:
                        // opaque fill, NO animateItem — placement
                        // animation over scrolling text was the
                        // Manage ghosting (owner proof).
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .heightIn(
                                    min = if (isTv) 48.dp else ad.dp(64f)
                                )
                                .tvRowFocus(isTv, RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .background(manageCardColor(isOur))
                                .padding(
                                    horizontal = if (isTv) 12.dp else ad.dp(14f),
                                    vertical = if (isTv) 6.dp else ad.dp(10f)
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            cardText(Modifier.weight(1f))
                            installButton()
                        }
                    }
            }
        }
        } // showBrowse
        // Repo info footer (TV; phone status + Refresh
        // live in the scrolling header above)
        if (isTv) {
        item(key = "repo-footer") {
            Column(modifier = Modifier.padding(top = 10.dp, bottom = if (isTv) 24.dp else 8.dp)) {
                Text(lastChecked, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                TextButton(shape = RoundedCornerShape(12.dp), 
                    onClick = { refresh() },
                    modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1f)
                ) { Text("Check for source updates", color = MaterialTheme.colorScheme.onBackground) }
            }
        }
        }
    }
    } // page Column (TV fixed header / phone one scroll)
    } // PhonePullToRefresh

    // Add source from files sheets (1.22.43).
    if (importPhase == ImportPhase.Browser) {
        ImportBrowserDialog(
            isTv = isTv,
            candidates = tvCandidates,
            loading = tvCandidatesLoading,
            focusEpoch = browserFocusEpoch,
            needsStorageAccess = needsStorageAccess,
            storageFocusEpoch = storageFocusEpoch,
            onAllowStorageAccess = { launchAllFilesSettings() },
            onPick = { candidate ->
                startPrepare {
                    com.xanyme.app.data.SourcePackImport
                        .prepareFromCandidate(context, candidate, db)
                }
            },
            onSystemPicker = { launchSafPicker() },
            onRefresh = { loadTvCandidates() },
            onClose = { closeImport() }
        )
    } else if (importPhase != null) {
        ImportFlowDialog(
            isTv = isTv,
            phase = importPhase ?: ImportPhase.Reading,
            preview = importPreview,
            selected = importSelected,
            progressText = importProgress,
            results = importResults,
            errorText = importError,
            onToggle = { pkg ->
                val damaged = importPreview?.items
                    ?.firstOrNull { it.pkg == pkg }
                    ?.damagedReason?.isNotBlank() == true
                if (!damaged) {
                    importSelected = if (pkg in importSelected) {
                        importSelected - pkg
                    } else {
                        importSelected + pkg
                    }
                }
            },
            onInstall = { doImportInstall() },
            onCancelBusy = { cancelBusyImport() },
            onClose = { closeImport() }
        )
    }
    if (showRemovePack) {
        AlertDialog(
            onDismissRequest = { if (!removingPack) showRemovePack = false },
            containerColor = SurfaceDark,
            title = {
                Text(
                    "Remove our sources pack?",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = if (isTv) 22.sp else 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "The $packInstalledCount source" +
                            (if (packInstalledCount == 1) "" else "s") +
                            " installed from the pack are removed from the app. " +
                            "Your library and history stay. Pick the pack file again any time to bring them back.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp
                    )
                    Button(
                        onClick = {
                            if (!removingPack) {
                                showRemovePack = false
                                if (isTv) {
                                    scope.launch {
                                        kotlinx.coroutines
                                            .delay(300L)
                                        removePackGate
                                            .claim(1_500L)
                                    }
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = (if (isTv) Modifier.tvInitialFocus() else Modifier)
                            .fillMaxWidth().height(50.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.03f, ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Text(
                            if (removingPack) {
                                "Removing…"
                            } else {
                                "Cancel"
                            },
                            fontSize = 16.sp
                        )
                    }
                    Button(
                        onClick = {
                            if (!removingPack) doRemovePack()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth().height(50.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.03f, ringColor = Color.White)
                    ) {
                        Text(
                            if (removingPack) "Removing…" else "Remove pack",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }
    installErrorDetail?.let { (srcName, reason) ->
        AlertDialog(
            onDismissRequest = {
                installErrorDetail = null
            },
            containerColor = SurfaceDark,
            title = {
                Text(
                    srcName,
                    color = MaterialTheme.colorScheme
                        .onBackground,
                    fontSize = if (isTv) 20.sp else 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    reason,
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(
                            rememberScrollState()
                        )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        installErrorDetail = null
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .tvInitialFocusIf(isTv)
                        .tvFocus(
                            isTv, RoundedCornerShape(12.dp),
                            focusedScale = 1f
                        )
                ) {
                    Text(
                        "Close",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }
    // Open new site / Unlock (1.22.53 Patch 2): the
    // settings AlertDialog is its own window ABOVE the
    // root Unlock overlay, so it covered the site the
    // viewer had just opened (owner had to Close it
    // first). While an unlock panel is up the dialog
    // simply is not composed; the Settings state
    // stays, so Done/Back from the site returns to
    // these same settings, same place.
    val unlockPending by com.xanyme.app.data
        .SourceWebUnlock.pending.collectAsState()
    (sourceDialog as? SourceDialogState.Settings)
        ?.takeIf { unlockPending == null }
        ?.let { settings ->
        val srcName = settings.name
        val srcId = settings.sourceId
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {
                sourceDialog = SourceDialogState.None
            },
            title = { Text("$srcName settings") },
            text = {
                NoDialogWindowAnimation()
                // Generic per-source settings (1.22.37):
                // the source's own preference screen
                // (preferred audio/server/quality…),
                // rendered for every configurable source.
                SourceSettingsPanel(
                    srcId, isTv,
                    // Row 350 reviewer: join by this
                    // source's own package + name, never
                    // the first same-named twin.
                    isOurs = installed.firstOrNull {
                        it.name.equals(srcName, true) &&
                            it.pkg == LoadedExtensions
                                .pkgOf(srcId)
                    }?.let {
                        isOurSource(it.repoUrl, it.pkg, it.origin)
                    } ?: false
                )
            },
            confirmButton = {
                TextButton(
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.tvFocus(
                        isTv, RoundedCornerShape(12.dp),
                        focusedScale = 1f
                    ),
                    onClick = {
                    context.getSharedPreferences(
                        "source_$srcId",
                        android.content.Context.MODE_PRIVATE
                    ).edit().clear().apply()
                    // Reset also clears the mirror, stale
                    // cookies and rate-limit breakers
                    // (Patch 2) — nothing of the old
                    // domain survives a reset.
                    val mirrorHost = com.xanyme.app.data
                        .SourceDomain.hostOf(
                            com.xanyme.app.data.SourceDomain
                                .mirrorFor(context, srcId)
                        )
                    com.xanyme.app.data.SourceDomain
                        .clearProfile(context, srcId)
                    mirrorHost?.let { host ->
                        runCatching {
                            eu.kanade.tachiyomi.network
                                .NetworkHelper.get().cookieJar
                                .clearForHost(host)
                        }
                    }
                    com.xanyme.app.data.SourceRateGate
                        .clearBreakers(srcId)
                    com.xanyme.app.data.SourceHealth
                        .remove(srcId)
                    // Patch 3: reset the ACTIVE copy
                    // only, parked snapshot included —
                    // or switching away and back would
                    // resurrect the reset settings.
                    // The twin's settings are untouched.
                    LoadedExtensions
                        .activeIdentityForId(srcId)
                        ?.let { identity ->
                            com.xanyme.app.data.TwinSwitch
                                .forgetSettings(
                                    context, identity
                                )
                            com.xanyme.app.data
                                .SourceRateGate
                                .forgetGateIdentity(identity)
                        }
                    sourceDialog =
                        SourceDialogState.None
                    }
                ) { Text("Reset source settings") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        sourceDialog =
                            SourceDialogState.None
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .tvInitialFocusIf(isTv)
                        .tvFocus(
                            isTv, RoundedCornerShape(12.dp),
                            focusedScale = 1f
                        )
                ) {
                    Text("Close")
                }
            }
        )
    }
    // Patch 3 twin offer: a copy was just installed
    // beside the copy in use. Both stay installed;
    // the viewer picks which one the app uses, in
    // plain provenance words. Focus starts on
    // keeping the current copy (no stray switch).
    twinOffer?.let { (activeIdentity, newIdentity) ->
        fun labelFor(identity: String): String {
            val row = installed.firstOrNull {
                identityKeysMatch(
                    installedIdentityKey(it), identity
                )
            }
            return if (row != null) {
                row.name + " — " +
                    com.xanyme.app.data
                        .sourceProvenanceLabel(
                            row.repoUrl, row.origin,
                            row.pkg
                        )
            } else {
                LoadedExtensions.allRegistered()
                    .firstOrNull {
                        identityKeysMatch(
                            it.identity, identity
                        )
                    }?.source?.name ?: "This source"
            }
        }
        val activeLabel = labelFor(activeIdentity)
        val newLabel = labelFor(newIdentity)
        AlertDialog(
            onDismissRequest = { twinOffer = null },
            containerColor = SurfaceDark,
            title = {
                Text(
                    "Two copies installed",
                    color = MaterialTheme.colorScheme
                        .onBackground,
                    fontSize = if (isTv) 22.sp else 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(
                    verticalArrangement =
                        Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Both copies stay installed. " +
                            "The app uses one copy at " +
                            "a time — pick which one. " +
                            "You can switch any time " +
                            "in Manage sources.",
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant,
                        fontSize = 15.sp
                    )
                    Button(
                        onClick = { twinOffer = null },
                        shape = RoundedCornerShape(12.dp),
                        modifier = (if (isTv) {
                            Modifier.tvInitialFocus()
                        } else {
                            Modifier
                        }).fillMaxWidth().height(50.dp)
                            .tvFocus(
                                isTv,
                                RoundedCornerShape(12.dp),
                                focusedScale = 1.03f,
                                ringColor = MaterialTheme
                                    .colorScheme.onPrimary
                            )
                    ) {
                        Text(
                            "Keep using $activeLabel",
                            fontSize = 16.sp,
                            maxLines = 2
                        )
                    }
                    Button(
                        onClick = {
                            twinOffer = null
                            scope.launch {
                                com.xanyme.app.data
                                    .TwinSwitch.switchTo(
                                        context, newIdentity
                                    )
                                LoadedExtensions
                                    .applyEnabledStates(
                                        db.source().all()
                                            .first(),
                                        context
                                    )
                                LoadedExtensions
                                    .allRegistered()
                                    .firstOrNull {
                                        identityKeysMatch(
                                            it.identity,
                                            newIdentity
                                        )
                                    }?.source?.let { src ->
                                        SourceHealth
                                            .launchSelfTests(
                                                listOf(src), db,
                                                manual = false
                                            )
                                    }
                            }
                        },
                        colors = ButtonDefaults
                            .buttonColors(
                                containerColor = MaterialTheme
                                    .colorScheme.primary,
                                contentColor = MaterialTheme
                                    .colorScheme.onPrimary
                            ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth().height(50.dp)
                            .tvFocus(
                                isTv,
                                RoundedCornerShape(12.dp),
                                focusedScale = 1.03f,
                                ringColor = MaterialTheme
                                    .colorScheme.onPrimary
                            )
                    ) {
                        Text(
                            "Use $newLabel",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = (if (isTv) Modifier.tvInitialFocus() else Modifier)
                            .fillMaxWidth().height(50.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.03f, ringColor = MaterialTheme.colorScheme.onPrimary)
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth().height(50.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.03f, ringColor = Color.White)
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
    // Identity by package, never by name alone
    // (reviewer P1 twin strand): a same-name twin under
    // another package (repo en.* beside our all.*) must
    // never be unregistered or have its id-keyed state
    // deleted when this copy is removed. Name matching
    // is only the fallback for a row-less/unknown
    // package, and only for sources whose owner is
    // unknown.
    val loadedOfPkg = if (pkg.isNotBlank()) {
        LoadedExtensions.sourcesOfPkg(pkg)
    } else {
        rows.flatMap { row ->
            LoadedExtensions.allRegistered().filter {
                it.source.name.equals(
                    row.name, ignoreCase = true
                ) && it.pkg.isNullOrBlank()
            }.map { it.source }
        }.distinctBy { it.id }
    }
    // Patch 3: capture this copy's registry entries
    // BEFORE removal — identity + active flag decide
    // what state dies with it and what the promoted
    // twin gets back. A same-id twin of another
    // package is never in this list.
    val removedEntries = loadedOfPkg.mapNotNull {
        LoadedExtensions.entryOf(it)
    }
    val removedIds = loadedOfPkg.map { it.id }.toSet()
    if (pkg.isNotBlank()) {
        withContext(Dispatchers.IO) {
            if (com.xanyme.app.data.isSeanimePkg(pkg)) {
                com.xanyme.app.data.SeanimeStore
                    .uninstall(context, pkg)
            } else {
                ExtensionLoader.uninstall(context, pkg)
            }
        }
        LoadedExtensions.clearLoadError(pkg)
    }
    // Forget this copy's identity state while the
    // registry still knows it was active/ambiguous,
    // so legacy id-keyed records cannot pass to the
    // twin that stays.
    for (entry in removedEntries) {
        com.xanyme.app.data.TwinSwitch.forgetIdentity(
            context, entry.identity, entry.source.id
        )
    }
    // Rows with no loaded entry (load failed): forget
    // by row identity too.
    for (row in rows) {
        val rowIdentity = installedIdentityKey(row)
        if (removedEntries.none {
                identityKeysMatch(it.identity, rowIdentity)
            }
        ) {
            row.id.toLongOrNull()?.let { id ->
                com.xanyme.app.data.TwinSwitch
                    .forgetIdentity(context, rowIdentity, id)
            }
        }
    }
    LoadedExtensions.unregister(loadedOfPkg)
    // Promoted twin gets its own settings/breaker.
    com.xanyme.app.data.TwinSwitch.afterRemoval(
        context, removedEntries
    )
    for (id in removedIds) {
        val noCopyLeft = LoadedExtensions
            .activeIdentityForId(id) == null
        val removedWasActive = removedEntries.any {
            it.source.id == id && it.active
        }
        // The stored verdict was the ACTIVE copy's:
        // it dies with that copy even when a twin is
        // promoted, or the twin would inherit it on
        // next load. Pick/pairings name the source
        // itself (same id, same name), so they stay
        // with the promoted twin.
        if (noCopyLeft || removedWasActive) {
            db.sourceTests().delete(id)
        }
        if (noCopyLeft) {
            db.source().deletePick(id.toString())
            db.sourceShow().deleteAllForSource(id)
        }
    }
    for (row in rows) {
        db.source().delete(row.id)
        val rowSourceId = row.id.toLongOrNull()
        if (rowSourceId == null ||
            LoadedExtensions.activeIdentityForId(
                rowSourceId
            ) == null
        ) {
            db.source().deletePick(row.id)
        }
    }
    LoadedExtensions.applyEnabledStates(
        db.source().all().first(), context
    )
    // Stale pack record (reviewer P1): an individual
    // uninstall leaves the record claiming a package
    // the pack no longer owns — reconcile it away.
    runCatching {
        com.xanyme.app.data.SourcePackImport
            .reconcilePackRecord(db)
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
    // Pack sources show like any other source.
    isOurSource: Boolean = false,
    // Patch 1 phone Manage: one neat row like the
    // browse rows; tapping it opens an actions sheet
    // (Test again / Unlock site / enable switch /
    // Uninstall) instead of buttons cluttering the
    // row. Default off — TV and any other caller keep
    // the row exactly as before.
    compactTapActions: Boolean = false,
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
    onUninstall: () -> Unit,
    onSourceSettings: (() -> Unit)? = null,
    // Patch 3 twins: false = installed beside the
    // copy in use. Test/Open/settings stay with the
    // active copy; this row offers the switch.
    isActiveCopy: Boolean = true,
    onUseThisCopy: (() -> Unit)? = null,
    // One dialog state machine (Patch 4): the
    // screen owns Actions XOR Settings; this row
    // only reports open/close intent.
    actionsOpen: Boolean = false,
    onActionsOpenChange: (Boolean) -> Unit = {}
) {
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val rowContext =
        androidx.compose.ui.platform.LocalContext.current
    // Patch 5 sweep: guarded buttons (busy / not loaded
    // / not the copy in use) were dimmed and their tap
    // did nothing with no word why. The reason is said
    // at the tap point now, both faces.
    fun guardedNote(message: String) {
        android.widget.Toast.makeText(
            rowContext, message,
            android.widget.Toast.LENGTH_SHORT
        ).show()
    }
    val testing = health is SourceStatus.Testing
    val showActions = actionsOpen
    val setShowActions: (Boolean) -> Unit =
        onActionsOpenChange
    // Clean row (owner, 1.22.27: previous style).
    // Health dot + verdict merge INTO the meta line — one
    // reserved line, always present, so the row height
    // never jumps as Testing… lands on a verdict. Opaque
    // fill (ghosting fix); our sources violet-tinted.
    val healthText: String
    val healthColor: Color
    when (health) {
        is SourceStatus.Working -> {
            // Proven use beats a stored failed summary.
            healthText = "Working"
            healthColor = MaterialTheme.colorScheme.onBackground
        }
        is SourceStatus.Testing -> {
            healthText = "Testing…"
            healthColor = MaterialTheme.colorScheme.primary
        }
        is SourceStatus.Failed -> {
            healthText = if (compactTapActions) {
                "Couldn't check"
            } else {
                "Couldn't check — tap to try it"
            }
            healthColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
        SourceStatus.Unknown -> {
            healthText = when {
                !loaded -> "Not loaded — reopen the app"
                !isActiveCopy ->
                    healthSummary
                        ?: "Installed — not checked as " +
                        "the copy in use"
                healthSummary != null -> healthSummary
                else -> "Not checked yet"
            }
            healthColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
    }
    val textBlock: @Composable (Modifier) -> Unit = { blockModifier ->
        Column(
            modifier = blockModifier
                .then(
                    if (!compactTapActions &&
                        (isTv || onOpen != null)
                    ) {
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (claimGate != null) {
                                    Modifier.focusGate(claimGate)
                                } else {
                                    Modifier
                                }
                            )
                            .clickable {
                                // TV (row 323): selecting
                                // an installed source opens
                                // its options (Open / Test
                                // again / Unlock site /
                                // Source settings / Enabled
                                // / Uninstall); Open inside
                                // goes to the source page.
                                // The inline action buttons
                                // beside the row stay as
                                // before. Phone opens the
                                // source directly.
                                if (isTv) {
                                    setShowActions(true)
                                } else {
                                    onOpen?.invoke()
                                }
                            }
                            .padding(end = 4.dp)
                    } else {
                        Modifier
                    }
                )
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(
                            if (isTv) 32.dp else ad.dp(40f)
                        )
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            MaterialTheme.colorScheme.onBackground
                                .copy(alpha = 0.10f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        name.take(1).uppercase(),
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = if (isTv) 15.sp else ad.sp(17f),
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Column(
                    modifier = Modifier.weight(1f)
                        .padding(start = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Full name, never cut: wraps to
                        // a second line (owner, 1.22.27).
                        Text(
                            name,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = if (isTv) 13.5.sp else ad.sp(16f),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    // Meta + health. Phone keeps the reserved
                    // one line; TV stacks them (reviewer P2):
                    // squeezed beside Update/Test/Unlock/
                    // Switch/Uninstall, the health REASON
                    // ellipsised to unreadable on the box.
                    // On TV the reason gets its own line,
                    // wrapping to 2, meta under it.
                    if (isTv) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (testing || updating) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(11.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.size(5.dp))
                            }
                            Text(
                                if (updating) {
                                    "Updating…"
                                } else {
                                    "● $healthText"
                                },
                                color = healthColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = androidx.compose.ui.text
                                    .style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            "$metaLine" +
                                if (enabled) "" else "  •  Disabled",
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text
                                .style.TextOverflow.Ellipsis
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (testing || updating) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(11.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.size(5.dp))
                            }
                            Text(
                                if (updating) {
                                    "Updating…"
                                } else {
                                    "● $healthText"
                                },
                                color = healthColor,
                                fontSize = ad.sp(12.5f),
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text
                                    .style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Text(
                                "  •  $metaLine" +
                                    if (enabled) "" else "  •  Disabled",
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                                fontSize = ad.sp(12.5f),
                                maxLines = 1,
                                overflow = androidx.compose.ui.text
                                    .style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                    }
                }
            }
            if (updateLine != null && !updating &&
                !compactTapActions
            ) {
                Text(
                    updateLine,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = if (isTv) 12.sp else ad.sp(12.5f),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text
                        .style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        start = if (isTv) 42.dp else ad.dp(50f),
                        top = 2.dp
                    )
                )
            }
            updateError?.let { err ->
                Text(
                    err,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = if (isTv) 12.sp else ad.sp(12.5f),
                    maxLines = 2,
                    overflow = androidx.compose.ui.text
                        .style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        start = if (isTv) 42.dp else ad.dp(50f),
                        top = 2.dp
                    )
                )
            }
        }
    }
    // Compact actions (34dp). Never disabled on TV: a
    // disabled stop drops D-pad focus mid-check/update —
    // busy/unavailable is dimmed + guarded in onClick,
    // still focusable (the Refresh/Install rule).
    val smallPadding = androidx.compose.foundation.layout
        .PaddingValues(
            horizontal = if (isTv) 8.dp else ad.dp(11f),
            vertical = 0.dp
        )
    val actions: @Composable () -> Unit = {
        if (updateLine != null) {
            Button(
                onClick = {
                    if (!anyBusy) onUpdate()
                    else guardedNote(
                        "Wait — another update is " +
                            "already running."
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                        .copy(alpha = if (anyBusy) 0.45f else 1f),
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = smallPadding,
                modifier = Modifier
                    .padding(end = 6.dp)
                    .height(if (isTv) 40.dp else ad.dp(38f))
                    .tvFocus(
                        isTv, RoundedCornerShape(12.dp),
                        focusedScale = 1f,
                        ringColor = MaterialTheme.colorScheme.onPrimary
                    )
            ) {
                Text(
                    if (updating) "Updating…" else "Update",
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isTv) 12.sp else ad.sp(13f),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        if (onUseThisCopy != null) {
            Button(
                onClick = onUseThisCopy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme
                        .colorScheme.primary,
                    contentColor = MaterialTheme
                        .colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = smallPadding,
                modifier = Modifier
                    .padding(end = 6.dp)
                    .height(if (isTv) 40.dp else ad.dp(38f))
                    .tvFocus(
                        isTv, RoundedCornerShape(12.dp),
                        focusedScale = 1f,
                        ringColor = MaterialTheme
                            .colorScheme.onPrimary
                    )
            ) {
                Text(
                    "Use this copy",
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isTv) 12.sp else ad.sp(13f),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        OutlinedButton(
            onClick = {
                when {
                    loaded && isActiveCopy && !testing ->
                        onTest()
                    testing -> guardedNote(
                        "Already checking this source…"
                    )
                    !isActiveCopy -> guardedNote(
                        "Use this copy first, then " +
                            "Test again."
                    )
                    else -> guardedNote(
                        "This source isn't loaded — " +
                            "reopen the app, then test."
                    )
                }
            },
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = if (loaded && isActiveCopy &&
                    !testing
                ) {
                    MaterialTheme.colorScheme.onBackground
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            ),
            shape = RoundedCornerShape(12.dp),
            contentPadding = smallPadding,
            modifier = Modifier
                .padding(end = 6.dp)
                .height(if (isTv) 40.dp else ad.dp(38f))
                .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1f)
        ) {
            Text(
                if (testing) "Testing…" else "Test again",
                fontSize = if (isTv) 12.sp else ad.sp(13f),
                maxLines = 1,
                softWrap = false
            )
        }
        // Unlock site stays a visible row door (protected):
        // a blocked source is exactly when the viewer comes
        // looking here.
        if (onUnlock != null) {
            OutlinedButton(
                onClick = {
                    if (loaded) onUnlock()
                    else guardedNote(
                        "This source isn't loaded — " +
                            "reopen the app, then unlock."
                    )
                },
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = if (loaded) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = smallPadding,
                modifier = Modifier
                    .padding(end = 6.dp)
                    .height(if (isTv) 40.dp else ad.dp(38f))
                    .tvFocus(
                        isTv, RoundedCornerShape(12.dp),
                        focusedScale = 1f
                    )
            ) {
                Text(
                    "Unlock site",
                    fontSize = if (isTv) 12.sp else ad.sp(13f),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        if (onSourceSettings != null) {
            OutlinedButton(
                onClick = onSourceSettings,
                shape = RoundedCornerShape(12.dp),
                contentPadding = smallPadding,
                modifier = Modifier
                    .padding(end = 6.dp)
                    .height(if (isTv) 40.dp else ad.dp(38f))
                    .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1f)
            ) {
                Text("Source settings", fontSize = if (isTv) 12.sp else ad.sp(13f), maxLines = 1, softWrap = false)
            }
        }
        Switch(
            checked = enabled,
            onCheckedChange = onToggleEnabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                checkedBorderColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor =
                    MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor =
                    MaterialTheme.colorScheme.surfaceVariant,
                uncheckedBorderColor = MaterialTheme.colorScheme.outline
            ),
            modifier = Modifier.tvFocus(
                isTv, RoundedCornerShape(12.dp), focusedScale = 1f
            )
        )
        OutlinedButton(
            onClick = {
                if (uninstallEnabled) onUninstall()
                else guardedNote(
                    "Wait — this source is updating."
                )
            },
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = if (uninstallEnabled) {
                    MaterialTheme.colorScheme.onBackground
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            ),
            shape = RoundedCornerShape(12.dp),
            contentPadding = smallPadding,
            modifier = Modifier
                .padding(start = 6.dp)
                .height(if (isTv) 40.dp else ad.dp(38f))
                .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1f)
        ) {
            Text(
                "Uninstall",
                fontSize = if (isTv) 12.sp else ad.sp(13f),
                maxLines = 1,
                softWrap = false
            )
        }
    }
    if (isTv) {
        // TV row: text left, actions right,
        // name column is the primary stop, Right walks the
        // actions, Left from the name exits (host rule).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .heightIn(min = 64.dp)
                .tvRowFocus(isTv, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(manageCardColor(isOurSource))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            textBlock(Modifier.weight(1f))
            actions()
        }
    } else if (compactTapActions) {
        // Patch 1 phone Manage row: same neat row as a
        // browse row (avatar, name, one meta/health
        // line, chevron; an Update pill when one waits).
        // Tap opens the actions sheet below — no
        // buttons cluttering the row.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .heightIn(min = ad.dp(64f))
                .clip(RoundedCornerShape(14.dp))
                .background(manageCardColor(isOurSource))
                .clickable { setShowActions(true) }
                .padding(
                    horizontal = ad.dp(14f),
                    vertical = ad.dp(10f)
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            textBlock(Modifier.weight(1f))
            if (updateLine != null && !updating) {
                Box(
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            MaterialTheme.colorScheme.primary
                        )
                        .padding(
                            horizontal = 12.dp, vertical = 8.dp
                        )
                ) {
                    Text(
                        "Update",
                        color = MaterialTheme.colorScheme
                            .onPrimary,
                        fontSize = ad.sp(13.5f),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1, softWrap = false
                    )
                }
            } else {
                Text(
                    "›",
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant,
                    fontSize = ad.sp(22f),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    } else {
        // Phone: text line, actions under
        // it — about half the old card, nothing buried.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(manageCardColor(isOurSource))
                .padding(
                    horizontal = ad.dp(14f), vertical = ad.dp(12f)
                )
        ) {
            textBlock(Modifier.fillMaxWidth())
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = ad.dp(42f), top = ad.dp(6f)),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                actions()
            }
        }
    }
    if ((compactTapActions || isTv) && showActions) {
        // Actions sheet: every row action in one clean
        // place, big one-line rows. Nothing is lost
        // from the old button row — Open / Update /
        // Source settings ride along when they exist.
        // First options row claims D-pad focus on TV
        // so the dialog opens ready to move; Back
        // dismisses and focus returns to the row that
        // opened it (row 323).
        var firstActionRow = true
        val actionRow: @Composable (
            String, Color, Boolean, () -> Unit
        ) -> Unit = { label, color, active, onTap ->
            val claimFocus = isTv && firstActionRow
            firstActionRow = false
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvInitialFocusIf(claimFocus)
                    .heightIn(
                        min = if (isTv) 52.dp else ad.dp(52f)
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceVariantDark)
                    .tvFocus(
                        isTv, RoundedCornerShape(12.dp),
                        focusedScale = 1f
                    )
                    .clickable { if (active) onTap() }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    label,
                    color = if (active) {
                        color
                    } else {
                        MaterialTheme.colorScheme
                            .onSurfaceVariant
                    },
                    fontSize = ad.sp(15.5f),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
        AlertDialog(
            onDismissRequest = { setShowActions(false) },
            containerColor = SurfaceDark,
            title = {
                Text(
                    name,
                    color = MaterialTheme.colorScheme
                        .onBackground,
                    fontSize = ad.sp(19f),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2
                )
            },
            text = {
                NoDialogWindowAnimation()
                Column(
                    verticalArrangement =
                        Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .heightIn(max = ad.dp(520f))
                        .verticalScroll(
                            rememberScrollState()
                        )
                ) {
                    Text(
                        "● $healthText  •  $metaLine" +
                            (updateLine?.let { "\n$it" }
                                ?: "") +
                            (updateError?.let { "\n$it" }
                                ?: ""),
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant,
                        fontSize = ad.sp(13f)
                    )
                    if (onUseThisCopy != null) {
                        actionRow(
                            "Use this copy",
                            MaterialTheme.colorScheme
                                .primary,
                            true
                        ) {
                            setShowActions(false)
                            onUseThisCopy()
                        }
                    }
                    if (onOpen != null) {
                        actionRow(
                            "Open source",
                            MaterialTheme.colorScheme
                                .onBackground,
                            true
                        ) {
                            setShowActions(false)
                            onOpen()
                        }
                    }
                    if (updateLine != null) {
                        actionRow(
                            when {
                                updating -> "Updating…"
                                anyBusy ->
                                    "Update — wait for the " +
                                        "running update"
                                else -> "Update"
                            },
                            MaterialTheme.colorScheme.primary,
                            !anyBusy
                        ) {
                            setShowActions(false)
                            onUpdate()
                        }
                    }
                    actionRow(
                        when {
                            testing -> "Testing…"
                            !isActiveCopy ->
                                "Test again — use this " +
                                    "copy first"
                            !loaded ->
                                "Test again — reopen " +
                                    "the app first"
                            else -> "Test again"
                        },
                        MaterialTheme.colorScheme
                            .onBackground,
                        loaded && isActiveCopy && !testing
                    ) {
                        setShowActions(false)
                        onTest()
                    }
                    if (onUnlock != null) {
                        actionRow(
                            if (loaded) {
                                "Unlock site"
                            } else {
                                "Unlock site — reopen " +
                                    "the app first"
                            },
                            MaterialTheme.colorScheme
                                .onBackground,
                            loaded
                        ) {
                            setShowActions(false)
                            onUnlock()
                        }
                    }
                    // Always present (row 323): a source
                    // that is not loaded yet (repo off /
                    // load failed) says so plainly
                    // instead of the door vanishing.
                    actionRow(
                        if (onSourceSettings != null) {
                            "Source settings"
                        } else if (!isActiveCopy) {
                            "Source settings — use this " +
                                "copy first"
                        } else {
                            "Source settings — turn its " +
                                "repo on first"
                        },
                        MaterialTheme.colorScheme
                            .onBackground,
                        onSourceSettings != null
                    ) {
                        setShowActions(false)
                        onSourceSettings?.invoke()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(
                                min = if (isTv) {
                                    52.dp
                                } else {
                                    ad.dp(52f)
                                }
                            )
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceVariantDark)
                            .tvFocus(
                                isTv,
                                RoundedCornerShape(12.dp),
                                focusedScale = 1f
                            )
                            .then(
                                // TV: the row is the ONE
                                // focus stop and OK
                                // toggles; a focusable
                                // Switch inside a
                                // clickable row is the
                                // row-322 trap again.
                                if (isTv) {
                                    Modifier.clickable {
                                        onToggleEnabled(
                                            !enabled
                                        )
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .padding(horizontal = 16.dp),
                        verticalAlignment =
                            Alignment.CenterVertically
                    ) {
                        Text(
                            "Enabled",
                            color = MaterialTheme.colorScheme
                                .onBackground,
                            fontSize = ad.sp(15.5f),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = enabled,
                            // TV: display only, the row
                            // toggles (above). Phone: the
                            // switch itself is tapped.
                            onCheckedChange = if (isTv) {
                                null
                            } else {
                                onToggleEnabled
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor =
                                    MaterialTheme.colorScheme
                                        .onPrimary,
                                checkedTrackColor =
                                    MaterialTheme.colorScheme
                                        .primary,
                                checkedBorderColor =
                                    MaterialTheme.colorScheme
                                        .primary,
                                uncheckedThumbColor =
                                    MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                uncheckedTrackColor =
                                    MaterialTheme.colorScheme
                                        .surfaceVariant,
                                uncheckedBorderColor =
                                    MaterialTheme.colorScheme
                                        .outline
                            )
                        )
                    }
                    actionRow(
                        if (uninstallEnabled) {
                            "Uninstall"
                        } else {
                            "Uninstall — wait for " +
                                "the update"
                        },
                        MaterialTheme.colorScheme.error,
                        uninstallEnabled
                    ) {
                        setShowActions(false)
                        onUninstall()
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { setShowActions(false) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.tvFocus(
                        isTv, RoundedCornerShape(12.dp),
                        focusedScale = 1f
                    )
                ) {
                    Text(
                        "Close",
                        fontSize = if (isTv) {
                            15.sp
                        } else {
                            ad.sp(15f)
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }
}
