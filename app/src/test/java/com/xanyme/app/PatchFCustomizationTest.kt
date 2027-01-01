package com.xanyme.app

import com.xanyme.app.ui.screens.PlayerPrefs
import com.xanyme.app.ui.screens.detailsWashDecode
import com.xanyme.app.ui.screens.playerTimeDisplayLabel
import com.xanyme.app.ui.theme.AccentStore
import com.xanyme.app.ui.theme.AppearanceStore
import com.xanyme.app.ui.theme.isWatchedForRecommendations
import com.xanyme.app.ui.theme.lookPresetBundle
import com.xanyme.app.ui.theme.lookPresetFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Patch F (final-week proof) customization: look presets
 * with Custom detection, card/details/animations/hero/
 * episode/nav/focus styles, hide-watched + hide-adult,
 * player skip mode/mark-watched/time-display/optional
 * buttons/subtitle-delay-remember, Material You. Pure
 * defaults/helpers driven directly; Compose wiring is
 * source-traced. Defaults equal today's Clean look, so
 * the update changes nobody's screen. Deferred named,
 * never fake rows: font family, home-row reorder, TV
 * portrait hero, seek thumbnails, negative subtitle
 * delay. Device proof still owed phone + TV.
 */
class PatchFCustomizationTest {

    private fun mainRoot(): File {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        return roots.firstOrNull { it.exists() } ?: roots[0]
    }

    private fun src(path: String): String =
        File(mainRoot(), path).readText()

    @Test
    fun cleanBundleIsShippedDefaultsAndCustomDetection() {
        val clean = lookPresetBundle(AppearanceStore.LOOK_CLEAN)!!
        assertFalse(clean.amoled)
        assertEquals(1, clean.glassIntensity)
        assertFalse(clean.cardGlow)
        assertFalse(clean.cardGlowRing)
        assertEquals(18, clean.cardRoundnessDp)
        assertEquals(
            AppearanceStore.CARD_STYLE_BELOW, clean.cardStyle
        )
        assertEquals(
            AppearanceStore.LOOK_CLEAN,
            lookPresetFor(
                clean.amoled, clean.glassIntensity,
                clean.cardGlow, clean.cardGlowRing,
                clean.cardRoundnessDp, clean.cardStyle
            )
        )
        val glass =
            lookPresetBundle(AppearanceStore.LOOK_PREMIUM_GLASS)!!
        assertEquals(
            AppearanceStore.LOOK_PREMIUM_GLASS,
            lookPresetFor(
                glass.amoled, glass.glassIntensity,
                glass.cardGlow, glass.cardGlowRing,
                glass.cardRoundnessDp, glass.cardStyle
            )
        )
        val amoled =
            lookPresetBundle(AppearanceStore.LOOK_AMOLED_PURE)!!
        assertTrue(amoled.amoled)
        assertEquals(
            AppearanceStore.LOOK_AMOLED_PURE,
            lookPresetFor(
                amoled.amoled, amoled.glassIntensity,
                amoled.cardGlow, amoled.cardGlowRing,
                amoled.cardRoundnessDp, amoled.cardStyle
            )
        )
        // One field off any bundle reads Custom; Custom
        // itself has no bundle to apply.
        assertEquals(
            AppearanceStore.LOOK_CUSTOM,
            lookPresetFor(
                amoled = true, glassIntensity = 1,
                cardGlow = false, cardGlowRing = false,
                cardRoundnessDp = 18,
                cardStyle = AppearanceStore.CARD_STYLE_BELOW
            )
        )
        assertNull(lookPresetBundle(AppearanceStore.LOOK_CUSTOM))
    }

    @Test
    fun appearanceDefaultsAreCleanLook() {
        assertEquals(
            AppearanceStore.CARD_STYLE_BELOW,
            AppearanceStore.cardStyle
        )
        assertEquals(
            AppearanceStore.DETAILS_BG_BLURRED,
            AppearanceStore.detailsBackground
        )
        assertEquals(
            AppearanceStore.DETAILS_BLUR_STRONG,
            AppearanceStore.detailsBlur
        )
        assertEquals(
            AppearanceStore.ANIMATIONS_AUTO,
            AppearanceStore.animationMode
        )
        assertFalse(AppearanceStore.reduceAnimations)
        assertFalse(AppearanceStore.animationsOff)
        assertEquals(
            AppearanceStore.HERO_BIG, AppearanceStore.heroStyle
        )
        assertTrue(AppearanceStore.heroEnabled)
        assertTrue(AppearanceStore.hideWatchedRecommendations)
        assertTrue(AppearanceStore.hideAdult)
        assertEquals(
            AppearanceStore.EPISODE_CARDS,
            AppearanceStore.episodeStyle
        )
        assertEquals(
            AppearanceStore.NAV_FLOATING, AppearanceStore.navStyle
        )
        assertFalse(AppearanceStore.materialYou)
        assertEquals(
            AppearanceStore.TV_FOCUS_BORDER_GLOW,
            AppearanceStore.tvFocusStyle
        )
        assertTrue(AppearanceStore.showEpisodesButton)
        assertTrue(AppearanceStore.showSettingsButton)
        assertTrue(AppearanceStore.showSourceButton)
        assertEquals(
            AppearanceStore.LOOK_CLEAN, AppearanceStore.lookPreset
        )
    }

    @Test
    fun watchedForRecommendationsCases() {
        assertTrue(isWatchedForRecommendations("COMPLETED", 12))
        assertTrue(isWatchedForRecommendations("REPEATING", 3))
        assertTrue(isWatchedForRecommendations("WATCHING", 1))
        assertFalse(isWatchedForRecommendations("WATCHING", 0))
        assertFalse(isWatchedForRecommendations("PLANNING", 0))
        assertFalse(isWatchedForRecommendations(null, 0))
    }

    @Test
    fun detailsWashDecodeByBlur() {
        assertEquals(
            96 to 54,
            detailsWashDecode(AppearanceStore.DETAILS_BLUR_STRONG)
        )
        assertEquals(
            384 to 216,
            detailsWashDecode(AppearanceStore.DETAILS_BLUR_SOFT)
        )
        assertEquals(
            960 to 540,
            detailsWashDecode(AppearanceStore.DETAILS_BLUR_OFF)
        )
    }

    @Test
    fun playerPureChoicesAndTimeLabel() {
        assertEquals(
            listOf("button", "auto", "auto_once", "off"),
            PlayerPrefs.SKIP_MODE_CHOICES
        )
        assertEquals(listOf(70, 80, 90, 100), PlayerPrefs.MARK_WATCHED_CHOICES)
        assertEquals(90, PlayerPrefs.MARK_WATCHED_DEFAULT)
        assertEquals(listOf(10, 15, 30, 0), PlayerPrefs.DOUBLE_TAP_CHOICES)
        assertEquals(listOf(10, 15, 30), PlayerPrefs.TV_SEEK_CHOICES)
        assertTrue(PlayerPrefs.SUB_DELAY_CHOICES.contains(5000))
        assertTrue(PlayerPrefs.SUB_DELAY_CHOICES.all { it in -30_000..30_000 })
        assertTrue(PlayerPrefs.SUB_DELAY_CHOICES.contains(-30_000))
        assertEquals(
            "12:34 / 24:00",
            playerTimeDisplayLabel(754_000L, 1_440_000L, false)
        )
        assertEquals(
            "-11:26",
            playerTimeDisplayLabel(754_000L, 1_440_000L, true)
        )
        assertEquals(
            "12:34", playerTimeDisplayLabel(754_000L, 0L, true)
        )
    }

    @Test
    fun accentPaletteTwelveWhiteDefault() {
        assertEquals(12, AccentStore.presets.size)
        assertEquals("White", AccentStore.defaultPreset.name)
        assertTrue(
            AccentStore.presets.map { it.name }.containsAll(
                listOf("Orange", "Cyan", "Indigo", "Lime")
            )
        )
    }

    @Test
    fun rowsExistBothFacesAndFaceOnlyRowsStayHome() {
        val phone = src("ui/screens/SettingsScreen.kt")
        val tv = src("ui/screens/SettingsTv.kt")
        for (label in listOf(
            "Look", "Card style", "Details background",
            "Details blur", "Animations", "Home hero",
            "Hide watched in recommendations",
            "Hide adult titles", "Episode style",
            "Skip Intro/Outro", "Skip buttons",
            "Mark watched at", "Default screen fit",
            "Time display", "Episodes button",
            "Settings button", "Subtitle size",
            "Subtitle distance", "Remember subtitle timing"
        )) {
            assertTrue("phone row $label", phone.contains("\"$label\""))
            assertTrue("tv row $label", tv.contains("\"$label\""))
        }
        // Phone-only rows never render on TV.
        for (label in listOf(
            "Material You colour", "Navigation bar",
            "Double-tap seek", "Swipe for brightness",
            "Portrait posters"
        )) {
            assertFalse("tv must not show $label", tv.contains("\"$label\""))
        }
        assertTrue(phone.contains("Material You colour"))
        assertTrue(phone.contains("AccentStore.materialYouAvailable"))
        // TV-only rows.
        for (label in listOf(
            "TV focus style", "Left/Right seek",
            "Screen edge size", "Source button"
        )) {
            assertTrue("tv row $label", tv.contains("\"$label\""))
        }
        assertFalse(phone.contains("\"Source button\""))
        // Essentials have no hide rows anywhere.
        for (label in listOf(
            "Lock button", "Speed button", "Fit button",
            "Next button", "Audio button", "Quality button",
            "External button", "PiP button"
        )) {
            assertFalse(phone.contains("\"$label\""))
            assertFalse(tv.contains("\"$label\""))
        }
    }

    @Test
    fun consumersAndDeferredNamed() {
        val details = src("ui/screens/DetailsScreen.kt")
        assertTrue(details.contains("DETAILS_BG_COLOUR"))
        assertTrue(details.contains("DETAILS_BG_BLURRED"))
        assertTrue(details.contains("detailsWashDecode"))
        assertTrue(details.contains("EPISODE_COMPACT"))
        val anilist = src("data/AniListApi.kt")
        assertTrue(anilist.contains("adultArgument()"))
        val mal = src("data/MalApi.kt")
        assertTrue(mal.contains("hideAdult"))
        val store = src("ui/theme/AppearanceStore.kt")
        for (deferred in listOf(
            "font family", "reorder", "seek thumbnails"
        )) {
            assertTrue(
                "deferred named: $deferred",
                store.lowercase().contains(deferred)
            )
        }
        val logic = src("ui/screens/PlayerLogic.kt")
        assertTrue(logic.lowercase().contains("deferred"))
    }
}
