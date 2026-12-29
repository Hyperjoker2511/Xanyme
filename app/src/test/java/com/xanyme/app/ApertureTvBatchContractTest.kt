package com.xanyme.app

import com.xanyme.app.ui.screens.minimalScrollDistance
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Aperture batch A (TV): small pieces + minimal
 *  bring-into-view + text-field D-pad exit + TV image
 *  discipline. Rail/layout/focus law unchanged. */
class ApertureTvBatchContractTest {
    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        return File(root, path).readText()
    }

    @Test
    fun minimalBringIntoView() {
        // Already inside the safe zone: no scroll at all.
        assertEquals(0f, minimalScrollDistance(200f, 200f, 1080f), 0.01f)
        // Below: lift only the shortfall to the 92% line.
        assertEquals(
            1000f + 200f - 1080f * 0.92f,
            minimalScrollDistance(1000f, 200f, 1080f), 0.01f
        )
        // Above: pull down only to the 8% line.
        assertEquals(
            -100f - 1080f * 0.08f,
            minimalScrollDistance(-100f, 200f, 1080f), 0.01f
        )
        // Taller than the zone: align top to the air line.
        assertEquals(
            300f - 1080f * 0.08f,
            minimalScrollDistance(300f, 1000f, 1080f), 0.01f
        )
        assertEquals(0f, minimalScrollDistance(10f, 10f, 0f), 0.01f)
    }

    @Test
    fun tvSmallPiecesPresent() {
        val home = src("ui/screens/HomeScreen.kt")
        // Cleaner pill hero buttons, geometry otherwise kept.
        assertTrue(home.contains("HERO_BTN_RADIUS = 17f"))
        assertTrue(home.contains("HERO_BTN_H = 34f"))
        // Ambient poster-colour glow scrim: gradient, no blur
        // in the TV hero backdrop, under the proven scrims.
        val hero = home.substringAfter("fun TvHero(")
            .substringBefore("private fun TvHeroStepButton")
        assertTrue(hero.contains("Ambient poster-colour glow scrim"))
        assertTrue(hero.contains("dynamicPosterColor("))
        assertFalse(hero.contains(".blur("))
        // Cleaner badge pills on TV poster cards.
        assertTrue(home.contains("Cleaner badge pill"))
        // Minimal bring-into-view replaces the pivot.
        assertTrue(home.contains("minimalScrollDistance(offset, size, containerSize)"))
        assertFalse(home.contains("pivotScrollDistance"))
    }

    @Test
    fun clearerInsetFocusRing() {
        val focus = src("ui/tv/TvFocus.kt")
        assertTrue(focus.contains("if (ring) 5.dp else 4.dp"))
        assertTrue(focus.contains("Dark keyline just inside the ring"))
        assertTrue(focus.contains("3.5.dp"))
    }

    @Test
    fun textFieldDpadExitAndTypeaheadWrap() {
        val search = src("ui/screens/SearchScreen.kt")
        assertTrue(search.contains("Text-field D-pad exit"))
        assertTrue(search.contains("FocusDirection.Down"))
        // Typeahead/filter chips wrap (FlowRow), never a
        // horizontal scroll row on TV.
        assertTrue(search.contains("FlowRow("))
    }

    @Test
    fun tvImageDiscipline() {
        val main = src("MainActivity.kt")
        assertTrue(main.contains(".allowRgb565(isTv())"))
        val common = src("ui/components/Common.kt")
        assertTrue(common.contains(".crossfade(false)"))
    }

    @Test
    fun railAndFocusLawSeamsUnchanged() {
        val shell = src("ui/tv/TvShell.kt")
        val logic = src("ui/tv/TvNavLogic.kt")
        assertTrue(shell.contains("TvRail("))
        assertTrue(logic.contains("enum class TvRailKey"))
        assertTrue(logic.contains("TvRailAction.FocusRail"))
    }
}
