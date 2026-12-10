package com.xanyme.app.ui.tv

import android.app.Activity
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.xanyme.app.ui.components.SafeMargins
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.Diagnostics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The TV shell (spec §3.1 + corrections C-B3 / C-B10 / C-B14,
 * 1.15.0). There is NO Scaffold topBar on any TV route in this
 * frame: the shell is the content plus the LEFT RAIL overlay
 * ([TvRail]) on the six tab routes, and nothing but the content
 * on full-screen routes (details, source details, sources,
 * installed, diagnostics, source-browse, player) — those carry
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
 *  - Home → the first Back shows a plain "Press Back again to
 *    exit" line (bottom-centre, composed here); a second Back
 *    within 2 s exits the activity.
 */
@Composable
fun TvShell(
    currentRoute: String,
    onNavigate: (String) -> Unit,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isTabRoute = currentRoute in TV_TAB_ROUTES

    var exitHintVisible by remember { mutableStateOf(false) }
    var exitHintAtMs by remember { mutableStateOf(0L) }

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
    LaunchedEffect(currentRoute) {
        coordinator.onRouteChanged()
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

    BackHandler(enabled = isTabRoute) {
        when {
            currentRoute != "home" -> onNavigate("home")
            else -> {
                val now = System.currentTimeMillis()
                if (exitHintVisible && now - exitHintAtMs < 2_000L) {
                    (context as? Activity)?.finish()
                } else {
                    exitHintVisible = true
                    exitHintAtMs = now
                }
            }
        }
    }
    LaunchedEffect(exitHintVisible) {
        if (exitHintVisible) {
            delay(2_000L)
            exitHintVisible = false
        }
    }
    // Any route change stands the exit hint down.
    LaunchedEffect(currentRoute) {
        exitHintVisible = false
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(TvColors.Bg)) {
        val scale = maxHeight.value / 540f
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
        SideEffect {
            TvWindowInfo.current = window
            val animatorScale = runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                )
            }.getOrDefault(1f)
            TvMotion.reduced = animatorScale == 0f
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
        val safeFrame = remember(window) {
            TvSafeFrame.of(
                window.widthDp, window.heightDp,
                SafeMargins.storedDp(context).toFloat(),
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
                    .then(
                        if (isTabRoute && currentRoute != "home") {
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
                            currentRoute = currentRoute,
                            coordinator = coordinator,
                            onNavigate = onNavigate
                        )
                    }
                }
            }
            if (exitHintVisible && currentRoute == "home") {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = du(32f) + safeFrame.insetVDp.dp)
                        .background(TvColors.Surface, RoundedCornerShape(du(8f)))
                        .padding(horizontal = du(18f), vertical = du(10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Press Back again to exit",
                        color = TvColors.Text,
                        fontSize = su(14f)
                    )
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
