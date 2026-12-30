package com.xanyme.app

import com.xanyme.app.ui.theme.AppearanceStore
import com.xanyme.app.ui.theme.MotionMode
import com.xanyme.app.ui.theme.MotionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Patch D (owner: animations/transitions ALL good,
 * Azyx/ShonenX material polish, TV + mobile, no ghost,
 * no zoom, D-pad instant): ONE motion token system
 * capped at 350 ms. Pages are incoming-only over an
 * opaque root (phone fade+rise, TV fade only, one tree);
 * Settings subpages, Details tabs, nav pill spring on
 * every tier, press/focus/card stagger capped at the
 * first screenful, skeleton Search/Source/Home,
 * animated accent 250 ms, picker sheets, poster ->
 * Details in-place arrival (a true shared-element
 * flight needs both pages composed, which is the
 * dual-tree ghost/focus trap this app already paid
 * for), player controls/HUD fade with no play/seek
 * delay, hero indicator transition. Reduced = 80 ms
 * fade, no stagger/shimmer/travel. Off = truly static
 * (specs snap, decorative loops rest, no ripple, no
 * dialog window animation) — the loading spinner alone
 * always turns, calmer outside On (owner proof: a still
 * arc read as frozen). Pure policy
 * driven directly; Compose wiring source-traced.
 * Phone+TV device proof still owed.
 */
class PatchDMotionContractTest {

    private fun mainRoot(): File {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        return roots.firstOrNull { it.exists() } ?: roots[0]
    }

    private fun src(path: String): String =
        File(mainRoot(), path).readText()

    private fun allKotlin(): List<File> =
        mainRoot().walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()

    @Test
    fun modeResolution() {
        assertEquals(
            MotionMode.On,
            MotionPolicy.resolveMode(
                AppearanceStore.ANIMATIONS_ON, false
            )
        )
        assertEquals(
            MotionMode.Reduced,
            MotionPolicy.resolveMode(
                AppearanceStore.ANIMATIONS_REDUCED, false
            )
        )
        assertEquals(
            MotionMode.Off,
            MotionPolicy.resolveMode(
                AppearanceStore.ANIMATIONS_OFF, false
            )
        )
        assertEquals(
            MotionMode.Reduced,
            MotionPolicy.resolveMode(
                AppearanceStore.ANIMATIONS_AUTO, false, weakDevice = true
            )
        )
        assertEquals(
            MotionMode.On,
            MotionPolicy.resolveMode(
                AppearanceStore.ANIMATIONS_AUTO, false, weakDevice = false
            )
        )
        assertEquals(
            0f to 0.5f,
            MotionPolicy.sequencedAlphas(0.5f)
        )
        // System animator scale 0 wins over the toggle.
        assertEquals(
            MotionMode.Off,
            MotionPolicy.resolveMode(
                AppearanceStore.ANIMATIONS_ON, true
            )
        )
        assertEquals(
            MotionMode.Off,
            MotionPolicy.resolveMode(
                AppearanceStore.ANIMATIONS_REDUCED, true
            )
        )
    }

    @Test
    fun everyTokenInsideTheCap() {
        val tokens = listOf(
            MotionPolicy.PRESS_MS, MotionPolicy.EXIT_MS,
            MotionPolicy.FOCUS_MS, MotionPolicy.SHORT_MS,
            MotionPolicy.MEDIUM_MS, MotionPolicy.PAGE_PHONE_MS,
            MotionPolicy.PAGE_TV_MS, MotionPolicy.SHEET_MS,
            MotionPolicy.ACCENT_MS, MotionPolicy.HERO_MS,
            MotionPolicy.SKELETON_MS
        )
        assertTrue(tokens.all { it in 1..MotionPolicy.MAX_MS })
        assertEquals(350, MotionPolicy.MAX_MS)
        assertEquals(220, MotionPolicy.PAGE_PHONE_MS)
        assertEquals(120, MotionPolicy.PAGE_TV_MS)
        assertEquals(250, MotionPolicy.ACCENT_MS)
        assertEquals(80, MotionPolicy.REDUCED_FADE_MS)
    }

    @Test
    fun durationCapIncludesDelay() {
        assertEquals(
            350,
            MotionPolicy.durationFor(MotionMode.On, 900)
        )
        assertEquals(
            290,
            MotionPolicy.durationFor(MotionMode.On, 900, 60)
        )
        assertEquals(
            0,
            MotionPolicy.durationFor(MotionMode.On, 900, 900)
        )
        // Reduced is always the 80 ms fade; Off is static.
        assertEquals(
            80,
            MotionPolicy.durationFor(MotionMode.Reduced, 320)
        )
        assertEquals(
            80,
            MotionPolicy.durationFor(MotionMode.Reduced, 40)
        )
        assertEquals(
            0,
            MotionPolicy.durationFor(MotionMode.Off, 320)
        )
        assertEquals(
            0, MotionPolicy.delayFor(MotionMode.Reduced, 60)
        )
        assertEquals(
            0, MotionPolicy.delayFor(MotionMode.Off, 60)
        )
        assertEquals(
            120, MotionPolicy.pageDurationMs(MotionMode.On, true)
        )
        assertEquals(
            220,
            MotionPolicy.pageDurationMs(MotionMode.On, false)
        )
        assertEquals(
            80,
            MotionPolicy.pageDurationMs(MotionMode.Reduced, true)
        )
        assertEquals(
            0,
            MotionPolicy.pageDurationMs(MotionMode.Off, false)
        )
        assertEquals(
            250, MotionPolicy.accentDurationMs(MotionMode.On)
        )
        assertEquals(
            80,
            MotionPolicy.accentDurationMs(MotionMode.Reduced)
        )
        assertEquals(
            0, MotionPolicy.accentDurationMs(MotionMode.Off)
        )
    }

    @Test
    fun staggerFirstScreenfulOnly() {
        // Displacement fix: cap = cards visible at the
        // switch (~3 phone / ~4 TV), weak cap halved in
        // every branch including manual On.
        assertTrue(MotionPolicy.staggerAllowed(MotionMode.On, 0, false))
        assertTrue(MotionPolicy.staggerAllowed(MotionMode.On, 2, false))
        assertFalse(MotionPolicy.staggerAllowed(MotionMode.On, 3, false))
        assertTrue(MotionPolicy.staggerAllowed(MotionMode.On, 3, true))
        assertFalse(MotionPolicy.staggerAllowed(MotionMode.On, 4, true))
        assertTrue(
            MotionPolicy.staggerAllowed(
                MotionMode.On, 1, false, weak = true
            )
        )
        assertFalse(
            MotionPolicy.staggerAllowed(
                MotionMode.On, 2, false, weak = true
            )
        )
        assertFalse(
            MotionPolicy.staggerAllowed(
                MotionMode.On, 2, true, weak = true
            )
        )
        assertFalse(
            MotionPolicy.staggerAllowed(MotionMode.Reduced, 0, false)
        )
        assertFalse(
            MotionPolicy.staggerAllowed(MotionMode.Off, 0, true)
        )
        assertEquals(
            2 * MotionPolicy.STAGGER_STEP_MS,
            MotionPolicy.staggerDelayMs(MotionMode.On, 2, false)
        )
        // Past the weak cap the delay is 0 too — no
        // branch keeps the full-cap timing on weak.
        assertEquals(
            0,
            MotionPolicy.staggerDelayMs(
                MotionMode.On, 2, false, weak = true
            )
        )
        assertTrue(
            MotionPolicy.staggerDelayMs(MotionMode.On, 2, false) +
                MotionPolicy.staggerDurationMs(
                    MotionMode.On, 2, false
                ) <= MotionPolicy.MAX_MS
        )
        assertEquals(
            0, MotionPolicy.staggerDelayMs(MotionMode.Reduced, 3, false)
        )
    }

    @Test
    fun loopsAndTravelOnOnly() {
        assertTrue(MotionPolicy.loopAllowed(MotionMode.On))
        assertFalse(MotionPolicy.loopAllowed(MotionMode.Reduced))
        assertFalse(MotionPolicy.loopAllowed(MotionMode.Off))
        assertTrue(MotionPolicy.travelAllowed(MotionMode.On))
        assertFalse(MotionPolicy.travelAllowed(MotionMode.Reduced))
        assertFalse(MotionPolicy.travelAllowed(MotionMode.Off))
    }

    @Test
    fun pagesIncomingOnlyOneTree() {
        val main = src("MainActivity.kt")
        // 1.22.72: tabs live in TabStage (curtain/veil/
        // instant, no page fade); NavHost holds drills
        // only and its exit always cuts.
        assertTrue(main.contains("{ EnterTransition.None }"))
        assertTrue(main.contains("{ ExitTransition.None }"))
        assertTrue(main.contains("TabStage("))
        assertTrue(main.contains("startDestination = \"tabs\""))
        assertFalse(main.contains(".motionIncoming("))
        // No dual-tree fade-through page specs remain.
        assertFalse(main.contains("fadeOut(tween(50"))
        // Nav pill rides the one share clock.
        assertTrue(main.contains("MotionPolicy.pillShares("))
        // Accent target, never the animated value (no loop).
        assertTrue(main.contains("AccentStore.targetColor"))
        // System animator scale published before composition.
        assertTrue(main.contains("ANIMATOR_DURATION_SCALE"))
    }

    @Test
    fun motionCoreSemantics() {
        val motion = src("ui/theme/Motion.kt")
        assertTrue(motion.contains("MotionMode.Reduced -> tween(MotionPolicy.REDUCED_FADE_MS"))
        assertTrue(motion.contains("MotionMode.Off -> snap()"))
        assertTrue(motion.contains("fun MotionSkeletonGrid"))
        assertTrue(motion.contains("fun MotionProgressIndicator"))
        assertTrue(motion.contains("fun MotionSwitch"))
        assertTrue(motion.contains("fun MotionBottomSheet"))
        assertTrue(motion.contains("fun MotionDialogWindow"))
        assertTrue(motion.contains("setWindowAnimations(0)"))
        // In-place swaps are opaque/stationary now.
        assertTrue(motion.contains("LocalTabStageInteractive"))
        val theme = src("ui/theme/Theme.kt")
        assertTrue(theme.contains("object DesignTokens"))
        assertTrue(theme.contains("val MinTouch = 48.dp"))
        assertTrue(theme.contains("animateColorAsState"))
        assertTrue(theme.contains("LocalRippleConfiguration provides ripple"))
        val accent = src("ui/theme/AccentStore.kt")
        assertTrue(accent.contains("val targetColor"))
        assertTrue(accent.contains("fun noteAnimatedColor"))
    }

    @Test
    fun tvMotionDelegatesAndCaps() {
        val tv = src("ui/tv/TvMotion.kt")
        assertTrue(tv.contains("XMotion"))
        assertFalse(tv.contains("700"))
        assertFalse(tv.contains("450"))
    }

    @Test
    fun settingsAndDetailsWiring() {
        val settings = src("ui/screens/SettingsScreen.kt")
        assertTrue(settings.contains("motionIncoming"))
        assertTrue(settings.contains("animateFirst = false"))
        val components = src("ui/screens/SettingsComponents.kt")
        assertTrue(components.contains("MotionBottomSheet"))
        assertTrue(components.contains("MotionSwitch"))
        assertFalse(components.contains("ModalBottomSheet("))
        val tvSettings = src("ui/screens/SettingsTv.kt")
        assertTrue(tvSettings.contains("motionIncoming"))
        val details = src("ui/screens/DetailsScreen.kt")
        assertTrue(details.contains("details-poster-"))
        assertTrue(details.contains(".motionIncoming("))
        assertTrue(details.contains("colorSpring()"))
        assertTrue(details.contains("details-poster-"))
        // No shared-element flight claim anywhere.
        assertFalse(
            allKotlin().any {
                it.readText().contains("sharedElement(")
            }
        )
    }

    @Test
    fun skeletonAndStaggerWiring() {
        val search = src("ui/screens/SearchScreen.kt")
        assertTrue(search.contains("MotionSkeletonGrid"))
        assertTrue(search.contains("staggerIndex = index"))
        val source = src("ui/screens/SourceBrowseScreen.kt")
        assertTrue(source.contains("MotionSkeletonGrid"))
        assertTrue(source.contains("staggerIndex = index"))
        val home = src("ui/screens/HomeScreen.kt")
        assertTrue(home.contains("motionShimmer"))
        assertTrue(home.contains("staggerKey = \"home:"))
        val browse = src("ui/screens/BrowseScreen.kt")
        assertTrue(browse.contains("staggerIndex = index"))
        val library = src("ui/screens/LibraryScreen.kt")
        assertTrue(library.contains("staggerKey = \"library:"))
    }

    @Test
    fun playerFadeOnlyNoDelay() {
        val player = src("ui/screens/PlayerScreen.kt")
        assertTrue(player.contains("XMotion.sheetEnter(isTv)"))
        assertTrue(player.contains("XMotion.sheetExit(isTv)"))
        assertFalse(player.contains("slideInVertically(tween(300"))
        assertFalse(player.contains("slideOutVertically(tween(200"))
        val panels = src("ui/screens/PlayerPanels.kt")
        assertTrue(panels.contains(".motionIncoming("))
        val overlay = src("ui/tv/TvOverlayMotion.kt")
        assertTrue(overlay.contains("hudEnter"))
        assertFalse(overlay.contains("slideInVertically"))
    }

    @Test
    fun noRawSwitchSheetOrSpinnerLeaks() {
        val offenders = mutableListOf<String>()
        for (file in allKotlin()) {
            if (file.name == "Motion.kt") continue
            val text = file.readText()
            if (Regex("(?<![A-Za-z])Switch\\(").containsMatchIn(text)) {
                offenders += "${file.name}: raw Switch"
            }
            if (text.contains("ModalBottomSheet(")) {
                offenders += "${file.name}: ModalBottomSheet"
            }
            // Indeterminate spinner outside the wrapper;
            // the one determinate download ring carries
            // progress = { and is value-driven.
            var i = text.indexOf("CircularProgressIndicator(")
            while (i >= 0) {
                val window = text.substring(
                    i, minOf(text.length, i + 220)
                )
                if (!window.contains("progress = {")) {
                    offenders +=
                        "${file.name}: indeterminate spinner"
                }
                i = text.indexOf(
                    "CircularProgressIndicator(", i + 1
                )
            }
        }
        assertTrue(offenders.toString(), offenders.isEmpty())
    }

    @Test
    fun noFiniteTweenPastTheCap() {
        // Finite tweens outside Motion.kt: only functional
        // On-only loops (infiniteRepeatable) may exceed
        // the cap. Splash/hero/page finite tweens are
        // token-driven and must not reappear raw.
        val offenders = mutableListOf<String>()
        val pattern = Regex("tween\\((?:durationMillis = )?(\\d+)")
        for (file in allKotlin()) {
            if (file.name == "Motion.kt") continue
            val text = file.readText()
            for (match in pattern.findAll(text)) {
                val ms = match.groupValues[1].toInt()
                if (ms > MotionPolicy.MAX_MS) {
                    val before = text.substring(
                        maxOf(0, match.range.first - 160),
                        match.range.first
                    )
                    if (!before.contains("infiniteRepeatable")) {
                        offenders +=
                            "${file.name}: finite tween $ms ms"
                    }
                }
            }
        }
        assertTrue(offenders.toString(), offenders.isEmpty())
    }

    @Test
    fun splashAndPullRefreshGated() {
        val splash = src("ui/components/SplashMoment.kt")
        assertTrue(splash.contains("XMotion.isOff"))
        assertFalse(splash.contains("850"))
        val helpers = src("ui/screens/SourcesHelpers.kt")
        assertTrue(helpers.contains("!com.xanyme.app.ui.theme.XMotion.isOn"))
    }
}
