package com.xanyme.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import com.xanyme.app.data.AniListAuth
import com.xanyme.app.data.AniListSync
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.SyncUiState
import com.xanyme.app.ui.components.SafeMargins
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.AccentPreset
import com.xanyme.app.ui.theme.AccentStore

// Material 3 motion tokens (PLAYER-M3-SPEC-150, the 1.5.0 player
// language the owner named as this screen's reference): Emphasized
// Decelerate entering, Emphasized Accelerate exiting, Medium-2
// 300 ms in / 200 ms out. The overlays on this screen ride them.
private val SettingsEmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val SettingsEmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

@Composable
fun SettingsScreen(isTv: Boolean, onOpenDiagnostics: () -> Unit = {}) {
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
    // Autoplay next episode (1.6.0 honesty pass): a REAL setting —
    // the player reads this same key (PlayerPrefs.KEY_AUTOPLAY_NEXT)
    // from this same default SharedPreferences store when an
    // episode opens. Default true is the shipped behaviour.
    var autoplay by remember {
        mutableStateOf(playerPrefs.getBoolean(PlayerPrefs.KEY_AUTOPLAY_NEXT, true))
    }
    // Subtitles by default (1.6.0 honesty pass): a REAL setting —
    // the switch reflects the GLOBAL subtitle preference
    // (PlayerPrefs.KEY_SUB_PREF: "auto" | "off" | "track:<key>"),
    // the value the player falls back to for shows without a
    // per-show memory. Displaying this screen never writes it: a
    // stored "track:<key>" choice survives untouched until the
    // viewer actually toggles, and toggling writes only "off"
    // (off) or "auto" (on).
    var storedSubPref by remember {
        mutableStateOf(playerPrefs.getString(PlayerPrefs.KEY_SUB_PREF, "auto") ?: "auto")
    }
    var subtitlesOn by remember { mutableStateOf(storedSubPref != "off") }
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
    // Accent picker (1.6.0): the row's value is AccentStore's
    // current preset NAME, read from its snapshot state — picking
    // a swatch in the dialog recolours the whole app live (the
    // theme is built from the same state in MainActivity).
    var accentOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = accentOpen) { accentOpen = false }
    // AniList door (1.10.0, Package B): the sign-in panel is a
    // full-screen overlay in this screen's existing overlay
    // idiom (like the screen-edges overlay below). aniListAuthTick
    // is bumped whenever the stored session changes (sign-in
    // completes, sign-out confirms) so the door re-reads
    // AniListAuth and re-renders in its new state.
    var aniListPanelOpen by remember { mutableStateOf(false) }
    var aniListAuthTick by remember { mutableStateOf(0) }
    BackHandler(enabled = aniListPanelOpen) { aniListPanelOpen = false }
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

    // Material 3 rebuild (1.6.0, workstream S): one grouped list,
    // ~60% of the screen wide on TV. Rows are M3 Surfaces speaking
    // in colorScheme + typography roles (see SettingRow /
    // SettingSwitch below); group headings and values follow the
    // accent discipline — violet only for its four jobs.
    Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier
            .fillMaxHeight()
            .then(if (isTv) Modifier.fillMaxWidth(0.6f) else Modifier.fillMaxWidth())
            .padding(horizontal = sidePad),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                "Settings",
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = if (isTv) 32.sp else 28.sp
                ),
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
            )
        }
        item { SettingGroup("Playback") }
        item {
            // The first row now carries the screen's latched
            // initial-focus claim (it rode the Playback group's
            // old first row, removed as a dead row by the 1.6.0
            // honesty pass).
            SettingSwitch(
                "Autoplay next episode", "Start the next episode automatically", autoplay,
                isTv = isTv,
                modifier = if (isTv) Modifier.focusRequester(firstRowFocusRequester) else Modifier
            ) {
                autoplay = it
                playerPrefs.edit().putBoolean(PlayerPrefs.KEY_AUTOPLAY_NEXT, it).apply()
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
            SettingSwitch("Subtitles by default", "Show subtitles when the source offers them", subtitlesOn, isTv = isTv) {
                subtitlesOn = it
                storedSubPref = if (it) "auto" else "off"
                playerPrefs.edit().putString(PlayerPrefs.KEY_SUB_PREF, storedSubPref).apply()
            }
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
            SettingRow(
                "Accent colour",
                "The colour used for buttons, focus and progress",
                AccentStore.current.name,
                isTv = isTv
            ) { accentOpen = true }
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
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        item {
            AniListDoor(
                isTv = isTv,
                authTick = aniListAuthTick,
                onOpenSignIn = { aniListPanelOpen = true },
                onAuthChanged = { aniListAuthTick++ }
            )
        }
        item { SettingGroup("About") }
        item {
            // Display-only: the version is information, not an
            // action, so it is NOT a SettingRow — no dead click
            // target, no focus stop (1.6.0 dead-row sweep; the
            // The account placeholder row was removed outright in the same
            // sweep — sync is not a shipped feature).
            SettingInfoRow(
                "Version",
                "Xanyme for Android + Android TV",
                com.xanyme.app.data.UpdateNotice.currentVersion(context).ifEmpty { "1.3.0" },
                isTv = isTv
            )
        }
        item {
            Text(
                "Data from AniList",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp, bottom = 48.dp)
            )
        }
    }
    if (accentOpen) {
        AccentPickerDialog(
            isTv = isTv,
            current = AccentStore.current,
            onPick = { preset ->
                AccentStore.select(context, preset)
                accentOpen = false
            },
            onDismiss = { accentOpen = false }
        )
    }
    AnimatedVisibility(
        visible = edgesOpen,
        enter = fadeIn(tween(durationMillis = 300, easing = SettingsEmphasizedDecelerate)),
        exit = fadeOut(tween(durationMillis = 200, easing = SettingsEmphasizedAccelerate))
    ) {
        // The edges overlay: a frame in the primary colour at the
        // candidate margin over black. If any side of the frame is
        // cut off by the TV, "Bring the frame in" steps the margin
        // up until the whole frame is visible; confirming saves it
        // as the app-wide TV margin. This stays a full-screen
        // overlay, NOT a dialog — the frame must reach the real
        // screen edges to test them, which no AlertDialog can do.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(edgesCandidate.dp)
                    .border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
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
                    "Can you see the whole frame?",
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
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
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
                    Button(
                        onClick = {
                            SafeMargins.save(context, edgesCandidate)
                            edgesOpen = false
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) {
                        Text("Use this margin", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    TextButton(
                        onClick = { edgesOpen = false },
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(24.dp))
                    ) {
                        Text("Cancel", color = Color.White, fontSize = 16.sp)
                    }
                }
            }
        }
    }
    AnimatedVisibility(
        visible = aniListPanelOpen,
        enter = fadeIn(tween(durationMillis = 300, easing = SettingsEmphasizedDecelerate)),
        exit = fadeOut(tween(durationMillis = 200, easing = SettingsEmphasizedAccelerate))
    ) {
        // The AniList sign-in panel (1.10.0, Package B): a
        // full-screen overlay in the same idiom as the edges
        // overlay above — the WebView sign-in page and its
        // steps do not fit an AlertDialog on a TV. Back
        // dismisses at any point (the panel carries its own
        // BackHandler, and this screen's handler above covers
        // the same state).
        AniListSignInPanel(
            isTv = isTv,
            onDismiss = { aniListPanelOpen = false },
            onSignedIn = {
                aniListPanelOpen = false
                aniListAuthTick++
            }
        )
    }
    }
}

/**
 * The accent swatch picker (1.6.0): an M3 AlertDialog in the
 * app's dialog idiom (PairingDialog's shape) — one focusable
 * row per preset, a real colour swatch, the current preset
 * marked with a check and holding initial focus on TV.
 * Choosing one persists through AccentStore and closes; the
 * whole app recomposes in the new accent behind the dialog.
 */
@Composable
private fun AccentPickerDialog(
    isTv: Boolean,
    current: AccentPreset,
    onPick: (AccentPreset) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                "Accent colour",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = if (isTv) 24.sp else 20.sp
                )
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = if (isTv) 420.dp else 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(AccentStore.presets, key = { it.name }) { preset ->
                    val selected = preset.name == current.name
                    val rowShape = RoundedCornerShape(12.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .tvRowFocus(isTv, rowShape)
                            .then(
                                if (isTv && selected) Modifier.tvInitialFocusIf(true)
                                else Modifier
                            )
                            .clickable { onPick(preset) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(preset.color)
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            2.dp,
                                            MaterialTheme.colorScheme.onSurface,
                                            CircleShape
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                        )
                        Text(
                            preset.name,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 16.dp)
                        )
                        if (selected) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = "Current accent",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.primary, fontSize = 16.sp)
            }
        }
    )
}

/**
 * The AniList door (1.10.0, Package B — spec 190 §4): a new
 * group between "Your data" and "About", built only from the
 * existing SettingGroup / SettingRow / SettingInfoRow
 * components. Three states, all read live from [AniListAuth]
 * (the dedicated token store) plus [AniListSync.uiState]:
 *
 *  - Signed out: one row, "Sign in" → the sign-in panel.
 *  - Signed in: the account as a display-only info row (the
 *    Version-row pattern), "Sync now" (its description is the
 *    last-sync summary, or the running text while a run is in
 *    flight — activating it then starts no second run), and
 *    "Sign out" behind a confirm dialog.
 *  - Expired: the account row's value becomes "Sign-in
 *    expired" and Sync now is replaced by "Sign in again";
 *    Sign out remains.
 *
 * [authTick] is the caller's re-read counter: it changes when
 * the panel completes a sign-in or a sign-out confirms, and
 * reading it here makes those changes recompose the door.
 * Tests seed the real [AniListAuth] store under Robolectric
 * and compose this door directly.
 */
@Composable
internal fun AniListDoor(
    isTv: Boolean,
    authTick: Int = 0,
    onOpenSignIn: () -> Unit,
    onAuthChanged: () -> Unit
) {
    val context = LocalContext.current
    val doorScope = rememberCoroutineScope()
    val syncUiState by AniListSync.uiState.collectAsState()
    var signOutConfirmOpen by remember { mutableStateOf(false) }
    var localTick by remember { mutableStateOf(0) }
    // Read on every recomposition; authTick / localTick /
    // syncUiState changing is what re-reads them.
    val stateTick = authTick + localTick
    val signedIn = stateTick.let { AniListAuth.isSignedIn(context) }
    val expired = signedIn && AniListAuth.isExpired(context)
    val username = AniListAuth.username(context).orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingGroup("AniList")
        when {
            !signedIn -> {
                SettingRow(
                    "AniList",
                    "Sync your library with your AniList list",
                    "Sign in",
                    isTv = isTv
                ) { onOpenSignIn() }
            }
            expired -> {
                SettingInfoRow(
                    "AniList account",
                    "Signed in to AniList",
                    "Sign-in expired",
                    isTv = isTv
                )
                SettingRow(
                    "Sign in again",
                    "Your AniList sign-in has expired",
                    "Sign in",
                    isTv = isTv
                ) { onOpenSignIn() }
                SettingRow(
                    "Sign out",
                    "Stop syncing with AniList — your library stays on this TV",
                    "Sign out",
                    isTv = isTv
                ) { signOutConfirmOpen = true }
            }
            else -> {
                SettingInfoRow(
                    "AniList account",
                    "Signed in to AniList",
                    username,
                    isTv = isTv
                )
                val running = syncUiState as? SyncUiState.Running
                SettingRow(
                    "Sync now",
                    running?.text
                        ?: AniListAuth.lastSyncSummary(context)
                        ?: "Not synced yet",
                    "Sync",
                    isTv = isTv
                ) {
                    // A run already in flight is not re-entered:
                    // the facade's uiState is the guard.
                    if (syncUiState !is SyncUiState.Running) {
                        doorScope.launch {
                            AniListSync.syncNow(context, full = true)
                            localTick++
                        }
                    }
                }
                SettingRow(
                    "Sign out",
                    "Stop syncing with AniList — your library stays on this TV",
                    "Sign out",
                    isTv = isTv
                ) { signOutConfirmOpen = true }
            }
        }
    }
    if (signOutConfirmOpen) {
        AlertDialog(
            onDismissRequest = { signOutConfirmOpen = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    "Sign out of AniList",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = if (isTv) 24.sp else 20.sp
                    )
                )
            },
            text = {
                Text(
                    "Your library stays on this TV. Xanyme will stop reading and updating your AniList list.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        signOutConfirmOpen = false
                        doorScope.launch {
                            AniListAuth.signOut(context)
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    AppDatabase.get(context).anilistSync().clear()
                                }
                            }
                            localTick++
                            onAuthChanged()
                        }
                    }
                ) {
                    Text(
                        "Sign out",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 16.sp
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { signOutConfirmOpen = false }) {
                    Text(
                        "Cancel",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 16.sp
                    )
                }
            }
        )
    }
}

@Composable
private fun SettingGroup(title: String) {
    // White, not violet (accent discipline, 1.1.9): a group heading
    // is not one of the accent's four jobs. M3 role: titleSmall.
    Text(
        title.uppercase(),
        color = MaterialTheme.colorScheme.onBackground,
        style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 1.sp),
        modifier = Modifier.padding(top = 16.dp, bottom = 2.dp)
    )
}

/**
 * The shared row geometry (SettingsFocusClipContractTest pins
 * it): an M3 Surface card, tvRowFocus (ring + tint, NO scale —
 * drawn bounds can never exceed layout bounds), and the text
 * inset 16dp inside the ring, so the value ends at a visible
 * edge instead of the LazyColumn's clip edge. Headline /
 * supporting / trailing speak in typography + colorScheme
 * roles (1.6.0 M3 rebuild).
 */
@Composable
internal fun SettingRow(
    label: String,
    description: String,
    value: String,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val rowShape = RoundedCornerShape(12.dp)
    Surface(
        shape = rowShape,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            // The caller's modifier (the first row's latch
            // FocusRequester) rides HERE, on the clickable —
            // the focusable element — exactly as it did when
            // the row was a bare Row.
            modifier = modifier
                .fillMaxWidth()
                .tvRowFocus(isTv, rowShape)
                .clickable { onClick() }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    label,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = if (isTv) 20.sp else 18.sp
                    )
                )
                Text(
                    description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = if (isTv) 16.sp else 15.sp
                    )
                )
            }
            Text(
                value,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = if (isTv) 16.sp else 15.sp,
                    fontWeight = FontWeight.Medium
                )
            )
        }
    }
}

/**
 * Display-only sibling of [SettingRow]: same card, same text
 * edge, but no click target and no focus stop — for values
 * that are information, not actions (the version row).
 */
@Composable
private fun SettingInfoRow(
    label: String,
    description: String,
    value: String,
    isTv: Boolean
) {
    val rowShape = RoundedCornerShape(12.dp)
    Surface(
        shape = rowShape,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    label,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = if (isTv) 20.sp else 18.sp
                    )
                )
                Text(
                    description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = if (isTv) 16.sp else 15.sp
                    )
                )
            }
            Text(
                value,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = if (isTv) 16.sp else 15.sp,
                    fontWeight = FontWeight.Medium
                )
            )
        }
    }
}

@Composable
internal fun SettingSwitch(
    label: String,
    description: String,
    checked: Boolean,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    onChange: (Boolean) -> Unit
) {
    // The Switch is the row's ONE focus stop (1.2.0 sweep):
    // pre-1.2.0 the whole row was clickable with the Switch
    // inside it — a focusable child inside a focused container,
    // the focus-trap family. The row now only RINGS (tvRowFocus)
    // while its Switch holds focus, and the Switch itself
    // carries no second tvFocus ring (tvRowFocus's KDoc: the
    // row ring IS the cue when an inner control holds focus).
    // 1.6.0: the same card as SettingRow, the Switch coloured
    // purely from colorScheme roles.
    val rowShape = RoundedCornerShape(12.dp)
    Surface(
        shape = rowShape,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .tvRowFocus(isTv, rowShape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    label,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = if (isTv) 20.sp else 18.sp
                    )
                )
                Text(
                    description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = if (isTv) 16.sp else 15.sp
                    )
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                // The caller's modifier rides the Switch — the
                // row's one focusable element (mirrors SettingRow,
                // whose modifier rides its clickable).
                modifier = modifier,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    checkedBorderColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outline
                )
            )
        }
    }
}
