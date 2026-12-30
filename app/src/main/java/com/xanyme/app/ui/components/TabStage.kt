package com.xanyme.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.xanyme.app.ui.theme.CurtainRetarget
import com.xanyme.app.ui.theme.EntranceClock
import com.xanyme.app.ui.theme.LocalEntranceClock
import com.xanyme.app.ui.theme.LocalTabStageInteractive
import com.xanyme.app.ui.theme.MotionPolicy
import com.xanyme.app.ui.theme.TabTransitionKind
import com.xanyme.app.ui.theme.XMotion

/**
 * 1.22.72 two-slot tab stage: the six doors live OUT of
 * NavHost (drills — Details/Search/Player/Manage/… — stay
 * in it, pushed over this stage). Exactly one tab is
 * composed at rest; a switch composes at most two.
 *
 * Feels (MotionPolicy.tabPlan): Full = directional opaque
 * curtain — both pages stationary and fully opaque, only
 * the clip edge travels (~270 ms); Reduced = stationary
 * opaque veil that covers, swaps the tab atomically under
 * full cover, then reveals (~140 ms); Off / TV Auto =
 * instant cut. No page is ever faded, so no frame can show
 * two pages printing through each other or a black flash.
 *
 * Interruption: the latest tap always wins and nothing
 * snaps — reversing animates the same progress back, a
 * third tab swaps under the clip by
 * MotionPolicy.curtainRetarget with edge and direction
 * untouched, re-tapping the incoming tab during a
 * reverse resumes it, and a veil retarget re-covers
 * from its current alpha. While a switch runs, BOTH slots
 * are input/focus/semantics-blocked (the nav bar/rail
 * outside the stage stays live for retargeting), Back is
 * swallowed, and LocalTabStageInteractive stands the tab
 * screens' own Back handlers down. Focus therefore lands
 * only after settle, when [onSettledRoute] publishes the
 * new route (TV shell/coordinator route flips then, not
 * at tap time).
 *
 * Each tab's saveable state (Settings section/query,
 * scroll positions that are rememberSaveable) is held by
 * a SaveableStateHolder keyed by route, so leaving and
 * returning restores the tab's place without keeping all
 * six trees composed. No pager: a pager would keep
 * neighbours composed and fight D-pad focus.
 */
private class TabStageState(initial: String) {
    var base by mutableStateOf(initial)
    var incoming by mutableStateOf<String?>(null)
    var veilPending by mutableStateOf<String?>(null)
    var target by mutableStateOf(initial)
    var settled by mutableStateOf(initial)
    var direction by mutableStateOf(1)
    var kind by mutableStateOf(TabTransitionKind.Instant)
    var reversing by mutableStateOf(false)
    var transitioning by mutableStateOf(false)
    var transitionId by mutableStateOf(0)
    var progress by mutableStateOf(Animatable(0f))
    var veil by mutableStateOf(Animatable(0f))
    // Premium Spring inner-life clock: 0 at switch start,
    // 1 at settle. Incoming slot reads it; base rests 1.
    var entrance by mutableStateOf(Animatable(1f))
    var begun by mutableStateOf(false)
}

/** Shared at-rest entrance clock (progress 1). */
private val REST_CLOCK = Animatable(1f)

private class CurtainShape(
    private val progress: Float,
    private val direction: Int
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val (left, right) = MotionPolicy.curtainClip(
            progress, direction, size.width
        )
        // Rounded leading edge (1.23.0): the travelling
        // edge is a soft curve, not a straight vertical
        // line wiping the page. Radius is 0 at both
        // ends (MotionPolicy), so settle is a full
        // square. The page inside stays opaque.
        val radius = with(density) {
            MotionPolicy.curtainLeadingRadiusDp(progress)
                .dp.toPx()
        }.coerceAtMost((right - left) / 2f)
            .coerceAtMost(size.height / 2f)
        if (radius <= 0.5f) {
            return Outline.Rectangle(
                Rect(left, 0f, right, size.height)
            )
        }
        val path = Path()
        if (direction >= 0) {
            // Reveal from the right; leading edge = left.
            path.moveTo(left + radius, 0f)
            path.lineTo(right, 0f)
            path.lineTo(right, size.height)
            path.lineTo(left + radius, size.height)
            path.quadraticBezierTo(
                left, size.height,
                left, size.height - radius
            )
            path.lineTo(left, radius)
            path.quadraticBezierTo(
                left, 0f, left + radius, 0f
            )
        } else {
            // Reveal from the left; leading edge = right.
            path.moveTo(left, 0f)
            path.lineTo(right - radius, 0f)
            path.quadraticBezierTo(
                right, 0f, right, radius
            )
            path.lineTo(right, size.height - radius)
            path.quadraticBezierTo(
                right, size.height,
                right - radius, size.height
            )
            path.lineTo(left, size.height)
            path.close()
        }
        return Outline.Generic(path)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.tabSlotBlocked(blocked: Boolean): Modifier =
    if (!blocked) {
        this
    } else {
        this
            .clearAndSetSemantics { }
            .focusProperties {
                enter = { androidx.compose.ui.focus.FocusRequester.Cancel }
            }
            .focusGroup()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                            .changes.forEach { it.consume() }
                    }
                }
            }
    }

/** D-pad/Centre keys are swallowed while a page switch
 *  runs, if focus is still inside the switching pages
 *  (the rail/nav outside the stage keeps its keys, so
 *  retargeting still works). Back is NOT consumed here —
 *  the BackHandlers own it. Pointer/focus-enter/semantics
 *  blocking alone left a focused row activatable by OK
 *  during the curtain (fresh review, stage gaps). */
private fun Modifier.switchKeyBlock(blocked: Boolean): Modifier =
    if (!blocked) {
        this
    } else {
        this.onPreviewKeyEvent { event ->
            // Down AND up: a Centre up alone can complete
            // a click whose down landed before the switch.
            event.key in setOf(
                Key.DirectionUp, Key.DirectionDown,
                Key.DirectionLeft, Key.DirectionRight,
                Key.DirectionCenter, Key.Enter,
                Key.NumPadEnter
            )
        }
    }

@Composable
fun TabStage(
    selectedRoute: String,
    order: List<String>,
    kind: TabTransitionKind,
    background: Color,
    onSettledRoute: (String) -> Unit,
    content: @Composable (String) -> Unit
) {
    val state = remember { TabStageState(selectedRoute) }
    val holder = rememberSaveableStateHolder()
    val focusManager = LocalFocusManager.current
    var stageHasFocus by remember { mutableStateOf(false) }

    fun indexOf(route: String): Int =
        order.indexOf(route).takeIf { it >= 0 } ?: 0

    fun settleInstantly(route: String) {
        state.base = route
        state.incoming = null
        state.veilPending = null
        state.target = route
        state.settled = route
        state.reversing = false
        state.transitioning = false
        state.progress = Animatable(0f)
        state.veil = Animatable(0f)
        state.entrance = Animatable(1f)
        state.transitionId++
    }

    // Retarget synchronously in composition (the
    // homeEntryGuard pattern): the incoming slot must be
    // composed in the same frame the tap lands, or the
    // pill clock and the curtain clock start a frame apart.
    remember(selectedRoute, kind) {
        when {
            !state.begun -> {
                state.begun = true
                state.kind = kind
                settleInstantly(selectedRoute)
            }
            kind == TabTransitionKind.Instant -> {
                state.kind = kind
                if (selectedRoute != state.settled ||
                    state.transitioning
                ) {
                    settleInstantly(selectedRoute)
                }
            }
            kind != state.kind && state.transitioning -> {
                // Mode flipped mid-switch (Settings toggle):
                // finish at the latest target rather than
                // converting clocks mid-flight.
                state.kind = kind
                settleInstantly(selectedRoute)
            }
            selectedRoute == state.target -> {
                state.kind = kind
            }
            kind == TabTransitionKind.Curtain -> {
                state.kind = kind
                when (
                    MotionPolicy.curtainRetarget(
                        base = state.base,
                        incoming = state.incoming,
                        target = selectedRoute,
                        progress = state.progress.value,
                        currentTarget = state.target,
                        reversing = state.reversing
                    )
                ) {
                    CurtainRetarget.AlreadyTarget -> Unit
                    CurtainRetarget.ReverseToBase -> {
                        // Entrance re-derives from the
                        // curtain progress on EVERY
                        // retarget, so the uniform page
                        // rise can never lag/snap behind
                        // the clip edge.
                        state.entrance =
                            Animatable(state.progress.value)
                        state.target = state.base
                        state.reversing = true
                        state.transitioning = true
                        state.transitionId++
                    }
                    CurtainRetarget.ResumeIncoming -> {
                        // Re-tap of the incoming tab during a
                        // reverse: head back to it from the
                        // current progress, same edge, and
                        // the entrance resets to that same
                        // progress (no stale reverse value).
                        state.entrance =
                            Animatable(state.progress.value)
                        state.target = selectedRoute
                        state.reversing = false
                        state.transitioning = true
                        state.transitionId++
                    }
                    CurtainRetarget.SwapIncomingUnderClip -> {
                        if (state.incoming == null) {
                            state.progress = Animatable(0f)
                            state.entrance = Animatable(0f)
                        } else if (state.progress.value > 0.85f) {
                            // Near-fully revealed: promote
                            // incoming to base (invisible)
                            // and curtain fresh to the third
                            // tab — swapping under the clip
                            // here popped the whole page.
                            state.base = state.incoming!!
                            state.settled = state.base
                            state.progress = Animatable(0f)
                            state.entrance = Animatable(0f)
                        }
                        if (state.incoming != null &&
                            state.progress.value > 0f
                        ) {
                            // Mid-flight swap to a third
                            // tab: the NEW page's entrance
                            // resets to the curtain's
                            // current progress instead of
                            // inheriting the old page's
                            // near-settled clock (which
                            // left it with no rise, or a
                            // snap when the clock rested).
                            state.entrance = Animatable(
                                state.progress.value
                            )
                        }
                        // Direction is decided only at
                        // progress 0; mid-flight the running
                        // edge side is kept (no teleport).
                        state.direction =
                            MotionPolicy.curtainDirection(
                                currentDirection = state.direction,
                                progress = state.progress.value,
                                baseIndex = indexOf(state.base),
                                targetIndex = indexOf(selectedRoute)
                            )
                        state.incoming = selectedRoute
                        state.target = selectedRoute
                        state.reversing = false
                        state.transitioning = true
                        state.transitionId++
                    }
                }
            }
            else -> {
                // Veil: only the pending target changes; the
                // driver re-covers from the current alpha, so
                // a rapid tap never snaps the veil.
                // Rest until the driver snaps entrance
                // at the atomic swap; a stale 0 left by
                // a curtain reverse would sink the old
                // page during the cover. A veil retarget
                // mid-reveal keeps its current rise value
                // instead — resetting it would snap the
                // still-visible page upward.
                val veilRetarget = state.transitioning &&
                    state.kind == TabTransitionKind.Veil
                state.kind = kind
                state.entrance = Animatable(
                    if (veilRetarget) {
                        state.entrance.value.coerceIn(0f, 1f)
                    } else {
                        1f
                    }
                )
                state.veilPending = selectedRoute
                state.target = selectedRoute
                state.reversing = false
                state.transitioning = true
                state.transitionId++
            }
        }
        selectedRoute to kind
    }

    LaunchedEffect(state.transitionId) {
        if (state.transitionId == 0 || !state.transitioning) {
            return@LaunchedEffect
        }
        val myTransitionId = state.transitionId
        // Focus inside the leaving page must not keep
        // driving it; focus on the rail/nav (outside the
        // stage) is untouched.
        if (stageHasFocus) focusManager.clearFocus()
        try {
            when (state.kind) {
                TabTransitionKind.Instant -> {
                    state.incoming?.let { state.base = it }
                    state.incoming = null
                    state.veilPending?.let { state.base = it }
                    state.veilPending = null
                    state.reversing = false
                }
                TabTransitionKind.Curtain -> {
                    val anim = state.progress
                    if (state.reversing) {
                        // Spring back on the same edge; inner
                        // life reverses with it, nothing snaps.
                        anim.animateTo(
                            0f,
                            spring(
                                dampingRatio = 0.95f,
                                stiffness = 460f
                            )
                        )
                        state.incoming = null
                        state.reversing = false
                    } else {
                        anim.animateTo(
                            1f,
                            spring(
                                dampingRatio = 0.92f,
                                stiffness = 420f
                            )
                        )
                        state.incoming?.let { state.base = it }
                        state.incoming = null
                    }
                }
                TabTransitionKind.Veil -> {
                    val anim = state.veil
                    // Cover (from wherever the veil currently is),
                    // swap atomically at full cover, reveal.
                    val coverDistance = 1f - anim.value
                    if (coverDistance > 0f) {
                        anim.animateTo(
                            1f,
                            tween(
                                (MotionPolicy.VEIL_HALF_MS * coverDistance)
                                    .toInt().coerceAtLeast(1),
                                easing = XMotion.Standard
                            )
                        )
                    }
                    state.veilPending?.let { state.base = it }
                    state.veilPending = null
                    // Entrance snap AT the atomic swap, under
                    // full cover — a parallel fixed delay
                    // landed after reveal on rapid retargets
                    // and the header jumped (fresh review).
                    state.entrance.snapTo(0f)
                    if (anim.value > 0f) {
                        anim.animateTo(
                            0f,
                            tween(
                                (MotionPolicy.VEIL_HALF_MS *
                                    anim.value).toInt()
                                    .coerceAtLeast(1),
                                easing = XMotion.Standard
                            )
                        )
                    }
                }
            }
        } finally {
            // Never strand transitioning = true (which blocks TV rail
            // Right/OK permanently) unless a newer transition took over.
            if (state.transitionId == myTransitionId) {
                state.settled = state.base
                state.transitioning = false
            }
        }
    }

    // Uniform whole-page life runs PARALLEL to the
    // switch on the SAME spring as the curtain, so it
    // settles with the clip edge instead of finishing
    // after it and snapping to rest. Retarget cancels
    // and re-aims from the reset entrance value (see
    // the retarget block); D-pad/touch never wait on
    // decoration (TV audit).
    LaunchedEffect(state.transitionId) {
        if (state.transitionId == 0 || !state.transitioning) {
            return@LaunchedEffect
        }
        when (state.kind) {
            TabTransitionKind.Curtain -> {
                if (state.reversing) {
                    // Page sinks uniformly as the edge
                    // retreats. No snap back to 1: the
                    // next retarget resets entrance, and
                    // snapping here could jump a still-
                    // visible sliver of the incoming page.
                    state.entrance.animateTo(
                        0f,
                        spring(
                            dampingRatio = 0.95f,
                            stiffness = 460f
                        )
                    )
                } else {
                    state.entrance.animateTo(
                        1f,
                        spring(
                            dampingRatio = 0.92f,
                            stiffness = 420f
                        )
                    )
                }
            }
            TabTransitionKind.Veil -> {
                // Wait for the atomic swap (driver snaps
                // entrance to 0 and clears veilPending),
                // then the tiny uniform rise runs with
                // the reveal. Waiting on the pending flag
                // — not the entrance value — survives a
                // stale entrance left by a prior reverse.
                while (state.veilPending != null &&
                    state.transitioning
                ) {
                    kotlinx.coroutines.delay(8L)
                }
                state.entrance.animateTo(
                    1f,
                    tween(
                        MotionPolicy.VEIL_MS,
                        easing = XMotion.Decelerate
                    )
                )
            }
            TabTransitionKind.Instant -> Unit
        }
    }

    // Publish settle synchronously after composition:
    // focus timing starts a frame earlier than an effect.
    androidx.compose.runtime.SideEffect {
        onSettledRoute(state.settled)
    }

    // A Back press mid-switch is swallowed: it must not
    // exit the app or act on the leaving page. The switch
    // is at most ~270 ms; the next press works normally.
    BackHandler(enabled = state.transitioning) { }

    val blocked = state.transitioning
    val progressAnim = state.progress
    val veilAnim = state.veil
    val entranceAnim = state.entrance
    val stageKind = state.kind
    val direction = state.direction
    val density = LocalDensity.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .switchKeyBlock(blocked)
            .onFocusChanged { stageHasFocus = it.hasFocus }
    ) {
        // Slots are KEYED BY ROUTE in one parent: when the
        // curtain settles and the incoming tab becomes the
        // base, its keyed group simply moves to the base
        // position — the page is NOT remounted (remember
        // state, focus nodes, image loads and effects all
        // survive settle; only saveable state survived the
        // old two-position shape, which flashed at settle).
        // The incoming slot is a stationary opaque page
        // revealed by the travelling clip edge; progress is
        // read inside graphicsLayer (draw phase), so the
        // pages are not recomposed per frame by the clock.
        val slotRoutes = listOfNotNull(state.base, state.incoming)
        for (route in slotRoutes) {
            key(route) {
                val isIncoming = route == state.incoming
                // Entrance clock REMEMBERED BY TRANSITION:
                // bornAtMs is this switch's start, not the
                // last recomposition (the unremembered
                // clock made the stagger window timing
                // luck). A retarget bumps transitionId and
                // every slot gets a fresh clock; settle
                // keeps the same clock at rest, so nothing
                // snaps or replays on scroll-back.
                val entranceClock = remember(state.transitionId) {
                    EntranceClock(
                        progress = if (
                            isIncoming ||
                            stageKind == TabTransitionKind.Veil
                        ) {
                            entranceAnim
                        } else {
                            // Settled base rests at 1.
                            REST_CLOCK
                        },
                        kind = stageKind,
                        generation = state.transitionId,
                        // Stagger only on the arriving
                        // side, never base/reversing.
                        allowStagger = isIncoming &&
                            !state.reversing
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (isIncoming) {
                                clip = true
                                shape = CurtainShape(
                                    progressAnim.value, direction
                                )
                            } else {
                                clip = false
                            }
                        }
                        .background(background)
                        .clipToBounds()
                        .tabSlotBlocked(blocked)
                ) {
                    // ONE uniform whole-page rise: hero,
                    // header, rows and cards move together
                    // inside the opaque clipped slot, so
                    // nothing inside can draw over a
                    // neighbour (the 1.22.73 defect was
                    // unequal inner offsets). The slot
                    // background fills the strip the page
                    // rises from; clipToBounds keeps the
                    // pushed-down bottom inside the slot.
                    // Base page during a curtain rests;
                    // veil page rises tiny after the swap.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val arriving = isIncoming ||
                                    stageKind ==
                                    TabTransitionKind.Veil
                                val rise = if (arriving) {
                                    MotionPolicy.pageRiseDp(
                                        entranceAnim.value,
                                        stageKind
                                    )
                                } else {
                                    0f
                                }
                                translationY = with(density) {
                                    rise.dp.toPx()
                                }
                                // Spatial settle (1.23.0):
                                // opaque incoming page
                                // scales 0.985 -> 1 and
                                // travels in from its own
                                // side on the same clock
                                // as the rise. Alpha never
                                // drops, so no text blends;
                                // focus publish timing is
                                // unchanged (settle only).
                                if (arriving) {
                                    val s = MotionPolicy
                                        .pageScale(
                                            entranceAnim.value,
                                            stageKind
                                        )
                                    scaleX = s
                                    scaleY = s
                                    translationX = direction *
                                        with(density) {
                                            MotionPolicy
                                                .pageTravelDp(
                                                    entranceAnim
                                                        .value,
                                                    stageKind
                                                ).dp.toPx()
                                        }
                                }
                            }
                    ) {
                        holder.SaveableStateProvider(route) {
                            CompositionLocalProvider(
                                LocalTabStageInteractive provides !blocked,
                                LocalEntranceClock provides entranceClock
                            ) {
                                content(route)
                            }
                        }
                    }
                }
            }
        }
        // Depth shadow at the curtain's leading edge
        // (1.23.0): a soft dark gradient on the
        // outgoing side of the edge, plus the outgoing
        // page dimming a touch under the incoming one.
        // Draw-phase only (progress read in the Canvas
        // lambda); neither page's alpha ever drops.
        if (state.kind == TabTransitionKind.Curtain &&
            state.transitioning &&
            state.incoming != null
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val p = progressAnim.value.coerceIn(0f, 1f)
                if (p > 0f && p < 1f) {
                    // Outgoing dim over the not-yet-covered
                    // part only.
                    val (clipLeft, clipRight) =
                        MotionPolicy.curtainClip(
                            p, direction, size.width
                        )
                    val dim = MotionPolicy.baseDimAlpha(p)
                    if (direction >= 0) {
                        drawRect(
                            color = Color.Black
                                .copy(alpha = dim),
                            topLeft = Offset.Zero,
                            size = Size(clipLeft, size.height)
                        )
                    } else {
                        drawRect(
                            color = Color.Black
                                .copy(alpha = dim),
                            topLeft = Offset(clipRight, 0f),
                            size = Size(
                                size.width - clipRight,
                                size.height
                            )
                        )
                    }
                    val shadowW = 28.dp.toPx()
                    val edgeX = if (direction >= 0) {
                        clipLeft
                    } else {
                        clipRight
                    }
                    val shadowLeft = if (direction >= 0) {
                        (edgeX - shadowW).coerceAtLeast(0f)
                    } else {
                        edgeX
                    }
                    val shadowRight = if (direction >= 0) {
                        edgeX
                    } else {
                        (edgeX + shadowW)
                            .coerceAtMost(size.width)
                    }
                    if (shadowRight > shadowLeft) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = if (direction >= 0) {
                                    listOf(
                                        Color.Transparent,
                                        Color.Black.copy(
                                            alpha = 0.28f
                                        )
                                    )
                                } else {
                                    listOf(
                                        Color.Black.copy(
                                            alpha = 0.28f
                                        ),
                                        Color.Transparent
                                    )
                                },
                                startX = shadowLeft,
                                endX = shadowRight
                            ),
                            topLeft = Offset(shadowLeft, 0f),
                            size = Size(
                                shadowRight - shadowLeft,
                                size.height
                            )
                        )
                    }
                }
            }
        }
        // Stationary opaque veil (Reduced): covers, the
        // base swaps under it, then it reveals. It blocks
        // input while it is up; semantics are cleared so
        // accessibility never reads the covered page as
        // the arrived one mid-swap.
        if (state.kind == TabTransitionKind.Veil &&
            state.transitioning
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = veilAnim.value }
                    .background(background)
                    .clearAndSetSemantics { }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(
                                    PointerEventPass.Initial
                                ).changes.forEach { it.consume() }
                            }
                        }
                    }
            )
        }
    }
}

/**
 * Drill transition gate: wraps the NavHost. The NavHost
 * cut has already swapped the destination (one tree,
 * always); this gate carries the feel with a stationary
 * opaque overlay — Full reveals the stationary page
 * with a travelling clip edge (push from the right, pop
 * from the left; no displaced page, no background band),
 * Reduced reveals under the opaque veil, Off/TV-Auto
 * cuts. The page itself never fades and never moves.
 *
 * Fresh-review fixes over the old DrillVeil overlay:
 *  - the cover is armed SYNCHRONOUSLY in composition on
 *    the route-change frame (the old effect-armed veil
 *    let the new page flash visible for one frame, then
 *    covered it);
 *  - while the gate runs, the page under it is blocked
 *    on every road — pointer, D-pad/Centre keys, focus
 *    entry and semantics — so nothing can be activated
 *    or read before it is actually revealed (focus
 *    claims retry and land after the gate lifts);
 *  - returning to the tab stage and entering/leaving
 *    the player are never gated (MotionPolicy
 *    .drillGateKind), so the stage veil/curtain is never
 *    doubled by a second veil on top of it.
 */
private class DrillGateState {
    var prevKey: Any? = null
    var prevRoute: String? = null
    var prevDepth: Int = 0
    var gateKind by mutableStateOf(TabTransitionKind.Instant)
    var direction by mutableStateOf(1)
    var active by mutableStateOf(false)
    var gateId by mutableStateOf(0)
    var progress by mutableStateOf(Animatable(0f))
}

/** The opaque cover left over the not-yet-revealed part
 *  of a drill page: push reveals from the right edge
 *  leftwards, pop mirrors it. */
private class DrillCoverShape(
    private val progress: Float,
    private val direction: Int
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val p = progress.coerceIn(0f, 1f)
        val rect = if (direction >= 0) {
            Rect(0f, 0f, size.width * (1f - p), size.height)
        } else {
            Rect(size.width * p, 0f, size.width, size.height)
        }
        // Same soft leading edge as the tab curtain
        // (1.23.0): the cover's travelling edge is
        // rounded mid-flight, square at both ends.
        val radius = with(density) {
            MotionPolicy.curtainLeadingRadiusDp(p).dp.toPx()
        }.coerceAtMost(rect.width / 2f)
            .coerceAtMost(size.height / 2f)
        if (radius <= 0.5f) return Outline.Rectangle(rect)
        val path = Path()
        if (direction >= 0) {
            // Cover on the left; leading edge = right.
            path.moveTo(rect.left, 0f)
            path.lineTo(rect.right - radius, 0f)
            path.quadraticBezierTo(
                rect.right, 0f, rect.right, radius
            )
            path.lineTo(rect.right, size.height - radius)
            path.quadraticBezierTo(
                rect.right, size.height,
                rect.right - radius, size.height
            )
            path.lineTo(rect.left, size.height)
            path.close()
        } else {
            path.moveTo(rect.left + radius, 0f)
            path.lineTo(rect.right, 0f)
            path.lineTo(rect.right, size.height)
            path.lineTo(rect.left + radius, size.height)
            path.quadraticBezierTo(
                rect.left, size.height,
                rect.left, size.height - radius
            )
            path.lineTo(rect.left, radius)
            path.quadraticBezierTo(
                rect.left, 0f, rect.left + radius, 0f
            )
        }
        return Outline.Generic(path)
    }
}

@Composable
fun DrillTransitionGate(
    routeKey: Any?,
    route: String,
    stackDepth: Int,
    kind: TabTransitionKind,
    background: Color,
    content: @Composable () -> Unit
) {
    val state = remember { DrillGateState() }
    // Arm synchronously (the TabStage retarget pattern):
    // the cover must exist in the same frame the new
    // destination composes, or the page flashes first.
    remember(routeKey, route, kind) {
        if (state.prevKey == null) {
            state.prevKey = routeKey
            state.prevRoute = route
            state.prevDepth = stackDepth
        } else if (routeKey != state.prevKey) {
            state.gateKind = MotionPolicy.drillGateKind(
                kind, state.prevRoute, route
            )
            state.direction =
                if (stackDepth >= state.prevDepth) 1 else -1
            if (state.gateKind != TabTransitionKind.Instant) {
                state.progress = Animatable(0f)
                state.active = true
                state.gateId++
            } else {
                state.active = false
                // Player / back-to-stage: clock rests at 1
                // so nothing inside inherits a stale 0.
                state.progress = Animatable(1f)
            }
            state.prevKey = routeKey
            state.prevRoute = route
            state.prevDepth = stackDepth
        }
        routeKey
    }
    LaunchedEffect(state.gateId) {
        if (state.gateId == 0 || !state.active) {
            return@LaunchedEffect
        }
        when (state.gateKind) {
            TabTransitionKind.Curtain ->
                state.progress.animateTo(
                    1f,
                    spring(
                        dampingRatio = 0.9f,
                        stiffness = 400f
                    )
                )
            TabTransitionKind.Veil -> state.progress.animateTo(
                1f,
                tween(
                    MotionPolicy.VEIL_MS,
                    easing = XMotion.Decelerate
                )
            )
            TabTransitionKind.Instant -> Unit
        }
        state.active = false
    }
    val blocked = state.active
    val progressAnim = state.progress
    val gateKind = state.gateKind
    val direction = state.direction
    val density = LocalDensity.current
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // B Depth Push (Premium Spring, drills):
                    // the opaque incoming page settles in
                    // spatially under the travelling cover —
                    // small travel + tiny scale, alpha 1,
                    // never a displaced-page band (cover
                    // hides the trailing edge). Reduced:
                    // tiny travel only. Player never gated.
                    if (blocked) {
                        val p = progressAnim.value
                            .coerceIn(0f, 1f)
                        val travelDp = when (gateKind) {
                            TabTransitionKind.Curtain -> 44f
                            TabTransitionKind.Veil -> 10f
                            TabTransitionKind.Instant -> 0f
                        }
                        translationX = direction *
                            with(density) {
                                (travelDp * (1f - p)).dp.toPx()
                            }
                        // Tiny settle scale with the
                        // travel (1.23.0 spatial depth,
                        // opaque, alpha 1).
                        val s = MotionPolicy.pageScale(
                            p, gateKind
                        )
                        scaleX = s
                        scaleY = s
                    }
                }
                .switchKeyBlock(blocked)
                .tabSlotBlocked(blocked)
        ) {
            CompositionLocalProvider(
                // Remembered by gate: bornAtMs is the
                // push/pop start, so drill-row stagger
                // eligibility is measured from the gate,
                // not from a later recomposition.
                LocalEntranceClock provides remember(
                    state.gateId, progressAnim
                ) {
                    EntranceClock(
                        progress = progressAnim,
                        kind = gateKind,
                        generation = state.gateId
                    )
                },
                // Claim pause (TV audit P0-2): while the
                // gate blocks focus entry, the page host
                // claim must not burn its rung budget or
                // clear place memory against the block.
                LocalTabStageInteractive provides !blocked
            ) {
                content()
            }
        }
        if (blocked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (gateKind ==
                            TabTransitionKind.Curtain
                        ) {
                            clip = true
                            shape = DrillCoverShape(
                                progressAnim.value, direction
                            )
                        } else {
                            alpha = 1f - progressAnim.value
                        }
                    }
                    .background(background)
                    .clearAndSetSemantics { }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(
                                    PointerEventPass.Initial
                                ).changes.forEach { it.consume() }
                            }
                        }
                    }
            )
        }
    }
}
