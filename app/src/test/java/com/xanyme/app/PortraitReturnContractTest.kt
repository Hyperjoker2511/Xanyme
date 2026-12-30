package com.xanyme.app

import android.content.pm.ActivityInfo
import com.xanyme.app.ui.screens.playerOrientation
import com.xanyme.app.ui.screens.shouldHidePlayerSystemBars
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Portrait return: after the landscape player (or an
 *  external player) the phone app comes back PORTRAIT.
 *  The old restore was SCREEN_ORIENTATION_UNSPECIFIED,
 *  which with auto-rotate off / no sensor event left the
 *  whole app stranded landscape. Pure seams only; the
 *  actual rotation on the owner's phone (auto-rotate off,
 *  held sideways, VLC return, then Back to Details/Home)
 *  is device proof. TV must never be touched. */
class PortraitReturnContractTest {

    @Test fun phoneFullscreenIsSensorLandscape() {
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            playerOrientation(isTv = false, fullScreen = true)
        )
    }

    @Test fun phoneExitFullscreenIsNaturalPortrait() {
        // Exit-fullscreen, leaving the player (dispose) and
        // a non-fullscreen external return all ride this.
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            playerOrientation(isTv = false, fullScreen = false)
        )
    }

    @Test fun phoneReturnIsNeverUnspecified() {
        // The regression itself: unspecified is not a
        // return — rotation lock / a still grip vetoes it.
        assertNotEquals(
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            playerOrientation(isTv = false, fullScreen = false)
        )
        assertNotEquals(
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            phoneReturnOrientation(
                isTv = false, playerOwnsOrientation = false
            )
        )
        // Nor sensor/user portrait: no upside-down return,
        // no locked user-rotation veto.
        assertNotEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            playerOrientation(isTv = false, fullScreen = false)
        )
        assertNotEquals(
            ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT,
            playerOrientation(isTv = false, fullScreen = false)
        )
    }

    @Test fun tvOrientationIsNeverTouched() {
        assertNull(playerOrientation(isTv = true, fullScreen = true))
        assertNull(playerOrientation(isTv = true, fullScreen = false))
        assertNull(
            phoneReturnOrientation(
                isTv = true, playerOwnsOrientation = false
            )
        )
        assertNull(
            phoneReturnOrientation(
                isTv = true, playerOwnsOrientation = true
            )
        )
    }

    @Test fun appReturnOutsidePlayerIsPortrait() {
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            phoneReturnOrientation(
                isTv = false, playerOwnsOrientation = false
            )
        )
    }

    @Test fun appReturnNeverFightsThePlayer() {
        // Fullscreen / PiP / external handoff still out:
        // MainActivity.onResume touches nothing.
        assertNull(
            phoneReturnOrientation(
                isTv = false, playerOwnsOrientation = true
            )
        )
    }

    // Immersive return (owner photo): after another app /
    // the background, the status bar stayed over the
    // fullscreen phone player with no way to rid it —
    // bars were hidden only when fullScreen changed or an
    // external player returned. The gate every re-apply
    // road asks: fullscreen phone outside PiP hides; TV,
    // PiP and non-fullscreen never do (no trapping the
    // viewer without bars).
    @Test fun immersiveGateIsFullscreenPhoneOnly() {
        assertTrue(
            shouldHidePlayerSystemBars(
                isTv = false, fullScreen = true, inPip = false
            )
        )
        assertFalse(
            shouldHidePlayerSystemBars(
                isTv = false, fullScreen = false, inPip = false
            )
        )
        assertFalse(
            shouldHidePlayerSystemBars(
                isTv = false, fullScreen = true, inPip = true
            )
        )
        assertFalse(
            shouldHidePlayerSystemBars(
                isTv = true, fullScreen = true, inPip = false
            )
        )
        assertFalse(
            shouldHidePlayerSystemBars(
                isTv = true, fullScreen = false, inPip = false
            )
        )
    }

    @Test fun immersiveReappliesOnReturnAndAutoHide() {
        // Source pin: the wiring itself (resume, window
        // focus, controls auto-hide) is device proof; this
        // keeps the roads from silently disappearing.
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        val player = File(
            root, "ui/screens/PlayerScreen.kt"
        ).readText()
        // One apply road, transient-by-swipe immersive.
        assertTrue(
            player.contains(
                "BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE"
            )
        )
        // Both return signals re-apply it.
        assertTrue(
            player.contains(
                "androidx.lifecycle.Lifecycle.Event.ON_RESUME"
            )
        )
        assertTrue(
            player.contains("OnWindowFocusChangeListener")
        )
        // Definition + fullscreen toggle + resume + focus
        // + controls auto-hide + external return.
        assertTrue(
            player.split("applyPlayerSystemBars(").size - 1 >= 6
        )
        // Every road asks the one gate (definition lives
        // in PlayerLogic.kt with the pure seams; the four
        // call roads stay here).
        assertTrue(
            player.split("shouldHidePlayerSystemBars(")
                .size - 1 >= 4
        )
    }
}
