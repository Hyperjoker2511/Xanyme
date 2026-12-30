package com.xanyme.app.ui.theme

import android.os.Build
import android.content.Context
import android.app.ActivityManager
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.navigation.NavBackStackEntry

/**
 * Patch D — ONE motion token system for phone + TV.
 *
 * Rules every surface now shares (Azyx/ShonenX material
 * polish, adapted to this app's hard lessons):
 *  - No finite transition runs past [MotionPolicy.MAX_MS]
 *    (350 ms), delay included. Springs are stiff enough to
 *    settle inside that budget and always interruptible —
 *    a D-pad press retargets, it never waits.
 *  - Pages are NEVER faded (1.22.72): a whole-page alpha
 *    ramp over the root read as black flash / overlap in
 *    the owner's 1.22.71 video, and Auto/On/Reduced/Off
 *    felt the same. Tabs live in a two-slot stage
 *    (TabStage): Full = directional opaque curtain
 *    (stationary content, moving clip edge, ~270 ms),
 *    Reduced = stationary opaque veil with an atomic
 *    swap under full cover (~140 ms), Off and TV Auto =
 *    instant cut. Drills stay in NavHost with the same
 *    three feels. One tab composed at rest, max two
 *    during a Full/Veil switch; no pager.
 *  - Reduced: veil + one tiny uniform whole-page rise.
 *    No scale, no stagger, no shimmer, no pulse, no
 *    auto-rotation. On adds the curtain, the full
 *    uniform rise and the tiny first-visible stagger;
 *    inner elements never offset against neighbours.
 *  - Off: truly static. Every spec snaps, decorative
 *    loops rest, ripples are disabled in the theme,
 *    sheets/dialogs appear without travel. The ONE
 *    exception is the loading spinner: it is functional
 *    feedback, not decoration, and a still arc reads as
 *    a frozen app (owner proof) — it always turns, in
 *    every mode and on weak devices, just slower and
 *    calmer outside On (see [MotionPolicy.spinnerStyle]).
 *  - Only alpha / translation / colour animate in hot
 *    paths. No blur, no size animation (the phone nav
 *    pill's weight morph is the one bounded exception,
 *    spring on every glass tier).
 *
 * TvMotion (ui/tv) delegates here; nothing else invents
 * durations. Decorative loops (shimmer, pulse) exist
 * only in On on a strong device; the loading spinner is
 * the functional exception and always animates.
 */
enum class MotionMode { On, Reduced, Off }

/** 1.22.72 page-switch feel, resolved per surface. */
enum class TabTransitionKind { Curtain, Veil, Instant }

/** How a rapid tap retargets a running curtain. */
enum class CurtainRetarget {
    SwapIncomingUnderClip,
    ReverseToBase,
    ResumeIncoming,
    AlreadyTarget
}

enum class DeviceTierKind { Powerful, Strong, Weak }

/**
 * Automatic device tier: strong phone gets full motion;
 * Jio box / 2 GB / low-RAM / pre-Android-12 gets reduced
 * caps automatically. Explicit On/Reduced/Off still wins
 * for taste, but hard memory caps (stagger, shimmer,
 * glow shadow, poster prefetch/decode, liquid glass)
 * stay capped on Weak either way. 4K video is hardware
 * decode; UI motion spends CPU/GPU/RAM.
 */
object DeviceTier {
    var kind: DeviceTierKind by mutableStateOf(DeviceTierKind.Strong)
        private set
    val weak: Boolean get() = kind == DeviceTierKind.Weak
    val powerful: Boolean
        get() = kind == DeviceTierKind.Powerful

    // Auto-downgrade on sustained dropped frames:
    // Powerful -> Strong -> Weak for HEAVY extras only
    // (parallel caps, preload, glow). A manual motion
    // choice still wins for animation mode; weak is
    // never punished further. Never upgrades in-session.
    private var slowFrameStreak = 0
    fun noteFrameTime(frameMs: Long) {
        if (frameMs > 32L) {
            slowFrameStreak++
            if (slowFrameStreak >= 45) {
                slowFrameStreak = 0
                kind = when (kind) {
                    DeviceTierKind.Powerful ->
                        DeviceTierKind.Strong
                    DeviceTierKind.Strong ->
                        DeviceTierKind.Weak
                    DeviceTierKind.Weak ->
                        DeviceTierKind.Weak
                }
            }
        } else if (slowFrameStreak > 0) {
            slowFrameStreak--
        }
    }

    /** Parallel extraction cap by tier: weak safe,
     *  powerful unlocks one more; same-domain serial
     *  and 429 guard apply at every tier. */
    fun parallelCap(drain: Boolean): Int = when {
        drain && weak -> 1
        drain && powerful -> 3
        drain -> 2
        weak -> 2
        powerful -> 4
        else -> 3
    }

    /** Next-episode preload: strong/powerful only,
     *  throttled by the caller; weak never pays. */
    val preloadAllowed: Boolean get() = !weak

    fun resolve(
        totalMemBytes: Long,
        lowRam: Boolean,
        sdkInt: Int,
        isTv: Boolean
    ): DeviceTierKind = when {
        lowRam -> DeviceTierKind.Weak
        totalMemBytes < 3_500_000_000L -> DeviceTierKind.Weak
        sdkInt < Build.VERSION_CODES.S -> DeviceTierKind.Weak
        // TV focus must stay instant; only a genuinely
        // large-memory TV earns Strong.
        isTv && totalMemBytes < 5_000_000_000L -> DeviceTierKind.Weak
        // Powerful unlocks heavier smooth/preload/
        // parallel options; weak stays the safe default.
        totalMemBytes >= 6_000_000_000L &&
            sdkInt >= Build.VERSION_CODES.S ->
            DeviceTierKind.Powerful
        else -> DeviceTierKind.Strong
    }

    fun init(context: Context, isTv: Boolean) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE)
            as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        kind = resolve(
            totalMemBytes = info.totalMem,
            lowRam = am?.isLowRamDevice == true,
            sdkInt = Build.VERSION.SDK_INT,
            isTv = isTv
        )
    }
}

/** Pure motion policy — driven directly by contract tests. */
object MotionPolicy {
    const val MAX_MS = 350
    const val REDUCED_FADE_MS = 80
    const val CURTAIN_MS = 320
    const val VEIL_MS = 160
    // Premium Spring, displacement fix (post-1.22.73):
    // alpha staying 1 stopped print-through but unequal
    // downward offsets inside dense lists still drew
    // cards/headers SOLID over neighbours. Life now
    // moves as ONE uniform whole-page rise on the
    // curtain/veil clock (hero/header/rows ride it
    // together, nothing inside adds its own offset),
    // plus a tiny first-visible-cards stagger whose
    // 6 dp fits inside the list gaps. Transform only,
    // alpha never drops.
    const val RISE_PAGE_DP = 18f
    const val RISE_HERO_DP = RISE_PAGE_DP
    const val RISE_HEADER_DP = 14f
    const val RISE_CARD_DP = 6f
    const val RISE_REDUCED_DP = 8f
    // A card may stagger only if it first composes
    // inside this window after the switch/gate starts
    // (visible at the switch). Composing later — by
    // scroll, recycle or async arrival — rests at 0.
    const val ENTRANCE_WINDOW_MS = MAX_MS.toLong()
    const val STAGGER_STEP_FRACTION = 0.045f
    const val VEIL_HALF_MS = VEIL_MS / 2
    const val PRESS_MS = 90
    const val EXIT_MS = 120
    const val FOCUS_MS = 160
    const val SHORT_MS = 180
    const val MEDIUM_MS = 240
    const val PAGE_PHONE_MS = 220
    const val PAGE_TV_MS = 120
    const val SHEET_MS = 350
    // AniZen calm-motion target, own implementation:
    // player chrome 100ms enter / 300ms exit, sheet
    // 350ms anchored, Reduced fade, Off snap.
    const val PLAYER_ENTER_MS = 100
    const val PLAYER_EXIT_MS = 300
    const val ACCENT_MS = 250
    const val HERO_MS = 320
    const val SKELETON_MS = 220
    const val STAGGER_STEP_MS = 24
    // Cap = cards actually visible at the switch
    // (~3 phone posters across, ~4 on TV), never a
    // screenful-plus that first composes mid-scroll.
    const val STAGGER_CAP_PHONE = 3
    const val STAGGER_CAP_TV = 4

    // Entrance alpha floors (fresh review P1-4): an
    // entrance used to start at alpha 0 while focus/D-pad
    // were already live — the TV focus ring was invisible
    // and OK could activate a row nobody had seen. Every
    // entrance now starts at a VISIBLE floor: TV higher
    // (the ring must read at 10 feet from frame one),
    // phone lower (touch target still plainly there),
    // stagger cards in between.
    const val ENTRANCE_ALPHA_FLOOR_TV = 0.45f
    const val ENTRANCE_ALPHA_FLOOR_PHONE = 0.30f
    const val STAGGER_ALPHA_FLOOR = 0.35f

    fun entranceAlphaFloor(isTv: Boolean): Float =
        if (isTv) ENTRANCE_ALPHA_FLOOR_TV
        else ENTRANCE_ALPHA_FLOOR_PHONE

    /** Entrance progress (0..1) mapped onto the visible
     *  floor..1 alpha range. Pure. */
    fun entranceAlpha(progress: Float, isTv: Boolean): Float {
        val floor = entranceAlphaFloor(isTv)
        return floor + (1f - floor) *
            progress.coerceIn(0f, 1f)
    }

    /** Stagger-card progress mapped onto its floor. */
    fun staggerAlpha(progress: Float): Float =
        STAGGER_ALPHA_FLOOR + (1f - STAGGER_ALPHA_FLOOR) *
            progress.coerceIn(0f, 1f)

    /**
     * Tab-switch plan (1.22.72). Full curtain only in On;
     * Reduced (incl. Auto on a weak phone) is the veil;
     * Off is instant, and TV Auto is ALWAYS an instant cut
     * (focus ring + D-pad never wait on page motion on the
     * box — the owner picks On/Reduced by hand if he wants
     * travel there). Manual On on a weak device still gets
     * the curtain, but every hard cap below stays on.
     */
    fun tabPlan(
        mode: MotionMode,
        animationMode: Int,
        isTv: Boolean
    ): TabTransitionKind = when {
        mode == MotionMode.Off -> TabTransitionKind.Instant
        // TV Auto is smooth too (owner 1.22.73): a weak
        // box resolves Reduced -> calm opaque veil; a
        // strong TV resolves On -> curtain. Focus still
        // publishes only at settle, D-pad never waits on
        // the page (rail stays live for retargeting).
        mode == MotionMode.Reduced -> TabTransitionKind.Veil
        else -> TabTransitionKind.Curtain
    }

    /** Drills share the tab feels, except the player,
     *  which is always an instant cut (playback first). */
    fun drillPlan(
        mode: MotionMode,
        animationMode: Int,
        isTv: Boolean,
        isPlayer: Boolean
    ): TabTransitionKind =
        if (isPlayer) TabTransitionKind.Instant
        else tabPlan(mode, animationMode, isTv)

    fun planDurationMs(kind: TabTransitionKind): Int = when (kind) {
        TabTransitionKind.Curtain -> CURTAIN_MS
        TabTransitionKind.Veil -> VEIL_MS
        TabTransitionKind.Instant -> 0
    }

    /** Hard caps (stagger/shimmer/glow/blur/spring travel)
     *  bind on Weak even when the owner picks On by hand:
     *  the curtain/veil clock is the only travel he buys. */
    fun hardCapsApply(weakDevice: Boolean): Boolean = weakDevice

    /**
     * Rapid-tap retarget for a running curtain. The clip
     * edge never snaps and never flips side mid-flight:
     * reversing to the base animates the same progress
     * back to 0; re-tapping the incoming tab DURING that
     * reverse resumes it from the same progress (the
     * fresh-review P0: this used to read AlreadyTarget
     * and the stage settled on the base while the pill
     * showed the incoming tab); a third tab swaps the
     * incoming content under the existing clip at ANY
     * progress — edge, direction and progress untouched.
     * (Promoting the incoming page to base past half
     * reset progress to 0, teleporting the edge and
     * flipping direction; the revealed content changing
     * under a continuous edge is the smaller artefact.)
     * [currentTarget] is where the stage is currently
     * heading (base while reversing, incoming otherwise).
     */
    fun curtainRetarget(
        base: String,
        incoming: String?,
        target: String,
        progress: Float,
        currentTarget: String = incoming ?: base,
        reversing: Boolean = false
    ): CurtainRetarget = when {
        target == currentTarget -> CurtainRetarget.AlreadyTarget
        target == incoming && reversing ->
            CurtainRetarget.ResumeIncoming
        target == base -> CurtainRetarget.ReverseToBase
        else -> CurtainRetarget.SwapIncomingUnderClip
    }

    /**
     * Curtain direction for a (re)target: a fresh switch
     * (progress 0, nothing revealed yet) takes the sign
     * of travel; a mid-flight swap KEEPS the running
     * direction even when the new tab sits on the other
     * side of the base — flipping it teleported the clip
     * edge to the opposite side of the screen.
     */
    fun curtainDirection(
        currentDirection: Int,
        progress: Float,
        baseIndex: Int,
        targetIndex: Int
    ): Int = if (progress > 0f) {
        if (currentDirection < 0) -1 else 1
    } else {
        when {
            targetIndex > baseIndex -> 1
            targetIndex < baseIndex -> -1
            else -> if (currentDirection < 0) -1 else 1
        }
    }

    /**
     * Drill gate decision (push/pop over the tab stage):
     * the gate carries the Reduced veil / Full curtain
     * reveal ONLY between drill pages and from the stage
     * into a drill. Returning to the stage is carried by
     * the stage itself (gating it too was the double
     * veil), the player always cuts, and leaving the
     * player cuts cleanly back to the page under it.
     * [prevRoute] null = first composition, never gated.
     */
    fun drillGateKind(
        kind: TabTransitionKind,
        prevRoute: String?,
        route: String
    ): TabTransitionKind = when {
        prevRoute == null -> TabTransitionKind.Instant
        route == "tabs" -> TabTransitionKind.Instant
        route.startsWith("player") -> TabTransitionKind.Instant
        prevRoute.startsWith("player") ->
            TabTransitionKind.Instant
        else -> kind
    }

    /** Curtain clip rect (left, right) in px for a page
     *  [widthPx] wide: content stationary, edge travels.
     *  Direction > 0 (tab to the right) reveals from the
     *  right edge leftwards; < 0 mirrors it. */
    fun curtainClip(
        progress: Float,
        direction: Int,
        widthPx: Float
    ): Pair<Float, Float> {
        val p = progress.coerceIn(0f, 1f)
        return if (direction >= 0) {
            (widthPx * (1f - p)) to widthPx
        } else {
            0f to (widthPx * p)
        }
    }

    /**
     * Nav-pill width solver (1.22.72): ONE clock drives a
     * share vector between one-hot selections; cell weight
     * = 1 + 1.3 * share, so tab-to-tab the weights always
     * sum to count + 1.3 (conservation — the old per-cell
     * springs each retargeted alone and the sum wandered,
     * squeezing labels). Label alpha follows the same
     * share and only appears once the cell is wide enough
     * that the label is never ellipsised/clipped mid-grow.
     */
    fun pillShares(
        from: List<Float>,
        toIndex: Int,
        progress: Float
    ): List<Float> {
        val p = progress.coerceIn(0f, 1f)
        return from.mapIndexed { i, share ->
            val target = if (i == toIndex) 1f else 0f
            share + (target - share) * p
        }
    }

    /**
     * Capture the pill's CURRENT shares before retargeting
     * (fresh-review P0): the capture must interpolate
     * toward the tab the pill was ALREADY heading to
     * ([currentTargetIndex]), never toward the new tap.
     * At rest the clock sits at 1, so capturing toward
     * the new destination returned the destination
     * itself and the morph was dead — the pill teleported
     * while the curtain travelled. -1 = no door selected
     * (a drill is showing): shares settle to all-zero.
     */
    fun pillCapture(
        from: List<Float>,
        currentTargetIndex: Int,
        clockProgress: Float
    ): List<Float> =
        pillShares(from, currentTargetIndex, clockProgress)

    fun pillWeights(shares: List<Float>): List<Float> =
        shares.map { 1f + 1.3f * it.coerceIn(0f, 1f) }

    fun pillLabelAlpha(share: Float): Float =
        ((share - 0.82f) / 0.18f).coerceIn(0f, 1f)

    fun resolveMode(
        animationMode: Int,
        systemOff: Boolean,
        weakDevice: Boolean = DeviceTier.weak
    ): MotionMode = when {
        systemOff || animationMode == AppearanceStore.ANIMATIONS_OFF ->
            MotionMode.Off
        animationMode == AppearanceStore.ANIMATIONS_REDUCED ->
            MotionMode.Reduced
        animationMode == AppearanceStore.ANIMATIONS_AUTO && weakDevice ->
            MotionMode.Reduced
        else -> MotionMode.On
    }

    /** Sequenced alpha invariant: old page is gone before
     *  the new page starts, so old*new is always 0. */
    fun sequencedAlphas(progress: Float): Pair<Float, Float> =
        0f to progress.coerceIn(0f, 1f)

    /** Duration after the mode + 350 ms cap, delay included. */
    fun durationFor(mode: MotionMode, requestedMs: Int, delayMs: Int = 0): Int =
        when (mode) {
            MotionMode.Off -> 0
            MotionMode.Reduced -> REDUCED_FADE_MS
            MotionMode.On -> requestedMs.coerceIn(0, MAX_MS - delayMs.coerceIn(0, MAX_MS))
        }

    fun delayFor(mode: MotionMode, requestedMs: Int): Int =
        if (mode == MotionMode.On) requestedMs.coerceIn(0, MAX_MS) else 0

    fun pageDurationMs(mode: MotionMode, isTv: Boolean): Int =
        durationFor(mode, if (isTv) PAGE_TV_MS else PAGE_PHONE_MS)

    fun accentDurationMs(mode: MotionMode): Int =
        durationFor(mode, ACCENT_MS)

    fun staggerCap(isTv: Boolean): Int =
        if (isTv) STAGGER_CAP_TV else STAGGER_CAP_PHONE

    /** Delay for a first-visible card; 0 past the
     *  effective (weak-aware) cap and in Reduced/Off. */
    fun staggerDelayMs(
        mode: MotionMode,
        index: Int,
        isTv: Boolean,
        weak: Boolean = false
    ): Int =
        if (staggerAllowed(mode, index, isTv, weak)) {
            index * STAGGER_STEP_MS
        } else {
            0
        }

    fun staggerAllowed(
        mode: MotionMode,
        index: Int,
        isTv: Boolean,
        weak: Boolean = false
    ): Boolean =
        // Stagger is ONLY a transform offset derived
        // from the one entrance clock (no per-card
        // clocks, no alpha, no own spring). The weak
        // hard cap binds in EVERY branch, manual On
        // included — there is no branch left that can
        // spring the full cap on a weak device.
        mode == MotionMode.On &&
            index in 0 until staggerCapEffective(isTv, weak)

    /** Effective stagger cap: halved on weak devices. */
    fun staggerCapEffective(isTv: Boolean, weak: Boolean): Int =
        if (weak) (staggerCap(isTv) / 2).coerceAtLeast(2)
        else staggerCap(isTv)

    /**
     * Full stagger eligibility at first composition.
     * Every condition must hold: On, inside the weak-
     * aware cap, a running Curtain entrance (veil/
     * instant/rest never stagger), first composed
     * within [ENTRANCE_WINDOW_MS] of the switch start
     * (visible at the switch — a lazy item composed
     * later by scroll/recycle/async arrival rests at
     * 0, however it arrived), the clock allows stagger
     * (incoming/drill side, never the reversing/base
     * side), and this generation's key was claimed
     * first by this composition. Pure.
     */
    fun staggerEligible(
        mode: MotionMode,
        index: Int,
        isTv: Boolean,
        weak: Boolean,
        kind: TabTransitionKind?,
        elapsedMs: Long?,
        allowStagger: Boolean,
        claimed: Boolean
    ): Boolean =
        claimed && allowStagger &&
            kind == TabTransitionKind.Curtain &&
            elapsedMs != null &&
            elapsedMs in 0..ENTRANCE_WINDOW_MS &&
            staggerAllowed(mode, index, isTv, weak)

    /** One card's local progress from the shared entrance
     *  clock: later cards start a fraction later, all end
     *  together with the curtain. Pure. */
    fun staggerLocalProgress(
        clock: Float,
        index: Int,
        isTv: Boolean,
        weak: Boolean = false
    ): Float {
        val cap = staggerCapEffective(isTv, weak)
        if (index !in 0 until cap) return 1f
        val start = index * STAGGER_STEP_FRACTION
        val span = (1f - cap * STAGGER_STEP_FRACTION)
            .coerceAtLeast(0.4f)
        return ((clock.coerceIn(0f, 1f) - start) / span)
            .coerceIn(0f, 1f)
    }

    /** Card rise offset (dp) at a clock value. Transform
     *  only; 0 at rest and past the cap. Pure. */
    fun staggerRiseDp(
        clock: Float,
        index: Int,
        isTv: Boolean,
        weak: Boolean = false
    ): Float {
        val local = staggerLocalProgress(clock, index, isTv, weak)
        val eased = 1f - (1f - local) * (1f - local)
        return RISE_CARD_DP * (1f - eased)
    }

    /** Inner rise (dp) for hero/header at a clock value,
     *  by kind: Full hero rise, Reduced tiny rise, Off 0. */
    fun innerRiseDp(
        clock: Float,
        kind: TabTransitionKind,
        hero: Boolean
    ): Float = innerRiseDp(
        clock, kind,
        if (hero) RISE_HERO_DP else RISE_HEADER_DP
    )

    fun innerRiseDp(
        clock: Float,
        kind: TabTransitionKind,
        fullRiseDp: Float
    ): Float {
        val full = when (kind) {
            TabTransitionKind.Curtain -> fullRiseDp
            TabTransitionKind.Veil ->
                minOf(fullRiseDp, RISE_REDUCED_DP)
            TabTransitionKind.Instant -> 0f
        }
        val p = clock.coerceIn(0f, 1f)
        val eased = 1f - (1f - p) * (1f - p) * (1f - p)
        return full * (1f - eased)
    }

    /** THE uniform whole-page rise (dp): TabStage
     *  applies exactly this one offset to the whole
     *  incoming page — hero, header, rows and cards
     *  move together, so nothing can draw over a
     *  neighbour. Curtain = full, veil = tiny,
     *  instant = 0; modes stay clearly distinct. */
    fun pageRiseDp(clock: Float, kind: TabTransitionKind): Float =
        innerRiseDp(clock, kind, RISE_PAGE_DP)

    /** Whole-page settle scale (1.23.0 premium page
     *  transition): the opaque incoming page starts a
     *  touch small and settles to exactly 1 with the
     *  rise, so the switch reads as spatial depth, not
     *  a straight line wiping across. Transform only,
     *  alpha stays 1 — no text ever blends. Reduced
     *  keeps a barely-there settle; Off rests at 1.
     *  Pure. */
    fun pageScale(clock: Float, kind: TabTransitionKind): Float {
        val start = when (kind) {
            TabTransitionKind.Curtain -> 0.985f
            TabTransitionKind.Veil -> 0.995f
            TabTransitionKind.Instant -> 1f
        }
        val p = clock.coerceIn(0f, 1f)
        val eased = 1f - (1f - p) * (1f - p) * (1f - p)
        return start + (1f - start) * eased
    }

    /** Directional settle travel (dp) for the incoming
     *  page: it arrives from its own side and settles
     *  to 0 with the same eased clock as the rise.
     *  Pure. */
    fun pageTravelDp(clock: Float, kind: TabTransitionKind): Float {
        val full = when (kind) {
            TabTransitionKind.Curtain -> 18f
            TabTransitionKind.Veil -> 0f
            TabTransitionKind.Instant -> 0f
        }
        val p = clock.coerceIn(0f, 1f)
        val eased = 1f - (1f - p) * (1f - p) * (1f - p)
        return full * (1f - eased)
    }

    /** Rounded leading-edge radius (dp) of the curtain
     *  clip: soft mid-travel, exactly 0 at both ends so
     *  the settled page is a full square and the first
     *  frame shows no cut corner. Pure. */
    fun curtainLeadingRadiusDp(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return 28f * kotlin.math.sin(
            (kotlin.math.PI * p).toFloat()
        )
    }

    /** How much the outgoing page dims under the
     *  incoming one (depth, not a fade of either page's
     *  text into the other). Pure. */
    fun baseDimAlpha(progress: Float): Float =
        0.16f * progress.coerceIn(0f, 1f)

    /** Card fade length after the cap: delay + fade never
     *  runs past [MAX_MS] (the last phone card would
     *  otherwise finish at 168 + 220 = 388 ms). */
    fun staggerDurationMs(mode: MotionMode, index: Int, isTv: Boolean): Int =
        durationFor(
            mode, SKELETON_MS, staggerDelayMs(mode, index, isTv)
        )

    /** Decorative shimmer / pulse loops: On, strong only.
     *  The loading spinner is NOT gated by this — see
     *  [spinnerStyle]. */
    fun loopAllowed(mode: MotionMode): Boolean = mode == MotionMode.On && !DeviceTier.weak

    /** How the loading spinner turns. [Full] is the
     *  Material spinner; [Calm] is one slowly turning arc
     *  with a gentle alpha pulse — unmistakably moving,
     *  transform/alpha only, cheap on a weak TV box. */
    enum class SpinnerStyle { Full, Calm }

    const val SPINNER_CALM_PERIOD_MS = 1600

    /**
     * Loading feedback always animates: Auto (which
     * resolves On on strong, Reduced on weak), On,
     * Reduced and Off, weak TV and phone alike. A still
     * arc was read as a frozen app on the owner's proof,
     * so no mode and no tier may rest the spinner; the
     * modes still feel different — only On on a strong
     * device gets the full Material spinner, everything
     * else turns slower and calmer. Pure.
     */
    fun spinnerStyle(
        mode: MotionMode,
        weakDevice: Boolean
    ): SpinnerStyle =
        if (mode == MotionMode.On && !weakDevice) {
            SpinnerStyle.Full
        } else {
            SpinnerStyle.Calm
        }

    /** True for every mode/tier: the spinner never rests
     *  while it is composed; callers clear it at ready. */
    @Suppress("UNUSED_PARAMETER")
    fun spinnerAlwaysAnimates(
        mode: MotionMode,
        weakDevice: Boolean
    ): Boolean = true

    /** Home hero auto-advance interval (1.23.0, owner:
     *  hero changes by itself without nav/hero focus).
     *  On ~6.5 s; weak-device On a little slower;
     *  Reduced (incl. weak Auto) still advances, just
     *  slower and with the simple image crossfade;
     *  Off never auto-advances. Null = no auto. Pure. */
    fun heroAutoAdvanceMs(
        mode: MotionMode,
        weakDevice: Boolean
    ): Long? = when (mode) {
        MotionMode.Off -> null
        MotionMode.Reduced -> 10_000L
        MotionMode.On ->
            if (weakDevice) 8_000L else 6_500L
    }

    /** Rise/scale travel: On only. Weak manual On still
     *  gets the feeling (owner choice wins); memory caps
     *  (shimmer/glow/prefetch/stagger cap) stay capped. */
    fun travelAllowed(mode: MotionMode): Boolean = mode == MotionMode.On
}

object XMotion {
    /** System animator scale == 0 (MainActivity/TvShell
     *  publish it). Snapshot state so a flip recomposes
     *  spec consumers live. */
    var systemOff: Boolean by mutableStateOf(false)

    val mode: MotionMode
        get() = MotionPolicy.resolveMode(
            AppearanceStore.animationMode, systemOff
        )

    val isOn: Boolean get() = mode == MotionMode.On
    val isReduced: Boolean get() = mode == MotionMode.Reduced
    val isOff: Boolean get() = mode == MotionMode.Off

    // Material 3 emphasized-family curves, one set.
    val Decelerate: Easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
    val Accelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val Standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val Emphasized: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Fade/colour arrival. Reduced = 80 ms fade, Off = snap. */
    fun <T> enter(
        durationMs: Int = MotionPolicy.MEDIUM_MS,
        delayMs: Int = 0
    ): FiniteAnimationSpec<T> = when (mode) {
        MotionMode.Off -> snap()
        MotionMode.Reduced -> tween(MotionPolicy.REDUCED_FADE_MS, easing = Decelerate)
        MotionMode.On -> tween(
            MotionPolicy.durationFor(mode, durationMs, delayMs),
            MotionPolicy.delayFor(mode, delayMs),
            Decelerate
        )
    }

    /** Fade/colour departure, quicker than the arrival. */
    fun <T> exit(
        durationMs: Int = MotionPolicy.EXIT_MS,
        delayMs: Int = 0
    ): FiniteAnimationSpec<T> = when (mode) {
        MotionMode.Off -> snap()
        MotionMode.Reduced -> tween(MotionPolicy.REDUCED_FADE_MS, easing = Accelerate)
        MotionMode.On -> tween(
            MotionPolicy.durationFor(mode, durationMs, delayMs),
            MotionPolicy.delayFor(mode, delayMs),
            Accelerate
        )
    }

    /** Travel (offset/scale/size): Reduced snaps — fade-only
     *  means nothing moves. Off snaps. */
    fun <T> move(
        durationMs: Int = MotionPolicy.MEDIUM_MS,
        delayMs: Int = 0
    ): FiniteAnimationSpec<T> = when {
        mode == MotionMode.On -> tween(
            MotionPolicy.durationFor(mode, durationMs, delayMs),
            MotionPolicy.delayFor(mode, delayMs),
            Standard
        )
        else -> snap()
    }

    fun <T> fade(durationMs: Int = MotionPolicy.SHORT_MS): FiniteAnimationSpec<T> =
        enter(durationMs)

    /** Colour crossfade (accent 250 ms, tab pills, rail). */
    fun <T> color(durationMs: Int = MotionPolicy.ACCENT_MS): FiniteAnimationSpec<T> =
        enter(durationMs)

    /** Focus grow: critically damped, no overshoot catch-frame
     *  at dropped TV fps; retargets from current value. */
    fun <T> springFocus(): FiniteAnimationSpec<T> = when (mode) {
        // Smooth TV (1.22.73): focus grow springs even on
        // the weak box (critically damped, no overshoot,
        // no zoom snap); Reduced short tween; Off snap.
        MotionMode.On -> spring(dampingRatio = 1f, stiffness = 520f)
        MotionMode.Reduced -> tween(120, easing = Decelerate)
        MotionMode.Off -> snap()
    }

    fun <T> springFocusOut(): FiniteAnimationSpec<T> =
        if (isOn) {
            tween(MotionPolicy.FOCUS_MS, easing = Accelerate)
        } else {
            snap()
        }

    /** Press scale: a whisper of bounce, never past rest. */
    fun <T> springPress(): FiniteAnimationSpec<T> =
        if (isOn) spring(dampingRatio = 0.75f, stiffness = 420f) else snap()

    /** Nav pill morph — spring on EVERY tier (Patch D);
     *  Reduced/Off snap the weight (no travel). */
    fun <T> springNav(): FiniteAnimationSpec<T> =
        if (isOn) spring(dampingRatio = 0.88f, stiffness = 420f) else snap()

    fun <T> springPill(): FiniteAnimationSpec<T> =
        if (isOn) spring(dampingRatio = 0.82f, stiffness = 420f) else snap()

    /** Pill/segment colour: spring in On, 80 ms fade in
     *  Reduced (colour is fade-class), snap in Off. */
    fun <T> colorSpring(): FiniteAnimationSpec<T> = when (mode) {
        MotionMode.On -> spring(dampingRatio = 0.85f, stiffness = 420f)
        MotionMode.Reduced -> tween(MotionPolicy.REDUCED_FADE_MS)
        MotionMode.Off -> snap()
    }

    fun <T> springSettle(): FiniteAnimationSpec<T> =
        if (isOn) spring(dampingRatio = 1f, stiffness = 300f) else snap()

    // ── Page transitions (1.22.72, never a page fade) ───

    /** The resolved tab/drill feel for this device+mode. */
    fun tabKind(isTv: Boolean): TabTransitionKind =
        MotionPolicy.tabPlan(mode, AppearanceStore.animationMode, isTv)

    fun drillKind(isTv: Boolean, isPlayer: Boolean = false): TabTransitionKind =
        MotionPolicy.drillPlan(
            mode, AppearanceStore.animationMode, isTv, isPlayer
        )

    /**
     * Drill push/pop (Details/Search/Manage/… stay in
     * NavHost): NavHost itself always cuts — exit is
     * None, so no frame ever composes two pages. The
     * feel is carried by the stationary gate overlay
     * (DrillTransitionGate in TabStage.kt): Full reveals
     * the stationary opaque page with a travelling clip
     * edge (the old it/3 slide displaced the whole page
     * and left a background band down its left side),
     * Reduced reveals under the opaque veil, Off/TV-Auto
     * cuts. Tabs do not use this — they live in TabStage.
     */
    fun drillEnter(isTv: Boolean, isPlayer: Boolean = false): EnterTransition =
        EnterTransition.None

    /** Drill pop: same cut; the gate mirrors its edge. */
    fun drillPopEnter(isTv: Boolean, isPlayer: Boolean = false): EnterTransition =
        EnterTransition.None

    /** The old page always leaves in the same frame. */
    fun pageExit(): ExitTransition = ExitTransition.None

    fun AnimatedContentTransitionScope<NavBackStackEntry>.navEnter(
        isTv: Boolean
    ): EnterTransition = drillEnter(isTv)

    fun AnimatedContentTransitionScope<NavBackStackEntry>.navExit(): ExitTransition =
        pageExit()

    // ── Overlays / sheets / HUD ─────────────────────────────

    /**
     * Picker sheet (opaque surface, 1.22.72): Full slides
     * it up its FULL height with no fade (nothing prints
     * through it, and it never pops in already two-thirds
     * visible the way the old it/3 travel did); Reduced
     * makes the same full travel on the short veil clock
     * so the mode is felt but nothing fades; Off/TV-Auto
     * appears instantly. TV Full slides too — the sheet
     * is a surface, not a page, and focus lands after.
     */
    fun sheetEnter(isTv: Boolean): EnterTransition =
        when (tabKind(isTv)) {
            TabTransitionKind.Instant -> EnterTransition.None
            TabTransitionKind.Veil -> slideInVertically(
                tween(MotionPolicy.VEIL_MS, easing = Decelerate)
            ) { it }
            TabTransitionKind.Curtain -> slideInVertically(
                tween(MotionPolicy.SHEET_MS, easing = Decelerate)
            ) { it }
        }

    fun sheetExit(isTv: Boolean): ExitTransition =
        when (tabKind(isTv)) {
            TabTransitionKind.Instant -> ExitTransition.None
            TabTransitionKind.Veil -> slideOutVertically(
                tween(MotionPolicy.VEIL_HALF_MS, easing = Accelerate)
            ) { it }
            TabTransitionKind.Curtain -> slideOutVertically(
                tween(MotionPolicy.EXIT_MS + 40, easing = Accelerate)
            ) { it }
        }

    fun overlayEnter(): EnterTransition = when (mode) {
        MotionMode.Off -> EnterTransition.None
        MotionMode.Reduced -> fadeIn(
            tween(MotionPolicy.VEIL_MS, easing = Decelerate),
            initialAlpha = 0f
        )
        MotionMode.On -> fadeIn(
            enter(MotionPolicy.MEDIUM_MS),
            initialAlpha = 0f
        )
    }

    fun overlayExit(): ExitTransition = when (mode) {
        MotionMode.Off -> ExitTransition.None
        MotionMode.Reduced -> fadeOut(
            tween(MotionPolicy.VEIL_HALF_MS, easing = Accelerate)
        )
        MotionMode.On -> fadeOut(exit(MotionPolicy.EXIT_MS + 40))
    }

    /** Player controls/HUD: fade only, input live from frame
     *  one — play/seek never wait on chrome motion. */
    fun hudEnter(): EnterTransition = overlayEnter()
    fun hudExit(): ExitTransition = overlayExit()
}

/**
 * The ONE entrance clock (Premium Spring). TabStage /
 * the drill gate provide it REMEMBERED BY TRANSITION:
 * a new transition (including every rapid-tap
 * retarget) gets a fresh clock whose [bornAtMs] is
 * that switch's start, never the last recomposition.
 * The incoming slot's clock runs 0 -> 1 with the
 * curtain/veil; the settled base rests at 1. The
 * whole page rises uniformly on it (TabStage); the
 * only inner offset left is the tiny first-visible
 * card stagger, read inside graphicsLayer (draw
 * phase only). No second clock, no alpha, no
 * per-card spring: a lazy item composing after the
 * entrance window rests exactly in place.
 */
class EntranceClock(
    val progress: Animatable<Float, *>,
    val kind: TabTransitionKind,
    val generation: Int = 0,
    // Plain field (no snapshot read): stagger
    // eligibility is decided once, at first
    // composition, from the switch start.
    val bornAtMs: Long = android.os.SystemClock.uptimeMillis(),
    // Stagger only on the arriving side (incoming tab
    // / drill page). Base and reversing sides rest,
    // so a reverse never sinks cards unevenly.
    val allowStagger: Boolean = true
)

val LocalEntranceClock =
    compositionLocalOf<EntranceClock?> { null }

/**
 * In-place content swaps + hero/header arrival.
 *
 * Displacement law (post-1.22.73): a single element
 * inside a page NEVER carries its own vertical
 * offset — hero/header/section/poster over static
 * neighbours is solid overlap by construction. Inside
 * TabStage / the drill gate the uniform whole-page
 * rise (or depth push) already moves it with
 * everything else, so this rests. The one remaining
 * own-spring is a WHOLE-BLOCK container swap
 * ([wholeBlock] = true, e.g. Settings section list):
 * the entire block rises as one, nothing inside it
 * adds a second offset (the old Settings double-rise
 * was list 14 dp + header 14 dp). Alpha stays 1
 * always. Reduced = tiny rise, Off = nothing.
 * Player panels never move.
 */
@Composable
fun Modifier.motionIncoming(
    key: Any?,
    isTv: Boolean,
    riseDp: Dp = 14.dp,
    animateFirst: Boolean = false,
    instant: Boolean = false,
    wholeBlock: Boolean = false
): Modifier {
    val density = LocalDensity.current
    val mode = XMotion.mode
    // State is remembered unconditionally so branch
    // changes (clock arriving/leaving, key swaps)
    // never disturb the slot table.
    val progress = remember {
        Animatable(if (animateFirst) 0f else 1f)
    }
    var seenKey by remember { mutableStateOf(key) }
    var firstRun by remember { mutableStateOf(true) }
    // True only while the whole-block spring runs, so
    // composition never reads the animating progress
    // (that would recompose the whole list per frame;
    // progress is read in the graphicsLayer only).
    var swapping by remember {
        mutableStateOf(animateFirst && wholeBlock)
    }
    val keyText = key?.toString().orEmpty()
    val blocked = instant ||
        keyText.contains("player") ||
        keyText.contains("external")
    // Whole-block swap spring: first composition rests
    // (the page entrance carried it) unless animateFirst;
    // only a LATER key change rises, once, as one block.
    // Returning to a tab with a section already open is
    // a first composition again — it must not replay.
    LaunchedEffect(key) {
        if (firstRun) {
            firstRun = false
            seenKey = key
            if (wholeBlock && animateFirst && !blocked) {
                swapping = true
                when (mode) {
                    MotionMode.On -> progress.animateTo(
                        1f,
                        spring(
                            dampingRatio = 0.86f,
                            stiffness = 380f
                        )
                    )
                    MotionMode.Reduced -> progress.animateTo(
                        1f,
                        tween(
                            MotionPolicy.VEIL_MS,
                            easing = XMotion.Decelerate
                        )
                    )
                    MotionMode.Off -> progress.snapTo(1f)
                }
                swapping = false
            } else {
                swapping = false
                progress.snapTo(1f)
            }
        } else if (key != seenKey) {
            seenKey = key
            if (wholeBlock && !blocked &&
                mode != MotionMode.Off
            ) {
                swapping = true
                progress.snapTo(0f)
                when (mode) {
                    MotionMode.On -> progress.animateTo(
                        1f,
                        spring(
                            dampingRatio = 0.86f,
                            stiffness = 380f
                        )
                    )
                    MotionMode.Reduced -> progress.animateTo(
                        1f,
                        tween(
                            MotionPolicy.VEIL_MS,
                            easing = XMotion.Decelerate
                        )
                    )
                    MotionMode.Off -> progress.snapTo(1f)
                }
                swapping = false
            } else {
                swapping = false
                progress.snapTo(1f)
            }
        }
    }
    if (blocked || !wholeBlock) {
        // Single element / player chrome: rest exactly
        // in place; the uniform page motion is the life.
        return this
    }
    if (!swapping || mode == MotionMode.Off) {
        // Page arrival inside the stage/gate rests:
        // the uniform whole-page rise owns the
        // entrance; a second offset here was the
        // Settings double-rise.
        return this
    }
    val fullRise = if (mode == MotionMode.Reduced) {
        MotionPolicy.RISE_REDUCED_DP
    } else {
        riseDp.value.coerceAtMost(MotionPolicy.RISE_PAGE_DP)
    }
    return this.graphicsLayer {
        val p = progress.value.coerceIn(0f, 1f)
        val eased = 1f - (1f - p) * (1f - p) * (1f - p)
        translationY = with(density) {
            (fullRise * (1f - eased)).dp.toPx()
        }
    }
}

/**
 * False while this tab slot is the outgoing (or not yet
 * settled incoming) side of a TabStage switch: Back
 * handlers inside tab screens stand down so a press
 * during the curtain/veil cannot act on a page that is
 * leaving or not yet arrived. True everywhere else.
 */
val LocalTabStageInteractive = compositionLocalOf { true }

/** Stagger keys already claimed — scoped by entrance
 *  generation inside a stage/gate, plain outside one.
 *  Claimed in EVERY branch (eligible, late, past cap,
 *  Reduced/Off) so no later recycle can replay. When
 *  full, the OLDEST keys are evicted one by one —
 *  never clear-all, which replayed everything. */
internal object MotionSeen {
    const val MAX_KEYS = 384
    private val seen = LinkedHashSet<String>()
    val size: Int get() = synchronized(seen) { seen.size }
    fun claim(key: String): Boolean = synchronized(seen) {
        if (key in seen) {
            false
        } else {
            while (seen.size >= MAX_KEYS) {
                seen.remove(seen.first())
            }
            seen.add(key)
            true
        }
    }
    internal fun clearForTest() = synchronized(seen) {
        seen.clear()
    }
}

/**
 * First-visible card stagger (Premium Spring): a tiny
 * transform-only rise (<= [MotionPolicy.RISE_CARD_DP],
 * inside the list gaps) derived from the ONE entrance
 * clock, only for the first ~3 phone / ~4 TV cards
 * that first compose during the switch itself. There
 * is NO async-arrival own spring any more: a lazy
 * item first composing after the entrance window —
 * sideways scroll, vertical scroll, recycle, late
 * catalogue — rests at exactly 0. That spring was
 * the 1.22.73 row-overlap defect. Alpha stays 1,
 * past the cap cards rest, scroll-back never replays
 * (generation-scoped claim), Reduced/Off never
 * stagger, weak devices keep the halved cap in
 * every branch including manual On.
 */
@Composable
fun Modifier.motionStagger(
    index: Int,
    key: String,
    isTv: Boolean
): Modifier {
    val mode = XMotion.mode
    val clock = LocalEntranceClock.current
    val density = LocalDensity.current
    val weak = DeviceTier.weak
    val generation = clock?.generation ?: -1
    // Eligibility + claim decided ONCE per key per
    // generation, at first composition. The claim is
    // burned even when ineligible, so a card that
    // arrived late/scrolled can never stagger later
    // in this generation; the next switch is a new
    // generation and visible cards may stagger again.
    val eligible = remember(key, generation, mode, index, isTv, weak) {
        val claimed = MotionSeen.claim(
            if (clock != null) "$generation:$key" else key
        )
        MotionPolicy.staggerEligible(
            mode = mode,
            index = index,
            isTv = isTv,
            weak = weak,
            kind = clock?.kind,
            elapsedMs = clock?.let {
                android.os.SystemClock.uptimeMillis() -
                    it.bornAtMs
            },
            allowStagger = clock?.allowStagger == true,
            claimed = claimed
        )
    }
    if (!eligible || clock == null) return this
    return this.graphicsLayer {
        val rise = MotionPolicy.staggerRiseDp(
            clock.progress.value, index, isTv, weak
        )
        translationY = with(density) { rise.dp.toPx() }
    }
}

/** Skeleton shimmer: On only. Reduced/Off rest at a steady
 *  fill — no loop runs, no frame is spent. */
@Composable
fun Modifier.motionShimmer(delayMs: Int = 0): Modifier {
    if (!MotionPolicy.loopAllowed(XMotion.mode)) return this
    val transition = rememberInfiniteTransition(label = "motionShimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, delayMillis = delayMs, easing = LinearEasing)
        ),
        label = "motionShimmerT"
    )
    return drawWithCache {
        val w = size.width
        val span = w * 2.2f
        val x = w * 1.2f - progress * (w * 2.4f)
        val base = Color.White
        val brush = Brush.linearGradient(
            colorStops = arrayOf(
                0f to base.copy(alpha = 0.04f),
                0.5f to base.copy(alpha = 0.13f),
                1f to base.copy(alpha = 0.04f)
            ),
            start = Offset(x - span, 0f),
            end = Offset(x, 0f)
        )
        onDrawBehind { drawRect(brush) }
    }
}

/** Poster-grid skeleton (Search / Source browse): same
 *  geometry family as the real grid, never focusable. */
@Composable
fun MotionSkeletonGrid(
    modifier: Modifier = Modifier,
    columns: Int = 3,
    rows: Int = 2
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(DesignTokens.Space4)
    ) {
        repeat(rows) { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.Space3)
            ) {
                repeat(columns) { col ->
                    Column(modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(DesignTokens.RadiusCard))
                                .background(SurfaceFill)
                                .motionShimmer(
                                    delayMs = (row * columns + col) * 90
                                )
                        )
                        Spacer(modifier = Modifier.height(DesignTokens.Space2))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.8f)
                                .height(12.dp)
                                .clip(RoundedCornerShape(DesignTokens.RadiusSmall))
                                .background(SurfaceFill)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Loading spinner: functional feedback, exempt from the
 * decorative-loop gate. It turns in Auto/On/Reduced/Off
 * and on weak TV/phone alike — a still arc read as a
 * frozen app (owner proof). On+strong keeps the Material
 * spinner; every other mode/tier draws ONE arc turning
 * slowly with a gentle alpha pulse, driven through the
 * graphics layer (transform/alpha only, no redraw, no
 * recomposition per frame) so a 2 GB box pays almost
 * nothing. It exists only while composed: callers clear
 * it the moment playback is ready.
 */
@Composable
fun MotionProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 4.dp
) {
    when (
        MotionPolicy.spinnerStyle(XMotion.mode, DeviceTier.weak)
    ) {
        MotionPolicy.SpinnerStyle.Full -> {
            CircularProgressIndicator(
                modifier = modifier,
                color = color,
                strokeWidth = strokeWidth
            )
        }
        MotionPolicy.SpinnerStyle.Calm -> {
            val transition = rememberInfiniteTransition(
                label = "motionSpinner"
            )
            val angle by transition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        MotionPolicy.SPINNER_CALM_PERIOD_MS,
                        easing = LinearEasing
                    )
                ),
                label = "motionSpinnerAngle"
            )
            val pulse by transition.animateFloat(
                initialValue = 0.55f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        MotionPolicy.SPINNER_CALM_PERIOD_MS / 2,
                        easing = LinearEasing
                    ),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "motionSpinnerPulse"
            )
            Canvas(
                modifier = modifier
                    .size(40.dp)
                    .graphicsLayer {
                        rotationZ = angle
                        alpha = pulse
                    }
                    .semantics {
                        contentDescription = "Loading"
                    }
            ) {
                val stroke = strokeWidth.toPx()
                val inset = stroke / 2f
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(
                        size.width - stroke,
                        size.height - stroke
                    ),
                    style = Stroke(
                        width = stroke, cap = StrokeCap.Round
                    )
                )
            }
        }
    }
}

/**
 * Switch on the motion tokens: thumb springs in On, snaps
 * in Reduced/Off (travel is not a fade). 48 dp touch height,
 * accent track = the one accent, state-layer ring on focus
 * comes from the caller's row. [onCheckedChange] null =
 * display only (TV rows toggle), never a focus stop.
 */
@Composable
fun MotionSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val accent = AccentStore.current.color
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = XMotion.springPill(),
        label = "motionSwitchThumb"
    )
    val trackColor = when {
        !enabled -> SurfaceFill
        checked -> accent
        else -> SurfaceVariantDark
    }
    Box(
        modifier = modifier
            .heightIn(min = DesignTokens.MinTouch)
            .then(
                if (onCheckedChange != null) {
                    Modifier.toggleable(
                        value = checked,
                        enabled = enabled,
                        role = Role.Switch,
                        onValueChange = onCheckedChange
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(32.dp)
                .clip(CircleShape)
                .background(trackColor)
                .padding(4.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(
                        if (checked) AccentStore.onColor else TextSecondary
                    )
            )
        }
    }
}

/**
 * Picker bottom sheet on the motion tokens (replaces the
 * M3 ModalBottomSheet, whose internal travel ignored
 * Reduced/Off). 1.22.72: the sheet is an OPAQUE surface
 * that never fades — Full slides it up its full height
 * (~280 ms), Reduced makes the same travel on the veil
 * clock (140 ms, felt but calm), Off/TV-Auto appears
 * instantly with its scrim already up. Scrim follows
 * the same clock. Scrim tap / Back reverse the travel
 * then dismiss; picking closes at once (the result
 * never waits on an exit). Content keeps its own focus
 * stops at rest; while travelling, taps/D-pad/semantics
 * are all blocked so nothing picks unseen.
 *
 * [dismissible] false (the update sheet while its
 * download runs): scrim tap and Back are NO-OPS — the
 * sheet stays fully arrived and visible. The old shape
 * let the sheet travel out and only then asked the
 * owner, whose guard refused, leaving an invisible
 * modal dialog trapping every tap (NO-GO P0-1).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MotionBottomSheet(
    isTv: Boolean,
    onDismiss: () -> Unit,
    dismissible: Boolean = true,
    content: @Composable () -> Unit
) {
    val kind = XMotion.tabKind(isTv)
    // 0 = parked below / scrim clear, 1 = arrived. Off /
    // TV-Auto STARTS arrived: starting at 0 and snapping
    // in an effect painted one frame with no scrim, then
    // the scrim popped in (fresh review).
    val progress = remember {
        Animatable(
            if (kind == TabTransitionKind.Instant) 1f else 0f
        )
    }
    var leaving by remember { mutableStateOf(false) }
    var arrived by remember {
        mutableStateOf(kind == TabTransitionKind.Instant)
    }
    val dismissibleNow by rememberUpdatedState(dismissible)
    LaunchedEffect(Unit) {
        when (kind) {
            TabTransitionKind.Instant -> progress.snapTo(1f)
            TabTransitionKind.Veil -> progress.animateTo(
                1f, tween(MotionPolicy.VEIL_MS, easing = XMotion.Decelerate)
            )
            TabTransitionKind.Curtain -> progress.animateTo(
                1f, tween(MotionPolicy.SHEET_MS, easing = XMotion.Decelerate)
            )
        }
        if (!leaving) arrived = true
    }
    // Becoming non-dismissible mid-exit (download tapped
    // in the same beat as a scrim tap) cancels the exit
    // and restores the arrived sheet — never invisible.
    LaunchedEffect(dismissible) {
        if (!dismissible && leaving) {
            leaving = false
            progress.snapTo(1f)
            arrived = true
        }
    }
    LaunchedEffect(leaving) {
        if (leaving) {
            arrived = false
            when (kind) {
                TabTransitionKind.Instant -> progress.snapTo(0f)
                TabTransitionKind.Veil -> progress.animateTo(
                    0f,
                    tween(MotionPolicy.VEIL_HALF_MS, easing = XMotion.Accelerate)
                )
                TabTransitionKind.Curtain -> progress.animateTo(
                    0f,
                    tween(
                        MotionPolicy.EXIT_MS + 40,
                        easing = XMotion.Accelerate
                    )
                )
            }
            // Re-checked: if the owner locked the sheet
            // during the exit travel, stay composed and
            // arrived instead of dismissing into a trap.
            if (dismissibleNow) {
                onDismiss()
            } else {
                leaving = false
                progress.snapTo(1f)
                arrived = true
            }
        }
    }
    Dialog(
        onDismissRequest = { if (dismissible) leaving = true },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = dismissible,
            dismissOnClickOutside = dismissible
        )
    ) {
        MotionDialogWindow()
        // The dialog window's OWN focus manager: D-pad
        // must not keep picking on the way out, so focus
        // inside the sheet drops the moment it starts
        // leaving (the blocked modifier below also
        // refuses re-entry and clears semantics).
        val dialogFocusManager = LocalFocusManager.current
        LaunchedEffect(leaving) {
            if (leaving) dialogFocusManager.clearFocus()
        }
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = progress.value }
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(
                        interactionSource = remember {
                            MutableInteractionSource()
                        },
                        indication = null
                    ) { if (dismissible) leaving = true }
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    // While travelling (in or out) the sheet
                    // is not pickable by ANY road: taps are
                    // consumed below, D-pad focus cannot
                    // enter, and semantics are cleared so
                    // accessibility never acts on a sheet
                    // that is not at rest.
                    .then(
                        if (!arrived) {
                            Modifier
                                .clearAndSetSemantics { }
                                .focusProperties {
                                    enter = { androidx.compose.ui.focus.FocusRequester.Cancel }
                                }
                                .focusGroup()
                        } else {
                            Modifier
                        }
                    )
                    // Tap-through guard: the sheet's empty
                    // areas must not fall through to the
                    // scrim's dismiss click behind it, and
                    // while travelling every tap is consumed.
                    .pointerInput(arrived) {
                        if (!arrived) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent()
                                        .changes.forEach { it.consume() }
                                }
                            }
                        } else {
                            detectTapGestures { }
                        }
                    }
                    .graphicsLayer {
                        // Opaque travel only, the FULL height
                        // in both travelling modes (clocks
                        // differ): a partial travel popped
                        // the sheet in already mostly visible.
                        // Alpha stays 1 always.
                        val travel = when (kind) {
                            TabTransitionKind.Instant -> 0f
                            else -> size.height
                        }
                        translationY = (1f - progress.value) * travel
                    }
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .clip(
                        RoundedCornerShape(
                            topStart = DesignTokens.RadiusSheet,
                            topEnd = DesignTokens.RadiusSheet
                        )
                    )
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(top = DesignTokens.Space2)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(40.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(TextFaint.copy(alpha = 0.6f))
                )
                content()
            }
        }
    }
}

/**
 * Patch D dialog window: the platform window animation
 * is killed in EVERY mode (its duration/easing are not
 * ours and it leaked motion into Off); dialog content
 * carries the token fade itself where it matters.
 * Call as the first line inside an AlertDialog text
 * lambda (the proven Sources pattern).
 */
@Composable
fun MotionDialogWindow() {
    val window = (androidx.compose.ui.platform
        .LocalView.current.parent as?
        DialogWindowProvider)?.window
    SideEffect { window?.setWindowAnimations(0) }
}

/**
 * Patch D programmatic scroll: animated only in On;
 * Reduced/Off jump straight there (focus delivery is
 * identical, nothing travels). User fling/D-pad scroll
 * is functional navigation and untouched.
 */
suspend fun androidx.compose.foundation.lazy.LazyListState
    .motionScrollToItem(index: Int, scrollOffset: Int = 0) {
    if (XMotion.isOn) {
        animateScrollToItem(index, scrollOffset)
    } else {
        scrollToItem(index, scrollOffset)
    }
}

suspend fun androidx.compose.foundation.lazy.grid.LazyGridState
    .motionScrollToItem(index: Int, scrollOffset: Int = 0) {
    if (XMotion.isOn) {
        animateScrollToItem(index, scrollOffset)
    } else {
        scrollToItem(index, scrollOffset)
    }
}
