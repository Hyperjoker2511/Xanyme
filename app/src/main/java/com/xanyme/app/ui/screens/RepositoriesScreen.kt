package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.RepoId
import com.xanyme.app.data.RepoSettings
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.tv.LocalTvSafeFrame
import com.xanyme.app.ui.tv.LocalTvScale
import com.xanyme.app.ui.tv.LocalTvShellFocus
import com.xanyme.app.ui.tv.du
import com.xanyme.app.ui.tv.tvPageColumnPadDp
import com.xanyme.app.ui.theme.SurfaceVariantDark
import kotlinx.coroutines.launch

/**
 * Repositories (Patch 2): a separate, clean page with
 * the three named repo rows — Yuzono, Salman,
 * Seanime — plus any repo the viewer added. Each row: tap opens that repo's source
 * install list (the existing Manage road); the switch
 * turns the whole repo on/off. Off hides every source
 * installed from it everywhere (Sources, search,
 * Details, failover) while keeping the installed data;
 * on brings them back. Seanime is off by default
 * (Patch 3): turning it on connects its marketplace
 * list; tapping its row browses/installs like the
 * other two, and its installed sources hide while
 * it is off.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun RepositoriesScreen(
    isTv: Boolean,
    db: AppDatabase,
    onOpenRepo: (RepoId) -> Unit,
    onBack: (() -> Unit)? = null,
    onOpenCustomRepo: (String) -> Unit = {}
) {
    if (onBack != null) {
        androidx.activity.compose.BackHandler { onBack() }
    }
    val context = LocalContext.current
    val installed by db.source().all()
        .collectAsState(initial = emptyList())
    var enabled by remember {
        mutableStateOf(RepoSettings.enabledRepos(context))
    }
    val scope =
        androidx.compose.runtime.rememberCoroutineScope()
    val shellFocus = LocalTvShellFocus.current
    // Row 331 (DIAG-TV-REPO-SWITCH): explicit Down walk
    // name -> switch -> next name for named AND custom
    // rows. Spatial search alone skipped the switch
    // (next wide name column is nearer below).
    val customRepos by remember {
        mutableStateOf(
            com.xanyme.app.data.CustomRepos.list(context)
        )
    }
    var customTick by remember { mutableStateOf(0) }
    // KuroX use-now (1.22.74): plain Refresh repositories
    // action on this page too — same RepoIndex.fetchAll
    // road Manage/pull-refresh already use, honest status,
    // nothing deleted or auto-seeded by a refresh.
    var refreshing by remember { mutableStateOf(false) }
    var refreshStatus by remember { mutableStateOf<String?>(null) }
    val refreshRequester = remember { FocusRequester() }
    fun refreshRepositories() {
        if (refreshing) return
        scope.launch {
            refreshing = true
            refreshStatus = "Refreshing repositories…"
            val outcome = kotlinx.coroutines.withContext(
                kotlinx.coroutines.Dispatchers.IO
            ) {
                com.xanyme.app.data.RepoIndex.fetchAll(
                    com.xanyme.app.data.CustomRepos.list(context),
                    context
                )
            }
            refreshStatus = when {
                outcome.answeredRepos == 0 ->
                    "Couldn't refresh — check the connection and try again."
                outcome.failedRepoUrls.isEmpty() ->
                    "Checked — ${outcome.rows.size} sources listed. " +
                        "Opening a repository loads its list."
                else ->
                    "Checked ${outcome.answeredRepos} of " +
                        "${outcome.totalRepos} repositories — " +
                        "the rest didn't answer."
            }
            refreshing = false
        }
    }
    val repoRowCount = RepoId.entries.size + customRepos.size
    val nameRequesters = remember(repoRowCount) {
        List(repoRowCount) { FocusRequester() }
    }
    val switchRequesters = remember(repoRowCount) {
        List(repoRowCount) { FocusRequester() }
    }
    androidx.compose.runtime.LaunchedEffect(isTv) {
        if (isTv) {
            // Deterministic start from both doors
            // (Sources -> Repositories and Manage ->
            // Repositories are this same page).
            runCatching { nameRequesters.firstOrNull()?.requestFocus() }
        }
    }
    // Same column + title line as Installed/Manage on
    // TV (1.22.55 patch 1): the old fixed 64dp/36dp
    // jumped the column wider and the title up in one
    // frame against both neighbours — read as zoom.
    // Focus behaviour inside is untouched.
    val tvColumnPad = tvPageColumnPadDp(
        LocalTvScale.current,
        LocalTvSafeFrame.current.insetHDp
    ).dp
    val tvTopPad = du(24f) +
        LocalTvSafeFrame.current.insetVDp.dp + 10.dp
    Column(
        modifier = Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(
                start = if (isTv) tvColumnPad else 20.dp,
                end = if (isTv) tvColumnPad else 20.dp,
                top = if (isTv) tvTopPad else 20.dp,
                bottom = if (isTv) {
                    36.dp
                } else {
                    com.xanyme.app.ui.components
                        .rememberPhoneNavClearance()
                }
            )
    ) {
        Text(
            "Repositories",
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = if (isTv) 28.sp else 26.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            "Tap a repository to see its sources. " +
                "Turn one off and its installed sources " +
                "hide everywhere until you turn it back " +
                "on — nothing is deleted.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 6.dp, bottom = 14.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceVariantDark)
                .then(
                    if (isTv) {
                        Modifier
                            .focusRequester(refreshRequester)
                            .focusProperties {
                                down = nameRequesters.firstOrNull()
                                    ?: FocusRequester.Cancel
                                up = FocusRequester.Cancel
                                left = shellFocus
                                    ?.railGateFor("installed")
                                    ?.requester
                                    ?: FocusRequester.Cancel
                            }
                            .tvFocus(
                                true,
                                RoundedCornerShape(16.dp),
                                focusedScale = 1f
                            )
                    } else {
                        Modifier
                    }
                )
                .clickable {
                    refreshRepositories()
                }
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Refresh repositories",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = if (isTv) 18.sp else 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    refreshStatus
                        ?: "Check every repository list again.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.5.sp,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        for ((repoIndex, repo) in RepoId.entries.withIndex()) {
            val isOn = repo in enabled
            val count = installed.count {
                RepoSettings.repoOf(it) == repo
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceVariantDark)
                    // Row 342 (owner 1.22.52): NO whole-row
                    // ring here — it plus the switch ring
                    // read as an ugly double outline. One
                    // clean outline at a time: the name
                    // column rings when it holds focus,
                    // the switch rings when it does.
                    // TV (row 322): the row container takes
                    // NO click — a focusable Switch inside
                    // a full-width clickable row is
                    // unreachable by D-pad (the 1.2.0
                    // focus-trap family; owner TV test:
                    // repo switch not selectable). The
                    // text column is the browse stop and
                    // the Switch its own stop beside it;
                    // each rings alone (row 342).
                    // Phone keeps whole-row tap.
                    .then(
                        if (isTv) Modifier
                        else Modifier.clickable {
                            onOpenRepo(repo)
                        }
                    )
                    .padding(
                        horizontal = 18.dp,
                        vertical = if (isTv) 18.dp else 16.dp
                    )
            ) {
                Column(
                    modifier = Modifier.weight(1f).then(
                        if (isTv) {
                            Modifier
                                .focusRequester(nameRequesters[repoIndex])
                                .focusProperties {
                                    right = switchRequesters[repoIndex]
                                    down = switchRequesters[repoIndex]
                                    // Edge: Cancel, never a
                                    // self-trap requester.
                                    up = if (repoIndex > 0) {
                                        switchRequesters[repoIndex - 1]
                                    } else {
                                        refreshRequester
                                    }
                                    // Left from the name
                                    // goes to the rail
                                    // explicitly (Sources
                                    // door), not spatial luck.
                                    left = shellFocus
                                        ?.railGateFor("installed")
                                        ?.requester
                                        ?: FocusRequester.Cancel
                                }
                                .tvFocus(
                                    true,
                                    RoundedCornerShape(12.dp),
                                    focusedScale = 1f
                                )
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onOpenRepo(repo)
                                }
                                .padding(
                                    horizontal = 10.dp,
                                    vertical = 8.dp
                                )
                        } else {
                            Modifier
                        }
                    )
                ) {
                    Text(
                        repo.displayName,
                        color = MaterialTheme.colorScheme
                            .onBackground,
                        fontSize = if (isTv) 20.sp else 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        when {
                            !isOn && repo == RepoId.SEANIME &&
                                count == 0 ->
                                repo.note + " Tap to browse."
                            !isOn ->
                                "Off — its $count installed " +
                                    "source(s) are hidden. " +
                                    "Tap to browse its list."
                            count > 0 ->
                                "$count installed · tap to " +
                                    "browse and install"
                            else ->
                                "Tap to browse and install"
                        },
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
                Text(
                    if (isOn) "On" else "Off",
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(end = 10.dp)
                )
                com.xanyme.app.ui.theme.MotionSwitch(
                    checked = isOn,
                    onCheckedChange = { on ->
                        RepoSettings.setEnabled(
                            context, repo, on
                        )
                        enabled = RepoSettings
                            .enabledRepos(context)
                        // Take effect everywhere at once,
                        // no restart. Seanime loads its
                        // installed providers when turned
                        // on (startup skips them while
                        // off) and closes their isolates
                        // when turned off.
                        if (repo == RepoId.SEANIME) {
                            if (on) {
                                scope.launch(
                                    kotlinx.coroutines
                                        .Dispatchers.IO
                                ) {
                                    val rows = installed
                                    val loaded =
                                        com.xanyme.app.data
                                            .SeanimeStore
                                            .loadAllInstalled(
                                                context, rows
                                            )
                                    for (source in loaded) {
                                        LoadedExtensions
                                            .register(
                                                listOf(source),
                                                com.xanyme.app
                                                    .data
                                                    .seanimePkg(
                                                        source
                                                            .manifest
                                                            .id
                                                    )
                                            )
                                        // Patch 3: a
                                        // Seanime twin
                                        // beside an APK
                                        // copy claims no
                                        // legacy state;
                                        // it waits in
                                        // Manage as the
                                        // labelled switch.
                                        com.xanyme.app.data
                                            .TwinSwitch
                                            .noteTwinInstalled(
                                                context,
                                                listOf(source)
                                            )
                                    }
                                    LoadedExtensions
                                        .applyEnabledStates(
                                            rows, context
                                        )
                                }
                            } else {
                                // Patch 3: inactive
                                // Seanime twins close
                                // their sessions too.
                                LoadedExtensions
                                    .allRegistered()
                                    .map { it.source }
                                    .filterIsInstance<
                                        com.xanyme.app.data
                                            .SeanimeSource
                                        >()
                                    .forEach {
                                        it.closeSession()
                                    }
                            }
                        }
                        LoadedExtensions.applyEnabledStates(
                            installed, context
                        )
                    },
                    modifier = Modifier
                        .then(
                            if (isTv) {
                                Modifier
                                    .focusRequester(switchRequesters[repoIndex])
                                    .focusProperties {
                                        left = nameRequesters[repoIndex]
                                        right = nameRequesters[repoIndex]
                                        up = nameRequesters[repoIndex]
                                        down = nameRequesters.getOrElse(repoIndex + 1) {
                                            FocusRequester.Cancel
                                        }
                                    }
                            } else {
                                Modifier
                            }
                        )
                        // Distinct ring, no grow: a scaling
                        // switch read as page zoom (row 330).
                        .tvFocus(
                            isTv, RoundedCornerShape(12.dp),
                            focusedScale = 1f
                        )
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        // Owner-added repos (Patch 2 Add Repo): they
        // appear here with the same switch road — off
        // hides their installed sources everywhere, on
        // brings them back; tap opens the install list.
        for ((customIndex, url) in customRepos.withIndex()) {
            val repoIndex = RepoId.entries.size + customIndex
            val isOn = customTick.let {
                RepoSettings.isCustomEnabled(context, url)
            }
            val count = installed.count {
                it.repoUrl.equals(url, true) &&
                    it.origin ==
                    com.xanyme.app.data.SourceOrigin.REPO
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceVariantDark)
                    // Row 342 (owner 1.22.52): NO whole-row
                    // ring here — it plus the switch ring
                    // read as an ugly double outline. One
                    // clean outline at a time: the name
                    // column rings when it holds focus,
                    // the switch rings when it does.
                    // Row 322: same TV focus split as the
                    // named repos above — text column
                    // browses, Switch is its own stop.
                    .then(
                        if (isTv) Modifier
                        else Modifier.clickable {
                            onOpenCustomRepo(url)
                        }
                    )
                    .padding(
                        horizontal = 18.dp,
                        vertical = if (isTv) 18.dp else 16.dp
                    )
            ) {
                Column(
                    modifier = Modifier.weight(1f).then(
                        if (isTv) {
                            Modifier
                                .focusRequester(nameRequesters[repoIndex])
                                .focusProperties {
                                    right = switchRequesters[repoIndex]
                                    down = switchRequesters[repoIndex]
                                    up = switchRequesters[repoIndex - 1]
                                    left = shellFocus
                                        ?.railGateFor("installed")
                                        ?.requester
                                        ?: FocusRequester.Cancel
                                }
                                .tvFocus(
                                    true,
                                    RoundedCornerShape(12.dp),
                                    focusedScale = 1f
                                )
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onOpenCustomRepo(url)
                                }
                                .padding(
                                    horizontal = 10.dp,
                                    vertical = 8.dp
                                )
                        } else {
                            Modifier
                        }
                    )
                ) {
                    Text(
                        repoDisplayName(url),
                        color = MaterialTheme.colorScheme
                            .onBackground,
                        fontSize = if (isTv) 20.sp else 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        when {
                            !isOn ->
                                "Off — its $count installed " +
                                    "source(s) are hidden. " +
                                    "Tap to browse its list."
                            count > 0 ->
                                "$count installed · tap to " +
                                    "browse and install"
                            else ->
                                "Added repo · tap to browse " +
                                    "and install"
                        },
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
                Text(
                    if (isOn) "On" else "Off",
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(end = 10.dp)
                )
                com.xanyme.app.ui.theme.MotionSwitch(
                    checked = isOn,
                    onCheckedChange = { on ->
                        RepoSettings.setCustomEnabled(
                            context, url, on
                        )
                        customTick++
                        LoadedExtensions.applyEnabledStates(
                            installed, context
                        )
                    },
                    modifier = Modifier
                        .then(
                            if (isTv) {
                                Modifier
                                    .focusRequester(switchRequesters[repoIndex])
                                    .focusProperties {
                                        left = nameRequesters[repoIndex]
                                        right = nameRequesters[repoIndex]
                                        up = nameRequesters[repoIndex]
                                        down = nameRequesters.getOrElse(repoIndex + 1) {
                                            FocusRequester.Cancel
                                        }
                                    }
                            } else {
                                Modifier
                            }
                        )
                        .tvFocus(
                            isTv, RoundedCornerShape(12.dp),
                            focusedScale = 1f
                        )
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
