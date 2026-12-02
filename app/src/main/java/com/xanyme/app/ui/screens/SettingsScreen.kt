package com.xanyme.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.ui.components.SafeMargins
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.theme.SurfaceDark
import com.xanyme.app.ui.components.tvInitialFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import com.xanyme.app.ui.components.tvRowFocus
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
    val context = LocalContext.current
    // Preferred track languages (1.3.0, C5): REAL settings — the
    // player reads these same keys (PlayerPrefs) when an episode
    // starts. "" is "Any" (no preference). A choice made for one
    // show inside the player still wins for that show; these are
    // the defaults for shows never set by hand.
    @Suppress("DEPRECATION")
    val playerPrefs = remember {
        android.preference.PreferenceManager.getDefaultSharedPreferences(context)
    }
    val languageOptions = listOf("", "English", "Hindi", "Telugu", "Tamil", "Japanese")
    var audioLang by remember {
        mutableStateOf(playerPrefs.getString(PlayerPrefs.KEY_AUDIO_LANG, "") ?: "")
    }
    var subLang by remember {
        mutableStateOf(playerPrefs.getString(PlayerPrefs.KEY_SUB_LANG, "") ?: "")
    }
    fun cycleLanguage(current: String): String {
        val idx = languageOptions.indexOf(current)
        return languageOptions[(idx + 1) % languageOptions.size]
    }
    val sidePad = SafeMargins.margin(context, isTv)
    // Screen edges check (1.2.0, R3): the overlay draws a frame at
    // the candidate margin; the viewer brings it in until the
    // whole frame is visible on THEIR TV, then confirms — the
    // confirmed margin is adopted app-wide (SafeMargins).
    var edgesOpen by remember { mutableStateOf(false) }
    var edgesCandidate by remember { mutableStateOf(SafeMargins.storedDp(context)) }
    BackHandler(enabled = edgesOpen) { edgesOpen = false }
    // Backup & restore (1.3.0): one versioned file in the app's
    // external folder; the status line under the doors says what
    // happened, in plain words.
    val settingsScope = rememberCoroutineScope()
    var backupStatus by remember { mutableStateOf<String?>(null) }

    // Initial focus, LATCHED (1.5.0 Part B sweep — the same
    // rider DetailsScreen got): the first row's claim used to
    // ride inside its LazyColumn item via tvInitialFocus(), so
    // scrolling to the bottom of this long page and travelling
    // back up re-fired the claim when the item recomposed —
    // focus snapped to the top row mid-travel. The latch lives
    // in the screen body: the claim fires exactly once per
    // screen entry.
    var initialFocusClaimed by remember { mutableStateOf(false) }
    val firstRowFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) {
        if (isTv && !initialFocusClaimed) {
            initialFocusClaimed = true
            runCatching { firstRowFocusRequester.requestFocus() }
        }
    }

    // DESIGN-V1 Settings: one grouped list, ~60% of the screen wide
    // on TV, under small violet headings.
    Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier
            .fillMaxHeight()
            .then(if (isTv) Modifier.fillMaxWidth(0.6f) else Modifier.fillMaxWidth())
            .padding(horizontal = sidePad),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Settings", color = MaterialTheme.colorScheme.onBackground, fontSize = if (isTv) 32.sp else 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
        }
        item { SettingGroup("Playback") }
        item {
            SettingRow(
                "Default quality", "Quality used when an episode starts", quality,
                isTv = isTv,
                modifier = if (isTv) Modifier.focusRequester(firstRowFocusRequester) else Modifier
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
        item {
            SettingRow(
                "Audio language",
                "The dub language new episodes try first, when the source offers it",
                audioLang.ifBlank { "Any" },
                isTv = isTv
            ) {
                audioLang = cycleLanguage(audioLang)
                playerPrefs.edit().putString(PlayerPrefs.KEY_AUDIO_LANG, audioLang).apply()
            }
        }
        item { SettingGroup("Subtitles") }
        item {
            SettingSwitch("Subtitles by default", "Show subtitles when the source offers them", subtitlesOn, isTv = isTv) { subtitlesOn = it }
        }
        item {
            SettingRow(
                "Subtitle language",
                "The subtitle language new episodes try first, when the source offers it",
                subLang.ifBlank { "Any" },
                isTv = isTv
            ) {
                subLang = cycleLanguage(subLang)
                playerPrefs.edit().putString(PlayerPrefs.KEY_SUB_LANG, subLang).apply()
            }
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
        item { SettingGroup("Screen") }
        item {
            SettingRow(
                "Screen edges",
                "Show a test frame and set the margin your TV actually displays — it applies across the app",
                "${SafeMargins.storedDp(context)}dp",
                isTv = isTv
            ) {
                edgesCandidate = SafeMargins.storedDp(context)
                edgesOpen = true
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
        item { SettingGroup("Your data") }
        item {
            SettingRow(
                "Back up my data",
                "Library, progress, source picks and settings in one file, at ${com.xanyme.app.data.BackupStore.displayPath(context)}",
                "Back up",
                isTv = isTv
            ) {
                settingsScope.launch {
                    backupStatus = try {
                        withContext(Dispatchers.IO) {
                            com.xanyme.app.data.BackupStore.export(
                                context,
                                com.xanyme.app.data.AppDatabase.get(context)
                            )
                        }
                        "Backed up — the file is at ${com.xanyme.app.data.BackupStore.displayPath(context)}"
                    } catch (e: Exception) {
                        "The backup couldn't be written — nothing was changed"
                    }
                }
            }
        }
        item {
            SettingRow(
                "Restore from backup",
                "Restoring adds what's in the backup and overwrites the same shows here — it never deletes anything",
                "Restore",
                isTv = isTv
            ) {
                settingsScope.launch {
                    backupStatus = try {
                        when (
                            val result = withContext(Dispatchers.IO) {
                                com.xanyme.app.data.BackupStore.import(
                                    context,
                                    com.xanyme.app.data.AppDatabase.get(context)
                                )
                            }
                        ) {
                            is com.xanyme.app.data.BackupStore.ImportResult.Done -> {
                                val base = "Restored ${result.libraryCount} library shows and ${result.progressCount} saved positions"
                                if (result.reinstallNames.isEmpty()) {
                                    base
                                } else {
                                    "$base. These sources were in the backup but aren't installed — reinstall them: ${result.reinstallNames.joinToString(", ")}"
                                }
                            }
                            com.xanyme.app.data.BackupStore.ImportResult.NoFile ->
                                "No backup file found at ${com.xanyme.app.data.BackupStore.displayPath(context)} — back up first, or put the file there"
                            com.xanyme.app.data.BackupStore.ImportResult.Corrupt ->
                                "That file isn't a Xanyme backup, or it's damaged — nothing was changed"
                        }
                    } catch (e: Exception) {
                        "The restore couldn't finish — your data here is unchanged"
                    }
                }
            }
        }
        if (backupStatus != null) {
            item {
                Text(
                    backupStatus!!,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        item { SettingGroup("About") }
        item {
            SettingRow(
                "Version",
                "Xanyme for Android + Android TV",
                com.xanyme.app.data.UpdateNotice.currentVersion(context).ifEmpty { "1.3.0" },
                isTv = isTv
            ) { }
        }
        item {
            Text("Data from AniList", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 48.dp))
        }
    }
    if (edgesOpen) {
        // The edges overlay: a violet frame at the candidate
        // margin over black. If any side of the frame is cut off
        // by the TV, "Bring the frame in" steps the margin up
        // until the whole frame is visible; confirming saves it
        // as the app-wide TV margin.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(edgesCandidate.dp)
                    .border(3.dp, Accent, RoundedCornerShape(6.dp))
            ) {
                Text(
                    "TOP LEFT",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp)
                )
                Text(
                    "TOP RIGHT",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                )
                Text(
                    "BOTTOM LEFT",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)
                )
                Text(
                    "BOTTOM RIGHT",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)
                )
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Can you see the whole violet frame?",
                    color = Color.White,
                    fontSize = if (isTv) 20.sp else 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Margin: ${edgesCandidate}dp — if the frame is cut off, bring it in until it fits.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 6.dp, bottom = 16.dp)
                )
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            edgesCandidate = (edgesCandidate + 8)
                                .coerceAtMost(SafeMargins.MAX_DP)
                        },
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .tvInitialFocusIf(isTv)
                            .tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) {
                        Text("Bring the frame in", color = Color.White, fontSize = 16.sp)
                    }
                    androidx.compose.material3.Button(
                        onClick = {
                            SafeMargins.save(context, edgesCandidate)
                            edgesOpen = false
                        },
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = Accent,
                            contentColor = com.xanyme.app.ui.theme.AccentDarkText
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) {
                        Text("Use this margin", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    androidx.compose.material3.TextButton(
                        onClick = { edgesOpen = false },
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) {
                        Text("Cancel", color = Color.White, fontSize = 16.sp)
                    }
                }
            }
        }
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
        modifier = Modifier.padding(top = 16.dp, bottom = 2.dp)
    )
}

@Composable
internal fun SettingRow(
    label: String,
    description: String,
    value: String,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    // Focus-clip repair (investigation #6, owner's 1.2.0 box photo
    // "Settings so ugly"): the shipped row rode tvFocus, whose
    // graphicsLayer scales the whole row 1.06 about its centre.
    // The row had NO horizontal padding — its text sat flush on
    // the layout edges — so the scale drew the text ±14.4dp past
    // the row's bounds (480dp content width × 3% per side) and the
    // LazyColumn's viewport clip — which sits exactly on the
    // SafeMargins edge — cut the first glyph of every line
    // ("…efault quality", "…uality used…") and the value's tail.
    // The repair is the app's own full-width-row pattern (the
    // Details source-strip chain): a SurfaceDark card, tvRowFocus
    // (ring + tint, NO scale — drawn bounds can never exceed
    // layout bounds), and the text inset 16dp inside the ring, so
    // the value ends at a visible edge instead of a clipped one.
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(SurfaceDark)
            .tvRowFocus(isTv, rowShape)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = MaterialTheme.colorScheme.onBackground, fontSize = if (isTv) 20.sp else 18.sp)
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = if (isTv) 16.sp else 15.sp)
        }
        Text(value, color = MaterialTheme.colorScheme.onBackground, fontSize = if (isTv) 16.sp else 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun SettingSwitch(
    label: String,
    description: String,
    checked: Boolean,
    isTv: Boolean,
    onChange: (Boolean) -> Unit
) {
    // The Switch is the row's ONE focus stop (1.2.0 sweep):
    // pre-1.2.0 the whole row was clickable with the Switch
    // inside it — a focusable child inside a focused container,
    // the focus-trap family. The row now only RINGS (tvRowFocus)
    // while its Switch holds focus.
    // Investigation #6: the row takes the same card chain as
    // SettingRow (surface + ring + 16dp inset) so both row kinds
    // share one left text edge and one composed look; the Switch
    // loses its OWN tvFocus — it carried a second scale+ring on
    // the page's smallest control, on top of the row's ring
    // (tvRowFocus's KDoc: the row ring IS the cue when an inner
    // control holds focus). Double chrome removed; the Switch
    // itself stays the focus stop.
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(SurfaceDark)
            .tvRowFocus(isTv, rowShape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = MaterialTheme.colorScheme.onBackground, fontSize = if (isTv) 20.sp else 18.sp)
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = if (isTv) 16.sp else 15.sp)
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
