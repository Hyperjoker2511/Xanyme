package com.xanyme.app.ui.components

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * Nav glass tiers (owner ruling 2026-12-13, built 1.18.1):
 * transparent liquid nav on TV + phone, tiered by device.
 *  - [Liquid]: full liquid glass — real backdrop blur
 *    (Haze) under a translucent tint. Earned by API 31+
 *    (RenderEffect) with >= ~3.5 GB RAM and not a low-RAM
 *    device: the owner's M31 (Android 16, 6 GB) sits here.
 *  - [Frosted]: light frosted — translucent gradient fill +
 *    bright border + top highlight, NO blur cost. The 2 GB
 *    TV box (API 30) and the Android 9 2 GB phone sit here;
 *    owner: "light frosted for lower devices, it looks
 *    premium". The fill is deliberately much lighter than
 *    the old 78%-solid rail so the frost is VISIBLE.
 */
enum class NavGlassTier { Liquid, Frosted }

fun Context.navGlassTier(): NavGlassTier {
    if (com.xanyme.app.ui.theme.DeviceTier.weak) return NavGlassTier.Frosted
    // TV boxes (even 4 GB+ API 31+) use budget GPUs where full-screen
    // Haze RenderEffect blur stalls every scroll frame; keep crisp
    // frosted glass on TV and real blur on capable phones.
    val uiMode = getSystemService(Context.UI_MODE_SERVICE) as? android.app.UiModeManager
    if (uiMode?.currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) {
        return NavGlassTier.Frosted
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return NavGlassTier.Frosted
    val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        ?: return NavGlassTier.Frosted
    if (am.isLowRamDevice) return NavGlassTier.Frosted
    val info = ActivityManager.MemoryInfo()
    am.getMemoryInfo(info)
    // ~3.5 GB total RAM floor: 4 GB+ phones earn liquid,
    // 2 GB devices stay frosted.
    return if (info.totalMem >= 3_500_000_000L) NavGlassTier.Liquid
    else NavGlassTier.Frosted
}

/**
 * The frosted/liquid finish for a nav bar. [base] is the
 * bar's dark glass colour; the caller owns shadow + shape
 * placement. Liquid needs the [HazeState] whose source is
 * the content scrolling under the bar; without one (or on
 * the frosted tier) the same visible frost is painted with
 * pure Compose translucency.
 */
fun Modifier.navGlass(
    tier: NavGlassTier,
    hazeState: HazeState?,
    shape: Shape,
    // Row 307: during a route transition the blur freezes
    // to the flat frosted fill (same shape/tint/border) so
    // the backdrop is not re-blurred on every fade frame;
    // real blur resumes the moment the transition ends.
    frozen: Boolean = false,
    base: Color = if (
        com.xanyme.app.ui.theme.AppearanceStore.darkActive
    ) {
        Color(0xFF121218)
    } else {
        Color(0xFFF2F2F6)
    }
): Modifier {
    // Glass intensity (1.22.7): 0 soft / 1 standard (shipped
    // values) / 2 strong — blur radius + tint alpha scale.
    val intensity = com.xanyme.app.ui.theme.AppearanceStore.glassIntensity
    // Row 307 blur budget: capped at 18 dp (was 32 standard
    // / 48 strong). On the M31-class GPU the full-radius
    // re-blur of the whole backdrop every scroll/transition
    // frame ate the frame budget; 18 dp keeps the visible
    // frost. Within the cap the tiers stay DISTINCT
    // (patch5 reviewer: standard and strong both sat at
    // 18, so Strong changed only tint): soft 10, standard
    // 14, strong the full 18 cap.
    val blurDp = when (intensity) {
        0 -> 10.dp
        2 -> 18.dp
        else -> 14.dp
    }
    val tintAlpha = when (intensity) { 0 -> 0.45f; 2 -> 0.88f; else -> 0.72f }
    val glass = if (tier == NavGlassTier.Liquid && hazeState != null && !frozen) {
        Modifier.hazeEffect(state = hazeState) {
            blurRadius = blurDp
            noiseFactor = 0.04f
            backgroundColor = base.copy(alpha = tintAlpha - 0.17f)
            tints = listOf(HazeTint(base.copy(alpha = tintAlpha)))
            fallbackTint = HazeTint(base.copy(alpha = tintAlpha))
        }
    } else {
        // Light frosted: a top-lit translucent gradient —
        // highlight at the top edge melting into the dark
        // glass — so content ghosts through and the bar
        // reads frosted, not solid.
        Modifier.background(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.20f),
                    base.copy(alpha = tintAlpha - 0.17f),
                    base.copy(alpha = tintAlpha - 0.04f)
                )
            ),
            shape = shape
        )
    }
    return this
        .clip(shape)
        .then(glass)
        .border(
            1.dp,
            if (com.xanyme.app.ui.theme.AppearanceStore.darkActive) {
                Color.White.copy(alpha = 0.30f)
            } else {
                Color.Black.copy(alpha = 0.18f)
            },
            shape
        )
}
