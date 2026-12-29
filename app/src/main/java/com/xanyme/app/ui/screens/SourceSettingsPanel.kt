package com.xanyme.app.ui.screens

import androidx.compose.foundation.background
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
import kotlinx.coroutines.delay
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
 * Unlock return snapshot (Patch 4): the settings
 * dialog is UNMOUNTED while the full-screen Unlock
 * surface is up (no ghost overlap), so its scroll,
 * typed address and focused row would be lost on
 * remount. Open site / Unlock site snapshot them
 * here before asking; the remounted panel restores
 * scroll + text and puts focus back on the SAME row
 * (TV D-pad and phone alike), then clears it. One
 * snapshot, newest wins; a different source's
 * settings never inherits it.
 */
internal object SourceSettingsReturn {
    data class Snapshot(
        val sourceId: Long,
        val label: String,
        val text: String,
        val scroll: Int
    )

    var snapshot: Snapshot? = null

    fun forSource(sourceId: Long): Snapshot? =
        snapshot?.takeIf { it.sourceId == sourceId }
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
// ===== File map =====
// 1. SourceSettingsPanel: generic native prefs UI
// 2. SourceDomainSection: Beta domain (Now/Test/
//    Set main/Save mirror/Clone/Remove/Restore)
// 3. stagedDomainTest: staged Test through the
//    actual source + audit evidence for Clone
// Split candidate: domain section + staged test
// into their own file. Not split in Patch 4.
@Composable
fun SourceSettingsPanel(
    sourceId: Long,
    isTv: Boolean,
    isOurs: Boolean = false
) {
    val context = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    // Patch 5 sweep: native preference writes were
    // runCatching-swallowed — a refused write changed
    // nothing on screen and said nothing. Failures and
    // no-action rows say so here, at the tap point.
    var prefNote by remember(sourceId) {
        mutableStateOf<String?>(null)
    }
    var setupFailed by remember(sourceId) {
        mutableStateOf(false)
    }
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
            setupFailed = false
            out.filter { it.isVisible }
        }.getOrElse {
            // A crashing setup said "declares no
            // settings" before — that was not true.
            setupFailed = true
            emptyList()
        }
    }
    // Unlock return (Patch 4): same scroll place the
    // viewer left, restored on the dialog's remount.
    val returnSnapshot = remember(sourceId) {
        SourceSettingsReturn.forSource(sourceId)
    }
    val scrollState = rememberScrollState(
        initial = returnSnapshot?.scroll ?: 0
    )
    Column(
        modifier = Modifier
            // Fixed height (Patch 4): the dialog
            // never resizes when a result note or a
            // mirror row appears — content scrolls
            // inside, no ghost/resize at the tap.
            .height(if (isTv) 420.dp else 480.dp)
            .verticalScroll(scrollState)
    ) {
        SourceDomainSection(
            sourceId = sourceId,
            isTv = isTv,
            isOurs = isOurs,
            declaredPrefs = prefs,
            onChanged = { refresh++ },
            returnLabel = returnSnapshot?.label,
            returnText = returnSnapshot?.text,
            onOpenUnlock = { label, text ->
                SourceSettingsReturn.snapshot =
                    SourceSettingsReturn.Snapshot(
                        sourceId = sourceId,
                        label = label,
                        text = text,
                        scroll = scrollState.value
                    )
            }
        )
        prefNote?.let { note ->
            Text(
                note,
                color = MaterialTheme.colorScheme.error,
                fontSize = 13.5.sp,
                modifier = Modifier.padding(
                    top = 8.dp, bottom = 4.dp
                )
            )
        }
        if (prefs.isEmpty()) {
            Text(
                if (setupFailed) {
                    "This source's own settings couldn't " +
                        "open. The site domain above " +
                        "still works, and Reset below " +
                        "clears any saved choices."
                } else {
                    "This source declares no settings " +
                        "of its own. Reset below " +
                        "clears any saved choices."
                },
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
                        if (values.isEmpty()) {
                            prefNote = "This setting has " +
                                "no choices to pick from."
                        } else {
                            val next = (currentIdx + 1) % values.size
                            val ok = runCatching {
                                pref.value = values[next]
                            }.isSuccess &&
                                pref.value == values[next]
                            prefNote = if (ok) null else
                                "That choice couldn't be " +
                                    "saved for this source."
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
                                    val wanted = if (v in chosen) {
                                        chosen - v
                                    } else {
                                        chosen + v
                                    }
                                    val ok = runCatching {
                                        pref.values = wanted
                                    }.isSuccess &&
                                        pref.values == wanted
                                    prefNote = if (ok) null else
                                        "That choice couldn't " +
                                            "be saved for " +
                                            "this source."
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
                        com.xanyme.app.ui.theme.MotionSwitch(
                            checked = pref.isChecked,
                            onCheckedChange = { on ->
                                val ok = runCatching {
                                    pref.isChecked = on
                                }.isSuccess &&
                                    pref.isChecked == on
                                prefNote = if (ok) null else
                                    "That switch couldn't " +
                                        "be saved for " +
                                        "this source."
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
                        val wanted = !pref.isChecked
                        val ok = runCatching {
                            pref.isChecked = wanted
                        }.isSuccess &&
                            pref.isChecked == wanted
                        prefNote = if (ok) null else
                            "That choice couldn't be " +
                                "saved for this source."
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
                            val listener =
                                pref.onPreferenceClickListener
                            if (listener == null) {
                                prefNote = "This row is " +
                                    "information only — " +
                                    "the source gives it " +
                                    "no action."
                            } else {
                                val ok = runCatching {
                                    listener
                                        .onPreferenceClick(pref)
                                }.isSuccess
                                prefNote = if (ok) null else
                                    "That action couldn't " +
                                        "run for this source."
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
    onChanged: () -> Unit,
    returnLabel: String? = null,
    returnText: String? = null,
    onOpenUnlock: (String, String) -> Unit =
        { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val source = remember(sourceId) {
        LoadedExtensions.all().firstOrNull { it.id == sourceId }
    }
    // Type FIRST (row 339 replacement-4 P1):
    // SeanimeSource extends AnimeHttpSource and its
    // baseUrl getter is the EFFECTIVE main/mirror,
    // so reading baseUrl here showed a blank-stated
    // Seanime source's new domain as its declared
    // old domain and poisoned profile state,
    // applyProfile saves, display/prefill, the
    // Clone/Save-mirror guards, reopened Tests and
    // Remove old. Seanime reads statedBaseUrl only
    // — baseUrl is not even read for it.
    val declaredBase = remember(sourceId) {
        val seanime = source as?
            com.xanyme.app.data.SeanimeSource
        SourceDomain.panelDeclaredBase(
            isSeanime = seanime != null,
            statedBaseUrl = seanime?.statedBaseUrl,
            httpBaseUrl = if (seanime != null) {
                null
            } else {
                (source as? eu.kanade.tachiyomi
                    .animesource.online
                    .AnimeHttpSource)?.baseUrl
            }
        )
    }
    // ===== Native domain-pref scoring =====
    // Scored choice (Patch 4): every candidate's
    // values must parse as site hosts; server/
    // quality/image prefs are rejected; bare
    // url/host keys count only corroborated. The
    // native file is the source's own
    // "source_<id>" contract — twin copies park/
    // restore it per identity (Patch 3), so a
    // twin never inherits this copy's domain.
    val storedNative = remember(sourceId, declaredPrefs) {
        runCatching {
            context.getSharedPreferences(
                "source_$sourceId",
                android.content.Context.MODE_PRIVATE
            ).all
        }.getOrDefault(emptyMap())
    }
    val domainPref = run {
        val candidates = declaredPrefs.mapNotNull { pref ->
            when (pref) {
                is androidx.preference.ListPreference ->
                    SourceDomain.DomainPrefCandidate(
                        key = pref.key,
                        title = pref.title?.toString(),
                        currentValue = storedNative[pref.key]
                            as? String ?: pref.value,
                        values = pref.entryValues
                            ?.map { it.toString() }
                            .orEmpty(),
                        isList = true
                    ) to pref
                is androidx.preference
                    .EditTextPreference ->
                    SourceDomain.DomainPrefCandidate(
                        key = pref.key,
                        title = pref.title?.toString(),
                        currentValue = storedNative[pref.key]
                            as? String ?: pref.text,
                        values = listOfNotNull(
                            storedNative[pref.key]
                                as? String ?: pref.text
                        ),
                        isList = false
                    ) to pref
                else -> null
            }
        }
        val chosen = SourceDomain.chooseDomainPref(
            candidates.map { it.first }
        )
        candidates.firstOrNull {
            it.first == chosen
        }?.second
    }
    val nativeCurrent = when (val pref = domainPref) {
        is androidx.preference.ListPreference ->
            storedNative[pref.key] as? String
                ?: pref.value
        is androidx.preference.EditTextPreference ->
            storedNative[pref.key] as? String
                ?: pref.text
        else -> null
    }
    val tier = SourceDomain.tier(domainPref != null)
    var profile by remember(sourceId) {
        mutableStateOf(
            SourceDomain.profileFor(context, sourceId)
                .let {
                    // Clean an already-poisoned saved
                    // profile on open (replacement-4
                    // P1): a saved declaredBase equal
                    // to the saved main/mirror with no
                    // stated evidence behind it is the
                    // effective domain read back as
                    // "old" — drop it to the stated
                    // base (or unknown), and never let
                    // removed hosts target main/mirror.
                    it.copy(
                        declaredBase = SourceDomain
                            .sanitizedDeclaredBase(
                                it.declaredBase,
                                declaredBase,
                                it.mainBase, it.mirrors
                            ),
                        removedHosts = SourceDomain
                            .sanitizedRemovedHosts(
                                it.removedHosts,
                                it.mainBase, it.mirrors
                            )
                    )
                }
        )
    }
    var text by remember(sourceId) {
        mutableStateOf(
            // The typed address the viewer left for
            // Unlock, restored exactly (Patch 4).
            returnText ?: profile.mainBase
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
    // Last staged Test for THIS typed address:
    // Clone/Set main/Save mirror carry its audit
    // website/API host mappings (Patch 4 — the
    // only road for a placeholder-baseUrl source).
    var lastTest by remember(sourceId) {
        mutableStateOf<DomainTestResult?>(null)
    }
    var testReportCopied by remember(sourceId) {
        mutableStateOf(false)
    }
    val clipboard = androidx.compose.ui.platform
        .LocalClipboardManager.current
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
    val unlockRequester = remember {
        androidx.compose.ui.focus.FocusRequester()
    }
    // Focus restore (Patch 4): back from Unlock
    // (Done or Back/Close), focus lands on the SAME
    // row that opened it — TV D-pad ring and phone
    // alike — never the dialog's Close button. One
    // frame for the dialog window to attach first.
    LaunchedEffect(returnLabel) {
        val label = returnLabel ?: return@LaunchedEffect
        delay(80)
        runCatching {
            when (label) {
                "Open site" ->
                    openRequester.requestFocus()
                else -> unlockRequester.requestFocus()
            }
        }
        SourceSettingsReturn.snapshot = null
    }

    fun clearStale(vararg hosts: String?) {
        val network = runCatching {
            eu.kanade.tachiyomi.network.NetworkHelper.get()
        }.getOrNull()
        val jar = network?.cookieJar
        hosts.filterNotNull().distinct().forEach { host ->
            runCatching { jar?.clearForHost(host) }
            runCatching { network?.clearUnlockUserAgentFor(host) }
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
                val allowed = runCatching {
                    pref.onPreferenceChangeListener
                        ?.onPreferenceChange(pref, formatted)
                        ?: true
                }.getOrDefault(true)
                if (!allowed) return false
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
                val allowed = runCatching {
                    pref.onPreferenceChangeListener
                        ?.onPreferenceChange(pref, match)
                        ?: true
                }.getOrDefault(true)
                if (!allowed) return false
                runCatching { pref.value = match }
                    .isSuccess && pref.value == match
            }
            else -> true
        }
    }

    fun nativeBeforeValue(): String? {
        // Read the STORED value, never the preference
        // object's cached one (final review P2): after
        // a native-null Restore removed the key, the
        // object still cached the mirror, the next
        // apply captured that stale mirror as the
        // "original", and a second Restore wrote the
        // mirror back instead of the source default.
        val pref = domainPref ?: return null
        val key = pref.key ?: return null
        return runCatching {
            context.getSharedPreferences(
                "source_$sourceId",
                android.content.Context.MODE_PRIVATE
            ).getString(key, null)
        }.getOrNull()
    }

    fun restoreNative(value: String?) {
        when (val pref = domainPref) {
            is androidx.preference.EditTextPreference ->
                runCatching {
                    if (value == null) {
                        // No original value was stored:
                        // remove the key so the source's
                        // own default returns, never write
                        // an empty domain into it. Clear
                        // the preference OBJECT too (final
                        // review P2): its cached text kept
                        // the stale mirror alive in memory
                        // after the key was removed.
                        pref.key?.let { key ->
                            context.getSharedPreferences(
                                "source_$sourceId",
                                android.content.Context.MODE_PRIVATE
                            ).edit().remove(key).apply()
                        }
                        pref.setText(null)
                    } else {
                        pref.text = value
                    }
                }
            is androidx.preference.ListPreference ->
                runCatching {
                    if (value == null) {
                        // Same stale-cache clear as the
                        // EditText road above.
                        pref.key?.let { key ->
                            context.getSharedPreferences(
                                "source_$sourceId",
                                android.content.Context.MODE_PRIVATE
                            ).edit().remove(key).apply()
                        }
                        pref.setValue(null)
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
        var fallbackNote = ""
        if (nativeMirror != null && domainPref != null &&
            !writeNative(nativeMirror)
        ) {
            // List-only is a fallback, never a
            // refusal (Patch 4): the typed domain
            // is not in the source's own list, so
            // save the host-rewrite profile instead
            // (nativeMirror=null road) and say so
            // plainly at the tap point. Clone/Set
            // main/Save mirror share this road.
            if (SourceDomain.listOnlyFallback(
                    domainPref is androidx.preference
                        .ListPreference,
                    nativeWriteOk = false
                )
            ) {
                fallbackNote = " This source only " +
                    "lists its own domains, so " +
                    "Xanyme sends its site requests " +
                    "to the new address instead."
            } else {
                note = "Saving into this source's " +
                    "own domain setting failed — " +
                    "nothing was changed."
                return
            }
        }
        // Atomic carry (Patch 3, Miruro seam): the
        // panel snapshot can be stale — catalog/Test
        // observing may have saved a observedBase (or
        // mappings) after this panel opened, and the
        // last Test's audit evidence may live only
        // in the evidence store (panel reopened).
        // Merge fresh stored + evidence into the
        // profile being saved, in ONE saveProfile,
        // so Clone/Set-main/Save-mirror can never
        // persist a profile with no rewrite-from
        // host while Test had just proved one. The
        // Clone snapshot is completed the same way,
        // so Restore cannot lose the observed base.
        val storedFresh =
            SourceDomain.profileFor(context, sourceId)
        val evidenceMirror = next.mainBase
            ?: next.mirrors.firstOrNull()
        val evidence = evidenceMirror?.let { m ->
            lastTest?.takeIf { it.mirror == m }?.let {
                SourceDomain.TestEvidence(
                    it.mirror, it.observedBase,
                    it.auditHosts, 0L
                )
            } ?: SourceDomain.testEvidenceFor(
                sourceId, m
            )
        }
        val merged = if (evidenceMirror != null) {
            SourceDomain.mergeCarriedProfile(
                next, storedFresh, evidence,
                evidenceMirror
            )
        } else {
            next.copy(
                declaredBase = next.declaredBase
                    ?: storedFresh.declaredBase,
                observedBase = next.observedBase
                    ?: storedFresh.observedBase,
                hostMappings =
                    storedFresh.hostMappings +
                        next.hostMappings
            )
        }.let { m ->
            val snapshot = m.previousEncoded
                ?.let { SourceDomain.decodeProfile(it) }
            if (m.mode == SourceDomain.Mode.CLONE &&
                snapshot != null
            ) {
                m.copy(
                    previousEncoded = SourceDomain
                        .encodeProfile(
                            snapshot.copy(
                                declaredBase =
                                    snapshot.declaredBase
                                        ?: storedFresh
                                            .declaredBase,
                                observedBase =
                                    snapshot.observedBase
                                        ?: storedFresh
                                            .observedBase,
                                hostMappings =
                                    storedFresh
                                        .hostMappings +
                                        snapshot
                                            .hostMappings
                            )
                        )
                )
            } else {
                m
            }
        }
        val carriedNote = merged.hostMappings
            .filterKeys {
                it !in profile.hostMappings
            }
            .takeIf { it.isNotEmpty() }
            ?.let {
                " Hosts moving with it: " +
                    it.entries.joinToString {
                        e -> "${e.key} → ${e.value}"
                    } + "."
            }.orEmpty()
        val toSave = merged.copy(
            // Never persist the effective domain as
            // "declared" (replacement-4 P1): vet the
            // declared base against the PREVIOUS
            // main/mirrors it could have been read
            // back from, falling back to the type-
            // first stated base (or unknown). Vetting
            // against the previous effective set, not
            // the next, keeps a genuine declared base
            // when the user moves TO that same host.
            // Removed hosts never target the next
            // main/mirrors either.
            declaredBase = SourceDomain
                .sanitizedDeclaredBase(
                    merged.declaredBase, declaredBase,
                    profile.mainBase, profile.mirrors
                ),
            removedHosts = SourceDomain
                .sanitizedRemovedHosts(
                    next.removedHosts,
                    next.mainBase, next.mirrors
                ),
            nativeKey = domainPref?.key,
            // Preserve the ORIGINAL native value until
            // Restore (reviewer fix): overwriting it on
            // every apply made Restore revert to the
            // last applied domain, not the source's own.
            nativeBefore = profile.nativeBefore
                ?: next.nativeBefore ?: beforeNative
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
        // Old-host cookies/UA cleared when old is removed
        // OR when main moved to a different host; new-domain
        // clearance/session is PRESERVED.
        val prevHost = SourceDomain.hostOf(
            beforeProfile.mainBase ?: beforeProfile.rewriteFromBase ?: declaredBase
        )
        val nextHost = SourceDomain.hostOf(toSave.mainBase)
        val movedHost = prevHost != null && nextHost != null &&
            !SourceDomain.sameSiteHost(prevHost, nextHost)
        val hostsToClear = buildSet {
            addAll(toSave.removedHosts)
            if (movedHost && prevHost != null) add(prevHost)
        }
        if (hostsToClear.isNotEmpty()) {
            clearStale(*hostsToClear.toTypedArray())
        } else {
            SourceRateGate.clearBreakers(sourceId)
            SourceHealth.remove(sourceId)
        }
        reloadSource()
        note = successNote + fallbackNote +
            if ("→" in successNote) "" else carriedNote
        onChanged()
        if (isTv) {
            runCatching { openRequester.requestFocus() }
        }
    }

    /** One guard for Set as main / Save as mirror /
     *  Clone (replacement-4 P1: Clone and Save as
     *  mirror were unguarded, and Set as main read
     *  the poisoned effective declaredBase). Known
     *  old domain = sanitized saved declared, else
     *  the type-first stated base; a native domain
     *  preference is the other road in. */
    fun domainChangeRefused(): Boolean {
        if (SourceDomain.domainChangeAllowed(
                profile.declaredBase ?: declaredBase
                    ?: profile.observedBase,
                domainPref != null,
                // Real evidence only (Miruro inert-main
                // lesson): a Test merely RUNNING is not
                // evidence — it must have observed a
                // base or audit hosts to rewrite from,
                // else the saved main rewrites nothing.
                hasObservedOrAuditMappings =
                    profile.observedBase != null ||
                        lastTest?.let {
                            it.observedBase != null ||
                                it.auditHosts.isNotEmpty()
                        } == true ||
                        SourceDomain.normalizeMirror(text)
                            ?.let {
                                SourceDomain
                                    .testEvidenceFor(
                                        sourceId, it
                                    )
                            }?.let {
                                it.observedBase != null ||
                                    it.auditHosts.isNotEmpty()
                            } == true
            )
        ) {
            return false
        }
        note = "This source has not stated its " +
            "site address yet. Open the source " +
            "once, or Check the new address " +
            "first, then try again."
        return true
    }

    /** Mappings carried into Clone/Set main/Save
     *  mirror: confirmed suggestions plus the
     *  last Test audit for this exact typed
     *  address (website + API hosts). */
    fun carriedMappings(
        mirror: String
    ): Map<String, String> {
        // Last Test in this panel, else the
        // evidence store (panel reopened after
        // Test — Patch 3 atomic carry).
        val evidence = lastTest
            ?.takeIf { it.mirror == mirror }
            ?.let {
                SourceDomain.TestEvidence(
                    it.mirror, it.observedBase,
                    it.auditHosts, 0L
                )
            } ?: SourceDomain.testEvidenceFor(
                sourceId, mirror
            )
        val fromTest = evidence?.let {
            SourceDomain.auditHostMappings(
                SourceDomain.hostOf(
                    it.observedBase
                        ?: profile.observedBase
                        ?: profile.declaredBase
                        ?: declaredBase
                ),
                mirror, it.auditHosts
            )
        }.orEmpty()
        val confirmed = if (confirmMappings) {
            suggestedMappings
        } else {
            emptyMap()
        }
        return fromTest + confirmed
    }

    // ===== Beta page: Now + typed address =====
    // Short neat Beta page (owner 1.22.52: very long,
    // bad UI, endless scroll phone+TV): Beta label,
    // two-line explanation, one current-domain line,
    // comfortable buttons below. All domain logic and
    // honesty under it unchanged.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
    ) {
        Text(
            "Site domain",
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        // Domain changer stays labelled Beta in-app.
        Text(
            "Beta",
            color = MaterialTheme.colorScheme.primary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .padding(start = 8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(
                    MaterialTheme.colorScheme.primary
                        .copy(alpha = 0.16f)
                )
                .padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
    Text(
        "If this site moved, put its new " +
            "address here and check it. It may " +
            "not fix every site.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
        modifier = Modifier.padding(bottom = 6.dp)
    )
    // Now (Patch 4): saved main -> native pref
    // current -> validated declared -> observed
    // catalog/Test website host. Never the
    // placeholder CDN/API host.
    val nowBase = SourceDomain.nowBase(
        profile.mainBase, nativeCurrent,
        profile.declaredBase ?: declaredBase,
        profile.observedBase
    )
    Text(
        "Now: " + (SourceDomain.hostOf(nowBase)
            ?: "not stated by this source") +
            if (profile.mainBase == null &&
                profile.mirrors.isNotEmpty() &&
                profile.removedHosts.isNotEmpty()
            ) {
                " (old removed — mirror used)"
            } else if (profile.mainBase == null &&
                profile.mirrors.isNotEmpty()
            ) {
                " (mirror is fallback only)"
            } else {
                ""
            },
        color = MaterialTheme.colorScheme.onBackground,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold
    )
    val domainDetail = listOfNotNull(
        (profile.declaredBase ?: declaredBase
            ?: profile.observedBase)
            ?.let {
                SourceDomain.hostOf(
                    SourceDomain.validatedSiteBase(it)
                )
            }
            ?.takeIf {
                it != SourceDomain.hostOf(nowBase)
            }
            ?.let { "Default: $it" },
        profile.mirrors.takeIf { it.isNotEmpty() }
            ?.joinToString { m ->
                SourceDomain.hostOf(m) ?: m
            }?.let { "Mirrors: $it" },
        profile.removedHosts.takeIf { it.isNotEmpty() }
            ?.joinToString()
            ?.let { "Old removed: $it" }
    ).joinToString(" · ")
    if (domainDetail.isNotBlank()) {
        Text(
            domainDetail,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
    Text(
        if (domainPref is androidx.preference
                .ListPreference
        ) {
            "This source lists its own domains; a " +
                "typed address is used by Xanyme " +
                "instead."
        } else if (tier == SourceDomain.Tier.NATIVE) {
            if (isOurs) {
                "Our source — saved in the source itself."
            } else {
                "Saved in the source's own domain setting."
            }
        } else {
            "Xanyme sends this source's site requests " +
                "to the new address."
        },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.5.sp,
        modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
    )
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it; note = null
            // Stale API suggestions belong to the old
            // typed address (reviewer fix).
            if (suggestedMappings.isNotEmpty()) {
                suggestedMappings = emptyMap()
                confirmMappings = false
            }
        },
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
    @Composable
    fun DomainButton(
        label: String,
        primary: Boolean = false,
        widthFraction: Float = 0.48f,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        // Comfortable size, balanced rows on phone and TV
        // (compact never small; TV D-pad walks reading order).
        val sized = modifier
            .fillMaxWidth(widthFraction)
            .height(48.dp)
            .tvFocus(isTv, RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium))
        if (primary) {
            Button(
                onClick = onClick,
                shape = RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium),
                modifier = sized
            ) { Text(label, maxLines = 1, softWrap = false) }
        } else {
            OutlinedButton(
                onClick = onClick,
                shape = RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium),
                modifier = sized
            ) { Text(label, maxLines = 1, softWrap = false) }
        }
    }

    // ===== Buttons: Test / Open / Unlock =====
    // Test: staged, actual source, temporary profile.
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DomainButton(
            if (testing) "Checking…" else "Check",
            primary = true,
            widthFraction = 1f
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
            note = "Checking through the actual source…"
            scope.launch {
                val verdict = withContext(Dispatchers.IO) {
                    stagedDomainTest(
                        context, src, sourceId,
                        mirror,
                        if (confirmMappings) {
                            suggestedMappings
                        } else {
                            emptyMap()
                        }
                    )
                }
                testing = false
                note = verdict.verdict
                lastTest = verdict
                testReportCopied = false
                // Observe the website host for Now /
                // Clone (Patch 4), identity-keyed.
                verdict.observedBase?.let { observed ->
                    SourceDomain.observeWebsiteBase(
                        context, sourceId, observed
                    )
                    profile = profile.copy(
                        observedBase = profile.observedBase
                            ?: observed
                    )
                }
                if (verdict.suggestions.isNotEmpty()) {
                    suggestedMappings =
                        verdict.suggestions
                }
            }
        }
        DomainButton("Open site", modifier = Modifier
            .focusRequester(openRequester)) {
            val mirror = SourceDomain.normalizeMirror(text)
                ?: nowBase ?: profile.effectiveBase
            val src = source
            // Snapshot BEFORE asking: the dialog
            // unmounts under the Unlock surface and
            // remounts at this same row/place.
            onOpenUnlock("Open site", text)
            if (mirror == null || src == null ||
                !com.xanyme.app.data.SourceWebUnlock
                    .requestSite(
                        src, mirror,
                        com.xanyme.app.data
                            .SourceWebUnlock
                            .UnlockPurpose.VIEW
                    )
            ) {
                SourceSettingsReturn.snapshot = null
                note = "No new site address to open yet."
            } else {
                note = "Opening the site — play an " +
                    "episode once if it asks, then " +
                    "Check again."
            }
        }
        DomainButton(
            "Unlock site",
            modifier = Modifier
                .focusRequester(unlockRequester)
        ) {
            val mirror = SourceDomain.normalizeMirror(text)
                ?: nowBase ?: profile.effectiveBase
            val src = source
            onOpenUnlock("Unlock site", text)
            if (mirror == null || src == null ||
                !com.xanyme.app.data.SourceWebUnlock
                    .requestSite(src, mirror)
            ) {
                SourceSettingsReturn.snapshot = null
                note = "No new site address to unlock yet."
            }
        }
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DomainButton("Set main", primary = true) {
            val mirror = SourceDomain.normalizeMirror(text)
            if (mirror == null) {
                note = "Type the new site address first."
                return@DomainButton
            }
            if (domainChangeRefused()) {
                return@DomainButton
            }
            applyProfile(
                profile.copy(
                    mainBase = mirror,
                    mode = SourceDomain.Mode.MAIN,
                    hostMappings = profile.hostMappings +
                        carriedMappings(mirror),
                    observedBase = profile.observedBase
                        ?: lastTest
                            ?.takeIf { it.mirror == mirror }
                            ?.observedBase
                ),
                "Main site is now $mirror. Open new " +
                    "site to check it, or Unlock if it " +
                    "shows a check."
            )
        }
        DomainButton("Save mirror") {
            val mirror = SourceDomain.normalizeMirror(text)
            if (mirror == null) {
                note = "Type the new site address first."
                return@DomainButton
            }
            if (domainChangeRefused()) {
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
                    hostMappings = profile.hostMappings +
                        carriedMappings(mirror),
                    observedBase = profile.observedBase
                        ?: lastTest
                            ?.takeIf { it.mirror == mirror }
                            ?.observedBase
                ),
                if (profile.mainBase != null) {
                    "Mirror saved as fallback: $mirror " +
                        "is tried only if the main site " +
                        "does not answer."
                } else if (profile.removedHosts
                        .isNotEmpty()
                ) {
                    "Mirror saved: $mirror is used " +
                        "instead of the removed old " +
                        "domain — the old domain is " +
                        "never tried."
                } else {
                    "Mirror saved as fallback: $mirror " +
                        "is tried only if the source " +
                        "default does not answer. It does " +
                        "not replace the main site — use " +
                        "Set as main for that."
                },
                nativeMirror = null
            )
        }
        DomainButton("Clone") {
            val mirror = SourceDomain.normalizeMirror(text)
            if (mirror == null) {
                note = "Type the new site address first."
                return@DomainButton
            }
            if (domainChangeRefused()) {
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
                    hostMappings = profile.hostMappings +
                        carriedMappings(mirror),
                    observedBase = profile.observedBase
                        ?: lastTest
                            ?.takeIf { it.mirror == mirror }
                            ?.observedBase
                ),
                "Clone active on $mirror. Original " +
                    "settings untouched — Restore " +
                    "deletes the clone and reverts." +
                    if (carriedMappings(mirror)
                            .isNotEmpty()
                    ) {
                        " Website/API hosts from " +
                            "the check " +
                            "move with it: " +
                            carriedMappings(mirror)
                                .entries.joinToString {
                                    "${it.key} → " +
                                        it.value
                                } + "."
                    } else {
                        ""
                    }
            )
        }
    }
    // ===== Result note (reserved, at tap point) =====
    // Result note pinned in reserved space right
    // under the Set main / Save mirror / Clone
    // buttons (Patch 4): every result is visible
    // at the tap point, buttons never jump, and
    // the fixed-height dialog never resizes.
    // Clone is a working feature — its result
    // lands here, never silently above.
    Column(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(top = 8.dp)
    ) {
        note?.let {
            Text(
                it,
                color = MaterialTheme
                    .colorScheme.onSurfaceVariant,
                fontSize = 13.5.sp
            )
        }
        if (suggestedMappings.isNotEmpty()) {
            Row(
                verticalAlignment =
                    Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .tvFocus(
                        isTv, RoundedCornerShape(12.dp)
                    )
                    .clickable {
                        confirmMappings =
                            !confirmMappings
                    }
                    .padding(
                        horizontal = 8.dp,
                        vertical = 8.dp
                    )
            ) {
                Text(
                    (if (confirmMappings) "✓ " else "") +
                        "Also move API host: " +
                        suggestedMappings.entries
                            .joinToString {
                                "${it.key} → ${it.value}"
                            },
                    color = MaterialTheme
                        .colorScheme.onBackground,
                    fontSize = 13.5.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        // Copyable per-call Test report (Patch 3):
        // hosts actually called, old-host calls
        // named, secrets never included.
        lastTest?.let { result ->
            OutlinedButton(
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    clipboard.setText(
                        androidx.compose.ui.text
                            .AnnotatedString(result.report)
                    )
                    testReportCopied = true
                },
                modifier = Modifier
                    .padding(top = 8.dp)
                    .height(44.dp)
                    .tvFocus(
                        isTv, RoundedCornerShape(12.dp)
                    )
            ) {
                Text(
                    if (testReportCopied) {
                        "Report copied"
                    } else {
                        "Copy check report"
                    }
                )
            }
        }
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DomainButton("Remove old") {
            // Never target main/mirror/typed new
            // (replacement-4 P1): the poisoned panel
            // declaredBase WAS the effective new
            // domain, so Remove old removed the site
            // the user had moved to.
            val candidate = profile.declaredBase
                ?: declaredBase ?: profile.observedBase
            val oldHost = SourceDomain.removeOldTarget(
                candidate, profile.mainBase,
                profile.mirrors,
                SourceDomain.normalizeMirror(text)
            )
            if (oldHost == null) {
                note = if (SourceDomain
                        .hostOf(candidate) == null
                ) {
                    "No old domain stated."
                } else {
                    "That is your current main, " +
                        "mirror or new site — Remove " +
                        "old only removes the source's " +
                        "old domain, never the site " +
                        "you are moving to."
                }
                return@DomainButton
            }
            if (profile.mainBase == null &&
                profile.mirrors.isEmpty()
            ) {
                // Remove-old alone used to claim success
                // while changing nothing (reviewer fix).
                note = "Set a main site, save a mirror, " +
                    "or Clone first — removing the old " +
                    "domain alone would leave this " +
                    "source with nowhere to go."
                return@DomainButton
            }
            applyProfile(
                profile.copy(
                    removedHosts = profile.removedHosts +
                        oldHost.removePrefix("www.")
                ),
                "Old domain $oldHost removed — requests " +
                    "to it are blocked or sent to the " +
                    "new domain, never tried as-is. " +
                    "Restore source default brings it back.",
                nativeMirror = null
            )
        }
        if (profile.mirrors.isNotEmpty()) {
        DomainButton("Remove mirror") {
            val mirror = SourceDomain.normalizeMirror(text)
                ?: profile.mirrors.firstOrNull()
            if (mirror == null) {
                note = "No mirror saved."
                return@DomainButton
            }
            // If the source's own domain setting points
            // at the removed mirror, put it back to the
            // original/declared value (reviewer fix) —
            // never leave it aimed at a removed mirror.
            val nativeNow = nativeBeforeValue()
            val nativePointsAtMirror = nativeNow != null &&
                SourceDomain.normalizeMirror(nativeNow) ==
                mirror
            if (nativePointsAtMirror) {
                restoreNative(
                    profile.nativeBefore
                        ?: profile.declaredBase
                        ?: declaredBase
                )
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
        }
        DomainButton("Restore") {
            val previous = profile.previousEncoded
                ?.let { SourceDomain.decodeProfile(it) }
            if (previous != null &&
                profile.mode == SourceDomain.Mode.CLONE
            ) {
                // Delete clone = revert to the snapshot
                // exactly, native preference included:
                // the snapshot's own nativeBefore is the
                // original; if the snapshot had a main,
                // native returns to that main.
                restoreNative(
                    previous.mainBase
                        ?: previous.nativeBefore
                        ?: profile.nativeBefore
                )
                // A snapshot written by the poisoned
                // panel must not revive an effective
                // domain as "declared" (replacement-4
                // P1) — same cleaning as panel open.
                val cleaned = previous.copy(
                    declaredBase = SourceDomain
                        .sanitizedDeclaredBase(
                            previous.declaredBase,
                            declaredBase,
                            previous.mainBase,
                            previous.mirrors
                        ),
                    removedHosts = SourceDomain
                        .sanitizedRemovedHosts(
                            previous.removedHosts,
                            previous.mainBase,
                            previous.mirrors
                        )
                )
                SourceDomain.saveProfile(
                    context, sourceId, cleaned
                )
                profile = cleaned
            } else {
                restoreNative(profile.nativeBefore)
                val observed = profile.observedBase
                SourceDomain.clearProfile(context, sourceId)
                // Full revert of every domain change;
                // the observed website host is kept as
                // knowledge for Now (Patch 4), it
                // moves no traffic by itself.
                if (observed != null) {
                    SourceDomain.observeWebsiteBase(
                        context, sourceId, observed
                    )
                }
                profile = SourceDomain.Profile(
                    declaredBase = declaredBase,
                    observedBase = observed
                )
            }
            text = ""
            suggestedMappings = emptyMap()
            confirmMappings = false
            lastTest = null
            clearStale(
                SourceDomain.hostOf(declaredBase)
            )
            reloadSource()
            note = "Restored to the source default. " +
                "All domain changes reverted."
            onChanged()
        }
        DomainButton("Clear cookies") {
            val activeUrl = SourceDomain.normalizeMirror(text)
                ?: nowBase ?: profile.effectiveBase
            val hosts = listOfNotNull(
                SourceDomain.hostOf(activeUrl),
                SourceDomain.hostOf(nowBase),
                SourceDomain.hostOf(declaredBase),
                SourceDomain.hostOf(profile.mainBase)
            ).distinct()
            if (hosts.isEmpty()) {
                note = "No site host known yet to clear cookies for."
            } else {
                clearStale(*hosts.toTypedArray())
                note = "Cleared cookies, saved clearance & rate-limit " +
                    "state for ${hosts.joinToString(", ")}."
                onChanged()
            }
        }
    }
    run {
        val statusUrl = SourceDomain.normalizeMirror(text)
            ?: nowBase ?: profile.effectiveBase
        if (statusUrl != null) {
            val count = com.xanyme.app.data.SourceWebUnlock
                .cookieCountFor(statusUrl)
            val hasClr = com.xanyme.app.data.SourceWebUnlock
                .clearanceFor(statusUrl)
            Text(
                "Saved cookies: $count · Clearance: " +
                    if (hasClr) "yes" else "none",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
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
 *
 * Reviewer-fixed honesty: redirects are FOLLOWED and
 * the FINAL hop host is audited/judged (a 301 back to
 * the old domain is a plain failure, never "site
 * answered"); the test profile's removed hosts are
 * honoured; catalog/episodes 429 sets rateLimited and
 * a 403 browser check gets Unlock guidance; Seanime
 * synthetic server lists are not server contact (its
 * video extraction is the contact); traffic to the
 * old host itself flags still-old; the Seanime
 * session is closed before/after so fetch/userConfig
 * reload on the tested, then restored, domain.
 */
/** Staged Test outcome (Patch 4): verdict plus
 *  the audit evidence Clone carries. */
private data class DomainTestResult(
    val mirror: String,
    val verdict: String,
    val suggestions: Map<String, String>,
    val auditHosts: Set<String>,
    val observedBase: String?,
    /** Copyable per-call ledger report (Patch 3). */
    val report: String
)

private suspend fun stagedDomainTest(
    context: android.content.Context,
    source: eu.kanade.tachiyomi.animesource.AnimeCatalogueSource,
    sourceId: Long,
    mirror: String,
    confirmedMappings: Map<String, String>
): DomainTestResult {
    val saved = SourceDomain.profileFor(context, sourceId)
    // Stated base recomputed type-first HERE, never
    // taken from the panel (replacement-4 P1): the
    // panel's old type-blind declaredBase was the
    // effective main/mirror for a Seanime source,
    // so a reopened Test started oldHost ==
    // newHost, refreshObservedBase early-returned,
    // and the verdict went false-green. Seanime
    // reads statedBaseUrl only; baseUrl is not
    // even read for it.
    val seanimeSource = source as?
        com.xanyme.app.data.SeanimeSource
    val statedBase = SourceDomain.panelDeclaredBase(
        isSeanime = seanimeSource != null,
        statedBaseUrl = seanimeSource?.statedBaseUrl,
        httpBaseUrl = if (seanimeSource != null) {
            null
        } else {
            (source as? eu.kanade.tachiyomi
                .animesource.online
                .AnimeHttpSource)?.baseUrl
        }
    )
    // Final review P1: a Seanime/no-website source may
    // state NO base at Test start (oldHost null) and
    // observe it during search — the old API then
    // answered while stillOld stayed false and the
    // verdict claimed the new domain works. Track the
    // observed/declared base and re-derive oldHost
    // after every stage, before any verdict.
    // Replacement-4 P1: the INITIAL value is vetted
    // too — a saved declaredBase equal to the saved
    // main/mirror/typed new host (www twin) with no
    // genuinely stated evidence behind it is the
    // poisoned effective domain, treated as unknown
    // (refresh may observe the stated base; otherwise
    // the verdict cap applies, never success).
    var observedBase: String? = SourceDomain
        .initialOldBase(
            saved.declaredBase, statedBase,
            saved.mainBase, saved.mirrors, mirror
        ) ?: SourceDomain.validatedSiteBase(
            saved.observedBase
        )?.takeIf {
            SourceDomain.hostOf(it)
                ?.removePrefix("www.") !=
                SourceDomain.hostOf(mirror)
                    ?.removePrefix("www.")
        }
    var oldHost = SourceDomain.hostOf(observedBase)
        ?.removePrefix("www.")
    val newHost = SourceDomain.hostOf(mirror)
        ?.removePrefix("www.")
    fun refreshObservedBase() {
        if (oldHost != null) return
        // Branch on type FIRST (row 339 re-review
        // P1): SeanimeSource extends AnimeHttpSource,
        // so statedBaseUrl ?: baseUrl fell through a
        // blank stated base to the baseUrl getter =
        // the effective typed new domain, oldHost
        // became newHost, and the cap was bypassed
        // into a false green. A Seanime source reads
        // statedBaseUrl only — baseUrl is not even
        // read for it. Any other source states its
        // base in baseUrl; a non-HTTP source states
        // none, observed stays null, verdict capped.
        val seanime = source as?
            com.xanyme.app.data.SeanimeSource
        // Stated/observed first; audit fallback is
        // api-parent evidence only (Patch 4), so
        // an unrelated audited host never becomes
        // the judged old domain.
        val observed = SourceDomain
            .chooseObservedOldBase(
                isSeanime = seanime != null,
                statedBaseUrl = seanime?.statedBaseUrl,
                httpBaseUrl = if (seanime != null) {
                    null
                } else {
                    (source as? eu.kanade.tachiyomi
                        .animesource.online
                        .AnimeHttpSource)?.baseUrl
                },
                newHost = newHost
            ) ?: SourceDomain
                .observedWebsiteFromApiAudit(
                    SourceDomain.auditHosts(sourceId),
                    newHost
                ) ?: return
        val host = SourceDomain.hostOf(observed)
            ?.removePrefix("www.") ?: return
        observedBase = observed
        oldHost = host
        // Later stages rewrite old->new too.
        SourceDomain.updateTestDeclaredBaseIfBlank(
            sourceId, observed
        )
    }
    val testProfile = SourceDomain.Profile(
        // Vetted initial old base only — a poisoned
        // declared == main/mirror must not ride the
        // test profile's rewrite road either, and
        // removed hosts never target the typed new
        // host/main/mirrors (replacement-4 P1).
        declaredBase = observedBase,
        mainBase = mirror,
        mirrors = saved.mirrors,
        removedHosts = SourceDomain
            .sanitizedRemovedHosts(
                saved.removedHosts, mirror,
                saved.mirrors, mirror
            ),
        hostMappings = saved.hostMappings +
            confirmedMappings,
        mode = SourceDomain.Mode.MAIN
    )
    SourceDomain.beginAudit(sourceId)
    SourceDomain.clearRedirectNotes(sourceId)
    SourceDomain.setTestProfile(sourceId, testProfile)
    // Per-call ledger armed for the Test (Patch 3)
    // + bounded total budget across stages.
    com.xanyme.app.data.CallLedger.arm(
        sourceId, "domain check"
    )
    val testStartedAt = System.currentTimeMillis()
    fun stageTimeoutMs(capMs: Long): Long =
        SourceDomain.testStageTimeoutMs(
            capMs,
            System.currentTimeMillis() - testStartedAt
        )
    var budgetNote = ""
    (source as? com.xanyme.app.data.SeanimeSource)
        ?.closeSession()
    var siteAnswered = false
    var catalogOk = false
    var detailsOk: Boolean? = null
    var episodesOk: Boolean? = null
    var serversOk: Boolean? = null
    var serversError: String? = null
    var rateLimited = false
    var catalogCloudflare = false
    var redirectToOld = false
    var syntheticServersNote = ""
    // Catalog-path honesty (Patch 3): which road
    // answered, Popular or Search, with counts.
    var popularTried = false
    var popularCount = 0
    var popularFailed = false
    var searchTried = false
    var searchCount = 0
    fun classify(t: Throwable?) {
        if (t == null) return
        val text = generateSequence(t) { it.cause }
            .joinToString(" ") {
                (it::class.simpleName ?: "") + " " +
                    it.message.orEmpty()
            }
        if (com.xanyme.app.data.Diagnostics
                .isRateLimitedText(text) ||
            t is eu.kanade.tachiyomi.network
                .HttpException && t.code == 429
        ) {
            rateLimited = true
        }
        if (text.contains("cf-mitigated", true) ||
            t is com.xanyme.app.data
                .SourceCloudflareChallengeException ||
            (text.contains("403") &&
                (text.contains("cloudflare", true) ||
                    text.contains("browser check", true) ||
                    text.contains("just a moment", true)))
        ) {
            catalogCloudflare = true
        }
    }
    try {
        // Stage 1: site answers, redirects followed,
        // every hop + final host audited.
        siteAnswered = runCatching {
            val client = okhttp3.OkHttpClient.Builder()
                .connectTimeout(
                    8, java.util.concurrent.TimeUnit.SECONDS
                )
                .readTimeout(
                    8, java.util.concurrent.TimeUnit.SECONDS
                )
                .callTimeout(
                    15, java.util.concurrent.TimeUnit.SECONDS
                )
                .addNetworkInterceptor { chain ->
                    val hop = chain.request().url
                    // The typed new site is https and
                    // public: a redirect to a private
                    // address or down to http is
                    // refused before it is sent.
                    if (SourceDomain
                            .rewrittenHopRefused(
                                hop.scheme, hop.host
                            )
                    ) {
                        throw java.io.IOException(
                            "New site sent the check " +
                                "to an unsafe address"
                        )
                    }
                    SourceDomain.recordAuditHost(
                        sourceId, hop.host
                    )
                    chain.proceed(chain.request())
                }
                .apply {
                    runCatching {
                        eu.kanade.tachiyomi.network
                            .NetworkHelper.get().dns
                    }.getOrNull()?.let { dns(it) }
                    runCatching {
                        eu.kanade.tachiyomi.network
                            .NetworkHelper.get().cookieJar
                    }.getOrNull()?.let { cookieJar(it) }
                }
                .build()
            val req = okhttp3.Request.Builder().url(mirror)
                .header(
                    "User-Agent",
                    eu.kanade.tachiyomi.network
                        .NetworkHelper.get()
                        .defaultUserAgentProvider()
                )
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 429) rateLimited = true
                val finalHost = resp.request.url.host
                SourceDomain.recordAuditHost(
                    sourceId, finalHost
                )
                // Site stage ledger line (Patch 3):
                // this client bypasses NetworkHelper,
                // so record here — hosts/counts only.
                com.xanyme.app.data.CallLedger.record(
                    sourceId,
                    com.xanyme.app.data.CallLedger.Entry(
                        atMs = System
                            .currentTimeMillis(),
                        stage = "domain check site",
                        method = "GET",
                        host = finalHost,
                        originalHost = newHost
                            ?.takeIf { it != finalHost },
                        status = resp.code,
                        contentType = resp.header(
                            "Content-Type"
                        )?.substringBefore(';')
                            ?.trim(),
                        sizeBytes = resp.header(
                            "Content-Length"
                        )?.toLongOrNull()
                            ?.takeIf { it >= 0 },
                        uaAligned = true,
                        cookiesSent = runCatching {
                            eu.kanade.tachiyomi.network
                                .NetworkHelper.get()
                                .cookieJar
                                .loadForRequest(
                                    resp.request.url
                                ).size
                        }.getOrNull(),
                        annotation = com.xanyme.app.data
                            .CallLedger.annotate(
                                newHost, newHost,
                                finalHost, oldHost,
                                newHost,
                                testProfile.removedHosts
                            )
                    )
                )
                eu.kanade.tachiyomi.network.NetworkHelper
                    .get().recordChallengedIfProven(
                        "GET",
                        resp.request.url.toString(),
                        finalHost, resp.code,
                        resp.header("cf-mitigated")
                    )
                if (resp.priorResponse != null &&
                    SourceDomain.isRedirectToOld(
                        finalHost, oldHost,
                        testProfile.removedHosts, newHost
                    )
                ) {
                    redirectToOld = true
                    SourceDomain.noteRedirectToRemoved(
                        sourceId, finalHost
                    )
                }
                // A redirect status that was not
                // followed to a page is not "answered".
                resp.code in 200..499 &&
                    resp.code !in 300..399
            }
        }.onFailure { t ->
            com.xanyme.app.data.CallLedger.record(
                sourceId,
                com.xanyme.app.data.CallLedger.Entry(
                    atMs = System.currentTimeMillis(),
                    stage = "domain check site",
                    method = "GET",
                    host = newHost ?: "unknown",
                    uaAligned = true,
                    error = t::class.simpleName
                        ?: "network error"
                )
            )
        }.getOrDefault(false)
        if (rateLimited || redirectToOld) {
            // Still finish through the verdict below.
        } else {
            SourceDomain.extendTestProfile(sourceId)
            // Stage 2: actual source catalog/search.
            // Seanime has no catalog: search is its road.
            // Bounded by the total Test budget (Patch
            // 3); Popular vs Search tracked honestly.
            val catalogTimeout = stageTimeoutMs(40_000)
            val pageResult = if (catalogTimeout <= 0) {
                budgetNote =
                    "\nCheck time budget used up " +
                    "before the catalog stage."
                Result.failure(
                    java.io.IOException(
                        "Check time budget used up"
                    )
                )
            } else {
                runCatching {
                    kotlinx.coroutines.withTimeout(
                        catalogTimeout
                    ) {
                        val popular =
                            if (source.supportsLatest) {
                                popularTried = true
                                runCatching {
                                    source
                                        .getPopularAnime(1)
                                }.onFailure {
                                    classify(it)
                                    popularFailed = true
                                }.getOrNull()
                            } else {
                                null
                            }
                        popularCount =
                            popular?.animes?.size ?: 0
                        if (popular?.animes
                                ?.isNotEmpty() == true
                        ) {
                            popular
                        } else {
                            searchTried = true
                            source.getSearchAnime(
                                1, "demon",
                                eu.kanade.tachiyomi
                                    .animesource.model
                                    .AnimeFilterList()
                            ).also {
                                searchCount =
                                    it.animes.size
                            }
                        }
                    }
                }
            }
            classify(pageResult.exceptionOrNull())
            refreshObservedBase()
            val first = pageResult.getOrNull()
                ?.animes?.firstOrNull()
            catalogOk = first != null
            if (first != null && !rateLimited) {
                SourceDomain.extendTestProfile(sourceId)
                // Stage 3a: the show page itself,
                // through the new domain. Its answer
                // (a fuller show record) feeds the
                // episodes stage; a failure is named
                // in the verdict, episodes still try.
                val detailsTimeout =
                    stageTimeoutMs(20_000)
                val detailsResult =
                    if (detailsTimeout <= 0) {
                        budgetNote =
                            "\nCheck time budget used " +
                            "up — the show page was " +
                            "not checked."
                        Result.failure(
                            java.io.IOException(
                                "Check time budget " +
                                    "used up"
                            )
                        )
                    } else {
                        runCatching {
                            kotlinx.coroutines.withTimeout(
                                detailsTimeout
                            ) {
                                source.getAnimeDetails(
                                    first
                                )
                            }
                        }
                    }
                classify(detailsResult.exceptionOrNull())
                refreshObservedBase()
                detailsOk = if (detailsTimeout <= 0) {
                    null
                } else {
                    detailsResult.isSuccess
                }
                val showForEpisodes =
                    detailsResult.getOrNull() ?: first
                // Stage 3: episodes.
                val episodesTimeout =
                    stageTimeoutMs(30_000)
                val episodesResult =
                    if (episodesTimeout <= 0) {
                        budgetNote =
                            "\nCheck time budget used " +
                            "up — episodes and " +
                            "servers were not checked."
                        Result.failure(
                            java.io.IOException(
                                "Check time budget " +
                                    "used up"
                            )
                        )
                    } else {
                        runCatching {
                            kotlinx.coroutines.withTimeout(
                                episodesTimeout
                            ) {
                                source.getEpisodeList(
                                    showForEpisodes
                                )
                            }
                        }
                    }
                classify(episodesResult.exceptionOrNull())
                refreshObservedBase()
                val episodes = episodesResult.getOrNull()
                episodesOk = if (episodesTimeout <= 0) {
                    null
                } else {
                    !episodes.isNullOrEmpty()
                }
                val episode = episodes?.firstOrNull()
                if (episode != null && !rateLimited) {
                    SourceDomain.extendTestProfile(sourceId)
                    // Stage 4: servers, no playback.
                    val serversTimeout =
                        stageTimeoutMs(40_000)
                    val hostersResult =
                        if (serversTimeout <= 0) {
                            budgetNote =
                                "\nCheck time budget " +
                                "used up — servers " +
                                "were not checked."
                            Result.failure(
                                java.io.IOException(
                                    "Check time budget " +
                                        "used up"
                                )
                            )
                        } else {
                            runCatching {
                                kotlinx.coroutines
                                    .withTimeout(
                                        serversTimeout
                                    ) {
                                        source.getHosterList(
                                            episode
                                        )
                                    }
                            }
                        }
                    classify(
                        hostersResult.exceptionOrNull()
                    )
                    val hosters = hostersResult.getOrNull()
                    serversError = hostersResult
                        .exceptionOrNull()?.let {
                            it.message
                                ?: it.javaClass.simpleName
                        }
                    if (source is com.xanyme.app.data
                            .SeanimeSource
                    ) {
                        // Seanime's server list is stated
                        // by the provider, not fetched —
                        // counting it as contact was a
                        // false green. Video extraction
                        // is the real server contact.
                        val firstHoster =
                            hosters?.firstOrNull()
                        if (firstHoster == null) {
                            serversOk = false
                            syntheticServersNote =
                                "\nSeanime stated no " +
                                "servers to check."
                        } else {
                            val videoTimeout =
                                stageTimeoutMs(40_000)
                            val videosResult =
                                if (videoTimeout <= 0) {
                                    budgetNote =
                                        "\nCheck time " +
                                        "budget used " +
                                        "up — server " +
                                        "contact was " +
                                        "not checked."
                                    Result.failure(
                                        java.io
                                            .IOException(
                                                "Check time " +
                                                    "budget " +
                                                    "used up"
                                            )
                                    )
                                } else {
                                    runCatching {
                                        kotlinx.coroutines
                                            .withTimeout(
                                                videoTimeout
                                            ) {
                                                source
                                                    .getVideoList(
                                                        firstHoster
                                                    )
                                            }
                                    }
                                }
                            classify(
                                videosResult
                                    .exceptionOrNull()
                            )
                            serversOk =
                                if (videoTimeout <= 0) {
                                    null
                                } else {
                                    videosResult
                                        .getOrNull()
                                        ?.isNotEmpty() ==
                                        true
                                }
                            serversError = videosResult
                                .exceptionOrNull()?.let {
                                    it.message ?: it
                                        .javaClass.simpleName
                                } ?: serversError
                            syntheticServersNote =
                                "\nSeanime server contact " +
                                "was checked by extracting " +
                                "a video link (its server " +
                                "list alone is not contact)."
                        }
                    } else {
                        serversOk =
                            if (serversTimeout <= 0) {
                                null
                            } else {
                                hosters
                                    ?.isNotEmpty() == true
                            }
                    }
                    refreshObservedBase()
                }
            }
        }
    } finally {
        SourceDomain.setTestProfile(sourceId, null)
        com.xanyme.app.data.CallLedger.disarm(sourceId)
        (source as? com.xanyme.app.data.SeanimeSource)
            ?.closeSession()
    }
    // Final re-derive (final review P1): the base may
    // have been observed in the last stage; judge
    // still-old against it, not the blank start.
    refreshObservedBase()
    val hosts = SourceDomain.auditHosts(sourceId)
    SourceDomain.endAudit(sourceId)
    // Traffic to the old host ITSELF (not only its
    // subdomains) is still-old evidence.
    val stillOld = SourceDomain.stillCallsOld(
        hosts, oldHost, newHost
    )
    redirectToOld = redirectToOld ||
        SourceDomain.redirectsToRemoved(sourceId)
            .isNotEmpty()
    val verdict = SourceDomain.stagedVerdict(
        siteAnswered, catalogOk, episodesOk, serversOk,
        serversError, rateLimited, redirectToOld,
        stillOld, catalogCloudflare,
        oldHostKnown = oldHost != null,
        detailsOk = detailsOk
    )
    val hostLine = if (hosts.isEmpty()) {
        ""
    } else {
        "\nHosts called: " + hosts.sorted()
            .joinToString(", ") +
            " (website: ${newHost ?: "?"})"
    }
    val suggestions = SourceDomain.suggestHostMappings(
        observedBase, mirror, hosts
    )
    // Observed OLD website for Now/Clone (Patch
    // 4): stated/observed base, else audit-derived
    // (parent of api.old, or website host called).
    val observedWebsite = SourceDomain
        .validatedSiteBase(observedBase)
        ?.takeIf {
            SourceDomain.hostOf(it)
                ?.removePrefix("www.") != newHost
        } ?: SourceDomain.observedWebsiteFromAudit(
            hosts, oldHost, newHost
        )
    // Evidence for atomic Clone/Set-main/Save-
    // mirror carry (Patch 3), identity-keyed,
    // this typed address only.
    SourceDomain.rememberTestEvidence(
        sourceId, mirror, observedWebsite, hosts
    )
    val catalogNote = "\n" + SourceDomain
        .catalogPathNote(
            popularTried, popularCount,
            popularFailed, searchTried, searchCount
        )
    val report = com.xanyme.app.data.CallLedger
        .reportFor(
            sourceId, source.name, "domain check",
            SourceDomain.ledgerProfileLine(
                testProfile.copy(
                    declaredBase = observedBase
                        ?: testProfile.declaredBase,
                    observedBase = observedWebsite
                )
            ) + "\nVerdict: " + verdict +
                catalogNote + budgetNote
        )
    return DomainTestResult(
        mirror = mirror,
        verdict = verdict + catalogNote +
            budgetNote + syntheticServersNote +
            hostLine,
        suggestions = suggestions,
        auditHosts = hosts,
        observedBase = observedWebsite,
        report = report
    )
}
