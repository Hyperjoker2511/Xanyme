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
