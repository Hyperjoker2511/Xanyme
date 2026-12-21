package com.xanyme.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.InstalledSource
import com.xanyme.app.data.LearnedProfile
import com.xanyme.app.data.LearnedSource
import com.xanyme.app.data.LearnedStore
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.SiteLearner
import com.xanyme.app.data.SourceOrigin
import com.xanyme.app.data.SourceWebUnlock
import com.xanyme.app.data.learnedPkg
import com.xanyme.app.data.learnedRepoUrl
import com.xanyme.app.data.learnedSourceId
import com.xanyme.app.data.learnedStatusLabel
import com.xanyme.app.data.mergeLearnedProfiles
import com.xanyme.app.data.learnedSubtitleLabel
import com.xanyme.app.data.LearnedPrimaryRoad
import com.xanyme.app.data.LearnedTier
import com.xanyme.app.data.learnedLegPills
import com.xanyme.app.data.learnedPrimaryRoad
import com.xanyme.app.data.learnedTierVerdict
import com.xanyme.app.data.normalizeSiteInput
import com.xanyme.app.data.redactLearnedReport
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import com.xanyme.app.ui.theme.SurfaceVariantDark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================================================
// Add site (Beta) screen
// Owns: paste -> Learn -> honest verdict -> source saved,
// Unlock/Open/Repair/report doors, advanced domain section
// Must never break: not cluttered, big plain buttons,
// phone + TV D-pad, no dead/silent button, stream not
// proven never called Working; verdict = one plain
// line + leg pills + one big primary button, technical
// detail collapsed behind Copy report (1.22.62)
// ============================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddSiteScreen(
    isTv: Boolean,
    db: AppDatabase,
    onBack: () -> Unit,
    onOpenSourcePage: (Long) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    // Typed address survives back/Unlock/reopen;
    // saved-site load never overwrites it with a
    // stale site name (owner 1.22.64).
    var address by rememberSaveable {
        mutableStateOf("")
    }
    var busy by remember { mutableStateOf(false) }
    var stages by remember {
        mutableStateOf<List<String>>(emptyList())
    }
    var note by remember { mutableStateOf<String?>(null) }
    var profile by remember {
        mutableStateOf<LearnedProfile?>(null)
    }
    var showAdvanced by remember { mutableStateOf(false) }
    var showTechnical by remember { mutableStateOf(false) }
    var saved by remember {
        mutableStateOf<List<LearnedProfile>>(emptyList())
    }
    var learnJob by remember { mutableStateOf<Job?>(null) }
    var learnGeneration by remember {
        mutableStateOf(0)
    }
    // Guided capture inside Learn: one auto-open
    // per domain per visit when catalog cannot be
    // learned statically (SPA shape).
    var guidedAttempted by remember {
        mutableStateOf<Set<String>>(emptySet())
    }
    var justAdded by remember { mutableStateOf(false) }
    var removeArmed by remember { mutableStateOf(false) }
    var deleteArmedDomain by remember {
        mutableStateOf<String?>(null)
    }
    var removeAllArmed by remember {
        mutableStateOf(false)
    }
    // Saved learned sites load on entry: back-out
    // never forgets, no retype, Advanced works on
    // the saved site (owner 1.22.56 verdict).
    LaunchedEffect(Unit) {
        val all = withContext(Dispatchers.IO) {
            LearnedStore.loadAllProfiles(context)
        }
        saved = all
        if (profile == null && all.isNotEmpty()) {
            // Empty box on fresh open (owner
            // 1.22.65): a new user sees an empty
            // address; saved sites are tapped to
            // fill it. Restore ONLY when the box
            // already holds that site (back from
            // its browse/Unlock) — never pick a
            // saved site for the user.
            val typed = normalizeSiteInput(address)
                ?.first
            val restored = all.firstOrNull {
                it.domain == typed
            }
            if (restored != null) {
                profile = restored
                stages = restored.stageLines
                note = null
            }
        }
    }
    fun refreshSaved(selected: LearnedProfile?) {
        scope.launch {
            saved = withContext(Dispatchers.IO) {
                LearnedStore.loadAllProfiles(context)
            }
            if (selected != null) profile = selected
        }
    }
    // Address waiting on Unlock (reviewer P0: Learn
    // itself hit the challenge, no profile yet —
    // passing Unlock must resume learning).
    var pendingUnlockAddress by remember {
        mutableStateOf<String?>(null)
    }
    val unlockDone by SourceWebUnlock.completed
        .collectAsState()
    var handledUnlockNonce by remember {
        mutableStateOf(
            SourceWebUnlock.completed.value?.nonce
        )
    }

    // Cancel truly stops (owner 1.22.63: Cancel
    // did nothing): generation guard ignores any
    // late result, probe calls cancel now, and
    // the page is usable again immediately.
    fun cancelLearning() {
        learnGeneration++
        learnJob?.cancel()
        learnJob = null
        SiteLearner.cancelActive()
        busy = false
        note = "Learning cancelled — " +
            "saved site unchanged"
    }

    fun learn() {
        if (busy) return
        val input = address.trim()
        if (input.isBlank()) {
            note = "Paste a site address first, " +
                "like kanzentv.com"
            return
        }
        if (normalizeSiteInput(input) == null) {
            note = "That address is not a public " +
                "https site — check it and try again"
            return
        }
        busy = true
        val generation = ++learnGeneration
        justAdded = false
        stages = emptyList()
        note = null
        learnJob = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    SiteLearner.learn(context, input) { line ->
                        scope.launch {
                            if (generation ==
                                learnGeneration
                            ) {
                                stages = stages + line
                            }
                        }
                    }
                }
                if (generation != learnGeneration) {
                    return@launch
                }
                val oldProfile = withContext(
                    Dispatchers.IO
                ) {
                    LearnedStore.load(
                        context, result.profile.domain
                    )
                }
                // Merge relearn into saved profile:
                // templates/hosts/names union,
                // phases merged (never lost while
                // templates survive), recipe fields
                // and seed kept (1.22.61).
                val learned = mergeLearnedProfiles(
                    result.profile, oldProfile
                )
                val existingRows = db.source().all().first()
                val wasEnabled = existingRows.firstOrNull {
                    it.pkg == learnedPkg(learned.domain)
                }?.enabled ?: true
                if (generation != learnGeneration) {
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    LearnedStore.save(context, learned)
                    db.source().upsert(
                        InstalledSource(
                            id = learnedSourceId(
                                learned.domain
                            ).toString(),
                            name = learned.displayName,
                            language = "multi",
                            version = "",
                            repoUrl = learnedRepoUrl(
                                learned.domain
                            ),
                            enabled = wasEnabled,
                            pkg = learnedPkg(learned.domain),
                            apkUrl = learned.baseUrl,
                            versionCode = 1,
                            origin = SourceOrigin.LEARNED
                        )
                    )
                }
                if (generation != learnGeneration) {
                    return@launch
                }
                // Relearn replaces this package's old
                // instance even if the site title (and
                // so identity name) changed (P1).
                LoadedExtensions.unregister(
                    LoadedExtensions.sourcesOfPkg(
                        learnedPkg(learned.domain)
                    ),
                    promoteTwin = false
                )
                // Register the MERGED profile's
                // source: verdict and browsing
                // must be the same evidence
                // (1.22.64, diag seed bypass).
                val mergedSource =
                    LearnedSource(context, learned)
                LoadedExtensions.register(
                    listOf(mergedSource),
                    learnedPkg(learned.domain)
                )
                LoadedExtensions.applyEnabledStates(
                    db.source().all().first(), context
                )
                profile = learned
                justAdded = true
                // Note dedupe: verdict card above
                // already says it once, plainly.
                note = "Added as source — " +
                    learned.provenance +
                    ". It now shows on the " +
                    "Sources page like other " +
                    "installed sources."
                refreshSaved(learned)
                // Guided capture: catalog not learned
                // statically (SPA) — open capture-learn
                // once so the site itself teaches its
                // catalog/servers while it plays.
                // Anti-loop: never auto-reopen the
                // same capture after a terminal /
                // POST-catalog verdict — the next
                // road must be a different one.
                if ((learned.legs["catalog"] !=
                    "PROVEN" ||
                    (learned.legs["episodes"] ==
                        "PROVEN" &&
                        learned.legs["stream"] !=
                        "PROVEN")) &&
                    learned.domain !in guidedAttempted &&
                    learned.nextRoad !in setOf(
                        "TERMINAL",
                        "POST_CATALOG_TERMINAL",
                        "PORTAL"
                    )
                ) {
                    guidedAttempted =
                        guidedAttempted + learned.domain
                    pendingUnlockAddress = learned.domain
                    val opened = SourceWebUnlock
                        .requestSite(
                            mergedSource,
                            learned.baseUrl
                        )
                    if (opened) {
                        note = if (
                            learned.nextRoad ==
                            "GUIDED_PHASES"
                        ) {
                            "Open the site: home, " +
                                "then search, open " +
                                "an anime, play an " +
                                "episode, then Done."
                        } else {
                            "Play an episode " +
                                "once here so Xanyme " +
                                "can learn its " +
                                "servers, then tap " +
                                "Done."
                        }
                    }
                }
            } catch (e: CancellationException) {
                if (generation == learnGeneration) {
                    note = "Learning cancelled — " +
                        "saved site unchanged"
                }
            } catch (t: Throwable) {
                if (t is OutOfMemoryError) throw t
                if (generation == learnGeneration) {
                    note = t.message
                        ?: "Learning failed — try " +
                        "Unlock site, then Learn again"
                }
            } finally {
                if (generation == learnGeneration) {
                    busy = false
                    learnJob = null
                }
            }
        }
    }

    // After Unlock passes, learning resumes by itself
    // when a verdict is waiting on it.
    LaunchedEffect(unlockDone?.nonce) {
        val done = unlockDone ?: return@LaunchedEffect
        if (done.nonce == handledUnlockNonce) {
            return@LaunchedEffect
        }
        handledUnlockNonce = done.nonce
        if (done.purpose ==
            SourceWebUnlock.UnlockPurpose.VIEW
        ) {
            return@LaunchedEffect
        }
        val current = profile
        val pending = pendingUnlockAddress
        when {
            current != null &&
                done.sourceId ==
                learnedSourceId(current.domain) &&
                current.assistedStream &&
                current.seedStreamSeen -> {
                // True pass already earned plays-
                // with-help (cno.to loop): do not
                // relearn/ask Unlock again.
                note = "Unlock finished — this " +
                    "site plays with help. " +
                    "Use this source to play."
            }
            current != null &&
                done.sourceId ==
                learnedSourceId(current.domain) &&
                !current.streamProven -> {
                note = "Unlock finished — learning again…"
                address = current.domain
                learn()
            }
            pending != null &&
                normalizeSiteInput(pending)?.let {
                    learnedSourceId(it.first)
                } == done.sourceId -> {
                pendingUnlockAddress = null
                note = "Unlock finished — learning again…"
                address = pending
                learn()
            }
        }
    }

    fun currentSource(): LearnedSource? {
        val current = profile ?: return null
        return LoadedExtensions.all()
            .filterIsInstance<LearnedSource>()
            .firstOrNull {
                it.profile.domain == current.domain
            } ?: LearnedSource(context, current)
    }

    // Phone + TV Back: while learning, Back
    // cancels learning and stays; otherwise it
    // leaves the page (1.22.64).
    BackHandler {
        if (busy) cancelLearning() else onBack()
    }
    Column(
        modifier = Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Add site",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            "Paste an anime site and Xanyme adds " +
                "it as a source. If the site asks " +
                "for a check, Unlock site opens it.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        if (saved.isNotEmpty()) {
            Text(
                "Your sites",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 6.dp)
            )
            for (item in saved) {
                val selected =
                    profile?.domain == item.domain
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    AddSiteButton(
                        isTv, busy,
                        (if (selected) "● " else "") +
                            item.displayName + " · " +
                            item.domain + " · " +
                            item.statusLabel
                    ) {
                        profile = item
                        removeArmed = false
                        address = item.domain
                        stages = item.stageLines
                        note = null
                        justAdded = false
                    }
                    Spacer(Modifier.height(4.dp))
                    AddSiteButton(
                        isTv, busy,
                        if (deleteArmedDomain ==
                            item.domain) {
                            "Tap again to delete " +
                                item.domain +
                                " — library kept"
                        } else {
                            "Delete " + item.domain
                        }
                    ) {
                        if (busy) {
                            note = "Learning is " +
                                "running — wait"
                            return@AddSiteButton
                        }
                        if (deleteArmedDomain !=
                            item.domain) {
                            deleteArmedDomain =
                                item.domain
                            note = "Delete this " +
                                "site? " +
                                "Library, history " +
                                "and downloads stay."
                            return@AddSiteButton
                        }
                        deleteArmedDomain = null
                        scope.launch {
                            try {
                                val rows = db.source()
                                    .all().first()
                                val target = rows
                                    .firstOrNull {
                                        it.pkg ==
                                            learnedPkg(
                                                item.domain)
                                    }
                                if (target != null) {
                                    uninstallExtensionEverywhere(
                                        context, db,
                                        rows, target)
                                } else {
                                    withContext(
                                        Dispatchers.IO) {
                                        LearnedStore
                                            .uninstall(
                                                context,
                                                learnedPkg(
                                                    item.domain))
                                    }
                                    com.xanyme.app.data
                                        .LoadedExtensions
                                        .unregister(
                                            com.xanyme.app
                                                .data
                                                .LoadedExtensions
                                                .sourcesOfPkg(
                                                    learnedPkg(
                                                        item.domain)),
                                            promoteTwin =
                                                false)
                                }
                                if (profile?.domain ==
                                    item.domain) {
                                    profile = null
                                }
                                com.xanyme.app.data
                                    .LearnedCapture
                                    .clear(
                                        learnedSourceId(
                                            item.domain))
                                note = "Deleted " +
                                    item.domain +
                                    ". Library kept."
                                refreshSaved(null)
                            } catch (t: Throwable) {
                                if (t is
                                    CancellationException) {
                                    throw t
                                }
                                note = "Delete " +
                                    "failed — try again"
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            AddSiteButton(
                isTv, busy,
                if (removeAllArmed) {
                    "Tap again to remove ALL " +
                        "your sites — library kept"
                } else {
                    "Remove all your sites"
                }
            ) {
                if (busy) {
                    note = "Learning is running — wait"
                    return@AddSiteButton
                }
                if (!removeAllArmed) {
                    removeAllArmed = true
                    note = "Remove every site you " +
                        "added? Library, history " +
                        "and downloads stay."
                    return@AddSiteButton
                }
                removeAllArmed = false
                val domains = saved.map { it.domain }
                scope.launch {
                    try {
                        for (domain in domains) {
                            val rows = db.source()
                                .all().first()
                            val target = rows
                                .firstOrNull {
                                    it.pkg == learnedPkg(
                                        domain)
                                }
                            if (target != null) {
                                uninstallExtensionEverywhere(
                                    context, db, rows,
                                    target)
                            } else {
                                withContext(
                                    Dispatchers.IO) {
                                    LearnedStore.uninstall(
                                        context,
                                        learnedPkg(domain))
                                }
                            }
                            com.xanyme.app.data
                                .LearnedCapture.clear(
                                    learnedSourceId(
                                        domain))
                        }
                        profile = null
                        note = "All your sites " +
                            "removed. Library kept."
                        refreshSaved(null)
                    } catch (t: Throwable) {
                        if (t is CancellationException) {
                            throw t
                        }
                        note = "Remove failed — " +
                            "try again"
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        OutlinedTextField(
            value = address,
            onValueChange = { value ->
                address = value
                val domain = normalizeSiteInput(value)
                    ?.first
                val savedMatch = saved.firstOrNull {
                    it.domain == domain
                }
                if (savedMatch != null &&
                    profile?.domain != domain
                ) {
                    // Typing a saved address brings
                    // its verdict back at once.
                    profile = savedMatch
                    stages = savedMatch.stageLines
                    note = null
                } else if (profile != null &&
                    domain != profile?.domain
                ) {
                    // Typing a new site clears the old
                    // selection: doors never act on
                    // the wrong site.
                    profile = null
                    justAdded = false
                    removeArmed = false
                    showAdvanced = false
                }
            },
            label = { Text("Site address") },
            placeholder = { Text("kanzentv.com") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        AddSiteButton(
            isTv, busy,
            if (busy) {
                "Learning…"
            } else if (profile == null) {
                "Learn site"
            } else {
                "Repair"
            },
            primary = true
        ) { learn() }
        if (busy) {
            Spacer(Modifier.height(10.dp))
            AddSiteButton(isTv, false, "Cancel learning") {
                cancelLearning()
            }
        }

        // Beautiful verdict (1.22.62): one plain
        // line, leg pills with tier words, one big
        // primary button. Stage lines and POST
        // detail live collapsed in Technical —
        // the same sentence never prints thrice.
        profile?.let { learned ->
            val tiers = learned.tiers
            val road = learnedPrimaryRoad(
                learned.legs, tiers,
                learned.portalMode, learned.nextRoad
            )
            Spacer(Modifier.height(16.dp))
            Column(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(SurfaceVariantDark)
                    .padding(18.dp)
            ) {
                Text(
                    learned.displayName,
                    color = MaterialTheme.colorScheme
                        .onBackground,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    learned.provenance + " · " +
                        learned.statusLabel,
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .padding(top = 2.dp, bottom = 10.dp)
                )
                Text(
                    learnedTierVerdict(
                        learned.legs, tiers,
                        learned.portalMode,
                        learned.displayName
                    ),
                    color = MaterialTheme.colorScheme
                        .onBackground,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 22.sp
                )
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement =
                        Arrangement.spacedBy(8.dp),
                    verticalArrangement =
                        Arrangement.spacedBy(8.dp)
                ) {
                    for (pill in learnedLegPills(
                        learned.legs, tiers
                    )) {
                        val lit = pill.proven ||
                            pill.tier ==
                            LearnedTier.ASSISTED ||
                            pill.tier ==
                            LearnedTier.PORTAL
                        Text(
                            pill.label,
                            color = if (lit) {
                                MaterialTheme.colorScheme
                                    .onPrimary
                            } else {
                                MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(
                                    RoundedCornerShape(50)
                                )
                                .background(
                                    if (lit) {
                                        MaterialTheme
                                            .colorScheme
                                            .primary
                                    } else {
                                        MaterialTheme
                                            .colorScheme
                                            .surface
                                    }
                                )
                                .padding(
                                    horizontal = 12.dp,
                                    vertical = 7.dp
                                )
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                // One big primary next button. TV
                // D-pad lands here first from the
                // verdict; Back stays the page Back.
                Box(
                    Modifier.fillMaxWidth()
                        .tvInitialFocusIf(isTv && justAdded)
                ) {
                    AddSiteButton(
                        isTv, busy,
                        when (road) {
                            LearnedPrimaryRoad
                                .USE_SOURCE ->
                                "Use this source"
                            LearnedPrimaryRoad
                                .GUIDED_CAPTURE ->
                                "Open site — play once"
                            LearnedPrimaryRoad
                                .COPY_REPORT ->
                                "More details"
                            LearnedPrimaryRoad.LEARN ->
                                "Learn site"
                            else ->
                                "Unlock site"
                        },
                        primary = true
                    ) {
                        when (road) {
                            LearnedPrimaryRoad
                                .USE_SOURCE ->
                                onOpenSourcePage(
                                    learnedSourceId(
                                        learned.domain
                                    )
                                )
                            LearnedPrimaryRoad
                                .COPY_REPORT ->
                                showTechnical = true
                            LearnedPrimaryRoad.LEARN ->
                                learn()
                            else -> {
                                val source =
                                    currentSource()
                                val opened = source?.let {
                                    SourceWebUnlock
                                        .request(it)
                                } ?: false
                                if (opened) {
                                    pendingUnlockAddress =
                                        address
                                    note = "Site " +
                                        "opened — " +
                                        "search, open " +
                                        "an anime, " +
                                        "play an " +
                                        "episode, " +
                                        "then Done"
                                } else {
                                    note = "Paste a " +
                                        "site " +
                                        "address first"
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement =
                        Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(Modifier.weight(1f)) {
                        AddSiteButton(
                            isTv, false, "Open source"
                        ) {
                            onOpenSourcePage(
                                learnedSourceId(
                                    learned.domain
                                )
                            )
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        AddSiteButton(
                            isTv, busy, "Check again"
                        ) { learn() }
                    }
                }
                Spacer(Modifier.height(10.dp))
                AddSiteButton(
                    isTv, false,
                    if (showTechnical) {
                        "Hide details"
                    } else {
                        "More details"
                    }
                ) { showTechnical = !showTechnical }
                if (showTechnical) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        learnedSubtitleLabel(
                            learned.legs
                        ) + " · " + learned.verdict,
                        color = MaterialTheme
                            .colorScheme
                            .onSurfaceVariant,
                        fontSize = 13.sp
                    )
                    for (line in stages) {
                        Text(
                            "• $line",
                            color = MaterialTheme
                                .colorScheme
                                .onSurfaceVariant,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
        if (profile == null && stages.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            for (line in stages) {
                Text(
                    "• $line",
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }
        note?.let {
            Spacer(Modifier.height(10.dp))
            Text(
                it,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(Modifier.weight(1f)) {
                AddSiteButton(isTv, busy, "Unlock site") {
                    if (busy) { note = "Learning is running — wait for it to finish"; return@AddSiteButton }
                    val source = currentSource()
                    val opened = when {
                        source != null ->
                            SourceWebUnlock.request(source)
                        normalizeSiteInput(address) != null -> {
                            val (domain, base) =
                                normalizeSiteInput(address)!!
                            val draft = LearnedSource(
                                context,
                                LearnedProfile(
                                    domain = domain,
                                    displayName = domain,
                                    baseUrl = base,
                                    catalogUrl = base
                                )
                            )
                            SourceWebUnlock.requestSite(
                                draft, base
                            )
                        }
                        else -> false
                    }
                    if (opened) {
                        pendingUnlockAddress = address
                    }
                    note = if (opened) {
                        "Site opened — play an " +
                            "episode once so Xanyme " +
                            "learns its servers, " +
                            "then Done. If a check " +
                            "appears, pass it there."
                    } else {
                        "Paste a site address first"
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                AddSiteButton(isTv, false, "View in browser") {
                    val source = currentSource()
                    val base = profile?.let {
                        com.xanyme.app.data.SourceDomain
                            .effectiveBase(
                                learnedSourceId(it.domain),
                                it.baseUrl
                            ) ?: it.baseUrl
                    } ?: normalizeSiteInput(address)?.second
                    val opened = when {
                        source != null && base != null ->
                            SourceWebUnlock.requestSite(
                                source, base,
                                SourceWebUnlock
                                    .UnlockPurpose.VIEW
                            )
                        normalizeSiteInput(address)
                            != null -> {
                            val (domain, draftBase) =
                                normalizeSiteInput(
                                    address
                                )!!
                            SourceWebUnlock.requestSite(
                                LearnedSource(
                                    context,
                                    LearnedProfile(
                                        domain = domain,
                                        displayName =
                                            domain,
                                        baseUrl =
                                            draftBase,
                                        catalogUrl =
                                            draftBase
                                    )
                                ),
                                draftBase,
                                SourceWebUnlock
                                    .UnlockPurpose.VIEW
                            )
                        }
                        else -> false
                    }
                    note = if (opened) {
                        "Site opened in browser — this does not unlock playback"
                    } else {
                        "Paste a site address first"
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(Modifier.weight(1f)) {
                AddSiteButton(
                    isTv, false, "Unlock video server"
                ) {
                    // Exact embed host is known only
                    // after a stream failure earns the
                    // door in the player; here we say
                    // that plainly, never homepage.
                    note = "Play an episode first — if " +
                        "its video server has a check, " +
                        "Unlock video server appears " +
                        "in the player on that exact page"
                }
            }
            Box(Modifier.weight(1f)) {
                if (showTechnical) {
                AddSiteButton(isTv, false, "Copy report") {
                    val report = buildString {
                        appendLine("Xanyme Add site report")
                        appendLine("Address: $address")
                        profile?.let {
                            appendLine(
                                "Source: ${it.displayName}"
                            )
                            appendLine(
                                "Domain: ${it.domain}"
                            )
                            appendLine(
                                "Verdict: ${it.verdict}"
                            )
                            appendLine(
                                "Archetype: " +
                                    it.archetype
                            )
                            appendLine("Legs: ${it.legs}")
                            appendLine(
                                "Seed: title=" +
                                    it.seedTitle +
                                    " anilist=" +
                                    it.seedAniListId +
                                    " ep=" +
                                    it.seedEpisode +
                                    " mediaHosts=" +
                                    it.seedMediaHosts +
                                    " subtitleHosts=" +
                                    it.seedSubtitleHosts +
                                    " streamSeen=" +
                                    it.seedStreamSeen +
                                    " subtitleSeen=" +
                                    it.seedSubtitleSeen
                            )
                            appendLine(
                                "Tiers: " + it.tiers
                                    .entries.joinToString(
                                        ", "
                                    ) { (leg, tier) ->
                                        leg + "=" +
                                            tier.name
                                    }
                            )
                        }
                        profile?.let {
                            appendLine(
                                com.xanyme.app.data
                                    .LearnedCapture
                                    .reportFor(
                                        learnedSourceId(
                                            it.domain
                                        )
                                    )
                            )
                            if (it.portalMode
                                    .isNotBlank()
                            ) {
                                appendLine(
                                    "Portal: " +
                                        it.portalMode +
                                        " (site catalogue " +
                                        "not learned)"
                                )
                            }
                            appendLine(
                                "Servers stated: " +
                                    it.serverNames
                                        .joinToString(", ")
                            )
                            if (it.nextRoad
                                    .isNotBlank()
                            ) {
                                appendLine(
                                    "Next road: " +
                                        it.nextRoad +
                                        " attempt=" +
                                        it.attemptShapes +
                                        " legsChanged=" +
                                        it.attemptLegsChanged
                                )
                            }
                            if (it.postRoads
                                    .isNotEmpty()
                            ) {
                                appendLine(
                                    "POST roads: " +
                                        it.postRoads
                                            .joinToString(
                                                ", "
                                            )
                                )
                            }
                            if (it.fieldMap
                                    .isNotEmpty()
                            ) {
                                appendLine(
                                    "Field map: " +
                                        it.fieldMap
                                )
                            }
                            appendLine(
                                "Recipe: server=" +
                                    it.serverPreference +
                                    " subDub=" +
                                    it.subDubPreference +
                                    " ua=" +
                                    it.uaProfile +
                                    " cookieRequired=" +
                                    it.cookieRequired
                            )
                            com.xanyme.app.data
                                .LearnedCapture
                                .evidenceFor(
                                    learnedSourceId(
                                        it.domain
                                    )
                                ).forEach { line ->
                                    appendLine(line)
                                }
                        }
                        stages.forEach { appendLine(it) }
                        note?.let { appendLine(it) }
                    }
                    clipboard.setText(
                        AnnotatedString(
                            redactLearnedReport(report)
                        )
                    )
                    note = "Report copied"
                }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        AddSiteButton(
            isTv, false,
            if (showAdvanced) {
                "Hide advanced"
            } else {
                "Advanced — domain, mirror, clone"
            }
        ) {
            when {
                profile != null ->
                    showAdvanced = !showAdvanced
                saved.isNotEmpty() -> {
                    note = "Tap one of your sites " +
                        "above first — advanced " +
                        "opens for that site."
                }
                else -> note =
                    "No site added yet — paste a " +
                    "site above and tap Learn site. " +
                    "Domain, mirror and clone live " +
                    "here after."
            }
        }
        if (showAdvanced && profile != null) {
            Spacer(Modifier.height(8.dp))
            // Domain changer stays: Test / Save mirror /
            // Set main / Clone / Remove old / Restore,
            // real-evidence guard inside the panel.
            SourceSettingsPanel(
                sourceId = learnedSourceId(
                    profile!!.domain
                ),
                isTv = isTv
            )
            Spacer(Modifier.height(10.dp))
            AddSiteButton(
                isTv, busy,
                if (removeArmed) {
                    "Tap again to remove — library kept"
                } else {
                    "Remove source"
                }
            ) {
                if (busy) { note = "Learning is running — wait for it to finish"; return@AddSiteButton }
                if (!removeArmed) {
                    removeArmed = true
                    note = "Remove this source? " +
                        "Library, history and downloads " +
                        "stay. Tap Remove again."
                    return@AddSiteButton
                }
                removeArmed = false
                val learned = profile ?: return@AddSiteButton
                scope.launch {
                  try {
                    val rows = db.source().all().first()
                    val target = rows.firstOrNull {
                        it.pkg == learnedPkg(learned.domain)
                    }
                    if (target != null) {
                        uninstallExtensionEverywhere(
                            context, db, rows, target
                        )
                    } else {
                        withContext(Dispatchers.IO) {
                            LearnedStore.uninstall(
                                context,
                                learnedPkg(learned.domain)
                            )
                        }
                    }
                    profile = null
                    showAdvanced = false
                    note = "Source removed. " +
                        "Library, history and downloads " +
                        "were kept."
                    com.xanyme.app.data.LearnedCapture
                        .clear(
                            learnedSourceId(learned.domain)
                        )
                    refreshSaved(null)
                  } catch (t: Throwable) {
                    if (t is CancellationException) {
                        throw t
                    }
                    note = "Remove failed — try again"
                  }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        AddSiteButton(isTv, false, "Back") {
            if (busy) {
                cancelLearning()
            }
            onBack()
        }
        // Floating-nav clearance: Advanced/Remove/
        // Back rest fully above the phone nav bar
        // (owner: below Advanced hidden behind nav).
        Spacer(
            Modifier.height(
                if (isTv) {
                    48.dp
                } else {
                    com.xanyme.app.ui.components
                        .rememberPhoneNavClearance()
                }
            )
        )
    }
}

@Composable
private fun AddSiteButton(
    isTv: Boolean,
    busy: Boolean,
    label: String,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = 52.dp)
            .tvRowFocus(isTv, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (primary) {
                    MaterialTheme.colorScheme.primary
                        .copy(alpha = if (busy) 0.55f else 1f)
                } else {
                    SurfaceVariantDark
                }
            )
            .clickable(enabled = !busy) { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (primary) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onBackground
            },
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
