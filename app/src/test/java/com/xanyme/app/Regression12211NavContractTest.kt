package com.xanyme.app

import com.xanyme.app.ui.theme.AppearanceStore
import com.xanyme.app.ui.theme.dynamicPosterColor
import com.xanyme.app.ui.theme.onColorFor
import com.xanyme.app.ui.tv.TV_RAIL_ITEMS
import com.xanyme.app.ui.tv.TV_TAB_ROUTES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.22.11 NAV/SOURCES/OPTIONS guards (pure seams): Sources
 * is a TV rail door / tab route (row 100 — no Anime/Source
 * pill, no restored Sources tab), the dynamic poster
 * colour parse, and the Home row toggle keys. Device
 * behaviour (nav in/out, deep scroll return, compact
 * Sources) is owner phone+box proof.
 */
class Regression12211NavContractTest {

    @Test
    fun sourcesIsRailDoorAndTabRoute() {
        // 1.22.24: Sources door = installed-only page;
        // Manage ("sources") is full-screen, not a tab.
        val routes = TV_RAIL_ITEMS.map { it.route }
        assertTrue("installed" in routes)
        assertFalse("sources" in routes)
        assertTrue("home" in routes)
        // Settings stays last; Sources moved up to third
        // in 1.22.12 (owner: was way at the bottom).
        assertEquals("settings", routes.last())
        assertEquals("installed", routes[2])
        assertTrue("installed" in TV_TAB_ROUTES)
        assertFalse("sources" in TV_TAB_ROUTES)
        assertEquals(
            "Sources",
            TV_RAIL_ITEMS.first { it.route == "installed" }.label
        )
    }

    @Test
    fun dynamicPosterColorParsesAndFallsBack() {
        assertNotNull(dynamicPosterColor("#8B5CF6"))
        assertNotNull(dynamicPosterColor("8B5CF6"))
        assertNull(dynamicPosterColor(null))
        assertNull(dynamicPosterColor(""))
        assertNull(dynamicPosterColor("#12345"))
        assertNull(dynamicPosterColor("not-a-colour"))
        // Near-black is lifted, near-white pulled down, so the
        // hero Play pill stays readable on dark art.
        val lifted = dynamicPosterColor("#050505")!!
        assertTrue(lifted.red > 0.3f)
        val pulled = dynamicPosterColor("#FFFFFF")!!
        assertTrue(pulled.red < 0.9f)
        // Ink rule matches AccentStore.onColor.
        assertEquals(
            androidx.compose.ui.graphics.Color.White,
            onColorFor(androidx.compose.ui.graphics.Color(0xFF223366))
        )
    }

    @Test
    fun homeRowKeysDefaultVisible() {
        // Defaults = shipped Home: every row on, hero on,
        // glow/dynamic off (switch-back restores the look).
        assertTrue(AppearanceStore.heroEnabled)
        assertFalse(AppearanceStore.cardGlow)
        assertFalse(AppearanceStore.dynamicPosterColor)
        for (key in listOf(
            "cw", "trending", "airing", "season",
            "upcoming", "recommend", "genre:Action"
        )) {
            assertTrue(key, AppearanceStore.homeRowVisible(key))
        }
        // Unknown keys show — a new row is never hidden by
        // an old toggle set.
        assertTrue(AppearanceStore.homeRowVisible("some-new-row"))
    }

    @Test
    fun focusGateObservesItsOwnFocus() {
        // Fresh review: noteFocusChanged had NO caller, so
        // isFocused was permanently false and every
        // claim-observation waited out its retry budget.
        // trackFocusGate now writes it from onFocusChanged;
        // this pins the seam the claims read.
        val gate = com.xanyme.app.ui.components.FocusGate()
        assertFalse(gate.isFocused)
        gate.noteFocusChanged(true)
        assertTrue(gate.isFocused)
        // Already-focused claim is a no-op success — it must
        // not re-request (the yank-back failure mode).
        val landed = kotlinx.coroutines.runBlocking {
            gate.claimNewPlacement(afterGeneration = 0)
        }
        assertTrue(landed)
        gate.noteFocusChanged(false)
        assertFalse(gate.isFocused)
    }
}
