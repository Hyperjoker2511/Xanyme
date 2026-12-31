package com.xanyme.app

import com.xanyme.app.ui.screens.PLAYER_DOUBLE_TAP_WINDOW_MS
import com.xanyme.app.ui.screens.PLAYER_SEEK_SWIPE_FULL_WIDTH_MS
import com.xanyme.app.ui.screens.PLAYER_SWIPE_THRESHOLD_DP
import com.xanyme.app.ui.screens.PlayerPrefs
import com.xanyme.app.ui.screens.PlayerTapZone
import com.xanyme.app.ui.screens.nextAccumulatedSeekSec
import com.xanyme.app.ui.screens.playerTapZone
import com.xanyme.app.ui.screens.playerTimeLabel
import com.xanyme.app.ui.screens.seekSwipeTargetMs
import com.xanyme.app.ui.screens.swipeBrightnessPercent
import com.xanyme.app.ui.screens.swipeLevelFraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Patch C (final-week proof) mobile player tap +
 * gestures: 48dp hit doors/back/text with small
 * ripple and unchanged visuals, 48dp seek strip with
 * 14->20dp scrub thumb + time bubble + commit on
 * release + no auto-hide mid-scrub, 60x56 centre
 * skip, immediate single tap, double-tap thirds
 * (centre play/pause) accumulating with ripple and no
 * chrome flash, hold-2x, swipe brightness/volume on
 * by default past 24dp with HUD + phone-only player
 * settings toggles, seek-swipe off by default.
 * Pure policy driven directly; Compose wiring is
 * source-traced. TV D-pad paths must be untouched.
 * Device proof still owed — nothing here claims
 * phone behaviour.
 */
class PatchCPlayerTapGesturesTest {

    private fun mainRoot(): File {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        return roots.firstOrNull { it.exists() } ?: roots[0]
    }

    private fun src(path: String): String =
        File(mainRoot(), path).readText()

    private fun player(): String =
        src("ui/screens/PlayerScreen.kt")

    private fun panels(): String =
        src("ui/screens/PlayerPanels.kt")

    // Double-tap thirds: left 35 / centre 30 / right 35.
    @Test
    fun doubleTapThirds() {
        assertEquals(PlayerTapZone.LEFT, playerTapZone(0f))
        assertEquals(PlayerTapZone.LEFT, playerTapZone(0.34f))
        assertEquals(PlayerTapZone.CENTRE, playerTapZone(0.35f))
        assertEquals(PlayerTapZone.CENTRE, playerTapZone(0.5f))
        assertEquals(PlayerTapZone.CENTRE, playerTapZone(0.65f))
        assertEquals(PlayerTapZone.RIGHT, playerTapZone(0.66f))
        assertEquals(PlayerTapZone.RIGHT, playerTapZone(1f))
        assertEquals(350L, PLAYER_DOUBLE_TAP_WINDOW_MS)
    }

    // Repeated double-taps accumulate; direction change
    // restarts from one skip amount.
    @Test
    fun doubleTapSeekAccumulates() {
        assertEquals(
            10, nextAccumulatedSeekSec(0, null, true, 10)
        )
        assertEquals(
            20, nextAccumulatedSeekSec(10, true, true, 10)
        )
        assertEquals(
            30, nextAccumulatedSeekSec(20, true, true, 10)
        )
        assertEquals(
            10, nextAccumulatedSeekSec(30, true, false, 10)
        )
        assertEquals(
            15, nextAccumulatedSeekSec(0, null, false, 15)
        )
    }

    // Swipe defaults (owner locked) + threshold.
    @Test
    fun swipeDefaultsAndThreshold() {
        assertTrue(PlayerPrefs.SWIPE_BRIGHTNESS_DEFAULT)
        assertTrue(PlayerPrefs.SWIPE_VOLUME_DEFAULT)
        assertFalse(PlayerPrefs.SEEK_SWIPE_DEFAULT)
        assertEquals(24f, PLAYER_SWIPE_THRESHOLD_DP, 0.001f)
        // Player reads the keys with those defaults.
        val text = player()
        assertTrue(text.contains("KEY_SWIPE_BRIGHTNESS"))
        assertTrue(text.contains("SWIPE_BRIGHTNESS_DEFAULT"))
        assertTrue(text.contains("KEY_SWIPE_VOLUME"))
        assertTrue(text.contains("SWIPE_VOLUME_DEFAULT"))
        assertTrue(text.contains("KEY_SEEK_SWIPE"))
        assertTrue(text.contains("SEEK_SWIPE_DEFAULT"))
    }

    // Vertical swipe mapping: up raises, down lowers,
    // clamped; brightness never reaches black 0.
    @Test
    fun swipeLevelMapping() {
        // Half of the 70%-height range up: +0.5.
        assertEquals(
            1f, swipeLevelFraction(0.5f, -350f, 1000f), 0.001f
        )
        assertEquals(
            0.5f, swipeLevelFraction(0.5f, 0f, 1000f), 0.001f
        )
        assertEquals(
            0f, swipeLevelFraction(0.5f, 700f, 1000f), 0.001f
        )
        assertEquals(
            0.5f, swipeLevelFraction(0.5f, -100f, 0f), 0.001f
        )
        assertEquals(
            100, swipeBrightnessPercent(50, -700f, 1000f)
        )
        assertEquals(
            1, swipeBrightnessPercent(50, 700f, 1000f)
        )
        assertEquals(
            50, swipeBrightnessPercent(50, 0f, 1000f)
        )
        // Volume swipe ceiling is 2f (one 0-200%
        // volume): past 100% into boost, clamped
        // at 200%, brightness default stays 1f.
        assertEquals(
            1.5f,
            swipeLevelFraction(
                1f, -350f, 1000f, maxFraction = 2f
            ),
            0.001f
        )
        assertEquals(
            2f,
            swipeLevelFraction(
                1.5f, -700f, 1000f, maxFraction = 2f
            ),
            0.001f
        )
        assertEquals(
            1f, swipeLevelFraction(1.5f, 0f, 1000f),
            0.001f
        )
        val panelsText = panels()
        assertTrue(
            panelsText.contains("maxFraction = 2f")
        )
        assertTrue(
            panelsText.contains("lastVol / 2f")
        )
    }

    // Seek-swipe: full width = the named span, clamped,
    // unknown duration never seeks.
    @Test
    fun seekSwipeMapping() {
        assertEquals(120_000L, PLAYER_SEEK_SWIPE_FULL_WIDTH_MS)
        assertEquals(
            60_000L,
            seekSwipeTargetMs(0L, 500f, 1000f, 3_600_000L)
        )
        assertEquals(
            0L,
            seekSwipeTargetMs(10_000L, -500f, 1000f, 3_600_000L)
        )
        assertEquals(
            90_000L,
            seekSwipeTargetMs(80_000L, 500f, 1000f, 90_000L)
        )
        assertEquals(
            10_000L, seekSwipeTargetMs(10_000L, 500f, 1000f, 0L)
        )
        assertEquals("0:00", playerTimeLabel(0))
        assertEquals("1:23", playerTimeLabel(83_000))
        assertEquals("24:00", playerTimeLabel(1_440_000))
    }

    // Doors/back/text: 48dp hit, old icon sizes, small
    // ripple; centre skip 60x56; play circle unchanged.
    @Test
    fun doorHitAreasVisualUnchanged() {
        val text = player()
        // iconDoor + Back are 48x48 boxes, icons 23/24.
        assertTrue(
            text.split(".size(48.dp)").size - 1 >= 2
        )
        assertTrue(text.contains("Modifier.size(23.dp)"))
        assertTrue(text.contains("Modifier.size(24.dp)"))
        // Text doors: 48 tall, at least 48 wide.
        assertTrue(text.contains(".height(48.dp)"))
        assertTrue(text.contains(".widthIn(min = 48.dp)"))
        // Small ripple everywhere on the phone chrome.
        assertTrue(
            text.split("radius = 20.dp").size - 1 >= 3
        )
        assertTrue(text.contains("bounded = false"))
        // No old 40dp door / 28dp seek / 12dp thumb.
        assertFalse(text.contains("doorModifier.size(40.dp)"))
        assertFalse(text.contains(".height(28.dp)"))
        assertFalse(text.contains(".size(12.dp)"))
        // Centre skip hit area, play visual unchanged.
        assertEquals(
            2,
            text.split(
                ".size(width = 60.dp, height = 56.dp)"
            ).size - 1
        )
        assertTrue(text.contains(".size(64.dp)"))
        assertTrue(text.contains("Modifier.size(40.dp)"))
        // Loading Back/Source door: 48 hit, 44 pill.
        assertTrue(text.contains(".height(44.dp)"))
    }

    // Seek (1.23.22 custom strip, no M3 Slider):
    // 60dp hit area centred on the track (floored
    // 56dp), 5dp track, 19dp thumb / 24dp pressed,
    // tap seeks on finger down, drag previews with
    // the time bubble and seeks on release, the
    // strip consumes the down so a miss never falls
    // through to double-tap seek, no auto-hide
    // mid-scrub.
    @Test
    fun seekStripScrubCommitOnRelease() {
        val text = player()
        val strip = text
            .substringAfter("Custom seek strip (1.23.22")
            .substringBefore("Scrub time bubble")
        assertTrue(strip.contains("seekHitDp"))
        assertTrue(
            strip.contains(".coerceIn(56f, 64f).dp")
        )
        assertTrue(strip.contains(".height(seekHitDp)"))
        assertTrue(strip.contains(".height(5.dp)"))
        assertTrue(
            strip.contains(".coerceIn(18f, 22f).dp")
        )
        assertTrue(strip.contains("24.dp"))
        // No Slider road left in the strip.
        assertFalse(strip.contains("onValueChange"))
        assertFalse(
            text.contains("PressInteraction.Cancel")
        )
        // Down is consumed, scrubbing (auto-hide
        // pause) starts, tap seeks at once.
        assertTrue(strip.contains("down.consume()"))
        assertTrue(strip.contains("seekScrubbing = true"))
        assertTrue(strip.contains("seekFractionForX("))
        assertTrue(strip.contains("seekToFraction(frac)"))
        // Drag previews; release seeks the preview.
        assertTrue(strip.contains("seekScrubFraction"))
        assertTrue(strip.contains("if (moved)"))
        // Bubble shows the scrub target time.
        assertTrue(text.contains("Scrub time bubble"))
        // Auto-hide gated on not scrubbing; release
        // drops the preview.
        assertTrue(text.contains("!seekScrubbing"))
        assertTrue(strip.contains("seekScrubbing = false"))
        assertTrue(
            strip.contains("seekScrubFraction = null")
        )
        // Bottom band owns fall-through touches.
        assertTrue(
            text.contains("Bottom band owns its touches")
        )
    }

    // Gestures: immediate single tap, double-tap
    // restore + thirds + ripple, hold-2x kept, swipe
    // HUD, seek-swipe commit on release.
    @Test
    fun gestureOverlayContract() {
        val text = panels()
        val overlay = text
            .substringAfter("fun PlayerGestureOverlay(")
        // No detectTapGestures delay in the overlay.
        assertFalse(overlay.contains("detectTapGestures("))
        assertTrue(overlay.contains("playerTapZone("))
        assertTrue(
            overlay.contains("PLAYER_DOUBLE_TAP_WINDOW_MS")
        )
        assertTrue(
            overlay.contains("PLAYER_SWIPE_THRESHOLD_DP")
        )
        // First tap toggles at once; double restores.
        assertTrue(overlay.contains("setControlsNow(\n                                            !controlsNow"))
        assertTrue(overlay.contains("preFirstTapVisible"))
        assertTrue(overlay.contains("PlayerTapZone.CENTRE"))
        assertTrue(overlay.contains("centreNow()"))
        assertTrue(overlay.contains("nextAccumulatedSeekSec("))
        assertTrue(overlay.contains("rippleLabel"))
        // Hold-2x + restore on release/cancel.
        assertTrue(overlay.contains("boostNow(true)"))
        assertTrue(overlay.contains("boostNow(false)"))
        // Swipe HUD + commit flags.
        assertTrue(overlay.contains("\"Brightness \""))
        assertTrue(overlay.contains("\"Volume \""))
        assertTrue(overlay.contains("onBrightNow(lastBright, true)"))
        assertTrue(overlay.contains("onVolNow(lastVol, true)"))
        assertTrue(overlay.contains("onSeekCommitNow("))
        // A consumed down (door/slider above) is never
        // read as a picture tap.
        assertTrue(overlay.contains("down.isConsumed"))
        // Wiring: double-tap seek never forces chrome up.
        val wiring = player()
            .substringAfter("onDoubleTapSeek = { forward ->")
            .substringBefore("onDoubleTapCentre")
        assertFalse(wiring.contains("controlsVisible = true"))
        assertTrue(
            player().contains("doubleTapEnabled = !loading")
        )
        // A double-tap landing on the just-shown centre
        // play/skip doors restores the hidden chrome.
        assertTrue(
            player().split("consumeDoubleTapChromeRestore()")
                .size - 1 >= 3
        )
    }

    // Toggles live in player settings, phone only.
    @Test
    fun gestureTogglesPhoneOnlyInPlayerSettings() {
        val text = panels()
        assertTrue(text.contains("\"Swipe left for brightness\""))
        assertTrue(text.contains("\"Swipe right for volume\""))
        assertTrue(text.contains("\"Swipe sideways to seek\""))
        val touchBlock = text
            .substringAfter("Patch C: touch gesture toggles")
            .substringBefore("SKIP & NEXT")
        assertTrue(touchBlock.contains("if (!isTv)"))
        // Core persists each toggle.
        val core = player()
        assertTrue(core.contains("onSwipeBrightness = {"))
        assertTrue(core.contains("onSwipeVolume = {"))
        assertTrue(core.contains("onSeekSwipe = {"))
    }

    // TV untouched: gesture layer phone-gated and
    // loading-excluded (the loading layer's pending-
    // server buttons own the touch; a full-screen
    // gesture layer ate their taps), TV chrome and
    // D-pad seek paths still present as before.
    @Test
    fun tvPathsUntouched() {
        val text = player()
        assertTrue(
            text.contains(
                "if (!isTv && !loading && " +
                    "streamError == null &&\n" +
                    "            !screenLocked &&"
            )
        )
        assertTrue(text.contains("TvChromeTopBar("))
        assertTrue(text.contains("TvChromeBottomBar("))
        assertTrue(text.contains("Key.DirectionLeft"))
        // No gesture pref is read on the TV face: the
        // overlay and the toggle rows are the only
        // consumers and both are phone-gated above.
        assertFalse(panels().contains("KEY_SWIPE_BRIGHTNESS"))
        assertFalse(panels().contains("KEY_SEEK_SWIPE"))
    }
}
