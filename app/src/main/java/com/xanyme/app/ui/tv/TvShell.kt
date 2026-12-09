package com.xanyme.app.ui.tv

import android.app.Activity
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.xanyme.app.data.AniListAuth
import com.xanyme.app.data.AniListAuthClient
import com.xanyme.app.data.AniListViewerState
import com.xanyme.app.ui.components.SafeMargins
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
 * Content inset on tab routes (C-B14): left 78, top 24,
 * right 24, bottom 16 design units, PLUS the user's stored
 * SafeMargins dp added per edge. The inset is a padding on the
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
        CompositionLocalProvider(LocalTvScale provides scale) {
            val safeDp = SafeMargins.storedDp(context)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isTabRoute) {
                            Modifier.padding(
                                start = du(78f) + safeDp.dp,
                                top = du(24f) + safeDp.dp,
                                end = du(24f) + safeDp.dp,
                                bottom = du(16f) + safeDp.dp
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
