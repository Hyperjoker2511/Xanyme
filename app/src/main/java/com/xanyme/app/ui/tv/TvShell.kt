package com.xanyme.app.ui.tv

import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.xanyme.app.ui.components.NavGlassTier
import com.xanyme.app.ui.components.SafeMargins
import com.xanyme.app.ui.components.navGlassTier
import dev.chrisbanes.haze.hazeSource
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.Diagnostics
import kotlinx.coroutines.launch

/**
 * The TV shell (spec §3.1 + corrections C-B3 / C-B10 / C-B14,
 * 1.15.0). There is NO Scaffold topBar on any TV route in this
 * frame: the shell is the content plus the LEFT RAIL overlay
 * ([TvRail]) on the tab routes (Sources included since
 * 1.22.11; the Home Anime/Source pill is gone), and nothing
 * but the content on full-screen routes (details, source
 * details, installed, diagnostics, source-browse, player) — those carry
 * no rail and no shell inset and keep their own Back handling
 * (this shell's BackHandler is enabled only on tab routes).
 *
 * The shell provides [LocalTvScale] at the TV root from the
 * real window height (C-B3: scale = heightDp / 540, measured
 * by BoxWithConstraints) and paints the flat [TvColors.Bg]
 * background — the 1.14.0 root backdrop layer and Haze wiring
 * are gone from the TV face (C-B14).
 *
 * 1.16.0: the shell also measures the REAL window (dp from
 * BoxWithConstraints, physical px from the window metrics,
 * density from LocalDensity) and provides it as [LocalTvWindow]
 * beside the scale, publishing the same value to [TvWindowInfo]
 * for non-composition readers. Screen-spanning geometry (D2:
 * the hero's height) derives from that window, never from the
 * already-inset content box — 1.15.0's hero did, and landed
 * short with black bands around it.
 *
 * Content inset on tab routes: left 78, top 24, right 24,
 * bottom 16 design units. 1.17.0 exempted route "home"
 * from the inset (Home v2 owned its full-window geometry).
 *
 * 1.17.1 (Defect 1): the OVERSCAN-SAFE FRAME is back, as one
 * provided frame instead of per-screen stacking. The
 * 1.16.0 D1 note below claimed the owner's TV does not crop
 * — the 1.17.0 box photo overturned that: with Home exempt
 * from every inset, the rail's icons were sliced at the
 * left edge and the corner controls sat inside the crop.
 * The shell now computes [TvSafeFrame] from the real window
 * and the owner's stored SafeMargins value (default 48dp)
 * and provides it as [LocalTvSafeFrame]: the rail is padded
 * inside it, the tab-route content inset stacks on top of
 * it (the design insets above are preserved RELATIVE to the
 * safe frame), the exit hint lifts by it, and Home reads
 * the same frame for its hero proportion and row insets.
 * Backdrop art still bleeds edge-to-edge; controls and
 * content never do. Screens that read SafeMargins for their
 * OWN padding (Details, the player) are untouched.
 *
 * 1.17.2 (owner's box photos of 1.17.1 + the approved
 * hero-fix mockup): three corrections. (a) The frame's
 * horizontal inset is the EFFECTIVE SafeMargins value —
 * the 48dp design floor plus the calibration extra; the
 * raw stored value it replaced could sit at the old 24dp
 * clamp floor. The vertical inset is the mockup's 32dp.
 * (b) The rail is a FLOATING glass bar (owner: "floating
 * nav bar just like Xreader"), vertically centred inside
 * the frame — no longer a full-height strip. (c) Home's
 * rows clip their viewports at the content-start line, so
 * scrolled posters can never slide under the bar again.
 *
 * Back (C-B10 + nit N6), tab routes only:
 *  - (1.17.0: the old "rail expanded → Back collapses it"
 *    branch is gone with the expansion state machine.
 *    1.17.4's focus expansion is not a Back state either:
 *    the focused item's pill follows focus alone and
 *    retracts the moment focus leaves the rail.)
 *  - a non-Home tab route → Back goes Home;
 *  - Home → TvHomeScreen's OWN handler (press-twice-to-exit
 *    with its own hint). The shell carried a duplicate of
 *    that logic until 1.17.11 (audit C2): Home's handler
 *    registers after the shell's and always won, so the
 *    shell's home branch and hint could never run — the
 *    duplicate is deleted; the shell handles only the
 *    non-Home tab routes now.
 */
@Composable
fun TvShell(
    currentRoute: String,
    // True while the two-slot tab stage is showing: each
    // slot carries its own final inset, so the shell must
    // not apply its route-dependent inset on top — it
    // flipped at settle (settled route) and jumped the
    // arrived page (fresh review).
    stageActive: Boolean = false,
    // Selected door + travelling flag for the rail:
    // pill syncs at the tap, claims still answer to
    // the settled [currentRoute] (TV audit P0-1).
    selectedRoute: String = currentRoute,
    transitioning: Boolean = false,
    onNavigate: (String) -> Unit,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isTabRoute = currentRoute in TV_TAB_ROUTES
    // Nav glass tier (1.18.1): liquid TVs blur the content
    // under the rail (Haze source = the content box below);
    // the 2 GB box gets light frosted, no blur cost.
    val glassTier = remember(context) { context.navGlassTier() }
    val hazeState = remember { dev.chrisbanes.haze.HazeState() }

    // The focus coordinator (1.17.10 — the nav-trap round):
    // one counted gate per rail item, the active page's host
    // gate, the entry-token discipline and the deduped
    // Diagnostics probes. The probe sink records through the
    // app's own Diagnostics store under the "Focus" source,
    // so the box's own evidence reads beside the window and
    // crash lines. Provided to the tab pages through
    // LocalTvShellFocus (see TvFocusHost.kt).
    val probeDb = remember(context) { AppDatabase.get(context.applicationContext) }
    val probeScope = rememberCoroutineScope()
    val coordinator = remember {
        TvShellFocusCoordinator().also { coord ->
            coord.probeSink = { stage, summary, detail ->
                probeScope.launch {
                    Diagnostics.record(probeDb, "Focus", "focus", stage, summary, detail)
                }
            }
        }
    }
    // Every route change mints a fresh entry token (the
    // showing page's claim runs under it) and leaves a
    // deduped destination witness in Diagnostics.
    // Route is truth, published after every composition
    // (idempotent, no token) so host registrations and
    // claims never lag an effect order; the token mint
    // rides the route-change effect below.
    SideEffect {
        coordinator.noteCurrentRoute(currentRoute)
    }
    LaunchedEffect(currentRoute) {
        coordinator.onRouteChanged(currentRoute)
        coordinator.probeDeduped(
            "dest:$currentRoute", "Destination",
            "Destination changed: $currentRoute",
            "The NavHost destination changed to $currentRoute."
        )
    }

    // 1.17.4: the shell no longer reads the AniList identity
    // at all. Its only consumer was the rail's avatar tile,
    // removed this round (it duplicated the Settings door —
    // see TvRail); the account lives in Settings, which runs
    // its own sign-in panel and viewer reads.

    // Non-Home tab routes only (1.17.11, audit C2): Home's
    // exit is TvHomeScreen's own press-twice handler — the
    // shell's duplicate of it is deleted (see the KDoc).
    BackHandler(enabled = isTabRoute && currentRoute != "home") {
        onNavigate("home")
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(TvColors.Bg)
            .onPreviewKeyEvent { event ->
                // Press roads (1.23.13 Home freeze): every
                // D-pad/Centre press has an owner and a
                // bounded outcome.
                //  - Rail focused + Up/Down/Left: cancel
                //    the running claim at once (the door
                //    handler then moves/stays explicitly).
                //  - Focus NOWHERE + Up/Down/Left: cancel
                //    the claim and land the rail door —
                //    never a recovery grace, never
                //    ownerless, consumed so no geometric
                //    search jumps anywhere.
                //  - Focus NOWHERE + Right/Centre: force
                //    the running claim's fallback now
                //    (same token/deadline), or mint one
                //    bounded recovery entry if none is
                //    running; consumed so the press
                //    cannot leak into a page activation.
                //  - Mid-transition presses arm/clear the
                //    arrival suppress for the selected
                //    door, exactly as the rail doors do.
                // Overlay / deliberate outside control /
                // page focus: untouched, never consumed.
                var consumed = false
                if (event.type == KeyEventType.KeyDown) {
                    // Fresh-press identity for the rail
                    // leak guard (P2): preview runs parent
                    // first, so a rail Centre down is noted
                    // BEFORE the door arms the guard (and
                    // arm() clears it); a later hero OK
                    // down is noted after and counts as the
                    // viewer's own press.
                    if ((event.key == Key.DirectionCenter ||
                            event.key == Key.Enter ||
                            event.key == Key.NumPadEnter) &&
                        event.nativeKeyEvent.repeatCount == 0
                    ) {
                        TvRailPressGuard.noteCentreDown()
                    }
                    val railDrivingKey =
                        event.key == Key.DirectionUp ||
                            event.key == Key.DirectionDown ||
                            event.key == Key.DirectionLeft
                    val enterKey =
                        event.key == Key.DirectionRight ||
                            event.key == Key.DirectionCenter ||
                            event.key == Key.Enter ||
                            event.key == Key.NumPadEnter
                    if (isTabRoute &&
                        !coordinator.overlayOpen &&
                        !coordinator.externalFocusHeld &&
                        (railDrivingKey || enterKey)
                    ) {
                        when {
                            coordinator.railFocused &&
                                railDrivingKey -> {
                                coordinator.markUserRailInput()
                                if (transitioning) {
                                    coordinator
                                        .suppressNextArrival(
                                            selectedRoute
                                        )
                                }
                            }
                            !coordinator.railFocused &&
                                !coordinator
                                    .activePageHasFocus &&
                                railDrivingKey -> {
                                if (transitioning) {
                                    coordinator
                                        .suppressNextArrival(
                                            selectedRoute
                                        )
                                }
                                coordinator
                                    .cancelClaimAndLandRail(
                                        currentRoute,
                                        selectedRoute
                                    )
                                consumed = true
                            }
                            !coordinator.railFocused &&
                                !coordinator
                                    .activePageHasFocus &&
                                enterKey -> {
                                if (transitioning) {
                                    // Enter the destination
                                    // at settle via its
                                    // arrival claim.
                                    coordinator
                                        .clearSuppressArrival(
                                            selectedRoute
                                        )
                                } else if (coordinator
                                        .hostRegisteredFor(
                                            currentRoute
                                        )
                                ) {
                                    coordinator.probeDeduped(
                                        "claim:$currentRoute:" +
                                            "key-recovery",
                                        "Focus claim",
                                        "Focus claim on " +
                                            "$currentRoute: " +
                                            "key-press recovery " +
                                            "— focus was nowhere",
                                        "A remote press found " +
                                            "focus held by " +
                                            "neither page nor " +
                                            "rail; forcing the " +
                                            "running claim's " +
                                            "fallback or minting " +
                                            "one bounded RESTORE " +
                                            "entry."
                                    )
                                    coordinator
                                        .requestRecoveryEnter(
                                            currentRoute
                                        )
                                    coordinator
                                        .tryEnterActivePage(
                                            currentRoute
                                        )
                                } else {
                                    coordinator
                                        .cancelClaimAndLandRail(
                                            currentRoute,
                                            selectedRoute
                                        )
                                }
                                consumed = true
                            }
                        }
                    }
                }
                consumed
            }
    ) {
        // 1.22.2: scale by BOTH axes — height-only scaling
        // overflowed the right edge on any window narrower
        // than 16:9 (design widths assumed 960 at 540 tall).
        // At 960x540 and 1280x720 this is unchanged.
        // App size (2026-12-18): MainActivity's root density
        // override scales density by the in-app App size and
        // pins fontScale to 1, which shrinks this box's dp
        // measure by the same factor — du/su would cancel
        // out and TV would ignore the setting. Multiplying
        // the design scale by the App size restores exactly
        // one application: du lengths and su text both grow
        // by the picked factor, system text size never
        // enters. Normal (1.0) is byte-identical to before.
        val scale = minOf(maxHeight.value / 540f, maxWidth.value / 960f) *
            com.xanyme.app.ui.theme.AppearanceStore.appScale
        // The real window (1.16.0 contract): dp from this box,
        // density from LocalDensity, physical px from the window
        // metrics — WindowManager.currentWindowMetrics on
        // API 30+, the display metrics below that (minSdk is 26,
        // so the branch is guarded). A metrics read that fails
        // or reports nothing falls back to dp × density, which
        // is the same window stated less precisely.
        val density = LocalDensity.current.density
        val window = remember(context, maxWidth, maxHeight, density) {
            val px = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val wm = context.getSystemService(WindowManager::class.java)
                    val bounds = wm?.currentWindowMetrics?.bounds
                    if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                        bounds.width() to bounds.height()
                    } else {
                        null
                    }
                } else {
                    null
                }
            }.getOrNull() ?: run {
                val dm = context.resources.displayMetrics
                if (dm.widthPixels > 0 && dm.heightPixels > 0) {
                    dm.widthPixels to dm.heightPixels
                } else {
                    (maxWidth.value * density).toInt() to (maxHeight.value * density).toInt()
                }
            }
            TvWindow(
                widthDp = maxWidth.value,
                heightDp = maxHeight.value,
                density = density,
                widthPx = px.first,
                heightPx = px.second
            )
        }
        // Publish the window for non-composition readers, and
        // keep the motion system's reduced flag honest: the
        // system's animator duration scale is the TV's own
        // "remove animations" switch, so a scale of 0 collapses
        // every TvMotion spec (Worker C's object) to snap/short
        // fades. Both writes are side effects, not composition
        // state, so they ride SideEffect.
        // Read in composition so toggling the setting
        // recomposes the shell and re-runs the SideEffect.
        val reduceAnimations =
            com.xanyme.app.ui.theme.AppearanceStore.reduceAnimations
        SideEffect {
            TvWindowInfo.current = window
            val animatorScale = runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                )
            }.getOrDefault(1f)
            // Toggle half lives in TvMotion.reduced's getter;
            // reading reduceAnimations above recomposes here.
            TvMotion.systemReduced = animatorScale == 0f
        }
        // ONE window entry per cold start, beside the install
        // self-test's results in Diagnostics, so a size report
        // from the box can be read exactly (the 1.15.0 photos
        // were diagnosed by eye; this is the measured fact).
        // TvWindowInfo.claimWindowLog() is the process-level
        // once-guard — recompositions never repeat the entry.
        LaunchedEffect(Unit) {
            if (TvWindowInfo.claimWindowLog()) {
                val text = windowFactText(window)
                Diagnostics.record(
                    AppDatabase.get(context.applicationContext),
                    "Window", "window", "Window",
                    text, text
                )
            }
        }
        // The overscan-safe frame (1.17.1, Defect 1; 1.17.2:
        // the horizontal inset is the owner's EFFECTIVE
        // SafeMargins value — the 48dp design floor plus
        // his calibration extra, never the raw stored value
        // whose 24dp clamp floor let the 1.17.1 frame
        // collapse — and the vertical inset is the approved
        // hero-fix mockup's frame line, 32dp). Provided to
        // the whole TV tree; the rail placement and the
        // content inset below are stated against it.
        // Read outside remember: storedDp subscribes to
        // SafeMargins' tick, so a confirmed calibration
        // recomposes the shell and re-keys the frame
        // (remember(window) alone kept the stale margin).
        val storedMarginDp = SafeMargins.storedDp(context)
        val safeFrame = remember(window, storedMarginDp) {
            TvSafeFrame.of(
                window.widthDp, window.heightDp,
                storedMarginDp.toFloat(),
                TvSafeFrame.FRAME_V_INSET_DP
            )
        }
        CompositionLocalProvider(
            LocalTvScale provides scale,
            LocalTvWindow provides window,
            LocalTvSafeFrame provides safeFrame,
            LocalTvShellFocus provides coordinator
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Liquid tier only, and only while the
                    // rail is actually composed (tab routes):
                    // the page is the blur source for the
                    // rail's glass. Full-screen pages
                    // (Manage/Repositories/Details/player)
                    // have no rail — recording the whole
                    // page as a blur source there was pure
                    // per-frame cost on entry/scroll
                    // (1.22.55 patch 1). Frosted pays nothing.
                    .then(
                        if (glassTier == NavGlassTier.Liquid &&
                            isTabRoute
                        ) {
                            Modifier.hazeSource(hazeState)
                        } else {
                            Modifier
                        }
                    )
                    .then(
                        if (isTabRoute && !stageActive &&
                            currentRoute != "home"
                        ) {
                            // 1.17.1: the spec insets stack on
                            // the safe frame (they are preserved
                            // relative to it) — a cropping TV
                            // can no longer slice tab content.
                            // "home" carries no shell padding:
                            // Home reads LocalTvSafeFrame for
                            // its own geometry so its backdrop
                            // art still bleeds edge-to-edge.
                            Modifier.padding(
                                start = du(78f) + safeFrame.insetHDp.dp,
                                top = du(24f) + safeFrame.insetVDp.dp,
                                end = du(24f) + safeFrame.insetHDp.dp,
                                bottom = du(16f) + safeFrame.insetVDp.dp
                            )
                        } else {
                            Modifier
                        }
                    )
            ) {
                content()
            }
            if (isTabRoute) {
                // The FLOATING NAV BAR (1.17.2, owner
                // direction: "floating nav bar just like
                // Xreader" — the approved hero-fix mockup):
                // a glass column floating over the page,
                // vertically centred, its left edge inside
                // the safe frame plus the mockup's 12-unit
                // float margin (mockup: frame at 96px, bar
                // at 120px, 104px wide, radius 52px). It is
                // ONE backed object with air around it —
                // never bare icons over art (the 1.17.1
                // strip's fading gradient let scrolled rows
                // print through it, the owner's photo).
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(
                                start = safeFrame.insetHDp.dp +
                                    du(TvRailSpec.FLOAT_MARGIN)
                            )
                    ) {
                        TvRail(
                            currentRoute = selectedRoute,
                            transitioning = transitioning,
                            coordinator = coordinator,
                            onNavigate = onNavigate,
                            glassTier = glassTier,
                            hazeState = hazeState
                        )
                    }
                }
            }
        }
    }
}

/**
 * The window facts in one line — the cold-start Diagnostics
 * entry's text (1.16.0). Whole dp values print without a
 * trailing ".0" so the line reads like the fact it is
 * ("960×540 dp", not "960.0×540.0 dp"); density keeps its raw
 * value, which is the number a size report is checked against.
 */
private fun windowFactText(window: TvWindow): String {
    fun dpText(v: Float): String =
        if (v % 1f == 0f) v.toInt().toString() else v.toString()
    return "Window: ${window.widthPx}×${window.heightPx} px · " +
        "${dpText(window.widthDp)}×${dpText(window.heightDp)} dp · " +
        "density ${window.density}"
}
