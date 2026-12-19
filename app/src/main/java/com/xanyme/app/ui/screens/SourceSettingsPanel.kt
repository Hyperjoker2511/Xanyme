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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.ui.components.tvFocus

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
fun SourceSettingsPanel(sourceId: Long, isTv: Boolean) {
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
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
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
