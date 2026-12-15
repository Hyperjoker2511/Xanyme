package com.xanyme.app.ui.tv

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput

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
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun Modifier.chromeInputDisabled(disabled: Boolean): Modifier =
    if (!disabled) {
        this
    } else {
        this
            .focusProperties { enter = { FocusRequester.Cancel } }
            .onPreviewKeyEvent { true }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            }
    }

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
        ) { Box(Modifier.fillMaxSize().chromeInputDisabled(transition.currentState == androidx.compose.animation.EnterExitState.Visible &&
                        transition.targetState == androidx.compose.animation.EnterExitState.PostExit)) { scrim() } }

        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(),
            enter = fadeIn(TvMotion.enter(TvMotion.Duration.Medium, 40)) +
                slideInVertically(TvMotion.enter(TvMotion.Duration.Medium, 40)) { -it / 3 },
            exit = fadeOut(TvMotion.exit(240)) + slideOutVertically(TvMotion.exit(240)) { -it / 4 },
        ) { Box(Modifier.chromeInputDisabled(transition.currentState == androidx.compose.animation.EnterExitState.Visible &&
                        transition.targetState == androidx.compose.animation.EnterExitState.PostExit)) { top() } }

        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
            enter = fadeIn(TvMotion.enter(TvMotion.Duration.Medium, 40)) +
                slideInVertically(TvMotion.enter(TvMotion.Duration.Medium, 40)) { it / 3 },
            exit = fadeOut(TvMotion.exit(240)) + slideOutVertically(TvMotion.exit(240)) { it / 4 },
        ) { Box(Modifier.chromeInputDisabled(transition.currentState == androidx.compose.animation.EnterExitState.Visible &&
                        transition.targetState == androidx.compose.animation.EnterExitState.PostExit)) { bottom() } }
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

