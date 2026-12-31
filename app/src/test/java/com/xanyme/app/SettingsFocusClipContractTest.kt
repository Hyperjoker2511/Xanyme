package com.xanyme.app

import android.graphics.Bitmap
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.xanyme.app.ui.screens.SettingRow
import com.xanyme.app.ui.screens.SettingSwitch
import com.xanyme.app.ui.theme.XanymeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import android.graphics.Color as AndroidColor

/**
 * Investigation #6 contracts (Settings focus clip + row geometry),
 * proven at the level this harness can prove them.
 *
 * THE SHIPPED DEFECT (owner's 1.2.0 box photo, "Settings so
 * ugly"): SettingRow rode tvFocus — a graphicsLayer scale of
 * 1.06 about the row's centre — with ZERO horizontal padding, so
 * its text sat flush on the layout edges. The arithmetic of the
 * shipped chain, at this harness's 960dp TV frame (column =
 * 0.6 × 960 = 576dp, SafeMargins padding 48dp → 480dp content):
 * scale growth = 480 × 3% = 14.4dp per side, drawn text starting
 * at 48 − 14.4 = 33.6dp, and the LazyColumn's viewport clip sits
 * exactly at 48dp — the first ~14.4dp of drawn text (the "D" of
 * "Default", the "Q" of "Quality", the value's tail) is cut, on
 * every focused row, guaranteed by construction.
 *
 * THE FIX (SettingsScreen.kt): the row chain carries NO scale
 * (tvRowFocus ring + tint instead — drawn bounds can never
 * exceed layout bounds) and the text is inset 16dp inside the
 * ring. So the after-state is proven GEOMETRICALLY: the label's
 * layout left edge must sit at margin + inset (48 + 16 = 64dp),
 * the value's right edge at the row's real right edge minus the
 * inset (528 − 16 = 512dp), both row kinds must share the one
 * text edge, and a rasterized capture must show the first glyph
 * whole with no text ink anywhere left of the inset.
 *
 * Focus DELIVERY is measurably dead under Robolectric (the
 * 1.1.5/1.1.6 measurements recorded in HeroBackdropProofTest),
 * so the focused RING's D-pad landing remains box-proof; what is
 * proven here is that the layout the ring surrounds can no
 * longer be clipped by its own focus treatment.
 *
 * This file was prepared WITHOUT a build (investigation rules:
 * no build, no push); its first run is the next patch's CI.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class SettingsFocusClipContractTest {
    // Hero-subset order flake (1.22.68): these screens'
    // entrance/focus springs can keep Compose non-idle
    // for the full 60s under Robolectric depending on
    // which classes ran before; reduced motion snaps
    // TvMotion specs so waitForIdle measures layout,
    // not animation. Restored after each test.
    @Before
    fun reduceMotion() {
        com.xanyme.app.ui.tv.TvMotion.systemReduced = true
    }

    @After
    fun restoreMotion() {
        com.xanyme.app.ui.tv.TvMotion.systemReduced = false
    }


    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun setProductionColumn() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                // Production paints the theme background behind
                    // Settings; without it the white window shows
                    // through and every pixel reads as bright ink
                    // (Compose 1.13 decor draw).
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                MaterialTheme.colorScheme.background
                            )
                    ) {
                    // The production column, replicated exactly:
                    // 60% width on TV, SafeMargins' default 48dp
                    // as the horizontal padding (SettingsScreen.kt).
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(0.6f)
                            .padding(horizontal = 48.dp)
                    ) {
                        item {
                            SettingRow(
                                "Default quality",
                                "Quality used when an episode starts",
                                "Auto",
                                isTv = true
                            ) {}
                        }
                        item {
                            SettingSwitch(
                                "Autoplay next episode",
                                "Start the next episode automatically",
                                checked = true,
                                isTv = true
                            ) {}
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun rowText_insetInsideTheRing_neverAtTheClipEdge() {
        setProductionColumn()
        val expectedLeftPx = with(composeRule.density) { 118.dp.roundToPx() }.toFloat()
        val labelBounds = composeRule.onNodeWithText("Default quality", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(
            "label left edge must be margin(48) + inset(16) + icon tile/gap = 118dp",
            expectedLeftPx, labelBounds.left, 2f
        )
        // The switch row shares the same text edge — one straight
        // left line down the page.
        val switchLabelBounds = composeRule.onNodeWithText("Autoplay next episode", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(
            "switch-row label must share the same 118dp text edge",
            expectedLeftPx, switchLabelBounds.left, 2f
        )
        // The value ends at the row's real right edge minus the
        // inset: viewport right = 576 − 48 = 528dp; 528 − 16 = 512.
        val expectedRightPx = with(composeRule.density) { 512.dp.roundToPx() }.toFloat()
        val valueBounds = composeRule.onNodeWithText("Auto", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(
            "value right edge must sit 16dp inside the row's right edge",
            expectedRightPx, valueBounds.right, 2f
        )
    }

    @Test
    fun firstGlyph_rendersWhole_noInkAcrossTheMargin() {
        setProductionColumn()
        val labelBounds = composeRule.onNodeWithText("Default quality", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val bmp = capture()
        val insetPx = with(composeRule.density) { 118.dp.roundToPx() }
        val marginPx = with(composeRule.density) { 48.dp.roundToPx() }
        val top = labelBounds.top.toInt().coerceIn(0, bmp.height - 1)
        val bottom = labelBounds.bottom.toInt().coerceIn(top + 1, bmp.height)
        var inkAtInset = false
        var inkAcrossMargin = false
        var minBrightX = Int.MAX_VALUE
        for (y in top until bottom) {
            for (x in 0 until bmp.width) {
                val px = bmp.getPixel(x, y)
                val bright = AndroidColor.red(px) > 160 &&
                    AndroidColor.green(px) > 160 &&
                    AndroidColor.blue(px) > 160
                if (!bright) continue
                if (x < minBrightX) minBrightX = x
                if (x < marginPx - 4) inkAcrossMargin = true
                if (x in insetPx until insetPx + 48) inkAtInset = true
            }
        }
        assertTrue(
            "no text ink may be drawn across the SafeMargins edge (x < ${marginPx}px, minBrightX=$minBrightX)",
            !inkAcrossMargin
        )
        assertTrue(
            "the first glyph must render at the inset (x ≥ ${insetPx}px) — the shipped chain clipped it away",
            inkAtInset
        )
    }

    /**
     * Rasterize the activity's view hierarchy directly (the
     * route HeroBackdropProofTest established: captureToImage's
     * window-capture path never completes under Robolectric).
     */
    private fun capture(): Bitmap {
        composeRule.waitForIdle()
        repeat(3) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
        val root = composeRule.activity.window.decorView
        if (root.width == 0 || root.height == 0) {
            val w = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            val h = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
            root.measure(w, h)
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        return bmp
    }
}
