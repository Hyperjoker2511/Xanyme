package com.xanyme.app

import android.app.UiModeManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Source
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import kotlinx.coroutines.launch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.xanyme.app.data.AppDatabase
import kotlinx.coroutines.flow.firstOrNull
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.spring
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.navigation.NavBackStackEntry
import com.xanyme.app.ui.screens.BrowseScreen
import com.xanyme.app.ui.screens.DetailsScreen
import com.xanyme.app.ui.screens.DownloadsScreen
import com.xanyme.app.ui.screens.HomeScreen
import com.xanyme.app.ui.screens.LibraryScreen
import com.xanyme.app.ui.screens.PlayerScreen
import com.xanyme.app.ui.screens.ScheduleScreen
import com.xanyme.app.ui.screens.SearchScreen
import com.xanyme.app.ui.screens.SettingsScreen
import com.xanyme.app.ui.screens.SourcesScreen
import com.xanyme.app.ui.theme.XanymeTheme
import com.xanyme.app.ui.components.DrillTransitionGate
import com.xanyme.app.ui.components.TabStage
import com.xanyme.app.ui.theme.MotionPolicy
import com.xanyme.app.ui.components.NavGlassTier
import com.xanyme.app.ui.components.PhoneAdaptiveScope
import com.xanyme.app.ui.components.rememberPhoneAdaptive
import com.xanyme.app.ui.components.navGlass
import com.xanyme.app.ui.components.navGlassTier
import com.xanyme.app.ui.tv.LocalTvSafeFrame
import com.xanyme.app.ui.tv.du
import dev.chrisbanes.haze.hazeSource

private fun Modifier.androidxClickable(onClick: () -> Unit): Modifier =
    this.then(clickable(
        interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(),
        indication = null,
        onClick = onClick
    ))

private fun Modifier.androidxScale(scale: Float): Modifier =
    this.then(scale(scale))

private fun Modifier.androidxAlpha(value: Float): Modifier =
    this.alpha(value)

fun Context.isTv(): Boolean {
    val uiMode = (getSystemService(Context.UI_MODE_SERVICE) as UiModeManager).currentModeType
    return uiMode == Configuration.UI_MODE_TYPE_TELEVISION
}

data class NavItem(val route: String, val label: String, val icon: ImageVector)

// Six-door phone nav (1.18.2, owner 2026-12-15, pulled
// forward from Round 2): Home · Library · History ·
// Downloads · Sources · Settings. No Browse tab, no
// separate Search tab — browse rows + a search entry live
// on Home. Settings is in the bar. No Anime/Source
// Catalogue switch anywhere (the TV pill was removed in
// 1.22.11; TV Sources is a rail door to the catalogue).
// "Sources" is the USE-side Installed Sources page; the
// management screen keeps its "sources" route.
val BOTTOM_NAV = listOf(
    NavItem("home", "Home", Icons.Filled.Home),
    NavItem("library", "Library", Icons.Filled.LibraryBooks),
    NavItem("history", "History", Icons.Filled.History),
    NavItem("downloads", "Downloads", Icons.Filled.Download),
    NavItem("installed", "Sources", Icons.Filled.Source),
    NavItem("settings", "Settings", Icons.Filled.Settings)
)
val TOP_NAV = BOTTOM_NAV

/** The six doors that live in the two-slot TabStage
 *  (1.22.72), out of NavHost. Everything else — Details,
 *  Search, Browse, Schedule, Manage/Repositories, source
 *  pages, players — is a drill pushed over the stage. */
val TAB_ROUTES: List<String> = BOTTOM_NAV.map { it.route }

/** TV curtain direction follows RAIL order (Sources is
 *  the third door), not phone order — Sources->Library
 *  is one door down and must travel down (TV audit). */
val TV_TAB_ORDER: List<String> = listOf(
    "home", "installed", "library",
    "history", "downloads", "settings"
)

/**
 * The route bases the phone top bar covers (1.11.0): the
 * phone's tab screens. Before 1.11.0 the phone had NO way to
 * open Settings at all — the settings destination existed but
 * only the TV TopBar navigated to it. The bar below is the
 * wordmark only now (1.18.3: its Settings gear duplicated
 * the six-door nav's Settings door and was removed); it
 * shows on exactly these routes and
 * nowhere else: Settings itself, Diagnostics, Schedule, the
 * source pages, the player and the details screens keep their
 * own chrome.
 */
internal val PHONE_BAR_ROUTES = setOf("home", "browse", "search", "library", "sources", "installed", "history", "downloads")

/**
 * The phone top bar's visibility rule (1.11.0), kept pure so
 * the contract test can pin it without composing the app:
 * a covered tab route, and never over the player or a details
 * screen. The call sites additionally gate on !isTv — TV keeps
 * its TopBar and never composes this bar.
 */
internal fun phoneBarVisible(routeBase: String, isPlayer: Boolean, isDetails: Boolean): Boolean =
    !isPlayer && !isDetails && routeBase in PHONE_BAR_ROUTES

/**
 * Phone Back on the tab stage (fresh-review P0): the six
 * doors are not NavHost destinations any more, so Back
 * on a non-Home tab had no handler and exited the app.
 * It goes Home instead, exactly like the TV shell. Home
 * itself keeps the system exit; drills keep NavHost
 * Back; TV keeps the shell's handler. Tab screens' own
 * Back handlers (Settings section, Installed) register
 * later in composition and still win over this one.
 */
internal fun phoneTabBackGoesHome(
    isTv: Boolean,
    onTabs: Boolean,
    selectedTab: String
): Boolean = !isTv && onTabs && selectedTab != "home"

/**
 * The portrait return (phone only), pure so the contract
 * test can pin it: outside the player the phone app is a
 * portrait app, so every return to it — cold start held
 * sideways, back from the browser/sign-in, back from an
 * external player whose player screen is already gone —
 * requests natural PORTRAIT. Null = touch nothing: TV
 * (its natural landscape must never be fought; the
 * manifest stays "unspecified" for exactly this reason,
 * one activity serves both faces) and while a player core
 * owns orientation (fullscreen landscape, PiP, and the
 * external-player return all belong to the player).
 *
 * This replaces relying on UNSPECIFIED anywhere on the
 * phone road: unspecified + rotation lock / no sensor
 * event left the app stranded landscape after the player.
 */
internal fun phoneReturnOrientation(
    isTv: Boolean,
    playerOwnsOrientation: Boolean
): Int? = if (isTv || playerOwnsOrientation) {
    null
} else {
    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
}

class MainActivity : ComponentActivity() {

    /** Frame-time downgrade feed (second-review P2):
     *  DeviceTier.noteFrameTime existed unwired, so a
     *  phone that proved slow in real frames kept its
     *  optimistic tier all session. Phone only — TV
     *  untouched. FrameMetrics, not a Choreographer
     *  loop: no self-perpetuating wakeups on the weak
     *  phone this exists to protect. */
    private var frameMetricsListener:
        android.view.Window.OnFrameMetricsAvailableListener? =
        null

    /**
     * Splash key skip (1.7.0): while the cold-launch branded
     * moment is on screen, ANY remote key dismisses it at once.
     * Intercepted here, above Compose, because TV key events go
     * to whichever view holds focus and the moment must not
     * depend on winning that race. The press is consumed (both
     * halves) so it does not also act on the app underneath.
     * With no moment on screen the hook is null and keys flow
     * exactly as before.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val dismiss = com.xanyme.app.ui.components.SplashGate.keyDismiss
        if (dismiss != null) {
            if (event.action == KeyEvent.ACTION_DOWN) dismiss()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * singleTop delivery (manifest): a xanyme://oauth redirect
     * landing on the already-running app arrives here instead
     * of stacking a second MainActivity. Adopt it as the
     * activity intent so the MAL sign-in panel — which reads
     * activity.intent when it opens — sees the received code.
     * No navigation routing: where the viewer is stays put.
     */
    /**
     * PiP lifecycle (1.22.5): publish the mode so the player
     * closes panels / hides chrome in the small window and
     * restores controls on return. Playback itself is
     * untouched — the same activity keeps playing.
     */
    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        com.xanyme.app.ui.screens.PipState.inPip.value =
            isInPictureInPictureMode
    }

    override fun onResume() {
        super.onResume()
        // Portrait return (phone only): landing back in the
        // app outside the player — cold start, browser /
        // sign-in return, external-player return after the
        // player screen is gone — is portrait, whatever
        // orientation the other app or the grip left behind.
        // While a player core owns orientation (fullscreen,
        // PiP, external handoff still out) this touches
        // nothing; TV is never touched. See
        // phoneReturnOrientation.
        phoneReturnOrientation(
            isTv(),
            com.xanyme.app.ui.screens.playerOwnsOrientation()
        )?.let { requestedOrientation = it }
        // Foreground frequent pull (throttled + backoff-gated
        // inside the sync facades): returning to the app is
        // when the other device's watching should land.
        // onCreate's onAppOpen covers the cold start; this
        // covers every return after it. No-op signed out.
        com.xanyme.app.data.AniListSync.onForeground(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Automatic cache care under memory pressure too
        // (deferred daily app-start run is the other
        // trigger). Forced past the daily throttle, but
        // CacheCare still stands down during playback.
        if (level >= android.content.ComponentCallbacks2
                .TRIM_MEMORY_RUNNING_LOW
        ) {
            kotlinx.coroutines.CoroutineScope(
                kotlinx.coroutines.SupervisorJob() +
                    kotlinx.coroutines.Dispatchers.IO
            ).launch {
                com.xanyme.app.data.CacheCare
                    .clean(this@MainActivity, force = true)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.toString()?.let {
            com.xanyme.app.data.MalRedirectBus.publish(it)
            com.xanyme.app.data.QrPairingBus.publish(it)
        }
    }

    override fun onDestroy() {
        frameMetricsListener?.let {
            window.removeOnFrameMetricsAvailableListener(it)
        }
        frameMetricsListener = null
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!isTv()) {
            val listener =
                android.view.Window
                    .OnFrameMetricsAvailableListener {
                            _, metrics, _ ->
                        val frameMs =
                            metrics.getMetric(
                                android.view.FrameMetrics
                                    .TOTAL_DURATION
                            ) / 1_000_000L
                        // Background/absurd spans are not
                        // sustained slowness.
                        if (frameMs in 1..1_000L) {
                            com.xanyme.app.ui.theme
                                .DeviceTier
                                .noteFrameTime(frameMs)
                        }
                    }
            frameMetricsListener = listener
            window.addOnFrameMetricsAvailableListener(
                listener,
                android.os.Handler(
                    android.os.Looper.getMainLooper()
                )
            )
        }
        // Persisted 429 breakers + stream-failing marks
        // restore before any source call (1.22.45).
        com.xanyme.app.data.SourceRateGate.init(this)
        // Warm the preferred-quality cache for the
        // bridge's context-free representative pick.
        com.xanyme.app.data.PlaybackSettings
            .preferredQuality(this)
        com.xanyme.app.data.SourceDomain.reload(this)
        com.xanyme.app.data.SourceHealth.init(this)
        // Patch 3: the viewer's active-twin choices
        // load before any source registers, so the
        // chosen copy is active from the first frame.
        com.xanyme.app.data.LoadedExtensions
            .initTwinChoices(this)
        intent?.data?.toString()?.let {
            com.xanyme.app.data.MalRedirectBus.publish(it)
            com.xanyme.app.data.QrPairingBus.publish(it)
        }
        // Fresh-launch reset (1.17.10 — the nav-trap round):
        // a genuinely fresh Activity (no saved state) starts
        // with no return memory and Home at its top — a stale
        // TvFocusMemory id from a previous process could
        // otherwise suppress the opening claim and strand the
        // landing, and a cached mid-list scroll could open
        // Home already scrolled. In-session returns keep
        // their state: they never pass through onCreate, and
        // a configuration recreation carries saved state.
        if (savedInstanceState == null) {
            com.xanyme.app.ui.components.TvFocusMemory.lastDetailsId = null
            com.xanyme.app.ui.components.TvFocusMemory.homeReturnId = null
            com.xanyme.app.ui.components.TvFocusMemory.lastFocusKey = null
            com.xanyme.app.ui.screens.HomeStateCache.scrollIndex = 0
            com.xanyme.app.ui.screens.HomeStateCache.scrollOffset = 0
        }
        // Host API for runtime-loaded extensions: gives every extension
        // APK a shared OkHttp client through NetworkHelper.
        eu.kanade.tachiyomi.network.NetworkHelper.init(this)
        // The last-crash recorder (1.17.3): one small record
        // (time + exception headline) written to app storage
        // by an uncaught-exception handler that then chains
        // to the default handler — behaviour unchanged, but a
        // crash now leaves evidence the Diagnostics screen
        // can show. Installed first so the wiring below is
        // covered too. (The crash investigation, 2026-12-09:
        // the app kept NO crash record by design.)
        com.xanyme.app.data.LastCrash.install(this)
        // Images (covers, banners, backdrops) fetch through the same
        // shared client (1.1.4) — same DNS-over-HTTPS resolver, same
        // cookies — instead of Coil's own default HTTP stack.
        // 1.17.3 (crash investigation, 2026-12-09): the loader
        // finally gets a memory budget of the app's own. It
        // used to inherit Coil's defaults — a memory cache of
        // 25% of heap (~48 MB of bitmaps at this box's 192 MB
        // heap), hardware bitmaps (gralloc memory the heap
        // never sees), and uncapped parallel decodes — for a
        // plausible ~250–350 MB peak while browsing Home on
        // a 2 GB box, which the low-memory killer ends
        // silently. Now: the cache is capped at 24 MB in
        // absolute bytes, bitmaps stay in ordinary
        // heap-accounted memory (allowHardware false), and
        // at most 2 decodes run at once, so the fling
        // transient shrinks with the cache.
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(this)
                .callFactory(eu.kanade.tachiyomi.network.NetworkHelper.get().client)
                .memoryCache {
                    coil.memory.MemoryCache.Builder(this)
                        .maxSizeBytes(24 * 1024 * 1024)
                        .build()
                }
                // Poster-speed: an explicit, roomy disk cache
                // that CDN cache headers cannot defeat (a
                // no-store header used to make every cold
                // start re-download every poster), and 4
                // parallel decodes now that decode buckets
                // cap bitmaps at 240x360 for cards — the old
                // 2-wide queue left rows painting one poster
                // at a time. Memory cap unchanged (24 MB,
                // the 2 GB box discipline above).
                .diskCache {
                    coil.disk.DiskCache.Builder()
                        .directory(
                            java.io.File(cacheDir, "image_cache")
                        )
                        .maxSizeBytes(256L * 1024 * 1024)
                        .build()
                }
                .respectCacheHeaders(false)
                // TV image discipline (Aperture adopt):
                // RGB565 decodes on TV halve poster bitmap
                // memory on the 2 GB box; phone keeps full
                // colour. Decode sizes are explicit at the
                // call sites and crossfade is off there.
                .allowRgb565(isTv())
                .allowHardware(false)
                .bitmapFactoryMaxParallelism(4)
                .build()
        )
        // The Injekt registry (Step 0): extensions fetch Application,
        // NetworkHelper, Json and ProtoBuf through it at their first
        // real work, so it must be populated before any source runs.
        com.xanyme.app.di.initInjekt(application)
        val db = AppDatabase.get(this)
        // Downloads (1.16.0): load the manifest, revert any
        // transfer the last process died inside back to QUEUED,
        // and resume the queue. There is no Application subclass
        // in this tree (the manifest names none), so onCreate is
        // the app-start site — the same place Injekt and the
        // extension load are wired above and below.
        runCatching { com.xanyme.app.data.DownloadEngine.init(this) }
        // Automatic cache + diagnosis care (1.22.55
        // Patch 2): deferred well past the first frame
        // on its own IO launch, so it can never delay
        // startup or extension loading; throttled to
        // once a day inside CacheCare, stood down
        // during playback, and no longer recorded as a
        // diagnostic entry (routine cleaning must not
        // push real failure evidence out of the recent
        // window — Settings shows the last-clean day).
        // Diagnosis trim keeps the latest report always.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            kotlinx.coroutines.delay(
                com.xanyme.app.data.CacheCare.START_DELAY_MS
            )
            runCatching {
                com.xanyme.app.data.CacheCare
                    .clean(this@MainActivity)
            }
            runCatching { db.diagnostics().trim() }
        }
        // Load any extension APKs already in private storage, so they are
        // usable right after the app starts (no reinstall needed), then
        // prove each one with the Step 1b self-test (a real catalogue
        // call) so "installed" always means "working" — failures keep
        // their real reason in SourceHealth / LoadedExtensions.loadErrors.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            try {
            // Built-in removal migration (1.22.45): rows
            // for our formerly-bundled sources convert
            // to origin=preserved BEFORE loading — the
            // APKs already extracted in private storage
            // keep loading, picks/pairings/health keyed
            // by source id are untouched, and a pack or
            // single-source install updates them by
            // signer/version. Fresh installs simply have
            // zero sources until the viewer adds a repo,
            // pack or file.
            runCatching {
                val rows = db.source().all()
                    .firstOrNull() ?: emptyList()
                var converted = 0
                for (row in rows) {
                    val migrated = com.xanyme.app.data
                        .SourceOrigin.migratedOrigin(
                            row.pkg, row.origin, row.repoUrl
                        ) ?: continue
                    db.source().upsert(
                        row.copy(
                            origin = migrated,
                            repoUrl = if (
                                row.repoUrl ==
                                com.xanyme.app.data.REPO_BUILTIN
                            ) {
                                ""
                            } else {
                                row.repoUrl
                            },
                            apkUrl = if (
                                row.apkUrl.startsWith("asset://")
                            ) {
                                ""
                            } else {
                                row.apkUrl
                            }
                        )
                    )
                    converted++
                }
                if (converted > 0) {
                    com.xanyme.app.data.Diagnostics.record(
                        db, "Sources", "",
                        "Built-in sources removed",
                        "$converted installed source(s) kept",
                        "Built-in sources no longer ship " +
                            "in the app. Already-installed " +
                            "copies were kept as preserved " +
                            "sources; update them any time " +
                            "with the sources pack from " +
                            "Manage sources."
                    )
                }
            }
            // Upgrade migration (1.22.40, reviewer P0s),
            // plainly recorded in Diagnostics: a removed
            // built-in (DesiDubAnime) installed under an
            // earlier proof build is uninstalled: APK,
            // row, pick, health. Patch 3: a repo twin
            // beside our copy is NOT removed any more —
            // both stay installed as labelled cards, one
            // active per source id, switch in Manage.
            runCatching {
                val loader =
                    com.xanyme.app.data.ExtensionLoader
                val rows = db.source().all()
                    .firstOrNull() ?: emptyList()
                val rowPkgs = rows.map { it.pkg }.toSet()
                val migrate = mutableMapOf<String, String>()
                for (pkg in loader
                    .REMOVED_EXTENSION_PACKAGES) {
                    if (pkg in rowPkgs ||
                        loader.isInstalled(this@MainActivity, pkg)
                    ) {
                        migrate[pkg] =
                            "Removed built-in source " +
                            "uninstalled on upgrade. It " +
                            "was removed from Xanyme in " +
                            "this version."
                    }
                }
                // Removed built-in whose repo copy shares
                // our package (AniZone, 1.22.42, cap 2;
                // AnimePahe removal patch, cap 11): only
                // a copy at/below the cap migrates out —
                // APK, row, pick, health, one-way — the
                // repo copy above the cap stays/installs.
                // Row-aware: a stranded row whose APK is
                // already gone still migrates (see
                // isRemovedBuiltinRow).
                for (pkg in loader
                    .REMOVED_BUILTIN_COPIES.keys) {
                    val apkCode = loader
                        .installedApkVersionCode(
                            this@MainActivity, pkg
                        )
                    val pkgRows = rows.filter {
                        it.pkg == pkg
                    }
                    if (loader.isRemovedBuiltinCopy(
                            this@MainActivity, null, pkg
                        ) || pkgRows.any { row ->
                            loader.isRemovedBuiltinRow(
                                pkg, row.versionCode,
                                row.origin, apkCode
                            )
                        }
                    ) {
                        migrate[pkg] =
                            "Removed built-in source " +
                            "uninstalled on upgrade. It " +
                            "was removed from Xanyme in " +
                            "this version; the repo copy " +
                            "of the same source can be " +
                            "installed instead."
                    }
                }
                for ((pkg, note) in migrate) {
                    for (row in rows.filter { it.pkg == pkg }) {
                        db.source().delete(row.id)
                        // Patch 3: id-keyed state goes only
                        // when no same-id twin row remains;
                        // identity state of THIS copy goes
                        // either way.
                        val twinRemains = rows.any {
                            it.pkg != pkg && it.id == row.id
                        }
                        if (!twinRemains) {
                            db.source().deletePick(row.id)
                        }
                        row.id.toLongOrNull()?.let { id ->
                            val identity = com.xanyme.app
                                .data.loadedIdentityKey(
                                    pkg, row.name,
                                    row.language, id
                                )
                            com.xanyme.app.data.SourceHealth
                                .removeIdentity(identity, id)
                            com.xanyme.app.data
                                .SourceTestStore
                                .removeIdentity(identity, id)
                            com.xanyme.app.data.TwinSwitch
                                .forgetSettings(
                                    this@MainActivity,
                                    identity
                                )
                            com.xanyme.app.data
                                .LoadedExtensions
                                .forgetChoice(identity)
                            if (!twinRemains) {
                                db.sourceTests().delete(id)
                                db.sourceShow()
                                    .deleteAllForSource(id)
                            }
                        }
                    }
                    loader.uninstall(this@MainActivity, pkg)
                    com.xanyme.app.data.LoadedExtensions
                        .clearLoadError(pkg)
                    com.xanyme.app.data.Diagnostics.record(
                        db, pkg, pkg, "Source cleanup",
                        "Source removed on upgrade", note
                    )
                }
                if (migrate.isNotEmpty()) {
                    // A removed pack source leaves the
                    // pack record too, so Remove pack
                    // never claims/deletes a ghost.
                    com.xanyme.app.data.SourcePackImport
                        .reconcilePackRecord(db)
                }
            }
            // Removed-feature cleanup (1.22.66): rows
            // whose origin kind no longer exists are
            // dropped before loading, so no dead row
            // shows in Manage/Sources. Library,
            // history, downloads and picks are other
            // tables and stay untouched; old profile
            // files on the device are simply ignored.
            runCatching {
                val rows = db.source().all()
                    .firstOrNull() ?: emptyList()
                for (row in rows) {
                    if (!com.xanyme.app.data
                            .SourceOrigin
                            .isKnown(row.origin)
                    ) {
                        db.source().delete(row.id)
                    }
                }
            }
            // Origin map for the public-build quarantine
            // (1.22.43): only builtin-origin leftovers
            // quarantine; pack/file sources the viewer
            // installed themselves load in any build.
            val originRows = runCatching {
                db.source().all().firstOrNull() ?: emptyList()
            }.getOrDefault(emptyList())
            val installed = com.xanyme.app.data.ExtensionLoader.loadAllInstalled(
                this@MainActivity,
                originRows.filter { it.pkg.isNotBlank() }
                    .groupBy { it.pkg }
                    .mapValues { (_, pkgRows) ->
                        // Rows for one package can disagree
                        // after an origin change; a loadable
                        // origin (pack/file/repo) wins over
                        // a stale builtin row, never the
                        // other way round.
                        pkgRows.firstOrNull {
                            it.origin ==
                                com.xanyme.app.data
                                    .SourceOrigin.PACK ||
                                it.origin ==
                                com.xanyme.app.data
                                    .SourceOrigin.PRESERVED
                        }?.origin ?: pkgRows.firstOrNull {
                            it.origin ==
                                com.xanyme.app.data
                                    .SourceOrigin.FILE ||
                                it.origin ==
                                com.xanyme.app.data
                                    .SourceOrigin.REPO
                        }?.origin ?: pkgRows.first().origin
                    }
            )
            for (ext in installed) {
                com.xanyme.app.data.LoadedExtensions.register(ext.sources, ext.pkg)
            }
            // Seanime providers (Patch 3): installed
            // manifest+payload copies load like repo
            // extensions — but only while the Seanime
            // repository is ON. Off = not loaded at
            // all (rows/files kept; turning it on in
            // Repositories loads them then).
            if (com.xanyme.app.data.RepoSettings.isEnabled(
                    this@MainActivity,
                    com.xanyme.app.data.RepoId.SEANIME
                )
            ) {
                val seanimeSources =
                    com.xanyme.app.data.SeanimeStore
                        .loadAllInstalled(
                            this@MainActivity, originRows
                        )
                for (source in seanimeSources) {
                    com.xanyme.app.data.LoadedExtensions
                        .register(
                            listOf(source),
                            com.xanyme.app.data.seanimePkg(
                                source.manifest.id
                            )
                        )
                }
            }
            // Startup load failures keep their FULL detail in
            // Diagnostics (1.3.0, C6): a source that failed to
            // load at startup can be reported exactly from
            // Settings → Diagnostics, not just named in plain
            // words on the Sources screen.
            for ((pkg, reason) in com.xanyme.app.data.LoadedExtensions.loadErrors.value) {
                com.xanyme.app.data.Diagnostics.record(
                    db, pkg, pkg, "Loading the source at startup",
                    reason,
                    com.xanyme.app.data.LoadedExtensions.loadErrorDetail(pkg) ?: reason
                )
            }
            // Stored four-leg verdicts (1.1.9) load into the live
            // store first, so source rows show their last check
            // while the fresh one runs.
            runCatching {
                val rows = db.sourceTests().all().firstOrNull()
                if (rows != null) com.xanyme.app.data.SourceTestStore.loadAll(rows)
            }
            // The viewer's Enabled/Disabled switches (1.17.11,
            // audit B1): applied to the registry BEFORE the
            // self-test sweep, so a switched-off source is not
            // matched, resolved, played or tested anywhere.
            runCatching {
                val rows = db.source().all()
                    .firstOrNull() ?: emptyList()
                com.xanyme.app.data.LoadedExtensions.applyEnabledStates(rows, this@MainActivity)
            }
            // Startup checks are BACKGROUND (row 307 +
            // patch6): 1-wide, paced behind navigation
            // idle, app-scoped, and never pre-set to
            // Testing — a queued source keeps its stored
            // verdict words until its probe actually
            // starts, so no row sits in "Checking…"
            // behind a slow source, and no sweep timeout
            // can strand one there. Each check carries
            // its own hard timeout inside SourceSelfTest.
            // 1.18.4: don't re-test sources whose stored
            // verdict is fresh (< 6 h) on every cold start —
            // the full sweep every launch was the visible
            // "testing non stop" and burst strict sources
            // into rate limiting. Manual "Test again" /
            // "Check all" / install still force a check.
            val freshCutoff = System.currentTimeMillis() - 6 * 60 * 60_000L
            val toTest = com.xanyme.app.data.LoadedExtensions.enabled()
                .filter { source ->
                    val stored = com.xanyme.app.data.SourceTestStore
                        .of(source.id)
                    stored == null || stored.testedAt < freshCutoff
                }
            // Restore health from fresh stored verdicts so rows
            // don't sit at Unknown while no check runs.
            for (source in com.xanyme.app.data.LoadedExtensions.enabled()) {
                if (source in toTest) continue
                val stored = com.xanyme.app.data.SourceTestStore
                    .of(source.id) ?: continue
                com.xanyme.app.data.SourceHealth.set(
                    source.id,
                    if (stored.allOk) {
                        com.xanyme.app.data.SourceStatus.Working(
                            "Passed its check — search, episodes, videos and the play link all answered"
                        )
                    } else {
                        // Grace preserved: one stored failure
                        // is not a write-off (2-strike rule);
                        // the stored words still show on rows.
                        com.xanyme.app.data.SourceStatus.Unknown
                    }
                )
            }
            // App-scoped background batch (patch6): the
            // startup coroutine does not hold the sweep,
            // and nothing here can be cancelled out from
            // under a queued source.
            com.xanyme.app.data.SourceHealth.launchSelfTests(
                toTest, db, manual = false,
                installQuiet = false
            )
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                runCatching { com.xanyme.app.data.Diagnostics.record(db, "startup", "startup", "Loading sources at startup", "Sources could not load at startup", t.toString()) }
            }
        }
        // The viewer's accent (1.6.0): load the persisted preset
        // before composition; setContent below reads the store's
        // snapshot state, so a Settings pick recomposes the whole
        // app in the new accent live.
        // AniList sync app-open trigger (1.10.0, Package C,
        // spec §5.5): a no-op when signed out, and it only
        // launches the supervisor — startup is never delayed.
        com.xanyme.app.data.AniListSync.onAppOpen(this)
        com.xanyme.app.ui.theme.AccentStore.init(this)
        com.xanyme.app.ui.theme.AppearanceStore.init(this)
        // Patch D: system animations off = Off everywhere,
        // phone included (TvShell keeps it fresh on TV).
        com.xanyme.app.ui.theme.XMotion.systemOff =
            android.provider.Settings.Global.getFloat(
                contentResolver,
                android.provider.Settings.Global
                    .ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        // Material You (Patch F4): resolve the wallpaper
        // accent before the first frame when the row is on
        // (Android 12+; a no-op everywhere else).
        com.xanyme.app.ui.theme.AccentStore.refreshDynamic(this)
        // Light/Dark/System (1.22.7; row 124 fix 1.22.15):
        // resolve the effective dark state BEFORE setContent
        // from the configuration, so the first frame's tokens
        // and Material scheme already agree. Writing
        // darkActive during composition (the old shape) could
        // leave dark-scheme text on a light background for a
        // frame — the faint-titles photo. A system flip
        // recreates this activity (uiMode is not in
        // configChanges), so this resolve covers it; the
        // SideEffect below covers any flip that reaches a
        // running composition instead.
        com.xanyme.app.ui.theme.AppearanceStore.resolveDarkActive(
            (resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        )
        setContent {
            val systemDark =
                androidx.compose.foundation.isSystemInDarkTheme()
            // Publish the system fact AFTER composition,
            // never during it (row 124). Change-guarded in
            // the store, so this is a no-op at rest.
            SideEffect {
                com.xanyme.app.ui.theme.AppearanceStore
                    .noteSystemDark(systemDark)
            }
            val darkActive = when (
                com.xanyme.app.ui.theme.AppearanceStore.themeMode
            ) {
                "light" -> false
                "system" -> systemDark
                else -> true
            }
            // App size (owner, 2026-12-18): the SYSTEM text
            // size must not make the app bigger — extra-large
            // system text inflated every screen. The root
            // density override replaces it: fontScale pinned
            // to 1 (normal, whatever the system says) and
            // density scaled by the in-app App size choice
            // (Settings > Appearance, default Normal), so dp
            // and sp grow together exactly once, app-wide,
            // both faces. The base density is read ABOVE the
            // provider, so it is always the system's own and
            // a Settings pick recomposes live without
            // compounding. TV's du/su scale multiplies by the
            // same factor in TvShell (its window-dp measure
            // would otherwise cancel the density change).
            val baseDensity = LocalDensity.current
            val appScale =
                com.xanyme.app.ui.theme.AppearanceStore.appScale
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density * appScale,
                    fontScale = 1f
                )
            ) {
            XanymeTheme(
                darkTheme = darkActive,
                amoled = com.xanyme.app.ui.theme.AppearanceStore.amoled,
                accent = com.xanyme.app.ui.theme.AccentStore.targetColor,
                onAccent = com.xanyme.app.ui.theme.AccentStore.onColor
            ) {
                // Black-on-black fix (owner photo: Downloads
                // title/show name unreadable): the default
                // content colour is BLACK and this app's canvas
                // is near-black, so every Text without an
                // explicit colour vanished. The root now
                // provides the light text colour app-wide;
                // white surfaces still set black explicitly.
                CompositionLocalProvider(
                    LocalContentColor provides
                        com.xanyme.app.ui.theme.TextPrimary
                ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    XanymeApp(db)
                    // Phone side of TV QR sign-in (1.22.10):
                    // scanning the TV QR opens this panel.
                    val pairUri by com.xanyme.app.data.QrPairingBus
                        .pairUri.collectAsState()
                    pairUri?.let { uri ->
                        com.xanyme.app.ui.screens.QrPhonePanel(
                            uriText = uri,
                            onDismiss = {
                                com.xanyme.app.data.QrPairingBus.consume()
                            }
                        )
                    }
                    // WebView unlock for blocked sources:
                    // solve a site's Cloudflare/gateway check
                    // once, cookies reused by extension HTTP
                    // (SourceWebUnlock). Root-mounted so any
                    // screen — Sources row, source browse
                    // error — can ask for it.
                    com.xanyme.app.ui.screens.WebUnlockOverlay(
                        isTv = remember { isTv() }
                    )
                    // The cold-launch branded moment (1.7.0): an
                    // overlay on the first composition — the app
                    // composes and loads underneath it, and the
                    // moment dismisses on animation end or any
                    // key press (see SplashMoment.kt). It never
                    // gates content.
                    com.xanyme.app.ui.components.SplashOverlay()
                }
                }
            }
            }
        }
    }
}

@Composable
fun XanymeApp(db: AppDatabase) {
    val context = LocalContext.current
    val isTv = remember { context.isTv() }
    // Nav glass (1.18.1, owner rulings 2026-12-13/15):
    // floating frosted/blurred nav bar on phone, frosted
    // rail on TV, tiered by device (NavGlass.kt). The
    // phone's Haze source is the content box; TV's shell
    // owns its own.
    remember(context, isTv) {
        com.xanyme.app.ui.theme.DeviceTier.init(context, isTv)
        true
    }
    val glassTier = remember(context) { context.navGlassTier() }
    val hazeState = remember { dev.chrisbanes.haze.HazeState() }
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: "tabs"
    // The pattern for routes with optional arguments (sources'
    // highlight flag) — nav selected-state compares against this.
    val currentRouteBase = currentRoute.substringBefore('?')
    // 1.22.72 two-slot tab stage: the six doors are NOT
    // NavHost destinations any more. NavHost's start
    // destination "tabs" hosts TabStage; drills push over
    // it. selectedTab is the viewer's latest door (pill and
    // curtain start from it in the same frame); settledTab
    // is published by the stage only when a switch finishes
    // — on TV the shell/coordinator route flips then, so
    // focus timing starts from a fully shown page and the
    // shell inset never jumps the outgoing page mid-curtain.
    var selectedTab by rememberSaveable { mutableStateOf("home") }
    var settledTab by remember { mutableStateOf(selectedTab) }
    val onTabs = currentRouteBase == "tabs"
    // The route every consumer means: the selected door on
    // the stage, the drill route above it otherwise.
    val effectiveRoute = if (onTabs) selectedTab else currentRouteBase
    val shellRoute = when {
        onTabs && isTv -> settledTab
        onTabs -> selectedTab
        else -> currentRouteBase
    }
    // Home auto-play jump guard (owner 2026-12-18): going
    // Home from another page once opened/played the
    // recently viewed anime by itself. The navigating
    // Centre press (or a stale exiting-tree activation)
    // leaked into Home's auto-focused hero Play / CW
    // card. Home activations are honoured only while
    // Home IS the current route and only after a short
    // entry window when arriving from another page;
    // cold start is not windowed. Selected (route) and
    // focused (hero Play) stay separate states.
    val homeEntryGuard = androidx.compose.runtime.remember {
        object {
            var prevRoute: String? = null
            var route: String? = null
            var enteredAtMs: Long = 0L
        }
    }
    // Armed synchronously in composition (before the
    // NavHost below composes Home), never in an effect
    // the leaked press could beat.
    androidx.compose.runtime.remember(effectiveRoute) {
        if (effectiveRoute == "home" &&
            homeEntryGuard.prevRoute != null &&
            homeEntryGuard.prevRoute != "home"
        ) {
            homeEntryGuard.enteredAtMs =
                android.os.SystemClock.uptimeMillis()
        }
        homeEntryGuard.prevRoute = effectiveRoute
        homeEntryGuard.route = effectiveRoute
        // Patch B: incoming TV page's focus grow snaps
        // during the swap (no zoom read, Sources -> any).
        if (isTv) {
            com.xanyme.app.ui.components.TvEntryMotionFreeze
                .noteRouteChanged()
        }
        // Row 307: background self-tests pace against
        // navigation (idle window + drill/player pause).
        com.xanyme.app.data.SelfTestPacing
            .noteNavigation(effectiveRoute)
        effectiveRoute
    }
    fun homeActivationAllowed(): Boolean =
        homeEntryGuard.route == "home" &&
            com.xanyme.app.ui.tv.TvRailPressGuard.activationAllowed() &&
            (android.os.SystemClock.uptimeMillis() -
                homeEntryGuard.enteredAtMs > 800L ||
                // A fresh Centre press begun after Home
                // was entered is the viewer's own hero OK
                // (P2) — the entry window blocks only the
                // leaked navigating press, which began
                // before enteredAtMs was stamped.
                com.xanyme.app.ui.tv.TvRailPressGuard
                    .freshPressAfter(homeEntryGuard.enteredAtMs))
    val isPlayer = currentRoute.startsWith("player")
    val isDetails = currentRoute.startsWith("details") || currentRoute.startsWith("sdetails")

    // Update sheet (1.23.0): one automatic check on
    // open, daily at most (UpdateNotice throttles and
    // snoozes). Silent offline/failure; never blocks
    // startup. The sheet itself renders over the tabs
    // only (below), so it never covers player/Details.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val result = kotlinx.coroutines.withContext(
            kotlinx.coroutines.Dispatchers.IO
        ) {
            runCatching {
                com.xanyme.app.data.UpdateNotice
                    .checkDetailed(context)
            }.getOrNull()
        }
        val available = result as?
            com.xanyme.app.data.UpdateNotice
                .CheckResult.Available
        available?.release?.let { release ->
            com.xanyme.app.ui.components.UpdatePrompt
                .show(release)
        }
    }

    // 1.22.72 motion architecture (owner 1.22.71 video:
    // overlap / black flash / not smooth, and Auto/On/
    // Reduced/Off felt no different — the old shape cut
    // NavHost then faded the whole incoming page in from
    // transparent over the root). Now: the six tabs live
    // in TabStage (Full = directional opaque curtain
    // ~270 ms, Reduced = stationary opaque veil with an
    // atomic swap ~140 ms, Off/TV-Auto = instant cut, one
    // tab at rest, max two mid-switch, no pager, no page
    // fade anywhere). Drills stay in NavHost on the same
    // three feels, carried by the stationary drill gate
    // cover (Full curtain reveal, Reduced veil).
    // Players always cut instantly. Exit is always None,
    // so no frame ever composes two NavHost pages.
    val tabKind = com.xanyme.app.ui.theme.XMotion.tabKind(isTv)
    val drillEnterSpec: (AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition) =
        { com.xanyme.app.ui.theme.XMotion.drillEnter(isTv) }
    val drillPopEnterSpec: (AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition) =
        { com.xanyme.app.ui.theme.XMotion.drillPopEnter(isTv) }
    val playerEnterSpec: (AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition) =
        { EnterTransition.None }
    val tabExitSpec: (AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition) =
        { ExitTransition.None }
    val tabEnterSpec = drillEnterSpec
    val tabPopEnterSpec = drillPopEnterSpec
    val tabPopExitSpec = tabExitSpec
    val drillExitSpec = tabExitSpec
    val drillPopExitSpec = tabExitSpec
    // No-source routing (1.1.1): any play attempt with no WORKING
    // source lands on Sources with its start-here guidance visible,
    // never on a bare player error.
    // Tab navigation (1.22.72): a door tap retargets the
    // stage (rapid taps included — the stage retargets
    // from its current progress, never snaps); from a
    // drill it first pops back to the stage. Non-door
    // routes handed here by older callers (Library ->
    // Browse, History -> Search, TV rail -> Schedule) are
    // drills and push normally. Each tab's place is kept
    // by the stage's SaveableStateHolder, not by NavHost
    // saveState/restoreState any more.
    fun navigateTab(route: String) {
        if (route !in TAB_ROUTES) {
            if (effectiveRoute == route) return
            navController.navigate(route) { launchSingleTop = true }
            return
        }
        if (!onTabs) {
            // Manage/Repositories/Search/Details/… sit over
            // the stage: return to it, then switch doors.
            navController.popBackStack("tabs", false)
        }
        selectedTab = route
    }

    // Phone Back from a non-Home tab goes Home (P0: it
    // exited the app once tabs left NavHost). Registered
    // here, BEFORE the stage content composes, so a tab
    // screen's own Back handler (Settings section,
    // Installed, Home's press-twice) and the stage's
    // mid-switch swallow — all registered later — win.
    BackHandler(
        enabled = phoneTabBackGoesHome(isTv, onTabs, selectedTab)
    ) {
        navigateTab("home")
    }

    fun openSourcesGuided() {
        navController.navigate("sources?highlight=true") { launchSingleTop = true }
    }

    // 1.22.4: a manual "Open Sources" tap is NOT a failure.
    // It used to route through the guided highlight, so the
    // Sources page wrongly said "no source is working right
    // now" even while a source was playing fine (owner proof).
    // Guided stays only for guardedPlay's no-enabled-source
    // route; every manual door opens Sources plainly.
    fun openSourcesPlain() {
        // Manual door = the Installed tab on the stage
        // (1.22.24 ruling; guided no-source opens Manage).
        navigateTab("installed")
    }

    // Same-Details guard: a double tap (or a Related tap
    // on the title already open) must not push a second
    // copy of the same Details — the duplicate pushed
    // page transitioning over itself was part of the
    // owner's overlap video. launchSingleTop alone is
    // NOT used for a different id: it would replace the
    // current Details instead of pushing, and Back would
    // skip the title the viewer came from. So: same id
    // already on top = no-op (singleTop semantics);
    // different id = a normal push.
    fun openDetails(id: Int) {
        val top = navController.currentBackStackEntry
        if (top?.destination?.route == "details/{id}" &&
            top.arguments?.getInt("id") == id
        ) {
            return
        }
        // Per-origin return scoping (TV): every open
        // arms the all-doors same-place return
        // (Library/Search/Browse reclaim their poster),
        // while only a Home-open may arm Home's own
        // pending return — an open from any other
        // door/drill clears that one alone, so a stale
        // id can never surface as a Home return holding
        // entry in a grace wait, and clearing it can
        // never break the other doors' return. Phone
        // untouched (both writes keep its shipped id).
        com.xanyme.app.ui.components.TvFocusMemory.lastDetailsId = id
        com.xanyme.app.ui.components.TvFocusMemory.homeReturnId =
            com.xanyme.app.ui.tv.tvHomeReturnIdForOrigin(
                originRoute = effectiveRoute,
                id = id,
                isTv = isTv
            )
        navController.navigate("details/$id") {
            launchSingleTop =
                top?.destination?.route == "details/{id}" &&
                    top.arguments?.getInt("id") == id
        }
    }

    fun openSourceDetails(token: String) {
        val top = navController.currentBackStackEntry
        if (top?.destination?.route == "sdetails/{token}" &&
            top.arguments?.getString("token") == token
        ) {
            return
        }
        navController.navigate("sdetails/$token")
    }

    fun guardedPlay(route: String) {
        // Manual Play is never blocked by background health: only
        // route to Sources when no source is installed/enabled at all.
        if (com.xanyme.app.data.LoadedExtensions.enabled().isNotEmpty()) {
            navController.navigate(route)
        } else {
            openSourcesGuided()
        }
    }

    // The TV shell (1.15.0, Zangetsu frame — spec §3.1 +
    // corrections C-B10/C-B14): on TV there is NO Scaffold
    // topBar on ANY route. The 1.14.0 root layers are gone from
    // the TV face — the root HazeState, the LocalHazeState
    // provision and the FullBleedBackdrop root layer existed
    // only for the old Home (C-B14) — and the TV content below
    // sits inside TvShell (ui/tv), which paints the flat
    // TvColors.Bg background, provides LocalTvScale, applies
    // the tab-route content inset and overlays the left rail.
    // With no topBar and no bottomBar on TV, the Scaffold's
    // content padding is zero on every TV route, so the shell
    // measures the full window. The phone shell below is
    // behaviour-identical to 1.14.0: same Scaffold, same bottom
    // NavigationBar, same PhoneTopBar overlay, same insets.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.xanyme.app.ui.theme.BackgroundDark)
    ) {
        // 1.18.1: NO Scaffold bottomBar — the phone nav is a
        // FLOATING frosted bar overlaid after the Scaffold
        // (owner: "Nav bar on phone floating bar on
        // mobile"), detached from the edges, content
        // scrolling under its glass. Doors unchanged (the
        // six-door restructure is Round 2).
        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Liquid phone: content is the floating
                    // bar's blur source. TV's shell owns its
                    // own source; frosted tier pays nothing.
                    .then(
                        // Only while the floating bar is
                        // composed (not Details/player): no
                        // bar, no whole-page blur recording
                        // (1.22.55 patch 1).
                        if (!isTv && !isPlayer && !isDetails &&
                            glassTier == NavGlassTier.Liquid
                        ) {
                            Modifier.hazeSource(hazeState)
                        } else {
                            Modifier
                        }
                    )
                    // TV: the flat frame background (TvShell
                    // paints the same colour at its own root, so
                    // the face is #0B0B0F from edge to edge).
                    // Phone: the theme background, as shipped.
                    .background(
                        if (isTv) {
                            com.xanyme.app.ui.tv.TvColors.Bg
                        } else {
                            com.xanyme.app.ui.components.Pack.Bg
                        }
                    )
                    // The Scaffold's own reservations: on TV both
                    // bars are absent, so this is zero on every
                    // edge and TvShell owns the geometry; on the
                    // phone it is exactly the shipped reservation
                    // (the bottom NavigationBar's height).
                    .padding(
                        start = if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
                            padding.calculateRightPadding(LocalLayoutDirection.current)
                        } else {
                            padding.calculateLeftPadding(LocalLayoutDirection.current)
                        },
                        end = if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
                            padding.calculateLeftPadding(LocalLayoutDirection.current)
                        } else {
                            padding.calculateRightPadding(LocalLayoutDirection.current)
                        },
                        top = padding.calculateTopPadding(),
                        // 1.18.1 floating bar: NO bottom
                        // viewport clearance on the phone —
                        // content must scroll UNDER the glass
                        // or the liquid blur has only flat
                        // background to blur and the frost is
                        // invisible (re-check finding 1). The
                        // Scaffold's own bottom inset (system
                        // nav) still applies.
                        bottom = padding.calculateBottomPadding()
                    )
                    // The phone top bar's content inset (1.11.0):
                    // on the phone tab screens OTHER than Home,
                    // the first content clears the 56dp overlay
                    // bar. Home takes NO inset — its hero art runs
                    // under the bar by design. TV never reaches
                    // this branch: the gate is !isTv first, and
                    // phoneBarVisible is false off the tab routes
                    // anyway.
                    // 1.22.0 pack port: NO global top-bar inset.
                    // Each phone screen owns its status-bar inset
                    // and its own pack header; the old 56dp overlay
                    // inset + XANYME bar overlapped Home's search
                    // pill (owner defect). TV untouched.
            ) {
            TvShellOrPlain(
                isTv = isTv,
                currentRoute = shellRoute,
                // While the stage shows, each tab slot
                // carries its OWN final inset (below), so
                // the shell must not also apply a
                // route-dependent one that flips at settle
                // and jumps the arrived page.
                stageActive = onTabs,
                selectedRoute = if (onTabs) {
                    selectedTab
                } else {
                    shellRoute
                },
                transitioning = onTabs &&
                    selectedTab != settledTab,
                onNavigate = { route -> navigateTab(route) }
            ) {
            // Opaque root (1.22.72): no whole-page fade
            // wrapper any more. Tabs switch inside
            // TabStage (curtain/veil/instant); drills cut
            // over this root, revealed by the stationary
            // drill gate (curtain/veil, never a fade).
            Box(
                modifier = Modifier.fillMaxSize()
                    .background(
                        if (isTv) com.xanyme.app.ui.tv.TvColors.Bg
                        else com.xanyme.app.ui.theme.BackgroundDark
                    )
            ) {
            // Drill gate wraps the NavHost: stationary
            // curtain/veil reveal for drills, input/focus/
            // semantics blocked under the cover, never
            // gated back into the stage or around the
            // player (no double veil).
            DrillTransitionGate(
                routeKey = backStack?.id ?: effectiveRoute,
                route = currentRoute,
                stackDepth =
                    navController.currentBackStack.value.size,
                kind = tabKind,
                background = if (isTv) {
                    com.xanyme.app.ui.tv.TvColors.Bg
                } else {
                    com.xanyme.app.ui.theme.BackgroundDark
                }
            ) {
            NavHost(navController = navController, startDestination = "tabs") {
                composable(
                    "tabs",
                    enterTransition = playerEnterSpec, exitTransition = tabExitSpec,
                    popEnterTransition = playerEnterSpec, popExitTransition = tabPopExitSpec
                ) {
                    TabStage(
                        selectedRoute = selectedTab,
                        order = if (isTv) {
                            TV_TAB_ORDER
                        } else {
                            TAB_ROUTES
                        },
                        kind = tabKind,
                        background = if (isTv) {
                            com.xanyme.app.ui.tv.TvColors.Bg
                        } else {
                            com.xanyme.app.ui.theme.BackgroundDark
                        },
                        onSettledRoute = { settledTab = it }
                    ) { route ->
                        // TV inset per SLOT (fresh review):
                        // Home carries none (hero bleeds),
                        // every other door carries the shell
                        // inset — applied to the slot from
                        // its first frame, so the incoming
                        // page is revealed already at its
                        // final geometry and nothing jumps
                        // when the settled route flips. The
                        // shell stands its own inset down
                        // while the stage shows (stageActive).
                        val safeFrame = LocalTvSafeFrame.current
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (isTv && route != "home") {
                                        Modifier.padding(
                                            start = du(78f) +
                                                safeFrame.insetHDp.dp,
                                            top = du(24f) +
                                                safeFrame.insetVDp.dp,
                                            end = du(24f) +
                                                safeFrame.insetHDp.dp,
                                            bottom = du(16f) +
                                                safeFrame.insetVDp.dp
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                        when (route) {
                            "home" -> {
                        HomeScreen(
                            isTv = isTv,
                            db = db,
                            onOpenDetails = { id ->
                                if (homeActivationAllowed()) {
                                    openDetails(id)
                                }
                            },
                            onPlay = { id, ep ->
                                // 1.17.1 (Defect 4): Home's Play
                                // goes STRAIGHT to the player. The
                                // 1.17.0 wiring ran it through
                                // guardedPlay, whose in-memory
                                // SourceHealth gate silently dumped
                                // the viewer on the Sources page
                                // whenever the startup self-test
                                // hadn't marked a source working —
                                // the hero's Play "opened sources
                                // instead of playing". The player
                                // resolves through Auto itself and
                                // its error view carries the plain
                                // explanation + the Sources door
                                // when no source can play. (Details
                                // keeps guardedPlay — its own rule.)
                                if (homeActivationAllowed()) {
                                    navController.navigate("player/$id/$ep")
                                }
                            },
                            onOpenDiagnostics = { navController.navigate("diagnostics") },
                            // A source page opened from the
                            // Sources catalogue (1.17.9): a PLAIN
                            // push, deliberately NOT the tab
                            // navigator below — the tab lambda's
                            // popUpTo("home") made Home the entry
                            // under the source page, so Back from a
                            // source landed on Home instead of back
                            // on the catalogue the viewer came from
                            // (owner's 1.17.8 box test).
                            onOpenSourcePage = { sourceId ->
                                navController.navigate("source/$sourceId")
                            },
                            // The current route's identity + the
                            // navigate lambda (kept for the Home
                            // screen's own chrome during the 1.15.0
                            // transition; the shell's rail carries
                            // TV navigation now).
                            selectedRoute = effectiveRoute,
                            onNavigate = { route ->
                                navigateTab(route)
                            },
                            onOpenSearch = {
                                navController.navigate("search") { launchSingleTop = true }
                            },
                            onBrowseGenre = { genre ->
                                navController.navigate(
                                    "browse?genre=${android.net.Uri.encode(genre)}"
                                )
                            },
                            // Row 184: CW enrichment is one batched
                            // AniList query, local cards first.
                            loadMediaByIds = { ids ->
                                com.xanyme.app.data.AniListApi.mediaByIds(ids)
                            },
                            // One-request Home fast path
                            // (production only; fixture gates
                            // take the staged loader road).
                            loadHomeRows = { genres, wanted, lean ->
                                com.xanyme.app.data.AniListApi
                                    .homeRows(genres, wanted, lean)
                            }
                        )
                            }
                            "library" -> {
                        LibraryScreen(
                            isTv = isTv,
                            db = db,
                            onOpenDetails = { id ->
                                openDetails(id)
                            },
                            onBrowse = { navigateTab("browse") },
                            onOpenSourceShow = { token -> openSourceDetails(token) },
                            onPlay = { id, ep -> navController.navigate("player/$id/$ep") },
                            onOpenSchedule = { navController.navigate("schedule") }
                        )
                            }
                            "history" -> {
                        // History (1.17.9): a tab route on both
                        // faces — the TV rail's new door and the
                        // phone's bottom bar both land here.
                        PhoneAdaptiveScope(isTv) {
                        com.xanyme.app.ui.screens.HistoryScreen(
                            isTv = isTv,
                            db = db,
                            onOpenDetails = { id ->
                                openDetails(id)
                            },
                            // The empty page's way out (1.17.10):
                            // its anchor button goes to Search.
                            onBrowse = { navigateTab("search") },
                            // Patch 5 sweep: source-only
                            // history rows open their source
                            // page, like Library entries.
                            onOpenSourceShow = { token ->
                                openSourceDetails(token)
                            },
                            onResumeEpisode = { id, ep ->
                                navController.navigate("player/$id/$ep")
                            }
                        )
                        }
                            }
                            "downloads" -> {
                        // 1.16.0: the rail's Downloads door is the
                        // real screen now — the queue, the storage
                        // line, and offline Play through the local
                        // route below. (1.15.0's placeholder page is
                        // deleted with this build.)
                        PhoneAdaptiveScope(isTv) {
                        DownloadsScreen(
                            isTv = isTv,
                            db = db,
                            onPlayLocal = { token ->
                                navController.navigate("playerlocal/$token")
                            },
                            // The empty page's way out (1.17.10):
                            // its anchor button goes Home.
                            onBrowseHome = { navigateTab("home") }
                        )
                        }
                            }
                            "installed" -> {
                        PhoneAdaptiveScope(isTv) {
                        com.xanyme.app.ui.screens.InstalledSourcesScreen(
                            isTv = isTv,
                            db = db,
                            onOpenSourcePage = { sourceId -> if (!isTv || com.xanyme.app.ui.tv.TvRailPressGuard.activationAllowed()) navController.navigate("source/$sourceId") },
                            onManageSources = { navController.navigate("sources") },
                            onBack = { navigateTab("home") },
                            onOpenRepositories = { navController.navigate("repositories") }
                        )
                        }
                            }
                            "settings" -> {
                        PhoneAdaptiveScope(isTv) {
                        SettingsScreen(
                            isTv = isTv,
                            onOpenDiagnostics = { navController.navigate("diagnostics") }
                        )
                        }
                            }
                            else -> Unit
                        }
                        }
                    }
                }
                composable(
                    "browse?genre={genre}",
                    arguments = listOf(navArgument("genre") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }),
                    enterTransition = tabEnterSpec, exitTransition = tabExitSpec,
                    popEnterTransition = tabPopEnterSpec, popExitTransition = tabPopExitSpec
                ) { entry ->
                    PhoneAdaptiveScope(isTv) {
                    BrowseScreen(
                        isTv = isTv,
                        onBack = { navController.popBackStack() },
                        initialGenre = entry.arguments?.getString("genre"),
                        onOpenDetails = { id ->
                            openDetails(id)
                        }
                    )
                    }
                }
                composable(
                    "search",
                    enterTransition = tabEnterSpec, exitTransition = tabExitSpec,
                    popEnterTransition = tabPopEnterSpec, popExitTransition = tabPopExitSpec
                ) {
                    SearchScreen(
                        isTv = isTv,
                        db = db,
                        onOpenDetails = { id ->
                            openDetails(id)
                        },
                        onOpenSourceShow = { token -> openSourceDetails(token) }
                    )
                }
                composable(
                    "schedule",
                    enterTransition = tabEnterSpec, exitTransition = tabExitSpec,
                    popEnterTransition = tabPopEnterSpec, popExitTransition = tabPopExitSpec
                ) {
                    ScheduleScreen(
                        isTv = isTv,
                        db = db,
                        onBack = { navController.popBackStack() },
                        onOpenDetails = { media ->
                            // Instant shell stash; route
                            // stays ID-only.
                            com.xanyme.app.data
                                .DetailsPartialSeedCache.put(media)
                            openDetails(media.id)
                        }
                    )
                }
                composable(
                    "sources?highlight={highlight}&repo={repo}&repoUrl={repoUrl}",
                    arguments = listOf(
                        navArgument("highlight") {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                        navArgument("repo") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument("repoUrl") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    ),
                    enterTransition = tabEnterSpec, exitTransition = tabExitSpec,
                    popEnterTransition = tabPopEnterSpec, popExitTransition = tabPopExitSpec
                ) { entry ->
                    PhoneAdaptiveScope(isTv) {
                    SourcesScreen(
                        isTv = isTv,
                        db = db,
                        onOpenSourcePage = { sourceId -> if (!isTv || com.xanyme.app.ui.tv.TvRailPressGuard.activationAllowed()) navController.navigate("source/$sourceId") },
                        highlightGuidance = entry.arguments?.getBoolean("highlight") ?: false,
                        onBack = { navController.popBackStack() },
                        initialRepo = entry.arguments
                            ?.getString("repo")
                            ?.let { name ->
                                com.xanyme.app.data.RepoId
                                    .entries.firstOrNull {
                                        it.name.equals(
                                            name, true
                                        )
                                    }
                            },
                        onOpenRepositories = {
                            navController.navigate(
                                "repositories"
                            )
                        },
                        initialRepoUrl = entry.arguments
                            ?.getString("repoUrl")
                    )
                    }
                }
                composable(
                    "repositories",
                    enterTransition = tabEnterSpec, exitTransition = tabExitSpec,
                    popEnterTransition = tabPopEnterSpec, popExitTransition = tabPopExitSpec
                ) {
                    PhoneAdaptiveScope(isTv) {
                    com.xanyme.app.ui.screens.RepositoriesScreen(
                        isTv = isTv,
                        db = db,
                        onOpenRepo = { repo ->
                            navController.navigate(
                                "sources?repo=" + repo.name
                            )
                        },
                        onBack = { navController.popBackStack() },
                        onOpenCustomRepo = { url ->
                            navController.navigate(
                                "sources?repoUrl=" +
                                    android.net.Uri.encode(url)
                            )
                        }
                    )
                    }
                }
                composable(
                    "diagnostics",
                    enterTransition = tabEnterSpec, exitTransition = tabExitSpec,
                    popEnterTransition = tabPopEnterSpec, popExitTransition = tabPopExitSpec
                ) {
                    com.xanyme.app.ui.screens.DiagnosticsScreen(
                        isTv = isTv,
                        db = db,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(
                    "source/{sourceId}",
                    arguments = listOf(navArgument("sourceId") { type = NavType.LongType }),
                    enterTransition = tabEnterSpec, exitTransition = tabExitSpec,
                    popEnterTransition = tabPopEnterSpec, popExitTransition = tabPopExitSpec
                ) { entry ->
                    val sourceId = entry.arguments?.getLong("sourceId") ?: 0L
                    PhoneAdaptiveScope(isTv) {
                    com.xanyme.app.ui.screens.SourceBrowseScreen(
                        sourceId = sourceId,
                        isTv = isTv,
                        db = db,
                        onOpenShow = { token -> openSourceDetails(token) },
                        onPlaySession = { t, ep -> navController.navigate("playerx/$t/$ep") },
                        onBack = { navController.popBackStack() },
                        onOpenSources = { openSourcesPlain() }
                    )
                    }
                }
                composable(
                    "sdetails/{token}",
                    arguments = listOf(navArgument("token") { type = NavType.StringType }),
                    enterTransition = drillEnterSpec, exitTransition = drillExitSpec,
                    popEnterTransition = drillPopEnterSpec, popExitTransition = drillPopExitSpec
                ) { entry ->
                    val token = entry.arguments?.getString("token") ?: ""
                    com.xanyme.app.ui.screens.SourceDetailsScreen(
                        token = token,
                        isTv = isTv,
                        db = db,
                        onPlaySession = { t, ep -> navController.navigate("playerx/$t/$ep") },
                        onBack = { navController.popBackStack() },
                        onOpenSources = { openSourcesPlain() },
                        onOpenDetails = { id ->
                            openDetails(id)
                        }
                    )
                }
                composable(
                    "details/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.IntType }),
                    enterTransition = drillEnterSpec, exitTransition = drillExitSpec,
                    popEnterTransition = drillPopEnterSpec, popExitTransition = drillPopExitSpec
                ) { entry ->
                    val id = entry.arguments?.getInt("id") ?: 0
                    DetailsScreen(
                        isTv = isTv,
                        mediaId = id,
                        db = db,
                        onPlay = { ep -> guardedPlay("player/$id/$ep") },
                        onPlaySession = { token, ep -> navController.navigate("playerx/$token/$ep") },
                        onOpenDetails = { other -> openDetails(other) },
                        onBack = { navController.popBackStack() },
                        onOpenSources = { openSourcesPlain() },
                        onBrowseGenre = { genre ->
                            // A Details Overview genre chip
                            // (1.17.0) opens Browse filtered to
                            // that genre — the same navigation
                            // Home's onBrowseGenre performs.
                            navController.navigate(
                                "browse?genre=${android.net.Uri.encode(genre)}"
                            )
                        }
                    )
                }
                composable(
                    "player/{id}/{episode}?sourceId={sourceId}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.IntType },
                        navArgument("episode") { type = NavType.IntType },
                        navArgument("sourceId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    ),
                    enterTransition = playerEnterSpec, exitTransition = tabExitSpec,
                    popEnterTransition = playerEnterSpec, popExitTransition = tabPopExitSpec
                ) { entry ->
                    val id = entry.arguments?.getInt("id") ?: 0
                    val ep = entry.arguments?.getInt("episode") ?: 1
                    val sourceId = entry.arguments?.getString("sourceId")
                    PlayerScreen(
                        mediaId = id,
                        episode = ep,
                        sourceId = sourceId,
                        db = db,
                        onBack = { navController.popBackStack() },
                        onOpenSources = { openSourcesPlain() },
                        onOpenDiagnostics = { navController.navigate("diagnostics") },
                        onPlayEpisode = { nextEp ->
                            val route = if (sourceId != null) {
                                "player/$id/$nextEp?sourceId=$sourceId"
                            } else {
                                "player/$id/$nextEp"
                            }
                            navController.navigate(route) {
                                popUpTo("player/$id/$ep") { inclusive = true }
                            }
                        }
                    )
                }
                composable(
                    "playerx/{token}/{episode}",
                    arguments = listOf(
                        navArgument("token") { type = NavType.StringType },
                        navArgument("episode") { type = NavType.IntType }
                    ),
                    enterTransition = playerEnterSpec, exitTransition = tabExitSpec,
                    popEnterTransition = playerEnterSpec, popExitTransition = tabPopExitSpec
                ) { entry ->
                    val token = entry.arguments?.getString("token") ?: ""
                    val ep = entry.arguments?.getInt("episode") ?: 1
                    com.xanyme.app.ui.screens.SessionPlayerScreen(
                        token = token,
                        episodeNumber = ep,
                        db = db,
                        onBack = { navController.popBackStack() },
                        onOpenSources = { openSourcesPlain() },
                        onOpenDiagnostics = { navController.navigate("diagnostics") },
                        onPlayEpisode = { t, nextEp ->
                            navController.navigate("playerx/$t/$nextEp") {
                                popUpTo("playerx/$token/$ep") { inclusive = true }
                            }
                        }
                    )
                }
                composable(
                    "playerlocal/{token}",
                    arguments = listOf(
                        navArgument("token") { type = NavType.StringType }
                    ),
                    enterTransition = playerEnterSpec, exitTransition = tabExitSpec,
                    popEnterTransition = playerEnterSpec, popExitTransition = tabPopExitSpec
                ) { entry ->
                    val token = entry.arguments?.getString("token") ?: ""
                    // Local playback (1.16.0, Downloads): the
                    // Downloads screen's Play hands the player a
                    // LocalPlaybackRequest by token; this route
                    // carries the same callback wiring as the
                    // session player above (playerx), with the
                    // token as the only argument — the screen
                    // switches episodes inside the one request.
                    com.xanyme.app.ui.screens.LocalPlayerScreen(
                        token = token,
                        db = db,
                        onBack = { navController.popBackStack() },
                        onOpenSources = { openSourcesPlain() },
                        onOpenDiagnostics = { navController.navigate("diagnostics") },
                        onPlayEpisode = { t, nextEp ->
                            navController.navigate("playerlocal/$t") {
                                popUpTo("playerlocal/$token") { inclusive = true }
                            }
                        }
                    )
                }
            }
            } // DrillTransitionGate
            } // opaque root Box (1.22.72)
            }
            }
        }
        // The phone top bar (1.11.0): an overlay INSIDE the root
        // Box, composed AFTER the Scaffold so it draws above the
        // content — the phone wordmark bar (see PhoneTopBar).
        // Phone-only by construction: the gate is !isTv plus the
        // pure phoneBarVisible rule, so TV composition is
        // byte-identical to before.
        // 1.22.0: PhoneTopBar overlay REMOVED on phone — pack
        // screens carry their own headers (Home hero brand row,
        // ScreenTitle elsewhere). This was the XANYME-over-
        // search-pill overlap. TV never composed it.
        // The FLOATING phone nav bar (1.18.1, owner:
        // "Nav bar on phone floating bar on mobile" +
        // frosted/blurred): detached from every edge —
        // side margins, lifted off the bottom, fully
        // rounded — floating over content that scrolls
        // under its glass. Liquid tier blurs the backdrop
        // for real; frosted tier is translucent gradient +
        // bright border. Same doors as before.
        if (!isTv && !isPlayer && !isDetails) {
            // 1.18.4 (owner pick, option B): icons only, the
            // label shows on the SELECTED door only — selected
            // is a white pill with icon+label, the rest are
            // quiet icons. Soft fully-rounded floating frosted
            // bar; the pill morphs between doors on the spring
            // (animated cell weight), frosted tier a short
            // tween. TV rail unchanged.
            val selectedRoute = when {
                onTabs -> selectedTab
                currentRouteBase == "sources" ||
                    currentRouteBase == "repositories" -> "installed"
                else -> currentRouteBase
            }
            val selectedIndex = BOTTOM_NAV.indexOfFirst {
                it.route == selectedRoute
            }
            // Pill clock scoped to the bar composable:
            // reading it here recomposed the WHOLE app
            // every spring frame (fresh review P0).
            PhoneNavPillBar(
                modifier = Modifier.align(
                    Alignment.BottomCenter
                ),
                selectedIndex = selectedIndex,
                tabKind = tabKind,
                glassTier = glassTier,
                hazeState = hazeState,
                onNavigate = { navigateTab(it) }
            )
        }
        // Update-available sheet over the tabs only.
        val updateRelease =
            com.xanyme.app.ui.components.UpdatePrompt.release
        if (updateRelease != null && onTabs &&
            !isPlayer && !isDetails
        ) {
            com.xanyme.app.ui.components
                .UpdateAvailableSheet(
                    isTv = isTv,
                    currentVersion = com.xanyme.app.data
                        .UpdateNotice
                        .currentVersion(context),
                    release = updateRelease,
                    onLater = {
                        com.xanyme.app.data.UpdateNotice
                            .snooze(
                                context,
                                updateRelease.version
                            )
                        com.xanyme.app.ui.components
                            .UpdatePrompt.hide()
                    },
                    onSkip = {
                        com.xanyme.app.data.UpdateNotice
                            .dismiss(
                                context,
                                updateRelease.version
                            )
                        com.xanyme.app.ui.components
                            .UpdatePrompt.hide()
                    }
                )
        }
    }
}

/**
 * The phone top bar (1.11.0, mobile-pass DESIGN.md M1): 56dp,
 * full width, floating over the content under a black scrim
 * gradient (0.55 → 0) so it reads over Home's hero art and the
 * plain tab screens alike. The wordmark sits at the left.
 * (Its old right-side Settings gear was removed in 1.18.3 —
 * Settings lives in the six-door nav, one door only.)
 */
@Composable
private fun PhoneTopBar() {
    // Round 1: the wordmark clears the status bar. The scrim
    // still runs edge-to-edge (behind the status bar too), but
    // the 56dp row itself starts below the status-bar inset —
    // before, the row sat at the window's top edge and the
    // wordmark shared its line with the status icons.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(
                        // Light theme: pale scrim, not a
                        // black band over a light page.
                        if (com.xanyme.app.ui.theme.AppearanceStore.darkActive) {
                            androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f)
                        } else {
                            androidx.compose.ui.graphics.Color.White.copy(alpha = 0.55f)
                        },
                        androidx.compose.ui.graphics.Color.Transparent
                    )
                )
            )
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "XANYME",
            color = com.xanyme.app.ui.theme.TextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.5.sp,
            modifier = Modifier.padding(start = 16.dp)
        )
        // No Settings gear here (1.18.3, owner): Settings
        // is a door in the six-door nav — the top-corner
        // gear was a duplicate. The nav is the one door.
    }
    }
}


/**
 * The TV shell gate (1.15.0): on TV the whole NavHost sits
 * inside [com.xanyme.app.ui.tv.TvShell] (left rail overlay,
 * content inset, LocalTvScale, shell Back rules); on the phone
 * the content composes directly, exactly as shipped. The old
 * TV TopBar and its TopNavItem pills are deleted with the
 * 1.14.0 frame — no TV route carries a top bar in 1.15.0
 * (spec correction C-B14).
 */
@Composable
private fun TvShellOrPlain(
    isTv: Boolean,
    currentRoute: String,
    stageActive: Boolean = false,
    selectedRoute: String = currentRoute,
    transitioning: Boolean = false,
    onNavigate: (String) -> Unit,
    content: @Composable () -> Unit
) {
    if (isTv) {
        com.xanyme.app.ui.tv.TvShell(
            currentRoute = currentRoute,
            stageActive = stageActive,
            selectedRoute = selectedRoute,
            transitioning = transitioning,
            onNavigate = onNavigate,
            content = content
        )
    } else {
        content()
    }
}

/**
 * Phone floating nav pill bar, extracted so the pill
 * spring clock recomposes only this bar — never the
 * whole app composition (1.22.73 fresh review P0).
 */
@Composable
private fun PhoneNavPillBar(
    modifier: Modifier,
    selectedIndex: Int,
    tabKind: com.xanyme.app.ui.theme.TabTransitionKind,
    glassTier: com.xanyme.app.ui.components.NavGlassTier,
    hazeState: dev.chrisbanes.haze.HazeState?,
    onNavigate: (String) -> Unit
) {
    val ad = rememberPhoneAdaptive()
    // Nav style (Patch F4): Floating glass is the
    // shipped detached bar; Solid bar attaches to
    // the bottom edge, full width, opaque surface,
    // same six doors and selected pill.
    val solidNav =
        com.xanyme.app.ui.theme.AppearanceStore.navStyle ==
            com.xanyme.app.ui.theme.AppearanceStore.NAV_SOLID
    val barShape = if (solidNav) {
        androidx.compose.foundation.shape.RoundedCornerShape(
            topStart = 18.dp, topEnd = 18.dp
        )
    } else {
        androidx.compose.foundation.shape.RoundedCornerShape(
            if (ad.compact) 26.dp else 30.dp
        )
    }
    // Label font capped like the adaptive screens
    // (the bar sits outside their scope): a huge
    // system font must not burst the pill.
    val navLabelSp = (if (ad.compact) 11f else 12f) *
        ad.cappedFontScale / ad.fontScale.coerceAtLeast(0.01f)
    // Pill on the SAME clock as the page switch
    // (1.22.72): one Animatable drives a share
    // vector between selections on the curtain/
    // veil duration; weights are solved from the
    // shares so their sum is conserved tab-to-tab
    // (the old per-cell springs wandered and
    // squeezed labels). Interruption captures the
    // current shares and retargets from them — no
    // snap. Off is instant; Reduced rides the veil
    // clock so the mode is felt in the bar too.
    // Pill morph state in a plain holder, retargeted
    // SYNCHRONOUSLY in composition (the TabStage
    // pattern): capture + clock restart must land in
    // the tap's own frame. Doing it in an effect
    // painted one frame at the destination (clock
    // still 1, new index) and then snapped back.
    // Capture interpolates toward the tab the pill
    // was ALREADY heading to (pill.target), never
    // toward the new tap — at rest that returned
    // the destination itself and the morph was dead
    // (fresh-review P0).
    val pill = remember {
        object {
            var from: List<Float> =
                BOTTOM_NAV.mapIndexed { i, _ ->
                    if (i == selectedIndex) 1f else 0f
                }
            var target: Int = selectedIndex
            var clock =
                androidx.compose.animation.core
                    .Animatable(1f)
            var begun: Boolean = false
        }
    }
    remember(selectedIndex, tabKind) {
        if (!pill.begun) {
            pill.begun = true
        } else {
            pill.from = MotionPolicy.pillCapture(
                pill.from, pill.target, pill.clock.value
            )
            pill.target = selectedIndex
            pill.clock =
                androidx.compose.animation.core.Animatable(
                    if (MotionPolicy.planDurationMs(
                            tabKind
                        ) == 0
                    ) {
                        1f
                    } else {
                        0f
                    }
                )
        }
        selectedIndex to tabKind
    }
    androidx.compose.runtime.LaunchedEffect(
        selectedIndex, tabKind
    ) {
        // Premium Spring: pill rides a spring on
        // the curtain clock family (stretch +
        // settle, label gated by share as before);
        // Reduced rides the veil tween; Off instant.
        when (tabKind) {
            com.xanyme.app.ui.theme
                .TabTransitionKind.Curtain ->
                pill.clock.animateTo(
                    1f,
                    androidx.compose.animation.core
                        .spring(
                            dampingRatio = 0.86f,
                            stiffness = 400f
                        )
                )
            com.xanyme.app.ui.theme
                .TabTransitionKind.Veil ->
                pill.clock.animateTo(
                    1f,
                    androidx.compose.animation.core
                        .tween(
                            MotionPolicy.VEIL_MS,
                            easing = com.xanyme.app
                                .ui.theme.XMotion
                                .Decelerate
                        )
                )
            com.xanyme.app.ui.theme
                .TabTransitionKind.Instant -> Unit
        }
    }
    val pillShares = MotionPolicy.pillShares(
        pill.from, pill.target, pill.clock.value
    )
    val pillWeights = MotionPolicy.pillWeights(pillShares)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (solidNav) {
                    Modifier
                } else {
                    Modifier.padding(
                        horizontal = ad.navSideMargin
                    )
                }
            )
            .navigationBarsPadding()
            .then(
                if (solidNav) {
                    Modifier
                } else {
                    Modifier.padding(
                        bottom = ad.navBottomMargin
                    )
                }
            )
            .shadow(18.dp, barShape)
            .then(
                if (solidNav) {
                    Modifier
                        .clip(barShape)
                        .background(
                            com.xanyme.app.ui.theme
                                .SurfaceDark
                        )
                        .border(
                            1.dp,
                            com.xanyme.app.ui.theme
                                .DividerDark,
                            barShape
                        )
                } else {
                    // No glass freeze during a switch:
                    // swapping blur -> flat fill at tap
                    // and back at settle popped at both
                    // ends (fresh review). Liquid tier
                    // is strong-device only; it blurs
                    // the curtain backdrop live.
                    Modifier.navGlass(
                        glassTier, hazeState, barShape
                    )
                }
            )
            .height(ad.navHeight)
            .padding(
                horizontal = if (ad.compact) 5.dp else 6.dp,
                vertical = if (ad.compact) 5.dp else 6.dp
            )
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for ((index, item) in BOTTOM_NAV.withIndex()) {
                val selected = index == selectedIndex
                // Patch D nav pill: spring on EVERY
                // Weight, label, colour and icon
                // scale all read the one pill share
                // (same clock as the curtain/veil).
                // Label alpha only rises once the
                // cell is wide enough — softWrap off,
                // clip, never an ellipsis.
                val share = pillShares.getOrElse(index) { 0f }
                // Nav labels Always (Aperture customization):
                // every door labelled, equal cells; selected
                // pill colour still rides the share.
                val labelsAlways =
                    com.xanyme.app.ui.theme.AppearanceStore
                        .navLabelMode ==
                        com.xanyme.app.ui.theme.AppearanceStore
                            .NAV_LABEL_ALWAYS
                val cellWeight = if (labelsAlways) {
                    1f
                } else {
                    pillWeights.getOrElse(index) { 1f }
                }
                val labelAlpha = if (labelsAlways) {
                    1f
                } else {
                    MotionPolicy.pillLabelAlpha(share)
                }
                val pillColor = com.xanyme.app.ui.theme
                    .AccentStore.current.color
                    .copy(alpha = share)
                val pillTextColor =
                    androidx.compose.ui.graphics.lerp(
                        com.xanyme.app.ui.theme.TextPrimary
                            .copy(alpha = 0.78f),
                        com.xanyme.app.ui.theme
                            .AccentStore.onColor,
                        share
                    )
                val iconScale = if (
                    com.xanyme.app.ui.theme.XMotion.isOn
                ) {
                    1f + 0.12f * share
                } else {
                    1f
                }
                Row(
                    modifier = Modifier
                        .weight(cellWeight)
                        .fillMaxSize()
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(
                            if (ad.compact) 21.dp else 24.dp
                        ))
                        .background(pillColor)
                        .androidxClickable {
                            onNavigate(item.route)
                        },
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        item.icon,
                        contentDescription = item.label,
                        tint = pillTextColor,
                        modifier = Modifier
                            .size(if (ad.compact) 20.dp else 22.dp)
                            .androidxScale(iconScale)
                    )
                    if (labelAlpha > 0.01f) {
                        Text(
                            item.label,
                            fontSize = navLabelSp.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
                            fontWeight = FontWeight.Bold,
                            color = pillTextColor,
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .androidxAlpha(labelAlpha)
                        )
                    }
                }
            }
        }
}
}
