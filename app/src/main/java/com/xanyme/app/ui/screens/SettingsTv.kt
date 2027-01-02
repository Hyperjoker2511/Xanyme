package com.xanyme.app.ui.screens

import com.xanyme.app.ui.theme.motionIncoming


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
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.rememberUpdatedState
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
import com.xanyme.app.data.Additions12333
import com.xanyme.app.data.CacheCare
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
import com.xanyme.app.ui.components.SubtitlePreviewText
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.components.tvInitialFocusIf
import com.xanyme.app.ui.components.tvRowFocus
import com.xanyme.app.ui.theme.AccentPreset
import com.xanyme.app.ui.theme.AccentStore
import com.xanyme.app.ui.theme.AppearanceStore

// ============================================================
// Settings screen (TV)
// Owns: TV hub pages, cards, rows, switches and option picker
// Must never break: TV focus order, no forced purple, comfortable TV size not small
// Sections in this file: hub + pages | account cards |
// grouped-card rows | page scaffold + option picker.
// Deferred split (named, not done here): hub pages into
// SettingsTvPages.kt after TV proof — focus links stay
// in one file until then.
// Split out of the original big file in the 1.22.55 code-cleaning
// update. Behaviour-preserving move only — same package, same
// names, no logic change. See CODEMAP.md at the repo root.
// ============================================================

internal enum class TvSettingsPage(val title: String) {
    ACCOUNT("Backup & restore"),
    SOURCES("Sources"),
    PLAYBACK("Playback"),
    INTERFACE("Appearance"),
    ADVANCED("Advanced"),
    ABOUT("About")
}

/**
 * Patch C sub-page focus restore: the hub provides the
 * page gate plus the STABLE ROW ID of the row it should
 * land on (the remembered focused row, or the first row
 * on a fresh open) and a fallback gate on the first row.
 * Rows matching the id attach the gate; every sub-page
 * row reports its id on focus so the next return lands
 * on the same row at the same scroll. Id, not title
 * (fresh review P1-3): twin titles — two installed
 * sources with the same name — both attached the gate
 * under title matching, and the claim landed on
 * whichever twin composed last.
 */
internal class TvSettingsRestore(
    val gate: FocusGate,
    val rowId: String?,
    val fallbackGate: FocusGate,
    val fallbackRowId: String?,
    val onFocused: () -> Unit
)

/** Bounded restore claim (P1-3): the remembered row gets
 *  at most this long to attach + take focus; the first
 *  row is the fallback. The old claim() default waited
 *  10 s on a row that no longer exists (source removed,
 *  conditional row gone) with focus nowhere. */
internal const val TV_SETTINGS_RESTORE_CLAIM_MS = 600L

internal val LocalTvSettingsRestore =
    compositionLocalOf<TvSettingsRestore?> { null }

/** First focusable row id per sub-page (fresh open). */
internal fun tvSettingsFirstRowId(page: TvSettingsPage): String =
    when (page) {
        TvSettingsPage.ACCOUNT -> "Back up my data"
        TvSettingsPage.SOURCES ->
            LoadedExtensions.all().firstOrNull()
                ?.let { "source:${it.id}" }
                ?: "sources-empty"
        TvSettingsPage.PLAYBACK -> "Player"
        TvSettingsPage.INTERFACE -> "Theme"
        TvSettingsPage.ADVANCED -> "DNS-over-HTTPS"
        TvSettingsPage.ABOUT -> "Update"
    }

/** One pending frame option-picker request (title, value→label
 *  options, the current value, and where the pick goes). */
internal class TvPickerRequest(
    val title: String,
    val options: List<Pair<String, String>>,
    val current: String,
    val onPick: (String) -> Unit
)

/**
 * Row-by-row D-pad links for the TV Settings hub (1.22.13,
 * owner box proof: Down jumped to the nav rail skipping the
 * login buttons). Geometric search alone decides badly here:
 * the login pills are small and right-aligned inside their
 * cards, the primary-tracker segments are half-width, and
 * once the column pivots a focused row to ~30% the rail
 * items below-left are legal Down candidates when the next
 * row is not composed yet — so Down could leave the page
 * for the nav instead of stepping to the next row. Every
 * hub stop now names its Up/Down neighbour explicitly; a
 * neighbour that has not composed yet (below the fold)
 * scrolls its item back via the gate's restoreAction and
 * the press stays — never a geometric jump to the rail.
 * The full-width rows also name the rail gate as their
 * Left neighbour explicitly (geometric Left from a row
 * spanning the page is not a reliable rail exit); other
 * unnamed directions stay geometric (the page host's exit
 * wires Left to the rail) except where a same-row
 * neighbour is named.
 *
 * Resolution is LAZY, per press (reviewer hole): the old
 * shape resolved every named neighbour inside the
 * focusProperties builder, so evaluating the properties
 * fired restoreAction scrolls for directions nobody
 * pressed — composing the hub could scroll it to a
 * below-fold neighbour on entry. The link is now a focus
 * group whose exit lambda receives the ONE direction
 * being pressed and resolves only that neighbour;
 * unnamed directions answer Default (geometric/host)
 * without touching any gate.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun Modifier.tvHubLink(
    up: FocusGate? = null,
    down: FocusGate? = null,
    left: FocusGate? = null,
    right: FocusGate? = null,
    upCancel: Boolean = false,
    downCancel: Boolean = false,
    rightCancel: Boolean = false
): Modifier = this.focusProperties {
    exit = { direction ->
        fun resolve(gate: FocusGate): FocusRequester =
            if (gate.isAttached) {
                gate.requester
            } else {
                // Not composed yet: scroll its item into the
                // column and stay this press; the next press
                // lands on it. Cancel, never geometric search.
                // Only a LIVE restore is invoked — a gate from
                // a disposed hub visit scrolls nothing.
                if (gate.hasLiveRestore) {
                    runCatching { gate.restoreAction?.invoke() }
                }
                FocusRequester.Cancel
            }
        when (direction) {
            FocusDirection.Up ->
                if (upCancel) FocusRequester.Cancel
                else up?.let { resolve(it) } ?: FocusRequester.Default
            FocusDirection.Down ->
                if (downCancel) FocusRequester.Cancel
                else down?.let { resolve(it) } ?: FocusRequester.Default
            FocusDirection.Left ->
                left?.let { resolve(it) } ?: FocusRequester.Default
            FocusDirection.Right ->
                if (rightCancel) FocusRequester.Cancel
                else right?.let { resolve(it) } ?: FocusRequester.Default
            else -> FocusRequester.Default
        }
    }
}.focusGroup()

/**
 * Exit stops for the whole TV Settings body (1.22.13): Down
 * from the last row, Up from the first and Right from the
 * right edge STAY in Settings — geometric search used to
 * hand those presses to the nav rail (the rail items sit
 * below-left of a pivoted row). Left alone exits, through
 * the page host's wired exit to the rail, exactly as
 * before. Dialogs (picker, sign-in, sign-out confirm) are
 * separate windows and unaffected.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun Modifier.tvSettingsExitStops(): Modifier =
    // 1.22.14 (row 120 twin): same Enter-cancel trap as
    // Home — properties before group, Enter/Exit Default.
    this.focusProperties {
        exit = { direction ->
            when (direction) {
                FocusDirection.Left,
                FocusDirection.Enter,
                FocusDirection.Exit -> FocusRequester.Default
                else -> FocusRequester.Cancel
            }
        }
    }.focusGroup()

@Composable
internal fun TvSettingsHub(
    dnsMode: String,
    autoplay: Boolean,
    subtitlesOn: Boolean,
    audioLang: String,
    subLang: String,
    languageOptions: List<String>,
    backupStatus: String?,
    aniListAuthTick: Int,
    malAuthTick: Int,
    autoSkipOp: Boolean,
    autoSkipEd: Boolean,
    deleteWatchedDownloads: Boolean,
    primaryTracker: String,
    onOpenDiagnostics: () -> Unit,
    onDnsModeChange: (String) -> Unit,
    onAutoplayChange: (Boolean) -> Unit,
    onSubtitlesChange: (Boolean) -> Unit,
    onAudioLangChange: (String) -> Unit,
    onSubLangChange: (String) -> Unit,
    onOpenEdges: () -> Unit,
    onOpenAccent: () -> Unit,
    onOpenAniListPanel: () -> Unit,
    onAniListAuthChanged: () -> Unit,
    onOpenMalPanel: () -> Unit,
    onMalAuthChanged: () -> Unit,
    onAutoSkipOpChange: (Boolean) -> Unit,
    onAutoSkipEdChange: (Boolean) -> Unit,
    onDeleteWatchedDownloadsChange: (Boolean) -> Unit,
    onPrimaryTrackerChange: (String) -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit
) {
    val context = LocalContext.current
    val hubScope = rememberCoroutineScope()
    // Patch B Settings place: saveable, so the tab
    // saveState/restoreState helper returns to this
    // exact sub-page after a Home check (was plain
    // remember — discarded with the entry).
    var page by rememberSaveable {
        mutableStateOf<TvSettingsPage?>(null)
    }
    var picker by remember { mutableStateOf<TvPickerRequest?>(null) }

    // Playback additions (C-B8): the buffer preset and the cache
    // size are read from Worker E's PlaybackSettings / PlaybackCache
    // (data package). Their member names as built are preset() /
    // setPreset() and sizeBytes() / clear() — the task brief's
    // guessed names (bufferPreset getter) differ; these call sites
    // are the adapter, reconciled to E's shipped API.
    var bufferPresetName by remember {
        mutableStateOf(PlaybackSettings.preset(context).name)
    }
    var cacheBytes by remember { mutableStateOf(PlaybackCache.sizeBytes(context)) }
    var cacheStatus by remember {
        mutableStateOf(CacheCare.statusLine(context))
    }
    var posterSizeValue by remember {
        mutableStateOf(PosterSizeSetting.current(context))
    }
    var tvDefaultSpeed by remember {
        mutableStateOf(
            @Suppress("DEPRECATION")
            android.preference.PreferenceManager
                .getDefaultSharedPreferences(context)
                .getFloat(PlayerPrefs.KEY_SPEED, 1f)
        )
    }
    // Preferred server sub-type (1.22.9): same store the phone
    // row writes and the player's ranking reads — hard-sub
    // first by default, Soft/Dub as options.
    var tvPreferredSubType by remember {
        mutableStateOf(PlaybackSettings.preferredSubType(context))
    }
    var tvPreferredQuality by remember {
        mutableStateOf(PlaybackSettings.preferredQuality(context))
    }
    // Data saver + notifications (1.23.33): same stores
    // and same Additions12333 roads as the phone rows.
    var tvDataSaverOn by remember {
        mutableStateOf(Additions12333.isDataSaverOn(context))
    }
    var tvNotificationsOn by remember {
        mutableStateOf(
            Additions12333.notificationsEnabled(context)
        )
    }
    var tvNotificationStatus by remember {
        mutableStateOf<String?>(null)
    }
    var tvPriorityOrder by remember {
        mutableStateOf(
            com.xanyme.app.data.StreamEngine.storedPriority(context)
        )
    }
    // Player choice (external player): same store the phone
    // row writes and PlayerCore reads when an episode opens.
    @Suppress("DEPRECATION")
    val tvPlayerPrefs = remember {
        android.preference.PreferenceManager
            .getDefaultSharedPreferences(context)
    }
    var tvPlayerChoice by remember {
        mutableStateOf(ExternalPlayer.mode(tvPlayerPrefs))
    }
    var tvRememberedPlayerLabel by remember {
        mutableStateOf(
            ExternalPlayer.rememberedPlayer(tvPlayerPrefs)?.label
        )
    }
    // Patch F player rows' state — same keys the player
    // reads when an episode opens.
    var tvSkipMode by remember {
        mutableStateOf(PlayerPrefs.skipMode(tvPlayerPrefs))
    }
    var tvSkipSeconds by remember {
        mutableStateOf(PlayerPrefs.skipAmountSec(tvPlayerPrefs))
    }
    var tvMarkWatchedPercent by remember {
        mutableStateOf(
            PlayerPrefs.markWatchedPercent(tvPlayerPrefs)
        )
    }
    var tvDefaultFit by remember {
        mutableStateOf(
            tvPlayerPrefs.getInt(PlayerPrefs.KEY_RESIZE, 0)
        )
    }
    var tvTimeDisplay by remember {
        mutableStateOf(PlayerPrefs.timeDisplay(tvPlayerPrefs))
    }
    var tvSeekSec by remember {
        mutableStateOf(PlayerPrefs.tvSeekSec(tvPlayerPrefs))
    }
    var tvSubSize by remember {
        mutableStateOf(
            tvPlayerPrefs.getInt(PlayerPrefs.KEY_SUB_SIZE, 1)
        )
    }
    var tvSubPos by remember {
        mutableStateOf(
            tvPlayerPrefs.getInt(PlayerPrefs.KEY_SUB_POSITION, 1)
        )
    }
    var tvSubDelayRemember by remember {
        mutableStateOf(
            tvPlayerPrefs.getBoolean(
                PlayerPrefs.KEY_SUB_DELAY_REMEMBER_SERIES, false
            )
        )
    }
    // Same default prefs store as phone/player; refresh on
    // resume (pick made in the player shows here truthfully).
    DisposableEffect(context) {
        val activity = context as? ComponentActivity
        if (activity == null) {
            onDispose {}
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    tvPlayerChoice =
                        ExternalPlayer.mode(tvPlayerPrefs)
                    tvRememberedPlayerLabel = ExternalPlayer
                        .rememberedPlayer(tvPlayerPrefs)?.label
                    tvNotificationsOn = Additions12333
                        .notificationsEnabled(context)
                }
            }
            activity.lifecycle.addObserver(observer)
            onDispose { activity.lifecycle.removeObserver(observer) }
        }
    }
    var selfTestStatus by remember { mutableStateOf<String?>(null) }
    var updateAvailable by remember { mutableStateOf<String?>(null) }
    var updateChecked by remember { mutableStateOf(false) }
    // A failed check must READ as failed (1.17.11, audit D5),
    // never as "Up to date".
    var updateFailed by remember { mutableStateOf(false) }
    // Patch 5 sweep: the Update row showed the old
    // verdict while a check ran and accepted repeat
    // taps silently.
    var updateChecking by remember {
        mutableStateOf(false)
    }
    // Row 307 per-row: whole-map State unread at root;
    // each source row derives only its own status.
    val healthState = SourceHealth.statuses.collectAsState()
    // The account cards' Sync pills + last-sync lines read the
    // same facade state the phone doors read.
    val aniListSyncState by AniListSync.uiState.collectAsState()
    val malSyncState by MalSync.uiState.collectAsState()

    val hubGate = remember { FocusGate() }
    val pageGate = remember { FocusGate() }
    // First-row fallback for the bounded restore (P1-3).
    val pageFallbackGate = remember { FocusGate() }
    // 1.22.13 row-by-row hub chain: one counted gate per
    // hub stop, in visual order — AniList actions, MAL
    // actions, primary-tracker segments, then the six
    // settings rows. (The combined QR row left in
    // 1.22.15: each tracker sign-in carries its own QR
    // option now.) hubGate stays the AniList main action
    // (the entry claim's target, unchanged).
    val aniSignOutGate = remember { FocusGate() }
    val malGate = remember { FocusGate() }
    val malSignOutGate = remember { FocusGate() }
    val primaryAniGate = remember { FocusGate() }
    val primaryMalGate = remember { FocusGate() }
    val backupGate = remember { FocusGate() }
    val sourcesGate = remember { FocusGate() }
    val playbackGate = remember { FocusGate() }
    val appearanceGate = remember { FocusGate() }
    val advancedGate = remember { FocusGate() }
    val aboutGate = remember { FocusGate() }
    // The hub row that opened the current sub-page: Back
    // returns focus to THAT row (reviewer hole — it used to
    // always re-claim the AniList action at the top, however
    // far down the hub the viewer had travelled). Null until
    // a sub-page is opened; overwritten on every open.
    var hubReturnGate by remember { mutableStateOf<FocusGate?>(null) }
    val hubListState = androidx.compose.runtime.saveable
        .rememberSaveable(
            saver = androidx.compose.foundation.lazy
                .LazyListState.Saver
        ) {
            androidx.compose.foundation.lazy.LazyListState()
        }
    // Patch C place memory: each sub-page remembers its
    // scroll and focused row; leaving Settings records
    // the exact page, and returning inside 20 minutes
    // lands back there — after that, the hub.
    val pageListState = androidx.compose.runtime.saveable
        .rememberSaveable(
            saver = androidx.compose.foundation.lazy
                .LazyListState.Saver
        ) {
            androidx.compose.foundation.lazy.LazyListState()
        }
    var tvRestoreRowId by remember {
        mutableStateOf(
            page?.let { restored ->
                SettingsPlaceMemory
                    .tvFocusedRowIdByPage[restored.name]
                    ?: tvSettingsFirstRowId(restored)
            }
        )
    }
    var pendingPageScroll by remember {
        mutableStateOf(
            page?.let { restored ->
                SettingsPlaceMemory.tvPageScroll[restored.name]
            }
        )
    }
    fun savePagePlace() {
        val current = page ?: return
        SettingsPlaceMemory.tvPageScroll[current.name] =
            pageListState.firstVisibleItemIndex to
                pageListState.firstVisibleItemScrollOffset
    }
    fun openHubPage(target: TvSettingsPage, openingGate: FocusGate) {
        hubReturnGate = openingGate
        tvRestoreRowId = SettingsPlaceMemory
            .tvFocusedRowIdByPage[target.name]
            ?: tvSettingsFirstRowId(target)
        pendingPageScroll =
            SettingsPlaceMemory.tvPageScroll[target.name]
                ?: (0 to 0)
        page = target
    }
    fun closeHubPage() {
        savePagePlace()
        page = null
    }
    BackHandler(enabled = page != null && com.xanyme.app.ui.theme.LocalTabStageInteractive.current) { closeHubPage() }
    val currentTvPage by rememberUpdatedState(page)
    DisposableEffect(Unit) {
        onDispose {
            savePagePlace()
            SettingsPlaceMemory.tvPageName =
                currentTvPage?.name
            SettingsPlaceMemory.tvHubScrollIndex =
                hubListState.firstVisibleItemIndex
            SettingsPlaceMemory.tvHubScrollOffset =
                hubListState.firstVisibleItemScrollOffset
            SettingsPlaceMemory.tvPageScrollIndex =
                pageListState.firstVisibleItemIndex
            SettingsPlaceMemory.tvPageScrollOffset =
                pageListState.firstVisibleItemScrollOffset
            SettingsPlaceMemory.noteLeft(
                System.currentTimeMillis()
            )
        }
    }
    LaunchedEffect(Unit) {
        val now = System.currentTimeMillis()
        if (SettingsPlaceMemory.isExpired(now)) {
            SettingsPlaceMemory.clear()
            page = null
            tvRestoreRowId = null
            pendingPageScroll = null
            hubListState.scrollToItem(0)
            pageListState.scrollToItem(0)
        } else if (page == null &&
            SettingsPlaceMemory.tvPageName != null
        ) {
            // The saveable entry was discarded but the
            // place is still fresh: restore it whole.
            val restored = runCatching {
                TvSettingsPage.valueOf(
                    SettingsPlaceMemory.tvPageName!!
                )
            }.getOrNull()
            if (restored != null) {
                tvRestoreRowId = SettingsPlaceMemory
                    .tvFocusedRowIdByPage[restored.name]
                    ?: tvSettingsFirstRowId(restored)
                pendingPageScroll =
                    SettingsPlaceMemory.tvPageScrollIndex to
                        SettingsPlaceMemory.tvPageScrollOffset
                page = restored
            }
        }
    }
    // Restore liveness (1.22.15, the Home alive-holder
    // pattern): the hub gates below can outlive this page
    // in the coordinator's place memory; after a tab switch
    // disposes Settings their restore scrolls a dead list,
    // so the host must not wait on it (the returning visit
    // seeds fresh gates). Within the page — hub list below
    // the fold, or a sub-page open over the hub — this
    // composition is alive and the deep restore stands.
    val hubAlive = remember { booleanArrayOf(true) }
    DisposableEffect(hubAlive) {
        hubAlive[0] = true
        onDispose { hubAlive[0] = false }
    }
    // A chain neighbour below the fold is not composed:
    // its restore scrolls the hub item that holds it into
    // the column (item order in the hub LazyColumn below:
    // header, label, AniList card, spacer, MAL card,
    // spacer, primary card, label, settings card,
    // spacer).
    LaunchedEffect(hubListState) {
        fun restore(gate: FocusGate, item: Int) {
            gate.restoreLive = { hubAlive[0] }
            gate.restoreAction = {
                hubScope.launch {
                    runCatching { hubListState.scrollToItem(item) }
                }
            }
        }
        restore(hubGate, 2)
        restore(aniSignOutGate, 2)
        restore(malGate, 4)
        restore(malSignOutGate, 4)
        restore(primaryAniGate, 6)
        restore(primaryMalGate, 6)
        restore(backupGate, 8)
        restore(sourcesGate, 8)
        restore(playbackGate, 8)
        restore(appearanceGate, 8)
        restore(advancedGate, 8)
        restore(aboutGate, 8)
    }
    val shellFocusForEntry = LocalTvShellFocus.current
    LaunchedEffect(page) {
        SettingsPlaceMemory.tvPageName = page?.name
        // Arrival deadline binds these entry/restore
        // claims too (P1-3): while the viewer drives
        // the rail (cancelled token, or arrival past
        // its deadline) no claim lands; budgets are
        // capped to the window left. Sub-page open/
        // return (rail not focused) and explicit
        // entry are untouched.
        val coordinator = shellFocusForEntry
        val entryToken = coordinator?.entryToken
        // Captured with the token: a rail focus GAIN after
        // this effect starts means the viewer is driving
        // the rail again, so a claim still waiting on its
        // attach must stand down instead of stealing.
        val railFocusGeneration =
            coordinator?.railFocusGeneration
        fun claimAllowed(): Boolean =
            coordinator == null ||
                (coordinator.entryToken == entryToken &&
                    coordinator.railFocusGeneration ==
                    railFocusGeneration &&
                    entryToken != null &&
                    !coordinator.wasCancelledByUserRailInput(
                        entryToken
                    ) &&
                    com.xanyme.app.ui.tv.tvArrivalWindowOpen(
                        coordinator.entryOrigin,
                        coordinator.railFocused,
                        android.os.SystemClock.uptimeMillis(),
                        coordinator.tokenMintedAtMs
                    ))
        fun claimBudgetMs(capMs: Long): Long {
            if (coordinator == null ||
                coordinator.entryOrigin !=
                com.xanyme.app.ui.tv.TvClaimOrigin.ARRIVAL ||
                !coordinator.railFocused
            ) {
                return capMs
            }
            val remaining = coordinator.tokenMintedAtMs +
                com.xanyme.app.ui.tv
                    .TV_ARRIVAL_DEADLINE_MS -
                android.os.SystemClock.uptimeMillis()
            return minOf(capMs, remaining).coerceAtLeast(0L)
        }
        if (page != null) {
            pendingPageScroll?.let { place ->
                pageListState.scrollToItem(
                    place.first, place.second
                )
                pendingPageScroll = null
            }
            if (tvRestoreRowId != null) {
                // Bounded restore (P1-3): the remembered
                // row claims inside 600 ms (the claim waits
                // for its attach); a row that is gone (or
                // never lands) falls back to the page's
                // FIRST row — scrolled back to the top so
                // it actually composes — also bounded.
                // Focus is never nowhere for 10 s.
                val landed = claimAllowed() &&
                    pageGate.claim(
                        claimBudgetMs(
                            TV_SETTINGS_RESTORE_CLAIM_MS
                        ),
                        guard = { claimAllowed() }
                    )
                if (!landed && claimAllowed()) {
                    runCatching { pageListState.scrollToItem(0) }
                    if (claimAllowed()) {
                        pageFallbackGate.claim(
                            claimBudgetMs(
                                TV_SETTINGS_RESTORE_CLAIM_MS
                            ),
                            guard = { claimAllowed() }
                        )
                    }
                }
            }
        } else {
            // Hub entry AND sub-page return (1.22.11 fresh
            // review): Back from a sub-page disposed the
            // focused row and nothing re-claimed — focus
            // died and the next arrows wandered from
            // nowhere. Entry claims the hub's first action;
            // a sub-page return claims the row that opened
            // it, scrolling its item back first when the
            // hub recomposed without it (below the fold).
            val returnGate = hubReturnGate
            if (returnGate != null && !returnGate.isAttached &&
                returnGate.hasLiveRestore
            ) {
                runCatching { returnGate.restoreAction?.invoke() }
            }
            if (claimAllowed()) {
                (returnGate ?: hubGate).claim(
                    claimBudgetMs(1_500L),
                    guard = { claimAllowed() }
                )
            }
        }
        if (page == TvSettingsPage.ABOUT && !updateChecked) {
            updateChecked = true
            val result = withContext(Dispatchers.IO) {
                runCatching { UpdateNotice.checkDetailed(context) }.getOrNull()
            }
            updateAvailable =
                (result as? UpdateNotice.CheckResult.Available)?.version
            updateFailed = result is UpdateNotice.CheckResult.Failed
        }
    }

    fun openPicker(request: TvPickerRequest) {
        picker = request
    }

    // 1.17.10: the page host wraps the hub — its first
    // row's gate (hubGate) is the preferred AND fallback
    // target; sub-pages keep their own first-row claims.
    val focusReporter = LocalTvFocusReporter.current
    val shellFocus = LocalTvShellFocus.current
    // Every hub stop reports its gate, so Left to the rail
    // and Right back returns to the SAME row (before
    // 1.22.13 only the AniList action reported, and the
    // return always landed there).
    fun hubStop(gate: FocusGate, link: Modifier): Modifier =
        Modifier.focusGate(gate)
            .onFocusChanged { state ->
                if (state.isFocused) focusReporter?.invoke(gate)
            }
            .then(link)
    val aniSignedIn = aniListAuthTick.let { AniListAuth.isSignedIn(context) }
    val malSignedIn = malAuthTick.let { MalAuth.isSignedIn(context) }
    // Sync detail capture (1.23.16, row 637): the Sync
    // now return itself + pending counts, both trackers.
    var aniSyncResult by remember {
        mutableStateOf<String?>(null)
    }
    var malSyncResult by remember {
        mutableStateOf<String?>(null)
    }
    var aniPendingCount by remember {
        mutableStateOf<Int?>(null)
    }
    var malPendingCount by remember {
        mutableStateOf<Int?>(null)
    }
    LaunchedEffect(
        aniSignedIn, aniListAuthTick, aniListSyncState
    ) {
        aniPendingCount = if (aniSignedIn) {
            AniListSync.pendingCount(context)
        } else {
            null
        }
    }
    LaunchedEffect(malSignedIn, malAuthTick, malSyncState) {
        malPendingCount = if (malSignedIn) {
            MalSync.pendingCount(context)
        } else {
            null
        }
    }
    val settingsBody: @Composable () -> Unit = {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .tvSettingsExitStops()
            .background(TvColors.Bg)
            // Patch D Settings subpages (TV): incoming
            // hub/sub-page fades only, one tree, D-pad
            // live from frame one. Reduced 80, Off cut.
            .motionIncoming(
                page, isTv = true,
                animateFirst = false,
                wholeBlock = true
            )
    ) {
        val currentPage = page
        if (currentPage == null) {
            LazyColumn(state = hubListState, modifier = Modifier.fillMaxSize()) {
                item {
                    // Wordmark header (§3.8): the trailing "." is
                    // plain punctuation in the text colour — the
                    // Corrections block rules it is not an accent job.
                    Text(
                        "Xanyme.",
                        color = TvColors.Text,
                        fontSize = su(34f),
                        fontWeight = FontWeight.Bold,
                        letterSpacing = su(-0.5f),
                        modifier = Modifier.padding(
                            start = du(56f), top = du(24f),
                            end = du(48f), bottom = du(16f)
                        )
                    )
                }
                // Both trackers at the top (1.18.3, owner:
                // sign-in was buried), one compact card each
                // (accounts declutter): name, last-sync line,
                // Sync now / Sign in and Sign out inside the
                // card — no duplicate Account page behind it.
                // The hub gate rides the AniList card's main
                // action — the counted FocusGate, no raw
                // requestFocus.
                item { TvGroupLabel("Accounts & sync") }
                item {
                    val running = aniListSyncState as? SyncUiState.Running
                    TvAccountCard(
                        trackerName = "AniList",
                        signedIn = aniListAuthTick.let {
                            AniListAuth.isSignedIn(context)
                        },
                        expired = AniListAuth.isSignedIn(context) &&
                            AniListAuth.isExpired(context),
                        username = AniListAuth.username(context).orEmpty(),
                        signedOutText =
                            "Not signed in — sign in to sync your library",
                        lastSyncLine = running?.text
                            ?: aniSyncResult
                            ?: AniListAuth.lastSyncSummary(context)
                            ?: "Not synced yet",
                        detailLines = if (running != null) {
                            listOf(running.text)
                        } else {
                            com.xanyme.app.data.syncDetailLines(
                                AniListAuth.lastPullAt(context),
                                AniListAuth.lastPushAt(context),
                                aniPendingCount,
                                aniSyncResult ?: AniListAuth
                                    .lastSyncSummary(context)
                            )
                        },
                        brokenToken = AniListAuth
                            .hasBrokenToken(context),
                        syncRunning = running != null,
                        firstActionModifier = hubStop(
                            hubGate,
                            Modifier.tvHubLink(
                                upCancel = true,
                                down = malGate,
                                // Left reaches Sign out when it
                                // exists; signed out, Left exits
                                // to the rail as before.
                                left = if (aniSignedIn || AniListAuth.hasBrokenToken(context)) aniSignOutGate else null,
                                rightCancel = true
                            )
                        ),
                        signOutModifier = hubStop(
                            aniSignOutGate,
                            Modifier.tvHubLink(
                                upCancel = true,
                                down = if (malSignedIn || MalAuth.hasBrokenToken(context)) malSignOutGate else malGate,
                                right = hubGate
                            )
                        ),
                        onOpenSignIn = onOpenAniListPanel,
                        onSync = {
                            if (aniListSyncState !is SyncUiState.Running) {
                                hubScope.launch {
                                    aniSyncResult = AniListSync
                                        .syncNow(
                                            context, full = true,
                                            manual = true
                                        )
                                    onAniListAuthChanged()
                                }
                            }
                        },
                        onSignOutConfirmed = {
                            hubScope.launch {
                                AniListAuth.signOut(context)
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        AppDatabase.get(context)
                                            .anilistSync().clear()
                                    }
                                }
                                onAniListAuthChanged()
                            }
                        }
                    )
                }
                item { Box(modifier = Modifier.height(du(10f))) }
                item {
                    val running = malSyncState as? SyncUiState.Running
                    TvAccountCard(
                        trackerName = "MyAnimeList",
                        signedIn = malAuthTick.let {
                            MalAuth.isSignedIn(context)
                        },
                        expired = MalAuth.isSignedIn(context) &&
                            MalAuth.isExpired(context),
                        username = MalAuth.username(context).orEmpty(),
                        signedOutText =
                            "Not signed in — optional second list",
                        lastSyncLine = running?.text
                            ?: malSyncResult
                            ?: MalAuth.lastSyncSummary(context)
                            ?: "Not synced yet",
                        detailLines = if (running != null) {
                            listOf(running.text)
                        } else {
                            com.xanyme.app.data.syncDetailLines(
                                MalAuth.lastPullAt(context),
                                MalAuth.lastPushAt(context),
                                malPendingCount,
                                malSyncResult ?: MalAuth
                                    .lastSyncSummary(context)
                            )
                        },
                        brokenToken = MalAuth
                            .hasBrokenToken(context),
                        syncRunning = running != null,
                        firstActionModifier = hubStop(
                            malGate,
                            Modifier.tvHubLink(
                                up = hubGate,
                                down = primaryAniGate,
                                left = if (malSignedIn || MalAuth.hasBrokenToken(context)) malSignOutGate else null,
                                rightCancel = true
                            )
                        ),
                        signOutModifier = hubStop(
                            malSignOutGate,
                            Modifier.tvHubLink(
                                up = if (aniSignedIn || AniListAuth.hasBrokenToken(context)) aniSignOutGate else hubGate,
                                down = primaryAniGate,
                                right = malGate
                            )
                        ),
                        onOpenSignIn = onOpenMalPanel,
                        onSync = {
                            if (malSyncState !is SyncUiState.Running) {
                                hubScope.launch {
                                    malSyncResult = MalSync.syncNow(
                                        context,
                                        full = true,
                                        manual = true
                                    )
                                    onMalAuthChanged()
                                }
                            }
                        },
                        onSignOutConfirmed = {
                            MalAuth.signOut(context)
                            onMalAuthChanged()
                        }
                    )
                }
                item { Box(modifier = Modifier.height(du(10f))) }
                item {
                    TvPrimaryTrackerSegmented(
                        primaryTracker = primaryTracker,
                        onPrimaryTrackerChange = onPrimaryTrackerChange,
                        aniModifier = hubStop(
                            primaryAniGate,
                            Modifier.tvHubLink(
                                up = malGate,
                                down = appearanceGate,
                                right = primaryMalGate
                            )
                        ),
                        malModifier = hubStop(
                            primaryMalGate,
                            Modifier.tvHubLink(
                                up = malGate,
                                down = appearanceGate,
                                left = primaryAniGate,
                                rightCancel = true
                            )
                        )
                    )
                }
                item {
                    Text(
                        "Your library, history and progress " +
                            "stay on this TV — signing out " +
                            "or losing connection never " +
                            "deletes them, and progress " +
                            "keeps saving here on this device.",
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(
                            vertical = du(6f)
                        )
                    )
                }
                // Patch C: Appearance first after the account
                // cards (was fourth in this card); the focus
                // chain above/below follows the new order.
                item { TvGroupLabel("Settings") }
                item {
                    TvSettingsCard {
                        TvSettingRow(
                            icon = Icons.Filled.Palette,
                            title = "Appearance",
                            subtitle = "Theme, accent, cards and Home rows",
                            modifier = hubStop(
                                appearanceGate,
                                Modifier.tvHubLink(
                                    up = primaryAniGate,
                                    down = playbackGate,
                                    left = shellFocus?.railGateFor("settings"),
                                    rightCancel = true
                                )
                            )
                        ) { openHubPage(TvSettingsPage.INTERFACE, appearanceGate) }
                        TvSettingDivider()
                        TvSettingRow(
                            icon = Icons.Filled.PlayArrow,
                            title = "Playback",
                            subtitle = "Autoplay, track languages, buffer and cache",
                            modifier = hubStop(
                                playbackGate,
                                Modifier.tvHubLink(
                                    up = appearanceGate,
                                    down = sourcesGate,
                                    left = shellFocus?.railGateFor("settings"),
                                    rightCancel = true
                                )
                            )
                        ) { openHubPage(TvSettingsPage.PLAYBACK, playbackGate) }
                        TvSettingDivider()
                        TvSettingRow(
                            icon = Icons.Filled.Extension,
                            title = "Sources",
                            subtitle = "Installed sources and how each one is doing",
                            modifier = hubStop(
                                sourcesGate,
                                Modifier.tvHubLink(
                                    up = playbackGate,
                                    down = backupGate,
                                    left = shellFocus?.railGateFor("settings"),
                                    rightCancel = true
                                )
                            )
                        ) { openHubPage(TvSettingsPage.SOURCES, sourcesGate) }
                        TvSettingDivider()
                        TvSettingRow(
                            icon = Icons.Filled.CloudUpload,
                            title = "Backup & restore",
                            subtitle = "Your library, progress and settings in one file",
                            modifier = hubStop(
                                backupGate,
                                Modifier.tvHubLink(
                                    up = sourcesGate,
                                    down = advancedGate,
                                    left = shellFocus?.railGateFor("settings"),
                                    rightCancel = true
                                )
                            )
                        ) { openHubPage(TvSettingsPage.ACCOUNT, backupGate) }
                        TvSettingDivider()
                        TvSettingRow(
                            icon = Icons.Filled.Tune,
                            title = "Advanced",
                            subtitle = "DNS-over-HTTPS, report a problem and source checks",
                            modifier = hubStop(
                                advancedGate,
                                Modifier.tvHubLink(
                                    up = backupGate,
                                    down = aboutGate,
                                    left = shellFocus?.railGateFor("settings"),
                                    rightCancel = true
                                )
                            )
                        ) { openHubPage(TvSettingsPage.ADVANCED, advancedGate) }
                        TvSettingDivider()
                        TvSettingRow(
                            icon = Icons.Filled.Info,
                            title = "About",
                            subtitle = "Version and update news",
                            modifier = hubStop(
                                aboutGate,
                                Modifier.tvHubLink(
                                    up = advancedGate,
                                    downCancel = true,
                                    left = shellFocus?.railGateFor("settings"),
                                    rightCancel = true
                                )
                            )
                        ) { openHubPage(TvSettingsPage.ABOUT, aboutGate) }
                    }
                }
                item {
                    Box(modifier = Modifier.height(du(48f)))
                }
            }
        } else {
            TvSettingsPageScaffold(
                title = currentPage.title,
                onBack = { closeHubPage() }
            ) {
                // Appearance preview is a small scroll-away
                // list item (1.22.70), never pinned.
                Box(modifier = Modifier.fillMaxSize()) {
                CompositionLocalProvider(
                    LocalTvSettingsRestore provides
                        TvSettingsRestore(
                            gate = pageGate,
                            rowId = tvRestoreRowId,
                            fallbackGate = pageFallbackGate,
                            fallbackRowId =
                                tvSettingsFirstRowId(currentPage),
                            onFocused = {
                                focusReporter?.invoke(pageGate)
                            }
                        )
                ) {
                LazyColumn(
                    state = pageListState,
                    modifier = Modifier.fillMaxSize()
                ) {
                    when (currentPage) {
                        TvSettingsPage.ACCOUNT -> {
                            // Backup only: the account cards on
                            // the hub carry sign-in, sync and
                            // sign-out themselves now, so this
                            // page no longer duplicates them.
                            item { TvGroupLabel("Backup & restore") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.CloudUpload,
                                        title = "Back up my data",
                                        subtitle = "Library, progress, source picks and settings in one file, at ${com.xanyme.app.data.BackupStore.displayPath(context)}",
                                        value = "Back up",
                                        showChevron = false,
                                    ) { onBackup() }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.CloudDownload,
                                        title = "Restore from backup",
                                        subtitle = "Adds the backup here — never deletes anything",
                                        value = "Restore",
                                        showChevron = false
                                    ) { onRestore() }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.NotificationsActive,
                                        title = "Android notifications",
                                        subtitle = "Opens Android's notification settings — episode alerts are not in this build yet",
                                        value = if (tvNotificationsOn) {
                                            "On"
                                        } else {
                                            "Off"
                                        },
                                        showChevron = false
                                    ) {
                                        tvNotificationStatus =
                                            if (Additions12333
                                                    .openNotificationSettings(
                                                        context
                                                    )
                                            ) {
                                                null
                                            } else {
                                                "Android didn't open " +
                                                    "notification settings " +
                                                    "on this device"
                                            }
                                    }
                                }
                            }
                            if (tvNotificationStatus != null) {
                                item {
                                    Text(
                                        tvNotificationStatus!!,
                                        color = TvColors.Secondary,
                                        fontSize = su(12.8f),
                                        modifier = Modifier.padding(
                                            start = du(28f), end = du(20f), top = du(10f)
                                        )
                                    )
                                }
                            }
                            if (backupStatus != null) {
                                item {
                                    Text(
                                        backupStatus,
                                        color = TvColors.Secondary,
                                        fontSize = su(12.8f),
                                        modifier = Modifier.padding(
                                            start = du(28f), end = du(20f), top = du(10f)
                                        )
                                    )
                                }
                            }
                        }
                        TvSettingsPage.SOURCES -> {
                            item { TvGroupLabel("Installed sources") }
                            item {
                                TvSettingsCard {
                                    val loaded = LoadedExtensions.all()
                                    if (loaded.isEmpty()) {
                                        // Fallback claimant
                                        // (1.22.8): pageGate must
                                        // attach to a real focusable
                                        // row even when empty — OK
                                        // returns to the hub.
                                        TvSettingRow(
                                            icon = Icons.Filled.Extension,
                                            title = "No sources installed yet",
                                            rowId = "sources-empty",
                                            subtitle = "Add one from the Sources tab",
                                            value = "Back",
                                            showChevron = false,
                                        ) { closeHubPage() }
                                    } else {
                                        loaded.forEachIndexed { index, source ->
                                            if (index > 0) TvSettingDivider()
                                            val status by remember(source.id) {
                                                derivedStateOf {
                                                    healthState.value[source.id]
                                                        ?: SourceStatus.Unknown
                                                }
                                            }
                                            val words = tvHealthWords(status)
                                            TvSettingRow(
                                                icon = Icons.Filled.Extension,
                                                title = source.name,
                                                // Stable id, not the
                                                // name: twin sources
                                                // share a name (P1-3).
                                                rowId = "source:${source.id}",
                                                subtitle = words.second,
                                                value = words.first,
                                                showChevron = false,
                                            ) {
                                                // A source row's action is
                                                // its own re-check: the
                                                // four-leg self-test for
                                                // that source alone.
                                                hubScope.launch {
                                                    withContext(Dispatchers.IO) {
                                                        runCatching {
                                                            // The real db (1.17.11, audit D9):
                                                            // with null the test's verdict and
                                                            // its Diagnostics records were
                                                            // written nowhere.
                                                            SourceHealth.selfTest(
                                                                source,
                                                                AppDatabase.get(context),
                                                                manual = true
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                Text(
                                    "Select a source to run its check again.",
                                    color = TvColors.Tertiary,
                                    fontSize = su(12.8f),
                                    modifier = Modifier.padding(
                                        start = du(28f), end = du(20f), top = du(10f)
                                    )
                                )
                            }
                        }
                        TvSettingsPage.PLAYBACK -> {
                            // Patch C grouped Playback: small groups (max 8
                            // rows), seek moved here from Appearance, downloads
                            // and subtitles in their own groups. Same rows,
                            // same stores — only order and grouping changed.
                            item { TvGroupLabel("Playing") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.PlayArrow,
                                        title = "Player",
                                        subtitle = "Where episodes play.",
                                        value = ExternalPlayer.label(tvPlayerChoice) +
                                            if (tvPlayerChoice == ExternalPlayer.MODE_EXTERNAL) {
                                                tvRememberedPlayerLabel
                                                    ?.let { " · $it" } ?: ""
                                            } else {
                                                ""
                                            },
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Player",
                                                options = listOf(
                                                    ExternalPlayer.MODE_INTERNAL to "Our player",
                                                    ExternalPlayer.MODE_EXTERNAL to "External player",
                                                    ExternalPlayer.MODE_ASK to "Ask every time"
                                                ),
                                                current = tvPlayerChoice,
                                                onPick = {
                                                    tvPlayerChoice = it
                                                    ExternalPlayer.setMode(tvPlayerPrefs, it)
                                                }
                                            )
                                        )
                                    }
                                    if (tvRememberedPlayerLabel != null) {
                                        TvSettingDivider()
                                        TvSettingRow(
                                            icon = Icons.Filled.PlayArrow,
                                            title = "Remembered player",
                                            subtitle = "${tvRememberedPlayerLabel} opens directly — select to forget",
                                            value = "Forget",
                                            showChevron = false
                                        ) {
                                            ExternalPlayer.forgetPlayer(tvPlayerPrefs)
                                            tvRememberedPlayerLabel = null
                                            // This row disappears:
                                            // focus back to the
                                            // Player row above
                                            // (pageGate's node on
                                            // this page), never lost.
                                            tvRestoreRowId = "Player"
                                            hubScope.launch {
                                                if (!pageGate.claim(
                                                        TV_SETTINGS_RESTORE_CLAIM_MS
                                                    )
                                                ) {
                                                    pageFallbackGate.claim(
                                                        TV_SETTINGS_RESTORE_CLAIM_MS
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.PlayArrow,
                                        title = "Autoplay next episode",
                                        subtitle = "Start the next episode automatically",
                                        checked = autoplay
                                    ) { onAutoplayChange(it) }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Speed,
                                        title = "Default playback speed",
                                        subtitle = "Speed new shows start at",
                                        value = "${tvDefaultSpeed}x"
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Default playback speed",
                                                options = listOf("0.5" to "0.5x", "0.75" to "0.75x", "1.0" to "1x", "1.25" to "1.25x", "1.5" to "1.5x", "1.75" to "1.75x", "2.0" to "2x"),
                                                current = tvDefaultSpeed.toString(),
                                                onPick = { tvDefaultSpeed = it.toFloat()
                                                    @Suppress("DEPRECATION")
                                                    android.preference.PreferenceManager
                                                        .getDefaultSharedPreferences(context)
                                                        .edit().putFloat(
                                                            PlayerPrefs.KEY_SPEED,
                                                            tvDefaultSpeed
                                                        ).apply() }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Subtitles,
                                        title = "Preferred server",
                                        subtitle = "Server type new episodes try first",
                                        value = when (tvPreferredSubType) {
                                            "soft" -> "Soft sub first"
                                            "dub" -> "Dub first"
                                            else -> "Hard sub first"
                                        }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Preferred server",
                                                options = listOf(
                                                    "hard" to "Hard sub first",
                                                    "soft" to "Soft sub first",
                                                    "dub" to "Dub first"
                                                ),
                                                current = tvPreferredSubType,
                                                onPick = {
                                                    tvPreferredSubType = it
                                                    PlaybackSettings.setPreferredSubType(context, it)
                                                }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.HighQuality,
                                        title = "Preferred quality",
                                        subtitle = "Quality new episodes try first inside each server",
                                        value = "${tvPreferredQuality}p"
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Preferred quality",
                                                options = PlaybackSettings.QUALITY_CHOICES.map {
                                                    it.toString() to "${it}p"
                                                },
                                                current = tvPreferredQuality.toString(),
                                                onPick = {
                                                    tvPreferredQuality = it.toInt()
                                                    PlaybackSettings.setPreferredQuality(context, tvPreferredQuality)
                                                }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.DataSaverOn,
                                        title = "Start at 480p (data saver)",
                                        subtitle = "New episodes start at 480p or lower on any connection — your quality pick returns when this is off",
                                        checked = tvDataSaverOn
                                    ) {
                                        tvDataSaverOn = it
                                        tvPreferredQuality =
                                            Additions12333
                                                .setDataSaver(context, it)
                                    }
                                    tvPriorityOrder.forEachIndexed { slot, _ ->
                                        TvSettingDivider()
                                        TvSettingRow(
                                            icon = Icons.Filled.Subtitles,
                                            title = "Server priority ${slot + 1}",
                                            subtitle = "Choice ${slot + 1} for new episodes",
                                            value = when (tvPriorityOrder[slot]) {
                                                "soft" -> "Soft sub"
                                                "dub" -> "Dub"
                                                else -> "Hard sub"
                                            }
                                        ) {
                                            openPicker(
                                                TvPickerRequest(
                                                    title = "Server priority ${slot + 1}",
                                                    options = listOf(
                                                        "hard" to "Hard sub",
                                                        "soft" to "Soft sub",
                                                        "dub" to "Dub"
                                                    ),
                                                    current = tvPriorityOrder[slot],
                                                    onPick = { picked ->
                                                        val next = tvPriorityOrder.toMutableList()
                                                        val other = next.indexOf(picked)
                                                        if (other >= 0 && other != slot) {
                                                            next[other] = next[slot]
                                                        }
                                                        next[slot] = picked
                                                        tvPriorityOrder = next
                                                        tvPreferredSubType = next.first()
                                                        com.xanyme.app.data.StreamEngine
                                                            .storePriority(context, next)
                                                    }
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            item { TvGroupLabel("Skipping") }
                            item {
                                TvSettingsCard {
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.SkipNext,
                                        title = "Auto-skip openings",
                                        subtitle = "Skip openings automatically when times are known",
                                        checked = autoSkipOp
                                    ) {
                                        onAutoSkipOpChange(it)
                                        // Patch F3: Button mode
                                        // becomes Auto once in
                                        // the same press.
                                        if (it && tvSkipMode ==
                                            PlayerPrefs
                                                .SKIP_MODE_BUTTON
                                        ) {
                                            tvSkipMode = PlayerPrefs
                                                .SKIP_MODE_AUTO_ONCE
                                        }
                                    }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.SkipNext,
                                        title = "Auto-skip endings",
                                        subtitle = "Skip endings automatically when times are known",
                                        checked = autoSkipEd
                                    ) {
                                        onAutoSkipEdChange(it)
                                        if (it && tvSkipMode ==
                                            PlayerPrefs
                                                .SKIP_MODE_BUTTON
                                        ) {
                                            tvSkipMode = PlayerPrefs
                                                .SKIP_MODE_AUTO_ONCE
                                        }
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.SkipNext,
                                        title = "Skip Intro/Outro",
                                        subtitle = "Off shows no button. The two switches above choose openings/endings.",
                                        value = PlayerPrefs.SKIP_MODE_LABELS.getOrElse(
                                            PlayerPrefs.SKIP_MODE_CHOICES.indexOf(tvSkipMode)
                                        ) { "Button" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Skip Intro/Outro",
                                                options = PlayerPrefs.SKIP_MODE_CHOICES.mapIndexed { i, mode -> mode to PlayerPrefs.SKIP_MODE_LABELS[i] },
                                                current = tvSkipMode,
                                                onPick = {
                                                    tvSkipMode = it
                                                    tvPlayerPrefs.edit().putString(PlayerPrefs.KEY_SKIP_MODE, it).apply()
                                                }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.SkipNext,
                                        title = "Skip buttons",
                                        subtitle = "Centre skip buttons in the player (more choices inside the player)",
                                        value = "$tvSkipSeconds seconds"
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Skip buttons",
                                                options = (listOf(5, 10, 15) + tvSkipSeconds).distinct().sorted().map { it.toString() to "$it seconds" },
                                                current = tvSkipSeconds.toString(),
                                                onPick = {
                                                    tvSkipSeconds = it.toInt()
                                                    tvPlayerPrefs.edit().putInt(PlayerPrefs.KEY_SKIP_AMOUNT_SEC, tvSkipSeconds).apply()
                                                }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.SkipNext,
                                        title = "Left/Right seek",
                                        subtitle = "How far Left/Right jumps in the player",
                                        value = "$tvSeekSec seconds"
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Left/Right seek",
                                                options = PlayerPrefs.TV_SEEK_CHOICES.map { it.toString() to "$it seconds" },
                                                current = tvSeekSec.toString(),
                                                onPick = {
                                                    tvSeekSec = it.toInt()
                                                    tvPlayerPrefs.edit().putInt(PlayerPrefs.KEY_TV_SEEK_SEC, tvSeekSec).apply()
                                                }
                                            )
                                        )
                                    }
                                }
                            }
                            item { TvGroupLabel("Watching") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.Check,
                                        title = "Mark watched at",
                                        subtitle = "An episode counts as watched after this much of it",
                                        value = "$tvMarkWatchedPercent%"
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Mark watched at",
                                                options = PlayerPrefs.MARK_WATCHED_CHOICES.map { it.toString() to "$it%" },
                                                current = tvMarkWatchedPercent.toString(),
                                                onPick = {
                                                    tvMarkWatchedPercent = it.toInt()
                                                    tvPlayerPrefs.edit().putInt(PlayerPrefs.KEY_MARK_WATCHED_PERCENT, tvMarkWatchedPercent).apply()
                                                }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Settings,
                                        title = "Default screen fit",
                                        subtitle = "New episodes start with this fit",
                                        value = listOf("Fit", "Fill (zoom)", "Stretch").getOrElse(tvDefaultFit) { "Fit" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Default screen fit",
                                                options = listOf("0" to "Fit", "1" to "Fill (zoom)", "2" to "Stretch"),
                                                current = tvDefaultFit.toString(),
                                                onPick = {
                                                    tvDefaultFit = it.toInt()
                                                    tvPlayerPrefs.edit().putInt(PlayerPrefs.KEY_RESIZE, tvDefaultFit).apply()
                                                }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Settings,
                                        title = "Time display",
                                        subtitle = "Player clock: elapsed with total, or time left",
                                        value = if (tvTimeDisplay == PlayerPrefs.TIME_REMAINING) "Remaining" else "Elapsed + total"
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Time display",
                                                options = listOf(PlayerPrefs.TIME_ELAPSED_TOTAL to "Elapsed + total", PlayerPrefs.TIME_REMAINING to "Remaining"),
                                                current = tvTimeDisplay,
                                                onPick = {
                                                    tvTimeDisplay = it
                                                    tvPlayerPrefs.edit().putString(PlayerPrefs.KEY_TIME_DISPLAY, it).apply()
                                                }
                                            )
                                        )
                                    }
                                }
                            }
                            item { TvGroupLabel("Player buttons") }
                            item {
                                TvSettingsCard {
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Settings,
                                        title = "Episodes button",
                                        subtitle = "Show Episodes in the player",
                                        checked = AppearanceStore.showEpisodesButton
                                    ) { AppearanceStore.setShowEpisodesButton(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Settings,
                                        title = "Settings button",
                                        subtitle = "Show Settings in the player top row",
                                        checked = AppearanceStore.showSettingsButton
                                    ) { AppearanceStore.setShowSettingsButton(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Settings,
                                        title = "Source button",
                                        subtitle = "Show Source in the player top row",
                                        checked = AppearanceStore.showSourceButton
                                    ) { AppearanceStore.setShowSourceButton(context, it) }
                                }
                            }
                            item { TvGroupLabel("Streaming") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.Speed,
                                        title = "Buffer",
                                        subtitle = "How much video is kept ready ahead of the picture",
                                        value = tvBufferLabel(bufferPresetName)
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Buffer",
                                                options = listOf(
                                                    PlaybackSettings.BufferPreset.LIGHT.name to "Light",
                                                    PlaybackSettings.BufferPreset.STANDARD.name to "Standard",
                                                    PlaybackSettings.BufferPreset.GENEROUS.name to "Generous"
                                                ),
                                                current = bufferPresetName,
                                                onPick = { name ->
                                                    bufferPresetName = name
                                                    PlaybackSettings.setPreset(
                                                        context,
                                                        PlaybackSettings.BufferPreset.valueOf(name)
                                                    )
                                                }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Storage,
                                        title = "Playback cache",
                                        subtitle = cacheStatus + " — select to clear it now",
                                        value = tvFormatBytes(cacheBytes),
                                        showChevron = false
                                    ) {
                                        hubScope.launch {
                                            val playing =
                                                CacheCare
                                                    .playbackActive()
                                            val ok = !playing &&
                                                withContext(
                                                    Dispatchers.IO
                                                ) {
                                                    runCatching {
                                                        PlaybackCache
                                                            .clear(
                                                                context
                                                            )
                                                        CacheCare.clean(
                                                            context,
                                                            force = true
                                                        )
                                                    }.isSuccess
                                                }
                                            cacheBytes =
                                                PlaybackCache
                                                    .sizeBytes(
                                                        context
                                                    )
                                            cacheStatus =
                                                CacheCare
                                                    .statusLine(
                                                        context
                                                    )
                                            settingsPlainToast(
                                                context,
                                                if (playing) {
                                                    "Cache not " +
                                                        "cleared " +
                                                        "while " +
                                                        "playing."
                                                } else if (ok) {
                                                    "Playback " +
                                                        "cache " +
                                                        "cleared."
                                                } else {
                                                    "The cache " +
                                                        "couldn't " +
                                                        "be cleared."
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            item { TvGroupLabel("Downloads") }
                            item {
                                TvSettingsCard {
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Delete,
                                        title = "Delete watched downloads",
                                        subtitle = "Remove a downloaded episode after you finish watching it",
                                        checked = deleteWatchedDownloads
                                    ) { onDeleteWatchedDownloadsChange(it) }
                                }
                            }
                            item { TvGroupLabel("Subtitles") }
                            item {
                                TvSettingsCard {
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Subtitles,
                                        title = "Subtitles by default",
                                        subtitle = "Show subtitles when the source offers them",
                                        checked = subtitlesOn
                                    ) { onSubtitlesChange(it) }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.VolumeUp,
                                        title = "Audio language",
                                        subtitle = "Dub language new episodes try first",
                                        value = audioLang.ifBlank { "Any" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Audio language",
                                                options = languageOptions.map { lang ->
                                                    lang to lang.ifBlank { "Any" }
                                                },
                                                current = audioLang,
                                                onPick = { onAudioLangChange(it) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Subtitles,
                                        title = "Subtitle language",
                                        subtitle = "Subtitle language new episodes try first",
                                        value = subLang.ifBlank { "Source default" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Subtitle language",
                                                options = languageOptions.map { lang ->
                                                    lang to lang.ifBlank { "Source default" }
                                                },
                                                current = subLang,
                                                onPick = { onSubLangChange(it) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    Box(
                                        modifier = Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color.Black)
                                            .padding(vertical = du(14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        // Patch D: the preview
                                        // renders the exact preset
                                        // + colour the real cue
                                        // wears.
                                        SubtitlePreviewText(
                                            text = "Subtitle preview",
                                            preset = AppearanceStore
                                                .subtitlePreset,
                                            color = AppearanceStore
                                                .subtitleColor(),
                                            // Preview follows
                                            // the size row.
                                            fontSize = su(
                                                when (tvSubSize) {
                                                    0 -> 14f
                                                    2 -> 22f
                                                    else -> 18f
                                                }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Subtitles,
                                        title = "Subtitle style",
                                        subtitle = "Hard is bold, outlined, no box",
                                        value = AppearanceStore.SUBTITLE_PRESET_LABELS.getOrElse(AppearanceStore.subtitlePreset) { "Hard" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Subtitle style",
                                                options = AppearanceStore.SUBTITLE_PRESET_LABELS.mapIndexed { i, label -> i.toString() to label },
                                                current = AppearanceStore.subtitlePreset.toString(),
                                                onPick = { AppearanceStore.setSubtitlePreset(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Subtitles,
                                        title = "Subtitle colour",
                                        subtitle = "Player subtitles only — burned-in hard subs cannot change",
                                        value = AppearanceStore.subtitleColorName
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Subtitle colour",
                                                options = AppearanceStore.subtitleColorOptions.map { it.first to it.first },
                                                current = AppearanceStore.subtitleColorName,
                                                onPick = { AppearanceStore.setSubtitleColorName(context, it) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Subtitles,
                                        title = "Subtitle size",
                                        subtitle = "Player subtitles only",
                                        value = listOf("Small", "Medium", "Large").getOrElse(tvSubSize) { "Medium" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Subtitle size",
                                                options = listOf("0" to "Small", "1" to "Medium", "2" to "Large"),
                                                current = tvSubSize.toString(),
                                                onPick = {
                                                    tvSubSize = it.toInt()
                                                    tvPlayerPrefs.edit().putInt(PlayerPrefs.KEY_SUB_SIZE, tvSubSize).apply()
                                                }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Subtitles,
                                        title = "Subtitle distance",
                                        subtitle = "How high subtitles sit from the bottom",
                                        value = listOf("Low", "Normal", "Raised").getOrElse(tvSubPos) { "Normal" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Subtitle distance",
                                                options = listOf("0" to "Low", "1" to "Normal", "2" to "Raised"),
                                                current = tvSubPos.toString(),
                                                onPick = {
                                                    tvSubPos = it.toInt()
                                                    tvPlayerPrefs.edit().putInt(PlayerPrefs.KEY_SUB_POSITION, tvSubPos).apply()
                                                }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Subtitles,
                                        title = "Remember subtitle timing",
                                        subtitle = "Keep each series' subtitle timing, earlier or later",
                                        checked = tvSubDelayRemember
                                    ) {
                                        tvSubDelayRemember = it
                                        tvPlayerPrefs.edit().putBoolean(PlayerPrefs.KEY_SUB_DELAY_REMEMBER_SERIES, it).apply()
                                    }
                                }
                            }
                            item { TvGroupLabel("Player screen") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "Player background",
                                        subtitle = "Sides of the video and the loading screen",
                                        value = AppearanceStore.PLAYER_BG_LABELS.getOrElse(AppearanceStore.playerBackground) { "Black" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Player background",
                                                options = AppearanceStore.PLAYER_BG_LABELS.mapIndexed { i, label -> i.toString() to label },
                                                current = AppearanceStore.playerBackground.toString(),
                                                onPick = { AppearanceStore.setPlayerBackground(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Subtitles,
                                        title = "Controls auto-hide",
                                        subtitle = "How long player controls stay before hiding",
                                        value = "${AppearanceStore.controlsAutoHideSec} seconds"
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Controls auto-hide",
                                                options = listOf("3" to "3 seconds", "5" to "5 seconds", "8" to "8 seconds"),
                                                current = AppearanceStore.controlsAutoHideSec.toString(),
                                                onPick = { AppearanceStore.setControlsAutoHideSec(context, it.toInt()) }
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        TvSettingsPage.INTERFACE -> {
                            // Grouped Appearance; small live preview
                            // first, scrolls away (1.22.70: the
                            // pinned overlay preview stuck ugly).
                            item {
                                Box(
                                    modifier = Modifier.padding(
                                        start = du(28f), end = du(20f),
                                        top = du(8f), bottom = du(4f)
                                    )
                                ) {
                                    AppearancePreviewMock(isTv = true)
                                }
                            }
                            item { TvGroupLabel("Theme") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.Palette,
                                        title = "Theme",
                                        subtitle = "Light, dark, or follow the device",
                                        value = when (AppearanceStore.themeMode) { "light" -> "Light"; "system" -> "System"; else -> "Dark" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Theme",
                                                options = listOf("dark" to "Dark", "light" to "Light", "system" to "System"),
                                                current = AppearanceStore.themeMode,
                                                onPick = { AppearanceStore.setThemeMode(context, it) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Palette,
                                        title = "Accent colour",
                                        subtitle = "Buttons, focus rings and progress",
                                        value = AccentStore.current.name,
                                    ) { onOpenAccent() }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Palette,
                                        title = "Look",
                                        subtitle = "Glass, glow, corners and cards in one pick",
                                        value = AppearanceStore.LOOK_LABELS[AppearanceStore.lookPreset]
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Look",
                                                options = listOf(
                                                    AppearanceStore.LOOK_CLEAN.toString() to "Clean",
                                                    AppearanceStore.LOOK_PREMIUM_GLASS.toString() to "Premium Glass",
                                                    AppearanceStore.LOOK_AMOLED_PURE.toString() to "AMOLED Pure",
                                                    AppearanceStore.LOOK_HIGH_CONTRAST_TV.toString() to "High Contrast",
                                                    AppearanceStore.LOOK_COZY_ROUNDED.toString() to "Cozy Rounded"
                                                ),
                                                current = AppearanceStore.lookPreset.toString(),
                                                onPick = { AppearanceStore.applyLookPreset(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Tune,
                                        title = "Animations",
                                        subtitle = "Auto lowers itself on weaker devices",
                                        value = AppearanceStore.animationLabel(AppearanceStore.animationMode)
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Animations",
                                                options = AppearanceStore.ANIMATION_OPTIONS,
                                                current = AppearanceStore.animationMode.toString(),
                                                onPick = { AppearanceStore.setAnimationMode(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Tune,
                                        title = "Reset appearance",
                                        subtitle = "Back to the perfect defaults. Accent colour stays",
                                        value = "Reset"
                                    ) {
                                        AppearanceStore.resetAppearance(context)
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Palette,
                                        title = "AMOLED pure black",
                                        subtitle = "True-black backgrounds in Dark theme",
                                        value = if (AppearanceStore.amoled) "On" else "Off"
                                    ) {
                                        AppearanceStore.setAmoled(
                                            context, !AppearanceStore.amoled
                                        )
                                    }
                                }
                            }
                            item { TvGroupLabel("Cards") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "Poster size",
                                        subtitle = "Poster cards on Home and in your library",
                                        value = PosterSizeSetting.label(posterSizeValue)
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Poster size",
                                                options = PosterSizeSetting.values.map { value ->
                                                    value to PosterSizeSetting.label(value)
                                                },
                                                current = posterSizeValue,
                                                onPick = { value ->
                                                    posterSizeValue = value
                                                    PosterSizeSetting.select(context, value)
                                                }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "Card style",
                                        subtitle = "Title below, on the poster, or compact rows",
                                        value = AppearanceStore.CARD_STYLE_LABELS.getOrElse(AppearanceStore.cardStyle) { "Title below" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Card style",
                                                options = AppearanceStore.CARD_STYLE_LABELS.mapIndexed { i, label -> i.toString() to label },
                                                current = AppearanceStore.cardStyle.toString(),
                                                onPick = { AppearanceStore.setCardStyle(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "Corner radius",
                                        subtitle = "Corners of cards, rows and main buttons",
                                        value = when (AppearanceStore.cardRoundnessDp) { 8 -> "Sharp"; 28 -> "Round"; else -> "Soft" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Corner radius",
                                                options = listOf("8" to "Sharp", "18" to "Soft", "28" to "Round"),
                                                current = AppearanceStore.cardRoundnessDp.toString(),
                                                onPick = { AppearanceStore.setCardRoundnessDp(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "Show score on cards",
                                        subtitle = "Star rating on poster cards and library rows",
                                        value = if (AppearanceStore.cardScore) "On" else "Off"
                                    ) {
                                        AppearanceStore.setCardScore(
                                            context, !AppearanceStore.cardScore
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Show title on cards",
                                        subtitle = "Show name under poster cards and in library rows",
                                        checked = AppearanceStore.cardTitle
                                    ) { AppearanceStore.setCardTitle(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Show episode count on cards",
                                        subtitle = "Episode numbers on cards, where known",
                                        checked = AppearanceStore.cardEpisodes
                                    ) { AppearanceStore.setCardEpisodes(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Tune,
                                        title = "Card glow",
                                        subtitle = "Coloured glow on poster cards",
                                        checked = AppearanceStore.cardGlow
                                    ) { AppearanceStore.setCardGlow(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Tune,
                                        title = "Card glow ring",
                                        subtitle = "Coloured ring around poster cards",
                                        checked = AppearanceStore.cardGlowRing
                                    ) { AppearanceStore.setCardGlowRing(context, it) }
                                }
                            }
                            item { TvGroupLabel("Home") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "Home hero",
                                        // Portrait posters hero is
                                        // phone-only for now: the
                                        // TV hero focus chain is
                                        // proven as-is and a style
                                        // rebuild risks it (Patch
                                        // F2, deferred named).
                                        subtitle = "Featured shows at the top of Home",
                                        value = if (AppearanceStore.heroEnabled) "Big card" else "No hero"
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Home hero",
                                                options = listOf(
                                                    AppearanceStore.HERO_BIG.toString() to "Big card",
                                                    AppearanceStore.HERO_NONE.toString() to "No hero"
                                                ),
                                                current = if (AppearanceStore.heroEnabled) {
                                                    AppearanceStore.HERO_BIG.toString()
                                                } else {
                                                    AppearanceStore.HERO_NONE.toString()
                                                },
                                                onPick = { AppearanceStore.setHeroStyle(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Hero genre chips",
                                        subtitle = "Genre pills on the home hero",
                                        checked = AppearanceStore.heroChips
                                    ) { AppearanceStore.setHeroChips(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Hero auto-advance",
                                        subtitle = "Featured show changes by itself on Home",
                                        checked = AppearanceStore.heroAutoAdvance
                                    ) { AppearanceStore.setHeroAutoAdvance(context, it) }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Tune,
                                        title = "Player controls size",
                                        subtitle = "How big the player buttons are",
                                        value = AppearanceStore.CONTROLS_SIZE_LABELS[
                                            AppearanceStore.effectiveControlsSize(true)
                                        ]
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Player controls size",
                                                options = AppearanceStore.CONTROLS_SIZE_LABELS
                                                    .mapIndexed { i, label -> i.toString() to label },
                                                current = AppearanceStore
                                                    .effectiveControlsSize(true).toString(),
                                                onPick = {
                                                    AppearanceStore.setPlayerControlsSize(
                                                        context, it.toInt()
                                                    )
                                                }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Continue Watching row",
                                        subtitle = "Show this row on Home",
                                        checked = AppearanceStore.homeRowContinue
                                    ) { AppearanceStore.setHomeRowContinue(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Trending row",
                                        subtitle = "Show this row on Home",
                                        checked = AppearanceStore.homeRowTrending
                                    ) { AppearanceStore.setHomeRowTrending(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Top Airing row",
                                        subtitle = "Show this row on Home",
                                        checked = AppearanceStore.homeRowAiring
                                    ) { AppearanceStore.setHomeRowAiring(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Popular This Season row",
                                        subtitle = "Show this row on Home",
                                        checked = AppearanceStore.homeRowSeason
                                    ) { AppearanceStore.setHomeRowSeason(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Upcoming row",
                                        subtitle = "Show this row on Home",
                                        checked = AppearanceStore.homeRowUpcoming
                                    ) { AppearanceStore.setHomeRowUpcoming(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Recommendations row",
                                        subtitle = "Show this row on Home",
                                        checked = AppearanceStore.homeRowRecommendations
                                    ) { AppearanceStore.setHomeRowRecommendations(context, it) }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Tune,
                                        title = "Grid density",
                                        subtitle = "More or fewer posters per row on Browse",
                                        value = AppearanceStore.gridDensityLabel(AppearanceStore.gridDensity)
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Grid density",
                                                options = AppearanceStore.GRID_DENSITY_OPTIONS,
                                                current = AppearanceStore.gridDensity.toString(),
                                                onPick = { AppearanceStore.setGridDensity(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Tune,
                                        title = "Seekbar OP/ED markers",
                                        subtitle = "Show intro (amber) and ending (blue) ticks on the video bar",
                                        checked = AppearanceStore.seekbarMarkers
                                    ) { AppearanceStore.setSeekbarMarkers(context, it) }
                                    val tvRowOrder = AppearanceStore.effectiveHomeRowOrder
                                    for (idx in tvRowOrder.indices) {
                                        val rowKey = tvRowOrder[idx]
                                        TvSettingDivider()
                                        TvSettingRow(
                                            icon = Icons.Filled.Image,
                                            title = "${idx + 1}. ${AppearanceStore.homeRowLabel(rowKey)}",
                                            subtitle = if (idx == 0) "Top of Home" else "Press OK to move up",
                                            value = if (idx == 0) "Top" else "Move up"
                                        ) {
                                            if (idx > 0) AppearanceStore.moveHomeRowUp(context, rowKey)
                                        }
                                    }
                                    if (AppearanceStore.homeRowOrder.isNotEmpty()) {
                                        TvSettingDivider()
                                        TvSettingRow(
                                            icon = Icons.Filled.Tune,
                                            title = "Reset Home row order",
                                            subtitle = "Restore the default row order",
                                            value = "Reset"
                                        ) { AppearanceStore.resetHomeRowOrder(context) }
                                    }
                                }
                            }
                            item { TvGroupLabel("Discovery") }
                            item {
                                TvSettingsCard {
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Genre rows",
                                        subtitle = "Action, Romance, Comedy and more on Home",
                                        checked = AppearanceStore.homeRowGenre
                                    ) { AppearanceStore.setHomeRowGenre(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Hide watched in recommendations",
                                        subtitle = "Watched shows leave Recommended",
                                        checked = AppearanceStore.hideWatchedRecommendations
                                    ) { AppearanceStore.setHideWatchedRecommendations(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Hide adult titles",
                                        subtitle = "AniList/MyAnimeList lists and search only",
                                        checked = AppearanceStore.hideAdult
                                    ) { AppearanceStore.setHideAdult(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Palette,
                                        title = "Dynamic poster colour",
                                        subtitle = "Hero and glow use the poster's colour",
                                        checked = AppearanceStore.dynamicPosterColor
                                    ) { AppearanceStore.setDynamicPosterColor(context, it) }
                                }
                            }
                            item { TvGroupLabel("Details & library") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "Details background",
                                        subtitle = "Behind a show's page — poster size never changes",
                                        value = AppearanceStore.DETAILS_BG_LABELS.getOrElse(AppearanceStore.detailsBackground) { "Blurred poster" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Details background",
                                                options = AppearanceStore.DETAILS_BG_LABELS.mapIndexed { i, label -> i.toString() to label },
                                                current = AppearanceStore.detailsBackground.toString(),
                                                onPick = { AppearanceStore.setDetailsBackground(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "Details blur",
                                        subtitle = "For the blurred poster background",
                                        value = AppearanceStore.DETAILS_BLUR_LABELS.getOrElse(AppearanceStore.detailsBlur) { "Strong" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Details blur",
                                                options = AppearanceStore.DETAILS_BLUR_LABELS.mapIndexed { i, label -> i.toString() to label },
                                                current = AppearanceStore.detailsBlur.toString(),
                                                onPick = { AppearanceStore.setDetailsBlur(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "Episode style",
                                        subtitle = "Cards with thumbnails, or a compact list",
                                        value = AppearanceStore.EPISODE_LABELS.getOrElse(AppearanceStore.episodeStyle) { "Cards" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Episode style",
                                                options = AppearanceStore.EPISODE_LABELS.mapIndexed { i, label -> i.toString() to label },
                                                current = AppearanceStore.episodeStyle.toString(),
                                                onPick = { AppearanceStore.setEpisodeStyle(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "Library view",
                                        subtitle = "Grid or list in your library",
                                        value = when (AppearanceStore.libraryView) { "grid" -> "Grid"; "list" -> "List"; else -> "Default (Grid)" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Library view",
                                                options = listOf("" to "Default (Grid)", "grid" to "Grid", "list" to "List"),
                                                current = AppearanceStore.libraryView,
                                                onPick = { AppearanceStore.setLibraryView(context, it) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Tune,
                                        title = "Library sort",
                                        subtitle = "Order your library opens in",
                                        value = when (AppearanceStore.librarySort) { "az" -> "A to Z"; "score" -> "Score"; else -> "Recently updated" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Library sort",
                                                options = listOf("recent" to "Recently updated", "az" to "A to Z", "score" to "Score"),
                                                current = AppearanceStore.librarySort,
                                                onPick = { AppearanceStore.setLibrarySort(context, it) }
                                            )
                                        )
                                    }
                                }
                            }
                            item { TvGroupLabel("Screen") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "App size",
                                        subtitle = "How big everything in Xanyme is",
                                        value = AppearanceStore.appSizeLabel()
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "App size",
                                                options = AppearanceStore.APP_SIZE_OPTIONS.map { value ->
                                                    value.toString() to AppearanceStore.appSizeLabel(value)
                                                },
                                                current = AppearanceStore.appSizePercent.toString(),
                                                onPick = { value ->
                                                    AppearanceStore.setAppSizePercent(context, value.toInt())
                                                }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Settings,
                                        title = "Screen edges",
                                        subtitle = "Frame for the margin your TV displays",
                                        value = "${SafeMargins.storedDp(context)}dp"
                                    ) { onOpenEdges() }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Settings,
                                        title = "Screen edge size",
                                        subtitle = "Quick margin size",
                                        value = when (SafeMargins.storedDp(context)) {
                                            48 -> "Smaller"
                                            62 -> "Normal"
                                            78 -> "Bigger"
                                            else -> "Custom (${SafeMargins.storedDp(context)}dp)"
                                        }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Screen edge size",
                                                options = listOf("48" to "Smaller", "62" to "Normal", "78" to "Bigger"),
                                                current = SafeMargins.storedDp(context).toString(),
                                                onPick = { SafeMargins.save(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Tune,
                                        title = "Glass intensity",
                                        subtitle = "Navigation rail blur strength · Soft reduces GPU lag on older TV boxes",
                                        value = listOf("Soft", "Standard", "Strong").getOrElse(AppearanceStore.glassIntensity) { "Standard" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Glass intensity",
                                                options = listOf("0" to "Soft", "1" to "Standard", "2" to "Strong"),
                                                current = AppearanceStore.glassIntensity.toString(),
                                                onPick = { AppearanceStore.setGlassIntensity(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Tune,
                                        title = "TV focus style",
                                        subtitle = "Focus look on poster cards and buttons",
                                        value = AppearanceStore.TV_FOCUS_LABELS.getOrElse(AppearanceStore.tvFocusStyle) { "Border + glow" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "TV focus style",
                                                options = AppearanceStore.TV_FOCUS_LABELS.mapIndexed { i, label -> i.toString() to label },
                                                current = AppearanceStore.tvFocusStyle.toString(),
                                                onPick = { AppearanceStore.setTvFocusStyle(context, it.toInt()) }
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        TvSettingsPage.ADVANCED -> {
                            item { TvGroupLabel("Network") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.Dns,
                                        title = "DNS-over-HTTPS",
                                        subtitle = "Encrypted DNS for the app and its sources",
                                        value = tvDnsLabel(dnsMode),
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "DNS-over-HTTPS",
                                                options = listOf(
                                                    eu.kanade.tachiyomi.network.DNS_MODE_CLOUDFLARE to "Cloudflare",
                                                    eu.kanade.tachiyomi.network.DNS_MODE_GOOGLE to "Google",
                                                    eu.kanade.tachiyomi.network.DNS_MODE_ADGUARD to "AdGuard",
                                                    eu.kanade.tachiyomi.network.DNS_MODE_QUAD9 to "Quad9",
                                                    eu.kanade.tachiyomi.network.DNS_MODE_NEXTDNS to "NextDNS (your id)",
                                                    eu.kanade.tachiyomi.network.DNS_MODE_CUSTOM to "Custom (your own)",
                                                    eu.kanade.tachiyomi.network.DNS_MODE_OFF to "Default (system)"
                                                ),
                                                current = dnsMode,
                                                onPick = { value ->
                                                    onDnsModeChange(value)
                                                }
                                            )
                                        )
                                    }
                                }
                            }
                            item { TvGroupLabel("Help") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.BugReport,
                                        title = "Report a problem",
                                        subtitle = "Recent problems, newest first",
                                        value = "View",
                                        showChevron = false
                                    ) { onOpenDiagnostics() }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.FactCheck,
                                        title = "Check sources",
                                        subtitle = "Checks every switched-on source",
                                        value = selfTestStatus ?: "Run",
                                        showChevron = false
                                    ) {
                                        if (selfTestStatus != "Checking…") {
                                            selfTestStatus = "Checking…"
                                            hubScope.launch {
                                                // Switched-on sources only (1.17.11,
                                                // audit B1) and the real db (audit
                                                // D9): a disabled source is not
                                                // tested, and a failure here leaves
                                                // its Diagnostics entry + stored
                                                // verdict like every other road.
                                                val sources = LoadedExtensions.enabled()
                                                for (source in sources) {
                                                    withContext(Dispatchers.IO) {
                                                        runCatching {
                                                            SourceHealth.selfTest(
                                                                source,
                                                                AppDatabase.get(context),
                                                                manual = true
                                                            )
                                                        }
                                                    }
                                                }
                                                val working = sources.count { source ->
                                                    SourceHealth.statusOf(source.id) is SourceStatus.Working
                                                }
                                                selfTestStatus = if (sources.isEmpty()) {
                                                    "No sources installed"
                                                } else {
                                                    "Done — $working of ${sources.size} working"
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        TvSettingsPage.ABOUT -> {
                            item { TvGroupLabel("About") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.SystemUpdate,
                                        title = "Update",
                                        subtitle = "Checks GitHub for a newer version",
                                        value = when {
                                            updateChecking ->
                                                "Checking…"
                                            updateFailed -> "Couldn't check — try again"
                                            else -> updateAvailable?.let { version -> "$version available" }
                                                ?: "Up to date"
                                        },
                                        showChevron = false,
                                    ) {
                                        if (updateChecking) {
                                            return@TvSettingRow
                                        }
                                        updateChecking = true
                                        updateChecked = false
                                        hubScope.launch {
                                            // checkDetailed (1.17.11, audit D5): a
                                            // failed check says so, and because the
                                            // throttle stamps successes only, this
                                            // tap really re-fetches after a failure.
                                            val result = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    UpdateNotice.checkDetailed(
                                                        context,
                                                        manual = true
                                                    )
                                                }.getOrNull()
                                            }
                                            (result as? UpdateNotice
                                                .CheckResult.Available)
                                                ?.release?.let { release ->
                                                    com.xanyme.app.ui
                                                        .components
                                                        .UpdatePrompt
                                                        .show(release)
                                                }
                                            updateAvailable =
                                                (result as? UpdateNotice.CheckResult.Available)?.version
                                            updateFailed =
                                                result is UpdateNotice.CheckResult.Failed
                                            updateChecking = false
                                            updateChecked = true
                                        }
                                    }
                                    TvSettingDivider()
                                    TvInfoRow(
                                        icon = Icons.Filled.Info,
                                        title = "Version",
                                        subtitle = "Xanyme for Android + Android TV",
                                        value = UpdateNotice.currentVersion(context).ifEmpty { "1.3.0" }
                                    )
                                    TvSettingDivider()
                                    TvInfoRow(
                                        icon = Icons.Filled.Info,
                                        title = "License",
                                        subtitle = "Xanyme is free and open source",
                                        value = "MIT"
                                    )
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Send,
                                        title = "Telegram group",
                                        subtitle = "News, help and suggestions — t.me/xreader_xanyme",
                                        value = "Open",
                                        showChevron = false
                                    ) { openTelegramGroup(context) }
                                }
                            }
                            item {
                                Text(
                                    "Data from AniList",
                                    color = TvColors.Tertiary,
                                    fontSize = su(12.8f),
                                    modifier = Modifier.padding(
                                        start = du(28f), end = du(20f), top = du(10f)
                                    )
                                )
                            }
                        }
                    }
                    item {
                        Box(modifier = Modifier.height(du(48f)))
                    }
                }
                }
                }
            }
        }
    }
    picker?.let { request ->
        TvOptionPicker(
            title = request.title,
            options = request.options,
            current = request.current,
            onPick = { value ->
                picker = null
                request.onPick(value)
            },
            onDismiss = { picker = null }
        )
    }
    }
    // 1.17.10: the page host owns entry focus.
    if (shellFocus != null) {
        TvPageFocusHost(
            route = "settings",
            coordinator = shellFocus,
            preferredTargetGate = hubGate,
            fallbackAnchorGate = hubGate,
            modifier = Modifier.fillMaxSize()
        ) { _ ->
            settingsBody()
        }
    } else {
        settingsBody()
    }
}

/** The DNS mode's plain label (the phone list's wording). */
internal fun tvDnsLabel(dnsMode: String): String = when (dnsMode) {
    eu.kanade.tachiyomi.network.DNS_MODE_GOOGLE -> "Google"
    eu.kanade.tachiyomi.network.DNS_MODE_ADGUARD -> "AdGuard"
    eu.kanade.tachiyomi.network.DNS_MODE_QUAD9 -> "Quad9"
    eu.kanade.tachiyomi.network.DNS_MODE_NEXTDNS -> "NextDNS"
    eu.kanade.tachiyomi.network.DNS_MODE_CUSTOM -> "Custom"
    eu.kanade.tachiyomi.network.DNS_MODE_OFF -> "Default (system)"
    else -> "Cloudflare"
}

/** The buffer preset's plain label. */
internal fun tvBufferLabel(presetName: String): String = when (presetName) {
    PlaybackSettings.BufferPreset.LIGHT.name -> "Light"
    PlaybackSettings.BufferPreset.GENEROUS.name -> "Generous"
    else -> "Standard"
}

/** Health words for one source: (short value, plain subtitle). */
internal fun tvHealthWords(status: SourceStatus): Pair<String, String> = when (status) {
    is SourceStatus.Working -> (if (status.proof.startsWith("Working ·")) status.proof else "Working") to status.proof
    is SourceStatus.NotProven ->
        status.reason to "Browse works, playing not ready yet"
    is SourceStatus.Failed -> "Down" to status.reason
    SourceStatus.Testing -> "Checking" to "Its check is running"
    SourceStatus.Unknown -> "Not checked" to "No check has run yet — select to run one"
}

/** A byte count in plain units for the cache row. */
internal fun tvFormatBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
    else -> {
        val tenths = bytes * 10L / (1024L * 1024L)
        "${tenths / 10}.${tenths % 10} MB"
    }
}

/**
 * The hub's account card (accounts declutter): ONE compact
 * card per tracker — avatar initial, tracker + account name,
 * the last-sync line, and the actions (Sync now / Sign in
 * (again), Sign out) as pills INSIDE the card. Selecting a
 * signed-in card no longer pushes a duplicate Account page:
 * sync and sign-out happen right here, exactly as on the
 * phone card. Sign-out keeps its confirm dialog; the actual
 * sign-out/sync work runs through the hub's callbacks, the
 * same calls the old Account page rows made.
 */
@Composable
internal fun TvAccountCard(
    trackerName: String,
    signedIn: Boolean,
    expired: Boolean,
    username: String,
    signedOutText: String,
    lastSyncLine: String?,
    syncRunning: Boolean,
    firstActionModifier: Modifier = Modifier,
    signOutModifier: Modifier = Modifier,
    onOpenSignIn: () -> Unit,
    onSync: () -> Unit,
    onSignOutConfirmed: () -> Unit,
    detailLines: List<String> = emptyList(),
    brokenToken: Boolean = false
) {
    var signOutConfirmOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .padding(start = du(28f), end = du(20f))
            .fillMaxWidth()
            .clip(RoundedCornerShape(du(20f)))
            .background(TvColors.Card)
            .border(
                1.dp,
                TvColors.Text.copy(alpha = 0.09f),
                RoundedCornerShape(du(20f))
            )
            .padding(horizontal = du(15f), vertical = du(12f))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(du(44f))
                    .clip(CircleShape)
                    .background(
                        AccentStore.current.color
                            .copy(alpha = 0.16f)
                    )
                    .border(
                        1.dp,
                        AccentStore.current.color
                            .copy(alpha = 0.45f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (signedIn && username.isNotBlank()) {
                    Text(
                        username.take(1).uppercase(),
                        color = TvColors.Text,
                        fontSize = su(17f),
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Icon(
                        Icons.Filled.Person,
                        contentDescription = null,
                        tint = TvColors.Secondary,
                        modifier = Modifier.size(du(22f))
                    )
                }
            }
            Column(
                modifier = Modifier
                    .padding(start = du(14f))
                    .weight(1f)
            ) {
                Text(
                    if (signedIn && username.isNotBlank()) {
                        "$trackerName — $username"
                    } else {
                        trackerName
                    },
                    color = TvColors.Text,
                    fontSize = su(15.5f),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    when {
                        brokenToken ->
                            "Saved sign-in can't be read — sign in again to keep syncing"
                        !signedIn -> signedOutText
                        expired -> "Sign-in expired — sign in again to keep syncing"
                        detailLines.isNotEmpty() ->
                            detailLines.first()
                        else -> lastSyncLine ?: "Signed in — not synced yet"
                    },
                    color = TvColors.Secondary,
                    fontSize = su(12.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if ((signedIn || brokenToken) && !expired) {
                    detailLines.drop(1).forEach { line ->
                        Text(
                            line,
                            color = TvColors.Secondary,
                            fontSize = su(12.8f),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            // Status chip: signed-in state at a glance.
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .background(TvColors.Surface2)
                    .padding(
                        horizontal = du(10f),
                        vertical = du(5f)
                    )
            ) {
                Text(
                    when {
                        brokenToken || expired ->
                            "Sign in again"
                        signedIn -> "Signed in"
                        else -> "Not signed in"
                    },
                    color = TvColors.Text,
                    fontSize = su(12.8f),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = du(10f)),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            when {
                !signedIn && !brokenToken -> {
                    TvAccountActionPill(
                        label = "Sign in",
                        primary = true,
                        modifier = firstActionModifier,
                        onClick = onOpenSignIn
                    )
                }
                expired || brokenToken -> {
                    TvAccountActionPill(
                        label = "Sign out",
                        primary = false,
                        modifier = signOutModifier,
                        onClick = { signOutConfirmOpen = true }
                    )
                    Spacer(modifier = Modifier.width(du(8f)))
                    TvAccountActionPill(
                        label = "Sign in again",
                        primary = true,
                        modifier = firstActionModifier,
                        onClick = onOpenSignIn
                    )
                }
                else -> {
                    TvAccountActionPill(
                        label = "Sign out",
                        primary = false,
                        modifier = signOutModifier,
                        onClick = { signOutConfirmOpen = true }
                    )
                    Spacer(modifier = Modifier.width(du(8f)))
                    TvAccountActionPill(
                        label = if (syncRunning) "Syncing…" else "Sync now",
                        primary = true,
                        modifier = firstActionModifier,
                        onClick = onSync
                    )
                }
            }
        }
    }
    if (signOutConfirmOpen) {
        AlertDialog(
            onDismissRequest = { signOutConfirmOpen = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    "Sign out of $trackerName",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 24.sp
                    )
                )
            },
            text = {
                com.xanyme.app.ui.theme.MotionDialogWindow()
                Text(
                    "Your library stays on this TV. Xanyme will stop reading and updating your $trackerName list.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            confirmButton = {
                TextButton(shape = RoundedCornerShape(12.dp), 
                    onClick = {
                        signOutConfirmOpen = false
                        onSignOutConfirmed()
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
                    modifier = Modifier.tvInitialFocusIf(true) // TV-only card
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

/** One in-card action pill (1.22.13): a NORMAL button at
 *  rest — Surface2 for Sign in / Sync now / Sign out alike.
 *  It used to rest on the accent fill, and the default
 *  accent is white, so the login buttons looked focused /
 *  selected while focus was somewhere else entirely
 *  (owner box proof). White now means focused, only
 *  focused: white fill, black text, focus ring. The main
 *  action keeps a subtle resting border so it still reads
 *  as the card's primary door without the white fill. */
@Composable
internal fun TvAccountActionPill(
    label: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(TvColors.Surface2)
            .then(
                if (primary && !focused) {
                    Modifier.border(
                        1.dp,
                        TvColors.Text.copy(alpha = 0.35f),
                        RoundedCornerShape(12.dp)
                    )
                } else {
                    Modifier
                }
            )
            .tvPillFocus(focusedFill = Color.White)
            .onFocusChanged { state -> focused = state.isFocused }
            .then(
                if (focused) {
                    Modifier.border(
                        3.dp,
                        TvColors.FocusRing,
                        RoundedCornerShape(12.dp)
                    )
                } else {
                    Modifier
                }
            )
            .clickable { onClick() }
            .padding(horizontal = du(16f), vertical = du(8f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (focused) Color.Black else TvColors.Text,
            fontSize = su(13f),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * The primary-tracker choice on the TV hub as one simple
 * segmented control (accounts declutter): AniList |
 * MyAnimeList in a single pill track, each side its own
 * D-pad stop. 1.22.13 (owner: "primary white unselected"):
 * both sides are NORMAL buttons at rest — the selected
 * side carries only its check mark and full-strength text,
 * never a white/accent fill (the default accent is white,
 * so the old selected fill read as focus). White fill +
 * black text means focused, only focused. This replaces
 * the old picker row (and its duplicate on the removed
 * Account page).
 */
@Composable
internal fun TvPrimaryTrackerSegmented(
    primaryTracker: String,
    onPrimaryTrackerChange: (String) -> Unit,
    aniModifier: Modifier = Modifier,
    malModifier: Modifier = Modifier
) {
    Column(
        modifier = Modifier
            .padding(start = du(28f), end = du(20f))
            .fillMaxWidth()
            .clip(RoundedCornerShape(du(20f)))
            .background(TvColors.Card)
            .border(
                1.dp,
                TvColors.Text.copy(alpha = 0.09f),
                RoundedCornerShape(du(20f))
            )
            .padding(horizontal = du(15f), vertical = du(12f))
    ) {
        Text(
            "Primary tracker",
            color = TvColors.Text,
            fontSize = su(15.5f),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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
            color = TvColors.Secondary,
            fontSize = su(12.8f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = du(10f))
                .clip(RoundedCornerShape(12.dp))
                .background(TvColors.Surface2)
                .padding(du(4f))
        ) {
            listOf(
                MalAuth.TRACKER_ANILIST to "AniList",
                MalAuth.TRACKER_MAL to "MyAnimeList"
            ).forEach { (value, label) ->
                val selected = value == primaryTracker
                var focused by remember(value) { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (value == MalAuth.TRACKER_ANILIST) {
                                aniModifier
                            } else {
                                malModifier
                            }
                        )
                        .clip(RoundedCornerShape(12.dp))
                        // Normal button at rest, selected or
                        // not (1.22.13): no resting fill —
                        // the track shows through, the check
                        // below carries the selection.
                        .background(Color.Transparent)
                        .tvPillFocus(focusedFill = Color.White)
                        .onFocusChanged { state -> focused = state.isFocused }
                        .then(
                            if (focused) {
                                Modifier.border(
                                    3.dp,
                                    TvColors.FocusRing,
                                    RoundedCornerShape(12.dp)
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clickable { onPrimaryTrackerChange(value) }
                        .padding(vertical = du(8f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        // Selected mark visible at rest
                        // (1.22.13): the check + full-strength
                        // text only. White fill + black text
                        // is focus, and only focus.
                        if (selected) "\u2713 $label" else label,
                        color = when {
                            focused -> Color.Black
                            selected -> TvColors.Text
                            else -> TvColors.Secondary
                        },
                        fontSize = su(13f),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/** Grouped-card header: accent bar + uppercase label
 *  at the card's edge. */
@Composable
internal fun TvGroupLabel(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(
            start = du(28f), top = du(20f), bottom = du(8f)
        )
    ) {
        Box(
            modifier = Modifier
                .width(du(3f))
                .height(du(16f))
                .clip(RoundedCornerShape(du(2f)))
                .background(AccentStore.current.color)
        )
        Spacer(modifier = Modifier.width(du(8f)))
        Text(
            text.uppercase(),
            color = AccentStore.current.color,
            fontSize = su(12f),
            fontWeight = FontWeight.Bold,
            letterSpacing = su(0.6f)
        )
    }
}

/** The §3.8 card: L28/R20 margins, radius 16, the frame's card
 *  fill, 4u of vertical padding for the rows inside. */
@Composable
internal fun TvSettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .padding(start = du(28f), end = du(20f))
            .fillMaxWidth()
            .clip(RoundedCornerShape(du(20f)))
            .background(TvColors.Card)
            .border(
                1.dp,
                TvColors.Text.copy(alpha = 0.09f),
                RoundedCornerShape(du(20f))
            )
            .padding(vertical = du(4f)),
        content = content
    )
}

/** The hairline between card rows, inset to the text edge (63u =
 *  15 row padding + 34 icon tile + 14 gap). */
@Composable
internal fun TvSettingDivider() {
    Box(
        modifier = Modifier
            .padding(start = du(63f))
            .fillMaxWidth()
            .height(1.dp)
            .background(TvColors.Text.copy(alpha = 0.08f))
    )
}

/**
 * One §3.8 settings row: H15/V12 padding, the 34×34 icon tile
 * (radius 10, icon 19), title 15.5/600, value/subtitle 12.8 in
 * the secondary colour on one line, chevron 20 tertiary. Focus
 * is the frame's tvRowFocus accent halo at scale 1.0.
 */
@Composable
internal fun TvSettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    showChevron: Boolean = true,
    modifier: Modifier = Modifier,
    // Stable restore identity (P1-3); defaults to the
    // title, which is unique for every fixed row. Rows
    // whose title can twin (installed sources) pass an
    // explicit id.
    rowId: String = title,
    onClick: () -> Unit
) {
    val accent = AccentStore.current.color
    // Patch C restore: sub-page rows report their row id
    // on focus and the remembered row carries the gate;
    // the first row carries the fallback gate.
    val restore = LocalTvSettingsRestore.current
    Row(
        modifier = modifier
            .then(
                when {
                    restore != null && rowId == restore.rowId ->
                        Modifier.focusGate(restore.gate)
                    restore != null &&
                        rowId == restore.fallbackRowId ->
                        Modifier.focusGate(restore.fallbackGate)
                    else -> Modifier
                }
            )
            .onFocusChanged { state ->
                if (state.isFocused && restore != null) {
                    SettingsPlaceMemory.tvPageName?.let { name ->
                        SettingsPlaceMemory
                            .tvFocusedRowIdByPage[name] = rowId
                    }
                    if (rowId == restore.rowId) {
                        restore.onFocused()
                    }
                }
            }
            .fillMaxWidth()
            .tvFrameRowFocus(accent)
            .clickable { onClick() }
            .padding(horizontal = du(15f), vertical = du(12f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(du(38f))
                .clip(RoundedCornerShape(du(12f)))
                .background(
                    AccentStore.current.color
                        .copy(alpha = 0.14f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = AccentStore.current.color,
                modifier = Modifier.size(du(20f))
            )
        }
        Column(
            modifier = Modifier
                .padding(start = du(14f))
                .weight(1f)
        ) {
            Text(
                title,
                color = TvColors.Text,
                fontSize = su(15.5f),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    color = TvColors.Secondary,
                    fontSize = su(12.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (value != null) {
            Box(
                modifier = Modifier
                    .padding(start = du(12f))
                    .clip(RoundedCornerShape(percent = 50))
                    .background(TvColors.Surface2)
                    .padding(
                        horizontal = du(10f),
                        vertical = du(5f)
                    )
            ) {
                Text(
                    value,
                    color = TvColors.Text,
                    fontSize = su(12.8f),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (showChevron) {
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = TvColors.Tertiary,
                modifier = Modifier
                    .padding(start = du(12f))
                    .size(du(20f))
            )
        }
    }
}

/** Display-only sibling of [TvSettingRow]: same geometry, no
 *  click target and no focus stop — for values that are
 *  information, not actions (the version row). */
@Composable
internal fun TvInfoRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    value: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = du(15f), vertical = du(12f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(du(38f))
                .clip(RoundedCornerShape(du(12f)))
                .background(
                    AccentStore.current.color
                        .copy(alpha = 0.14f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = AccentStore.current.color,
                modifier = Modifier.size(du(20f))
            )
        }
        Column(
            modifier = Modifier
                .padding(start = du(14f))
                .weight(1f)
        ) {
            Text(
                title,
                color = TvColors.Text,
                fontSize = su(15.5f),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    color = TvColors.Secondary,
                    fontSize = su(12.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (value != null) {
            Box(
                modifier = Modifier
                    .padding(start = du(12f))
                    .clip(RoundedCornerShape(percent = 50))
                    .background(TvColors.Surface2)
                    .padding(
                        horizontal = du(10f),
                        vertical = du(5f)
                    )
            ) {
                Text(
                    value,
                    color = TvColors.Text,
                    fontSize = su(12.8f),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * A §3.8 switch row: same geometry as [TvSettingRow]; the whole
 * row is the one focus stop and toggles on select, and the
 * platform Switch (accent thumb when on) is display-only inside
 * it — the phone list's one-focus-stop discipline, restated for
 * the frame (no focusable child inside a focused row).
 */
@Composable
internal fun TvSettingSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    modifier: Modifier = Modifier,
    rowId: String = title,
    onChange: (Boolean) -> Unit
) {
    val accent = AccentStore.current.color
    val restore = LocalTvSettingsRestore.current
    Row(
        modifier = modifier
            .then(
                when {
                    restore != null && rowId == restore.rowId ->
                        Modifier.focusGate(restore.gate)
                    restore != null &&
                        rowId == restore.fallbackRowId ->
                        Modifier.focusGate(restore.fallbackGate)
                    else -> Modifier
                }
            )
            .onFocusChanged { state ->
                if (state.isFocused && restore != null) {
                    SettingsPlaceMemory.tvPageName?.let { name ->
                        SettingsPlaceMemory
                            .tvFocusedRowIdByPage[name] = rowId
                    }
                    if (rowId == restore.rowId) {
                        restore.onFocused()
                    }
                }
            }
            .fillMaxWidth()
            .tvFrameRowFocus(accent)
            .clickable { onChange(!checked) }
            .padding(horizontal = du(15f), vertical = du(12f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(du(38f))
                .clip(RoundedCornerShape(du(12f)))
                .background(
                    AccentStore.current.color
                        .copy(alpha = 0.14f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = AccentStore.current.color,
                modifier = Modifier.size(du(20f))
            )
        }
        Column(
            modifier = Modifier
                .padding(start = du(14f))
                .weight(1f)
        ) {
            Text(
                title,
                color = TvColors.Text,
                fontSize = su(15.5f),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    color = TvColors.Secondary,
                    fontSize = su(12.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        com.xanyme.app.ui.theme.MotionSwitch(
            checked = checked,
            onCheckedChange = null,
            
            modifier = Modifier.padding(start = du(12f))
        )
    }
}

/**
 * A pushed section page (§3.8): toolbar 72u with a Back stop and
 * the section title at 18u/700, a hairline under it, then the
 * page body. Back itself is the hub's BackHandler.
 */
@Composable
internal fun TvSettingsPageScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    val accent = AccentStore.current.color
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Bg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(du(72f))
                .padding(start = du(28f), end = du(20f)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(du(40f))
                    .clip(CircleShape)
                    .tvFrameRowFocus(accent)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = TvColors.Text,
                    modifier = Modifier.size(du(20f))
                )
            }
            Text(
                title,
                color = TvColors.Text,
                fontSize = su(18f),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = du(12f))
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(TvColors.Text.copy(alpha = 0.08f))
        )
        content()
    }
}

/**
 * The frame's option picker (§3.8): a 400u-wide dialog on the
 * raised surface, radius 16, title 22u; rows at H24/V14 with the
 * label at 17u/600 and the current choice carrying a 20u accent
 * check — and initial focus, so D-pad travel starts on the
 * current value.
 */
@Composable
internal fun TvOptionPicker(
    title: String,
    options: List<Pair<String, String>>,
    current: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = AccentStore.current.color
    val currentGate = remember { FocusGate() }
    LaunchedEffect(Unit) {
        // Bounded like the page restore (P1-3): the
        // claimant row is composed with the dialog, so
        // 600 ms is generous; an empty option list must
        // not wait out the 10 s claim default.
        currentGate.claim(TV_SETTINGS_RESTORE_CLAIM_MS)
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .motionIncoming(
                    title, isTv = true
                )
                .width(du(400f))
                .clip(RoundedCornerShape(du(16f)))
                .background(TvColors.Surface)
                .padding(vertical = du(12f))
        ) {
            Text(
                title,
                color = TvColors.Text,
                fontSize = su(22f),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(
                    horizontal = du(24f), vertical = du(8f)
                )
            )
            // Claimant fallback (1.22.11 fresh review): when
            // the stored value is not among the options
            // (e.g. speed 1.75 picked in the player, a
            // language outside the short list) no row was
            // selected, currentGate attached nowhere, and
            // the dialog opened with NO focus — dead D-pad.
            // The first row claims then.
            val claimantValue = options.firstOrNull {
                it.first == current
            }?.first ?: options.firstOrNull()?.first
            LazyColumn(
                modifier = Modifier
                    .heightIn(max = du(420f))
            ) {
            items(options) { option ->
                val value = option.first
                val label = option.second
                val selected = value == current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFrameRowFocus(accent)
                        .then(
                            if (value == claimantValue) {
                                Modifier.focusGate(currentGate)
                            } else {
                                Modifier
                            }
                        )
                        .clickable { onPick(value) }
                        .padding(horizontal = du(24f), vertical = du(14f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        label,
                        color = TvColors.Text,
                        fontSize = su(17f),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = "Current",
                            tint = accent,
                            modifier = Modifier.size(du(20f))
                        )
                    }
                }
            }
            }
        }
    }
}
