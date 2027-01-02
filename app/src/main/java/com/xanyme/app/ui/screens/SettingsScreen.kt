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
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.rememberUpdatedState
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
// Settings screen (phone) and search
// Owns: phone Settings sections, search synonyms/matching
// Must never break: every row works or speaks plainly, defaults switch back exact, no long clutter text
// Split out of the original big file in the 1.22.55 code-cleaning
// update. Behaviour-preserving move only — same package, same
// names, no logic change. See CODEMAP.md at the repo root.
// ============================================================

// Material 3 motion tokens (PLAYER-M3-SPEC-150, the 1.5.0 player
// language the owner named as this screen's reference): Emphasized
// Decelerate entering, Emphasized Accelerate exiting, Medium-2
// 300 ms in / 200 ms out. The overlays on this screen ride them.
internal val SettingsEmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
internal val SettingsEmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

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
    "saver" to listOf("data"),
    "notifications" to listOf("notification"),
    "alerts" to listOf("notification"),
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
    "card glow ring coloured border outline",
    "dynamic poster colour color accent hero",
    "glass intensity blur nav",
    "library view grid list",
    "library sort default order",
    "default playback speed",
    "subtitle colour color style hard boxed shadow preview",
    "player background black ambient poster sides",
    "help diagnostics self-test",
    "external player vlc mx other player",
    "cache clear storage diagnostics records",
    "hard soft dub subtitle type default",
    "sources manage extensions repositories",
    "diagnostics help problem history report a problem",
    "install self-test sources help",
    "your data backup restore",
    "back up backup data",
    "restore backup data",
    "backup restore data",
    "about update telegram version",
    "update check version about",
    "telegram group about",
    "version about",
    "data anilist about credits",
    // Patch F rows.
    "look preset clean premium glass amoled pure custom appearance",
    "material you wallpaper colour color android",
    "card style title poster compact rows",
    "details background blurred poster colour plain blur",
    "animations on reduced off motion",
    "hero style big portrait posters none",
    "recommendations hide watched completed",
    "hide adult titles nsfw",
    "episode style cards compact list",
    "navigation bar style floating glass solid",
    "double tap seek seconds",
    "swipe brightness volume seek gestures",
    "skip intro outro mode button auto once off",
    "skip buttons seconds",
    "mark watched percent finished",
    "default screen fit fill stretch zoom",
    "time display elapsed remaining",
    "player buttons episodes settings show hide",
    "subtitle size small medium large",
    "subtitle distance low normal raised position",
    "subtitle timing remember series delay",
    // Patch C groups.
    "playing skipping watching streaming tracks speed gestures",
    "cards discovery details library screen theme home rows",
    "subtitle size place player screen",
    // 1.23.33 additions.
    "data saver quality cap save data",
    "notifications notification alerts android"
)

@OptIn(
    ExperimentalLayoutApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)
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
    val languageOptions = listOf(
        "", "English", "Hindi", "Telugu", "Tamil",
        "Malayalam", "Kannada", "Bengali", "Marathi",
        "Punjabi", "Urdu", "Gujarati", "Odia",
        "Assamese", "Japanese", "Korean", "Chinese",
        "Spanish", "Portuguese", "French", "German",
        "Italian", "Russian", "Arabic", "Indonesian",
        "Thai", "Vietnamese", "Filipino", "Turkish",
        "Polish", "Dutch", "Persian", "Malay",
        "Sinhala", "Nepali"
    )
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
    BackHandler(enabled = edgesOpen && com.xanyme.app.ui.theme.LocalTabStageInteractive.current) { edgesOpen = false }
    // Accent picker (1.6.0): the row's value is AccentStore's
    // current preset NAME, read from its snapshot state — picking
    // a swatch in the dialog recolours the whole app live (the
    // theme is built from the same state in MainActivity).
    var accentOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = accentOpen && com.xanyme.app.ui.theme.LocalTabStageInteractive.current) { accentOpen = false }
    // AniList door (1.10.0, Package B): the sign-in panel is a
    // full-screen overlay in this screen's existing overlay
    // idiom (like the screen-edges overlay below). aniListAuthTick
    // is bumped whenever the stored session changes (sign-in
    // completes, sign-out confirms) so the door re-reads
    // AniListAuth and re-renders in its new state.
    var aniListPanelOpen by remember { mutableStateOf(false) }
    var aniListAuthTick by remember { mutableStateOf(0) }
    BackHandler(enabled = aniListPanelOpen && com.xanyme.app.ui.theme.LocalTabStageInteractive.current) { aniListPanelOpen = false }
    // MyAnimeList door (Round 1): the optional second tracker,
    // same overlay + auth-tick idiom as the AniList door above.
    // AniList stays the default primary tracker; the choice is
    // the viewer's, stored by MalAuth in the default prefs.
    var malPanelOpen by remember { mutableStateOf(false) }
    var malAuthTick by remember { mutableStateOf(0) }
    BackHandler(enabled = malPanelOpen && com.xanyme.app.ui.theme.LocalTabStageInteractive.current) { malPanelOpen = false }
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
    // Patch F player rows' state — same keys the player
    // reads when an episode opens.
    var skipMode by remember {
        mutableStateOf(PlayerPrefs.skipMode(playerPrefs))
    }
    var skipSeconds by remember {
        mutableStateOf(PlayerPrefs.skipAmountSec(playerPrefs))
    }
    var markWatchedPercent by remember {
        mutableStateOf(PlayerPrefs.markWatchedPercent(playerPrefs))
    }
    var defaultFit by remember {
        mutableStateOf(playerPrefs.getInt(PlayerPrefs.KEY_RESIZE, 0))
    }
    var timeDisplay by remember {
        mutableStateOf(PlayerPrefs.timeDisplay(playerPrefs))
    }
    var doubleTapSec by remember {
        mutableStateOf(PlayerPrefs.doubleTapSec(playerPrefs))
    }
    var swipeBrightness by remember {
        mutableStateOf(
            playerPrefs.getBoolean(
                PlayerPrefs.KEY_SWIPE_BRIGHTNESS,
                PlayerPrefs.SWIPE_BRIGHTNESS_DEFAULT
            )
        )
    }
    var swipeVolume by remember {
        mutableStateOf(
            playerPrefs.getBoolean(
                PlayerPrefs.KEY_SWIPE_VOLUME,
                PlayerPrefs.SWIPE_VOLUME_DEFAULT
            )
        )
    }
    var seekSwipe by remember {
        mutableStateOf(
            playerPrefs.getBoolean(
                PlayerPrefs.KEY_SEEK_SWIPE,
                PlayerPrefs.SEEK_SWIPE_DEFAULT
            )
        )
    }
    var subSize by remember {
        mutableStateOf(playerPrefs.getInt(PlayerPrefs.KEY_SUB_SIZE, 1))
    }
    var subPos by remember {
        mutableStateOf(
            playerPrefs.getInt(PlayerPrefs.KEY_SUB_POSITION, 1)
        )
    }
    var subDelayRemember by remember {
        mutableStateOf(
            playerPrefs.getBoolean(
                PlayerPrefs.KEY_SUB_DELAY_REMEMBER_SERIES, false
            )
        )
    }
    // Backup & restore (1.3.0): one versioned file in the app's
    // external folder; the status line under the doors says what
    // happened, in plain words.
    val settingsScope = rememberCoroutineScope()
    var backupStatus by remember { mutableStateOf<String?>(null) }
    // Restore preview (Aperture small borrowing): first tap
    // shows counts/names, second tap confirms. Focus never
    // leaves the Restore row — no dialog focus trap on TV.
    var restorePreviewPending by remember { mutableStateOf(false) }
    fun requestRestore() {
        if (!restorePreviewPending) {
            backupStatus = "Checking the backup…"
            settingsScope.launch {
                val preview = try {
                    withContext(Dispatchers.IO) {
                        com.xanyme.app.data.BackupStore.preview(
                            context,
                            com.xanyme.app.data.AppDatabase.get(context)
                        )
                    }
                } catch (e: Exception) {
                    null
                }
                if (preview == null) {
                    backupStatus = "No readable backup found at " +
                        "${com.xanyme.app.data.BackupStore.displayPath(context)} — " +
                        "back up first, or put the file there. Nothing was changed."
                } else {
                    restorePreviewPending = true
                    val names = preview.sampleTitles.joinToString(", ")
                    val reinstall = if (preview.reinstallNames.isEmpty()) {
                        ""
                    } else {
                        " Sources to reinstall after: " +
                            preview.reinstallNames.joinToString(", ") + "."
                    }
                    backupStatus = "Backup has ${preview.libraryCount} library shows" +
                        (if (names.isNotBlank()) " ($names)" else "") +
                        " and ${preview.progressCount} saved positions." +
                        reinstall +
                        " Tap Restore again to add it here — nothing is deleted."
                }
            }
            return
        }
        restorePreviewPending = false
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
    var phoneCacheStatus by remember {
        mutableStateOf(CacheCare.statusLine(context))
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
    var preferredQuality by remember {
        mutableStateOf(PlaybackSettings.preferredQuality(context))
    }
    // Data saver (1.23.33): caps the preferred quality
    // above at 480p through Additions12333 — the same
    // store the player reads — and restores it on off.
    var dataSaverOn by remember {
        mutableStateOf(Additions12333.isDataSaverOn(context))
    }
    // Notifications (1.23.33): Android's real per-app
    // switch, refreshed on resume below (the viewer may
    // have just changed it in Android's settings page).
    var notificationsOn by remember {
        mutableStateOf(
            Additions12333.notificationsEnabled(context)
        )
    }
    var notificationStatus by remember {
        mutableStateOf<String?>(null)
    }
    var priorityOrder by remember {
        mutableStateOf(
            com.xanyme.app.data.StreamEngine.storedPriority(context)
        )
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
                    notificationsOn = Additions12333
                        .notificationsEnabled(context)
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
            onRestore = { requestRestore() }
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
    val settingsSearchEmpty = settingsQuery.isNotBlank() &&
        SETTINGS_SEARCH_KEYS.none { settingsMatches(it) }
    // Patch B Settings place: section/query already
    // saveable; the scroll place now survives the tab
    // saveState/restoreState round-trip too.
    val settingsListState = androidx.compose.runtime
        .saveable.rememberSaveable(
            saver = androidx.compose.foundation.lazy
                .LazyListState.Saver
        ) {
            androidx.compose.foundation.lazy.LazyListState()
        }
    // Patch C place memory: every section remembers its
    // own scroll, leaving Settings records the exact
    // section/query/scroll, and returning inside 20
    // minutes lands back there — after that, the doors.
    var pendingScroll by remember {
        mutableStateOf<Pair<Int, Int>?>(null)
    }
    fun openPhoneSection(section: String?) {
        SettingsPlaceMemory.phoneSectionScroll[
            phoneSection ?: ""
        ] = settingsListState.firstVisibleItemIndex to
            settingsListState.firstVisibleItemScrollOffset
        phoneSection = section
        pendingScroll = SettingsPlaceMemory
            .phoneSectionScroll[section ?: ""] ?: (0 to 0)
    }
    LaunchedEffect(phoneSection) {
        pendingScroll?.let { place ->
            settingsListState.scrollToItem(place.first, place.second)
            pendingScroll = null
        }
    }
    LaunchedEffect(Unit) {
        val now = System.currentTimeMillis()
        if (SettingsPlaceMemory.isExpired(now)) {
            SettingsPlaceMemory.clear()
            phoneSection = null
            settingsQuery = ""
            settingsListState.scrollToItem(0)
        } else if (phoneSection == null &&
            settingsQuery.isBlank() &&
            (SettingsPlaceMemory.phoneSection != null ||
                SettingsPlaceMemory.phoneQuery.isNotBlank())
        ) {
            // The saveable entry was discarded but the
            // place is still fresh: restore it whole.
            settingsQuery = SettingsPlaceMemory.phoneQuery
            pendingScroll =
                SettingsPlaceMemory.phoneScrollIndex to
                    SettingsPlaceMemory.phoneScrollOffset
            phoneSection = SettingsPlaceMemory.phoneSection
        }
    }
    val currentSection by rememberUpdatedState(phoneSection)
    val currentQuery by rememberUpdatedState(settingsQuery)
    DisposableEffect(Unit) {
        onDispose {
            SettingsPlaceMemory.phoneSection = currentSection
            SettingsPlaceMemory.phoneQuery = currentQuery
            SettingsPlaceMemory.phoneScrollIndex =
                settingsListState.firstVisibleItemIndex
            SettingsPlaceMemory.phoneScrollOffset =
                settingsListState.firstVisibleItemScrollOffset
            SettingsPlaceMemory.phoneSectionScroll[
                currentSection ?: ""
            ] = settingsListState.firstVisibleItemIndex to
                settingsListState.firstVisibleItemScrollOffset
            SettingsPlaceMemory.noteLeft(
                System.currentTimeMillis()
            )
        }
    }
    BackHandler(enabled = (phoneSection != null || settingsQuery.isNotBlank()) && com.xanyme.app.ui.theme.LocalTabStageInteractive.current) {
        // Back peels one layer: search first, then the section.
        if (settingsQuery.isNotBlank()) {
            settingsQuery = ""
        } else {
            openPhoneSection(null)
        }
    }
    LazyColumn(
        state = settingsListState,
        modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth()
            // Patch D Settings subpages: incoming section
            // fades+rises in place (one list, scroll place
            // and focus untouched); search typing does not
            // replay it. Reduced 80 ms fade, Off static.
            .motionIncoming(
                if (settingsQuery.isBlank()) {
                    phoneSection ?: "doors"
                } else {
                    "search"
                },
                isTv = false,
                animateFirst = false,
                // Whole list rises as ONE block on a
                // section swap; the header inside adds
                // no second offset (double-rise fix).
                wholeBlock = true
            )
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
            // Search remembers its place with the
            // section + scroll (place memory below):
            // leaving and returning inside the window
            // lands back on this query; the clear
            // button is the explicit way out.
            androidx.compose.material3.OutlinedTextField(
                value = settingsQuery,
                onValueChange = { settingsQuery = it },
                placeholder = { Text("Search settings") },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null
                    )
                },
                trailingIcon = if (settingsQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { settingsQuery = "" }
                        ) {
                            Icon(
                                Icons.Filled.Clear,
                                contentDescription =
                                    "Clear search"
                            )
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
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
            // Patch C: Appearance second, right after
            // Account — it was sixth of seven and the owner
            // had to hunt for it. Settings home otherwise
            // unchanged.
            val doors = listOf(
                Triple("account", "Account", "AniList, MyAnimeList and sync"),
                Triple("appearance", "Appearance", "Theme, accent, cards and Home rows"),
                Triple("playback", "Playback", "Autoplay, skip, buffer and audio"),
                Triple("video", "Video", "Subtitles and subtitle language"),
                Triple("sources", "Sources", "Connection and DNS"),
                Triple("downloads", "Downloads", "Downloaded episodes on this device"),
                Triple("about", "About", "Backup, help, version and updates")
            )
            items(doors.size) { i ->
                val door = doors[i]
                SettingRow(door.second, door.third, "›", isTv = false) {
                    openPhoneSection(door.first)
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
            ) { openPhoneSection(null) }
        }
        // Live preview (1.22.70 owner: sticky preview was
        // ugly and stuck over the rows): a small preview
        // at the top that scrolls away normally.
        // Appearance section only.
        if (settingsQuery.isBlank() &&
            phoneSection == "appearance"
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = ad.dp(4f))
                ) {
                    AppearancePreviewMock(isTv = false)
                }
            }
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
        if (settingsMatches("accounts sync local progress offline sign out") && sectionVisible("account")) item {
            // KuroX use-now (1.22.74): say plainly what
            // already holds — sign-out clears only the
            // account token; library/history/progress in
            // the local database are never deleted, and
            // progress keeps saving on this device.
            Text(
                "Your library, history and progress stay " +
                    "on this device — signing out or " +
                    "losing connection never deletes " +
                    "them, and progress keeps saving " +
                    "here on this device.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.5.sp,
                modifier = Modifier.padding(vertical = 6.dp)
            )
        }
        if (settingsMatches("player external autoplay remembered playback") && sectionVisible("playback")) item { SettingGroup("Playing") }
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
                "${rememberedPlayerLabel} opens directly — tap to forget",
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
        if (settingsMatches("auto-skip openings endings intro outro skip buttons") && sectionVisible("playback")) item { SettingGroup("Skipping") }
        if (settingsMatches("auto-skip openings intro skip") && sectionVisible("playback")) item {
            SettingSwitch(
                "Auto-skip openings",
                "Skip openings automatically when times are known",
                autoSkipOp,
                isTv = isTv
            ) {
                autoSkipOp = it
                playerPrefs.edit().putBoolean("auto_skip_op_enabled", it).apply()
                // Patch F3: turning a segment on while the
                // mode is Button selects Auto once in the
                // same tap, so the switch is never dead.
                if (it && skipMode == PlayerPrefs.SKIP_MODE_BUTTON) {
                    skipMode = PlayerPrefs.SKIP_MODE_AUTO_ONCE
                    playerPrefs.edit().putString(
                        PlayerPrefs.KEY_SKIP_MODE,
                        PlayerPrefs.SKIP_MODE_AUTO_ONCE
                    ).apply()
                }
            }
        }
        if (settingsMatches("auto-skip endings outro skip") && sectionVisible("playback")) item {
            SettingSwitch(
                "Auto-skip endings",
                "Skip endings automatically when times are known",
                autoSkipEd,
                isTv = isTv
            ) {
                autoSkipEd = it
                playerPrefs.edit().putBoolean("auto_skip_ed_enabled", it).apply()
                if (it && skipMode == PlayerPrefs.SKIP_MODE_BUTTON) {
                    skipMode = PlayerPrefs.SKIP_MODE_AUTO_ONCE
                    playerPrefs.edit().putString(
                        PlayerPrefs.KEY_SKIP_MODE,
                        PlayerPrefs.SKIP_MODE_AUTO_ONCE
                    ).apply()
                }
            }
        }
        if (settingsMatches("skip intro outro mode button auto once off") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Skip Intro/Outro",
                "Off shows no button. The two switches above choose openings/endings.",
                options = PlayerPrefs.SKIP_MODE_CHOICES
                    .mapIndexed { i, mode ->
                        mode to PlayerPrefs.SKIP_MODE_LABELS[i]
                    },
                selected = skipMode
            ) {
                skipMode = it
                playerPrefs.edit()
                    .putString(PlayerPrefs.KEY_SKIP_MODE, it).apply()
            }
        }
        if (settingsMatches("skip buttons seconds") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Skip buttons",
                "Centre skip buttons in the player (more choices inside the player)",
                options = (listOf(5, 10, 15) + skipSeconds)
                    .distinct().sorted()
                    .map { it.toString() to "$it seconds" },
                selected = skipSeconds.toString()
            ) {
                skipSeconds = it.toInt()
                playerPrefs.edit().putInt(
                    PlayerPrefs.KEY_SKIP_AMOUNT_SEC, skipSeconds
                ).apply()
            }
        }
        if (settingsMatches("mark watched percent screen fit time display elapsed remaining") && sectionVisible("playback")) item { SettingGroup("Watching") }
        if (settingsMatches("mark watched percent finished") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Mark watched at",
                "An episode counts as watched after this much of it",
                options = PlayerPrefs.MARK_WATCHED_CHOICES
                    .map { it.toString() to "$it%" },
                selected = markWatchedPercent.toString()
            ) {
                markWatchedPercent = it.toInt()
                playerPrefs.edit().putInt(
                    PlayerPrefs.KEY_MARK_WATCHED_PERCENT,
                    markWatchedPercent
                ).apply()
            }
        }
        if (settingsMatches("default screen fit fill stretch zoom") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Default screen fit",
                "New episodes start with this fit",
                options = listOf(
                    "0" to "Fit", "1" to "Fill (zoom)",
                    "2" to "Stretch"
                ),
                selected = defaultFit.toString()
            ) {
                defaultFit = it.toInt()
                playerPrefs.edit()
                    .putInt(PlayerPrefs.KEY_RESIZE, defaultFit)
                    .apply()
            }
        }
        if (settingsMatches("time display elapsed remaining") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Time display",
                "Player clock: elapsed with total, or time left",
                options = listOf(
                    PlayerPrefs.TIME_ELAPSED_TOTAL to
                        "Elapsed + total",
                    PlayerPrefs.TIME_REMAINING to "Remaining"
                ),
                selected = timeDisplay
            ) {
                timeDisplay = it
                playerPrefs.edit()
                    .putString(PlayerPrefs.KEY_TIME_DISPLAY, it)
                    .apply()
            }
        }
        if (settingsMatches("player buttons episodes settings show hide") && sectionVisible("playback")) item {
            SettingGroup("Player buttons")
        }
        if (settingsMatches("player buttons episodes show hide") && sectionVisible("playback")) item {
            SettingSwitch(
                "Episodes button",
                "Show Episodes in the player",
                AppearanceStore.showEpisodesButton,
                isTv = isTv
            ) { AppearanceStore.setShowEpisodesButton(context, it) }
        }
        if (settingsMatches("player buttons settings show hide") && sectionVisible("playback")) item {
            SettingSwitch(
                "Settings button",
                "Show the Settings gear in the player",
                AppearanceStore.showSettingsButton,
                isTv = isTv
            ) { AppearanceStore.setShowSettingsButton(context, it) }
        }
        if (settingsMatches("downloads delete watched") && sectionVisible("downloads")) item { SettingGroup("Downloads") }
        if (settingsMatches("delete watched downloads") && sectionVisible("downloads")) item {
            SettingSwitch(
                "Delete watched downloads",
                "Remove downloads after you finish watching",
                deleteWatchedDownloads,
                isTv = isTv
            ) {
                deleteWatchedDownloads = it
                playerPrefs.edit().putBoolean("delete_watched_downloads", it).apply()
            }
        }
        if (settingsMatches("buffer playback cache clear storage") && sectionVisible("playback")) item { SettingGroup("Streaming") }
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
                phoneCacheStatus + ". Clear is extra.",
                tvFormatBytes(phoneCacheBytes),
                isTv = isTv,
                trailingButton = "Clear"
            ) {
                settingsScope.launch {
                    val playing = CacheCare.playbackActive()
                    val ok = !playing &&
                        withContext(Dispatchers.IO) {
                        runCatching {
                            PlaybackCache.clear(context)
                            // Manual Clear also sweeps the
                            // unmanaged cache now (forced
                            // past the daily throttle; still
                            // stands down during playback).
                            CacheCare.clean(context, force = true)
                        }.isSuccess
                    }
                    phoneCacheBytes =
                        PlaybackCache.sizeBytes(context)
                    phoneCacheStatus =
                        CacheCare.statusLine(context)
                    settingsPlainToast(
                        context,
                        if (playing) {
                            "Cache not cleared while " +
                                "playing — it cleans " +
                                "itself automatically."
                        } else if (ok) {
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
        if (settingsMatches("audio language preferred server hard soft dub default playback speed") && sectionVisible("playback")) item { SettingGroup("Tracks & speed") }
        if (settingsMatches("audio language") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Audio language",
                "Dub language new episodes try first",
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
                "Server type new episodes try first",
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
        if (settingsMatches("preferred quality 1080 resolution") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Preferred quality",
                "Quality new episodes try first inside each server",
                options = PlaybackSettings.QUALITY_CHOICES.map {
                    it.toString() to "${it}p"
                },
                selected = preferredQuality.toString()
            ) {
                preferredQuality = it.toInt()
                PlaybackSettings.setPreferredQuality(
                    context, preferredQuality
                )
            }
        }
        if (settingsMatches("data saver quality cap save data") && sectionVisible("playback")) item {
            SettingSwitch(
                "Start at 480p (data saver)",
                "New episodes start at 480p or lower on any connection — your quality pick returns when this is off",
                dataSaverOn,
                isTv = isTv
            ) {
                dataSaverOn = it
                preferredQuality =
                    Additions12333.setDataSaver(context, it)
            }
        }
        // Step 2 priority order: 1st/2nd/3rd server type,
        // reorder by picking (touch + D-pad friendly).
        priorityOrder.forEachIndexed { slot, _ ->
            if (settingsMatches("server priority order hard soft dub") && sectionVisible("playback")) item {
                SettingChoiceRow(
                    "Server priority ${slot + 1}",
                    "Choice ${slot + 1} for new episodes",
                    options = listOf(
                        "hard" to "Hard sub",
                        "soft" to "Soft sub",
                        "dub" to "Dub"
                    ),
                    selected = priorityOrder[slot]
                ) { picked ->
                    val next = priorityOrder.toMutableList()
                    val other = next.indexOf(picked)
                    if (other >= 0 && other != slot) {
                        next[other] = next[slot]
                    }
                    next[slot] = picked
                    priorityOrder = next
                    preferredSubType = next.first()
                    com.xanyme.app.data.StreamEngine
                        .storePriority(context, next)
                }
            }
        }
        if (settingsMatches("default playback speed") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Default playback speed",
                "Speed new shows start at",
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
        if (settingsMatches("subtitles language default") && sectionVisible("video")) item { SettingGroup("Subtitles") }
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
                "Subtitle language new episodes try first",
                options = languageOptions.map {
                    it to it.ifBlank { "Source default" }
                },
                selected = subLang
            ) {
                subLang = it
                playerPrefs.edit().putString(PlayerPrefs.KEY_SUB_LANG, it).apply()
            }
        }
        if (settingsMatches("subtitle colour color style hard boxed shadow preview") && sectionVisible("video")) item {
            Column {
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black)
                        .padding(vertical = 16.dp, horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Patch D: the preview renders the exact
                    // preset + colour the real cue wears.
                    SubtitlePreviewText(
                        text = "Subtitle preview",
                        preset = AppearanceStore.subtitlePreset,
                        color = AppearanceStore.subtitleColor(),
                        // Preview follows the size row.
                        fontSize = when (subSize) {
                            0 -> 16.sp
                            2 -> 24.sp
                            else -> 20.sp
                        }
                    )
                }
            }
        }
        if (settingsMatches("subtitle style hard boxed shadow outline background") && sectionVisible("video")) item {
            SettingChoiceRow(
                "Subtitle style",
                "Hard is bold, outlined, no box",
                options = AppearanceStore.SUBTITLE_PRESET_LABELS
                    .mapIndexed { i, label -> i.toString() to label },
                selected = AppearanceStore.subtitlePreset.toString()
            ) { AppearanceStore.setSubtitlePreset(context, it.toInt()) }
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
        if (settingsMatches("player background black ambient poster controls auto hide") && sectionVisible("video")) item { SettingGroup("Player screen") }
        if (settingsMatches("player background black ambient poster sides") && sectionVisible("video")) item {
            SettingChoiceRow(
                "Player background",
                "Sides of the video and the loading screen",
                options = AppearanceStore.PLAYER_BG_LABELS
                    .mapIndexed { i, label -> i.toString() to label },
                selected = AppearanceStore.playerBackground.toString()
            ) { AppearanceStore.setPlayerBackground(context, it.toInt()) }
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
        if (settingsMatches("subtitle size distance timing remember delay") && sectionVisible("video")) item { SettingGroup("Subtitle size & place") }
        if (settingsMatches("subtitle size small medium large") && sectionVisible("video")) item {
            SettingChoiceRow(
                "Subtitle size",
                "Player subtitles only",
                options = listOf(
                    "0" to "Small", "1" to "Medium",
                    "2" to "Large"
                ),
                selected = subSize.toString()
            ) {
                subSize = it.toInt()
                playerPrefs.edit()
                    .putInt(PlayerPrefs.KEY_SUB_SIZE, subSize)
                    .apply()
            }
        }
        if (settingsMatches("subtitle distance low normal raised position") && sectionVisible("video")) item {
            SettingChoiceRow(
                "Subtitle distance",
                "How high subtitles sit from the bottom",
                options = listOf(
                    "0" to "Low", "1" to "Normal",
                    "2" to "Raised"
                ),
                selected = subPos.toString()
            ) {
                subPos = it.toInt()
                playerPrefs.edit()
                    .putInt(PlayerPrefs.KEY_SUB_POSITION, subPos)
                    .apply()
            }
        }
        if (settingsMatches("subtitle timing remember series delay") && sectionVisible("video")) item {
            SettingSwitch(
                "Remember subtitle timing",
                "Keep each series' subtitle timing, earlier or later",
                subDelayRemember,
                isTv = isTv
            ) {
                subDelayRemember = it
                playerPrefs.edit().putBoolean(
                    PlayerPrefs.KEY_SUB_DELAY_REMEMBER_SERIES, it
                ).apply()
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
                    "Encrypted DNS for the app and its sources"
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
        // Patch C grouped Appearance: small groups (max
        // 8 rows), Theme / Accent / Look preset /
        // Animations / AMOLED first under the pinned
        // live preview above. Same rows, same stores —
        // only order and grouping changed. Gestures
        // live in Playback now (below, after Screen).
        if (settingsMatches("theme accent colour color look preset animations amoled oled black material you wallpaper") && sectionVisible("appearance")) item { SettingGroup("Theme") }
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
        if (settingsMatches("accent colour color theme") && sectionVisible("appearance")) item {
            // One row + the swatch dialog (the dialog existed but
            // only the TV hub could open it; the phone showed a
            // wall of preset chips instead).
            SettingRow(
                "Accent colour",
                "Buttons, focus rings and progress",
                AccentStore.current.name,
                isTv = isTv,
                trailingButton = "Change"
            ) { accentOpen = true }
        }
        if (settingsMatches("look preset clean premium glass amoled pure custom appearance preview") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Look",
                "Glass, glow, corners and cards in one pick",
                options = listOf(
                    AppearanceStore.LOOK_CLEAN.toString() to "Clean",
                    AppearanceStore.LOOK_PREMIUM_GLASS.toString() to
                        "Premium Glass",
                    AppearanceStore.LOOK_AMOLED_PURE.toString() to
                        "AMOLED Pure",
                    AppearanceStore.LOOK_HIGH_CONTRAST_TV.toString() to
                        "High Contrast",
                    AppearanceStore.LOOK_COZY_ROUNDED.toString() to
                        "Cozy Rounded"
                ),
                // Custom (3) matches no chip on purpose:
                // it is a reading, not a pick.
                selected = AppearanceStore.lookPreset.toString(),
                selectedLabel = AppearanceStore.LOOK_LABELS[
                    AppearanceStore.lookPreset
                ]
            ) {
                AppearanceStore.applyLookPreset(context, it.toInt())
            }
        }
        if (settingsMatches("animations on reduced off motion reduce") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Animations",
                "Auto lowers itself on weaker devices",
                options = AppearanceStore.ANIMATION_OPTIONS,
                selected = AppearanceStore.animationMode.toString()
            ) { AppearanceStore.setAnimationMode(context, it.toInt()) }
        }
        if (settingsMatches("reset appearance defaults customization") && sectionVisible("appearance")) item {
            SettingRow(
                "Reset appearance",
                "Back to the perfect defaults. Accent colour stays",
                "",
                isTv = isTv,
                trailingButton = "Reset"
            ) { AppearanceStore.resetAppearance(context) }
        }
        if (settingsMatches("amoled black oled theme") && sectionVisible("appearance")) item {
            SettingSwitch(
                "AMOLED pure black",
                "True-black backgrounds in Dark theme",
                AppearanceStore.amoled,
                isTv = isTv
            ) { AppearanceStore.setAmoled(context, it) }
        }
        if (AccentStore.materialYouAvailable &&
            settingsMatches("material you wallpaper colour color android") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Material You colour",
                "Accent follows your wallpaper (Android 12+)",
                AppearanceStore.materialYou,
                isTv = isTv
            ) { AppearanceStore.setMaterialYou(context, it) }
        }
        if (settingsMatches("poster size card style corner radius score title episode count glow ring") && sectionVisible("appearance")) item { SettingGroup("Cards") }
        if (settingsMatches("poster size screen") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Poster size",
                "Poster cards on Home and in your library",
                options = PosterSizeSetting.values.map {
                    it to PosterSizeSetting.label(it)
                },
                selected = phonePosterSize
            ) {
                phonePosterSize = it
                PosterSizeSetting.select(context, it)
            }
        }
        if (settingsMatches("card style title poster compact rows") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Card style",
                "Title below, on the poster, or compact rows",
                options = AppearanceStore.CARD_STYLE_LABELS
                    .mapIndexed { i, label -> i.toString() to label },
                selected = AppearanceStore.cardStyle.toString()
            ) { AppearanceStore.setCardStyle(context, it.toInt()) }
        }
        if (settingsMatches("card roundness corners radius") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Corner radius",
                "Corners of cards, rows and main buttons",
                options = listOf(
                    "8" to "Sharp", "18" to "Soft", "28" to "Round"
                ),
                selected = AppearanceStore.cardRoundnessDp.toString()
            ) { AppearanceStore.setCardRoundnessDp(context, it.toInt()) }
        }
        if (settingsMatches("card score rating show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Show score on cards",
                "Star rating on poster cards and library rows",
                AppearanceStore.cardScore,
                isTv = isTv
            ) { AppearanceStore.setCardScore(context, it) }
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
                "Episode numbers on cards, where known",
                AppearanceStore.cardEpisodes,
                isTv = isTv
            ) { AppearanceStore.setCardEpisodes(context, it) }
        }
        if (settingsMatches("card glow shadow accent") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Card glow",
                "Coloured glow on poster cards",
                AppearanceStore.cardGlow,
                isTv = isTv
            ) { AppearanceStore.setCardGlow(context, it) }
        }
        if (settingsMatches("card glow ring coloured border outline") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Card glow ring",
                "Coloured ring around poster cards",
                AppearanceStore.cardGlowRing,
                isTv = isTv
            ) { AppearanceStore.setCardGlowRing(context, it) }
        }
        if (settingsMatches("home hero genre chips continue watching trending top airing popular season upcoming recommendations rows") && sectionVisible("appearance")) item { SettingGroup("Home") }
        if (settingsMatches("hero style big portrait posters none home banner show hide") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Home hero",
                "Featured shows at the top of Home",
                options = AppearanceStore.HERO_LABELS
                    .mapIndexed { i, label -> i.toString() to label },
                selected = AppearanceStore.heroStyle.toString()
            ) { AppearanceStore.setHeroStyle(context, it.toInt()) }
        }
        if (settingsMatches("hero genre chips show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Hero genre chips",
                "Genre pills on the home hero",
                AppearanceStore.heroChips,
                isTv = isTv
            ) { AppearanceStore.setHeroChips(context, it) }
        }
        if (settingsMatches("hero auto advance rotate automatic change") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Hero auto-advance",
                "Featured show changes by itself on Home",
                AppearanceStore.heroAutoAdvance,
                isTv = isTv
            ) { AppearanceStore.setHeroAutoAdvance(context, it) }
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
        if (settingsMatches("grid density columns poster size compact normal large auto") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Grid density",
                "More or fewer posters per row on Browse",
                options = AppearanceStore.GRID_DENSITY_OPTIONS,
                selected = AppearanceStore.gridDensity.toString(),
                selectedLabel = AppearanceStore.gridDensityLabel(AppearanceStore.gridDensity)
            ) { AppearanceStore.setGridDensity(context, it.toInt()) }
        }
        if (settingsMatches("seekbar op ed intro ending markers ticks chapters player") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Seekbar OP/ED markers",
                "Show intro (amber) and ending (blue) ticks on the video bar",
                AppearanceStore.seekbarMarkers,
                isTv = isTv
            ) { AppearanceStore.setSeekbarMarkers(context, it) }
        }
        if (settingsMatches("home row order reorder move up down") && sectionVisible("appearance")) {
            val rowOrder = AppearanceStore.effectiveHomeRowOrder
            items(rowOrder.size, key = { "order-${rowOrder[it]}" }) { idx ->
                val key = rowOrder[idx]
                SettingRow(
                    label = "${idx + 1}. ${AppearanceStore.homeRowLabel(key)}",
                    description = if (idx == 0) "Top of Home" else "Tap to move up",
                    value = "",
                    isTv = isTv,
                    trailingButton = if (idx == 0) null else "Move up"
                ) {
                    if (idx > 0) AppearanceStore.moveHomeRowUp(context, key)
                }
            }
            if (AppearanceStore.homeRowOrder.isNotEmpty()) {
                item(key = "order-reset") {
                    SettingRow(
                        label = "Reset Home row order",
                        description = "Restore the default row order",
                        value = "",
                        isTv = isTv,
                        trailingButton = "Reset"
                    ) { AppearanceStore.resetHomeRowOrder(context) }
                }
            }
        }
        if (settingsMatches("genre rows hide watched recommendations hide adult dynamic poster colour") && sectionVisible("appearance")) item { SettingGroup("Discovery") }
        if (settingsMatches("home genre rows show hide") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Genre rows",
                "Action, Romance, Comedy and more on Home",
                AppearanceStore.homeRowGenre,
                isTv = isTv
            ) { AppearanceStore.setHomeRowGenre(context, it) }
        }
        if (settingsMatches("recommendations hide watched completed") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Hide watched in recommendations",
                "Watched shows leave Recommended",
                AppearanceStore.hideWatchedRecommendations,
                isTv = isTv
            ) {
                AppearanceStore.setHideWatchedRecommendations(
                    context, it
                )
            }
        }
        if (settingsMatches("hide adult titles nsfw") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Hide adult titles",
                "AniList/MyAnimeList lists and search only",
                AppearanceStore.hideAdult,
                isTv = isTv
            ) { AppearanceStore.setHideAdult(context, it) }
        }
        if (settingsMatches("dynamic poster colour color accent hero") && sectionVisible("appearance")) item {
            SettingSwitch(
                "Dynamic poster colour",
                "Hero and glow use the poster's colour",
                AppearanceStore.dynamicPosterColor,
                isTv = isTv
            ) { AppearanceStore.setDynamicPosterColor(context, it) }
        }
        if (settingsMatches("details background blur episode style library view sort") && sectionVisible("appearance")) item { SettingGroup("Details & library") }
        if (settingsMatches("details background blurred poster colour plain") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Details background",
                "Behind a show's page — poster size never changes",
                options = AppearanceStore.DETAILS_BG_LABELS
                    .mapIndexed { i, label -> i.toString() to label },
                selected = AppearanceStore.detailsBackground.toString()
            ) {
                AppearanceStore.setDetailsBackground(
                    context, it.toInt()
                )
            }
        }
        if (settingsMatches("details blur soft strong off background") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Details blur",
                "For the blurred poster background",
                options = AppearanceStore.DETAILS_BLUR_LABELS
                    .mapIndexed { i, label -> i.toString() to label },
                selected = AppearanceStore.detailsBlur.toString()
            ) { AppearanceStore.setDetailsBlur(context, it.toInt()) }
        }
        if (settingsMatches("episode style cards compact list") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Episode style",
                "Cards with thumbnails, or a compact list",
                options = AppearanceStore.EPISODE_LABELS
                    .mapIndexed { i, label -> i.toString() to label },
                selected = AppearanceStore.episodeStyle.toString()
            ) { AppearanceStore.setEpisodeStyle(context, it.toInt()) }
        }
        if (settingsMatches("library view grid list") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Library view",
                "Grid or list in your library",
                options = listOf(
                    "" to "Default (Grid)", "grid" to "Grid",
                    "list" to "List"
                ),
                selected = AppearanceStore.libraryView
            ) { AppearanceStore.setLibraryView(context, it) }
        }
        if (settingsMatches("library sort default order") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Library sort",
                "Order your library opens in",
                options = listOf(
                    "recent" to "Recently updated",
                    "az" to "A to Z", "score" to "Score"
                ),
                selected = AppearanceStore.librarySort
            ) { AppearanceStore.setLibrarySort(context, it) }
        }
        if (settingsMatches("app size text glass intensity navigation bar") && sectionVisible("appearance")) item { SettingGroup("Screen") }
        // No phone "Screen edges" row: SafeMargins.margin() is a
        // fixed 20dp on phone, so the calibration changed
        // nothing here — a dead control. It stays on the TV
        // Interface page, where overscan is real.
        // App size (owner, 2026-12-18): system extra-large
        // text must not make the app bigger — Xanyme stays
        // Normal whatever the system text size says, and
        // this row is the only size lever (root density
        // override in MainActivity, both faces).
        if (settingsMatches("app size text bigger smaller large") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "App size",
                "How big everything in Xanyme is",
                options = AppearanceStore.APP_SIZE_OPTIONS.map {
                    it.toString() to AppearanceStore.appSizeLabel(it)
                },
                selected = AppearanceStore.appSizePercent.toString()
            ) {
                AppearanceStore.setAppSizePercent(context, it.toInt())
            }
        }
        if (settingsMatches("glass intensity blur nav") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Glass intensity",
                "Navigation bar blur strength · Soft reduces GPU lag on older devices",
                options = listOf(
                    "0" to "Soft", "1" to "Standard", "2" to "Strong"
                ),
                selected = AppearanceStore.glassIntensity.toString()
            ) { AppearanceStore.setGlassIntensity(context, it.toInt()) }
        }
        if (settingsMatches("navigation bar style floating glass solid") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Navigation bar",
                "Floating glass, or a solid bottom bar",
                options = AppearanceStore.NAV_LABELS
                    .mapIndexed { i, label -> i.toString() to label },
                selected = AppearanceStore.navStyle.toString()
            ) { AppearanceStore.setNavStyle(context, it.toInt()) }
        }
        if (settingsMatches("navigation labels always selected door names") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Navigation labels",
                "Door names in the bottom bar",
                options = AppearanceStore.NAV_LABEL_MODE_LABELS
                    .mapIndexed { i, label -> i.toString() to label },
                selected = AppearanceStore.navLabelMode.toString()
            ) { AppearanceStore.setNavLabelMode(context, it.toInt()) }
        }
        if (settingsMatches("player controls size small normal zoomed big") && sectionVisible("appearance")) item {
            SettingChoiceRow(
                "Player controls size",
                "How big the player buttons are",
                options = AppearanceStore.CONTROLS_SIZE_LABELS
                    .mapIndexed { i, label -> i.toString() to label },
                selected = AppearanceStore
                    .effectiveControlsSize(isTv).toString()
            ) {
                AppearanceStore.setPlayerControlsSize(
                    context, it.toInt()
                )
            }
        }
        if (settingsMatches("double tap seek swipe brightness volume gestures") && sectionVisible("playback")) item { SettingGroup("Gestures") }
        if (settingsMatches("double tap seek seconds") && sectionVisible("playback")) item {
            SettingChoiceRow(
                "Double-tap seek",
                "Double-tap the sides of the video to seek",
                options = PlayerPrefs.DOUBLE_TAP_CHOICES.map {
                    it.toString() to
                        if (it == 0) "Off" else "$it seconds"
                },
                selected = doubleTapSec.toString()
            ) {
                doubleTapSec = it.toInt()
                playerPrefs.edit().putInt(
                    PlayerPrefs.KEY_DOUBLE_TAP_SEC, doubleTapSec
                ).apply()
            }
        }
        if (settingsMatches("swipe brightness volume seek gestures") && sectionVisible("playback")) item {
            SettingSwitch(
                "Swipe for brightness",
                "Swipe up/down on the left of the video",
                swipeBrightness,
                isTv = isTv
            ) {
                swipeBrightness = it
                playerPrefs.edit().putBoolean(
                    PlayerPrefs.KEY_SWIPE_BRIGHTNESS, it
                ).apply()
            }
        }
        if (settingsMatches("swipe volume brightness gestures") && sectionVisible("playback")) item {
            SettingSwitch(
                "Swipe for volume",
                "Swipe up/down on the right of the video",
                swipeVolume,
                isTv = isTv
            ) {
                swipeVolume = it
                playerPrefs.edit().putBoolean(
                    PlayerPrefs.KEY_SWIPE_VOLUME, it
                ).apply()
            }
        }
        if (settingsMatches("swipe seek sideways gestures") && sectionVisible("playback")) item {
            SettingSwitch(
                "Swipe sideways to seek",
                "Drag left/right on the video to seek",
                seekSwipe,
                isTv = isTv
            ) {
                seekSwipe = it
                playerPrefs.edit().putBoolean(
                    PlayerPrefs.KEY_SEEK_SWIPE, it
                ).apply()
            }
        }
        if (settingsMatches("help diagnostics self-test install sources") && sectionVisible("about")) item { SettingGroup("Help") }
        if (settingsMatches("diagnostics help problem history report a problem") && sectionVisible("about")) item {
            SettingRow(
                "Report a problem",
                "Recent source and playback problems",
                "View",
                isTv = isTv,
                trailingButton = "View"
            ) { onOpenDiagnostics() }
        }
        if (settingsMatches("install self-test sources help") && sectionVisible("about")) item {
            SettingRow(
                "Check sources",
                "Checks every switched-on source",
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
                "Adds the backup here — never deletes anything",
                "Restore",
                isTv = isTv,
                trailingButton = "Restore"
            ) {
                requestRestore()
            }
        }
        if (settingsMatches("notifications notification alerts android") && sectionVisible("about")) item {
            SettingRow(
                "Android notifications",
                "Opens Android's notification settings — episode alerts are not in this build yet",
                if (notificationsOn) "On" else "Off",
                isTv = isTv,
                trailingButton = "Open"
            ) {
                notificationStatus =
                    if (Additions12333
                            .openNotificationSettings(context)
                    ) {
                        null
                    } else {
                        "Android didn't open notification " +
                            "settings on this device"
                    }
            }
        }
        if (notificationStatus != null) {
            if (settingsMatches("notifications notification alerts android") && sectionVisible("about")) item {
                Text(
                    notificationStatus!!,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp)
                )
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
                "Checks GitHub for a newer version",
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
                            runCatching {
                                UpdateNotice.checkDetailed(
                                    context, manual = true
                                )
                            }.getOrNull()
                        }
                    ) {
                        is UpdateNotice.CheckResult.Available -> {
                            result.release?.let { release ->
                                com.xanyme.app.ui.components
                                    .UpdatePrompt.show(release)
                            }
                            "${result.version} available"
                        }
                        UpdateNotice.CheckResult.UpToDate -> "Up to date"
                        else -> "Couldn't check — try again"
                    }
                }
            }
        }
        if (settingsMatches("telegram group about") && sectionVisible("about")) item {
            SettingRow(
                "Telegram group",
                "News, help and suggestions — t.me/xreader_xanyme",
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
                com.xanyme.app.ui.theme.MotionDialogWindow()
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
        enter = com.xanyme.app.ui.theme.XMotion.overlayEnter(),
        exit = com.xanyme.app.ui.theme.XMotion.overlayExit()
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
                    .border(
                        3.dp,
                        com.xanyme.app.ui.theme.AccentStore.current.color.takeIf {
                            it != Color.Black
                        } ?: Color.White,
                        RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusSmall)
                    )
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
                            containerColor = com.xanyme.app.ui.theme.AccentStore.current.color.takeIf {
                                it != Color.Black
                            } ?: Color.White,
                            contentColor = Color(0xFF0B0B10)
                        ),
                        shape = RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium),
                        modifier = Modifier
                            .height(52.dp)
                            .tvFocus(
                                isTv,
                                RoundedCornerShape(com.xanyme.app.ui.theme.DesignTokens.RadiusMedium),
                                ringColor = Color(0xFF0B0B10)
                            )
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
        enter = com.xanyme.app.ui.theme.XMotion.overlayEnter(),
        exit = com.xanyme.app.ui.theme.XMotion.overlayExit()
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
        enter = com.xanyme.app.ui.theme.XMotion.overlayEnter(),
        exit = com.xanyme.app.ui.theme.XMotion.overlayExit()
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
