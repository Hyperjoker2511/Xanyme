package com.xanyme.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import coil.Coil
import coil.request.ImageRequest
import coil.request.Precision
import java.util.Collections

/**
 * The adaptive hero veil (bright-art wash fix, post-1.3.0).
 *
 * The owner's 1.3.0 box photo: a bright daytime-sky banner floods
 * the whole Home screen bright blue — nav, hero, everything — and
 * the white title/synopsis thin out against the sky. The 1.2.1
 * scrim caps (left 0.45, bottom 0.25, TopBar 0.35) were tuned and
 * gated on DARK art (the survival gate's fake banner is 150-class,
 * text-zone luma ≈ 107); bright art was never in a gate, so nothing
 * strengthened the scrims when the art itself was bright.
 *
 * The fix measures the art and answers in proportion:
 *
 *  MEASURE — one extra Coil request per hero URL at 48x27 px,
 *  through the SAME image loader as the backdrop's own request,
 *  so it is served from Coil's disk cache (the banner file the
 *  1280x720 request already fetched) with a downscale decode —
 *  a few ms on a background dispatcher, a ~5 KB bitmap, and a
 *  1,296-pixel sample. Results are cached per URL in a 24-entry
 *  in-memory map (the hero's whole working set is the ~12
 *  trending titles plus focused posters), so rotation and focus
 *  revisits cost nothing. Any failure — no bitmap, a non-bitmap
 *  drawable, a loader error — returns null and the veil stays 0:
 *  the fallback is exactly the screen the owner proofed in
 *  1.2.1, never a guessed veil.
 *
 *  ZONE — the sample is the TEXT zone, not the whole frame: the
 *  hero's title/meta/synopsis column (x 5%–67% of the width,
 *  y 15%–51% of the height — the hero band's text block at 16:9,
 *  re-derived in 1.14.0 for the new band geometry: the text
 *  sits bottom-anchored in the hero band, y ≈ 9–51% of screen
 *  height, so the old y 50%–80% zone measured the ROWS region,
 *  where no hero text sits). Luma is the Rec.709-weighted mean
 *  of the sRGB channels — the physical quantity that decides
 *  white-text contrast.
 *
 *  CURVE — [veilFor]: 0 at or below luma 115 (dark art, including
 *  the 150-class gate art at 107, keeps the PROVEN 1.2.1 values
 *  untouched — the veil composes nothing), then linear to the
 *  0.50 cap at luma 185 and flat beyond. A sky-class banner
 *  (luma ≈ 164) lands at ≈ 0.35. The veil is ONE uniform black
 *  layer over the art, under the existing scrims, so every
 *  existing survival multiplies by (1 − veil) and no scrim value
 *  changes. The TopBar's peak follows the same signal
 *  ([topBarPeakFor]) so the nav band keeps its near-black read
 *  on bright art too.
 *
 * Gate arithmetic (dominant channel kept, the 1.2.1 gate's own
 * multiplication, cross-checked against its CI-measured corner
 * survivals of 37%/41%/64% vs this model's 37%/42%/64%):
 *   art        shipped TL/TR/TitleDom   veiled TL/TR/TitleDom
 *   dark 60    22 / 40 / 44             identical (veil 0)
 *   mid 150    55 / 100 / 109           identical (veil 0)
 *   sky 210    78 / 140 / 152           36 / 65 / 99
 *   white 255  94 / 171 / 185           27 / 49 / 92
 * White-title contrast over the veiled sky title zone ≈ 8.2:1,
 * synopsis (0.78 alpha) ≈ 5.8:1 — vs 4.4:1 / 3.3:1 shipped.
 *
 * THE TEXT-COLUMN FLOOR (1.13.3 — DELETED in 1.14.0, spec §3.1;
 * the paragraph below is history, kept so the deletion reads as
 * a decision: the 1.14.0 hero carries the pack's own horizontal
 * veil inside the hero band, so the column floor's job is the
 * pack veil's job now; [columnVeilFor]/[columnFloorLayerFor]
 * are deleted with the layer, the column-floor Box itself
 * lived in HomeScreen.kt's FullBleedBackdrop, deleted there):
 * the owner's 1.13.2 box
 * photo): over the Steel Ball Run banner the meta line and
 * the synopsis still thinned where they crossed a light
 * band, even with the veil answering — the table above is
 * the MEASURED zone's average (y 50%–80% of the banner),
 * but since the fixed stage (1.13.0) the hero text stands
 * at the TOP of the content box, and a band that is bright
 * where the text stands can sit mostly above the measured
 * zone, or average out inside it. The bounded answer: the
 * veil BEHIND THE HERO TEXT COLUMN ONLY runs stronger
 * than the uniform veil — a combined column veil of
 * [columnVeilFor] (a 0.28 floor whenever any veil is
 * called, 1.3x the uniform veil above that, capped at
 * 0.62), delivered by ONE extra layer confined to the
 * column's band (see FullBleedBackdrop), whose alpha is
 * [columnFloorLayerFor] — the layer that brings the
 * column's combined darkening to the column target after
 * the uniform veil has already applied. Everything
 * outside the column keeps the uniform veil exactly;
 * at veil 0 the layer is 0 too, so dark art keeps the
 * proven screen pixel-identical. Over a 210-dominant band
 * the column's survival becomes 210 x (1 − 0.455) x the
 * left scrim's ~0.70 ≈ 80 (was ≈ 91 at the uniform 0.35),
 * and the synopsis' effective contrast rises past 4.5:1.
 */
object BackdropVeil {

    /** At or below this text-zone luma the veil is 0 — the
     *  proven screen. The 150-class gate art measures ≈ 107. */
    const val LUMA_FLOOR = 115f

    /** At or above this luma the veil is at its cap. */
    const val LUMA_FULL = 185f

    /** The strongest veil the curve can lay down. Even a pure
     *  white banner keeps its title zone at ≈ 92 dominant and
     *  the synopsis above 4.5:1 (see the table above). */
    const val VEIL_CAP = 0.50f

    /** The TopBar gradient's shipped peak — unchanged at veil 0. */
    const val TOPBAR_BASE = 0.35f

    /** Extra TopBar peak at full veil, so the nav band's
     *  near-black read strengthens with the same signal. */
    const val TOPBAR_BOOST = 0.30f

    fun veilFor(textZoneLuma: Float): Float {
        val t = ((textZoneLuma - LUMA_FLOOR) / (LUMA_FULL - LUMA_FLOOR))
            .coerceIn(0f, 1f)
        return VEIL_CAP * t
    }

    fun topBarPeakFor(veil: Float): Float =
        TOPBAR_BASE + TOPBAR_BOOST * (veil / VEIL_CAP).coerceIn(0f, 1f)

    private val cache: MutableMap<String, Float> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Float>(24, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Float>?
            ): Boolean = size > 24
        }
    )

    /**
     * The hero art's text-zone luma (0–255), or null when it
     * cannot be measured — the caller treats null as veil 0.
     * Runs one tiny Coil request through the app's own loader;
     * call from a background dispatcher.
     */
    suspend fun measureTextZoneLuma(context: Context, url: String): Float? {
        cache[url]?.let { return it }
        // Sized cache key + EXACT (1.22.13): Coil's key is
        // URL-only and AsyncImage is INEXACT, so this 48x27
        // measurement decode used to be served as the
        // full-screen backdrop itself — a blurry hero.
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(48, 27)
            .precision(Precision.EXACT)
            .memoryCacheKey("$url@48x27")
            // Pixel access below needs a software bitmap; the
            // backdrop's own request is free to stay hardware.
            .allowHardware(false)
            .build()
        val result = try {
            Coil.imageLoader(context).execute(request)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return null
        val luma = textZoneLuma(bitmap) ?: return null
        cache[url] = luma
        return luma
    }

    /** Mean Rec.709 luma over the text zone of [bitmap]. */
    private fun textZoneLuma(bitmap: Bitmap): Float? {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return null
        // 1.14.0 (spec §3.1, B8): the hero text sits in the hero
        // band (y ≈ 9–51% of screen height at 16:9), so the
        // sampled zone is y 15–51% of the banner — the old
        // y 50–80% measured the ROWS region, where no hero
        // text sits in the new layout. x 5–67% unchanged; the
        // 67% edge is authoritative (the column's layout bound
        // is 68.5%, the 1.5% strip immaterial to a mean-luma
        // decision — R2-N5).
        val x0 = (0.05f * w).toInt()
        val x1 = (0.67f * w).toInt().coerceAtLeast(x0 + 1)
        val y0 = (0.15f * h).toInt()
        val y1 = (0.51f * h).toInt().coerceAtLeast(y0 + 1)
        val zw = x1 - x0
        val zh = y1 - y0
        val pixels = IntArray(zw * zh)
        bitmap.getPixels(pixels, 0, zw, x0, y0, zw, zh)
        var sum = 0.0
        for (p in pixels) {
            sum += 0.2126 * AndroidColor.red(p) +
                0.7152 * AndroidColor.green(p) +
                0.0722 * AndroidColor.blue(p)
        }
        return (sum / pixels.size).toFloat()
    }
}
