package com.xanyme.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.theme.Accent

@Composable
fun SettingsScreen(isTv: Boolean, onOpenDiagnostics: () -> Unit = {}) {
    var autoplay by remember { mutableStateOf(true) }
    var subtitlesOn by remember { mutableStateOf(true) }
    var quality by remember { mutableStateOf("Auto") }
    var hwDecode by remember { mutableStateOf("Decode") }
    // DNS-over-HTTPS (1.1.4): the real mode, read from the network
    // helper (which persists it). Default is Cloudflare — the ISP
    // resolver sinkholes source domains, so encrypted DNS is what
    // makes sources reachable at all on such networks.
    var dnsMode by remember {
        mutableStateOf(
            runCatching { eu.kanade.tachiyomi.network.NetworkHelper.get().dnsMode() }
                .getOrDefault(eu.kanade.tachiyomi.network.DNS_MODE_CLOUDFLARE)
        )
    }
    var reduceMotion by remember { mutableStateOf(false) }
    val sidePad = if (isTv) 48.dp else 16.dp

    // DESIGN-V1 Settings: one grouped list, ~60% of the screen wide
    // on TV, under small violet headings.
    LazyColumn(
        modifier = Modifier
            .fillMaxHeight()
            .then(if (isTv) Modifier.fillMaxWidth(0.6f) else Modifier.fillMaxWidth())
            .padding(horizontal = sidePad)
    ) {
        item {
            Text("Settings", color = MaterialTheme.colorScheme.onBackground, fontSize = if (isTv) 32.sp else 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
        }
        item { SettingGroup("Playback") }
        item {
            SettingRow(
                "Default quality", "Quality used when an episode starts", quality,
                isTv = isTv,
                modifier = if (isTv) Modifier.tvInitialFocus() else Modifier
            ) {
                quality = when (quality) {
                    "Auto" -> "720p"; "720p" -> "1080p"; "1080p" -> "480p"; else -> "Auto"
                }
            }
        }
        item {
            SettingSwitch("Autoplay next episode", "Start the next episode automatically", autoplay, isTv = isTv) { autoplay = it }
        }
        item {
            SettingRow("HW decode", "Full / Decode / Off — same as Zeph", hwDecode, isTv = isTv) {
                hwDecode = when (hwDecode) { "Decode" -> "Full"; "Full" -> "Off"; else -> "Decode" }
            }
        }
        item { SettingGroup("Subtitles") }
        item {
            SettingSwitch("Subtitles by default", "Show subtitles when the source offers them", subtitlesOn, isTv = isTv) { subtitlesOn = it }
        }
        item { SettingGroup("Connection — DNS") }
        item {
            SettingRow(
                "DNS-over-HTTPS",
                "Encrypted DNS for the app and its sources — bypasses ISP DNS blocking of source sites",
                when (dnsMode) {
                    eu.kanade.tachiyomi.network.DNS_MODE_GOOGLE -> "Google"
                    eu.kanade.tachiyomi.network.DNS_MODE_OFF -> "Off"
                    else -> "Cloudflare"
                },
                isTv = isTv
            ) {
                val next = when (dnsMode) {
                    eu.kanade.tachiyomi.network.DNS_MODE_CLOUDFLARE ->
                        eu.kanade.tachiyomi.network.DNS_MODE_GOOGLE
                    eu.kanade.tachiyomi.network.DNS_MODE_GOOGLE ->
                        eu.kanade.tachiyomi.network.DNS_MODE_OFF
                    else -> eu.kanade.tachiyomi.network.DNS_MODE_CLOUDFLARE
                }
                dnsMode = next
                runCatching { eu.kanade.tachiyomi.network.NetworkHelper.get().setDnsMode(next) }
            }
        }
        item { SettingGroup("Theme") }
        item {
            SettingRow("Accent colour", "The Full Bleed accent", "Violet", isTv = isTv) { }
        }
        item {
            SettingSwitch("Reduce motion", "Minimal animations", reduceMotion, isTv = isTv) { reduceMotion = it }
        }
        item { SettingGroup("Account") }
        item {
            SettingRow("AniList login", "Optional — browse and watch work without it", "Not logged in", isTv = isTv) { }
        }
        item { SettingGroup("Help") }
        item {
            SettingRow(
                "Diagnostics",
                "Saved details of source and playback problems — the app keeps the evidence itself",
                "View",
                isTv = isTv
            ) { onOpenDiagnostics() }
        }
        item { SettingGroup("About") }
        item {
            SettingRow("Version", "Xanyme for Android + Android TV", "1.1.9", isTv = isTv) { }
        }
        item {
            Text("Data from AniList", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 48.dp))
        }
    }
}

@Composable
private fun SettingGroup(title: String) {
    // White, not violet (accent discipline, 1.1.9): a group heading
    // is not one of the accent's four jobs.
    Text(
        title.uppercase(),
        color = MaterialTheme.colorScheme.onBackground,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 24.dp, bottom = 8.dp)
    )
}

@Composable
private fun SettingRow(
    label: String,
    description: String,
    value: String,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .tvFocus(isTv, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = MaterialTheme.colorScheme.onBackground, fontSize = 18.sp)
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
        }
        Text(value, color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SettingSwitch(
    label: String,
    description: String,
    checked: Boolean,
    isTv: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocus(isTv, RoundedCornerShape(12.dp))
            .clickable { onChange(!checked) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = MaterialTheme.colorScheme.onBackground, fontSize = 18.sp)
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = com.xanyme.app.ui.theme.AccentDarkText,
                checkedTrackColor = Accent,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        )
    }
}
