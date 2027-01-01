package com.xanyme.app

import com.xanyme.app.ui.screens.PLAYER_SETTINGS_GROUPS
import com.xanyme.app.ui.screens.normalizePlayerSheetDoor
import com.xanyme.app.ui.screens.playerSettingsSectionsForGroup
import com.xanyme.app.ui.screens.plainServerFailureReason
import com.xanyme.app.ui.screens.playerSheetSectionsForDoor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * One player-settings sheet every door (gear + TV
 * included), list-first eight groups, always-visible
 * pending/failed servers with plain retry,
 * unconditional audio /
 * subtitle choices, main Settings grouped cards +
 * search/place, source header one clean row.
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
    fun gearAndUnknownOpenTheList() {
        assertEquals("player", normalizePlayerSheetDoor(null))
        assertEquals("player", normalizePlayerSheetDoor(""))
        assertEquals("player", normalizePlayerSheetDoor("gear"))
        for (door in listOf(
            "audio", "subs", "server", "speed", "player"
        )) {
            assertEquals(door, normalizePlayerSheetDoor(door))
        }
        // No Server tab: the old door lands in the
        // Quality group, qualities inside servers.
        assertEquals(
            "server", normalizePlayerSheetDoor("quality")
        )
    }

    @Test
    fun everySectionLivesInExactlyOneGroup() {
        val all = PLAYER_SETTINGS_GROUPS.flatMap {
            playerSettingsSectionsForGroup(it.first)
        }
        assertEquals(all.size, all.distinct().size)
        // Gear = the list itself, no sections.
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
            "Tap to load",
            plainServerFailureReason(
                "pending, not tried yet"
            )
        )
    }

    @Test
    fun sheetListFirstBothFacesAndVisibleRetry() {
        val panels = src("PlayerPanels.kt")
        // List-first groups both faces, no tab switcher.
        assertFalse(panels.contains("quick && !isTv"))
        assertFalse(panels.contains("PlayerSheetSwitcher"))
        assertTrue(panels.contains("PLAYER_SETTINGS_GROUPS"))
        assertTrue(panels.contains("Choose video quality"))
        assertTrue(panels.contains("Volume boost"))
        // Resolution chip + Playing pill.
        assertTrue(panels.contains("trailingChip ="))
        assertTrue(panels.contains("\"Playing\""))
        // Failed/pending always visible in Quality
        // (no collapse row hiding them), retrying
        // that same server always.
        assertFalse(panels.contains("server:other-servers"))
        assertFalse(panels.contains("showOtherServers"))
        // Typed rows inside type sections: untried
        // says Tap to load, failed carries Retry and
        // resolves its exact slot; no separate
        // tap-to-load / didn't-answer headers.
        assertTrue(panels.contains("\"Tap to load\""))
        assertTrue(panels.contains("qualitySections"))
        assertTrue(
            panels.contains("resolveDroppedRetryRow(")
        )
        assertFalse(panels.contains("TAP TO LOAD"))
        assertFalse(panels.contains("pickLabel"))
        assertFalse(
            panels.contains("Pick one of")
        )
        assertFalse(
            panels.contains("servers above still play")
        )
        // No classification gate hiding choices.
        assertFalse(panels.contains("hardServer"))
        assertTrue(panels.contains("label = \"Off\""))
        // Quality group: the Auto quality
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
    fun sourceHeaderOneCleanRow() {
        val browse = src("SourceBrowseScreen.kt")
        // Declutter (1.23.25): small name + status dot,
        // Popular/Latest, Search, Filters in ONE row on
        // both faces — no avatar, no status chip, no
        // count/end or results duplicate lines.
        assertTrue(browse.contains("SourceStatusDot("))
        assertTrue(browse.contains("SourceTabSegmented("))
        assertTrue(browse.contains("SourceFiltersButton("))
        assertFalse(browse.contains("SourceHeaderAvatar("))
        assertFalse(browse.contains("SourceStatusChip("))
        assertFalse(browse.contains("End of list"))
        assertFalse(browse.contains("Results for"))
        // One 52dp row geometry on both faces.
        assertTrue(browse.contains(".height(52.dp)"))
    }
}
