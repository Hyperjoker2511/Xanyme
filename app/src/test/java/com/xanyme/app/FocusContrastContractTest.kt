package com.xanyme.app

import androidx.compose.ui.graphics.Color
import com.xanyme.app.ui.theme.Accent
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.SurfaceDark
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Item 4 gate (1.8.0): focused episode-row title contrast,
 * MEASURED from the shipped colours — not eyeballed from the
 * owner's photo (where glare may have contributed).
 *
 * The layer stack behind a focused row's title, in order:
 *  1. the page surface the row sits on — Details rows sit on
 *     the details sheet (SurfaceDark, opaque, over the page's
 *     BackgroundDark); SourceDetails rows sit directly on the
 *     theme background (BackgroundDark);
 *  2. the focused tint from Common.kt's tvRowFocusRing:
 *     colorScheme.primary at alpha 0.14 over that surface (the
 *     ring itself is a border and carries no text);
 *  3. the title text: Color.White, bold, 17sp on TV in BOTH
 *     row systems (DetailsEpisodeRow, SourceEpisodeRow).
 *
 * 17sp bold is WCAG LARGE text (bar: 3:1); the stricter
 * normal-text bar (4.5:1) is asserted too. Both shipped
 * primaries are measured: White (the owner's default since
 * 1.6.0) and the violet preset (Accent, 0xFF8B5CF6).
 *
 * Measured results (computed from the constants below, and
 * reproduced in the delivery report):
 *  - White primary over SurfaceDark: composite ≈ rgb(49,49,53),
 *    contrast ≈ 12.87:1
 *  - Violet primary over SurfaceDark: composite ≈ rgb(33,27,52),
 *    contrast ≈ 16.56:1
 *  - White primary over BackgroundDark: ≈ 14.72:1
 *  - Violet primary over BackgroundDark: ≈ 18.25:1
 * Every pair clears BOTH bars by a wide margin, so Item 4
 * changes NO production colour — this test pins that verdict:
 * if a future tint/surface change drops a pair under 4.5:1,
 * this gate fails before the owner's eyes have to.
 *
 * The 0.14 alpha is tvRowFocusRing's shipped constant
 * (Common.kt); it is restated here because a Modifier chain
 * cannot be read back at runtime — if the production alpha
 * changes, this constant must change with it, and the numbers
 * above must be recomputed.
 */
@RunWith(RobolectricTestRunner::class)
class FocusContrastContractTest {

    private val focusTintAlpha = 0.14f

    /** sRGB channel (0..1) → linear, per WCAG 2.x. */
    private fun linear(c: Float): Double {
        val d = c.toDouble()
        return if (d <= 0.04045) d / 12.92 else Math.pow((d + 0.055) / 1.055, 2.4)
    }

    private fun luminance(color: Color): Double =
        0.2126 * linear(color.red) +
            0.7152 * linear(color.green) +
            0.0722 * linear(color.blue)

    /** Alpha-composite [fg] at [alpha] over opaque [bg]. */
    private fun composite(fg: Color, alpha: Float, bg: Color): Color = Color(
        red = fg.red * alpha + bg.red * (1f - alpha),
        green = fg.green * alpha + bg.green * (1f - alpha),
        blue = fg.blue * alpha + bg.blue * (1f - alpha)
    )

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test
    fun focusedRowTitle_whiteText_clearsBothBars_underBothPrimaries() {
        val primaries = listOf(
            "White (owner default)" to Color.White,
            "Violet preset" to Accent
        )
        val surfaces = listOf(
            "SurfaceDark (Details sheet)" to SurfaceDark,
            "BackgroundDark (SourceDetails page)" to BackgroundDark
        )
        for ((primaryName, primary) in primaries) {
            for ((surfaceName, surface) in surfaces) {
                val focusedBg = composite(primary, focusTintAlpha, surface)
                val ratio = contrast(Color.White, focusedBg)
                println(
                    "PROOF focus contrast $primaryName over $surfaceName = " +
                        String.format("%.2f", ratio) + ":1"
                )
                assertTrue(
                    "$primaryName over $surfaceName: $ratio < 3:1 (large-text bar)",
                    ratio >= 3.0
                )
                assertTrue(
                    "$primaryName over $surfaceName: $ratio < 4.5:1 (normal-text bar)",
                    ratio >= 4.5
                )
            }
        }
    }
}
