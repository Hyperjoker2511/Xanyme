package com.xanyme.app.ui.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The Zangetsu-frame sizing model (spec §1 + correction C-B3,
 * 1.15.0): every TV design value is stated in 540-height design
 * units. The shell measures the real window once at the TV root
 * (BoxWithConstraints maxHeight, in dp) and provides
 * `scale = windowHeightDp / 540` here; [du] turns a design-unit
 * length into dp at that scale and [su] turns a design-unit type
 * size into sp at that scale. At the owner's box (960×540
 * logical) the scale is exactly 1, so design units read as dp.
 *
 * The default is 1f so a composition without the TV shell's
 * provider (the phone face, the gates' direct compositions)
 * renders design units 1:1 instead of crashing.
 */
val LocalTvScale: ProvidableCompositionLocal<Float> = compositionLocalOf { 1f }

/** [v] design units as a length: `v × LocalTvScale` dp. */
@Composable
fun du(v: Float): Dp = (v * LocalTvScale.current).dp

/**
 * The one TV page column (1.22.55 patch 1, owner TV
 * verdict: opening Manage zoomed the Sources page).
 * Installed (tab route) sits inside the shell inset
 * start du(78)+safeH / end du(24)+safeH and adds du(54)
 * at the end, so its column edges are BOTH this pad.
 * Full-screen Manage/Repositories used fixed symmetric
 * dp (126 / 64) that matched only at the 960x540
 * reference and jumped the column wider/narrower at
 * every other window scale — read as zoom. Every page
 * in this family now states the same pad from the
 * same formula, so opening one over another moves
 * neither edge, at any scale.
 */
fun tvPageColumnPadDp(scale: Float, safeHDp: Float): Float =
    78f * scale + safeHDp

/** [v] design units as a type size: `v × LocalTvScale` sp. */
@Composable
fun su(v: Float): TextUnit = (v * LocalTvScale.current).sp

/**
 * The real window the TV face is drawing into (1.16.0, brief
 * contract "Window metrics"). 1.15.0 derived its geometry from
 * the already-inset content box, so the hero landed short with
 * black bands around it; geometry that must span the screen
 * (D2: the hero's height) now derives from THIS — the measured
 * window — never from a content box. [widthDp]/[heightDp] are
 * the logical size the shell's BoxWithConstraints reports,
 * [widthPx]/[heightPx] the physical pixels from the window
 * metrics, and [density] the display density tying them
 * together.
 */
data class TvWindow(
    val widthDp: Float, val heightDp: Float,
    val density: Float, val widthPx: Int, val heightPx: Int
)

/**
 * The measured window, provided by TvShell beside [LocalTvScale].
 * The 960×540 default is the reference frame, so a composition
 * without the shell (direct test compositions, the phone face)
 * reads the design frame 1:1 instead of crashing — the same
 * trick as [LocalTvScale]'s 1f default.
 */
val LocalTvWindow: ProvidableCompositionLocal<TvWindow> =
    compositionLocalOf { TvWindow(960f, 540f, 1f, 960, 540) }

/**
 * The last window TvShell measured, for readers outside the
 * composition (the Diagnostics screen's header line). TvShell
 * republishes on every composition; null until the TV shell has
 * composed once (e.g. on the phone, where there is no TV shell).
 *
 * [windowLogClaimed] is the process-level once-guard for the
 * shell's cold-start window Diagnostics entry: the shell claims
 * it before writing, so recompositions and route changes never
 * write the entry twice in one process.
 */
object TvWindowInfo {
    @Volatile var current: TvWindow? = null

    private val windowLogClaimed =
        java.util.concurrent.atomic.AtomicBoolean(false)

    /** True exactly once per process, for the first caller. */
    fun claimWindowLog(): Boolean = windowLogClaimed.compareAndSet(false, true)
}

/**
 * The Home-at-open probe (1.17.4): ONE line per app launch,
 * written by TvHomeScreen after Home first settles — the
 * hero's measured height and window position, the column's
 * resting scroll offset and where focus landed — read by
 * the Diagnostics screen beside the Window line. Three
 * builds in a row were judged by photographs of a screen
 * whose scroll position nobody could see; this line makes
 * every future size report from any box arrive with its own
 * verdict attached. Process-level once-guard, exactly like
 * [TvWindowInfo]'s: one shot per launch, no per-frame work.
 */
object HomeOpenProbe {
    @Volatile var current: String? = null

    private val claimed =
        java.util.concurrent.atomic.AtomicBoolean(false)

    /** True exactly once per process, for the first caller. */
    fun claim(): Boolean = claimed.compareAndSet(false, true)

    /**
     * The second snapshot (1.17.7): the same four values,
     * taken ~2.5 s after the first. 1.17.6's box readings
     * disagreed WITH EACH OTHER across launches (top 0 on
     * one, top −309 on another) — a single shot cannot say
     * whether the page moved AFTER settling or never
     * settled; the pair can. Shown as a second Diagnostics
     * line under the first.
     */
    @Volatile var currentSecond: String? = null

    private val secondClaimed =
        java.util.concurrent.atomic.AtomicBoolean(false)

    /** True exactly once per process, for the first caller. */
    fun claimSecond(): Boolean = secondClaimed.compareAndSet(false, true)
}

/**
 * The OVERSCAN-SAFE frame (1.17.1, Defect 1): the part of the
 * window a cropping TV actually shows. The 1.17.0 Home v2
 * shell exempted Home from every inset and drew the rail,
 * the switch pill and the hero's controls at the window's
 * absolute edges; on the owner's Jio box the TV's overscan
 * crop sliced the rail's icons at the left edge and jammed
 * the corner controls into the crop (his photo). Backdrop
 * ART still bleeds edge-to-edge — it is a picture, cropping
 * it costs nothing — but every control, the rail and all
 * row content compose INSIDE this frame.
 *
 * The horizontal inset is the owner's effective
 * SafeMargins value (the same machinery the Details page
 * and the player have used since 1.1.9; since 1.17.2 it is
 * the 48dp design floor plus the Screen-edges calibration
 * extra — never below the floor), read by TvShell from
 * the real window and provided here, so Home, Details and
 * the shell all share ONE safe frame instead of each
 * inventing its own margin. The vertical inset is the
 * approved hero-fix mockup's frame line: 64px at the
 * 1920×1080 reference = 32dp (the mockup's dashed frame
 * is 96px in from the sides, 64px from the top and
 * bottom).
 */
data class TvSafeFrame(
    val widthDp: Float,
    val heightDp: Float,
    val insetHDp: Float,
    val insetVDp: Float
) {
    companion object {
        /** The approved frame's vertical inset (hero-fix
         *  mockup: 64px of 1080 at the reference scale). */
        const val FRAME_V_INSET_DP = 32f

        /** The reference frame at the default margin —
         *  what harness compositions that never pass through
         *  TvShell see. */
        val DEFAULT = of(960f, 540f, 48f, FRAME_V_INSET_DP)

        /** The safe frame inside a [windowW]×[windowH]
         *  window for a uniform [insetDp] overscan margin. */
        fun of(windowW: Float, windowH: Float, insetDp: Float): TvSafeFrame =
            of(windowW, windowH, insetDp, insetDp)

        /** The safe frame inside a [windowW]×[windowH]
         *  window, horizontal and vertical insets apart. */
        fun of(
            windowW: Float, windowH: Float,
            insetHDp: Float, insetVDp: Float
        ): TvSafeFrame =
            TvSafeFrame(
                widthDp = (windowW - insetHDp * 2f).coerceAtLeast(0f),
                heightDp = (windowH - insetVDp * 2f).coerceAtLeast(0f),
                insetHDp = insetHDp,
                insetVDp = insetVDp
            )
    }
}

val LocalTvSafeFrame = compositionLocalOf { TvSafeFrame.DEFAULT }
