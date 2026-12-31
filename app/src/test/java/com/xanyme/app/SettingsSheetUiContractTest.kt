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
            "audio", "subs", "server", "speed", "player"
        )) {
            assertEquals(door, normalizePlayerSheetDoor(door))
        }
        // No Quality tab (1.23.22 merge): the old
        // door lands on Server, qualities inside it.
        assertEquals(
            "server", normalizePlayerSheetDoor("quality")
        )
    }

    @Test
    fun everyOldSectionLivesInExactlyOneTab() {
        val all = listOf(
            "audio", "subs", "server", "speed", "player"
        ).flatMap { playerSheetSectionsForDoor(it) }
        assertEquals(
            listOf(
                "audio", "audiolook", "episode", "more",
                "playback", "server",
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
        // Five words or fewer, and whose side failed
        // is plain (1.23.22): link-shape wording is
        // our side, never the server not answering.
        assertEquals(
            "Server didn't answer",
            plainServerFailureReason(null)
        )
        assertEquals(
            "Our link handling failed",
            plainServerFailureReason(
                "Link format not recognised"
            )
        )
        assertEquals(
            "Our link handling failed",
            plainServerFailureReason(
                "Link the player can't use"
            )
        )
        assertEquals(
            "Server took too long",
            plainServerFailureReason("Timed out")
        )
        assertEquals(
            "Server blocked us",
            plainServerFailureReason("HTTP 403")
        )
        assertEquals(
            "Server has no episode",
            plainServerFailureReason("No stream.")
        )
        assertEquals(
            "Server asked us to wait",
            plainServerFailureReason("HTTP 429")
        )
        assertEquals(
            "We didn't try yet",
            plainServerFailureReason(
                "pending, not tried yet"
            )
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
        // Failed/pending collapsed plain below working
        // in the merged Server tab (no Quality-tab
        // copy left), retrying that same server always.
        assertFalse(panels.contains("q:other-servers"))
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
        // Merged Server tab (1.23.22): the Auto quality
        // row is planned in PlayerPanelLogic and the
        // panel renders the planned label.
        val panelLogic = src("PlayerPanelLogic.kt")
        assertTrue(panelLogic.contains("label = \"Auto\""))
        assertTrue(panels.contains("label = quality.label"))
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
