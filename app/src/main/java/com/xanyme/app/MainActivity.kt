package com.xanyme.app

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Source
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import kotlinx.coroutines.launch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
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
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.flow.firstOrNull
import com.xanyme.app.ui.screens.BrowseScreen
import com.xanyme.app.ui.screens.DetailsScreen
import com.xanyme.app.ui.screens.HomeScreen
import com.xanyme.app.ui.screens.LibraryScreen
import com.xanyme.app.ui.screens.PlayerScreen
import com.xanyme.app.ui.screens.ScheduleScreen
import com.xanyme.app.ui.screens.SearchScreen
import com.xanyme.app.ui.screens.SettingsScreen
import com.xanyme.app.ui.screens.SourcesScreen
import com.xanyme.app.ui.components.tvFocus
import com.xanyme.app.ui.theme.XanymeTheme

fun Context.isTv(): Boolean {
    val uiMode = (getSystemService(Context.UI_MODE_SERVICE) as UiModeManager).currentModeType
    return uiMode == Configuration.UI_MODE_TYPE_TELEVISION
}

data class NavItem(val route: String, val label: String, val icon: ImageVector)

val BOTTOM_NAV = listOf(
    NavItem("home", "Home", Icons.Filled.Home),
    NavItem("browse", "Browse", Icons.Filled.PlayArrow),
    NavItem("search", "Search", Icons.Filled.Search),
    NavItem("library", "Library", Icons.Filled.LibraryBooks),
    // "Sources" in the nav is the USE-side Installed Sources page
    // (1.1.9, Aniyomi's arrangement); the management screen keeps
    // its own "sources" route, reached from that page.
    NavItem("installed", "Sources", Icons.Filled.Source)
)
val TOP_NAV = BOTTOM_NAV + NavItem("settings", "Settings", Icons.Filled.AccountCircle)

/**
 * The route bases the phone top bar covers (1.11.0): the
 * phone's tab screens. Before 1.11.0 the phone had NO way to
 * open Settings at all — the settings destination existed but
 * only the TV TopBar navigated to it. The bar below carries
 * the Settings gear, so it shows on exactly these routes and
 * nowhere else: Settings itself, Diagnostics, Schedule, the
 * source pages, the player and the details screens keep their
 * own chrome.
 */
internal val PHONE_BAR_ROUTES = setOf("home", "browse", "search", "library", "sources", "installed")

/**
 * The phone top bar's visibility rule (1.11.0), kept pure so
 * the contract test can pin it without composing the app:
 * a covered tab route, and never over the player or a details
 * screen. The call sites additionally gate on !isTv — TV keeps
 * its TopBar and never composes this bar.
 */
internal fun phoneBarVisible(routeBase: String, isPlayer: Boolean, isDetails: Boolean): Boolean =
    !isPlayer && !isDetails && routeBase in PHONE_BAR_ROUTES

class MainActivity : ComponentActivity() {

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Host API for runtime-loaded extensions: gives every extension
        // APK a shared OkHttp client through NetworkHelper.
        eu.kanade.tachiyomi.network.NetworkHelper.init(this)
        // Images (covers, banners, backdrops) fetch through the same
        // shared client (1.1.4) — same DNS-over-HTTPS resolver, same
        // cookies — instead of Coil's own default HTTP stack.
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(this)
                .callFactory(eu.kanade.tachiyomi.network.NetworkHelper.get().client)
                .build()
        )
        // The Injekt registry (Step 0): extensions fetch Application,
        // NetworkHelper, Json and ProtoBuf through it at their first
        // real work, so it must be populated before any source runs.
        com.xanyme.app.di.initInjekt(application)
        val db = AppDatabase.get(this)
        // Load any extension APKs already in private storage, so they are
        // usable right after the app starts (no reinstall needed), then
        // prove each one with the Step 1b self-test (a real catalogue
        // call) so "installed" always means "working" — failures keep
        // their real reason in SourceHealth / LoadedExtensions.loadErrors.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val installed = com.xanyme.app.data.ExtensionLoader.loadAllInstalled(this@MainActivity)
            for (ext in installed) {
                com.xanyme.app.data.LoadedExtensions.register(ext.sources, ext.pkg)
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
            for (source in com.xanyme.app.data.LoadedExtensions.all()) {
                runCatching { com.xanyme.app.data.SourceHealth.selfTest(source, db) }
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
        setContent {
            XanymeTheme(
                darkTheme = true,
                accent = com.xanyme.app.ui.theme.AccentStore.current.color
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    XanymeApp(db)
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

@Composable
fun XanymeApp(db: AppDatabase) {
    val context = LocalContext.current
    val isTv = remember { context.isTv() }
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: "home"
    // The pattern for routes with optional arguments (sources'
    // highlight flag) — nav selected-state compares against this.
    val currentRouteBase = currentRoute.substringBefore('?')
    val isPlayer = currentRoute.startsWith("player")
    val isDetails = currentRoute.startsWith("details") || currentRoute.startsWith("sdetails")

    // No-source routing (1.1.1): any play attempt with no WORKING
    // source lands on Sources with its start-here guidance visible,
    // never on a bare player error.
    fun openSourcesGuided() {
        navController.navigate("sources?highlight=true") { launchSingleTop = true }
    }

    fun guardedPlay(route: String) {
        if (com.xanyme.app.data.SourceHealth.hasWorkingSource()) {
            navController.navigate(route)
        } else {
            openSourcesGuided()
        }
    }

    // Full Bleed at the ROOT (1.2.0, hygiene item 9): on TV Home,
    // the hero backdrop is composed HERE — a sibling beneath the
    // whole Scaffold, sized by the screen itself — so the art
    // fills the entire screen: behind the top nav and behind the
    // content rows. Pre-1.2.0 the backdrop lived inside
    // HomeScreen's content box, bounded by the Scaffold's content
    // padding (the art stopped at the content area; the nav band
    // stayed black) — the parent-bounded shape behind the owner's
    // repeated "No bleed full". The pixel gate in
    // HeroBackdropProofTest now samples this exact root structure.
    //
    // Haze (1.14.0, spec §2.2): ONE shared HazeState, remembered
    // here at the Activity root. The FullBleedBackdrop root Box
    // below is marked as the haze source (source marking only,
    // no glass); TvNavBar is the only file that applies
    // hazeEffect. The state is provided to the tree through
    // LocalHazeState (Xreader's shape); a composition without a
    // provider (the gates' direct compositions) gets null and
    // the nav renders its plain translucent pane.
    val hazeState = remember { dev.chrisbanes.haze.HazeState() }
    val onHomeTv = isTv && currentRouteBase == "home"
    androidx.compose.runtime.CompositionLocalProvider(
        com.xanyme.app.ui.components.LocalHazeState provides hazeState
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.xanyme.app.ui.theme.BackgroundDark)
    ) {
        if (onHomeTv) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(hazeState)
            ) {
                com.xanyme.app.ui.screens.FullBleedBackdrop(
                    media = com.xanyme.app.ui.components.HomeBackdropState.media
                )
            }
        }
        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            topBar = {
            // 1.14.0 (spec §2.4): on the TV Home route the Scaffold
            // renders NO topBar — the pack nav composed inside
            // Home itself (band 1) IS the nav, and the Home column
            // owns the full W x H canvas from y=0. Every other TV
            // route keeps the shipped 72dp TopBar exactly.
            if (isTv && !isPlayer && !onHomeTv) {
                TopBar(
                    currentRoute = currentRouteBase,
                    onNavigate = { route ->
                        navController.navigate(route) {
                            popUpTo("home") { inclusive = false }
                            launchSingleTop = true
                        }
                    },
                    // The bright-art veil signal (post-1.3.0):
                    // only while the Home backdrop is on screen —
                    // every other screen keeps the shipped 0.35
                    // peak exactly.
                    veilTarget = if (onHomeTv) {
                        com.xanyme.app.ui.components.HomeBackdropState.veilTarget
                    } else {
                        0f
                    }
                )
            }
        },
        bottomBar = {
            if (!isTv && !isPlayer && !isDetails) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    for (item in BOTTOM_NAV) {
                        val selected = currentRouteBase == item.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo("home") { inclusive = false }
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label) }
                        )
                    }
                }
            }
        }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // On TV Home the content paints NO background
                    // of its own — the root backdrop layer shows
                    // through (1.2.0, item 9). Everywhere else the
                    // theme background stands as before.
                    .then(
                        if (onHomeTv) {
                            Modifier
                        } else {
                            Modifier.background(MaterialTheme.colorScheme.background)
                        }
                    )
                    // 1.14.0 (spec §2.4): on the TV Home route the
                    // content takes NO top padding — the pack nav
                    // is band 1 of Home's own column, and the
                    // separation ruling is satisfied by
                    // construction (the hero is band 2 and can
                    // never enter band 1). Every other route keeps
                    // the shipped reservation (1.13.3's separation:
                    // the bar's reservation is exactly its own
                    // measured height). The root backdrop still
                    // fills the whole screen behind the band
                    // (1.2.0 stands).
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
                        top = if (onHomeTv) 0.dp else padding.calculateTopPadding(),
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
                    .then(
                        if (!isTv && phoneBarVisible(currentRouteBase, isPlayer, isDetails) &&
                            currentRouteBase != "home"
                        ) {
                            Modifier.padding(top = 56.dp)
                        } else {
                            Modifier
                        }
                    )
            ) {
            NavHost(navController = navController, startDestination = "home") {
                composable("home") {
                    HomeScreen(
                        isTv = isTv,
                        db = db,
                        onOpenDetails = { id ->
                            com.xanyme.app.ui.components.TvFocusMemory.lastDetailsId = id
                            navController.navigate("details/$id")
                        },
                        onPlay = { id, ep -> guardedPlay("player/$id/$ep") },
                        onOpenDiagnostics = { navController.navigate("diagnostics") },
                        // 1.14.0 (spec §2.1): the pack nav's route
                        // identity + its navigate lambda (the same
                        // shape as the TopBar's, above).
                        selectedRoute = currentRouteBase,
                        onNavigate = { route ->
                            navController.navigate(route) {
                                popUpTo("home") { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        onBrowseGenre = { genre ->
                            // A hero genre chip (1.1.5) opens Browse
                            // filtered to that genre; "All" opens it
                            // unfiltered.
                            if (genre == null) {
                                navController.navigate("browse") {
                                    popUpTo("home") { inclusive = false }
                                    launchSingleTop = true
                                }
                            } else {
                                navController.navigate(
                                    "browse?genre=${android.net.Uri.encode(genre)}"
                                )
                            }
                        }
                    )
                }
                composable(
                    "browse?genre={genre}",
                    arguments = listOf(navArgument("genre") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    })
                ) { entry ->
                    BrowseScreen(
                        isTv = isTv,
                        initialGenre = entry.arguments?.getString("genre"),
                        onOpenDetails = { id ->
                            com.xanyme.app.ui.components.TvFocusMemory.lastDetailsId = id
                            navController.navigate("details/$id")
                        }
                    )
                }
                composable("search") {
                    SearchScreen(
                        isTv = isTv,
                        db = db,
                        onOpenDetails = { id ->
                            com.xanyme.app.ui.components.TvFocusMemory.lastDetailsId = id
                            navController.navigate("details/$id")
                        },
                        onOpenSourceShow = { token -> navController.navigate("sdetails/$token") }
                    )
                }
                composable("library") {
                    LibraryScreen(
                        isTv = isTv,
                        db = db,
                        onOpenDetails = { id ->
                            com.xanyme.app.ui.components.TvFocusMemory.lastDetailsId = id
                            navController.navigate("details/$id")
                        },
                        onPlay = { id, ep -> guardedPlay("player/$id/$ep") },
                        onBrowse = {
                            navController.navigate("browse") {
                                popUpTo("home") { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        onOpenSourceShow = { token -> navController.navigate("sdetails/$token") },
                        onOpenSchedule = { navController.navigate("schedule") }
                    )
                }
                composable("schedule") {
                    ScheduleScreen(
                        isTv = isTv,
                        db = db,
                        onBack = { navController.popBackStack() },
                        onOpenDetails = { media ->
                            com.xanyme.app.ui.components.TvFocusMemory.lastDetailsId = media.id
                            navController.navigate("details/${media.id}")
                        }
                    )
                }
                composable("installed") {
                    com.xanyme.app.ui.screens.InstalledSourcesScreen(
                        isTv = isTv,
                        db = db,
                        onOpenSourcePage = { sourceId -> navController.navigate("source/$sourceId") },
                        onManageSources = { navController.navigate("sources") }
                    )
                }
                composable(
                    "sources?highlight={highlight}",
                    arguments = listOf(navArgument("highlight") {
                        type = NavType.BoolType
                        defaultValue = false
                    })
                ) { entry ->
                    SourcesScreen(
                        isTv = isTv,
                        db = db,
                        onOpenSourcePage = { sourceId -> navController.navigate("source/$sourceId") },
                        highlightGuidance = entry.arguments?.getBoolean("highlight") ?: false
                    )
                }
                composable("settings") {
                    SettingsScreen(
                        isTv = isTv,
                        onOpenDiagnostics = { navController.navigate("diagnostics") }
                    )
                }
                composable("diagnostics") {
                    com.xanyme.app.ui.screens.DiagnosticsScreen(
                        isTv = isTv,
                        db = db,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(
                    "source/{sourceId}",
                    arguments = listOf(navArgument("sourceId") { type = NavType.LongType })
                ) { entry ->
                    val sourceId = entry.arguments?.getLong("sourceId") ?: 0L
                    com.xanyme.app.ui.screens.SourceBrowseScreen(
                        sourceId = sourceId,
                        isTv = isTv,
                        db = db,
                        onOpenShow = { token -> navController.navigate("sdetails/$token") },
                        onPlaySession = { t, ep -> navController.navigate("playerx/$t/$ep") },
                        onBack = { navController.popBackStack() },
                        onOpenSources = { openSourcesGuided() }
                    )
                }
                composable(
                    "sdetails/{token}",
                    arguments = listOf(navArgument("token") { type = NavType.StringType })
                ) { entry ->
                    val token = entry.arguments?.getString("token") ?: ""
                    com.xanyme.app.ui.screens.SourceDetailsScreen(
                        token = token,
                        isTv = isTv,
                        db = db,
                        onPlaySession = { t, ep -> navController.navigate("playerx/$t/$ep") },
                        onBack = { navController.popBackStack() },
                        onOpenSources = { openSourcesGuided() },
                        onOpenDetails = { id ->
                            com.xanyme.app.ui.components.TvFocusMemory.lastDetailsId = id
                            navController.navigate("details/$id")
                        }
                    )
                }
                composable(
                    "details/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.IntType })
                ) { entry ->
                    val id = entry.arguments?.getInt("id") ?: 0
                    DetailsScreen(
                        isTv = isTv,
                        mediaId = id,
                        db = db,
                        onPlay = { ep -> guardedPlay("player/$id/$ep") },
                        onPlaySession = { token, ep -> navController.navigate("playerx/$token/$ep") },
                        onOpenDetails = { other -> navController.navigate("details/$other") },
                        onBack = { navController.popBackStack() },
                        onOpenSources = { openSourcesGuided() }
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
                    )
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
                        onOpenSources = { openSourcesGuided() },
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
                    )
                ) { entry ->
                    val token = entry.arguments?.getString("token") ?: ""
                    val ep = entry.arguments?.getInt("episode") ?: 1
                    com.xanyme.app.ui.screens.SessionPlayerScreen(
                        token = token,
                        episodeNumber = ep,
                        db = db,
                        onBack = { navController.popBackStack() },
                        onOpenSources = { openSourcesGuided() },
                        onOpenDiagnostics = { navController.navigate("diagnostics") },
                        onPlayEpisode = { t, nextEp ->
                            navController.navigate("playerx/$t/$nextEp") {
                                popUpTo("playerx/$token/$ep") { inclusive = true }
                            }
                        }
                    )
                }
            }
            }
        }
        // The phone top bar (1.11.0): an overlay INSIDE the root
        // Box, composed AFTER the Scaffold so it draws above the
        // content — the phone's Settings door (see PhoneTopBar).
        // Phone-only by construction: the gate is !isTv plus the
        // pure phoneBarVisible rule, so TV composition is
        // byte-identical to before.
        if (!isTv && phoneBarVisible(currentRouteBase, isPlayer, isDetails)) {
            PhoneTopBar(
                onOpenSettings = {
                    navController.navigate("settings") { launchSingleTop = true }
                }
            )
        }
    }
    }
}

/**
 * The phone top bar (1.11.0, mobile-pass DESIGN.md M1): 56dp,
 * full width, floating over the content under a black scrim
 * gradient (0.55 → 0) so it reads over Home's hero art and the
 * plain tab screens alike. The wordmark sits at the left; the
 * gear at the right is the phone's Settings door — one tap to
 * the settings destination that, before 1.11.0, nothing on the
 * phone navigated to.
 */
@Composable
private fun PhoneTopBar(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(
                        androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f),
                        androidx.compose.ui.graphics.Color.Transparent
                    )
                )
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "XANYME",
            color = androidx.compose.ui.graphics.Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.5.sp,
            modifier = Modifier.padding(start = 16.dp)
        )
        Box(modifier = Modifier.weight(1f))
        IconButton(
            onClick = onOpenSettings,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                Icons.Filled.Settings,
                contentDescription = "Settings",
                tint = androidx.compose.ui.graphics.Color.White
            )
        }
    }
}

/**
 * One TV top-nav entry: a pill that fills with the accent colour and
 * grows when the D-pad focus lands on it, so the viewer can always
 * see where they are. The current screen's label stays accent-tinted.
 */
@Composable
private fun TopNavItem(label: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .padding(horizontal = 6.dp)
            .onFocusChanged { state -> focused = state.isFocused || state.hasFocus }
            .graphicsLayer {
                if (focused) {
                    scaleX = 1.08f
                    scaleY = 1.08f
                }
            }
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
            .background(if (focused) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = when {
                focused -> MaterialTheme.colorScheme.onPrimary
                selected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun TopBar(currentRoute: String, onNavigate: (String) -> Unit, veilTarget: Float = 0f) {
    // The gradient's peak follows the hero's bright-art veil
    // (post-1.3.0): 0.35 at veil 0 — the value the 1.2.1 survival
    // gate proved — rising to 0.65 at full veil so the nav band
    // keeps its near-black read when the backdrop art is bright.
    // Animated on the backdrop's own 400 ms tween so the bar and
    // the veil strengthen in step. Off Home (or on dark art) the
    // peak is the shipped 0.35, unchanged.
    val veil by androidx.compose.animation.core.animateFloatAsState(
        targetValue = veilTarget,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 400),
        label = "topBarVeil"
    )
    val peak = com.xanyme.app.ui.components.BackdropVeil.topBarPeakFor(veil)
    // THE LIQUID-GLASS FINISH (1.13.3 — the owner's word:
    // "Just use nav bar liquid glass", with his nuance that
    // the bar's elements stand on the glass as SEPARATE
    // components). The bar stays in its own separated 72dp
    // band (1.13.3's separation — the glass is the band's
    // finish, never a merge with the hero below), and its
    // composition is unchanged: the wordmark, each TopNavItem
    // pill (the selected tab its own accent piece) and the
    // two icon buttons stand on the pane as distinct pieces.
    // Only the pane's finish changes:
    //  - the veil-following black ramp stays as the TOP of
    //    the pane — it is the bar's legibility logic (the
    //    near-black read over bright art the gates prove),
    //    at the labels' height it is exactly the shipped
    //    gradient's strength;
    //  - low in the pane, where no label sits, a soft white
    //    sheen (0.10, rising with the veil to 0.16) gives
    //    the pane its frosted, light-catching body, and a
    //    1dp lit edge closes the pane's bottom — the line
    //    that separates the glass from the hero below.
    // What the finish is NOT: a sampled backdrop blur.
    // This stack (foundation 1.7.6) has no composable
    // backdrop-blur surface — Modifier.blur acts on a
    // composable's own content, never the scene behind it —
    // and the owner's box runs Android 11 (API 30), below
    // the API 31 render-effect era; the tree carries no
    // blur library and its only blur idioms are
    // bitmap-level (the portrait backdrop). So on every
    // platform this build runs on, the glass is the honest
    // translucent finish above: the backdrop shows THROUGH
    // the pane's tint rather than through a blur. A true
    // sampled blur is a future library decision, not
    // something to fake here.
    val sheen = 0.10f + 0.06f *
        (veil / com.xanyme.app.ui.components.BackdropVeil.VEIL_CAP)
            .coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to androidx.compose.ui.graphics.Color.Black
                            .copy(alpha = peak),
                        0.55f to androidx.compose.ui.graphics.Color.Black
                            .copy(alpha = peak * 0.45f),
                        0.78f to androidx.compose.ui.graphics.Color.White
                            .copy(alpha = sheen * 0.55f),
                        0.92f to androidx.compose.ui.graphics.Color.White
                            .copy(alpha = sheen),
                        1f to androidx.compose.ui.graphics.Color.White
                            .copy(alpha = sheen * 0.6f)
                    )
                )
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Xanyme",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 48.dp)
            )
            for (item in TOP_NAV) {
                TopNavItem(
                    label = item.label,
                    selected = currentRoute == item.route,
                    onClick = { onNavigate(item.route) }
                )
            }
            Box(modifier = Modifier.weight(1f))
            IconButton(
                onClick = { onNavigate("search") },
                modifier = Modifier.tvFocus(isTv = true, shape = androidx.compose.foundation.shape.CircleShape, focusedScale = 1.1f)
            ) {
                Icon(Icons.Filled.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.onBackground)
            }
            IconButton(
                onClick = { onNavigate("settings") },
                modifier = Modifier.tvFocus(isTv = true, shape = androidx.compose.foundation.shape.CircleShape, focusedScale = 1.1f)
            ) {
                Icon(Icons.Filled.AccountCircle, contentDescription = "Account", tint = MaterialTheme.colorScheme.onBackground)
            }
        }
        // The pane's lit bottom edge (1.13.3): a 1dp hairline
        // of light where the glass ends and the hero begins.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    androidx.compose.ui.graphics.Color.White.copy(alpha = 0.20f)
                )
        )
    }
}
