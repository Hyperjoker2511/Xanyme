package com.xanyme.app.ui.tv

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.xanyme.app.ui.components.tvPackFocusRing

/**
 * The frame's focus language (spec §3.4, 1.15.0), as modifiers
 * every TV surface codes against:
 *
 *  - WHITE is the focus colour. The viewer's accent never draws
 *    a ring; it appears only in the *row* halo ([tvRowFocus]),
 *    which is a fill/border wash, not a ring.
 *  - *float* ([tvFloatFocus]) — posters / cards / chips.
 *  - *pill* ([tvPillFocus]) — tabs and action rows that invert.
 *  - *box* ([tvBoxFocus]) — buttons.
 *  - *row* ([tvRowFocus]) — settings / provider rows.
 *
 * Each modifier tracks focus-WITHIN itself (`isFocused ||
 * hasFocus`, the tree's standing idiom) so it can sit anywhere
 * in the chain relative to the caller's clickable/focusable.
 * Pair with a focusable element — these contribute the look
 * only, never focusability.
 *
 * Shadows ride `Modifier.shadow` (ambient + spot black at the
 * spec's alpha): elevation gives the blur, and the shadow's
 * fall below the tile gives the spec's downward offset — this
 * foundation has no per-axis shadow-offset API, and the tree's
 * existing focused-card shadow (HomeScreen's graphicsLayer
 * shadowElevation) makes the same trade.
 */

/** easeOutCubic, the frame's one easing curve (spec §3.1/§3.4). */
val TvEaseOutCubic: CubicBezierEasing = CubicBezierEasing(0.33f, 1.0f, 0.68f, 1.0f)

private val FloatShape: Shape = RoundedCornerShape(12.dp)
private val PillShape: Shape = RoundedCornerShape(50)
private val BoxShape: Shape = RoundedCornerShape(10.dp)
private val RowShape: Shape = RoundedCornerShape(10.dp)

/**
 * *float* focus (spec §3.4): scale to [targetScale] (1.06
 * default), a 3-wide white outline painted OUTSIDE the tile —
 * drawn by the tree's existing draw-based ring helper
 * ([tvPackFocusRing] in Common.kt, wrapped here, never edited)
 * — plus a black 60% shadow, blur 22, falling 12 below the
 * tile, all on a 180 ms easeOutCubic.
 *
 * [shape] is the tile's own shape (the ring and the shadow
 * follow it); it defaults to the poster radius, 12.
 */
@Composable
fun Modifier.tvFloatFocus(
    targetScale: Float = 1.06f,
    shape: Shape = FloatShape
): Modifier {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) targetScale else 1f,
        animationSpec = tween(durationMillis = 180, easing = TvEaseOutCubic),
        label = "tvFloatScale"
    )
    return this
        .onFocusChanged { state -> focused = state.isFocused || state.hasFocus }
        .shadow(
            elevation = if (focused) 22.dp else 0.dp,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.6f),
            spotColor = Color.Black.copy(alpha = 0.6f)
        )
        .tvPackFocusRing(
            focused = focused,
            ring = 3.dp,
            ringOffset = 3.dp,
            shape = shape,
            focusedScale = 1f
        )
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
}

/**
 * *pill* focus (spec §3.4): solid white fill + scale 1.04,
 * 140 ms easeOutCubic.
 *
 * CHOICE, recorded honestly: this modifier owns the FILL and
 * the scale only. The spec's other half — the pill's content
 * turning black — belongs to the caller, because only the
 * caller composes the content: read your own focus state with
 * `onFocusChanged` on the same node and pick black content
 * while focused (the 1.14.0 pack's NavTab did exactly this).
 * There is deliberately no companion state holder: a second
 * focus tracker beside the caller's own would be two sources
 * of truth for one fact.
 *
 * [shape] defaults to the full pill (radius 50). The fill is
 * painted under the caller's content; a caller that paints its
 * own resting background should paint it BEFORE this modifier
 * in its chain, or not at all while focused.
 */
@Composable
fun Modifier.tvPillFocus(
    shape: Shape = PillShape
): Modifier {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 140, easing = TvEaseOutCubic),
        label = "tvPillScale"
    )
    return this
        .onFocusChanged { state -> focused = state.isFocused || state.hasFocus }
        .then(
            if (focused) Modifier.background(Color.White, shape) else Modifier
        )
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
}

/**
 * *box* focus (spec §3.4): white border 2.5 + white 8% fill +
 * shadow black 50% blur 14 falling 6 below, scale 1.08,
 * 120 ms easeOutCubic. [shape] defaults to the frame's button
 * radius, 10.
 */
@Composable
fun Modifier.tvBoxFocus(
    shape: Shape = BoxShape
): Modifier {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.08f else 1f,
        animationSpec = tween(durationMillis = 120, easing = TvEaseOutCubic),
        label = "tvBoxScale"
    )
    return this
        .onFocusChanged { state -> focused = state.isFocused || state.hasFocus }
        .shadow(
            elevation = if (focused) 14.dp else 0.dp,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.5f),
            spotColor = Color.Black.copy(alpha = 0.5f)
        )
        .then(
            if (focused) {
                Modifier
                    .background(Color.White.copy(alpha = 0.08f), shape)
                    .border(2.5.dp, Color.White, shape)
            } else {
                Modifier
            }
        )
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
}

/**
 * *row* focus (spec §3.4): the accent halo — [accent] fill at
 * 10% + [accent] border at 55%, width 2, radius 10, NO scale
 * and no inversion. This is the one place the viewer's accent
 * appears in the focus language, and it is a wash, never a
 * ring. Instant (the spec names no duration for the row).
 */
@Composable
fun Modifier.tvRowFocus(accent: Color): Modifier {
    var focused by remember { mutableStateOf(false) }
    return this
        .onFocusChanged { state -> focused = state.isFocused || state.hasFocus }
        .then(
            if (focused) {
                Modifier
                    .background(accent.copy(alpha = 0.10f), RowShape)
                    .border(2.dp, accent.copy(alpha = 0.55f), RowShape)
            } else {
                Modifier
            }
        )
}
