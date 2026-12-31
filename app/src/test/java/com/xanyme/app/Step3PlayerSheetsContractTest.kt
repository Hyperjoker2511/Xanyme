package com.xanyme.app

import com.xanyme.app.ui.screens.PLAYER_SHEET_TABS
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
 * Step 3 split player sheets guards, updated for
 * the 1.23.22 merged sheet: five tabs (Audio /
 * Subs / Server / Speed / Player), no Quality tab
 * — the old Quality door lands on Server, where
 * qualities live inside each server.
 */
class Step3PlayerSheetsContractTest {

    @Test
    fun fiveTabsEachOwnSheet() {
        assertEquals(
            listOf(
                "audio" to "Audio", "subs" to "Subs",
                "server" to "Server", "speed" to "Speed",
                "player" to "Player"
            ),
            PLAYER_SHEET_TABS
        )
        assertFalse(
            PLAYER_SHEET_TABS.any { it.second == "Quality" }
        )
        assertEquals(
            listOf("speed"),
            playerSheetSectionsForDoor("speed")
        )
        assertEquals(
            listOf("server"),
            playerSheetSectionsForDoor("server")
        )
        // Old Quality doors keep working: Server tab.
        assertEquals(
            "server", normalizePlayerSheetDoor("quality")
        )
        assertEquals(
            listOf("server"),
            playerSheetSectionsForDoor("quality")
        )
        for (door in listOf("audio", "subs", "server", "speed")) {
            assertFalse(
                "episode" in playerSheetSectionsForDoor(door)
            )
            assertFalse(
                "more" in playerSheetSectionsForDoor(door)
            )
            assertFalse(
                "playback" in playerSheetSectionsForDoor(door)
            )
        }
        // Gear lands on the Player tab, same sections.
        assertEquals(
            "player", normalizePlayerSheetDoor(null)
        )
        assertEquals(
            playerSheetSectionsForDoor("player"),
            playerSheetSectionsForDoor(null)
        )
        assertEquals(
            listOf(
                "playback", "skipnext", "episode",
                "more", "audiolook"
            ),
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
    fun tabLabelsAndSpeedChoices() {
        // Tab labels are the five merged tabs; there
        // is no Quality title to pin any more.
        assertEquals(
            listOf("Audio", "Subs", "Server", "Speed", "Player"),
            PLAYER_SHEET_TABS.map { it.second }
        )
        assertTrue(1f in PLAYER_SPEED_CHOICES)
        assertEquals(7, PLAYER_SPEED_CHOICES.size)
        assertEquals(
            PLAYER_SPEED_CHOICES.sorted(), PLAYER_SPEED_CHOICES
        )
    }
}
