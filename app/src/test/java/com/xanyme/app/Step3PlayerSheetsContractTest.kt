package com.xanyme.app

import com.xanyme.app.ui.screens.PLAYER_SETTINGS_GROUPS
import com.xanyme.app.ui.screens.PLAYER_SPEED_CHOICES
import com.xanyme.app.ui.screens.PlayerSheetLayout
import com.xanyme.app.ui.screens.normalizePlayerSheetDoor
import com.xanyme.app.ui.screens.playerSheetLayout
import com.xanyme.app.ui.screens.playerSheetSectionsForDoor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Player sheet guards: list-first eight groups
 * (Playback / Quality / Audio / Subtitles /
 * Gestures & seek / Player layout / Speed /
 * Advanced), no Server tab — servers and their
 * qualities live inside Quality, and the old
 * door strings still work.
 */
class Step3PlayerSheetsContractTest {

    @Test
    fun eightGroupsEachOwnSheet() {
        assertEquals(
            listOf(
                "playback" to "Playback",
                "quality" to "Quality",
                "audio" to "Audio",
                "subtitles" to "Subtitles",
                "gestures" to "Gestures & seek",
                "layout" to "Player layout",
                "speed" to "Speed",
                "advanced" to "Advanced"
            ),
            PLAYER_SETTINGS_GROUPS
        )
        assertFalse(
            PLAYER_SETTINGS_GROUPS.any {
                it.second == "Server"
            }
        )
        assertEquals(
            listOf("speed"),
            playerSheetSectionsForDoor("speed")
        )
        assertEquals(
            listOf("quality"),
            playerSheetSectionsForDoor("server")
        )
        // Old Quality doors keep working: Quality
        // group, "server" door string preserved.
        assertEquals(
            "server", normalizePlayerSheetDoor("quality")
        )
        assertEquals(
            listOf("quality"),
            playerSheetSectionsForDoor("quality")
        )
        for (door in listOf("audio", "subs", "server", "speed")) {
            assertFalse(
                "episode" in playerSheetSectionsForDoor(door)
            )
            assertFalse(
                "more" in playerSheetSectionsForDoor(door)
            )
        }
        // Gear opens the group list: no sections.
        assertEquals(
            "player", normalizePlayerSheetDoor(null)
        )
        assertEquals(
            playerSheetSectionsForDoor("player"),
            playerSheetSectionsForDoor(null)
        )
        assertEquals(
            emptyList<String>(),
            playerSheetSectionsForDoor(null)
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
    fun groupLabelsAndSpeedChoices() {
        assertEquals(
            listOf(
                "Playback", "Quality", "Audio",
                "Subtitles", "Gestures & seek",
                "Player layout", "Speed", "Advanced"
            ),
            PLAYER_SETTINGS_GROUPS.map { it.second }
        )
        assertTrue(1f in PLAYER_SPEED_CHOICES)
        assertEquals(7, PLAYER_SPEED_CHOICES.size)
        assertEquals(
            PLAYER_SPEED_CHOICES.sorted(), PLAYER_SPEED_CHOICES
        )
    }
}
