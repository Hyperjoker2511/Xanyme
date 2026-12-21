package com.xanyme.app.ui.screens

// ===== File map (big file, Patch 5 sweep) =====
// 1. SettingsScreen: phone section doors + rows,
//    DNS/accent/edges/sign-in overlays.
// 2. Account doors: AniListDoor / MalDoor /
//    primary tracker, shared row components.
// 3. TvSettingsHub: TV pages over the SAME stores
//    as the phone rows (never a second setting).
// Split candidate: TV hub into its own file.
// Not split in Patch 5.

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

// Material 3 motion tokens (PLAYER-M3-SPEC-150, the 1.5.0 player
// language the owner named as this screen's reference): Emphasized
// Decelerate entering, Emphasized Accelerate exiting, Medium-2
// 300 ms in / 200 ms out. The overlays on this screen ride them.
private val SettingsEmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val SettingsEmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

/**
 * Settings search matching (1.22.5 doubt-review): the query
 * is split into words and EVERY word must match the row's
 * keywords (any order — "skip opening" finds auto-skip
 * openings), hyphens/spaces are the same ("auto skip" =
 * "auto-skip"), and plain synonyms expand each word
 * (intro→openings, color→colour, login→sign in, …).
 */
internal val SETTINGS_SEARCH_SYNONYMS: Map<String, List<String>> = mapOf(
    "intro" to listOf("openings", "opening"),
    "opening" to listOf("openings", "intro"),
    "outro" to listOf("endings", "ending"),
    "ending" to listOf("endings", "outro"),
    "color" to listOf("colour", "accent"),
    "colour" to listOf("color", "accent"),
    "login" to listOf("sign", "account"),
    "signin" to listOf("sign", "account"),
    "account" to listOf("accounts", "sign"),
    "subs" to listOf("subtitles", "subtitle"),
    "subtitle" to listOf("subtitles"),
    "captions" to listOf("subtitles", "subtitle"),
    "download" to listOf("downloads"),
    "downloads" to listOf("download"),
    "storage" to listOf("cache", "data", "backup"),
    "internet" to listOf("dns", "connection"),
    "network" to listOf("dns", "connection"),
    "picture" to listOf("poster", "screen"),
    "size" to listOf("poster"),
    "theme" to listOf("accent", "colour", "color"),
    "dark" to listOf("theme", "accent"),
    "update" to listOf("version", "about"),
    "version" to listOf("update", "about"),
    "test" to listOf("self-test", "diagnostics"),
    "check" to listOf("self-test", "diagnostics", "update"),
    "language" to listOf("audio", "subtitles", "subtitle"),
    "sound" to listOf("audio"),
    "voice" to listOf("audio"),
    "next" to listOf("autoplay", "episode"),
    "episode" to listOf("autoplay", "next"),
    "skip" to listOf("auto-skip"),
    "tracker" to listOf("anilist", "myanimelist", "sync"),
    "tracking" to listOf("tracker", "sync"),
    "mal" to listOf("myanimelist"),
    "export" to listOf("backup", "data"),
    "import" to listOf("restore", "backup"),
    "save" to listOf("backup", "data"),
    "group" to listOf("telegram"),
    "chat" to listOf("telegram")
)

internal fun settingsSearchMatches(query: String, keywords: String): Boolean {
    val words = query.lowercase()
        .split(Regex("[^a-z0-9]+"))
        .filter { it.isNotBlank() }
    if (words.isEmpty()) return true
    val haystack = " " + keywords.lowercase().replace('-', ' ') + " "
    return words.all { word ->
        val options = listOf(word) + (SETTINGS_SEARCH_SYNONYMS[word] ?: emptyList())
        options.any { option ->
            val needle = option.replace('-', ' ')
            haystack.contains(needle)
        }
    }
}

/** Every searchable row's keywords, for the empty state. */
internal val SETTINGS_SEARCH_KEYS: List<String> = listOf(
    "accounts sync anilist myanimelist tracker",
    "anilist account sync sign in qr phone",
    "myanimelist mal account sync sign in qr phone",
    "primary tracker anilist myanimelist",
    "playback autoplay auto-skip buffer cache audio",
    "autoplay next episode",
    "auto-skip openings intro skip",
    "auto-skip endings outro skip",
    "delete watched downloads",
    "buffer playback",
    "playback cache clear storage",
    "audio language",
    "subtitles language",
    "subtitles by default",
    "subtitle language",
    "connection dns",
    "dns connection https cloudflare google adguard quad9 nextdns custom",
    "screen poster size",
    "poster size screen",
    "app size text bigger smaller large",
    "theme accent colour color",
    "accent colour color theme",
    "amoled black oled theme",
    "card score rating show hide",
    "theme light dark system appearance",
    "reduce animations motion",
    "card roundness corners radius",
    "card title show hide",
    "card episode count show hide",
    "hero genre chips show hide",
    "home hero show hide banner",
    "home continue watching row show hide",
    "home trending row show hide",
    "home top airing row show hide",
    "home popular season row show hide",
    "home upcoming row show hide",
    "home recommendations row show hide",
    "home genre rows show hide",
    "card glow shadow accent",
    "dynamic poster colour color accent hero",
    "glass intensity blur nav",
    "library view grid list",
    "library sort default order",
    "default playback speed",
    "subtitle colour color background preview",
    "help diagnostics self-test",
    "external player vlc mx other player",
    "cache clear storage diagnostics records",
    "hard soft dub subtitle type default",
    "sources manage extensions repositories",
    "diagnostics help",
    "install self-test sources help",
    "your data backup restore",
    "back up backup data",
    "restore backup data",
    "backup restore data",
    "about update telegram version",
    "update check version about",
    "telegram group about",
    "version about",
    "data anilist about credits"
)

@OptIn(ExperimentalLayoutApi::class)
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
    // Custom DNS (1.18.2, owner: "No option to add DNS our
    // own — very useful on TV"): own DoH URL, edited in a
    // dialog reachable from both faces.
    var dnsCustomUrl by remember {
        mutableStateOf(
            runCatching { eu.kanade.tachiyomi.network.NetworkHelper.get().customDnsUrl }
                .getOrDefault("")
        )
    }
    var dnsDialogOpen by remember { mutableStateOf(false) }
    // Which editor the dialog is: Custom (any plain name or
    // DoH address) or NextDNS (the viewer's own config id).
    var dnsDialogMode by remember {
        mutableStateOf(eu.kanade.tachiyomi.network.DNS_MODE_CUSTOM)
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
    val ad = com.xanyme.app.ui.components.rememberPhoneAdaptive()
    val navClearance =
        com.xanyme.app.ui.components.rememberPhoneNavClearance()
    val sidePad = if (isTv) {
        SafeMargins.margin(context, isTv)
    } else {
        ad.gutter
    }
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
    // MyAnimeList door (Round 1): the optional second tracker,
    // same overlay + auth-tick idiom as the AniList door above.
    // AniList stays the default primary tracker; the choice is
    // the viewer's, stored by MalAuth in the default prefs.
    var malPanelOpen by remember { mutableStateOf(false) }
    var malAuthTick by remember { mutableStateOf(0) }
    BackHandler(enabled = malPanelOpen) { malPanelOpen = false }
    // QR sign-in (1.22.15): no combined QR door here any
    // more — AniList sign-in and MyAnimeList sign-in each
    // carry their OWN QR option inside their panels, so a
    // QR can only ever sign in to its own tracker.
    var primaryTracker by remember { mutableStateOf(MalAuth.primaryTracker(context)) }
    // Accounts cards must show the signed-in state the moment
    // the viewer is back (browser sign-in completes while
    // Settings sits behind the panel / browser): re-read both
    // stores on every resume, not only on panel callbacks.
    DisposableEffect(context) {
        val activity = context as? ComponentActivity
        if (activity == null) {
            onDispose {}
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    aniListAuthTick++
                    malAuthTick++
                }
            }
            activity.lifecycle.addObserver(observer)
            onDispose { activity.lifecycle.removeObserver(observer) }
        }
    }
    // Round 1 opt-in toggles (owner defaults: both OFF). The
    // keys are the contract with the player/downloads work:
    // "auto_skip_enabled" and "delete_watched_downloads" in the
    // default SharedPreferences, read there when they act.
    var autoSkipOp by remember {
        mutableStateOf(playerPrefs.getBoolean("auto_skip_op_enabled", playerPrefs.getBoolean("auto_skip_enabled", false)))
    }
    var autoSkipEd by remember {
        mutableStateOf(playerPrefs.getBoolean("auto_skip_ed_enabled", playerPrefs.getBoolean("auto_skip_enabled", false)))
    }
    var deleteWatchedDownloads by remember {
        mutableStateOf(playerPrefs.getBoolean("delete_watched_downloads", false))
    }
    // Backup & restore (1.3.0): one versioned file in the app's
    // external folder; the status line under the doors says what
    // happened, in plain words.
    val settingsScope = rememberCoroutineScope()
    var backupStatus by remember { mutableStateOf<String?>(null) }
    // Phone parity (1.17.11, audit D8): five controls that
    // existed only inside the TV hub — buffer preset, playback
    // cache, poster size, install self-test, manual update
    // check — get phone rows below, in the phone list's own
    // cycle-on-tap idiom, over the SAME stores the hub reads
    // (PlaybackSettings / PlaybackCache / PosterSizeSetting /
    // SourceHealth / UpdateNotice). Nothing here is a second
    // implementation; only the presentation is the phone's.
    var phoneBufferPreset by remember {
        mutableStateOf(PlaybackSettings.preset(context).name)
    }
    var phoneCacheBytes by remember {
        mutableStateOf(PlaybackCache.sizeBytes(context))
    }
    var phonePosterSize by remember {
        mutableStateOf(PosterSizeSetting.current(context))
    }
    var phoneSelfTestStatus by remember { mutableStateOf<String?>(null) }
    var phoneUpdateStatus by remember { mutableStateOf<String?>(null) }
    var defaultSpeed by remember {
        mutableStateOf(playerPrefs.getFloat(PlayerPrefs.KEY_SPEED, 1f))
    }
    // Preferred server sub-type (1.22.9, owner: hard-subs by
    // default, Soft/Dub options): the player's link ranking
    // reads this same store on every resolve, both faces.
    var preferredSubType by remember {
        mutableStateOf(PlaybackSettings.preferredSubType(context))
    }
    // Player choice (external player): where episodes play —
    // our player, an external player app (the picked app is
    // remembered and opens directly, never asked again), or
    // ask every time. PlayerCore reads this same key
    // (ExternalPlayer) when an episode opens, on both faces;
    // the TV hub keeps its own state over the same store,
    // like default speed.
    var playerChoice by remember {
        mutableStateOf(ExternalPlayer.mode(playerPrefs))
    }
    var rememberedPlayerLabel by remember {
        mutableStateOf(
            ExternalPlayer.rememberedPlayer(playerPrefs)?.label
        )
    }
    // Same default prefs store the player/TV write; refresh
    // mode + remembered label on resume so a pick made in
    // the player (or Forget elsewhere) shows truthfully.
    DisposableEffect(context) {
        val activity = context as? ComponentActivity
        if (activity == null) {
            onDispose {}
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    playerChoice = ExternalPlayer.mode(playerPrefs)
                    rememberedPlayerLabel = ExternalPlayer
                        .rememberedPlayer(playerPrefs)?.label
                }
            }
            activity.lifecycle.addObserver(observer)
            onDispose { activity.lifecycle.removeObserver(observer) }
        }
    }

    // Entry focus: the TV hub owns it (hubGate inside
    // TvSettingsHub, hosted by TvPageFocusHost). The phone list
    // is touch-first and claims nothing. (Audit fix: a latched
    // first-row gate used to live here, but the phone list only
    // attached it inside a dead isTv branch and the TV face
    // never composed this list at all — the claim fired on a
    // gate with no node.)

    // Material 3 rebuild (1.6.0, workstream S): one grouped list,
    // ~60% of the screen wide on TV. Rows are M3 Surfaces speaking
    // in colorScheme + typography roles (see SettingRow /
    // SettingSwitch below); group headings and values follow the
    // accent discipline — violet only for its four jobs.
    Box(modifier = Modifier.fillMaxSize()) {
    if (isTv) {
        // The TV face (1.15.0, Zangetsu frame §3.8 as corrected by
        // C-B14): the single-column hub in TvSettingsHub below. It
        // reads and writes the SAME stores as the phone list beside
        // it — same prefs keys, same AccentStore, same NetworkHelper
        // DNS mode, same BackupStore — only the presentation is the
        // frame's. The phone list below is behaviour-identical to
        // before this build (PhoneSettingsDoorContractTest guards
        // its entries).
        TvSettingsHub(
            dnsMode = dnsMode,
            autoplay = autoplay,
            subtitlesOn = subtitlesOn,
            audioLang = audioLang,
            subLang = subLang,
            languageOptions = languageOptions,
            backupStatus = backupStatus,
            aniListAuthTick = aniListAuthTick,
            malAuthTick = malAuthTick,
            autoSkipOp = autoSkipOp,
            autoSkipEd = autoSkipEd,
            deleteWatchedDownloads = deleteWatchedDownloads,
            primaryTracker = primaryTracker,
            onOpenDiagnostics = onOpenDiagnostics,
            onDnsModeChange = { mode ->
                if (mode == eu.kanade.tachiyomi.network.DNS_MODE_CUSTOM ||
                    mode == eu.kanade.tachiyomi.network.DNS_MODE_NEXTDNS
                ) {
                    dnsDialogMode = mode
                    dnsDialogOpen = true
                } else {
                    // Patch 5 sweep: a failed apply
                    // left the row showing the new
                    // mode anyway — revert + say so.
                    val ok = runCatching {
                        eu.kanade.tachiyomi.network
                            .NetworkHelper.get()
                            .setDnsMode(mode)
                    }.isSuccess
                    if (ok) {
                        dnsMode = mode
                    } else {
                        settingsPlainToast(
                            context,
                            "That DNS change couldn't " +
                                "be applied — nothing " +
                                "was changed."
                        )
                    }
                }
            },
            onAutoplayChange = {
                autoplay = it
                playerPrefs.edit().putBoolean(PlayerPrefs.KEY_AUTOPLAY_NEXT, it).apply()
            },
            onSubtitlesChange = {
                subtitlesOn = it
                storedSubPref = if (it) "auto" else "off"
                playerPrefs.edit().putString(PlayerPrefs.KEY_SUB_PREF, storedSubPref).apply()
            },
            onAudioLangChange = {
                audioLang = it
                playerPrefs.edit().putString(PlayerPrefs.KEY_AUDIO_LANG, it).apply()
            },
            onSubLangChange = {
                subLang = it
                playerPrefs.edit().putString(PlayerPrefs.KEY_SUB_LANG, it).apply()
            },
            onOpenEdges = {
                edgesCandidate = SafeMargins.storedDp(context)
                edgesOpen = true
            },
            onOpenAccent = { accentOpen = true },
            onOpenAniListPanel = { aniListPanelOpen = true },
            onAniListAuthChanged = { aniListAuthTick++ },
            onOpenMalPanel = { malPanelOpen = true },
            onMalAuthChanged = { malAuthTick++ },
            onAutoSkipOpChange = {
                autoSkipOp = it
                playerPrefs.edit().putBoolean("auto_skip_op_enabled", it).apply()
            },
            onAutoSkipEdChange = {
                autoSkipEd = it
                playerPrefs.edit().putBoolean("auto_skip_ed_enabled", it).apply()
            },
            onDeleteWatchedDownloadsChange = {
                deleteWatchedDownloads = it
                playerPrefs.edit().putBoolean("delete_watched_downloads", it).apply()
            },
            onPrimaryTrackerChange = {
                primaryTracker = it
                MalAuth.setPrimaryTracker(context, it)
            },
            onBackup = {
                backupStatus = "Backing up…"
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
            },
            onRestore = {
                backupStatus = "Restoring…"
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
        )
    } else {
    // Settings search (1.22.5, phone): multi-word +
    // synonym matching (settingsSearchMatches); blank
    // shows everything. rememberSaveable so the query
    // survives rotation / process recreation.
    var settingsQuery by rememberSaveable { mutableStateOf("") }
    fun settingsMatches(keywords: String): Boolean =
        settingsSearchMatches(settingsQuery, keywords)
    // 1.22.6: separate section doors like Xreader (Account /
    // Playback / Video / Sources / Downloads / Appearance /
    // About). Blank query + no section = doors only; a section
    // shows only its rows; searching shows matching rows
    // across ALL sections with their group headers. Every row
    // keeps its exact consumer — only visibility is gated.
    var phoneSection by rememberSaveable { mutableStateOf<String?>(null) }
    fun sectionVisible(section: String): Boolean =
        settingsQuery.isNotBlank() || phoneSection == section
    BackHandler(enabled = phoneSection != null || settingsQuery.isNotBlank()) {
        // Back peels one layer: search first, then the section.
        if (settingsQuery.isNotBlank()) {
            settingsQuery = ""
        } else {
            phoneSection = null
        }
    }
    val settingsSearchEmpty = settingsQuery.isNotBlank() &&
        SETTINGS_SEARCH_KEYS.none { settingsMatches(it) }
    LazyColumn(
        modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .padding(horizontal = sidePad),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            bottom = navClearance
        ),
        verticalArrangement = Arrangement.spacedBy(ad.dp(8f))
    ) {
        item {
            // Mobile redesign (1.21.0).
            com.xanyme.app.ui.components.MobileHeader(
                title = "Settings",
                subtitle = "Make Xanyme yours",
                modifier = Modifier.padding(top = ad.dp(20f), bottom = ad.dp(8f))
            )
        }
        // Accounts first (1.18.3, owner: sign-in was "way
        // bottom can't find"): AniList + MyAnimeList cards
        // sit directly under the title, sign-in state and
        // the Primary tracker choice with them. Same doors,
        // same stores — only the position changed.
        item {
            androidx.compose.material3.OutlinedTextField(
                value = settingsQuery,
                onValueChange = { settingsQuery = it },
                placeholder = { Text("Search settings") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
                    .heightIn(min = ad.dp(56f))
            )
        }
        if (settingsSearchEmpty) item {
            Text(
                "No settings match \u201C${settingsQuery.trim()}\u201D — try a shorter word, like \u201Cskip\u201D or \u201Ccolour\u201D.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        }
        if (settingsQuery.isBlank() && phoneSection == null) {
            val doors = listOf(
                Triple("account", "Account", "AniList, MyAnimeList and sync"),
                Triple("playback", "Playback", "Autoplay, skip, buffer and audio"),
                Triple("video", "Video", "Subtitles and subtitle language"),
                Triple("sources", "Sources", "Connection and DNS"),
                Triple("downloads", "Downloads", "Downloaded episodes on this device"),
                Triple("appearance", "Appearance", "Accent colour, screen and poster size"),
                Triple("about", "About", "Backup, help, version and updates")
            )
            items(doors.size) { i ->
                val door = doors[i]
                SettingRow(door.second, door.third, "›", isTv = false) {
                    phoneSection = door.first
                }
            }
        }
        if (settingsQuery.isBlank() && phoneSection != null) item {
            SettingRow(
                "‹ All settings",
                when (phoneSection) {
                    "account" -> "Account"
                    "playback" -> "Playback"
                    "video" -> "Video"
                    "sources" -> "Sources"
                    "downloads" -> "Downloads"
                    "appearance" -> "Appearance"
                    else -> "About"
                },
                "",
                isTv = false
            ) { phoneSection = null }
        }
        if (settingsMatches("accounts sync anilist myanimelist tracker") && sectionVisible("account")) item { SettingGroup("Account") }
        if (settingsMatches("anilist account sync sign in qr phone") && sectionVisible("account")) item {
            AniListDoor(
                isTv = isTv,
                authTick = aniListAuthTick,
                showGroup = false,
                onOpenSignIn = { aniListPanelOpen = true },
                onAuthChanged = { aniListAuthTick++ }
            )
        }
        if (settingsMatches("myanimelist mal account sync sign in qr phone") && sectionVisible("account")) item {
            MalDoor(
                isTv = isTv,
                authTick = malAuthTick,
                showGroup = false,
                onOpenSignIn = { malPanelOpen = true },
                onAuthChanged = { malAuthTick++ }
            )
        }
        if (settingsMatches("primary tracker anilist myanimelist") && sectionVisible("account")) item {
            PrimaryTrackerSegmented(
                primaryTracker = primaryTracker,
                onPrimaryTrackerChange = {
                    primaryTracker = it
                    MalAuth.setPrimaryTracker(context, it)
                }
            )
        }
        if (settingsMatches("playback autoplay auto-skip buffer cache audio player external") && sectionVisible("playback")) item { SettingGroup("Playback") }
        if (settingsMatches("player external mx vlc ask another app") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Player",
                "Where episodes play." +
                    (rememberedPlayerLabel?.let {
                        " Remembered player: $it."
                    } ?: ""),
                options = listOf(
                    ExternalPlayer.MODE_INTERNAL to "Our player",
                    ExternalPlayer.MODE_EXTERNAL to "External player",
                    ExternalPlayer.MODE_ASK to "Ask every time"
                ),
                selected = playerChoice
            ) {
                playerChoice = it
                ExternalPlayer.setMode(playerPrefs, it)
            }
        }
        if (rememberedPlayerLabel != null &&
            settingsMatches("player external forget remembered change") &&
            sectionVisible("playback")
        ) item {
            SettingRow(
                "Remembered player",
                "${rememberedPlayerLabel} opens directly for External player. Tap to forget it — the next external play asks you to pick again.",
                value = "Forget",
                isTv = isTv
            ) {
                ExternalPlayer.forgetPlayer(playerPrefs)
                rememberedPlayerLabel = null
            }
        }
        if (settingsMatches("autoplay next episode") && sectionVisible("playback")) item {
            SettingSwitch(
                "Autoplay next episode", "Start the next episode automatically", autoplay,
                isTv = isTv
            ) {
                autoplay = it
                playerPrefs.edit().putBoolean(PlayerPrefs.KEY_AUTOPLAY_NEXT, it).apply()
            }
        }
        if (settingsMatches("auto-skip openings intro skip") && sectionVisible("playback")) item {
            SettingSwitch(
                "Auto-skip openings",
                "Skip openings automatically when their times are known — off keeps the manual Skip button",
                autoSkipOp,
                isTv = isTv
            ) {
                autoSkipOp = it
                playerPrefs.edit().putBoolean("auto_skip_op_enabled", it).apply()
            }
        }
        if (settingsMatches("auto-skip endings outro skip") && sectionVisible("playback")) item {
            SettingSwitch(
                "Auto-skip endings",
                "Skip endings automatically when their times are known — off keeps the manual Skip button",
                autoSkipEd,
                isTv = isTv
            ) {
                autoSkipEd = it
                playerPrefs.edit().putBoolean("auto_skip_ed_enabled", it).apply()
            }
        }
        if (settingsMatches("downloads delete watched") && sectionVisible("downloads")) item { SettingGroup("Downloads") }
        if (settingsMatches("delete watched downloads") && sectionVisible("downloads")) item {
            SettingSwitch(
                "Delete watched downloads",
                "Remove a downloaded episode from this device after you finish watching it",
                deleteWatchedDownloads,
                isTv = isTv
            ) {
                deleteWatchedDownloads = it
                playerPrefs.edit().putBoolean("delete_watched_downloads", it).apply()
            }
        }
        if (settingsMatches("buffer playback") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Buffer",
                "How much video is kept ready ahead of the picture",
                options = listOf(
                    PlaybackSettings.BufferPreset.LIGHT.name to "Light",
                    PlaybackSettings.BufferPreset.STANDARD.name to "Standard",
                    PlaybackSettings.BufferPreset.GENEROUS.name to "Generous"
                ),
                selected = phoneBufferPreset
            ) { name ->
                phoneBufferPreset = name
                PlaybackSettings.setPreset(
                    context,
                    PlaybackSettings.BufferPreset.valueOf(name)
                )
            }
        }
        if (settingsMatches("playback cache clear storage") && sectionVisible("playback")) item {
            SettingRow(
                "Playback cache",
                "Cleans itself automatically. Clear is extra.",
                tvFormatBytes(phoneCacheBytes),
                isTv = isTv,
                trailingButton = "Clear"
            ) {
                settingsScope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching {
                            PlaybackCache.clear(context)
                        }.isSuccess
                    }
                    phoneCacheBytes =
                        PlaybackCache.sizeBytes(context)
                    settingsPlainToast(
                        context,
                        if (ok) {
                            "Playback cache cleared."
                        } else {
                            "The cache couldn't be " +
                                "cleared — it cleans " +
                                "itself automatically."
                        }
                    )
                }
            }
        }
        if (settingsMatches("audio language") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Audio language",
                "The dub language new episodes try first, when the source offers it",
                options = languageOptions.map {
                    it to it.ifBlank { "Any" }
                },
                selected = audioLang
            ) {
                audioLang = it
                playerPrefs.edit().putString(PlayerPrefs.KEY_AUDIO_LANG, it).apply()
            }
        }
        if (settingsMatches("preferred server hard soft dub sub type") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Preferred server",
                "Server type new episodes try first — you can still switch server inside the player",
                options = listOf(
                    "hard" to "Hard sub first",
                    "soft" to "Soft sub first",
                    "dub" to "Dub first"
                ),
                selected = preferredSubType
            ) {
                preferredSubType = it
                PlaybackSettings.setPreferredSubType(context, it)
            }
        }
        if (settingsMatches("default playback speed") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Default playback speed",
                "Speed new shows start at — a speed picked inside the player is remembered for that show only",
                options = listOf(
                    "0.5" to "0.5x", "0.75" to "0.75x", "1.0" to "1x",
                    "1.25" to "1.25x", "1.5" to "1.5x",
                    // 1.75: the player's own speed list offers
                    // it; without it here a stored 1.75 showed
                    // no selected chip (1.22.11 fresh review).
                    "1.75" to "1.75x", "2.0" to "2x"
                ),
                selected = defaultSpeed.toString()
            ) {
                defaultSpeed = it.toFloat()
                playerPrefs.edit()
                    .putFloat(PlayerPrefs.KEY_SPEED, defaultSpeed).apply()
            }
        }
        if (settingsMatches("subtitles language default") && sectionVisible("video")) item { SettingGroup("Video & subtitles") }
        if (settingsMatches("subtitles by default") && sectionVisible("video")) item {
            SettingSwitch("Subtitles by default", "Show subtitles when the source offers them", subtitlesOn, isTv = isTv) {
                subtitlesOn = it
                storedSubPref = if (it) "auto" else "off"
                playerPrefs.edit().putString(PlayerPrefs.KEY_SUB_PREF, storedSubPref).apply()
            }
        }
        if (settingsMatches("subtitle language") && sectionVisible("video")) item {
            SettingChoiceRow(
                "Subtitle language",
                "The subtitle language new episodes try first, when the source offers it",
                options = languageOptions.map {
                    it to it.ifBlank { "English first" }
                },
                selected = subLang
            ) {
                subLang = it
                playerPrefs.edit().putString(PlayerPrefs.KEY_SUB_LANG, it).apply()
            }
        }
        if (settingsMatches("subtitle colour color background preview") && sectionVisible("video")) item {
            Column {
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black)
                        .padding(vertical = 16.dp, horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Subtitle preview — colour & background",
                        color = AppearanceStore.subtitleColor(),
                        fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                Color.Black.copy(
                                    alpha = AppearanceStore
                                        .subtitleBgAlpha() / 255f
                                )
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
        if (settingsMatches("subtitle colour color") && sectionVisible("video")) item {
            SettingChoiceRow(
                "Subtitle colour",
                "Player subtitles only — burned-in hard subs cannot change",
                options = AppearanceStore.subtitleColorOptions
                    .map { it.first to it.first },
                selected = AppearanceStore.subtitleColorName
            ) { AppearanceStore.setSubtitleColorName(context, it) }
        }
        if (settingsMatches("subtitle background") && sectionVisible("video")) item {
            SettingChoiceRow(
                "Subtitle background",
                "Player subtitles only — burned-in hard subs cannot change",
                options = listOf(
                    "0" to "None", "1" to "Soft", "2" to "Strong"
                ),
                selected = AppearanceStore.subtitleBg.toString()
            ) { AppearanceStore.setSubtitleBg(context, it.toInt()) }
        }
        if (settingsMatches("subtitle outline edge shadow") && sectionVisible("video")) item {
            SettingChoiceRow(
                "Subtitle outline",
                "Player subtitles only — burned-in hard subs cannot change",
                options = listOf(
                    "0" to "Outline", "1" to "None", "2" to "Shadow"
                ),
                selected = AppearanceStore.subtitleEdge.toString()
            ) { AppearanceStore.setSubtitleEdge(context, it.toInt()) }
        }
        if (settingsMatches("controls auto hide player seconds") && sectionVisible("video")) item {
            SettingChoiceRow(
                "Controls auto-hide",
                "How long player controls stay before hiding",
                options = listOf(
                    "3" to "3 seconds", "5" to "5 seconds",
                    "8" to "8 seconds"
                ),
                selected = AppearanceStore.controlsAutoHideSec.toString()
            ) {
                AppearanceStore.setControlsAutoHideSec(
                    context, it.toInt()
                )
            }
        }
        if (settingsMatches("connection dns https cloudflare google adguard quad9 nextdns custom") && sectionVisible("sources")) item { SettingGroup("Sources & network") }
        if (settingsMatches("dns connection https cloudflare google adguard quad9 nextdns custom") && sectionVisible("sources")) item {
            SettingChoiceRow(
                "DNS-over-HTTPS",
                if (
                    (dnsMode == eu.kanade.tachiyomi.network.DNS_MODE_CUSTOM ||
                        dnsMode == eu.kanade.tachiyomi.network.DNS_MODE_NEXTDNS) &&
                    dnsCustomUrl.isNotBlank()
                ) {
                    // Query masked: a custom endpoint can
                    // carry a token there, and this line
                    // sits on screen / in screenshots
                    // (reviewer P2). Stored value untouched.
                    "Your own DNS: " +
                        dnsCustomUrl.substringBefore('?') +
                        (if ('?' in dnsCustomUrl) "?…" else "") +
                        " — tap Custom or NextDNS to change it"
                } else {
                    "Encrypted DNS for the app and its sources — bypasses ISP DNS blocking of source sites. Default uses your network's DNS; Cloudflare is Xanyme's shipped choice."
                },
                options = listOf(
                    eu.kanade.tachiyomi.network.DNS_MODE_OFF to "Default",
                    eu.kanade.tachiyomi.network.DNS_MODE_CLOUDFLARE to "Cloudflare",
                    eu.kanade.tachiyomi.network.DNS_MODE_GOOGLE to "Google",
                    eu.kanade.tachiyomi.network.DNS_MODE_ADGUARD to "AdGuard",
                    eu.kanade.tachiyomi.network.DNS_MODE_QUAD9 to "Quad9",
                    eu.kanade.tachiyomi.network.DNS_MODE_NEXTDNS to "NextDNS",
                    eu.kanade.tachiyomi.network.DNS_MODE_CUSTOM to "Custom"
                ),
                selected = dnsMode
            ) { mode ->
                // Every choice directly reachable, any time
                // (1.18.3: the old cycle trapped the viewer —
                // Google's next step was the Custom dialog,
                // and cancelling it looped back to Google,
                // so Default/Off could not be reached).
                if (mode == eu.kanade.tachiyomi.network.DNS_MODE_CUSTOM ||
                    mode == eu.kanade.tachiyomi.network.DNS_MODE_NEXTDNS
                ) {
                    dnsDialogMode = mode
                    dnsDialogOpen = true
                } else {
                    val ok = runCatching {
                        eu.kanade.tachiyomi.network
                            .NetworkHelper.get()
                            .setDnsMode(mode)
                    }.isSuccess
                    if (ok) {
                        dnsMode = mode
                    } else {
                        settingsPlainToast(
                            context,
                            "That DNS change couldn't " +
                                "be applied — nothing " +
                                "was changed."
                        )
                    }
                }
            }
        }
        if (settingsMatches("screen poster size app text bigger smaller") && sectionVisible("appearance")) item { SettingGroup("Screen") }
        // App size (owner, 2026-12-18): system extra-large
        // text must not make the app bigger — Xanyme stays
        // Normal whatever the system text size says, and
        // this row is the only size lever (root density
        // override in MainActivity, both faces).
        if (settingsMatches("app size text bigger smaller large") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "App size",
                "How big everything in Xanyme is. The device text size does not change Xanyme — pick Large or Extra large here if you want it bigger.",
                options = AppearanceStore.APP_SIZE_OPTIONS.map {
                    it.toString() to AppearanceStore.appSizeLabel(it)
                },
                selected = AppearanceStore.appSizePercent.toString()
            ) {
                AppearanceStore.setAppSizePercent(context, it.toInt())
            }
        }
        // No phone "Screen edges" row: SafeMargins.margin() is a
        // fixed 20dp on phone, so the calibration changed
        // nothing here — a dead control. It stays on the TV
        // Interface page, where overscan is real.
        if (settingsMatches("poster size screen") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Poster size",
                "Poster cards on Home and in your library, phone and TV",
                options = PosterSizeSetting.values.map {
                    it to PosterSizeSetting.label(it)
                },
                selected = phonePosterSize
            ) {
                phonePosterSize = it
                PosterSizeSetting.select(context, it)
            }
        }
        if (settingsMatches("theme accent colour color amoled oled black card score rating") && sectionVisible("appearance")) item { SettingGroup("Theme") }
        if (settingsMatches("accent colour color theme") && sectionVisible("appearance")) item {
            // One row + the swatch dialog (the dialog existed but
            // only the TV hub could open it; the phone showed a
            // wall of preset chips instead).
            SettingRow(
                "Accent colour",
                "Buttons, focus rings and progress — accent-filled controls keep a contrasting ring",
                AccentStore.current.name,
                isTv = isTv,
                trailingButton = "Change"
            ) { accentOpen = true }
        }
        if (settingsMatches("amoled black oled theme") && sectionVisible("appearance")) item {
            SettingSwitch(
                "AMOLED black",
                "True-black backgrounds in Dark theme (no effect in Light)",
                AppearanceStore.amoled,
                isTv = isTv
            ) { AppearanceStore.setAmoled(context, it) }
        }
        if (settingsMatches("card score rating show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Show score on cards",
                "Star rating on poster cards and library rows, where a score is known",
                AppearanceStore.cardScore,
                isTv = isTv
            ) { AppearanceStore.setCardScore(context, it) }
        }
        if (settingsMatches("theme light dark system appearance") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Theme",
                "Light, dark, or follow the device",
                options = listOf(
                    "dark" to "Dark", "light" to "Light",
                    "system" to "System"
                ),
                selected = AppearanceStore.themeMode
            ) { AppearanceStore.setThemeMode(context, it) }
        }
        if (settingsMatches("reduce animations motion") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Reduce animations",
                "Stops hero auto-advance and springs; calmer movement on phone and TV",
                AppearanceStore.reduceAnimations,
                isTv = isTv
            ) { AppearanceStore.setReduceAnimations(context, it) }
        }
        if (settingsMatches("card roundness corners radius") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Card roundness",
                "Corners of poster cards and library rows, phone and TV",
                options = listOf(
                    "8" to "Slight", "18" to "Standard", "28" to "Round"
                ),
                selected = AppearanceStore.cardRoundnessDp.toString()
            ) { AppearanceStore.setCardRoundnessDp(context, it.toInt()) }
        }
        if (settingsMatches("card title show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Show title on cards",
                "Show name under poster cards and in library rows",
                AppearanceStore.cardTitle,
                isTv = isTv
            ) { AppearanceStore.setCardTitle(context, it) }
        }
        if (settingsMatches("card episode count show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Show episode count on cards",
                "Episode numbers where known — source cards carry no episode count",
                AppearanceStore.cardEpisodes,
                isTv = isTv
            ) { AppearanceStore.setCardEpisodes(context, it) }
        }
        if (settingsMatches("hero genre chips show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Hero genre chips",
                "Genre pills on the home hero (off shows genres in the line under the title)",
                AppearanceStore.heroChips,
                isTv = isTv
            ) { AppearanceStore.setHeroChips(context, it) }
        }
        if (settingsMatches("home hero rows show hide") && sectionVisible("appearance")) item { SettingGroup("Home") }
        if (settingsMatches("home hero show hide banner") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Show home hero",
                "The big featured banner at the top of Home",
                AppearanceStore.heroEnabled,
                isTv = isTv
            ) { AppearanceStore.setHeroEnabled(context, it) }
        }
        if (settingsMatches("home continue watching row show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Continue Watching row",
                "Show this row on Home",
                AppearanceStore.homeRowContinue,
                isTv = isTv
            ) { AppearanceStore.setHomeRowContinue(context, it) }
        }
        if (settingsMatches("home trending row show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Trending row",
                "Show this row on Home",
                AppearanceStore.homeRowTrending,
                isTv = isTv
            ) { AppearanceStore.setHomeRowTrending(context, it) }
        }
        if (settingsMatches("home top airing row show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Top Airing row",
                "Show this row on Home",
                AppearanceStore.homeRowAiring,
                isTv = isTv
            ) { AppearanceStore.setHomeRowAiring(context, it) }
        }
        if (settingsMatches("home popular season row show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Popular This Season row",
                "Show this row on Home",
                AppearanceStore.homeRowSeason,
                isTv = isTv
            ) { AppearanceStore.setHomeRowSeason(context, it) }
        }
        if (settingsMatches("home upcoming row show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Upcoming row",
                "Show this row on Home",
                AppearanceStore.homeRowUpcoming,
                isTv = isTv
            ) { AppearanceStore.setHomeRowUpcoming(context, it) }
        }
        if (settingsMatches("home recommendations row show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Recommendations row",
                "Show this row on Home",
                AppearanceStore.homeRowRecommendations,
                isTv = isTv
            ) { AppearanceStore.setHomeRowRecommendations(context, it) }
        }
        if (settingsMatches("home genre rows show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Genre rows",
                "Action, Romance, Comedy and the other genre rows on Home",
                AppearanceStore.homeRowGenre,
                isTv = isTv
            ) { AppearanceStore.setHomeRowGenre(context, it) }
        }
        if (settingsMatches("card glow shadow accent") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Card glow",
                "Coloured glow on poster cards — every poster on phone, the focused one on TV",
                AppearanceStore.cardGlow,
                isTv = isTv
            ) { AppearanceStore.setCardGlow(context, it) }
        }
        if (settingsMatches("dynamic poster colour color accent hero") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Dynamic poster colour",
                "Hero Play and poster glow use the poster's colour where known; other cards keep your accent",
                AppearanceStore.dynamicPosterColor,
                isTv = isTv
            ) { AppearanceStore.setDynamicPosterColor(context, it) }
        }
        if (settingsMatches("glass intensity blur nav") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Glass intensity",
                "Navigation bar/rail only — blur on strong devices, tint on light ones",
                options = listOf(
                    "0" to "Soft", "1" to "Standard", "2" to "Strong"
                ),
                selected = AppearanceStore.glassIntensity.toString()
            ) { AppearanceStore.setGlassIntensity(context, it.toInt()) }
        }
        if (settingsMatches("library view grid list") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Library view",
                "Grid or list in your library — Default is list on phone, grid on TV",
                options = listOf(
                    "" to "Default", "grid" to "Grid", "list" to "List"
                ),
                selected = AppearanceStore.libraryView
            ) { AppearanceStore.setLibraryView(context, it) }
        }
        if (settingsMatches("library sort default order") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Library sort",
                "Order your library opens in, phone and TV",
                options = listOf(
                    "recent" to "Recently updated",
                    "az" to "A to Z", "score" to "Score"
                ),
                selected = AppearanceStore.librarySort
            ) { AppearanceStore.setLibrarySort(context, it) }
        }
        if (settingsMatches("help diagnostics self-test install sources") && sectionVisible("about")) item { SettingGroup("Help") }
        if (settingsMatches("diagnostics help") && sectionVisible("about")) item {
            SettingRow(
                "Diagnostics",
                "Newest 200 records, kept 30 days",
                "View",
                isTv = isTv,
                trailingButton = "View"
            ) { onOpenDiagnostics() }
        }
        if (settingsMatches("install self-test sources help") && sectionVisible("about")) item {
            SettingRow(
                "Install self-test",
                "Runs the four-leg check — search, episodes, video links, play link — on every switched-on source",
                phoneSelfTestStatus ?: "Run",
                isTv = isTv,
                trailingButton = "Run"
            ) {
                if (phoneSelfTestStatus != "Checking…") {
                    phoneSelfTestStatus = "Checking…"
                    settingsScope.launch {
                        // The real db from the start (audit D9):
                        // the verdict and its Diagnostics records
                        // are stored, like every other road.
                        val db = AppDatabase.get(context)
                        val sources = LoadedExtensions.enabled()
                        for (source in sources) {
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    SourceHealth.selfTest(
                                        source, db, manual = true
                                    )
                                }
                            }
                        }
                        val working = sources.count { source ->
                            SourceHealth.statusOf(source.id) is SourceStatus.Working
                        }
                        phoneSelfTestStatus = if (sources.isEmpty()) {
                            "No sources installed"
                        } else {
                            "Done — $working of ${sources.size} working"
                        }
                    }
                }
            }
        }
        if (settingsMatches("your data backup restore") && sectionVisible("about")) item { SettingGroup("Your data") }
        if (settingsMatches("back up backup data") && sectionVisible("about")) item {
            SettingRow(
                "Back up my data",
                "Library, progress, source picks and settings in one file, at ${com.xanyme.app.data.BackupStore.displayPath(context)}",
                "Back up",
                isTv = isTv,
                trailingButton = "Back up"
            ) {
                backupStatus = "Backing up…"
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
        if (settingsMatches("restore backup data") && sectionVisible("about")) item {
            SettingRow(
                "Restore from backup",
                "Restoring adds what's in the backup and overwrites the same shows here — it never deletes anything",
                "Restore",
                isTv = isTv,
                trailingButton = "Restore"
            ) {
                backupStatus = "Restoring…"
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
            if (settingsMatches("backup restore data") && sectionVisible("about")) item {
                Text(
                    backupStatus!!,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        if (settingsMatches("about update telegram version license mit credits data anilist") && sectionVisible("about")) item { SettingGroup("About") }
        if (settingsMatches("update check version about") && sectionVisible("about")) item {
            SettingRow(
                "Update",
                "Xanyme checks GitHub for a newer version, at most once a day",
                phoneUpdateStatus ?: "Check",
                isTv = isTv,
                trailingButton = "Check"
            ) {
                if (phoneUpdateStatus == "Checking…") {
                    return@SettingRow
                }
                phoneUpdateStatus = "Checking…"
                settingsScope.launch {
                    // checkDetailed (audit D5): a failed check
                    // reads as failed here too, and retries for
                    // real because failures earn no throttle stamp.
                    phoneUpdateStatus = when (
                        val result = withContext(Dispatchers.IO) {
                            runCatching { UpdateNotice.checkDetailed(context) }.getOrNull()
                        }
                    ) {
                        is UpdateNotice.CheckResult.Available -> "${result.version} available"
                        UpdateNotice.CheckResult.UpToDate -> "Up to date"
                        else -> "Couldn't check — try again"
                    }
                }
            }
        }
        if (settingsMatches("telegram group about") && sectionVisible("about")) item {
            SettingRow(
                "Telegram group",
                "News, help and suggestions with other Xanyme viewers — t.me/xreader_xanyme",
                "Open",
                isTv = isTv,
                trailingButton = "Open"
            ) { openTelegramGroup(context) }
        }
        if (settingsMatches("version about") && sectionVisible("about")) item {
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
        if (settingsMatches("license mit about") && sectionVisible("about")) item {
            SettingInfoRow(
                "License",
                "Xanyme is free and open source",
                "MIT",
                isTv = isTv
            )
        }
        if (settingsMatches("data anilist about credits") && sectionVisible("about")) item {
            Text(
                "Data from AniList",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
            )
        }
    }
    }
    if (dnsDialogOpen) {
        // Custom / NextDNS editor, both faces. Plain names
        // convert (dns.adguard.com, one.one.one.one,
        // dns.quad9.net — normalizeDnsInput); NextDNS asks
        // for the viewer's OWN config id, prefilled only
        // when a NextDNS endpoint is already stored — never
        // a made-up id. Unreachable DNS falls back to
        // system DNS instead of breaking (FallbackDns).
        val nextDns = dnsDialogMode ==
            eu.kanade.tachiyomi.network.DNS_MODE_NEXTDNS
        var draft by remember(dnsDialogMode) {
            mutableStateOf(
                if (nextDns) {
                    eu.kanade.tachiyomi.network
                        .nextDnsIdOf(dnsCustomUrl)
                } else {
                    dnsCustomUrl
                }
            )
        }
        val normalized = if (nextDns) {
            val id = draft.trim().lowercase()
            if (id.matches(Regex("[a-z0-9]{4,32}"))) {
                "https://dns.nextdns.io/$id"
            } else {
                eu.kanade.tachiyomi.network
                    .normalizeDnsInput(draft)
                    ?.takeIf {
                        eu.kanade.tachiyomi.network
                            .nextDnsIdOf(it).isNotEmpty()
                    }
            }
        } else {
            eu.kanade.tachiyomi.network.normalizeDnsInput(draft)
        }
        val valid = normalized != null
        AlertDialog(
            onDismissRequest = { dnsDialogOpen = false },
            title = {
                Text(if (nextDns) "NextDNS" else "Your own DNS")
            },
            text = {
                Column {
                    Text(
                        if (nextDns) {
                            "Type your NextDNS config id from your NextDNS setup page. " +
                                "If it can't be reached, the app falls back to system DNS — nothing breaks."
                        } else {
                            "Type a DNS name like dns.adguard.com, one.one.one.one or dns.quad9.net, " +
                                "or paste a DNS-over-HTTPS address. " +
                                "If it can't be reached, the app falls back to system DNS — nothing breaks. " +
                                "Pick a preset any time to leave it."
                        },
                        fontSize = 14.sp
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        label = {
                            Text(
                                if (nextDns) {
                                    "NextDNS config id"
                                } else {
                                    "DNS name or address"
                                }
                            )
                        },
                        modifier = Modifier
                            .tvInitialFocusIf(isTv)
                            .fillMaxWidth().padding(top = 14.dp)
                    )
                    if (draft.isNotBlank() && !valid) {
                        Text(
                            if (nextDns) {
                                "That doesn't look like a NextDNS id yet."
                            } else {
                                "That doesn't look like a DNS name or address yet."
                            },
                            color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    } else if (valid && normalized != draft.trim()) {
                        Text(
                            "Will use " +
                                normalized.substringBefore('?') +
                                if ('?' in normalized) {
                                    "?…"
                                } else {
                                    ""
                                },
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(shape = RoundedCornerShape(12.dp), 
                    enabled = valid,
                    onClick = {
                        val chosen = normalized ?: return@Button
                        val ok = runCatching {
                            val helper = eu.kanade.tachiyomi.network.NetworkHelper.get()
                            helper.setCustomDnsUrl(chosen)
                            helper.setDnsMode(dnsDialogMode)
                        }.isSuccess
                        if (ok) {
                            dnsCustomUrl = chosen
                            dnsMode = dnsDialogMode
                            dnsDialogOpen = false
                        } else {
                            settingsPlainToast(
                                context,
                                "That DNS couldn't be " +
                                    "saved — nothing " +
                                    "was changed."
                            )
                        }
                    }
                ) { Text("Use this DNS") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(shape = RoundedCornerShape(12.dp), 
                    onClick = { dnsDialogOpen = false }
                ) { Text("Cancel") }
            }
        )
    }
    if (accentOpen) {
        if (isTv) {
            // The frame's option picker (§3.8) carries the accent
            // choice on TV; the phone keeps the swatch dialog below.
            TvOptionPicker(
                title = "Accent colour",
                options = AccentStore.presets.map { preset -> preset.name to preset.name },
                current = AccentStore.current.name,
                onPick = { name ->
                    AccentStore.presets.firstOrNull { preset -> preset.name == name }
                        ?.let { preset -> AccentStore.select(context, preset) }
                    accentOpen = false
                },
                onDismiss = { accentOpen = false }
            )
        } else {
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
    }
    AnimatedVisibility(
        visible = edgesOpen,
        enter = fadeIn(tween(durationMillis = 300, easing = SettingsEmphasizedDecelerate)),
        exit = fadeOut(tween(durationMillis = 200, easing = SettingsEmphasizedAccelerate))
    ) {
        // The edges overlay: a bright frame at the
        // candidate margin over black. NOT the primary
        // colour: in Light theme the white/monochrome accent
        // darkens to near-black, so a primary frame and the
        // onSurfaceVariant hint vanished on the black overlay
        // (fresh review). Fixed light colours, both themes.
        // If any side of the frame is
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
                    .border(3.dp, Color(0xFFB388FF), RoundedCornerShape(6.dp))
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
                    "Margin: ${edgesCandidate}dp — if the frame is cut off, bring it in until it fits. Push it out or reset if you went too far.",
                    color = Color(0xFFCCCCCC),
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 6.dp, bottom = 16.dp)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            edgesCandidate = SafeMargins.steppedDp(
                                edgesCandidate, 8
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp, Color.White.copy(alpha = 0.7f)
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .height(52.dp)
                            .tvInitialFocusIf(isTv)
                            .tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text("Bring the frame in", color = Color.White, fontSize = 16.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            edgesCandidate = SafeMargins.steppedDp(
                                edgesCandidate, -8
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp, Color.White.copy(alpha = 0.7f)
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text("Push the frame out", color = Color.White, fontSize = 16.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            edgesCandidate = SafeMargins.resetDp()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp, Color.White.copy(alpha = 0.7f)
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp))
                    ) {
                        Text("Reset", color = Color.White, fontSize = 16.sp)
                    }
                    Button(
                        onClick = {
                            SafeMargins.save(context, edgesCandidate)
                            edgesOpen = false
                        },
                        colors = ButtonDefaults.buttonColors(
                            // Fixed bright fill on the black
                            // overlay (primary is near-black
                            // in Light with the white accent).
                            containerColor = Color(0xFFB388FF),
                            contentColor = Color(0xFF0B0B10)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), ringColor = Color(0xFF0B0B10))
                    ) {
                        Text("Use this margin", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    TextButton(shape = RoundedCornerShape(12.dp), 
                        onClick = { edgesOpen = false },
                        modifier = Modifier.tvFocus(isTv, RoundedCornerShape(12.dp))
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
    AnimatedVisibility(
        visible = malPanelOpen,
        enter = fadeIn(tween(durationMillis = 300, easing = SettingsEmphasizedDecelerate)),
        exit = fadeOut(tween(durationMillis = 200, easing = SettingsEmphasizedAccelerate))
    ) {
        // The MyAnimeList sign-in panel (Round 1): the same
        // full-screen overlay idiom as the AniList panel above.
        MalSignInPanel(
            isTv = isTv,
            onDismiss = { malPanelOpen = false },
            onSignedIn = {
                malPanelOpen = false
                malAuthTick++
            }
        )
    }
    }
}

/** One tap to the Xreader & Xanyme Telegram group (Round 1).
 *  A plain VIEW intent: Telegram if installed, the browser
 *  otherwise; no browser at all (some TV boxes) fails quietly
 *  instead of crashing Settings. */
private fun openTelegramGroup(context: Context) {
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
private fun settingsPlainToast(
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
private fun AccentPickerDialog(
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
private fun AccountCard(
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
private fun PrimaryTrackerSegmented(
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
private fun SettingGroup(title: String, isTv: Boolean = false) {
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
private fun SettingInfoRow(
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

private enum class TvSettingsPage(val title: String) {
    ACCOUNT("Backup & restore"),
    SOURCES("Sources"),
    PLAYBACK("Playback"),
    INTERFACE("Appearance"),
    ADVANCED("Advanced"),
    ABOUT("About")
}

/** One pending frame option-picker request (title, value→label
 *  options, the current value, and where the pick goes). */
private class TvPickerRequest(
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
private fun Modifier.tvHubLink(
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
private fun Modifier.tvSettingsExitStops(): Modifier =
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
private fun TvSettingsHub(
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
    var page by remember { mutableStateOf<TvSettingsPage?>(null) }
    var picker by remember { mutableStateOf<TvPickerRequest?>(null) }
    BackHandler(enabled = page != null) { page = null }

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
    fun openHubPage(target: TvSettingsPage, openingGate: FocusGate) {
        hubReturnGate = openingGate
        page = target
    }
    val hubListState = rememberLazyListState()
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
    LaunchedEffect(page) {
        if (page != null) {
            pageGate.claim()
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
            (returnGate ?: hubGate).claim(1_500L)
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
    val settingsBody: @Composable () -> Unit = {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .tvSettingsExitStops()
            .background(TvColors.Bg)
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
                            ?: AniListAuth.lastSyncSummary(context)
                            ?: "Not synced yet",
                        syncRunning = running != null,
                        firstActionModifier = hubStop(
                            hubGate,
                            Modifier.tvHubLink(
                                upCancel = true,
                                down = malGate,
                                // Left reaches Sign out when it
                                // exists; signed out, Left exits
                                // to the rail as before.
                                left = if (aniSignedIn) aniSignOutGate else null,
                                rightCancel = true
                            )
                        ),
                        signOutModifier = hubStop(
                            aniSignOutGate,
                            Modifier.tvHubLink(
                                upCancel = true,
                                down = if (malSignedIn) malSignOutGate else malGate,
                                right = hubGate
                            )
                        ),
                        onOpenSignIn = onOpenAniListPanel,
                        onSync = {
                            if (aniListSyncState !is SyncUiState.Running) {
                                hubScope.launch {
                                    AniListSync.syncNow(context, full = true)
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
                            ?: MalAuth.lastSyncSummary(context)
                            ?: "Not synced yet",
                        syncRunning = running != null,
                        firstActionModifier = hubStop(
                            malGate,
                            Modifier.tvHubLink(
                                up = hubGate,
                                down = primaryAniGate,
                                left = if (malSignedIn) malSignOutGate else null,
                                rightCancel = true
                            )
                        ),
                        signOutModifier = hubStop(
                            malSignOutGate,
                            Modifier.tvHubLink(
                                up = if (aniSignedIn) aniSignOutGate else hubGate,
                                down = primaryAniGate,
                                right = malGate
                            )
                        ),
                        onOpenSignIn = onOpenMalPanel,
                        onSync = {
                            if (malSyncState !is SyncUiState.Running) {
                                hubScope.launch {
                                    MalSync.syncNow(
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
                                down = backupGate,
                                right = primaryMalGate
                            )
                        ),
                        malModifier = hubStop(
                            primaryMalGate,
                            Modifier.tvHubLink(
                                up = malGate,
                                down = backupGate,
                                left = primaryAniGate,
                                rightCancel = true
                            )
                        )
                    )
                }
                item { TvGroupLabel("Settings") }
                item {
                    TvSettingsCard {
                        TvSettingRow(
                            icon = Icons.Filled.CloudUpload,
                            title = "Backup & restore",
                            subtitle = "Your library, progress and settings in one file",
                            modifier = hubStop(
                                backupGate,
                                Modifier.tvHubLink(
                                    up = primaryAniGate,
                                    down = sourcesGate,
                                    left = shellFocus?.railGateFor("settings"),
                                    rightCancel = true
                                )
                            )
                        ) { openHubPage(TvSettingsPage.ACCOUNT, backupGate) }
                        TvSettingDivider()
                        TvSettingRow(
                            icon = Icons.Filled.Extension,
                            title = "Sources",
                            subtitle = "Installed sources and how each one is doing",
                            modifier = hubStop(
                                sourcesGate,
                                Modifier.tvHubLink(
                                    up = backupGate,
                                    down = playbackGate,
                                    left = shellFocus?.railGateFor("settings"),
                                    rightCancel = true
                                )
                            )
                        ) { openHubPage(TvSettingsPage.SOURCES, sourcesGate) }
                        TvSettingDivider()
                        TvSettingRow(
                            icon = Icons.Filled.PlayArrow,
                            title = "Playback",
                            subtitle = "Autoplay, track languages, buffer and cache",
                            modifier = hubStop(
                                playbackGate,
                                Modifier.tvHubLink(
                                    up = sourcesGate,
                                    down = appearanceGate,
                                    left = shellFocus?.railGateFor("settings"),
                                    rightCancel = true
                                )
                            )
                        ) { openHubPage(TvSettingsPage.PLAYBACK, playbackGate) }
                        TvSettingDivider()
                        TvSettingRow(
                            icon = Icons.Filled.Palette,
                            title = "Appearance",
                            subtitle = "Accent colour, screen edges and poster size",
                            modifier = hubStop(
                                appearanceGate,
                                Modifier.tvHubLink(
                                    up = playbackGate,
                                    down = advancedGate,
                                    left = shellFocus?.railGateFor("settings"),
                                    rightCancel = true
                                )
                            )
                        ) { openHubPage(TvSettingsPage.INTERFACE, appearanceGate) }
                        TvSettingDivider()
                        TvSettingRow(
                            icon = Icons.Filled.Tune,
                            title = "Advanced",
                            subtitle = "DNS-over-HTTPS, diagnostics and the install self-test",
                            modifier = hubStop(
                                advancedGate,
                                Modifier.tvHubLink(
                                    up = appearanceGate,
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
                onBack = { page = null }
            ) {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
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
                                        modifier = Modifier.focusGate(pageGate).onFocusChanged { state ->
                                            if (state.isFocused) focusReporter?.invoke(pageGate)
                                        }
                                    ) { onBackup() }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.CloudDownload,
                                        title = "Restore from backup",
                                        subtitle = "Restoring adds what's in the backup and overwrites the same shows here — it never deletes anything",
                                        value = "Restore",
                                        showChevron = false
                                    ) { onRestore() }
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
                                            subtitle = "Add one from the Sources tab — installed sources and their health will be listed here",
                                            value = "Back",
                                            showChevron = false,
                                            modifier = Modifier.focusGate(pageGate).onFocusChanged { state ->
                                                if (state.isFocused) focusReporter?.invoke(pageGate)
                                            }
                                        ) { page = null }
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
                                                subtitle = words.second,
                                                value = words.first,
                                                showChevron = false,
                                                modifier = if (index == 0) {
                                                    Modifier.focusGate(pageGate).onFocusChanged { state ->
                                    if (state.isFocused) focusReporter?.invoke(pageGate)
                                }
                                                } else {
                                                    Modifier
                                                }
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
                            item { TvGroupLabel("Playback") }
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
                                        modifier = Modifier.focusGate(pageGate).onFocusChanged { state ->
                                    if (state.isFocused) focusReporter?.invoke(pageGate)
                                }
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
                                            subtitle = "${tvRememberedPlayerLabel} opens directly for External player. Select to forget it — the next external play asks you to pick again.",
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
                                            hubScope.launch {
                                                pageGate.claim(2_000L)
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
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.SkipNext,
                                        title = "Auto-skip openings",
                                        subtitle = "Skip openings automatically when their times are known — off keeps the manual Skip button",
                                        checked = autoSkipOp
                                    ) { onAutoSkipOpChange(it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.SkipNext,
                                        title = "Auto-skip endings",
                                        subtitle = "Skip endings automatically when their times are known — off keeps the manual Skip button",
                                        checked = autoSkipEd
                                    ) { onAutoSkipEdChange(it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Delete,
                                        title = "Delete watched downloads",
                                        subtitle = "Remove a downloaded episode after you finish watching it",
                                        checked = deleteWatchedDownloads
                                    ) { onDeleteWatchedDownloadsChange(it) }
                                    TvSettingDivider()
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
                                        subtitle = "Video kept on this device for smoother replay — select to clear it",
                                        value = tvFormatBytes(cacheBytes),
                                        showChevron = false
                                    ) {
                                        hubScope.launch {
                                            val ok =
                                                withContext(
                                                    Dispatchers.IO
                                                ) {
                                                    runCatching {
                                                        PlaybackCache
                                                            .clear(
                                                                context
                                                            )
                                                    }.isSuccess
                                                }
                                            cacheBytes =
                                                PlaybackCache
                                                    .sizeBytes(
                                                        context
                                                    )
                                            settingsPlainToast(
                                                context,
                                                if (ok) {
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
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Speed,
                                        title = "Default playback speed",
                                        subtitle = "Speed new shows start at — a speed picked in the player is remembered for that show only",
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
                                        subtitle = "Server type new episodes try first — you can still switch server inside the player",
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
                                }
                            }
                            item { TvGroupLabel("Tracks") }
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
                                        subtitle = "The dub language new episodes try first, when the source offers it",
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
                                        subtitle = "The subtitle language new episodes try first, when the source offers it",
                                        value = subLang.ifBlank { "English first" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Subtitle language",
                                                options = languageOptions.map { lang ->
                                                    lang to lang.ifBlank { "English first" }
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
                                        Text(
                                            "Subtitle preview — colour & background",
                                            color = AppearanceStore
                                                .subtitleColor(),
                                            fontSize = su(18f),
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    Color.Black.copy(
                                                        alpha = AppearanceStore
                                                            .subtitleBgAlpha() / 255f
                                                    )
                                                )
                                                .padding(
                                                    horizontal = du(10f),
                                                    vertical = du(4f)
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
                                        title = "Subtitle background",
                                        subtitle = "Player subtitles only — burned-in hard subs cannot change",
                                        value = listOf("None", "Soft", "Strong").getOrElse(AppearanceStore.subtitleBg) { "Soft" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Subtitle background",
                                                options = listOf("0" to "None", "1" to "Soft", "2" to "Strong"),
                                                current = AppearanceStore.subtitleBg.toString(),
                                                onPick = { AppearanceStore.setSubtitleBg(context, it.toInt()) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Subtitles,
                                        title = "Subtitle outline",
                                        subtitle = "Player subtitles only — burned-in hard subs cannot change",
                                        value = listOf("Outline", "None", "Shadow").getOrElse(AppearanceStore.subtitleEdge) { "Outline" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Subtitle outline",
                                                options = listOf("0" to "Outline", "1" to "None", "2" to "Shadow"),
                                                current = AppearanceStore.subtitleEdge.toString(),
                                                onPick = { AppearanceStore.setSubtitleEdge(context, it.toInt()) }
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
                            item { TvGroupLabel("Appearance") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.Palette,
                                        title = "Accent colour",
                                        subtitle = "Buttons, focus rings and progress — accent-filled controls keep a contrasting ring",
                                        value = AccentStore.current.name,
                                        modifier = Modifier.focusGate(pageGate).onFocusChanged { state ->
                                    if (state.isFocused) focusReporter?.invoke(pageGate)
                                }
                                    ) { onOpenAccent() }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "Poster size",
                                        subtitle = "Poster cards on Home and in your library, phone and TV",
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
                                        title = "App size",
                                        subtitle = "How big everything in Xanyme is. The device text size does not change Xanyme — pick Large or Extra large here if you want it bigger.",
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
                                        subtitle = "Show a test frame and set the margin your TV actually displays — it applies across the app",
                                        value = "${SafeMargins.storedDp(context)}dp"
                                    ) { onOpenEdges() }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Palette,
                                        title = "AMOLED black",
                                        subtitle = "True-black backgrounds in Dark theme (no effect in Light)",
                                        value = if (AppearanceStore.amoled) "On" else "Off"
                                    ) {
                                        AppearanceStore.setAmoled(
                                            context, !AppearanceStore.amoled
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "Show score on cards",
                                        subtitle = "Star rating on poster cards and library rows, where a score is known",
                                        value = if (AppearanceStore.cardScore) "On" else "Off"
                                    ) {
                                        AppearanceStore.setCardScore(
                                            context, !AppearanceStore.cardScore
                                        )
                                    }
                                    TvSettingDivider()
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
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Tune,
                                        title = "Reduce animations",
                                        subtitle = "Stops hero auto-advance and springs; calmer movement on phone and TV",
                                        checked = AppearanceStore.reduceAnimations
                                    ) { AppearanceStore.setReduceAnimations(context, it) }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Image,
                                        title = "Card roundness",
                                        subtitle = "Corners of poster cards and library rows, phone and TV",
                                        value = when (AppearanceStore.cardRoundnessDp) { 8 -> "Slight"; 28 -> "Round"; else -> "Standard" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Card roundness",
                                                options = listOf("8" to "Slight", "18" to "Standard", "28" to "Round"),
                                                current = AppearanceStore.cardRoundnessDp.toString(),
                                                onPick = { AppearanceStore.setCardRoundnessDp(context, it.toInt()) }
                                            )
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
                                        subtitle = "Episode numbers where known — source cards carry no episode count",
                                        checked = AppearanceStore.cardEpisodes
                                    ) { AppearanceStore.setCardEpisodes(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Hero genre chips",
                                        subtitle = "Genre pills on the home hero (off shows genres in the line under the title)",
                                        checked = AppearanceStore.heroChips
                                    ) { AppearanceStore.setHeroChips(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Show home hero",
                                        subtitle = "The big featured banner at the top of Home",
                                        checked = AppearanceStore.heroEnabled
                                    ) { AppearanceStore.setHeroEnabled(context, it) }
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
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Image,
                                        title = "Genre rows",
                                        subtitle = "Action, Romance, Comedy and the other genre rows on Home",
                                        checked = AppearanceStore.homeRowGenre
                                    ) { AppearanceStore.setHomeRowGenre(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Tune,
                                        title = "Card glow",
                                        subtitle = "Coloured glow on poster cards — every poster on phone, the focused one on TV",
                                        checked = AppearanceStore.cardGlow
                                    ) { AppearanceStore.setCardGlow(context, it) }
                                    TvSettingDivider()
                                    TvSettingSwitchRow(
                                        icon = Icons.Filled.Palette,
                                        title = "Dynamic poster colour",
                                        subtitle = "Hero Play and poster glow use the poster's colour where known; other cards keep your accent",
                                        checked = AppearanceStore.dynamicPosterColor
                                    ) { AppearanceStore.setDynamicPosterColor(context, it) }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Tune,
                                        title = "Glass intensity",
                                        subtitle = "Navigation bar/rail only — blur on strong devices, tint on light ones",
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
                                        icon = Icons.Filled.Image,
                                        title = "Library view",
                                        subtitle = "Grid or list in your library — Default is list on phone, grid on TV",
                                        value = when (AppearanceStore.libraryView) { "grid" -> "Grid"; "list" -> "List"; else -> "Default" }
                                    ) {
                                        openPicker(
                                            TvPickerRequest(
                                                title = "Library view",
                                                options = listOf("" to "Default", "grid" to "Grid", "list" to "List"),
                                                current = AppearanceStore.libraryView,
                                                onPick = { AppearanceStore.setLibraryView(context, it) }
                                            )
                                        )
                                    }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.Tune,
                                        title = "Library sort",
                                        subtitle = "Order your library opens in, phone and TV",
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
                        }
                        TvSettingsPage.ADVANCED -> {
                            item { TvGroupLabel("Network") }
                            item {
                                TvSettingsCard {
                                    TvSettingRow(
                                        icon = Icons.Filled.Dns,
                                        title = "DNS-over-HTTPS",
                                        subtitle = "Encrypted DNS for the app and its sources — bypasses ISP DNS blocking of source sites",
                                        value = tvDnsLabel(dnsMode),
                                        modifier = Modifier.focusGate(pageGate).onFocusChanged { state ->
                                    if (state.isFocused) focusReporter?.invoke(pageGate)
                                }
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
                                        title = "Diagnostics",
                                        subtitle = "Newest 200 records, kept 30 days",
                                        value = "View",
                                        showChevron = false
                                    ) { onOpenDiagnostics() }
                                    TvSettingDivider()
                                    TvSettingRow(
                                        icon = Icons.Filled.FactCheck,
                                        title = "Install self-test",
                                        subtitle = "Runs the four-leg check — search, episodes, video links, play link — on every switched-on source",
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
                                        subtitle = "Xanyme checks GitHub for a newer version, at most once a day",
                                        value = when {
                                            updateChecking ->
                                                "Checking…"
                                            updateFailed -> "Couldn't check — try again"
                                            else -> updateAvailable?.let { version -> "$version available" }
                                                ?: "Up to date"
                                        },
                                        showChevron = false,
                                        modifier = Modifier.focusGate(pageGate).onFocusChanged { state ->
                                    if (state.isFocused) focusReporter?.invoke(pageGate)
                                }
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
                                                    UpdateNotice.checkDetailed(context)
                                                }.getOrNull()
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
private fun tvDnsLabel(dnsMode: String): String = when (dnsMode) {
    eu.kanade.tachiyomi.network.DNS_MODE_GOOGLE -> "Google"
    eu.kanade.tachiyomi.network.DNS_MODE_ADGUARD -> "AdGuard"
    eu.kanade.tachiyomi.network.DNS_MODE_QUAD9 -> "Quad9"
    eu.kanade.tachiyomi.network.DNS_MODE_NEXTDNS -> "NextDNS"
    eu.kanade.tachiyomi.network.DNS_MODE_CUSTOM -> "Custom"
    eu.kanade.tachiyomi.network.DNS_MODE_OFF -> "Default (system)"
    else -> "Cloudflare"
}

/** The buffer preset's plain label. */
private fun tvBufferLabel(presetName: String): String = when (presetName) {
    PlaybackSettings.BufferPreset.LIGHT.name -> "Light"
    PlaybackSettings.BufferPreset.GENEROUS.name -> "Generous"
    else -> "Standard"
}

/** Health words for one source: (short value, plain subtitle). */
private fun tvHealthWords(status: SourceStatus): Pair<String, String> = when (status) {
    is SourceStatus.Working -> "Working" to status.proof
    is SourceStatus.Failed -> "Down" to status.reason
    SourceStatus.Testing -> "Checking" to "Its check is running"
    SourceStatus.Unknown -> "Not checked" to "No check has run yet — select to run one"
}

/** A byte count in plain units for the cache row. */
private fun tvFormatBytes(bytes: Long): String = when {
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
private fun TvAccountCard(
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
    onSignOutConfirmed: () -> Unit
) {
    var signOutConfirmOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .padding(start = du(28f), end = du(20f))
            .fillMaxWidth()
            .clip(RoundedCornerShape(du(16f)))
            .background(TvColors.Card)
            .padding(horizontal = du(15f), vertical = du(12f))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(du(42f))
                    .clip(CircleShape)
                    .background(TvColors.Surface2),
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
                        !signedIn -> signedOutText
                        expired -> "Sign-in expired — sign in again to keep syncing"
                        else -> lastSyncLine ?: "Signed in — not synced yet"
                    },
                    color = TvColors.Secondary,
                    fontSize = su(12.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
                !signedIn -> {
                    TvAccountActionPill(
                        label = "Sign in",
                        primary = true,
                        modifier = firstActionModifier,
                        onClick = onOpenSignIn
                    )
                }
                expired -> {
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
private fun TvAccountActionPill(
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
private fun TvPrimaryTrackerSegmented(
    primaryTracker: String,
    onPrimaryTrackerChange: (String) -> Unit,
    aniModifier: Modifier = Modifier,
    malModifier: Modifier = Modifier
) {
    Column(
        modifier = Modifier
            .padding(start = du(28f), end = du(20f))
            .fillMaxWidth()
            .clip(RoundedCornerShape(du(16f)))
            .background(TvColors.Card)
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

/** The §3.8 group label: uppercase, accent, at the card's edge. */
@Composable
private fun TvGroupLabel(text: String) {
    Text(
        text.uppercase(),
        color = AccentStore.current.color,
        fontSize = su(12f),
        fontWeight = FontWeight.Bold,
        letterSpacing = su(0.6f),
        modifier = Modifier.padding(
            start = du(28f), top = du(20f), bottom = du(8f)
        )
    )
}

/** The §3.8 card: L28/R20 margins, radius 16, the frame's card
 *  fill, 4u of vertical padding for the rows inside. */
@Composable
private fun TvSettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .padding(start = du(28f), end = du(20f))
            .fillMaxWidth()
            .clip(RoundedCornerShape(du(16f)))
            .background(TvColors.Card)
            .padding(vertical = du(4f)),
        content = content
    )
}

/** The hairline between card rows, inset to the text edge (63u =
 *  15 row padding + 34 icon tile + 14 gap). */
@Composable
private fun TvSettingDivider() {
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
private fun TvSettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    showChevron: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accent = AccentStore.current.color
    Row(
        modifier = modifier
            .fillMaxWidth()
            .tvFrameRowFocus(accent)
            .clickable { onClick() }
            .padding(horizontal = du(15f), vertical = du(12f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(du(34f))
                .clip(RoundedCornerShape(du(10f)))
                .background(TvColors.Surface2),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = TvColors.Text,
                modifier = Modifier.size(du(19f))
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
            Text(
                value,
                color = TvColors.Secondary,
                fontSize = su(12.8f),
                maxLines = 1,
                modifier = Modifier.padding(start = du(12f))
            )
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
private fun TvInfoRow(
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
                .size(du(34f))
                .clip(RoundedCornerShape(du(10f)))
                .background(TvColors.Surface2),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = TvColors.Text,
                modifier = Modifier.size(du(19f))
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
            Text(
                value,
                color = TvColors.Secondary,
                fontSize = su(12.8f),
                maxLines = 1,
                modifier = Modifier.padding(start = du(12f))
            )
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
private fun TvSettingSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onChange: (Boolean) -> Unit
) {
    val accent = AccentStore.current.color
    Row(
        modifier = modifier
            .fillMaxWidth()
            .tvFrameRowFocus(accent)
            .clickable { onChange(!checked) }
            .padding(horizontal = du(15f), vertical = du(12f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(du(34f))
                .clip(RoundedCornerShape(du(10f)))
                .background(TvColors.Surface2),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = TvColors.Text,
                modifier = Modifier.size(du(19f))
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
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = accent,
                checkedTrackColor = accent.copy(alpha = 0.35f),
                checkedBorderColor = accent.copy(alpha = 0.55f),
                uncheckedThumbColor = TvColors.Tertiary,
                uncheckedTrackColor = TvColors.Surface2,
                uncheckedBorderColor = TvColors.Tertiary
            ),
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
private fun TvSettingsPageScaffold(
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
private fun TvOptionPicker(
    title: String,
    options: List<Pair<String, String>>,
    current: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = AccentStore.current.color
    val currentGate = remember { FocusGate() }
    LaunchedEffect(Unit) {
        currentGate.claim()
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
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
            options.forEach { option ->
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
