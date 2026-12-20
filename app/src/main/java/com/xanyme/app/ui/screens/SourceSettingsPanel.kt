package com.xanyme.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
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
 * Domain / mirror for ANY source (Patch 2), clean at the
 * top of Source settings: current site, one mirror field,
 * Test (one bounded request), Save, Reset. Honest tier
 * words say whether the source's own domain setting is
 * written or Xanyme rewrites its site requests, with the
 * limits. Save/reset clear stale cookies + breakers.
 */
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
    val baseUrl = remember(sourceId) {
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
    var savedMirror by remember(sourceId) {
        mutableStateOf(
            SourceDomain.mirrorFor(context, sourceId)
        )
    }
    var text by remember(sourceId) {
        mutableStateOf(savedMirror.orEmpty())
    }
    var note by remember(sourceId) {
        mutableStateOf<String?>(null)
    }
    var testing by remember(sourceId) {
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

    Text(
        "DOMAIN / MIRROR",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
    )
    Text(
        "Site now: " + (savedMirror ?: baseUrl
            ?: "not stated by this source"),
        color = MaterialTheme.colorScheme.onBackground,
        fontSize = 14.sp
    )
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
        label = { Text("Mirror address (https://…)") },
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
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = {
                val mirror = SourceDomain.normalizeMirror(text)
                if (mirror == null) {
                    note = "That is not a usable mirror " +
                        "address. Use https:// followed " +
                        "by the mirror site's address."
                    return@OutlinedButton
                }
                if (testing) return@OutlinedButton
                testing = true
                note = "Testing the mirror — one request…"
                scope.launch {
                    // ONE bounded request, no redirect
                    // chain, no retry.
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            val client = okhttp3.OkHttpClient
                                .Builder()
                                .connectTimeout(
                                    8,
                                    java.util.concurrent
                                        .TimeUnit.SECONDS
                                )
                                .readTimeout(
                                    8,
                                    java.util.concurrent
                                        .TimeUnit.SECONDS
                                )
                                .callTimeout(
                                    10,
                                    java.util.concurrent
                                        .TimeUnit.SECONDS
                                )
                                .followRedirects(false)
                                .followSslRedirects(false)
                                .apply {
                                    runCatching {
                                        eu.kanade.tachiyomi
                                            .network.NetworkHelper
                                            .get().dns
                                    }.getOrNull()?.let { dns(it) }
                                }
                                .build()
                            val req = okhttp3.Request.Builder()
                                .url(mirror)
                                .header(
                                    "User-Agent",
                                    "Mozilla/5.0"
                                )
                                .build()
                            client.newCall(req).execute()
                                .use { it.code }
                        }
                    }
                    testing = false
                    note = result.fold(
                        onSuccess = { code ->
                            when {
                                code in 200..299 ->
                                    "Mirror answered (HTTP " +
                                        "$code). Save to use it."
                                code in 300..399 ->
                                    "Mirror answered with a " +
                                        "redirect (HTTP $code). " +
                                        "Save to use it."
                                code == 403 || code == 503 ->
                                    "Mirror answered but put " +
                                        "up a check (HTTP " +
                                        "$code). You may need " +
                                        "Unlock site after saving."
                                else ->
                                    "Mirror answered HTTP " +
                                        "$code — it may not " +
                                        "be the right site."
                            }
                        },
                        onFailure = {
                            "Mirror did not answer. Check " +
                                "the address and try again."
                        }
                    )
                }
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.tvFocus(
                isTv, RoundedCornerShape(12.dp)
            )
        ) { Text(if (testing) "Testing…" else "Test mirror") }
        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
        Button(
            onClick = {
                val mirror = SourceDomain.normalizeMirror(text)
                if (mirror == null) {
                    note = "That is not a usable mirror " +
                        "address. Use https:// followed " +
                        "by the mirror site's address."
                    return@Button
                }
                val oldHost = SourceDomain.hostOf(
                    savedMirror ?: baseUrl
                )
                var saved = true
                when (domainPref) {
                    is androidx.preference.EditTextPreference ->
                        runCatching { domainPref.text = mirror }
                            .onFailure { saved = false }
                    is androidx.preference.ListPreference -> {
                        val values = domainPref.entryValues
                            ?.map { it.toString() }
                            .orEmpty()
                        val match = values.firstOrNull {
                            SourceDomain.normalizeMirror(it) ==
                                mirror
                        }
                        if (match == null) {
                            note = "This source only allows " +
                                "its own listed domains — " +
                                "pick one in its settings " +
                                "below instead."
                            return@Button
                        }
                        runCatching { domainPref.value = match }
                            .onFailure { saved = false }
                    }
                    else -> {
                        // No known original site host
                        // (e.g. a Seanime provider whose
                        // site is not learned yet): a
                        // rewrite cannot be registered,
                        // so saving would claim a mirror
                        // that does nothing. Refuse
                        // plainly instead.
                        if (SourceDomain.hostOf(baseUrl) ==
                            null
                        ) {
                            note = "This source has not " +
                                "stated its site address " +
                                "yet, so a mirror cannot " +
                                "be set for it. Open the " +
                                "source once, then try " +
                                "again."
                            return@Button
                        }
                        SourceDomain.save(
                            context, sourceId, baseUrl, mirror
                        )
                    }
                }
                if (!saved) {
                    note = "The source refused that mirror."
                    return@Button
                }
                if (domainPref != null) {
                    // Native road still records the choice
                    // per source (display + reset), but no
                    // host rewrite is registered for it.
                    SourceDomain.save(
                        context, sourceId, null, mirror
                    )
                }
                savedMirror = mirror
                clearStale(
                    oldHost, SourceDomain.hostOf(mirror)
                )
                note = "Mirror saved. Old cookies and " +
                    "rate-limit pauses for this source " +
                    "were cleared."
                onChanged()
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.tvFocus(
                isTv, RoundedCornerShape(12.dp)
            )
        ) { Text("Save mirror") }
        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
        OutlinedButton(
            onClick = {
                val oldHost = SourceDomain.hostOf(
                    savedMirror ?: baseUrl
                )
                when (domainPref) {
                    is androidx.preference.EditTextPreference ->
                        runCatching { domainPref.text = "" }
                    is androidx.preference.ListPreference ->
                        runCatching {
                            domainPref.key?.let { key ->
                                context.getSharedPreferences(
                                    "source_$sourceId",
                                    android.content.Context
                                        .MODE_PRIVATE
                                ).edit().remove(key).apply()
                            }
                        }
                    else -> Unit
                }
                SourceDomain.save(
                    context, sourceId, baseUrl, null
                )
                savedMirror = null
                text = ""
                clearStale(oldHost)
                note = "Mirror removed — back to the " +
                    "source's own site. Old cookies and " +
                    "rate-limit pauses were cleared."
                onChanged()
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.tvFocus(
                isTv, RoundedCornerShape(12.dp)
            )
        ) { Text("Reset") }
    }
    Spacer(modifier = Modifier.height(10.dp))
}
