package com.xanyme.app.ui.tv

import com.xanyme.app.ui.theme.AccentStore
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * The frame's focus language (spec §3.4, 1.15.0), as modifiers
 * every TV surface codes against:
 *
 *  - The picked accent is the focus colour (Settings row:
 *    "buttons, focus and progress"). The default accent is
 *    white, so the shipped white ring is unchanged until a
 *    colour is picked; Light darkens pale accents first.
 *    Pill focus is the exception: its fill IS the accent,
 *    so its ring stays on-surface to separate focus from
 *    selection.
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
 * Since 1.16.0 every duration and curve here comes from
 * [TvMotion] — the springs, the ring's fade, the lot — so the
 * reduced-motion flag stills the whole focus language from
 * the one place. The animated values are read inside the
 * graphicsLayer / draw lambdas, so a focus move never
 * recomposes the card: only the draw phase re-runs, for the
 * two items involved.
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

private val FloatShape: Shape = RoundedCornerShape(16.dp)
private val PillShape: Shape = RoundedCornerShape(12.dp)
private val BoxShape: Shape = RoundedCornerShape(16.dp)
private val RowShape: Shape = RoundedCornerShape(16.dp)

/**
 * *float* focus (spec §3.4, ring placement revised 1.16.0):
 * scale to [targetScale] (1.06 default) on [TvMotion.FocusIn]'s
 * spring, a 4-wide white ring, and a black 60% shadow, blur
 * 22, falling 12 below the tile.
 *
 * The ring is DRAWN inside the tile's own bounds: §3.4
 * originally painted it outside the art, but the lazy rows
 * clip at their bounds in this Compose version, so an outside
 * ring gets shaved at row edges (the 1.15.0 flag). Here the
 * stroke is inset by half its width, so the full 4-wide stroke
 * lies inside the tile — unclippable by construction (brief
 * decision D3). TV Aperture small pieces (1.23.9, owner:
 * improvement, not a UI change): the ring thickens 3→4
 * (glow ring 4→5) and gains a thin dark keyline just inside
 * it, so focus reads clearly even on a bright poster where a
 * white ring alone thinned out. Layout, scale and the focus
 * law are untouched; the keyline is drawn, never laid out.
 * The ring's alpha animates on TvMotion tokens
 * (160 ms in / 120 ms out), and both animated values are read
 * inside the draw / graphicsLayer lambdas, so a focus move
 * never recomposes the card.
 *
 * [shape] is the tile's own shape (the ring and the shadow
 * follow it); it defaults to the poster radius, 12.
 */
@Composable
fun Modifier.tvFloatFocus(
    targetScale: Float = 1.05f,
    shape: Shape = FloatShape,
    // Card glow (1.22.11): when the option is on, the focused
    // shadow takes this colour (poster colour when dynamic
    // is on, else the picked accent) instead of black. Off
    // is the shipped black shadow exactly (switch-back).
    glowColor: Color = AccentStore.current.color,
    // Accent-on-accent (appearance review P1): a control
    // whose resting/selected fill IS the accent passes its
    // on-accent ink here, so the focus ring contrasts with
    // the fill instead of vanishing into it. Every other
    // caller keeps the accent ring exactly.
    ringColor: Color = AccentStore.current.color,
    // Card glow ring (Patch E): poster-card callers opt in;
    // chips/buttons never do, so the ring toggle rings
    // cards only. When the toggle is on, the focused ring
    // is the glow colour at 5dp instead of the accent at
    // 4dp — unmistakable, and still drawn inside the tile
    // so the viewport can never clip it.
    glowRing: Boolean = false
): Modifier {
    // Patch F5 TV focus style: Border + glow (default)
    // is the shipped ring + gentle grow, glowing in the
    // glow colour when the Card glow row is on (forcing
    // glow here would break Patch E's glow-off geometry
    // and today's Clean look); Border only keeps the
    // ring and drops the grow and coloured glow; Scale
    // up grows more and drops the ring. Patch F1
    // animations Off never scales. Rows/pills use their
    // own modifiers below and keep the proven ring.
    val focusStyle =
        com.xanyme.app.ui.theme.AppearanceStore.tvFocusStyle
    val glow = com.xanyme.app.ui.theme.AppearanceStore.cardGlow &&
        focusStyle !=
        com.xanyme.app.ui.theme.AppearanceStore
            .TV_FOCUS_BORDER_ONLY
    val ring = glowRing &&
        com.xanyme.app.ui.theme.AppearanceStore.cardGlowRing &&
        focusStyle !=
        com.xanyme.app.ui.theme.AppearanceStore.TV_FOCUS_SCALE_UP
    var focused by remember { mutableStateOf(false) }
    val scale = animateFloatAsState(
        targetValue = if (focused) {
            when {
                TvMotion.reduced -> 1f
                focusStyle ==
                    com.xanyme.app.ui.theme.AppearanceStore
                        .TV_FOCUS_BORDER_ONLY -> 1f
                focusStyle ==
                    com.xanyme.app.ui.theme.AppearanceStore
                        .TV_FOCUS_SCALE_UP ->
                    maxOf(targetScale, 1.10f)
                else -> targetScale
            }
        } else {
            1f
        },
        animationSpec = if (
            com.xanyme.app.ui.components
                .TvEntryMotionFreeze.frozen()
        ) {
            snap()
        } else if (focused) {
            TvMotion.FocusIn
        } else {
            TvMotion.FocusOut
        },
        label = "tvFloatScale"
    )
    val ringAlpha = animateFloatAsState(
        targetValue = if (focused && focusStyle !=
            com.xanyme.app.ui.theme.AppearanceStore
                .TV_FOCUS_SCALE_UP
        ) {
            1f
        } else {
            0f
        },
        animationSpec = snap(), // 1.22.55: ring/shadow snap, no ghost outline (row 343 rule, now universal),
        label = "tvFloatRing"
    )
    val elevation = animateDpAsState(
        targetValue = if (focused) (if (glow) 36.dp else 22.dp) else 0.dp,
        animationSpec = snap(), // 1.22.55: ring/shadow snap, no ghost outline (row 343 rule, now universal),
        label = "tvFloatElevation"
    )
    return this
        .onFocusChanged { state -> focused = state.isFocused || state.hasFocus }
        // Patch E: the focused tile draws over its
        // neighbours, so its scale/glow spill is never
        // painted over by the next card in the row/grid.
        .zIndex(if (focused) 1f else 0f)
        .shadow(
            elevation = elevation.value,
            shape = shape,
            clip = false,
            ambientColor = if (glow) {
                glowColor.copy(alpha = 0.80f)
            } else {
                Color.Black.copy(alpha = 0.6f)
            },
            spotColor = if (glow) {
                glowColor.copy(alpha = 0.80f)
            } else {
                Color.Black.copy(alpha = 0.6f)
            }
        )
        .drawWithContent {
            drawContent()
            val a = ringAlpha.value
            if (a > 0.01f) {
                val stroke = (if (ring) 5.dp else 4.dp).toPx()
                // One inset stroke, drawn entirely inside the
                // tile: the outline is built at the size shrunk
                // by twice the stroke's centre depth and shifted
                // in by that depth, so the stroke — centred on
                // the outline by definition — lands inside the
                // bounds. As in Common.kt's ring, the outline
                // becomes a Path: this Compose version's
                // DrawScope has no drawOutline.
                fun insetStroke(centreDepth: Float, width: Float, color: Color, alpha: Float) {
                    val outline = shape.createOutline(
                        Size(
                            size.width - centreDepth * 2f,
                            size.height - centreDepth * 2f
                        ),
                        layoutDirection,
                        this
                    )
                    val path = Path().apply {
                        when (outline) {
                            is Outline.Rectangle -> addRect(outline.rect)
                            is Outline.Rounded -> addRoundRect(outline.roundRect)
                            is Outline.Generic -> addPath(outline.path)
                        }
                    }
                    translate(centreDepth, centreDepth) {
                        drawPath(
                            path,
                            color = color,
                            alpha = alpha,
                            style = Stroke(width)
                        )
                    }
                }
                insetStroke(
                    centreDepth = stroke / 2f,
                    width = stroke,
                    color = if (ring) glowColor else ringColor,
                    alpha = a
                )
                // Dark keyline just inside the ring (1.23.9):
                // on bright poster art the white/accent ring
                // alone could thin into the picture; the
                // keyline separates ring from art at TV
                // distance. Drawn only, no layout, no focus
                // change.
                val keyline = 1.5.dp.toPx()
                insetStroke(
                    centreDepth = stroke + keyline / 2f,
                    width = keyline,
                    color = Color.Black,
                    alpha = 0.45f * a
                )
            }
        }
        .graphicsLayer {
            val s = scale.value
            scaleX = s
            scaleY = s
        }
}

/**
 * *pill* focus (spec §3.4): solid white fill + scale 1.04,
 * on [TvMotion]'s focus spring in and its quick tween out.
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
    shape: Shape = PillShape,
    // 1.22.13: controls whose SELECTED/resting state must
    // never look focused (Settings login + primary tracker,
    // owner: primary white while unselected — the default
    // accent IS white) pass Color.White here and rest on a
    // normal surface: white means focused, only focused.
    // Every existing caller keeps the accent fill exactly.
    focusedFill: Color = AccentStore.current.color
): Modifier {
    var focused by remember { mutableStateOf(false) }
    val scale = animateFloatAsState(
        // Patch D: Reduced/Off never scale (fade-only/static).
        targetValue = if (focused && !TvMotion.reduced) 1.05f else 1f,
        animationSpec = if (
            com.xanyme.app.ui.components
                .TvEntryMotionFreeze.frozen()
        ) {
            snap()
        } else if (focused) {
            TvMotion.FocusIn
        } else {
            TvMotion.FocusOut
        },
        label = "tvPillScale"
    )
    // Fill fades with the scale — it used to snap white
    // around the animated grow.
    val fill = animateColorAsState(
        targetValue = if (focused) focusedFill else Color.Transparent,
        animationSpec = snap(), // 1.22.55: ring/shadow snap, no ghost outline (row 343 rule, now universal),
        label = "tvPillFill"
    )
    // 1.22.11 fresh review (owner: TV Settings AniList/MAL
    // primary-tracker buttons "not selecting"): the focused
    // fill is the accent, and a SELECTED segment/pill rests
    // on the same accent — focus and selection were the
    // same picture, so the viewer could not tell where he
    // was or what was chosen. The frame's focus colour
    // (white on dark, near-black on light) now rings the
    // focused pill on top of the accent fill.
    val ringAlpha = animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = snap(), // 1.22.55: ring/shadow snap, no ghost outline (row 343 rule, now universal),
        label = "tvPillRing"
    )
    return this
        .onFocusChanged { state -> focused = state.isFocused || state.hasFocus }
        .background(fill.value, shape)
        // 1.23.9 clearer inset ring: 3→3.5dp, drawn inside
        // the pill bounds, never clipped by a row viewport.
        .border(
            3.5.dp,
            TvColors.FocusRing.copy(alpha = ringAlpha.value),
            shape
        )
        .graphicsLayer {
            val s = scale.value
            scaleX = s
            scaleY = s
        }
}

/**
 * *box* focus (spec §3.4): white border 2.5 + white 8% fill +
 * shadow black 50% blur 14 falling 6 below, scale 1.08, on
 * [TvMotion]'s focus spring in and its quick tween out.
 * [shape] defaults to the frame's button radius, 10.
 */
@Composable
fun Modifier.tvBoxFocus(
    shape: Shape = BoxShape,
    // 1.22.2: white-filled buttons (Details Resume) pass a
    // black border + no wash — the default white border and
    // white 8% fill on a white button washed its text out
    // and hid focus entirely (owner TV photo).
    focusedBorder: Color = AccentStore.current.color,
    focusedFill: Color = TvColors.FocusRing.copy(alpha = 0.08f),
    focusedScale: Float = 1.05f
): Modifier {
    var focused by remember { mutableStateOf(false) }
    val scale = animateFloatAsState(
        targetValue = if (focused && !TvMotion.reduced) {
            if (focusedScale <= 1f) 1f else 1.05f
        } else {
            1f
        },
        animationSpec = if (
            com.xanyme.app.ui.components
                .TvEntryMotionFreeze.frozen()
        ) {
            snap()
        } else if (focused) {
            TvMotion.FocusIn
        } else {
            TvMotion.FocusOut
        },
        label = "tvBoxScale"
    )
    // Ring, wash and shadow fade/grow on the focus clock
    // with the scale — all three used to snap.
    val ringAlpha = animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = snap(), // 1.22.55: ring/shadow snap, no ghost outline (row 343 rule, now universal),
        label = "tvBoxRing"
    )
    val elevation = animateDpAsState(
        targetValue = if (focused) 14.dp else 0.dp,
        animationSpec = snap(), // 1.22.55: ring/shadow snap, no ghost outline (row 343 rule, now universal),
        label = "tvBoxElevation"
    )
    return this
        .onFocusChanged { state -> focused = state.isFocused || state.hasFocus }
        .shadow(
            elevation = elevation.value,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.5f),
            spotColor = Color.Black.copy(alpha = 0.5f)
        )
        .background(
            focusedFill.copy(alpha = focusedFill.alpha * ringAlpha.value),
            shape
        )
        // 1.23.9 clearer inset ring: 3→3.5dp inside bounds.
        .border(
            3.5.dp,
            focusedBorder.copy(alpha = focusedBorder.alpha * ringAlpha.value),
            shape
        )
        .graphicsLayer {
            val s = scale.value
            scaleX = s
            scaleY = s
        }
}

/**
 * *row* focus (spec §3.4): the accent halo — [accent] fill at
 * 10% + full [accent] border, width 2, NO scale and no
 * inversion. The halo fades on the focus clock.
 */
@Composable
fun Modifier.tvRowFocus(accent: Color): Modifier {
    var focused by remember { mutableStateOf(false) }
    val haloAlpha = animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = snap(), // 1.22.55: ring/shadow snap, no ghost outline (row 343 rule, now universal),
        label = "tvRowHalo"
    )
    return this
        .onFocusChanged { state -> focused = state.isFocused || state.hasFocus }
        .background(accent.copy(alpha = com.xanyme.app.ui.theme.DesignTokens.StateFocus * haloAlpha.value), RowShape)
        .border(
            2.dp,
            accent.copy(alpha = haloAlpha.value),
            RowShape
        )
}
