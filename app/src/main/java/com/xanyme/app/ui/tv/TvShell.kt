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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import com.xanyme.app.data.AniListAuth
import com.xanyme.app.data.AniListAuthClient
import com.xanyme.app.data.AniListViewerState
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.Diagnostics
import kotlinx.coroutines.delay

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
 * bottom 16 design units — the spec insets ONLY. 1.15.0 also
 * stacked the user's stored SafeMargins dp on every edge
 * (D1, 1.16.0: that stacking is the squeezed frame in the
 * owner's box photos — top 24+48, bottom 16+48 at scale 1 —
 * and his TV does not crop, so "automatic for all TVs" means
 * the spec insets stand alone here). Screens that read
 * SafeMargins for their OWN padding are untouched; only the
 * shell's stacking goes. The inset is a padding on the
 * content box, measured from the screen edge; the rail overlays
 * the left of it and expanding the rail never moves it.
 *
 * Back (C-B10 + nit N6), tab routes only:
 *  - rail expanded → Back collapses it, focus returns to
 *    content;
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
    val focusManager = LocalFocusManager.current
    val isTabRoute = currentRoute in TV_TAB_ROUTES

    var railExpanded by remember { mutableStateOf(false) }
    var exitHintVisible by remember { mutableStateOf(false) }
    var exitHintAtMs by remember { mutableStateOf(0L) }

    val avatarRequester = remember { FocusRequester() }
    val itemRequesters = remember { TV_RAIL_ITEMS.map { FocusRequester() } }

    // The AniList identity for the rail's avatar block: the
    // name is read live from the auth store (it recomposes on
    // every route change, and sign-in returns through Settings);
    // the avatar URL is in-memory only (AniListViewerState —
    // the auth store's non-secret compartment deliberately
    // holds no avatar field), refreshed by one Viewer call per
    // shell composition while signed in. AniListAuthClient
    // .viewer() itself publishes the result to that state.
    val signedIn = AniListAuth.isSignedIn(context)
    val storedName = AniListAuth.username(context)
    LaunchedEffect(signedIn) {
        if (signedIn) {
            runCatching {
                AniListAuthClient(
                    tokenProvider = { AniListAuth.token(context.applicationContext) }
                ).viewer()
            }
        } else {
            AniListViewerState.clear()
        }
    }
    val viewerName = AniListViewerState.viewerName ?: storedName
    val avatarUrl = AniListViewerState.avatarUrl

    fun collapseToContent() {
        railExpanded = false
        // Focus returns to the element that last held it in
        // content where the focus system can find it: a Right
        // move out of the rail lands on the nearest content
        // element (C-B10's default — the hero Play / first row —
        // is that element on the landing screen).
        runCatching { focusManager.moveFocus(FocusDirection.Right) }
    }

    BackHandler(enabled = isTabRoute) {
        when {
            railExpanded -> collapseToContent()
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
    // Any route change stands the exit hint and the rail down.
    LaunchedEffect(currentRoute) {
        exitHintVisible = false
        railExpanded = false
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
        CompositionLocalProvider(
            LocalTvScale provides scale,
            LocalTvWindow provides window
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isTabRoute) {
                            // D1: the spec insets only — no
                            // SafeMargins stacked on top (see
                            // the header note).
                            Modifier.padding(
                                start = du(78f),
                                top = du(24f),
                                end = du(24f),
                                bottom = du(16f)
                            )
                        } else {
                            Modifier
                        }
                    )
            ) {
                content()
            }
            if (isTabRoute) {
                if (railExpanded) {
                    // The 72% black tint over the page behind the
                    // expanded panel (C-B10 — tint only, no blur
                    // anywhere on the TV face).
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.72f))
                    )
                }
                TvRail(
                    expanded = railExpanded,
                    labelsVisible = railExpanded,
                    currentRoute = currentRoute,
                    signedIn = signedIn,
                    viewerName = viewerName,
                    avatarUrl = avatarUrl,
                    avatarRequester = avatarRequester,
                    itemRequesters = itemRequesters,
                    onFocusEntered = { railExpanded = true },
                    onCollapseToContent = { collapseToContent() },
                    onNavigate = onNavigate
                )
            }
            if (exitHintVisible && currentRoute == "home") {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = du(32f))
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
