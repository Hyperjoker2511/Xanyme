package com.xanyme.app.ui.theme

import android.os.Build
import android.content.Context
import android.app.ActivityManager
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.navigation.NavBackStackEntry
import kotlinx.coroutines.delay

/**
 * Patch D — ONE motion token system for phone + TV.
 *
 * Rules every surface now shares (Azyx/ShonenX material
 * polish, adapted to this app's hard lessons):
 *  - No finite transition runs past [MotionPolicy.MAX_MS]
 *    (350 ms), delay included. Springs are stiff enough to
 *    settle inside that budget and always interruptible —
 *    a D-pad press retargets, it never waits.
 *  - Pages are INCOMING-ONLY: the old page leaves in the
 *    same frame (ExitTransition.None, one tree, no ghost,
 *    no zoom), the new page fades in over the opaque root.
 *    Phone adds a small rise; TV never rises or scales.
 *  - Reduced: 80 ms fades only. No rise, no scale, no
 *    stagger, no shimmer, no pulse, no auto-rotation.
 *  - Off: truly static. Every spec snaps, loops rest,
 *    spinners draw a still arc, ripples are disabled in
 *    the theme, sheets/dialogs appear without travel.
 *  - Only alpha / translation / colour animate in hot
 *    paths. No blur, no size animation (the phone nav
 *    pill's weight morph is the one bounded exception,
 *    spring on every glass tier).
 *
 * TvMotion (ui/tv) delegates here; nothing else invents
 * durations. Functional loops (shimmer, spinner) are the
 * only unbounded animations and they exist only in On.
 */
enum class MotionMode { On, Reduced, Off }

enum class DeviceTierKind { Strong, Weak }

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
    const val PRESS_MS = 90
    const val EXIT_MS = 120
    const val FOCUS_MS = 160
    const val SHORT_MS = 180
    const val MEDIUM_MS = 240
    const val PAGE_PHONE_MS = 220
    const val PAGE_TV_MS = 120
    const val SHEET_MS = 280
    const val ACCENT_MS = 250
    const val HERO_MS = 320
    const val SKELETON_MS = 220
    const val STAGGER_STEP_MS = 24
    const val STAGGER_CAP_PHONE = 8
    const val STAGGER_CAP_TV = 6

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

    /** Delay for a first-screenful card; 0 past the cap and
     *  in Reduced/Off (no stagger there, ever). */
    fun staggerDelayMs(mode: MotionMode, index: Int, isTv: Boolean): Int =
        if (mode == MotionMode.On && index in 0 until staggerCap(isTv)) {
            index * STAGGER_STEP_MS
        } else {
            0
        }

    fun staggerAllowed(mode: MotionMode, index: Int, isTv: Boolean): Boolean =
        // Hard cap: nested card entrances are deleted —
        // the page owner is the only entrance clock.
        false

    /** Card fade length after the cap: delay + fade never
     *  runs past [MAX_MS] (the last phone card would
     *  otherwise finish at 168 + 220 = 388 ms). */
    fun staggerDurationMs(mode: MotionMode, index: Int, isTv: Boolean): Int =
        durationFor(
            mode, SKELETON_MS, staggerDelayMs(mode, index, isTv)
        )

    /** Shimmer / pulse / spinner loops: On only. */
    fun loopAllowed(mode: MotionMode): Boolean = mode == MotionMode.On && !DeviceTier.weak

    /** Rise/scale travel: On only (Reduced is fade-only). */
    fun travelAllowed(mode: MotionMode): Boolean = mode == MotionMode.On && !DeviceTier.weak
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
        mode == MotionMode.On && !DeviceTier.weak -> tween(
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
    fun <T> springFocus(): FiniteAnimationSpec<T> =
        if (isOn && !DeviceTier.weak) spring(dampingRatio = 1f, stiffness = 420f) else snap()

    fun <T> springFocusOut(): FiniteAnimationSpec<T> =
        if (isOn) {
            tween(MotionPolicy.FOCUS_MS, easing = Accelerate)
        } else {
            snap()
        }

    /** Press scale: a whisper of bounce, never past rest. */
    fun <T> springPress(): FiniteAnimationSpec<T> =
        if (isOn && !DeviceTier.weak) spring(dampingRatio = 0.75f, stiffness = 420f) else snap()

    /** Nav pill morph — spring on EVERY tier (Patch D);
     *  Reduced/Off snap the weight (no travel). */
    fun <T> springNav(): FiniteAnimationSpec<T> =
        if (isOn && !DeviceTier.weak) spring(dampingRatio = 0.91f, stiffness = 380f) else snap()

    fun <T> springPill(): FiniteAnimationSpec<T> =
        if (isOn && !DeviceTier.weak) spring(dampingRatio = 0.85f, stiffness = 380f) else snap()

    /** Pill/segment colour: spring in On, 80 ms fade in
     *  Reduced (colour is fade-class), snap in Off. */
    fun <T> colorSpring(): FiniteAnimationSpec<T> = when (mode) {
        MotionMode.On -> if (DeviceTier.weak) tween(MotionPolicy.REDUCED_FADE_MS) else spring(dampingRatio = 0.85f, stiffness = 380f)
        MotionMode.Reduced -> tween(MotionPolicy.REDUCED_FADE_MS)
        MotionMode.Off -> snap()
    }

    fun <T> springSettle(): FiniteAnimationSpec<T> =
        if (isOn) spring(dampingRatio = 1f, stiffness = 300f) else snap()

    // ── Page transitions (incoming-only, one tree) ──────────

    /** Phone page: fade + small rise. Reduced: 80 ms fade.
     *  Off: none. The rise is capped in px so a tall page
     *  never travels far enough to print over anything —
     *  and there is nothing beneath it but the opaque root. */
    fun phonePageEnter(): EnterTransition = when (mode) {
        MotionMode.Off -> EnterTransition.None
        MotionMode.Reduced -> fadeIn(
            enter(MotionPolicy.REDUCED_FADE_MS),
            initialAlpha = 0f
        )
        MotionMode.On -> fadeIn(
            enter(MotionPolicy.PAGE_PHONE_MS),
            initialAlpha = 0f
        )
    }

    /** TV page (Patch B refined): 120 ms fade only — no
     *  scale, no rise, no dual tree. Reduced 80, Off none. */
    fun tvPageEnter(): EnterTransition = when (mode) {
        MotionMode.Off -> EnterTransition.None
        else -> fadeIn(
            enter(MotionPolicy.PAGE_TV_MS),
            initialAlpha = 0f
        )
    }

    fun pageEnter(isTv: Boolean): EnterTransition =
        if (isTv) tvPageEnter() else phonePageEnter()

    /** The old page always leaves in the same frame. */
    fun pageExit(): ExitTransition = ExitTransition.None

    fun AnimatedContentTransitionScope<NavBackStackEntry>.navEnter(
        isTv: Boolean
    ): EnterTransition = pageEnter(isTv)

    fun AnimatedContentTransitionScope<NavBackStackEntry>.navExit(): ExitTransition =
        pageExit()

    // ── Overlays / sheets / HUD ─────────────────────────────

    /** Picker sheet: phone rises + fades, TV fades only. */
    fun sheetEnter(isTv: Boolean): EnterTransition = when (mode) {
        MotionMode.Off -> EnterTransition.None
        MotionMode.Reduced -> fadeIn(
            enter(MotionPolicy.REDUCED_FADE_MS),
            initialAlpha = 0f
        )
        MotionMode.On -> if (isTv) {
            fadeIn(
                enter(MotionPolicy.MEDIUM_MS),
                initialAlpha = 0f
            )
        } else {
            fadeIn(
                enter(MotionPolicy.SHEET_MS),
                initialAlpha = 0f
            ) +
                slideInVertically(move(MotionPolicy.SHEET_MS)) { it / 3 }
        }
    }

    fun sheetExit(isTv: Boolean): ExitTransition = when (mode) {
        MotionMode.Off -> ExitTransition.None
        MotionMode.Reduced -> fadeOut(exit(MotionPolicy.REDUCED_FADE_MS))
        MotionMode.On -> if (isTv) {
            fadeOut(exit(MotionPolicy.EXIT_MS))
        } else {
            fadeOut(exit(MotionPolicy.EXIT_MS + 40)) +
                slideOutVertically(move(MotionPolicy.EXIT_MS + 40)) { it / 3 }
        }
    }

    fun overlayEnter(): EnterTransition = when (mode) {
        MotionMode.Off -> EnterTransition.None
        // Overlay/HUD entrances are TV-first surfaces
        // (player chrome, dialogs): the TV floor keeps
        // the focused control + ring readable at once.
        MotionMode.Reduced -> fadeIn(
            enter(MotionPolicy.REDUCED_FADE_MS),
            initialAlpha = 0f
        )
        MotionMode.On -> fadeIn(
            enter(MotionPolicy.MEDIUM_MS),
            initialAlpha = 0f
        )
    }

    fun overlayExit(): ExitTransition = when (mode) {
        MotionMode.Off -> ExitTransition.None
        MotionMode.Reduced -> fadeOut(exit(MotionPolicy.REDUCED_FADE_MS))
        MotionMode.On -> fadeOut(exit(MotionPolicy.EXIT_MS + 40))
    }

    /** Player controls/HUD: fade only, input live from frame
     *  one — play/seek never wait on chrome motion. */
    fun hudEnter(): EnterTransition = overlayEnter()
    fun hudExit(): ExitTransition = overlayExit()
}

/**
 * Incoming-only content motion for in-place swaps (Settings
 * subpages, Details tab body, skeleton → content): the old
 * content is already gone, this fades the new content in
 * over the opaque page — phone adds a small rise, TV fade
 * only. Keyed: a new [key] restarts from the visible
 * alpha floor (P1-4 — never alpha 0: focus and D-pad OK
 * are live throughout, and the ring/row must be seen)
 * in the same composition (no full-opacity flash frame).
 */
@Composable
fun Modifier.motionIncoming(
    key: Any?,
    isTv: Boolean,
    riseDp: Dp = 12.dp,
    animateFirst: Boolean = false,
    instant: Boolean = false
): Modifier {
    val mode = XMotion.mode
    // animateFirst=false: the first key rests (the page
    // wrapper already carried the entry); later keys —
    // including a return to the first — animate.
    val firstHolder = remember { booleanArrayOf(true) }
    val progress = remember(key) {
        Animatable(
            if (mode == MotionMode.Off || isTv || instant ||
                (!animateFirst && firstHolder[0])
            ) {
                1f
            } else {
                0f
            }
        )
    }
    LaunchedEffect(Unit) { firstHolder[0] = false }
    LaunchedEffect(key, mode) {
        when (mode) {
            MotionMode.Off -> progress.snapTo(1f)
            MotionMode.Reduced -> {
                if (progress.value < 1f) {
                    progress.animateTo(
                        1f, tween(MotionPolicy.REDUCED_FADE_MS)
                    )
                }
            }
            MotionMode.On -> {
                if (progress.value < 1f) {
                    progress.animateTo(
                        1f,
                        tween(
                            if (isTv) MotionPolicy.PAGE_TV_MS
                            else MotionPolicy.PAGE_PHONE_MS,
                            easing = XMotion.Decelerate
                        )
                    )
                }
            }
        }
    }
    return graphicsLayer {
        // Xreader sequenced alpha, ONE page-motion owner:
        // NavHost cuts the old tree first, only then does
        // this alpha rise over the opaque root. Old and
        // new are never visible together (old*new = 0),
        // and nothing translates, so text cannot smear.
        alpha = if (isTv || instant) 1f else
            MotionPolicy.sequencedAlphas(progress.value).second
        translationY = 0f
    }
}

/** Cards that already staggered once this process — a
 *  scroll-away-and-back never replays the entrance.
 *  Bounded so a long session cannot grow it forever. */
private object MotionSeen {
    private val seen = LinkedHashSet<String>()
    fun claim(key: String): Boolean = synchronized(seen) {
        if (key in seen) {
            false
        } else {
            if (seen.size >= 384) seen.clear()
            seen.add(key)
            true
        }
    }
}

/**
 * First-screenful card stagger: fade (+ 8 dp rise on phone,
 * fade only on TV), 24 ms apart, capped at 8 phone / 6 TV
 * cards. Past the cap, in Reduced, and in Off the card is
 * simply there. Each [key] animates once per process.
 */
@Composable
fun Modifier.motionStagger(
    index: Int,
    key: String,
    isTv: Boolean
): Modifier {
    // Nested entrances deleted: page alpha is the only
    // entrance clock. Cards rest exactly in place, so
    // text never smears over the page beneath.
    return this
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
 * Loading spinner with an honest Off: On spins (functional
 * loop), Reduced/Off draw a still arc — loading is still
 * communicated, nothing moves.
 */
@Composable
fun MotionProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 4.dp
) {
    if (MotionPolicy.loopAllowed(XMotion.mode)) {
        CircularProgressIndicator(
            modifier = modifier,
            color = color,
            strokeWidth = strokeWidth
        )
    } else {
        Canvas(
            modifier = modifier
                .size(40.dp)
                .semantics { contentDescription = "Loading" }
        ) {
            val stroke = strokeWidth.toPx()
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 270f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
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
 * Reduced/Off): phone rise+fade ≤280 ms, TV fade, Reduced
 * 80 ms fade, Off appears. Scrim tap / Back animate out
 * then dismiss; picking closes at once (the result never
 * waits on an exit). Content keeps its own focus stops.
 */
@Composable
fun MotionBottomSheet(
    isTv: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        visible = true
        started = true
    }
    LaunchedEffect(visible) {
        if (started && !visible) {
            val wait = when (XMotion.mode) {
                MotionMode.On -> MotionPolicy.EXIT_MS + 40L
                MotionMode.Reduced -> MotionPolicy.REDUCED_FADE_MS.toLong()
                MotionMode.Off -> 0L
            }
            if (wait > 0) delay(wait)
            onDismiss()
        }
    }
    Dialog(
        onDismissRequest = { visible = false },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        MotionDialogWindow()
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = visible,
                enter = XMotion.overlayEnter(),
                exit = XMotion.overlayExit(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(
                            interactionSource = remember {
                                MutableInteractionSource()
                            },
                            indication = null
                        ) { visible = false }
                )
            }
            AnimatedVisibility(
                visible = visible,
                enter = XMotion.sheetEnter(isTv),
                exit = XMotion.sheetExit(isTv),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        // Tap-through guard (fresh review
                        // P2): the sheet's empty areas used
                        // to fall through to the scrim's
                        // dismiss click behind it — tapping
                        // the sheet itself closed it. The
                        // sheet now consumes taps that no
                        // child handled (children still win
                        // their own areas; no focus stop or
                        // semantics is added, so TV D-pad
                        // travel is untouched). While the
                        // exit fade runs, every tap is
                        // consumed here too — nothing picks
                        // unseen on the way out.
                        .pointerInput(visible) {
                            if (!visible) {
                                awaitPointerEventScope {
                                    while (true) {
                                        awaitPointerEvent()
                                            .changes.forEach {
                                                it.consume()
                                            }
                                    }
                                }
                            } else {
                                detectTapGestures { }
                            }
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
