package com.xanyme.app.ui.tv

import androidx.compose.ui.graphics.Color

/**
 * The Zangetsu-frame colour tokens (spec §3.1, 1.15.0). Flat
 * colours only — the TV face carries no glass, no blur and no
 * gradient surfaces in this frame; the page background is [Bg]
 * everywhere. Focus rings take the viewer's accent (white by
 * default — see TvFocus).
 */
object TvColors {
    /** Page background, everywhere on the TV face. */
    val Bg: Color
        get() = when {
            !com.xanyme.app.ui.theme.AppearanceStore.darkActive ->
                Color(0xFFF4F4F7)
            com.xanyme.app.ui.theme.AppearanceStore.amoled -> Color.Black
            else -> Color(0xFF050507)
        }

    /** Raised surface (menus, panels). */
    val Surface: Color
        get() = when {
            !com.xanyme.app.ui.theme.AppearanceStore.darkActive ->
                Color.White
            com.xanyme.app.ui.theme.AppearanceStore.amoled ->
                Color(0xFF0A0A0A)
            else -> Color(0xFF101014)
        }

    /** Second raised surface (resting buttons, chips). */
    val Surface2: Color
        get() = when {
            !com.xanyme.app.ui.theme.AppearanceStore.darkActive ->
                Color(0xFFE8E8EE)
            com.xanyme.app.ui.theme.AppearanceStore.amoled ->
                Color(0xFF1A1A1A)
            else -> Color(0xFF1B1B22)
        }

    /** Settings card fill (spec §3.8). */
    val Card: Color
        get() = when {
            !com.xanyme.app.ui.theme.AppearanceStore.darkActive ->
                Color.White
            com.xanyme.app.ui.theme.AppearanceStore.amoled ->
                Color(0xFF0E0E12)
            else -> Color(0xFF14141A)
        }

    /** Primary text. */
    val Text: Color
        get() = if (com.xanyme.app.ui.theme.AppearanceStore.darkActive) {
            Color(0xFFF4F2FA)
        } else {
            Color(0xFF141419)
        }

    /** Secondary text (titles under art, subtitles). */
    val Secondary: Color
        get() = if (com.xanyme.app.ui.theme.AppearanceStore.darkActive) {
            Color(0xFFA7A3B8)
        } else {
            Color(0xFF55555F)
        }

    /** Tertiary text (chevrons, quiet hints). */
    val Tertiary: Color
        get() = if (com.xanyme.app.ui.theme.AppearanceStore.darkActive) {
            Color(0xFF6E6A82)
        } else {
            Color(0xFF8A8A96)
        }

    /** Focus ring/border (1.22.8 audit): white on dark,
     *  near-black on light — a white ring on the light Bg
     *  was invisible. Text over backdrop art/scrims keeps
     *  its own white; this is only for rings over Bg/surface. */
    val FocusRing: Color
        get() = if (com.xanyme.app.ui.theme.AppearanceStore.darkActive) {
            Color.White
        } else {
            Color(0xFF141419)
        }

    /** The score star's gold (spec §3.3) — the frame's only
     *  saturated colour, and only in that one job. */
    val Gold: Color = com.xanyme.app.ui.theme.SemanticColors.ScoreGold
}
