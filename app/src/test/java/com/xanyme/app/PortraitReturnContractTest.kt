package com.xanyme.app

import android.content.pm.ActivityInfo
import com.xanyme.app.ui.screens.playerOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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
}
