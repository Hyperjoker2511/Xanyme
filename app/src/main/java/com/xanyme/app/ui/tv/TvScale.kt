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
