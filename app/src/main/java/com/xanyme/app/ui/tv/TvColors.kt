package com.xanyme.app.ui.tv

import androidx.compose.ui.graphics.Color

/**
 * The Zangetsu-frame colour tokens (spec §3.1, 1.15.0). Flat
 * colours only — the TV face carries no glass, no blur and no
 * gradient surfaces in this frame; the page background is [Bg]
 * everywhere and the accent jobs stay white (the viewer's accent
 * pick reaches only the §3.4 *row* focus halo, never a ring).
 */
object TvColors {
    /** Page background, everywhere on the TV face. */
    val Bg: Color
        get() = if (com.xanyme.app.ui.theme.AppearanceStore.amoled) {
            Color.Black
        } else {
            Color(0xFF0B0B0F)
        }

    /** Raised surface (menus, panels). */
    val Surface: Color
        get() = if (com.xanyme.app.ui.theme.AppearanceStore.amoled) {
            Color(0xFF0D0D10)
        } else {
            Color(0xFF16161C)
        }

    /** Second raised surface (resting buttons, chips). */
    val Surface2: Color = Color(0xFF20212A)

    /** Settings card fill (spec §3.8). */
    val Card: Color
        get() = if (com.xanyme.app.ui.theme.AppearanceStore.amoled) {
            Color(0xFF08080A)
        } else {
            Color(0xFF111116)
        }

    /** Primary text. */
    val Text: Color = Color(0xFFFFFFFF)

    /** Secondary text (titles under art, subtitles). */
    val Secondary: Color = Color(0xFFA7A7B2)

    /** Tertiary text (chevrons, quiet hints). */
    val Tertiary: Color = Color(0xFF6E6E78)

    /** The score star's gold (spec §3.3) — the frame's only
     *  saturated colour, and only in that one job. */
    val Gold: Color = Color(0xFFFFC53D)
}
