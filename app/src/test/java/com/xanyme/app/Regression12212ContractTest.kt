package com.xanyme.app

import com.xanyme.app.ui.screens.PlayerBackAction
import com.xanyme.app.ui.screens.PlayerBackDiscipline
import com.xanyme.app.ui.tv.TV_RAIL_ITEMS
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 1.22.12 guards (rows 105-108): Back ladder panel >
 * card > hide controls > exit (never exit from under a
 * layer), and Sources third in the TV rail (owner: was
 * way at the bottom). Device remote paths are owner
 * phone+box proof; these pin the pure seams.
 */
class Regression12212ContractTest {

    @Test
    fun backLadderNeverExitsFromUnderLayer() {
        assertEquals(
            PlayerBackAction.CLOSE_PANEL,
            PlayerBackDiscipline.onBack(
                panelOpen = true,
                nextCardVisible = true,
                controlsVisible = true
            )
        )
        assertEquals(
            PlayerBackAction.DISMISS_NEXT_CARD,
            PlayerBackDiscipline.onBack(
                panelOpen = false,
                nextCardVisible = true,
                controlsVisible = true
            )
        )
        assertEquals(
            PlayerBackAction.HIDE_CONTROLS,
            PlayerBackDiscipline.onBack(
                panelOpen = false,
                nextCardVisible = false,
                controlsVisible = true
            )
        )
        assertEquals(
            PlayerBackAction.EXIT,
            PlayerBackDiscipline.onBack(
                panelOpen = false,
                nextCardVisible = false,
                controlsVisible = false
            )
        )
    }

    @Test
    fun sourcesThirdInTvRailSettingsLast() {
        val routes = TV_RAIL_ITEMS.map { it.route }
        assertEquals(
            listOf("home", "search", "installed"),
            routes.take(3)
        )
        assertEquals("settings", routes.last())
        assertEquals(
            "Sources",
            TV_RAIL_ITEMS[2].label
        )
    }
}
