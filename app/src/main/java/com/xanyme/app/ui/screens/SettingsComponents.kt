package com.xanyme.app.ui.screens


import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.xanyme.app.data.AniListAuth
import com.xanyme.app.data.AniListSync
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.ExternalPlayer
import com.xanyme.app.data.LoadedExtensions
import com.xanyme.app.data.MalAuth
import com.xanyme.app.data.MalSync
import com.xanyme.app.data.primaryTrackerWarning
import com.xanyme.app.data.PlaybackCache
import com.xanyme.app.data.PlaybackSettings
import com.xanyme.app.data.SourceHealth
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.data.SyncUiState
import com.xanyme.app.data.UpdateNotice
import com.xanyme.app.ui.tv.TvColors
import com.xanyme.app.ui.tv.du
import com.xanyme.app.ui.tv.su
import com.xanyme.app.ui.tv.tvRowFocus as tvFrameRowFocus
import com.xanyme.app.ui.tv.tvPillFocus
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.tv.LocalTvFocusReporter
import com.xanyme.app.ui.tv.LocalTvShellFocus
import com.xanyme.app.ui.tv.TvPageFocusHost
import com.xanyme.app.ui.components.SafeMargins
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.AccentPreset
import com.xanyme.app.ui.theme.AccentStore
import com.xanyme.app.ui.theme.AppearanceStore

// ============================================================
// Settings components and tracker doors
// Owns: Telegram door, account card, AniList/MAL doors, setting rows/switches
// Must never break: login doors audit-exact, D-pad/touch both reach every row
// Split out of the original big file in the 1.22.55 code-cleaning
// update. Behaviour-preserving move only — same package, same
// names, no logic change. See CODEMAP.md at the repo root.
// ============================================================

/** One tap to the Xreader & Xanyme Telegram group (Round 1).
 *  A plain VIEW intent: Telegram if installed, the browser
 *  otherwise; no browser at all (some TV boxes) fails quietly
 *  instead of crashing Settings. */
internal fun openTelegramGroup(context: Context) {
    // Patch 5 sweep: no browser/Telegram (some TV
    // boxes) failed quietly — the tap looked dead.
    val opened = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/xreader_xanyme"))
        )
    }.isSuccess
    if (!opened) {
        android.widget.Toast.makeText(
            context,
            "No app here can open the Telegram " +
                "group — it is t.me/xreader_xanyme",
            android.widget.Toast.LENGTH_LONG
        ).show()
    }
}

/** Patch 5 sweep: plain toast for a Settings tap
 *  whose work failed — never a silent no-op. */
internal fun settingsPlainToast(
    context: Context,
    message: String
) {
    android.widget.Toast.makeText(
        context, message,
        android.widget.Toast.LENGTH_LONG
    ).show()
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
internal fun AccentPickerDialog(
    isTv: Boolean,
    current: AccentPreset,
    onPick: (AccentPreset) -> Unit,
    onDismiss: () -> Unit
) {
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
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
                    .heightIn(
                        max = if (isTv) 420.dp else minOf(
                            360.dp, (ad.heightDp * 0.55f).dp
                        )
                    ),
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
            TextButton(shape = RoundedCornerShape(12.dp), onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.primary, fontSize = 16.sp)
            }
        }
    )
}

/**
 * One compact account card (accounts declutter): the tracker
 * name and account on the header line, the last-sync line
 * under it, and the actions — Sync now / Sign in (again) and
 * Sign out — as buttons INSIDE the same card. This replaces
 * the old three separate rows per tracker (account info row +
 * Sync now row + Sign out row) on the phone list; the TV hub
 * draws the same shape in frame units ([TvAccountCard]).
 * Presentation only: sign-in, sync and sign-out still run
 * through the exact callbacks the doors pass in.
 */
@Composable
internal fun AccountCard(
    trackerName: String,
    signedIn: Boolean,
    expired: Boolean,
    username: String,
    signedOutLine: String,
    lastSyncLine: String?,
    syncRunning: Boolean,
    isTv: Boolean,
    onOpenSignIn: () -> Unit,
    onSync: () -> Unit,
    onSignOutRequest: () -> Unit
) {
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val cardShape = RoundedCornerShape(if (isTv) 12.dp else 24.dp)
    Surface(
        shape = cardShape,
        color = if (isTv) MaterialTheme.colorScheme.surface
            else com.xanyme.app.ui.components.Pack.Card,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(
                horizontal = if (isTv) 16.dp else ad.dp(16f),
                vertical = if (isTv) 14.dp else ad.dp(14f)
            )) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (signedIn && username.isNotBlank()) {
                        Text(
                            username.take(1).uppercase(),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Icon(
                            Icons.Filled.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .weight(1f)
                ) {
                    Text(
                        if (signedIn) "$trackerName account" else trackerName,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = if (isTv) 20.sp else ad.sp(18f)
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        when {
                            !signedIn -> signedOutLine
                            expired -> "Sign-in expired"
                            username.isNotBlank() -> username
                            else -> "Signed in to $trackerName"
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = if (isTv) 16.sp else ad.sp(15f)
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (signedIn && !expired && lastSyncLine != null) {
                        Text(
                            lastSyncLine,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = if (isTv) 15.sp else 14.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    !signedIn -> {
                        Button(
                            onClick = onOpenSignIn,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.tvFocus(isTv, RoundedCornerShape(20.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                        ) {
                            Text("Sign in", maxLines = 1, softWrap = false)
                        }
                    }
                    expired -> {
                        TextButton(shape = RoundedCornerShape(12.dp), 
                            onClick = onSignOutRequest,
                            modifier = Modifier.tvFocus(isTv, RoundedCornerShape(20.dp))
                        ) {
                            Text("Sign out", maxLines = 1, softWrap = false)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onOpenSignIn,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.tvFocus(isTv, RoundedCornerShape(20.dp), ringColor = MaterialTheme.colorScheme.onPrimary)
                        ) {
                            Text("Sign in again", maxLines = 1, softWrap = false)
                        }
                    }
                    else -> {
                        TextButton(shape = RoundedCornerShape(12.dp), 
                            onClick = onSignOutRequest,
                            modifier = Modifier.tvFocus(isTv, RoundedCornerShape(20.dp))
                        ) {
                            Text("Sign out", maxLines = 1, softWrap = false)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onSync,
                            // A run in flight disables the button
                            // (the doors also guard re-entry), so
                            // the state reads at a glance instead
                            // of a tap that silently does nothing.
                            enabled = !syncRunning,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.tvFocus(isTv, RoundedCornerShape(20.dp))
                        ) {
                            Icon(
                                Icons.Filled.Sync,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (syncRunning) "Syncing…" else "Sync now",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The primary-tracker choice as one simple segmented control
 * (accounts declutter): AniList | MyAnimeList in a single
 * pill, the current one filled. AniList is the default
 * primary; progress still goes to both when both are
 * connected — the choice only settles a status difference at
 * equal progress (the sync facades' rule, unchanged).
 */
@Composable
internal fun PrimaryTrackerSegmented(
    primaryTracker: String,
    onPrimaryTrackerChange: (String) -> Unit
) {
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val cardShape = RoundedCornerShape(12.dp)
    Surface(
        shape = cardShape,
        color = com.xanyme.app.ui.components.Pack.Card,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = ad.dp(16f), vertical = ad.dp(14f)
            )
        ) {
            Text(
                "Primary tracker",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp)
            )
            val warningContext = androidx.compose.ui.platform.LocalContext.current
            Text(
                primaryTrackerWarning(
                    primaryIsMal = primaryTracker == MalAuth.TRACKER_MAL,
                    aniListUser = AniListAuth.username(warningContext)
                        ?.takeIf {
                            AniListAuth.isSignedIn(warningContext) &&
                                !AniListAuth.isExpired(warningContext)
                        },
                    malUser = MalAuth.username(warningContext)
                        ?.takeIf {
                            MalAuth.isSignedIn(warningContext) &&
                                !MalAuth.isExpired(warningContext)
                        }
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp)
            )
            com.xanyme.app.ui.components.MobileSegmented(
                options = listOf("AniList", "MyAnimeList"),
                selectedIndex = if (primaryTracker == MalAuth.TRACKER_MAL) 1 else 0,
                onSelect = { index ->
                    onPrimaryTrackerChange(
                        if (index == 1) MalAuth.TRACKER_MAL else MalAuth.TRACKER_ANILIST
                    )
                },
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}

/**
 * The AniList door (1.10.0, Package B — spec 190 §4), now one
 * compact [AccountCard]. Three states, all read live from
 * [AniListAuth] (the dedicated token store) plus
 * [AniListSync.uiState]:
 *
 *  - Signed out: the card offers "Sign in" → the sign-in panel.
 *  - Signed in: account name, the last-sync line (or the
 *    running text while a run is in flight), "Sync now" and
 *    "Sign out" (behind a confirm dialog) inside the card.
 *  - Expired: "Sign-in expired" and "Sign in again" replace
 *    Sync now; Sign out remains.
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
    showGroup: Boolean = true,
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
    val running = syncUiState as? SyncUiState.Running
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showGroup) SettingGroup("AniList", isTv)
        AccountCard(
            trackerName = "AniList",
            signedIn = signedIn,
            expired = expired,
            username = username,
            signedOutLine = "Sync your library with your AniList list",
            lastSyncLine = running?.text
                ?: AniListAuth.lastSyncSummary(context)
                ?: "Not synced yet",
            syncRunning = running != null,
            isTv = isTv,
            onOpenSignIn = onOpenSignIn,
            onSync = {
                // A run already in flight is not re-entered:
                // the facade's uiState is the guard.
                if (syncUiState !is SyncUiState.Running) {
                    doorScope.launch {
                        AniListSync.syncNow(context, full = true)
                        localTick++
                    }
                }
            },
            onSignOutRequest = { signOutConfirmOpen = true }
        )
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
                    "Your library stays on this device. Xanyme will stop reading and updating your AniList list.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            confirmButton = {
                TextButton(shape = RoundedCornerShape(12.dp), 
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
                // Safe action claims first (1.22.8): a stray
                // OK must never sign the viewer out.
                TextButton(shape = RoundedCornerShape(12.dp), 
                    onClick = { signOutConfirmOpen = false },
                    modifier = Modifier.tvInitialFocusIf(isTv)
                ) {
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

/**
 * The MyAnimeList door (Round 1): AniListDoor's three states
 * for the optional second tracker, as one compact
 * [AccountCard]. AniList is the default primary; signing in
 * to MAL never changes that by itself — the choice lives in
 * [PrimaryTrackerSegmented] beside the cards. [authTick] is
 * the caller's re-read counter, exactly as in AniListDoor.
 */
@Composable
internal fun MalDoor(
    isTv: Boolean,
    authTick: Int = 0,
    showGroup: Boolean = true,
    onOpenSignIn: () -> Unit,
    onAuthChanged: () -> Unit
) {
    val context = LocalContext.current
    val doorScope = rememberCoroutineScope()
    val syncUiState by MalSync.uiState.collectAsState()
    var signOutConfirmOpen by remember { mutableStateOf(false) }
    var localTick by remember { mutableStateOf(0) }
    val stateTick = authTick + localTick
    val signedIn = stateTick.let { MalAuth.isSignedIn(context) }
    val expired = signedIn && MalAuth.isExpired(context)
    val username = MalAuth.username(context).orEmpty()
    val running = syncUiState as? SyncUiState.Running
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showGroup) SettingGroup("MyAnimeList", isTv)
        AccountCard(
            trackerName = "MyAnimeList",
            signedIn = signedIn,
            expired = expired,
            username = username,
            signedOutLine = "Optional second list — sync your library with MyAnimeList too",
            lastSyncLine = running?.text
                ?: MalAuth.lastSyncSummary(context)
                ?: "Not synced yet",
            syncRunning = running != null,
            isTv = isTv,
            onOpenSignIn = onOpenSignIn,
            onSync = {
                if (syncUiState !is SyncUiState.Running) {
                    doorScope.launch {
                        MalSync.syncNow(context, full = true, manual = true)
                        localTick++
                    }
                }
            },
            onSignOutRequest = { signOutConfirmOpen = true }
        )
    }
    if (signOutConfirmOpen) {
        AlertDialog(
            onDismissRequest = { signOutConfirmOpen = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    "Sign out of MyAnimeList",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = if (isTv) 24.sp else 20.sp
                    )
                )
            },
            text = {
                Text(
                    "Your library stays on this device. Xanyme will stop reading and updating your MyAnimeList list.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            confirmButton = {
                TextButton(shape = RoundedCornerShape(12.dp), 
                    onClick = {
                        signOutConfirmOpen = false
                        MalAuth.signOut(context)
                        localTick++
                        onAuthChanged()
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
                // Safe action claims first (1.22.8): a stray
                // OK must never sign the viewer out.
                TextButton(shape = RoundedCornerShape(12.dp), 
                    onClick = { signOutConfirmOpen = false },
                    modifier = Modifier.tvInitialFocusIf(isTv)
                ) {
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
internal fun SettingGroup(title: String, isTv: Boolean = false) {
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    // White, not violet (accent discipline, 1.1.9): a group heading
    // is not one of the accent's four jobs. M3 role: titleSmall.
    Text(
        title.uppercase(),
        color = if (isTv) MaterialTheme.colorScheme.onSurfaceVariant
            else com.xanyme.app.ui.components.Pack.Muted,
        fontSize = if (isTv) 13.sp else ad.sp(13f),
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(
            start = 6.dp,
            top = if (isTv) 20.dp else ad.dp(20f),
            bottom = if (isTv) 8.dp else ad.dp(8f)
        )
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
    // 1.18.3 M3 phone rebuild: a real button tapped
    // directly, instead of hunting the whole row. TV
    // keeps the value text + row select (D-pad).
    trailingButton: String? = null,
    onClick: () -> Unit
) {
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val rowShape = RoundedCornerShape(if (isTv) 12.dp else 24.dp)
    Surface(
        shape = rowShape,
        color = if (isTv) MaterialTheme.colorScheme.surface else com.xanyme.app.ui.components.Pack.Card,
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
                .padding(
                horizontal = if (isTv) 16.dp else ad.dp(16f),
                vertical = if (isTv) 14.dp else ad.dp(14f)
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    label,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = if (isTv) 20.sp else ad.sp(18f)
                    )
                )
                Text(
                    description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = if (isTv) 16.sp else ad.sp(15f)
                    )
                )
            }
            if (!isTv && trailingButton != null) {
                if (value.isNotBlank() && value != trailingButton) {
                    Text(
                        value,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                OutlinedButton(
                    onClick = onClick,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(trailingButton, maxLines = 1, softWrap = false)
                }
            } else {
                // Gap so the description never runs into the
                // value (owner photo: "TV48dp", "your Standard").
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    value,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = if (isTv) 16.sp else ad.sp(15f),
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * M3 choice row (1.18.3 phone Settings rebuild): headline
 * + supporting text + inline FilterChips tapped directly
 * — no cycle-on-row-tap, every option visible, the
 * current one filled. Phone only; TV keeps its picker.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingChoiceRow(
    label: String,
    description: String,
    options: List<Pair<String, String>>,
    selected: String,
    isTv: Boolean = false,
    onSelect: (String) -> Unit
) {
    // Pack styling is phone-only, like SettingRow beside it;
    // TV keeps the shipped surface + 12dp shape.
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val rowShape = RoundedCornerShape(if (isTv) 12.dp else 24.dp)
    Surface(
        shape = rowShape,
        color = if (isTv) MaterialTheme.colorScheme.surface
            else com.xanyme.app.ui.components.Pack.Card,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(
                horizontal = if (isTv) 16.dp else ad.dp(16f),
                vertical = if (isTv) 14.dp else ad.dp(14f)
            )) {
            Text(
                label,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = if (isTv) 18.sp else ad.sp(18f)
                )
            )
            Text(
                description,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = if (isTv) 15.sp else ad.sp(15f)
                )
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth()
                    .padding(top = if (isTv) 12.dp else ad.dp(12f)),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for ((value, optionLabel) in options) {
                    val isSelected = value == selected
                    FilterChip(shape = RoundedCornerShape(12.dp), 
                        selected = isSelected,
                        onClick = { onSelect(value) },
                        label = {
                            Text(
                                optionLabel,
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Medium
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        leadingIcon = if (isSelected) {
                            {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else {
                            null
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }
        }
    }
}

/**
 * Display-only sibling of [SettingRow]: same card, same text
 * edge, but no click target and no focus stop — for values
 * that are information, not actions (the version row).
 */
@Composable
internal fun SettingInfoRow(
    label: String,
    description: String,
    value: String,
    isTv: Boolean
) {
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val rowShape = RoundedCornerShape(if (isTv) 12.dp else 24.dp)
    Surface(
        shape = rowShape,
        color = if (isTv) MaterialTheme.colorScheme.surface else com.xanyme.app.ui.components.Pack.Card,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (isTv) 16.dp else ad.dp(16f),
                vertical = if (isTv) 14.dp else ad.dp(14f)
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    label,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = if (isTv) 20.sp else ad.sp(18f)
                    )
                )
                Text(
                    description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = if (isTv) 16.sp else ad.sp(15f)
                    )
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                value,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = if (isTv) 16.sp else ad.sp(15f),
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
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
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val rowShape = RoundedCornerShape(if (isTv) 12.dp else 24.dp)
    Surface(
        shape = rowShape,
        color = if (isTv) MaterialTheme.colorScheme.surface else com.xanyme.app.ui.components.Pack.Card,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .tvRowFocus(isTv, rowShape)
                // Phone: the whole row toggles AND the Switch
                // itself is tapped directly (M3). TV keeps
                // the Switch as the one focus stop.
                .then(
                    if (isTv) Modifier
                    else Modifier.clickable { onChange(!checked) }
                )
                .padding(
                horizontal = if (isTv) 16.dp else ad.dp(16f),
                vertical = if (isTv) 14.dp else ad.dp(14f)
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    label,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = if (isTv) 20.sp else ad.sp(18f)
                    )
                )
                Text(
                    description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = if (isTv) 16.sp else ad.sp(15f)
                    )
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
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

// ============================================================================
// The TV Settings hub (1.15.0, Zangetsu frame §3.8 as corrected by
// C-B14). Single column: wordmark header, the AniList account card,
// then ONE card with one row per section; a section tap pushes a
// full page (toolbar 72u, title 18u/700, hairline). The section set
// is Xanyme's real one only — Backup & restore · Sources · Playback ·
// Interface · Advanced · About — and every live row from the old
// list is homed in one of them (the mapping is in the build log).
// All values are design units through the foundation's du/su; the
// rows' focus is the frame's tvRowFocus accent halo, scale 1.0.
// ============================================================================

/**
 * The one poster-size setting (spec C-N5): "Poster size" —
 * Small / Standard / Large — driving Home rows and the Library
 * grid alike. It lives in the default SharedPreferences under
 * [KEY] (the store BackupStore round-trips wholesale), as the
 * raw value strings [SMALL] / [STANDARD] / [LARGE]; [STANDARD]
 * is the default when unset or unknown. Workers B (Home) and D
 * (Library) read this same key.
 */
object PosterSizeSetting {
    // Live tick (Appearance audit): current() reads it and
    // select() bumps it, so Home/Library/Search consumers
    // recompose on a pick instead of reading a stale plain
    // preference until some unrelated recomposition.
    private var tick by mutableStateOf(0)
    const val KEY = "poster_size"
    const val SMALL = "SMALL"
    const val STANDARD = "STANDARD"
    const val LARGE = "LARGE"
    val values: List<String> = listOf(SMALL, STANDARD, LARGE)

    fun current(context: Context): String {
        tick // subscribe composition readers to select()
        @Suppress("DEPRECATION")
        val stored = android.preference.PreferenceManager
            .getDefaultSharedPreferences(context).getString(KEY, null)
        return stored?.takeIf { it in values } ?: STANDARD
    }

    fun select(context: Context, value: String) {
        @Suppress("DEPRECATION")
        android.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .edit().putString(KEY, value).apply()
        tick++
    }

    fun label(value: String): String = when (value) {
        SMALL -> "Small"
        LARGE -> "Large"
        else -> "Standard"
    }

    /** The Home-row card scale for the value (C-B1/C-N5). */
    fun scaleFactor(value: String): Float = when (value) {
        SMALL -> 0.85f
        LARGE -> 1.15f
        else -> 1.0f
    }
}
