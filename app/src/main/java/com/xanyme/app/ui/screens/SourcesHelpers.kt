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

// ============================================================
// Sources/Manage helpers
// Owns: language/repo names, twin provenance helpers, Manage pills, pull-to-refresh, dialog state
// Must never break: twin labels, search never hiding a copy, Manage tabs geometry
// Split out of the original big file in the 1.22.55 code-cleaning
// update. Behaviour-preserving move only — same package, same
// names, no logic change. See CODEMAP.md at the repo root.
// ============================================================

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
    "eu.kanade.tachiyomi.animeextension.all.kickassanime",
    "eu.kanade.tachiyomi.animeextension.all.anistream"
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
internal fun Modifier.tvFieldOkKey(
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
internal val START_HERE_NAMES = setOf("123Anime", "1MinDrama")

internal fun isStartHere(src: SourceInfo): Boolean =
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
internal object SourcesCatalogueCache {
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
    // Patch D: Reduced/Off render content only — no
    // pull-indicator animation; the refresh button on
    // the page remains the door in those modes.
    if (isTv || !com.xanyme.app.ui.theme.XMotion.isOn) {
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
internal sealed interface SourceDialogState {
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
internal fun NoDialogWindowAnimation() {
    val window = (androidx.compose.ui.platform
        .LocalView.current.parent as?
        DialogWindowProvider)?.window
    androidx.compose.runtime.SideEffect {
        window?.setWindowAnimations(0)
    }
}
