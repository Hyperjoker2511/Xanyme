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
// Source uninstall and installed row
// Owns: uninstall-everywhere cleanup and the InstalledSourceRow stops
// Must never break: uninstall leaves no stale verdict/pairing, every row button reachable by remote
// Split out of the original big file in the 1.22.55 code-cleaning
// update. Behaviour-preserving move only — same package, same
// names, no logic change. See CODEMAP.md at the repo root.
// ============================================================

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
            } else if (
                com.xanyme.app.data.isLearnedPkg(pkg)
            ) {
                com.xanyme.app.data.LearnedStore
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
        // Learned removal keeps library pairings
        // and picks so re-adding reattaches.
        if (noCopyLeft &&
            !com.xanyme.app.data.isLearnedPkg(pkg)
        ) {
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
            healthText = if (health.proof.startsWith("Working ·")) health.proof else "Working"
            healthColor = MaterialTheme.colorScheme.onBackground
        }
        is SourceStatus.NotProven -> {
            healthText = health.reason
            healthColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
        is SourceStatus.Testing -> {
            healthText = "Checking…"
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
                            "Check again."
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
                if (testing) "Checking…" else "Check again",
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
                            testing -> "Checking…"
                            !isActiveCopy ->
                                "Check again — use " +
                                    "this copy first"
                            !loaded ->
                                "Check again — " +
                                    "reopen the app " +
                                    "first"
                            else -> "Check again"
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
