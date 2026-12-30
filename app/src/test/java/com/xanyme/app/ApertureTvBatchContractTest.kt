package com.xanyme.app

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Aperture batch A (TV): small pieces + text-field
 *  D-pad exit + TV image discipline. Rail/layout/focus
 *  law is the stable (v1.23.0) law — the minimal
 *  bring-into-view experiment was removed in the
 *  copy-stable round. */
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
        // Stable column spec: platform pivot arithmetic
        // below the hero, no minimal-distance experiment.
        assertTrue(home.contains("pivotScrollDistance(offset, size, containerSize)"))
        assertFalse(home.contains("minimalScrollDistance"))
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
        // Stable shell preview: observe-only recovery,
        // never consumes, never cancels a claim to land
        // the rail.
        assertTrue(shell.contains("tvShouldRecoverFocus("))
        assertTrue(shell.contains("requestRecoveryEnter("))
        assertFalse(shell.contains("cancelClaimAndLandRail"))
        assertTrue(logic.contains("enum class TvRailKey"))
        assertTrue(logic.contains("TvRailAction.FocusRail"))
    }
}
