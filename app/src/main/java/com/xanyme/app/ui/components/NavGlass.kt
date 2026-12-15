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
    base: Color = Color(0xFF121218)
): Modifier {
    val glass = if (tier == NavGlassTier.Liquid && hazeState != null) {
        Modifier.hazeEffect(state = hazeState) {
            blurRadius = 32.dp
            noiseFactor = 0.04f
            backgroundColor = base.copy(alpha = 0.55f)
            tints = listOf(HazeTint(base.copy(alpha = 0.72f)))
            fallbackTint = HazeTint(base.copy(alpha = 0.72f))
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
                    base.copy(alpha = 0.55f),
                    base.copy(alpha = 0.68f)
                )
            ),
            shape = shape
        )
    }
    return this
        .clip(shape)
        .then(glass)
        .border(1.dp, Color.White.copy(alpha = 0.30f), shape)
}
