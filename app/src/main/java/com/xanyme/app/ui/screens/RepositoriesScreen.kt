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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.RepoId
import com.xanyme.app.data.RepoSettings
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.SurfaceVariantDark

/**
 * Repositories (Patch 2): a separate, clean page with
 * the three named repo rows — Yuzono, Salman,
 * Seanime — plus any repo the viewer added. Each row: tap opens that repo's source
 * install list (the existing Manage road); the switch
 * turns the whole repo on/off. Off hides every source
 * installed from it everywhere (Sources, search,
 * Details, failover) while keeping the installed data;
 * on brings them back. Seanime is off by default and
 * not connected yet (its adapter is Patch 3) — its row
 * is present, plainly labelled, and opens no list.
 */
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
    Column(
        modifier = Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = if (isTv) 64.dp else 20.dp,
                vertical = if (isTv) 36.dp else 20.dp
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
            modifier = Modifier.padding(top = 6.dp, bottom = 20.dp)
        )
        for (repo in RepoId.entries) {
            val isOn = repo in enabled
            val count = installed.count {
                RepoSettings.repoOf(it) == repo
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceVariantDark)
                    .tvRowFocus(isTv, RoundedCornerShape(16.dp))
                    .clickable {
                        if (repo.repoUrl != null) {
                            onOpenRepo(repo)
                        }
                    }
                    .padding(
                        horizontal = 18.dp,
                        vertical = if (isTv) 18.dp else 16.dp
                    )
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        repo.displayName,
                        color = MaterialTheme.colorScheme
                            .onBackground,
                        fontSize = if (isTv) 20.sp else 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        when {
                            repo == RepoId.SEANIME ->
                                repo.note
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
                Switch(
                    checked = isOn,
                    onCheckedChange = { on ->
                        RepoSettings.setEnabled(
                            context, repo, on
                        )
                        enabled = RepoSettings
                            .enabledRepos(context)
                        // Take effect everywhere at once,
                        // no restart.
                        LoadedExtensions.applyEnabledStates(
                            installed, context
                        )
                    },
                    modifier = Modifier.tvFocus(
                        isTv, RoundedCornerShape(12.dp)
                    )
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        // Owner-added repos (Patch 2 Add Repo): they
        // appear here with the same switch road — off
        // hides their installed sources everywhere, on
        // brings them back; tap opens the install list.
        val customRepos = remember {
            mutableStateOf(
                com.xanyme.app.data.CustomRepos.list(context)
            )
        }
        var customTick by remember { mutableStateOf(0) }
        for (url in customRepos) {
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
                    .tvRowFocus(isTv, RoundedCornerShape(16.dp))
                    .clickable { onOpenCustomRepo(url) }
                    .padding(
                        horizontal = 18.dp,
                        vertical = if (isTv) 18.dp else 16.dp
                    )
            ) {
                Column(modifier = Modifier.weight(1f)) {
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
                Switch(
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
                    modifier = Modifier.tvFocus(
                        isTv, RoundedCornerShape(12.dp)
                    )
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
