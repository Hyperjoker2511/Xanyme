package com.xanyme.app.ui.tv

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/**
 * Overlay motion for the TV face (1.16.0): the player chrome's
 * show/hide, small content swaps, and the animated dialog
 * host. Every spec comes from [TvMotion], so the
 * reduced-motion flag collapses these with everything else.
 */

// ── Player ───────────────────────────────────────────────────────

/**
 * Wraps the player's on-screen controls. Visibility is the
 * ONLY thing passed in; the existing auto-hide timer and
 * "any key shows controls" logic stay as they are.
 *
 *  - scrim   : fades 320 ms in / 280 ms out
 *  - top bar : drops in 1/3 of its height (+40 ms lag),
 *              leaves 1/4 up
 *  - bottom  : rises in 1/3 of its height (+40 ms lag),
 *              leaves 1/4 down
 *
 * The exit is deliberately slower than most exits (~280 ms):
 * controls hiding is an ambient event, not a reaction to
 * input, so it dissolves rather than snaps. Pressing a key
 * mid-exit flips [visible] and AnimatedVisibility reverses
 * from the current alpha/offset — no jump.
 *
 * Do NOT animate the seek-bar progress or the buffered-ahead
 * track: they mirror the real player position and must stay
 * exact.
 */
@Composable
fun TvPlayerChrome(
    visible: Boolean,
    modifier: Modifier = Modifier,
    scrim: @Composable () -> Unit = {},
    top: @Composable () -> Unit,
    bottom: @Composable () -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(TvMotion.enter(TvMotion.Duration.Medium)),
            exit = fadeOut(TvMotion.exit(280)),
        ) { Box(Modifier.fillMaxSize()) { scrim() } }

        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(),
            enter = fadeIn(TvMotion.enter(TvMotion.Duration.Medium, 40)) +
                slideInVertically(TvMotion.enter(TvMotion.Duration.Medium, 40)) { -it / 3 },
            exit = fadeOut(TvMotion.exit(240)) + slideOutVertically(TvMotion.exit(240)) { -it / 4 },
        ) { Box { top() } }

        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
            enter = fadeIn(TvMotion.enter(TvMotion.Duration.Medium, 40)) +
                slideInVertically(TvMotion.enter(TvMotion.Duration.Medium, 40)) { it / 3 },
            exit = fadeOut(TvMotion.exit(240)) + slideOutVertically(TvMotion.exit(240)) { it / 4 },
        ) { Box { bottom() } }
    }
}

/** Play ⇄ pause (or any two-state glyph/label): scale-and-fade
 *  swap, 160 ms in / 90 ms out. */
@Composable
fun <T> TvSwap(
    state: T,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = state,
        modifier = modifier,
        transitionSpec = TvMotion.swap(),
        label = "tvSwap",
    ) { content(it) }
}

// ── Dialogs ──────────────────────────────────────────────────────

/**
 * Animated replacement for Dialog / AlertDialog hosting.
 *
 *  - scrim fades 200 ms in / 180 ms out (the window's own
 *    instant dim is zeroed and our own is drawn instead)
 *  - panel: fade + scale 94% → 100% over 320 ms (decelerate);
 *    leaves in 150 ms to 97%
 *  - The Dialog window stays alive until the exit finishes,
 *    then is removed — dismissing never cuts the animation,
 *    and re-opening mid-exit reverses it.
 *
 * Call with `visible = showDialog` ALWAYS composed (not inside
 * `if (showDialog)`). [content] is the existing panel
 * composable, unchanged.
 *
 * 1.16.0 note: this lands whole so the motion system is
 * complete, but it is wired NOWHERE this round — no TV dialog
 * surface needs it yet (brief decision D6). It joins the tree
 * as the standing host for the first surface that does.
 */
@Composable
fun TvAnimatedDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    scrimColor: Color = Color.Black.copy(alpha = 0.6f),
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    content: @Composable () -> Unit,
) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = visible

    if (state.currentState || state.targetState) {
        Dialog(onDismissRequest = onDismissRequest, properties = properties) {
            val view = LocalView.current
            SideEffect {
                (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AnimatedVisibility(
                    visibleState = state,
                    enter = fadeIn(TvMotion.enter(200)),
                    exit = fadeOut(TvMotion.exit(180)),
                ) { Box(Modifier.fillMaxSize().background(scrimColor)) }

                AnimatedVisibility(
                    visibleState = state,
                    modifier = modifier,
                    enter = fadeIn(TvMotion.enter(TvMotion.Duration.Medium, 40)) +
                        scaleIn(TvMotion.enter(TvMotion.Duration.Medium, 40), initialScale = 0.94f),
                    exit = fadeOut(TvMotion.exit(150)) + scaleOut(TvMotion.exit(150), targetScale = 0.97f),
                ) { content() }
            }
        }
    }
}
