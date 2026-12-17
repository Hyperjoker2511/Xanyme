package com.xanyme.app.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Any-phone adaptive sizing (owner's other phone: Home and
 * Details good, but Sources / Settings / Downloads / Browse /
 * History all big and the floating nav overlaps bottom
 * content). The pack design was sized on a ~411x915dp phone;
 * on a ~360x640dp phone (or any phone with a large system
 * font) the same fixed dp/sp reads oversized and the fixed
 * bottom clearances stop matching the nav + safe area.
 *
 * The rule is tiered, and the NORMAL tier is byte-identical
 * to the shipped sizes — a phone like the owner's main one
 * sees no change at all:
 *  - normal:      width >= 380dp AND height >= 720dp AND
 *                 fontScale <= 1.15 -> shipped sizes.
 *  - compact:     width < 380dp OR height < 720dp OR
 *                 fontScale > 1.15 -> scale 0.90, gutter 16,
 *                 nav 60dp, fontScale capped at 1.15.
 *  - veryCompact: width < 340dp OR height < 600dp (small /
 *                 short / landscape phones) -> scale 0.84,
 *                 gutter 14, nav 58dp, fontScale capped 1.10.
 * Even on a normal phone fontScale is capped at 1.30 in the
 * adaptive screens, so a huge system font cannot inflate
 * rows past their cards; Home and Details are NOT wrapped
 * and keep the system font exactly as shipped.
 *
 * Phone only: every consumer gates on !isTv, and
 * [PhoneAdaptiveScope] is a pass-through on TV, so TV layout
 * and D-pad behaviour are untouched.
 */
data class PhoneAdaptive(
    val widthDp: Int,
    val heightDp: Int,
    val fontScale: Float,
    /** 0 normal, 1 compact, 2 veryCompact. */
    val tier: Int
) {
    val compact: Boolean get() = tier > 0

    /** Multiplier for card/row/thumb sizes. */
    val scale: Float get() = when (tier) {
        2 -> 0.84f
        1 -> 0.90f
        else -> 1f
    }

    /** Screen side gutter (shipped pack gutter is 20). */
    val gutter: Dp get() = when (tier) {
        2 -> 14.dp
        1 -> 16.dp
        else -> 20.dp
    }

    /** Floating nav bar height (shipped 66). */
    val navHeight: Dp get() = when (tier) {
        2 -> 58.dp
        1 -> 60.dp
        else -> 66.dp
    }

    /** Floating nav lift off the safe-area bottom. */
    val navBottomMargin: Dp get() = if (compact) 10.dp else 12.dp

    /** Floating nav side margin. */
    val navSideMargin: Dp get() = if (compact) 10.dp else 12.dp

    /** System fontScale, capped so text cannot outgrow cards. */
    val cappedFontScale: Float get() = minOf(
        fontScale,
        when (tier) {
            2 -> 1.10f
            1 -> 1.15f
            else -> 1.30f
        }
    )

    /** [value]dp at this tier's scale (normal = unchanged). */
    fun dp(value: Float): Dp = (value * scale).dp

    /** [value]sp at this tier's scale (normal = unchanged). */
    fun sp(value: Float): TextUnit = (value * scale).sp
}

/** Pure tier rule, pinned by PhoneAdaptiveTest. */
fun phoneAdaptiveFor(
    widthDp: Int,
    heightDp: Int,
    fontScale: Float
): PhoneAdaptive {
    val tier = when {
        widthDp < 340 || heightDp < 600 -> 2
        widthDp < 380 || heightDp < 720 || fontScale > 1.15f -> 1
        else -> 0
    }
    return PhoneAdaptive(widthDp, heightDp, fontScale, tier)
}

/**
 * Poster-grid columns by measured width: 3 on ordinary
 * phones (fewer would make cards BIGGER), more as width
 * grows so cards never balloon on wide/fold/landscape
 * phones. Pure, pinned by PhoneAdaptiveTest.
 */
fun phoneGridColumns(widthDp: Int): Int = when {
    widthDp >= 840 -> 6
    widthDp >= 600 -> 5
    widthDp >= 480 -> 4
    else -> 3
}

/**
 * The current phone's tier. Reads LocalConfiguration (the
 * SYSTEM fontScale), never LocalDensity, so the capped
 * density [PhoneAdaptiveScope] provides cannot talk the tier
 * back down to normal.
 */
@Composable
fun rememberPhoneAdaptive(): PhoneAdaptive {
    val config = LocalConfiguration.current
    return phoneAdaptiveFor(
        widthDp = config.screenWidthDp,
        heightDp = config.screenHeightDp,
        fontScale = config.fontScale
    )
}

/**
 * Bottom content clearance that always clears the floating
 * nav: nav height + its bottom margin + the navigation-bar
 * safe area + a 16dp breathing gap. Every adaptive screen's
 * scroll list uses this as its bottom contentPadding, so the
 * last item rests fully visible above the nav on any phone
 * (gesture or 3-button, any inset) instead of under it.
 */
@Composable
fun rememberPhoneNavClearance(): Dp {
    val ad = rememberPhoneAdaptive()
    val safeBottom = WindowInsets.navigationBars
        .asPaddingValues()
        .calculateBottomPadding()
    return ad.navHeight + ad.navBottomMargin + safeBottom + 16.dp
}

/**
 * Caps fontScale growth inside [content] on the phone (see
 * the tier rule above). Pass-through on TV and whenever the
 * system font is already under the cap, so the normal phone
 * composes exactly as shipped. Applied by MainActivity to
 * the adaptive routes only — never Home, Details or player.
 */
@Composable
fun PhoneAdaptiveScope(isTv: Boolean, content: @Composable () -> Unit) {
    if (isTv) {
        content()
        return
    }
    val ad = rememberPhoneAdaptive()
    val density = LocalDensity.current
    if (ad.cappedFontScale >= density.fontScale) {
        content()
    } else {
        CompositionLocalProvider(
            LocalDensity provides Density(
                density = density.density,
                fontScale = ad.cappedFontScale
            )
        ) { content() }
    }
}
