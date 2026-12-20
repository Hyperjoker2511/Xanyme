package com.xanyme.app

import com.xanyme.app.data.SelfTestPacing
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 307: ghosting / zoomed-big pages / navigation lag
 * (phone + TV, mobile lag pre-existing). Per
 * DIAG-NAV-LAG-GHOSTING-1.22.46-2026-12-20: background
 * self-tests pace behind navigation idle and pause on
 * drill/player pages, health collection is per-row, the
 * Liquid blur is capped and frozen during transitions,
 * the fade-through is shorter with enter delay equal to
 * exit length (never two readable pages, even stalled),
 * focus/press springs keep bounce without zoom-big
 * overshoot, and a baseline profile ships via
 * profileinstaller with R8 still off.
 */
class NavLagGhostingTest {

    private fun source(relative: String): String {
        var dir: File? =
            File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (candidate in listOf(
                File(dir, relative),
                File(dir, "app/$relative")
            )) {
                if (candidate.isFile) return candidate.readText()
            }
            dir = dir.parentFile
        }
        throw AssertionError("source not found: $relative")
    }

    private fun mainSource(path: String): String =
        source("src/main/java/com/xanyme/app/$path")

    @Test
    fun pacingPausesOnDrillAndPlayerOnly() {
        for (route in listOf(
            "details", "sdetails", "source",
            "player", "playerx", "playerlocal",
            "details/{id}", "player/{id}/{episode}"
        )) {
            assertTrue(route, SelfTestPacing.pausesOn(route))
        }
        // Tab + source-management pages never pause checks:
        // install feedback lives there.
        for (route in listOf(
            "home", "library", "history", "downloads",
            "installed", "sources", "settings", "search"
        )) {
            assertFalse(route, SelfTestPacing.pausesOn(route))
        }
    }

    @Test
    fun pacingNeedsNavIdleAndInstallQuiet() {
        val now = 100_000L
        // Fresh navigation: not idle yet.
        assertFalse(
            SelfTestPacing.mayStart(now, "home", now - 500, 0)
        )
        // Idle long enough, no quiet window: may start.
        assertTrue(
            SelfTestPacing.mayStart(
                now, "home",
                now - SelfTestPacing.NAV_IDLE_MS, 0
            )
        )
        // Inside the post-install quiet window: wait.
        assertFalse(
            SelfTestPacing.mayStart(
                now, "installed", 0,
                now + SelfTestPacing.INSTALL_QUIET_MS
            )
        )
        // Drill/player pauses however idle navigation is.
        assertFalse(
            SelfTestPacing.mayStart(now, "player", 0, 0)
        )
        assertFalse(
            SelfTestPacing.mayStart(now, "details", 0, 0)
        )
    }

    @Test
    fun backgroundProbesRunOneWide() = runBlocking {
        SelfTestPacing.resetForTest()
        val running = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val jobs = (1..4).map {
            async {
                SelfTestPacing.runBackground {
                    val now = running.incrementAndGet()
                    peak.accumulateAndGet(now) { a, b ->
                        maxOf(a, b)
                    }
                    delay(30)
                    running.decrementAndGet()
                }
            }
        }
        jobs.forEach { it.await() }
        assertEquals(1, peak.get())
    }

    @Test
    fun perRowHealthCollectionContracts() {
        // No screen reads a whole health/stream/test map at
        // its root any more (the whole-screen recomposition
        // half of row 307).
        for (path in listOf(
            "ui/screens/InstalledSourcesScreen.kt",
            "ui/screens/SourcesScreen.kt",
            "ui/screens/HomeScreen.kt",
            "ui/screens/DetailsScreen.kt",
            "ui/screens/SettingsScreen.kt",
            "ui/screens/SourceBrowseScreen.kt"
        )) {
            val text = mainSource(path)
            assertFalse(path, text.contains("by SourceHealth.statuses"))
            assertFalse(
                path,
                text.contains("by com.xanyme.app.data.SourceHealth.statuses")
            )
            assertFalse(path, text.contains("by SourceHealth.streamStatuses"))
            assertFalse(path, text.contains("by SourceTestStore.results"))
            assertTrue(path, text.contains("derivedStateOf"))
        }
    }

    @Test
    fun blurCapFreezeFadeAndSpringContracts() {
        val glass = mainSource("ui/components/NavGlass.kt")
        assertTrue(glass.contains("else -> 18.dp"))
        assertFalse(glass.contains("32.dp"))
        assertFalse(glass.contains("48.dp"))
        assertTrue(glass.contains("frozen: Boolean = false"))
        assertTrue(glass.contains("!frozen"))

        val main = mainSource("MainActivity.kt")
        // Shorter fade-through, enter delay == exit length.
        assertTrue(main.contains("durationMillis = 110, delayMillis = 50"))
        assertTrue(
            main.contains("durationMillis = if (springy) 50 else 40")
        )
        assertFalse(main.contains("durationMillis = 140, delayMillis = 70"))
        // Haze frozen during the phone transition; route
        // changes reported to pacing; startup 1-wide.
        assertTrue(main.contains("frozen = phoneTransitionBlock"))
        assertTrue(main.contains("SelfTestPacing"))
        assertTrue(main.contains("noteNavigation(currentRouteBase)"))
        assertFalse(main.contains("Semaphore(if (isTv()) 1 else 2)"))

        val rail = mainSource("ui/tv/TvRail.kt")
        assertTrue(rail.contains("frozen = glassFrozen"))

        // Focus damping 0.9, press 0.75 — bounce kept.
        assertTrue(
            mainSource("ui/components/Common.kt")
                .contains("spring(dampingRatio = 0.9f, stiffness = 420f)")
        )
        assertTrue(
            mainSource("ui/tv/TvMotion.kt")
                .contains("spring(dampingRatio = 0.9f, stiffness = 420f)")
        )
        assertTrue(
            mainSource("ui/components/MobileDesign.kt")
                .contains("spring(dampingRatio = 0.75f, stiffness = 420f)")
        )
    }

    @Test
    fun baselineProfileShipsWithoutR8() {
        val gradle = source("build.gradle.kts")
        assertTrue(
            gradle.contains(
                "androidx.profileinstaller:profileinstaller"
            )
        )
        // Owner rule untouched: minification stays off.
        assertTrue(gradle.contains("isMinifyEnabled = false"))
        val profile = source(
            "src/main/baselineProfiles/baseline-prof.txt"
        )
        assertTrue(profile.contains("HSPLcom/xanyme/app/MainActivity;"))
        assertTrue(
            profile.contains(
                "HSPLcom/xanyme/app/ui/screens/InstalledSourcesScreenKt;"
            )
        )
    }
}
