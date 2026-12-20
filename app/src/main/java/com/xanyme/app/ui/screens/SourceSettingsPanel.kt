package com.xanyme.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.SourceDomain
import com.xanyme.app.data.SourceHealth
import com.xanyme.app.data.SourceRateGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.xanyme.app.ui.components.tvFocus

/**
 * TV text-field OK key (row 324, same pattern as the
 * Manage search / Add Repo fields): focus alone never
 * opens the keyboard, OK/Enter starts editing and the
 * matching KeyUp is consumed so the release cannot
 * fall through. Without this the domain/mirror field
 * on TV could be focused but never typed into.
 */
private fun Modifier.tvSettingsFieldOkKey(
    editing: Boolean,
    onStartEditing: () -> Unit
): Modifier = onPreviewKeyEvent { event ->
    val ok = event.key == Key.DirectionCenter ||
        event.key == Key.Enter ||
        event.key == Key.NumPadEnter
    when {
        !ok -> false
        event.type == KeyEventType.KeyDown &&
            !editing -> {
            onStartEditing()
            true
        }
        event.type == KeyEventType.KeyUp -> true
        else -> false
    }
}

/**
 * Generic per-source settings (1.22.37): every
 * ConfigurableAnimeSource gets its OWN preference screen
 * rendered in app UI — preferred audio/server/quality and
 * whatever else the source declares — instead of the old
 * reset-only door. Values persist in the source's own
 * "source_<id>" preferences, the same file the extension
 * reads. A source whose setup crashes says so plainly;
 * Reset stays available either way.
 */
@Composable
fun SourceSettingsPanel(
    sourceId: Long,
    isTv: Boolean,
    isOurs: Boolean = false
) {
    val context = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    val prefs = remember(sourceId, refresh) {
        runCatching {
            val source = LoadedExtensions.all()
                .firstOrNull { it.id == sourceId }
                as? eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
                ?: return@runCatching emptyList<androidx.preference.Preference>()
            val manager = androidx.preference.PreferenceManager(context)
            manager.sharedPreferencesName = "source_$sourceId"
            val screen = manager.createPreferenceScreen(context)
            source.setupPreferenceScreen(screen)
            val out = mutableListOf<androidx.preference.Preference>()
            fun walk(group: androidx.preference.PreferenceGroup) {
                for (i in 0 until group.preferenceCount) {
                    val p = group.getPreference(i)
                    if (p is androidx.preference.PreferenceGroup) {
                        if (!p.title.isNullOrBlank()) out += p
                        walk(p)
                    } else {
                        out += p
                    }
                }
            }
            walk(screen)
            out.filter { it.isVisible }
        }.getOrElse { emptyList() }
    }
    Column(
        modifier = Modifier
            .heightIn(max = if (isTv) 420.dp else 480.dp)
            .verticalScroll(rememberScrollState())
    ) {
        SourceDomainSection(
            sourceId = sourceId,
            isTv = isTv,
            isOurs = isOurs,
            declaredPrefs = prefs,
            onChanged = { refresh++ }
        )
        if (prefs.isEmpty()) {
            Text(
                "This source declares no settings of its own. " +
                    "Reset below clears any saved choices.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp
            )
        }
        for (pref in prefs) {
            when (pref) {
                is androidx.preference.PreferenceCategory -> {
                    Text(
                        pref.title?.toString().orEmpty().uppercase(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp)
                    )
                }
                is androidx.preference.ListPreference -> {
                    val entries = pref.entries?.map { it.toString() }
                        ?: emptyList()
                    val values = pref.entryValues?.map { it.toString() }
                        ?: emptyList()
                    val currentIdx = values.indexOf(pref.value)
                        .takeIf { it >= 0 } ?: 0
                    SettingRow(
                        title = pref.title?.toString().orEmpty(),
                        value = entries.getOrNull(currentIdx)
                            ?: pref.value.orEmpty(),
                        summary = pref.summary?.toString(),
                        isTv = isTv
                    ) {
                        if (values.isNotEmpty()) {
                            val next = (currentIdx + 1) % values.size
                            runCatching { pref.value = values[next] }
                            refresh++
                        }
                    }
                }
                is androidx.preference.MultiSelectListPreference -> {
                    val entries = pref.entries?.map { it.toString() }
                        ?: emptyList()
                    val values = pref.entryValues?.map { it.toString() }
                        ?: emptyList()
                    val chosen = pref.values ?: emptySet()
                    Text(
                        pref.title?.toString().orEmpty(),
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                    entries.forEachIndexed { i, entry ->
                        val v = values.getOrNull(i) ?: return@forEachIndexed
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .tvFocus(isTv, RoundedCornerShape(12.dp))
                                .clickable {
                                    runCatching {
                                        pref.values = if (v in chosen) {
                                            chosen - v
                                        } else {
                                            chosen + v
                                        }
                                    }
                                    refresh++
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(
                                if (v in chosen) "✓ $entry" else entry,
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 14.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                is androidx.preference.SwitchPreferenceCompat -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .padding(vertical = 6.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                pref.title?.toString().orEmpty(),
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            pref.summary?.toString()
                                ?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        it,
                                        color = MaterialTheme
                                            .colorScheme.onSurfaceVariant,
                                        fontSize = 13.sp
                                    )
                                }
                        }
                        Switch(
                            checked = pref.isChecked,
                            onCheckedChange = { on ->
                                runCatching { pref.isChecked = on }
                                refresh++
                            },
                            modifier = Modifier.tvFocus(
                                isTv, RoundedCornerShape(12.dp)
                            )
                        )
                    }
                }
                is androidx.preference.CheckBoxPreference -> {
                    SettingRow(
                        title = pref.title?.toString().orEmpty(),
                        value = if (pref.isChecked) "On" else "Off",
                        summary = pref.summary?.toString(),
                        isTv = isTv
                    ) {
                        runCatching { pref.isChecked = !pref.isChecked }
                        refresh++
                    }
                }
                is androidx.preference.EditTextPreference -> {
                    var text by remember(pref.key, refresh) {
                        mutableStateOf(pref.text.orEmpty())
                    }
                    var editing by remember(pref.key) {
                        mutableStateOf(false)
                    }
                    val keyboard =
                        LocalSoftwareKeyboardController.current
                    LaunchedEffect(isTv, editing) {
                        if (isTv && editing) keyboard?.show()
                    }
                    Text(
                        pref.title?.toString().orEmpty(),
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = {
                            text = it
                            runCatching { pref.text = it }
                        },
                        readOnly = isTv && !editing,
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                            .tvFocus(
                                isTv, RoundedCornerShape(12.dp)
                            )
                            .onFocusChanged { state ->
                                if (!state.isFocused && isTv) {
                                    editing = false
                                }
                            }
                            .then(
                                if (isTv) {
                                    Modifier
                                        .tvSettingsFieldOkKey(
                                            editing
                                        ) { editing = true }
                                } else {
                                    Modifier
                                }
                            )
                    )
                }
                else -> {
                    if (!pref.title.isNullOrBlank()) {
                        SettingRow(
                            title = pref.title.toString(),
                            value = "",
                            summary = pref.summary?.toString(),
                            isTv = isTv
                        ) {
                            runCatching {
                                pref.onPreferenceClickListener
                                    ?.onPreferenceClick(pref)
                            }
                            refresh++
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun SettingRow(
    title: String,
    value: String,
    summary: String?,
    isTv: Boolean,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .tvFocus(isTv, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            summary?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
        }
        if (value.isNotBlank()) {
            Text(
                value,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}


/**
 * Universal domain / mirror / clone for ANY source
 * (row 333, phone + TV): declared / main / mirrors /
 * removed old, staged Test through the ACTUAL source
 * (catalog/search -> details/episodes -> servers, host
 * audit naming website AND API hosts actually called),
 * Save as mirror / Set as main / Clone (delete clone =
 * revert) / Open new site / Unlock new site / Remove
 * old / Remove mirror / Restore source default.
 * AniChan gate: website+API share one baseUrl, servers
 * may need a watch session earned by playing once on
 * the new origin — Test says so plainly and never
 * claims stream success from a saved mirror.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceDomainSection(
    sourceId: Long,
    isTv: Boolean,
    isOurs: Boolean,
    declaredPrefs: List<androidx.preference.Preference>,
    onChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val source = remember(sourceId) {
        LoadedExtensions.all().firstOrNull { it.id == sourceId }
    }
    val declaredBase = remember(sourceId) {
        (source as? eu.kanade.tachiyomi.animesource.online
            .AnimeHttpSource)?.baseUrl
    }
    val domainPref = declaredPrefs.firstOrNull { pref ->
        (pref is androidx.preference.EditTextPreference ||
            pref is androidx.preference.ListPreference) &&
            SourceDomain.isDomainPreference(
                pref.key, pref.title?.toString()
            )
    }
    val tier = SourceDomain.tier(domainPref != null)
    var profile by remember(sourceId) {
        mutableStateOf(
            SourceDomain.profileFor(context, sourceId)
                .let {
                    if (it.declaredBase.isNullOrBlank()) {
                        it.copy(declaredBase = declaredBase)
                    } else {
                        it
                    }
                }
        )
    }
    var text by remember(sourceId) {
        mutableStateOf(
            profile.mainBase
                ?: profile.mirrors.firstOrNull().orEmpty()
        )
    }
    var note by remember(sourceId) {
        mutableStateOf<String?>(null)
    }
    var testing by remember(sourceId) {
        mutableStateOf(false)
    }
    var suggestedMappings by remember(sourceId) {
        mutableStateOf<Map<String, String>>(emptyMap())
    }
    var confirmMappings by remember(sourceId) {
        mutableStateOf(false)
    }
    var mirrorEditing by remember(sourceId) {
        mutableStateOf(false)
    }
    val mirrorKeyboard =
        LocalSoftwareKeyboardController.current
    LaunchedEffect(isTv, mirrorEditing) {
        if (isTv && mirrorEditing) mirrorKeyboard?.show()
    }
    val openRequester = remember {
        androidx.compose.ui.focus.FocusRequester()
    }

    fun clearStale(vararg hosts: String?) {
        val jar = runCatching {
            eu.kanade.tachiyomi.network.NetworkHelper
                .get().cookieJar
        }.getOrNull()
        hosts.filterNotNull().distinct().forEach { host ->
            runCatching { jar?.clearForHost(host) }
        }
        SourceRateGate.clearBreakers(sourceId)
        SourceHealth.remove(sourceId)
    }

    fun reloadSource() {
        // Seanime: close session so userConfig + fetch
        // reload on the new domain. Extension rewrite
        // road reads the profile live per request; a
        // native-preference source that cached its old
        // baseUrl needs an app restart — said plainly.
        (source as? com.xanyme.app.data.SeanimeSource)
            ?.closeSession()
    }

    /** Write native domain preference in its own format
     *  and read it back. List-only sources that do not
     *  list the typed domain return false (honest). */
    fun writeNative(mirror: String): Boolean {
        return when (val pref = domainPref) {
            is androidx.preference.EditTextPreference -> {
                val before = pref.text.orEmpty()
                val formatted = when {
                    before.isBlank() -> mirror
                    before.contains("://") -> mirror
                    else -> SourceDomain.hostOf(mirror)
                        ?: mirror
                }
                runCatching { pref.text = formatted }
                    .isSuccess &&
                    pref.text == formatted
            }
            is androidx.preference.ListPreference -> {
                val values = pref.entryValues
                    ?.map { it.toString() }.orEmpty()
                val match = values.firstOrNull {
                    SourceDomain.normalizeMirror(it) == mirror
                } ?: return false
                runCatching { pref.value = match }
                    .isSuccess && pref.value == match
            }
            else -> true
        }
    }

    fun nativeBeforeValue(): String? = when (val pref = domainPref) {
        is androidx.preference.EditTextPreference -> pref.text
        is androidx.preference.ListPreference -> pref.value
        else -> null
    }

    fun restoreNative(value: String?) {
        when (val pref = domainPref) {
            is androidx.preference.EditTextPreference ->
                runCatching { pref.text = value.orEmpty() }
            is androidx.preference.ListPreference ->
                runCatching {
                    if (value == null) {
                        pref.key?.let { key ->
                            context.getSharedPreferences(
                                "source_$sourceId",
                                android.content.Context.MODE_PRIVATE
                            ).edit().remove(key).apply()
                        }
                    } else {
                        pref.value = value
                    }
                }
            else -> Unit
        }
    }

    fun applyProfile(
        next: SourceDomain.Profile,
        successNote: String,
        nativeMirror: String? = next.mainBase
            ?: next.mirrors.firstOrNull()
    ) {
        val beforeProfile = profile
        val beforeNative = nativeBeforeValue()
        if (nativeMirror != null && domainPref != null &&
            !writeNative(nativeMirror)
        ) {
            note = "This source only allows its own " +
                "listed domains — pick one in its " +
                "settings below, or the typed domain " +
                "cannot be saved into it."
            return
        }
        val toSave = next.copy(
            declaredBase = next.declaredBase
                ?: declaredBase,
            nativeKey = domainPref?.key,
            nativeBefore = beforeNative
        )
        runCatching {
            SourceDomain.saveProfile(context, sourceId, toSave)
        }.onFailure {
            // Rollback snapshot on failure.
            restoreNative(beforeNative)
            runCatching {
                SourceDomain.saveProfile(
                    context, sourceId, beforeProfile
                )
            }
            note = "Saving failed — previous domain " +
                "settings were restored."
            return
        }
        profile = toSave
        // Old-host cookies cleared only when old removed;
        // new-domain clearance/session is PRESERVED.
        if (toSave.removedHosts.isNotEmpty()) {
            clearStale(
                *toSave.removedHosts.toTypedArray()
            )
        } else {
            SourceRateGate.clearBreakers(sourceId)
            SourceHealth.remove(sourceId)
        }
        reloadSource()
        note = successNote
        onChanged()
        if (isTv) {
            runCatching { openRequester.requestFocus() }
        }
    }

    Text(
        "SITE DOMAIN",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
    )
    Text(
        "Main now: " + (profile.mainBase
            ?: profile.mirrors.firstOrNull()
            ?: declaredBase ?: "not stated by this source"),
        color = MaterialTheme.colorScheme.onBackground,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold
    )
    Text(
        "Source default: " + (profile.declaredBase
            ?: declaredBase ?: "not stated") +
            if (profile.removedHosts.isNotEmpty()) {
                " (old removed: " +
                    profile.removedHosts.joinToString() + ")"
            } else {
                ""
            },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.5.sp,
        modifier = Modifier.padding(top = 2.dp)
    )
    if (profile.mirrors.isNotEmpty()) {
        Text(
            "Mirrors: " + profile.mirrors.joinToString(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.5.sp,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
    Text(
        SourceDomain.tierWords(tier, isOurs),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
    )
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; note = null },
        readOnly = isTv && !mirrorEditing,
        singleLine = true,
        label = { Text("New site address") },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
            .tvFocus(isTv, RoundedCornerShape(12.dp))
            .onFocusChanged { state ->
                if (!state.isFocused && isTv) {
                    mirrorEditing = false
                }
            }
            .then(
                if (isTv) {
                    Modifier.tvSettingsFieldOkKey(
                        mirrorEditing
                    ) { mirrorEditing = true }
                } else {
                    Modifier
                }
            )
    )
    note?.let {
        Text(
            it,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.5.sp,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
    if (suggestedMappings.isNotEmpty()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .tvFocus(isTv, RoundedCornerShape(12.dp))
                .clickable { confirmMappings = !confirmMappings }
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Text(
                (if (confirmMappings) "✓ " else "") +
                    "Also move API host: " +
                    suggestedMappings.entries.joinToString {
                        "${it.key} → ${it.value}"
                    },
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 13.5.sp,
                modifier = Modifier.weight(1f)
            )
        }
    }

    @Composable
    fun DomainButton(
        label: String,
        primary: Boolean = false,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        if (primary) {
            Button(
                onClick = onClick,
                shape = RoundedCornerShape(12.dp),
                modifier = modifier.tvFocus(
                    isTv, RoundedCornerShape(12.dp)
                )
            ) { Text(label) }
        } else {
            OutlinedButton(
                onClick = onClick,
                shape = RoundedCornerShape(12.dp),
                modifier = modifier.tvFocus(
                    isTv, RoundedCornerShape(12.dp)
                )
            ) { Text(label) }
        }
    }

    // Test: staged, actual source, temporary profile.
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DomainButton(
            if (testing) "Testing…" else "Test new site"
        ) {
            val mirror = SourceDomain.normalizeMirror(text)
            if (mirror == null) {
                note = "That is not a usable site " +
                    "address. Use https:// followed " +
                    "by the new site's address."
                return@DomainButton
            }
            if (testing) return@DomainButton
            val src = source
            if (src == null) {
                note = "Source is not loaded yet."
                return@DomainButton
            }
            testing = true
            note = "Testing through the actual source…"
            scope.launch {
                val verdict = withContext(Dispatchers.IO) {
                    stagedDomainTest(
                        context, src, sourceId,
                        declaredBase, mirror,
                        if (confirmMappings) {
                            suggestedMappings
                        } else {
                            emptyMap()
                        }
                    )
                }
                testing = false
                note = verdict.first
                if (verdict.second.isNotEmpty()) {
                    suggestedMappings = verdict.second
                }
            }
        }
        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
        DomainButton("Open new site", modifier = Modifier
            .then(
                if (isTv) {
                    Modifier.focusRequester(openRequester)
                } else {
                    Modifier
                }
            )) {
            val mirror = SourceDomain.normalizeMirror(text)
                ?: profile.effectiveBase
            val src = source
            if (mirror == null || src == null ||
                !com.xanyme.app.data.SourceWebUnlock
                    .requestSite(src, mirror)
            ) {
                note = "No new site address to open yet."
            } else {
                note = "Opening the new site — play an " +
                    "episode there once if it asks for " +
                    "its check/session, then Test again."
            }
        }
        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
        DomainButton("Unlock new site") {
            val mirror = SourceDomain.normalizeMirror(text)
                ?: profile.effectiveBase
            val src = source
            if (mirror == null || src == null ||
                !com.xanyme.app.data.SourceWebUnlock
                    .requestSite(src, mirror)
            ) {
                note = "No new site address to unlock yet."
            }
        }
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DomainButton("Set as main", primary = true) {
            val mirror = SourceDomain.normalizeMirror(text)
            if (mirror == null) {
                note = "Type the new site address first."
                return@DomainButton
            }
            if (SourceDomain.hostOf(declaredBase) == null &&
                domainPref == null
            ) {
                note = "This source has not stated its " +
                    "site address yet, so a domain " +
                    "change cannot be set. Open the " +
                    "source once, then try again."
                return@DomainButton
            }
            applyProfile(
                profile.copy(
                    mainBase = mirror,
                    mode = SourceDomain.Mode.MAIN,
                    hostMappings = if (confirmMappings) {
                        profile.hostMappings +
                            suggestedMappings
                    } else {
                        profile.hostMappings
                    }
                ),
                "Main site is now $mirror. Open new " +
                    "site to check it, or Unlock if it " +
                    "shows a check."
            )
        }
        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
        DomainButton("Save as mirror") {
            val mirror = SourceDomain.normalizeMirror(text)
            if (mirror == null) {
                note = "Type the new site address first."
                return@DomainButton
            }
            applyProfile(
                profile.copy(
                    mirrors = (listOf(mirror) +
                        profile.mirrors).distinct().take(5),
                    mode = if (profile.mainBase == null) {
                        SourceDomain.Mode.MIRROR
                    } else {
                        profile.mode
                    },
                    hostMappings = if (confirmMappings) {
                        profile.hostMappings +
                            suggestedMappings
                    } else {
                        profile.hostMappings
                    }
                ),
                "Mirror saved: $mirror",
                nativeMirror = null
            )
        }
        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
        DomainButton("Clone to new domain") {
            val mirror = SourceDomain.normalizeMirror(text)
            if (mirror == null) {
                note = "Type the new site address first."
                return@DomainButton
            }
            // Clone: original profile snapshot kept;
            // delete clone (Restore) = full revert.
            applyProfile(
                profile.copy(
                    mainBase = mirror,
                    mode = SourceDomain.Mode.CLONE,
                    previousEncoded = SourceDomain
                        .encodeProfile(profile),
                    hostMappings = if (confirmMappings) {
                        profile.hostMappings +
                            suggestedMappings
                    } else {
                        profile.hostMappings
                    }
                ),
                "Clone active on $mirror. Original " +
                    "settings untouched — Restore " +
                    "deletes the clone and reverts."
            )
        }
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DomainButton("Remove old") {
            val oldHost = SourceDomain.hostOf(
                profile.declaredBase ?: declaredBase
            )
            if (oldHost == null) {
                note = "No old domain stated."
                return@DomainButton
            }
            applyProfile(
                profile.copy(
                    removedHosts = profile.removedHosts +
                        oldHost.removePrefix("www.")
                ),
                "Old domain $oldHost removed — it " +
                    "will not be tried again. Restore " +
                    "source default brings it back.",
                nativeMirror = null
            )
        }
        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
        DomainButton("Remove mirror") {
            val mirror = SourceDomain.normalizeMirror(text)
                ?: profile.mirrors.firstOrNull()
            if (mirror == null) {
                note = "No mirror saved."
                return@DomainButton
            }
            applyProfile(
                profile.copy(
                    mirrors = profile.mirrors - mirror,
                    mainBase = if (profile.mainBase ==
                        mirror
                    ) {
                        null
                    } else {
                        profile.mainBase
                    }
                ),
                "Mirror removed: $mirror",
                nativeMirror = null
            )
        }
        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
        DomainButton("Restore source default") {
            val previous = profile.previousEncoded
                ?.let { SourceDomain.decodeProfile(it) }
            restoreNative(profile.nativeBefore)
            if (previous != null &&
                profile.mode == SourceDomain.Mode.CLONE
            ) {
                // Delete clone = revert to snapshot.
                SourceDomain.saveProfile(
                    context, sourceId, previous
                )
                profile = previous
            } else {
                SourceDomain.clearProfile(context, sourceId)
                profile = SourceDomain.Profile(
                    declaredBase = declaredBase
                )
            }
            text = ""
            suggestedMappings = emptyMap()
            confirmMappings = false
            clearStale(
                SourceDomain.hostOf(declaredBase)
            )
            reloadSource()
            note = "Restored to the source default. " +
                "All domain changes reverted."
            onChanged()
        }
    }
    Spacer(modifier = Modifier.height(10.dp))
}

/**
 * Staged Test through the actual source with a
 * temporary profile (never persisted): site -> catalog/
 * search -> details/episodes -> servers, host audit,
 * plain verdict. Bounded, slow, stop on 429. Returns
 * verdict + suggested API host mappings from audit.
 */
private suspend fun stagedDomainTest(
    context: android.content.Context,
    source: eu.kanade.tachiyomi.animesource.AnimeCatalogueSource,
    sourceId: Long,
    declaredBase: String?,
    mirror: String,
    confirmedMappings: Map<String, String>
): Pair<String, Map<String, String>> {
    val testProfile = SourceDomain.Profile(
        declaredBase = declaredBase,
        mainBase = mirror,
        hostMappings = confirmedMappings,
        mode = SourceDomain.Mode.MAIN
    )
    SourceDomain.setTestProfile(sourceId, testProfile)
    SourceDomain.beginAudit(sourceId)
    SourceDomain.clearRedirectNotes(sourceId)
    var siteAnswered = false
    var catalogOk = false
    var episodesOk: Boolean? = null
    var serversOk: Boolean? = null
    var serversError: String? = null
    var rateLimited = false
    try {
        // Stage 1: site answers (one bounded request).
        siteAnswered = runCatching {
            val client = okhttp3.OkHttpClient.Builder()
                .connectTimeout(
                    8, java.util.concurrent.TimeUnit.SECONDS
                )
                .readTimeout(
                    8, java.util.concurrent.TimeUnit.SECONDS
                )
                .callTimeout(
                    10, java.util.concurrent.TimeUnit.SECONDS
                )
                .followRedirects(false)
                .followSslRedirects(false)
                .apply {
                    runCatching {
                        eu.kanade.tachiyomi.network
                            .NetworkHelper.get().dns
                    }.getOrNull()?.let { dns(it) }
                }
                .build()
            val req = okhttp3.Request.Builder().url(mirror)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 429) rateLimited = true
                resp.code in 200..499
            }
        }.getOrDefault(false)
        if (rateLimited) {
            return SourceDomain.stagedVerdict(
                siteAnswered, false, null, null, null,
                true, false, false
            ) to emptyMap()
        }
        // Stage 2: actual source catalog/search.
        val page = runCatching {
            kotlinx.coroutines.withTimeout(45_000) {
                val popular = if (source.supportsLatest) {
                    runCatching {
                        source.getPopularAnime(1)
                    }.getOrNull()
                } else {
                    null
                }
                if (popular?.animes?.isNotEmpty() == true) {
                    popular
                } else {
                    source.getSearchAnime(
                        1, "demon",
                        eu.kanade.tachiyomi.animesource
                            .model.AnimeFilterList()
                    )
                }
            }
        }.getOrNull()
        val first = page?.animes?.firstOrNull()
        catalogOk = first != null
        if (first != null) {
            // Stage 3: details/episodes.
            val episodes = runCatching {
                kotlinx.coroutines.withTimeout(45_000) {
                    source.getEpisodeList(first)
                }
            }.getOrNull()
            episodesOk = !episodes.isNullOrEmpty()
            val episode = episodes?.firstOrNull()
            if (episode != null) {
                // Stage 4: servers only, no playback.
                val hosters = runCatching {
                    kotlinx.coroutines.withTimeout(60_000) {
                        source.getHosterList(episode)
                    }
                }
                serversOk = hosters.getOrNull()
                    ?.isNotEmpty() == true
                serversError = hosters.exceptionOrNull()
                    ?.let {
                        it.message ?: it.javaClass.simpleName
                    }
                if (serversError?.contains("429") == true) {
                    rateLimited = true
                }
            }
        }
    } finally {
        SourceDomain.setTestProfile(sourceId, null)
    }
    val hosts = SourceDomain.auditHosts(sourceId)
    SourceDomain.endAudit(sourceId)
    val oldHost = SourceDomain.hostOf(declaredBase)
        ?.removePrefix("www.")
    val newHost = SourceDomain.hostOf(mirror)
        ?.removePrefix("www.")
    val stillOldApi = hosts.any { h ->
        oldHost != null && h != oldHost &&
            h.endsWith(".$oldHost")
    }
    val redirectOld = SourceDomain
        .redirectsToRemoved(sourceId).isNotEmpty()
    val verdict = SourceDomain.stagedVerdict(
        siteAnswered, catalogOk, episodesOk, serversOk,
        serversError, rateLimited, redirectOld, stillOldApi
    )
    val hostLine = if (hosts.isEmpty()) {
        ""
    } else {
        "\nHosts called: " + hosts.sorted()
            .joinToString(", ") +
            " (website: ${newHost ?: "?"})"
    }
    val suggestions = SourceDomain.suggestHostMappings(
        declaredBase, mirror, hosts
    )
    return (verdict + hostLine) to suggestions
}
