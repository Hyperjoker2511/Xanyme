package com.xanyme.app.ui.screens

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * 1.14.0 — Automatic sizing: a verbatim port of the approved
 * Crunchyroll-style pack's sizing engine (`layout.ts` in
 * `~/workspace/xanyme-design/sift-crunchyroll-pack/src/`).
 *
 * Nothing on the TV Home face uses a fixed dp budget. Every size is
 * derived from the dp size the TV actually reports (W x H) through
 * proportional tokens with min/max clamps. `compute` is a pure
 * function of W and H so the gates can pin its output without
 * composing anything. No Compose, no Android framework calls.
 *
 * Allocation order (spec §1.3, verbatim from `computeLayout`):
 *  1. Nav first: navH = clamp(9% H, 40, 112).
 *  2. Poster size from WIDTH, capped by HEIGHT:
 *     posterW = (W - side - 6 x gap) / 6.35; posterH = posterW / (2/3);
 *     posterH = min(posterH, 36% H). Record which bound won.
 *  3. Hero gets what remains, and compresses FIRST: heroH = H - navH -
 *     rowBlock. If heroNeed > H - navH - rowChrome - posterH, step the
 *     hero factor f down 1.00 -> 0.78 in 0.02 steps, recomputing every
 *     `shrinks` token each step (min clamps still apply).
 *  4. Only if the hero still cannot fit at f = 0.78 do posters shrink:
 *     posterH = H - navH - rowChrome - heroNeed (record `hero-floor`).
 *     Never the reverse. posterH floor 40dp.
 *  5. posterW = posterH x (2/3); heroCol = clamp(64% W, 280, 1400);
 *     visibleFull = floor((W - side + gap) / (posterW + gap));
 *     visibleExact = (W - side + gap) / (posterW + gap).
 *
 * Proof table (spec §1.6, recomputed from the pack's own `layout.ts`
 * in Node, 2026-12-07 — values in dp, rounded to 1):
 *
 * | Canvas          | Nav  | Hero  | Row 1 block | Poster w x h | Across  | f    | Limited by |
 * | 480p 853x480    | 43.2 | 199.3 | 237.5       | 115.2x172.8  | 6+0.61  | 1.00 | height-cap |
 * | 540p 960x540    | 48.6 | 224.6 | 266.8       | 129.6x194.4  | 6+0.62  | 1.00 | height-cap |
 * | 720p 1280x720   | 64.8 | 299.5 | 355.7       | 172.8x259.2  | 6+0.62  | 1.00 | height-cap |
 * | 1080p 1920x1080 | 97.2 | 449.3 | 533.5       | 259.2x388.8  | 6+0.62  | 1.00 | height-cap |
 * | 4:3 1024x768    | 69.1 | 380.9 | 318.0       | 143.4x215.0  | 6+0.40  | 1.00 | width      |
 * | 21:9 1680x720   | 64.8 | 299.5 | 355.7       | 172.8x259.2  | 8+0.48  | 1.00 | height-cap |
 *
 * At 16:9 all four reference sizes produce identical percentages
 * (nav 9.0%, hero 41.6%, row 1 49.4%). The owner's box reports
 * 960x540 dp — the 540p row is its row, but the builder must still
 * measure it at runtime, never hard-code it.
 */
data class HomeLayoutTokens(
    val navH: Dp,
    val side: Dp,
    val gap: Dp,
    val navWord: Dp,
    val navTabF: Dp,
    val navTabH: Dp,
    val navTabPad: Dp,
    val navTabGap: Dp,
    val navIcon: Dp,
    val heroTitleMax: Dp,
    val heroTitleMin: Dp,
    val heroMeta: Dp,
    val heroSyn: Dp,
    val heroBtnH: Dp,
    val heroBtnF: Dp,
    val heroBtnPad: Dp,
    val heroBtnGap: Dp,
    val heroGapA: Dp,
    val heroGapB: Dp,
    val heroGapC: Dp,
    val heroPadTop: Dp,
    val heroPadBottom: Dp,
    val rowPadTop: Dp,
    val rowPadBottom: Dp,
    val rowTitleF: Dp,
    val rowTitleGap: Dp,
    val capTitleF: Dp,
    val capSubF: Dp,
    val capGap: Dp,
    val radius: Dp,
    val ring: Dp,
    val ringOffset: Dp
)

enum class PosterLimitedBy { WIDTH, HEIGHT_CAP, HERO_FLOOR }

data class HomeLayout(
    val w: Dp,
    val h: Dp,
    val t: HomeLayoutTokens,
    val heroCol: Dp,
    val navH: Dp,
    val heroH: Dp,
    /** One row block — the rows viewport is exactly this tall. */
    val rowBlock: Dp,
    val heroNeed: Dp,
    val heroFactor: Double,
    val posterW: Dp,
    val posterH: Dp,
    val rowTitleBox: Dp,
    val capH: Dp,
    val visibleFull: Int,
    val visibleExact: Double,
    val posterLimitedBy: PosterLimitedBy,
    val heroCompressed: Boolean
) {
    companion object {
        private const val POSTER_ASPECT = 2.0 / 3.0 // width / height
        private const val POSTER_MAX_HEIGHT_PCT = 36.0
        private const val VISIBLE_TARGET = 6.35
        private const val HERO_COL_PCT = 64.0
        private const val HERO_COL_MIN = 280.0
        private const val HERO_COL_MAX = 1400.0
        private const val HERO_MIN_SHRINK = 0.78
        private const val TITLE_LINE_HEIGHT = 1.1
        private const val SYN_LINE_HEIGHT = 1.4
        private const val SYN_LINES = 2
        private const val TITLE_MAX_LINES = 2
        private const val POSTER_MIN_HEIGHT = 40.0

        private fun clamp(v: Double, a: Double, b: Double): Double =
            min(b, max(a, v))

        /** One token: clamp(pct% x H|W x (shrinks ? f : 1), min, max). */
        private fun token(
            w: Double,
            h: Double,
            relH: Boolean,
            pct: Double,
            minV: Double,
            maxV: Double,
            shrinks: Boolean,
            f: Double
        ): Double {
            val ref = if (relH) h else w
            val ff = if (shrinks) f else 1.0
            return clamp(pct / 100.0 * ref * ff, minV, maxV)
        }

        private fun tokens(w: Double, h: Double, f: Double): HomeLayoutTokens =
            HomeLayoutTokens(
                navH = token(w, h, true, 9.0, 40.0, 112.0, false, f).dp,
                side = token(w, h, false, 4.5, 24.0, 96.0, false, f).dp,
                gap = token(w, h, false, 1.1, 8.0, 24.0, false, f).dp,
                navWord = token(w, h, true, 3.0, 13.0, 40.0, false, f).dp,
                navTabF = token(w, h, true, 2.2, 10.0, 30.0, false, f).dp,
                navTabH = token(w, h, true, 4.8, 22.0, 66.0, false, f).dp,
                navTabPad = token(w, h, true, 2.2, 9.0, 30.0, false, f).dp,
                navTabGap = token(w, h, true, 0.6, 3.0, 10.0, false, f).dp,
                navIcon = token(w, h, true, 4.8, 22.0, 66.0, false, f).dp,
                heroTitleMax = token(w, h, true, 5.5, 16.0, 80.0, true, f).dp,
                heroTitleMin = token(w, h, true, 3.4, 13.0, 48.0, false, f).dp,
                heroMeta = token(w, h, true, 2.2, 10.0, 30.0, true, f).dp,
                heroSyn = token(w, h, true, 2.3, 10.5, 32.0, true, f).dp,
                heroBtnH = token(w, h, true, 5.8, 26.0, 80.0, true, f).dp,
                heroBtnF = token(w, h, true, 2.1, 10.0, 28.0, true, f).dp,
                heroBtnPad = token(w, h, true, 2.6, 11.0, 36.0, true, f).dp,
                heroBtnGap = token(w, h, true, 1.3, 5.0, 18.0, true, f).dp,
                heroGapA = token(w, h, true, 1.3, 5.0, 18.0, true, f).dp,
                heroGapB = token(w, h, true, 1.2, 4.0, 16.0, true, f).dp,
                heroGapC = token(w, h, true, 2.0, 7.0, 28.0, true, f).dp,
                heroPadTop = token(w, h, true, 1.5, 5.0, 22.0, true, f).dp,
                heroPadBottom = token(w, h, true, 1.8, 6.0, 26.0, true, f).dp,
                rowPadTop = token(w, h, true, 1.3, 5.0, 18.0, false, f).dp,
                rowPadBottom = token(w, h, true, 2.4, 8.0, 36.0, false, f).dp,
                rowTitleF = token(w, h, true, 2.6, 11.0, 36.0, false, f).dp,
                rowTitleGap = token(w, h, true, 1.1, 4.0, 16.0, false, f).dp,
                capTitleF = token(w, h, true, 1.9, 8.5, 26.0, false, f).dp,
                capSubF = token(w, h, true, 1.6, 8.0, 22.0, false, f).dp,
                capGap = token(w, h, true, 0.8, 3.0, 12.0, false, f).dp,
                radius = token(w, h, true, 0.9, 4.0, 14.0, false, f).dp,
                ring = token(w, h, true, 0.35, 1.5, 5.0, false, f).dp,
                ringOffset = token(w, h, true, 0.3, 1.0, 4.0, false, f).dp
            )

        /** Two title lines at start size + meta + two synopsis lines
         *  + buttons, with the engine's gaps — the hero reserves for
         *  the worst case. */
        private fun heroNeedOf(t: HomeLayoutTokens): Double =
            t.heroPadTop.value +
                TITLE_MAX_LINES * t.heroTitleMax.value * TITLE_LINE_HEIGHT +
                t.heroGapA.value +
                t.heroMeta.value * 1.4 +
                t.heroGapB.value +
                SYN_LINES * t.heroSyn.value * SYN_LINE_HEIGHT +
                t.heroGapC.value +
                t.heroBtnH.value +
                t.heroPadBottom.value

        fun compute(w: Dp, h: Dp): HomeLayout {
            val wd = w.value.toDouble()
            val hd = h.value.toDouble()
            val base = tokens(wd, hd, 1.0)
            val navH = base.navH.value.toDouble()
            // Row chrome: everything in a row block except the poster
            // itself (rowChrome is independent of posterH).
            val rowChrome =
                base.rowPadTop.value +
                    base.rowTitleF.value * 1.25 +
                    base.rowTitleGap.value +
                    base.capTitleF.value * 1.3 +
                    base.capSubF.value * 1.3 +
                    base.capGap.value +
                    base.rowPadBottom.value

            // 1) Poster size from WIDTH, capped by HEIGHT.
            val wFromWidth = (wd - base.side.value - 6 * base.gap.value) / VISIBLE_TARGET
            val hFromWidth = wFromWidth / POSTER_ASPECT
            val hCap = POSTER_MAX_HEIGHT_PCT / 100.0 * hd
            var posterH = min(hFromWidth, hCap)
            var limitedBy: PosterLimitedBy =
                if (hFromWidth <= hCap) PosterLimitedBy.WIDTH else PosterLimitedBy.HEIGHT_CAP

            // 2) Hero gets what remains; the HERO compresses first.
            var f = 1.0
            var t = tokens(wd, hd, f)
            var need = heroNeedOf(t)
            fun avail() = hd - navH - rowChrome - posterH
            val step = 0.02
            while (need > avail() && f > HERO_MIN_SHRINK + 1e-6) {
                f = max(HERO_MIN_SHRINK, f - step)
                t = tokens(wd, hd, f)
                need = heroNeedOf(t)
            }
            // 3) Only if even the compressed hero does not fit, posters
            // shrink (never the reverse).
            if (need > avail()) {
                posterH = hd - navH - rowChrome - need
                limitedBy = PosterLimitedBy.HERO_FLOOR
            }
            posterH = max(posterH, POSTER_MIN_HEIGHT)
            val posterW = posterH * POSTER_ASPECT

            // `merged` in layout.ts is base with the hero tokens
            // replaced by the compressed set; non-shrinks tokens are
            // identical in both, so the final token set is `t`.
            val rowTitleBox = t.rowTitleF.value * 1.25
            val capH = t.capTitleF.value * 1.3 + t.capSubF.value * 1.3 + t.capGap.value
            val rowBlock = t.rowPadTop.value + rowTitleBox + t.rowTitleGap.value +
                posterH + capH + t.rowPadBottom.value
            val heroH = hd - navH - rowBlock
            val heroCol = clamp(HERO_COL_PCT / 100.0 * wd, HERO_COL_MIN, HERO_COL_MAX)
            val span = wd - t.side.value + t.gap.value
            val visibleExact = span / (posterW + t.gap.value)

            return HomeLayout(
                w = w,
                h = h,
                t = t,
                heroCol = heroCol.dp,
                navH = navH.dp,
                heroH = heroH.dp,
                rowBlock = rowBlock.dp,
                heroNeed = need.dp,
                heroFactor = f,
                posterW = posterW.dp,
                posterH = posterH.dp,
                rowTitleBox = rowTitleBox.dp,
                capH = capH.dp,
                visibleFull = floor(visibleExact).toInt(),
                visibleExact = visibleExact,
                posterLimitedBy = limitedBy,
                heroCompressed = f < 0.999
            )
        }
    }
}
