package com.xanyme.app

import com.xanyme.app.ui.screens.normalizePlayerSheetDoor
import com.xanyme.app.ui.screens.plainServerFailureReason
import com.xanyme.app.ui.screens.playerSheetSectionsForDoor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * One player-settings sheet every door (gear + TV
 * included), grouped cards, collapsed failed/pending
 * servers with plain retry, unconditional audio /
 * subtitle choices, main Settings grouped cards +
 * search/place, source header avatar + status chip.
 * Behaviour ideas only from reference apps; own code.
 */
class SettingsSheetUiContractTest {

    private fun src(name: String): String {
        val roots = listOf(
            File("app/src/main/java"),
            File("src/main/java")
        )
        val root = roots.firstOrNull { it.exists() }
            ?: roots[0]
        return File(
            root,
            "com/xanyme/app/ui/screens/$name"
        ).readText()
    }

    @Test
    fun gearAndUnknownLandOnPlayerTab() {
        assertEquals("player", normalizePlayerSheetDoor(null))
        assertEquals("player", normalizePlayerSheetDoor(""))
        assertEquals("player", normalizePlayerSheetDoor("gear"))
        for (door in listOf(
            "audio", "subs", "quality", "speed", "server", "player"
        )) {
            assertEquals(door, normalizePlayerSheetDoor(door))
        }
    }

    @Test
    fun everyOldSectionLivesInExactlyOneTab() {
        val all = listOf(
            "audio", "subs", "quality", "speed", "server", "player"
        ).flatMap { playerSheetSectionsForDoor(it) }
        assertEquals(
            listOf(
                "audio", "audiolook", "episode", "more",
                "playback", "quality", "server",
                "skipnext", "speed", "sublook", "subs"
            ),
            all.sorted()
        )
        assertEquals(all.size, all.distinct().size)
        // Gear = Player tab sections, never the old list.
        assertEquals(
            playerSheetSectionsForDoor("player"),
            playerSheetSectionsForDoor(null)
        )
    }

    @Test
    fun failureReasonsArePlainNeverLinkShapeDeadEnds() {
        assertEquals(
            "Didn't answer",
            plainServerFailureReason(null)
        )
        assertEquals(
            "Didn't answer this time",
            plainServerFailureReason(
                "Link format not recognised"
            )
        )
        assertEquals(
            "Didn't answer this time",
            plainServerFailureReason(
                "Link the player can't use"
            )
        )
        assertEquals(
            "This server took too long to answer",
            plainServerFailureReason("Timed out")
        )
        assertEquals(
            "This server blocked the request",
            plainServerFailureReason("HTTP 403")
        )
        assertEquals(
            "No stream",
            plainServerFailureReason("No stream.")
        )
    }

    @Test
    fun sheetTabsBothFacesAndCollapsedRetry() {
        val panels = src("PlayerPanels.kt")
        // Tabs are not phone-only and not quick-door-only.
        assertFalse(panels.contains("quick && !isTv"))
        assertTrue(panels.contains("animateDpAsState"))
        assertTrue(panels.contains("PlayerSheetSwitcher("))
        // Resolution chip + Playing pill.
        assertTrue(panels.contains("trailingChip ="))
        assertTrue(panels.contains("\"Playing\""))
        // Failed/pending collapsed plain below working,
        // retrying that same server always.
        assertTrue(panels.contains("q:other-servers"))
        assertTrue(panels.contains("server:other-servers"))
        assertTrue(
            panels.contains("pickLabel\n                                                        ?: droppedName") ||
                panels.contains("?: droppedName")
        )
        assertFalse(
            panels.contains("Pick one of")
        )
        assertFalse(
            panels.contains("servers above still play")
        )
        // No classification gate hiding choices.
        assertFalse(panels.contains("hardServer"))
        assertTrue(panels.contains("label = \"Off\""))
        assertTrue(panels.contains("label = \"Auto\""))
    }

    @Test
    fun mainSettingsGroupedCardsSearchAndPlace() {
        val components = src("SettingsComponents.kt")
        val screen = src("SettingsScreen.kt")
        val tv = src("SettingsTv.kt")
        assertTrue(components.contains("SettingsIconTile"))
        assertTrue(components.contains("SettingsValuePill"))
        assertTrue(components.contains("\"Signed in\""))
        assertTrue(screen.contains("Clear search"))
        assertTrue(screen.contains("SettingsPlaceMemory"))
        assertTrue(screen.contains("phoneSectionScroll"))
        assertTrue(tv.contains("TvGroupLabel"))
        assertTrue(tv.contains("tvFocusedRowIdByPage"))
        assertTrue(tv.contains("\"Signed in\""))
    }

    @Test
    fun sourceHeaderAvatarAndStatusChip() {
        val browse = src("SourceBrowseScreen.kt")
        assertTrue(browse.contains("SourceHeaderAvatar("))
        assertTrue(browse.contains("SourceStatusChip("))
        // Compact phone header geometry kept.
        assertTrue(browse.contains(".height(56.dp)"))
        assertTrue(browse.contains(".height(52.dp)"))
    }
}
