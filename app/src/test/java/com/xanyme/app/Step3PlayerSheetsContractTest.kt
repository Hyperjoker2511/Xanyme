package com.xanyme.app

import com.xanyme.app.ui.screens.PLAYER_SHEET_DOORS
import com.xanyme.app.ui.screens.PLAYER_SPEED_CHOICES
import com.xanyme.app.ui.screens.PlayerSheetLayout
import com.xanyme.app.ui.screens.playerPanelSections
import com.xanyme.app.ui.screens.playerSheetLayout
import com.xanyme.app.ui.screens.playerSheetTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Step 3 split player sheets guards. */
class Step3PlayerSheetsContractTest {

    @Test
    fun fiveDoorsEachOwnSheet() {
        assertEquals(
            listOf("audio", "subs", "quality", "speed", "server"),
            PLAYER_SHEET_DOORS
        )
        assertEquals(listOf("speed"), playerPanelSections("speed"))
        assertEquals(listOf("server"), playerPanelSections("server"))
        for (door in PLAYER_SHEET_DOORS) {
            assertFalse("episode" in playerPanelSections(door))
            assertFalse("more" in playerPanelSections(door))
            assertFalse("playback" in playerPanelSections(door))
        }
        // Gear full list unchanged (previous behaviour).
        assertEquals(
            listOf(
                "episode", "sublook", "audiolook",
                "playback", "skipnext", "more"
            ),
            playerPanelSections(null)
        )
    }

    @Test
    fun layoutBottomSheetOnlyPhonePortrait() {
        assertEquals(
            PlayerSheetLayout.BOTTOM_SHEET,
            playerSheetLayout(false, 393, 851)
        )
        assertEquals(
            PlayerSheetLayout.RIGHT_DRAWER,
            playerSheetLayout(false, 851, 393)
        )
        assertEquals(
            PlayerSheetLayout.RIGHT_DRAWER,
            playerSheetLayout(true, 960, 540)
        )
        // TV portrait-shaped report still drawer.
        assertEquals(
            PlayerSheetLayout.RIGHT_DRAWER,
            playerSheetLayout(true, 540, 960)
        )
    }

    @Test
    fun titlesAndSpeedChoices() {
        assertEquals("Audio", playerSheetTitle("audio"))
        assertEquals("Subtitles", playerSheetTitle("subs"))
        assertEquals("Quality", playerSheetTitle("quality"))
        assertEquals("Speed", playerSheetTitle("speed"))
        assertEquals("Server", playerSheetTitle("server"))
        assertEquals(
            "Player settings", playerSheetTitle(null)
        )
        assertTrue(1f in PLAYER_SPEED_CHOICES)
        assertEquals(7, PLAYER_SPEED_CHOICES.size)
        assertEquals(
            PLAYER_SPEED_CHOICES.sorted(), PLAYER_SPEED_CHOICES
        )
    }
}
