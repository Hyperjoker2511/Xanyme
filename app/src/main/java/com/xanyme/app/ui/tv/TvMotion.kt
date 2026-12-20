package com.xanyme.app.ui.tv

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.navigation.NavBackStackEntry

/**
 * The TV motion language (1.16.0): ONE object owns every
 * duration, curve and screen-level transition on the TV face.
 * Nothing else in the UI invents its own numbers.
 *
 * The rules it encodes:
 *  - Things ARRIVE slowly and gently (decelerate) and LEAVE
 *    quickly (accelerate). Exits run ~40% of an enter, so a
 *    D-pad press never waits on a dying animation.
 *  - Only alpha / scale / translation animate. No blur, no
 *    size animation, no re-measure in the hot path — the one
 *    exception is the rail's bounded width (TvSurfaceMotion).
 *  - Everything is state-driven (animate*AsState /
 *    AnimatedContent / NavHost specs), so an interrupted
 *    animation retargets from its CURRENT value — it never
 *    restarts and never snaps.
 *  - Content that replaces content fades THROUGH: the
 *    outgoing layer is gone before the incoming one is fully
 *    opaque, so the box's small GPU never blends two
 *    full-screen layers for long.
 *
 * Reduced motion: the shell sets [reduced] from the system
 * animator duration scale (Settings.Global
 * .ANIMATOR_DURATION_SCALE == 0f). While it is set, EVERY spec
 * this object hands out collapses to a snap or a fade of at
 * most 100 ms, and the NavHost specs become None — the app
 * cuts instead of animating, everywhere, from this one flag.
 *
 * Standard Compose 1.7 (BOM 2024.12.01) APIs only.
 */
object TvMotion {

    /**
     * True when the system animator scale is 0 (the viewer, or
     * the TV itself, has turned animations off). Read fresh on
     * every spec access — the `val` specs below are custom
     * getters for exactly this reason — so flipping the system
     * setting takes effect without a restart.
     */
    @Volatile
    var systemReduced: Boolean = false

    /**
     * Effective reduced motion: the system flag OR the
     * Appearance "Reduce animations" toggle. The toggle half
     * is read here, not only in TvShell, because the phone
     * face never composes the shell — phone hero stage,
     * dots and focus springs read these specs too, and the
     * toggle used to reach none of them. Snapshot read, so
     * a Settings flip recomposes spec consumers live.
     */
    val reduced: Boolean
        get() = systemReduced ||
            com.xanyme.app.ui.theme.AppearanceStore.reduceAnimations

    // ── Curves (Material 3 "emphasized" family) ──────────────────
    /** Arrivals: fast start, long soft landing. */
    val Decelerate: Easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
    /** Departures: slow start, quick exit. */
    val Accelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    /** Things that move between two on-screen states. */
    val Standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    // ── Durations (ms) ───────────────────────────────────────────
    object Duration {
        const val Instant = 90      // pressed feedback
        const val ExitShort = 110   // outgoing screen / text
        const val Focus = 160       // focus ring + un-focus
        const val Short = 220       // icon swaps, small reveals
        const val Medium = 320      // screen enter, tab swap, chrome
        const val Long = 450        // image reveal, row entrance
        const val Hero = 700        // hero backdrop cross-fade
    }

    /** The hero rotation interval, kept here for reference. */
    const val HeroIntervalMs = 9_000

    // ── Spec helpers ─────────────────────────────────────────────
    // Under reduced motion each helper returns snap(): the call
    // sites keep their durations and delays written out, and the
    // collapse happens here, once.

    fun <T> enter(durationMillis: Int = Duration.Medium, delayMillis: Int = 0): FiniteAnimationSpec<T> =
        if (reduced) snap() else tween(durationMillis, delayMillis, Decelerate)

    fun <T> exit(durationMillis: Int = Duration.ExitShort, delayMillis: Int = 0): FiniteAnimationSpec<T> =
        if (reduced) snap() else tween(durationMillis, delayMillis, Accelerate)

    fun <T> move(durationMillis: Int = Duration.Medium, delayMillis: Int = 0): FiniteAnimationSpec<T> =
        if (reduced) snap() else tween(durationMillis, delayMillis, Standard)

    /**
     * Focus gains use a spring with a whisper of overshoot
     * (damping 0.9, row 307 — bounce kept, no zoom-big
     * catch-frame at dropped fps) — it reads as physical and, being
     * velocity-based, retargets cleanly when the viewer flicks
     * through a row. ~260 ms to settle at stiffness 420.
     */
    val FocusIn: FiniteAnimationSpec<Float>
        get() = if (reduced) snap() else spring(dampingRatio = 1f, stiffness = 420f) // row 330: no overshoot catch-frame

    /** Focus loss is a quick, non-bouncy tween so the previous
     *  item is never still "hot" after focus has moved on. */
    val FocusOut: FiniteAnimationSpec<Float>
        get() = if (reduced) snap() else tween(Duration.Focus, easing = Accelerate)

    /** Critically damped (no overshoot) — for the rail, which
     *  must never wobble. */
    val Settle: FiniteAnimationSpec<Float>
        get() = if (reduced) snap()
        else spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow + 50f)

    // ── AnimatedContent transitions ──────────────────────────────

    /**
     * Rail destinations (Home ⇄ Search ⇄ My List …): a calm
     * fade-through. The outgoing screen fades in 110 ms; the
     * incoming waits 90 ms, then fades in and settles from
     * 98.5% scale over 320 ms. Size changes snap, so layout
     * never animates.
     */
    fun <S> topLevel(): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        (fadeIn(enter(Duration.Medium, 90)) + scaleIn(enter(Duration.Medium, 90), initialScale = 0.985f)) togetherWith
            fadeOut(exit(Duration.ExitShort)) using SizeTransform(clip = false) { _, _ -> snap() }
    }

    /**
     * Push / pop between Home-style screens and Details (or
     * Details and Player). Forward: the new screen grows in
     * from 94%, the old one swells away to 104% — we move
     * THROUGH it. Back is the exact mirror, so the trip feels
     * reversible.
     */
    fun <S> drill(forward: Boolean): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        val inScale = if (forward) 0.94f else 1.04f
        val outScale = if (forward) 1.04f else 0.94f
        ((fadeIn(enter(Duration.Medium, 60)) + scaleIn(enter(Duration.Medium, 60), initialScale = inScale)) togetherWith
            (fadeOut(exit(140)) + scaleOut(exit(140), targetScale = outScale)) using
            SizeTransform(clip = false) { _, _ -> snap() }).apply { targetContentZIndex = 1f }
    }

    /**
     * Details tabs (Overview / Episodes / Sources / Related).
     * Direction-aware: moving right slides the new content in
     * from the right by 5% of the pane while the old drifts 5%
     * left — a short, physical hint of where you are in the
     * tab order.
     */
    fun <S> tab(indexOf: (S) -> Int): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        val dir = if (indexOf(targetState) >= indexOf(initialState)) 1 else -1
        (fadeIn(enter(Duration.Medium, 60)) + slideInHorizontally(enter(Duration.Medium, 60)) { dir * it / 20 }) togetherWith
            (fadeOut(exit(120)) + slideOutHorizontally(exit(120)) { -dir * it / 20 }) using
            SizeTransform(clip = false) { _, _ -> snap() }
    }

    /**
     * Hero backdrop. The new art fades in OVER the old (700 ms,
     * decelerate) and the old art stays fully opaque underneath
     * until it is covered, then is removed. No mid-fade dip to
     * background, and at most one blended frame-buffer. (The
     * old art's 1 ms fade carries the full Hero delay so it
     * vanishes the moment the new art lands; under reduced
     * motion the delay goes too, or the swap would hang.)
     */
    fun <S> heroBackdrop(): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        (fadeIn(enter(Duration.Hero)) togetherWith
            fadeOut(if (reduced) tween(1) else tween(durationMillis = 1, delayMillis = Duration.Hero)) using
            SizeTransform(clip = false) { _, _ -> snap() }).apply { targetContentZIndex = 1f }
    }

    /**
     * Hero title / meta / buttons (non-focusable content only —
     * Xanyme's hero carries no synopsis text). Timing as
     * coded: old text fades out in 120 ms; new text fades/
     * rises in over 340 ms starting after a 190 ms delay.
     * Claim: no frame has two titles READABLE together.
     * Between the old title finishing (~120 ms) and the new
     * one starting (~190 ms) there is a brief zero-title
     * gap — acceptable, and stated as such. Reduced motion
     * snaps both, so the swap is a cut with no overlap.
     */
    fun <S> heroText(): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        (fadeIn(enter(340, 190)) + slideInVertically(enter(340, 190)) { it / 16 }) togetherWith
            fadeOut(exit(120)) using SizeTransform(clip = false) { _, _ -> snap() }
    }

    /** Small content swaps — play ⇄ pause glyphs, badge text,
     *  "Add" ⇄ "In list". */
    fun <S> swap(): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        (fadeIn(enter(Duration.Short - 60, 40)) + scaleIn(enter(Duration.Short - 60, 40), initialScale = 0.7f)) togetherWith
            (fadeOut(exit(90)) + scaleOut(exit(90), targetScale = 0.7f)) using
            SizeTransform(clip = false) { _, _ -> snap() }
    }

    // ── NavHost transitions (navigation-compose 2.8) ─────────────
    // The same tokens as topLevel()/drill() above, split into the
    // four Enter/Exit halves a NavHost destination declares.
    // Reduced motion: every half is None — the NavHost cuts.

    /** Tab route arriving: fade-through in — 90 ms wait, then a
     *  320 ms fade with a 0.985 settle-in scale. */
    fun AnimatedContentTransitionScope<NavBackStackEntry>.tabEnter(): EnterTransition =
        if (reduced) EnterTransition.None
        else fadeIn(enter(Duration.Medium, 90)) + scaleIn(enter(Duration.Medium, 90), initialScale = 0.985f)

    /** Tab route leaving: gone in 110 ms, before the incoming
     *  screen is opaque — the fade-through's other half. */
    fun AnimatedContentTransitionScope<NavBackStackEntry>.tabExit(): ExitTransition =
        if (reduced) ExitTransition.None
        else fadeOut(exit(Duration.ExitShort))

    /** Returning to a tab route (pop): same fade-through in. */
    fun AnimatedContentTransitionScope<NavBackStackEntry>.tabPopEnter(): EnterTransition =
        if (reduced) EnterTransition.None
        else fadeIn(enter(Duration.Medium, 90)) + scaleIn(enter(Duration.Medium, 90), initialScale = 0.985f)

    /** A tab route being popped away: same quick fade out. */
    fun AnimatedContentTransitionScope<NavBackStackEntry>.tabPopExit(): ExitTransition =
        if (reduced) ExitTransition.None
        else fadeOut(exit(Duration.ExitShort))

    /** Drill forward, arriving: fade + grow in from 94%
     *  (60 ms delay, 320 ms). */
    fun AnimatedContentTransitionScope<NavBackStackEntry>.drillEnter(): EnterTransition =
        if (reduced) EnterTransition.None
        else fadeIn(enter(Duration.Medium, 60)) + scaleIn(enter(Duration.Medium, 60), initialScale = 0.94f)

    /** Drill forward, leaving: fade + swell out to 104%
     *  over 140 ms. */
    fun AnimatedContentTransitionScope<NavBackStackEntry>.drillExit(): ExitTransition =
        if (reduced) ExitTransition.None
        else fadeOut(exit(140)) + scaleOut(exit(140), targetScale = 1.04f)

    /** Drill pop, arriving back: the mirror — fade + settle in
     *  from 104%. */
    fun AnimatedContentTransitionScope<NavBackStackEntry>.drillPopEnter(): EnterTransition =
        if (reduced) EnterTransition.None
        else fadeIn(enter(Duration.Medium, 60)) + scaleIn(enter(Duration.Medium, 60), initialScale = 1.04f)

    /** Drill pop, leaving: fade + shrink out to 94%
     *  over 140 ms. */
    fun AnimatedContentTransitionScope<NavBackStackEntry>.drillPopExit(): ExitTransition =
        if (reduced) ExitTransition.None
        else fadeOut(exit(140)) + scaleOut(exit(140), targetScale = 0.94f)
}
