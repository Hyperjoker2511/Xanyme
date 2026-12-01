package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.onFocusChanged
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.ExtensionLoader
import com.xanyme.app.data.InstalledSource
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.REPO_SALMAN
import com.xanyme.app.data.REPO_YUZONO
import com.xanyme.app.data.RepoIndex
import com.xanyme.app.data.SourceHealth
import com.xanyme.app.data.SourceInfo
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.data.V1_SHORTLIST
import com.xanyme.app.data.userReason
import com.xanyme.app.ui.components.SectionTitle
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import com.xanyme.app.ui.theme.Accent
import com.xanyme.app.ui.theme.AccentDarkText
import com.xanyme.app.ui.theme.DividerDark
import com.xanyme.app.ui.theme.SurfaceFill
import kotlinx.coroutines.Dispatchers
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
    repoUrl.contains("yuzono", ignoreCase = true) -> "Yuzono"
    repoUrl.contains("salmanbappi", ignoreCase = true) -> "Salman"
    else -> "Repo"
}

/**
 * The two "Start here" picks (owner, 1.1.1): the recommended first
 * source in each repo — 123Anime in Yuzono, 1MinDrama in Salman.
 * Matched by the source's real name as the repo index reports it.
 */
private val START_HERE_NAMES = setOf("123Anime", "1MinDrama")

private fun isStartHere(src: SourceInfo): Boolean =
    START_HERE_NAMES.any { it.equals(src.name, ignoreCase = true) }

@Composable
fun SourcesScreen(
    isTv: Boolean,
    db: AppDatabase,
    onOpenSourcePage: (Long) -> Unit,
    highlightGuidance: Boolean = false
) {
    val context = LocalContext.current
    val installed by db.source().all().collectAsState(initial = emptyList())
    val healthStatuses by SourceHealth.statuses.collectAsState()
    var available by remember { mutableStateOf<List<SourceInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var lastChecked by remember { mutableStateOf("Not checked yet") }
    var installing by remember { mutableStateOf<String?>(null) }
    var installErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val loadErrors by LoadedExtensions.loadErrors.collectAsState()
    val scope = rememberCoroutineScope()
    val sidePad = if (isTv) 48.dp else 16.dp
    val listState = rememberLazyListState()

    fun refresh() {
        scope.launch {
            loading = true
            val fetched = withContext(Dispatchers.IO) { RepoIndex.fetchAll() }
            // Show the V1 shortlist first, then the rest from the repos.
            // A shortlist entry only survives if the repo really has it —
            // merged with the repo's own pkg/apkUrl/id/language/version
            // so the row is installable; otherwise it is left out
            // entirely rather than shown as a dead grey Install.
            val shortlistIds = V1_SHORTLIST.map { it.name.lowercase() }.toSet()
            val shortlist = V1_SHORTLIST.mapNotNull { s ->
                val fromRepo = fetched.firstOrNull { it.name.equals(s.name, ignoreCase = true) }
                    ?: return@mapNotNull null
                s.copy(
                    id = fromRepo.id,
                    language = fromRepo.language,
                    version = fromRepo.version,
                    pkg = fromRepo.pkg,
                    apkUrl = fromRepo.apkUrl
                )
            }
            val rest = fetched.filter { it.name.lowercase() !in shortlistIds }
            available = shortlist + rest
            lastChecked = "Last checked: just now"
            loading = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    // Routed here from a failed playback attempt (no working source):
    // make sure the guidance at the top is what the viewer lands on.
    LaunchedEffect(highlightGuidance) {
        if (highlightGuidance) runCatching { listState.scrollToItem(0) }
    }

    val installedIds = installed.map { it.id }.toSet()
    val availableShown = available.filter { it.id !in installedIds }

    // Repo is the TOP-LEVEL split (owner, 1.1.1): the two repos never
    // merge into one list. Yuzono first, then Salman, then any other
    // repo in the order it first appears. Within a repo, the
    // start-here pick leads, the shortlist order is preserved after
    // it, and the language grouping that already existed is kept as
    // the sub-grouping inside the repo section.
    val byRepo = availableShown.groupBy { it.repoUrl }
    val repoOrder = listOf(REPO_YUZONO, REPO_SALMAN).filter { byRepo.containsKey(it) } +
        byRepo.keys.filter { it != REPO_YUZONO && it != REPO_SALMAN }
    val repoSections: List<Pair<String, List<SourceInfo>>> = repoOrder.map { repo ->
        repo to byRepo.getValue(repo).sortedBy { if (isStartHere(it)) 0 else 1 }
    }

    // Start-here guidance leads the screen whenever nothing is
    // installed yet, and whenever the viewer was routed here because
    // playback had no working source.
    val guidanceVisible = installed.isEmpty() || highlightGuidance
    val firstStartHereId = repoSections.asSequence()
        .flatMap { it.second.asSequence() }
        .firstOrNull { isStartHere(it) }?.id
    // First focus: on a guidance visit, the first start-here Install
    // is the primary action and claims it; otherwise Refresh does
    // (the behaviour the screen shipped with).
    val installClaimsFocus = isTv && guidanceVisible && firstStartHereId != null

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = sidePad)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Sources", color = MaterialTheme.colorScheme.onBackground, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = { refresh() },
                    modifier = Modifier
                        .tvInitialFocusIf(isTv && !installClaimsFocus)
                        .tvFocus(isTv, RoundedCornerShape(24.dp))
                ) { Text("Refresh") }
            }
        }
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
                        .padding(top = 12.dp, bottom = 4.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(SurfaceFill)
                        .then(
                            if (highlightGuidance) {
                                Modifier.border(2.dp, Accent, RoundedCornerShape(18.dp))
                            } else {
                                Modifier
                            }
                        )
                        .padding(20.dp)
                ) {
                    Text(
                        "Start here",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (highlightGuidance && installed.isNotEmpty()) {
                        Text(
                            "You were sent here because no source is working right now.",
                            color = Accent,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    Text(
                        "Sources are where the anime comes from. Install one to start watching — 123Anime is a good first source.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Text(
                        "Installing runs inside the app — nothing is installed on the TV itself.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
        // Installed — always the top section.
        item {
            Text(
                "Installed  •  ${installed.size} installed",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
            )
        }
        if (installed.isEmpty()) {
            item {
                Text(
                    "No sources installed yet. Pick one below — it downloads into the app and runs inside it, nothing is installed on the TV itself.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }
        } else {
            items(installed, key = { it.id }) { src ->
                val loadedSource = LoadedExtensions.byName(src.name)
                val health = loadedSource?.let { healthStatuses[it.id] } ?: SourceStatus.Unknown
                val testing = health is SourceStatus.Testing
                // Row focus is shown border-only (the Details episode
                // row pattern): a full-width row must not scale, and
                // the ring must be visible whenever the row itself —
                // not just a button inside it — holds D-pad focus.
                var rowFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .onFocusChanged { state ->
                            rowFocused = state.isFocused
                        }
                        .then(
                            if (isTv && rowFocused) {
                                Modifier.border(3.dp, Accent, RoundedCornerShape(12.dp))
                            } else {
                                Modifier
                            }
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceFill)
                        .then(
                            if (loadedSource != null) {
                                Modifier.clickable { onOpenSourcePage(loadedSource.id) }
                            } else {
                                Modifier
                            }
                        )
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(src.name, color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "${src.language.uppercase()}  •  v${src.version}  •  ${repoDisplayName(src.repoUrl)}  •  ${if (src.enabled) "Enabled" else "Disabled"}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp
                        )
                        // The row's proven state, in words, always
                        // visible — never only in a toast.
                        when (health) {
                            is SourceStatus.Working -> Text(
                                "Working",
                                color = Accent,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            is SourceStatus.Testing -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = Accent,
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    "Testing…",
                                    color = Accent,
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                            is SourceStatus.Failed -> Text(
                                health.reason,
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            SourceStatus.Unknown -> Text(
                                if (loadedSource == null) {
                                    "Not loaded right now — reopen the app, or reinstall it below."
                                } else {
                                    "Not checked yet"
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                    // Test again: re-runs the Step 1b self-test live;
                    // the row's state updates when it finishes.
                    OutlinedButton(
                        onClick = {
                            val source = loadedSource ?: return@OutlinedButton
                            scope.launch {
                                withContext(Dispatchers.IO) { SourceHealth.selfTest(source) }
                            }
                        },
                        enabled = loadedSource != null && !testing,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) { Text(if (testing) "Testing…" else "Test again") }
                    Switch(
                        checked = src.enabled,
                        onCheckedChange = { enabled ->
                            scope.launch { db.source().upsert(src.copy(enabled = enabled)) }
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = Accent),
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(24.dp))
                    )
                }
            }
        }
        // Available — one clearly separated section PER REPO.
        if (loading) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Accent)
                }
            }
        } else if (repoSections.isEmpty()) {
            item {
                Text(
                    "No sources available right now. Check the connection and tap Refresh.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 24.dp, bottom = 16.dp)
                )
            }
        } else {
            for ((repoUrl, repoSources) in repoSections) {
                item(key = "repo-$repoUrl") {
                    Column(modifier = Modifier.padding(top = 28.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(DividerDark)
                        )
                        SectionTitle(
                            "${repoDisplayName(repoUrl)}  •  ${repoSources.size} sources",
                            isTv,
                            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                        )
                    }
                }
                // Language grouping kept WITHIN the repo section —
                // English first, then A–Z.
                val byLanguage = repoSources.groupBy { it.language.lowercase() }
                    .entries
                    .sortedWith(compareBy({ if (it.key == "en") 0 else 1 }, { languageName(it.key) }))
                for ((lang, langSources) in byLanguage) {
                    item(key = "lang-$repoUrl-$lang") {
                        Text(
                            "${languageName(lang)}  •  ${langSources.size}",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 20.dp, bottom = 4.dp)
                        )
                    }
                    items(langSources, key = { it.id }) { src ->
                        val doInstall: () -> Unit = {
                            scope.launch {
                                installing = src.id
                                installErrors = installErrors - src.id
                                try {
                                    val apk = withContext(Dispatchers.IO) {
                                        ExtensionLoader.downloadApk(context, src.pkg, src.apkUrl)
                                    }
                                    val loaded = withContext(Dispatchers.IO) {
                                        ExtensionLoader.loadApk(context, apk)
                                    }
                                    if (loaded.isEmpty()) {
                                        installErrors = installErrors + (src.id to "Couldn't load this extension — no working source inside it.")
                                    } else {
                                        LoadedExtensions.register(loaded)
                                        // Step 1b: "Installed" must mean PROVEN
                                        // working — the new source has to pass
                                        // its self-test before the row counts.
                                        val results = loaded.associateWith { s ->
                                            withContext(Dispatchers.IO) { SourceHealth.selfTest(s) }
                                        }
                                        val matched = loaded.firstOrNull { it.name.equals(src.name, ignoreCase = true) }
                                        val working = if (matched != null) {
                                            results[matched] is SourceStatus.Working
                                        } else {
                                            results.values.any { it is SourceStatus.Working }
                                        }
                                        if (working) {
                                            db.source().upsert(
                                                InstalledSource(
                                                    id = src.id,
                                                    name = src.name,
                                                    language = src.language,
                                                    version = src.version,
                                                    repoUrl = src.repoUrl,
                                                    enabled = true,
                                                    pkg = src.pkg,
                                                    apkUrl = src.apkUrl
                                                )
                                            )
                                        } else {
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
                                    installErrors = installErrors + (src.id to e.userReason())
                                } finally {
                                    installing = null
                                }
                            }
                        }
                        val rowInstalling = installing == src.id
                        val rowError = installErrors[src.id]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(SurfaceFill)
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(src.name, color = MaterialTheme.colorScheme.onBackground, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                                    if (isStartHere(src)) {
                                        Box(
                                            modifier = Modifier
                                                .padding(start = 10.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(Accent)
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text("Start here", fontSize = 12.sp, color = AccentDarkText, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Text(
                                    "${src.language.uppercase()}  •  v${src.version}  •  ${repoDisplayName(src.repoUrl)}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 14.sp,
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
                                            color = Accent,
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Text(
                                            "Installing…",
                                            color = Accent,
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
                            // Install is the row's ONE focus stop and
                            // its big primary action: a solid violet
                            // pill on TV and phone alike. A failed
                            // install leaves its Retry right here.
                            Button(
                                enabled = installing == null && src.apkUrl.isNotBlank(),
                                onClick = doInstall,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Accent,
                                    contentColor = AccentDarkText,
                                    disabledContainerColor = Accent.copy(alpha = 0.45f),
                                    disabledContentColor = AccentDarkText
                                ),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .height(52.dp)
                                    .tvInitialFocusIf(isTv && installClaimsFocus && src.id == firstStartHereId)
                                    .tvFocus(isTv, RoundedCornerShape(24.dp))
                            ) {
                                if (rowInstalling) {
                                    CircularProgressIndicator(
                                        color = AccentDarkText,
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
                                        fontSize = 16.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        // Repo info footer
        item {
            Column(modifier = Modifier.padding(top = 24.dp, bottom = 48.dp)) {
                Text("Extensions install inside the app — they are never installed as separate apps on the TV, so the box can't block them. Updates come from the repos.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                Text(lastChecked, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                TextButton(
                    onClick = { refresh() },
                    modifier = Modifier.tvFocus(isTv, RoundedCornerShape(24.dp))
                ) { Text("Check for source updates", color = Accent) }
            }
        }
    }
}
