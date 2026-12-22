package com.xanyme.app.ui.tv

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xanyme.app.ui.theme.motionStagger
import kotlin.math.roundToInt

/**
 * Surface motion for the TV face (1.16.0): the hero stage, the
 * rail's expansion, image arrival and row entrances. Every
 * duration and curve comes from [TvMotion] — this file owns
 * mechanisms, not numbers — so the reduced-motion flag
 * collapses these too: specs route through TvMotion.enter /
 * exit / Settle, and the one mechanism that cannot (the
 * placeholder's breathing loop) checks the flag itself and
 * rests still while it is set.
 */

// ── Hero ─────────────────────────────────────────────────────────

/**
 * The stage for the rotating Home hero. Two AnimatedContents
 * share one key:
 *  - backdrop — cross-fades 700 ms, new art over old
 *    ([TvMotion.heroBackdrop])
 *  - content — title / meta rise and fade ([TvMotion.heroText])
 * Prev / Next / the rotation timer all just change [item];
 * a change mid-fade retargets cleanly.
 *
 * IMPORTANT: keep anything FOCUSABLE (Play, More Info, the
 * Prev/Next pills, the dots' row) OUTSIDE the stage, as
 * siblings in the hero Box. AnimatedContent disposes the
 * outgoing content, so a focused control inside it would lose
 * focus every time the hero rotates. Text and art are
 * non-interactive, so they are safe to swap.
 *
 * [item] is the content key — pass a stable id, not an index,
 * if the list can reorder.
 */
@Composable
fun <T> TvHeroStage(
    item: T,
    modifier: Modifier = Modifier,
    // 1.22.2: stable identity (media id) — a republished
    // list handing over a fresh-but-equal item object must
    // not restart the transition and ghost two titles.
    contentKey: (T) -> Any = { it as Any },
    backdrop: @Composable (T) -> Unit,
    content: @Composable (T) -> Unit,
) {
    Box(modifier) {
        AnimatedContent(
            targetState = item,
            contentKey = contentKey,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = TvMotion.heroBackdrop(),
            label = "heroBackdrop",
        ) { backdrop(it) }
        AnimatedContent(
            targetState = item,
            contentKey = contentKey,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = TvMotion.heroText(),
            label = "heroText",
        ) { content(it) }
    }
}

/**
 * Pager dots WITHOUT animating their size (that would be
 * layout). The active dot brightens and grows 25% with a
 * transform; inactive dots rest at 40% alpha. Apply to each
 * dot's existing Box, on top of its current styling.
 */
@Composable
fun Modifier.tvHeroDot(active: Boolean): Modifier {
    // Patch D hero indicator: alpha + grow in On, 80 ms
    // alpha-only in Reduced, static in Off (the dot's
    // width/alpha states still read active vs inactive).
    val p = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = TvMotion.enter(TvMotion.Duration.Short),
        label = "heroDot",
    )
    val travel = com.xanyme.app.ui.theme.MotionPolicy
        .travelAllowed(com.xanyme.app.ui.theme.XMotion.mode)
    return graphicsLayer {
        alpha = 0.4f + 0.6f * p.value
        val s = if (travel) 1f + 0.25f * p.value else 1f
        scaleX = s
        scaleY = s
    }
}

// ── Rail ─────────────────────────────────────────────────────────


/**
 * The rail container's width, interpolated in the LAYOUT
 * PHASE ONLY (the progress lambda is read there — no
 * recomposition while the rail glides). This is the motion
 * system's one bounded size animation: the rail overlays the
 * content, so nothing beside it is re-measured. Endpoints are
 * the caller's — the rail passes its design units through
 * `du`, so the width follows the frame's scale like every
 * other rail measure.
 */
fun Modifier.tvRailWidth(progress: () -> Float, collapsed: Dp, expanded: Dp): Modifier =
    layout { measurable, constraints ->
        val from = collapsed.roundToPx()
        val to = expanded.roundToPx()
        val w = (from + (to - from) * progress()).roundToInt()
            .coerceIn(constraints.minWidth, constraints.maxWidth)
        val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
        layout(w, placeable.height) { placeable.place(0, 0) }
    }

/**
 * Rail text (item labels, the viewer's name). Fades in only in
 * the last 65% of the expand and out in the first 35% of the
 * collapse, so words are never squashed by a narrowing rail;
 * drifts 10 dp horizontally for a sense of unfolding.
 */
fun Modifier.tvRailLabel(progress: () -> Float): Modifier = graphicsLayer {
    val p = progress()
    alpha = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
    translationX = -(1f - p) * 10.dp.toPx()
}

// ── Generic ──────────────────────────────────────────────────────


// ── Images ───────────────────────────────────────────────────────

/**
 * Image arrival: a short fade ONLY (1.22.55 patch 1).
 * The old 450 ms fade + 4% settle-down scale ran on
 * every poster of a cold page entry (Search -> Home
 * above all) — dozens of simultaneous zooms over a
 * heavy first composition read as the page itself
 * zooming/ghosting at dropped TV frames. Drive
 * [loaded] from the image loader's success callback;
 * cached images reporting success on frame one skip
 * the fade — the state starts at its target.
 */
@Composable
fun Modifier.tvImageReveal(loaded: Boolean): Modifier {
    val p = animateFloatAsState(
        targetValue = if (loaded) 1f else 0f,
        animationSpec = TvMotion.enter(TvMotion.Duration.Short),
        label = "imageReveal",
    )
    return graphicsLayer { alpha = p.value }
}

/**
 * Placeholder breathing — alpha-only, 1.1 s, and it stops as
 * soon as the modifier stops being applied. Under reduced
 * motion there is no breathing: the placeholder rests at a
 * steady mid alpha.
 */
@Composable
fun Modifier.tvPlaceholderPulse(): Modifier {
    if (!com.xanyme.app.ui.theme.MotionPolicy.loopAllowed(
            com.xanyme.app.ui.theme.XMotion.mode
        )
    ) {
        return graphicsLayer { alpha = 0.78f }
    }
    val t = rememberInfiniteTransition(label = "placeholder")
    val a = t.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse),
        label = "placeholderAlpha",
    )
    return graphicsLayer { alpha = a.value }
}

/**
 * Entrance for the first [maxSteps] items of a row/grid:
 * a short fade ONLY, each 25 ms after the previous
 * (1.22.55 patch 1). The old 18 dp rise + 450 ms fade
 * replayed on EVERY Home entry (replayKey is the row
 * title, constant) — moving posters/titles over the
 * page beneath while the cold composition dropped
 * frames is the ghost the owner reported checking
 * pages. Nothing translates now; the fade runs over
 * the opaque page background. Items beyond [maxSteps]
 * appear instantly, so scrolling is never delayed.
 */
@Composable
fun Modifier.tvEnterStagger(index: Int, replayKey: Any? = Unit, maxSteps: Int = 4): Modifier {
    // One stagger system: tiny rise on the entrance
    // clock, first visible cards only (cap 4 TV, halved
    // weak), once per generation, none in Reduced/Off,
    // and never for items composed later by D-pad
    // scroll — those rest exactly in place.
    if (index >= maxSteps) return this
    return motionStagger(index, "tv:$replayKey:$index", isTv = true)
}
