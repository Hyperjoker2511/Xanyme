package com.xanyme.app.ui.tv

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.navigation.NavBackStackEntry
import com.xanyme.app.ui.theme.MotionMode
import com.xanyme.app.ui.theme.MotionPolicy
import com.xanyme.app.ui.theme.XMotion

/**
 * TV motion — Patch D: a thin delegate over the ONE token
 * system ([XMotion] / [MotionPolicy]). The TV rules it
 * keeps from 1.16.0–1.22.68, now with the owner's caps:
 *  - Incoming-only pages: 120 ms fade, exit None, one
 *    tree, no scale/rise — no ghost, no zoom, D-pad live
 *    from frame one (Patch B, refined).
 *  - Nothing finite past 350 ms; hero art 320 ms.
 *  - Reduced: 80 ms fades, no travel/stagger/shimmer.
 *  - Off (toggle or system animator scale 0): static.
 *  - Interruptible state-driven specs only; focus ring
 *    snaps (row 343 — a faded ring ghosts the old item).
 */
object TvMotion {

    /** System animator scale == 0, published by TvShell /
     *  MainActivity into the shared token system. */
    var systemReduced: Boolean
        get() = XMotion.systemOff
        set(value) {
            XMotion.systemOff = value
        }

    /** Reduced OR Off — legacy consumers that only need
     *  "do not travel / do not auto-rotate". */
    val reduced: Boolean
        get() = XMotion.mode != MotionMode.On

    val mode: MotionMode get() = XMotion.mode

    val Decelerate: Easing get() = XMotion.Decelerate
    val Accelerate: Easing get() = XMotion.Accelerate
    val Standard: Easing get() = XMotion.Standard

    object Duration {
        const val Instant = MotionPolicy.PRESS_MS
        const val ExitShort = MotionPolicy.EXIT_MS
        const val Focus = MotionPolicy.FOCUS_MS
        const val Short = MotionPolicy.SHORT_MS
        const val Medium = MotionPolicy.MEDIUM_MS
        const val Long = MotionPolicy.HERO_MS
        const val Hero = MotionPolicy.HERO_MS
    }

    const val HeroIntervalMs = 6_500

    fun <T> enter(
        durationMillis: Int = Duration.Medium,
        delayMillis: Int = 0
    ): FiniteAnimationSpec<T> = XMotion.enter(durationMillis, delayMillis)

    fun <T> exit(
        durationMillis: Int = Duration.ExitShort,
        delayMillis: Int = 0
    ): FiniteAnimationSpec<T> = XMotion.exit(durationMillis, delayMillis)

    fun <T> move(
        durationMillis: Int = Duration.Medium,
        delayMillis: Int = 0
    ): FiniteAnimationSpec<T> = XMotion.move(durationMillis, delayMillis)

    val FocusIn: FiniteAnimationSpec<Float>
        get() = XMotion.springFocus()

    val FocusOut: FiniteAnimationSpec<Float>
        get() = XMotion.springFocusOut()

    val Settle: FiniteAnimationSpec<Float>
        get() = XMotion.springSettle()

    // ── AnimatedContent transitions ──────────────────────
    // Content swaps inside one page (hero, tabs): outgoing
    // leaves first/fast, incoming fades over the opaque
    // page — never two readable layers, never a slide.

    fun <S> topLevel(): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        // Opaque incoming, old cuts (1.23.0 fix-all):
        // no frame blends two pages' text.
        fadeIn(
            enter(MotionPolicy.PAGE_TV_MS), initialAlpha = 1f
        ) togetherWith
            fadeOut(tween(1)) using
            SizeTransform(clip = false) { _, _ -> snap() }
    }

    fun <S> drill(forward: Boolean): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        (fadeIn(
            enter(MotionPolicy.PAGE_TV_MS), initialAlpha = 1f
        ) togetherWith
            fadeOut(tween(1)) using
            SizeTransform(clip = false) { _, _ -> snap() })
            .apply { targetContentZIndex = 1f }
    }

    /** Details tabs: incoming fade only (Patch D). */
    fun <S> tab(indexOf: (S) -> Int): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        fadeIn(
            enter(MotionPolicy.SHORT_MS), initialAlpha = 1f
        ) togetherWith
            fadeOut(tween(1)) using
            SizeTransform(clip = false) { _, _ -> snap() }
    }

    /**
     * Hero backdrop: new art fades over old in 320 ms; the
     * old art stays opaque underneath until covered, then
     * is removed in 1 ms. Reduced: 80 ms. Off: cut.
     */
    fun <S> heroBackdrop(): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        val heroMs = MotionPolicy.durationFor(mode, MotionPolicy.HERO_MS)
        (fadeIn(enter(MotionPolicy.HERO_MS)) togetherWith
            fadeOut(
                if (heroMs == 0) tween(1)
                else tween(durationMillis = 1, delayMillis = heroMs)
            ) using
            SizeTransform(clip = false) { _, _ -> snap() })
            .apply { targetContentZIndex = 1f }
    }

    /**
     * Hero title/meta: old fades out in 120 ms, new fades
     * in (phone rise is HeroBanner's own copy motion; the
     * stage itself never translates text on TV). No frame
     * has two titles readable together.
     */
    fun <S> heroText(): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        // Opaque incoming (1.22.70 ghost cure): old title
        // cuts in 1 ms, new title is never half-alpha over
        // it. TV text does not translate.
        val enterTransition = fadeIn(
            enter(MotionPolicy.MEDIUM_MS), initialAlpha = 1f
        )
        enterTransition togetherWith
            fadeOut(tween(1)) using
            SizeTransform(clip = false) { _, _ -> snap() }
    }

    /** Small glyph swaps (play/pause, badges). Scale is
     *  travel: Reduced/Off fade/snap via the spec helpers. */
    fun <S> swap(): AnimatedContentTransitionScope<S>.() -> ContentTransform = {
        if (mode == MotionMode.On) {
            (fadeIn(enter(MotionPolicy.FOCUS_MS), initialAlpha = 1f) +
                scaleIn(move(MotionPolicy.FOCUS_MS), initialScale = 0.8f)) togetherWith
                fadeOut(tween(1)) using
                SizeTransform(clip = false) { _, _ -> snap() }
        } else {
            fadeIn(enter(MotionPolicy.FOCUS_MS), initialAlpha = 1f) togetherWith
                fadeOut(tween(1)) using
                SizeTransform(clip = false) { _, _ -> snap() }
        }
    }

    // ── NavHost halves: incoming-only (Patch B + D) ──────

    fun AnimatedContentTransitionScope<NavBackStackEntry>.tabEnter(): EnterTransition =
        EnterTransition.None

    fun AnimatedContentTransitionScope<NavBackStackEntry>.tabExit(): ExitTransition =
        ExitTransition.None

    fun AnimatedContentTransitionScope<NavBackStackEntry>.tabPopEnter(): EnterTransition =
        EnterTransition.None

    fun AnimatedContentTransitionScope<NavBackStackEntry>.tabPopExit(): ExitTransition =
        ExitTransition.None

    fun AnimatedContentTransitionScope<NavBackStackEntry>.drillEnter(): EnterTransition =
        EnterTransition.None

    fun AnimatedContentTransitionScope<NavBackStackEntry>.drillExit(): ExitTransition =
        ExitTransition.None

    fun AnimatedContentTransitionScope<NavBackStackEntry>.drillPopEnter(): EnterTransition =
        EnterTransition.None

    fun AnimatedContentTransitionScope<NavBackStackEntry>.drillPopExit(): ExitTransition =
        ExitTransition.None
}
