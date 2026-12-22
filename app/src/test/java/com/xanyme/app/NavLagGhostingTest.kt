package com.xanyme.app

import com.xanyme.app.data.SelfTestPacing
import com.xanyme.app.ui.tv.tvPageColumnPadDp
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
                if (candidate.isFile) return candidate.readText() + splitGroupText(candidate)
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
        // Distinct tiers within the 18 dp cap (patch5):
        // soft 10 / standard 14 / strong 18 — Strong must
        // not collapse onto Standard's radius.
        assertTrue(glass.contains("0 -> 10.dp"))
        assertTrue(glass.contains("2 -> 18.dp"))
        assertTrue(glass.contains("else -> 14.dp"))
        assertFalse(glass.contains("32.dp"))
        assertFalse(glass.contains("48.dp"))
        assertTrue(glass.contains("frozen: Boolean = false"))
        assertTrue(glass.contains("!frozen"))

        val main = mainSource("MainActivity.kt")
        // Patch D incoming-only: NavHost cuts both ways
        // (one tree, no fade-through ghost), the wrapper
        // fades the incoming page over the opaque root.
        assertTrue(main.contains("{ EnterTransition.None }"))
        assertTrue(main.contains("{ ExitTransition.None }"))
        assertTrue(main.contains("TabStage("))
        assertFalse(main.contains(".motionIncoming("))
        assertFalse(main.contains("durationMillis = 110, delayMillis = 50"))
        assertFalse(main.contains("durationMillis = 140, delayMillis = 70"))
        // Glass NOT frozen during the phone tab switch
        // (fresh review: blur<->flat swap popped at both
        // ends); route changes reported to pacing.
        assertFalse(main.contains("frozen = tabKind !="))
        assertTrue(main.contains("SelfTestPacing"))
        assertTrue(main.contains("noteNavigation(effectiveRoute)"))
        assertFalse(main.contains("Semaphore(if (isTv()) 1 else 2)"))

        val rail = mainSource("ui/tv/TvRail.kt")
        assertTrue(rail.contains("frozen = glassFrozen"))

        // Focus critically damped (row 330: no overshoot
        // catch-frame), press 0.75 — bounce kept there.
        // Patch D: the springs live once in XMotion and
        // every surface delegates, never re-invents them.
        val motion = mainSource("ui/theme/Motion.kt")
        assertTrue(
            motion.contains("spring(dampingRatio = 1f, stiffness = 420f)")
        )
        assertTrue(
            motion.contains("spring(dampingRatio = 0.75f, stiffness = 420f)")
        )
        assertTrue(
            mainSource("ui/components/Common.kt")
                .contains("XMotion.springFocus()")
        )
        assertTrue(
            mainSource("ui/tv/TvMotion.kt")
                .contains("XMotion.springFocus()")
        )
        assertTrue(
            mainSource("ui/components/MobileDesign.kt")
                .contains(".springPress()")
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
        // Class rules carry no flags (AGP compileArtProfile
        // rejects HSP on a class rule — CI 50597305936).
        assertTrue(profile.contains("Lcom/xanyme/app/MainActivity;"))
        assertTrue(
            profile.contains(
                "Lcom/xanyme/app/ui/screens/InstalledSourcesScreenKt;"
            )
        )
    }

    @Test
    fun patch5ReviewerContracts() {
        // Settings manual roads: every Settings self-test
        // tap is manual=true (phone Run, TV row re-check,
        // TV Run) — never paced or joined to background.
        val settings = mainSource("ui/screens/SettingsScreen.kt")
        assertEquals(
            3,
            Regex("SourceHealth\\.selfTest\\(")
                .findAll(settings).count()
        )
        assertEquals(
            3,
            Regex(
                "SourceHealth\\.selfTest\\([\\s\\S]{0,400}?manual = true"
            ).findAll(settings).count()
        )
        assertFalse(settings.contains("selfTest(source, db)"))

        // Home all-sources-down follows the registry
        // revision, not only health changes.
        val home = mainSource("ui/screens/HomeScreen.kt")
        assertTrue(home.contains("LoadedExtensions"))
        assertTrue(home.contains("revision.collectAsState()"))
        assertTrue(home.contains("remember(registryRevision)"))
        val loader = mainSource("data/ExtensionLoader.kt")
        assertTrue(loader.contains("val revision: StateFlow<Long>"))
        assertTrue(loader.contains("bumpRevision()"))

        // Pacing: a parked probe releases the 1-wide gate
        // while it waits instead of holding it.
        val pacing = mainSource("data/SelfTestPacing.kt")
        assertTrue(pacing.contains("backgroundGate.tryLock()"))
        assertTrue(pacing.contains("backgroundGate.unlock()"))
        assertFalse(pacing.contains("withLock"))
    }

    @Test
    fun parkedProbeWaitsThenRunsOneWide() = runBlocking {
        SelfTestPacing.resetForTest()
        SelfTestPacing.noteNavigation("details")
        val ran = AtomicInteger(0)
        val job = async {
            SelfTestPacing.runBackground { ran.incrementAndGet() }
        }
        delay(400)
        // Parked on Details: not run, and not holding the
        // gate hostage (contract above); returning to a
        // tab page lets it run after the nav-idle window.
        assertEquals(0, ran.get())
        SelfTestPacing.noteNavigation("home")
        job.await()
        assertEquals(1, ran.get())
        SelfTestPacing.resetForTest()
    }

    @Test
    fun patch6BackgroundBatchNeverStrandsChecking() {
        // P1: background batches must not pre-set
        // Testing, and must not live in a screen scope
        // whose cancellation strands queued rows in
        // Checking… forever.
        val sources = mainSource("ui/screens/SourcesScreen.kt")
        assertFalse(sources.contains("runSelfTestsBounded"))
        assertFalse(
            sources.contains("set(it.id, SourceStatus.Testing)")
        )
        assertEquals(
            6,
            Regex("launchSelfTests\\([\\s\\S]{0,120}?manual = false")
                .findAll(sources).count()
        )
        assertEquals(
            1,
            Regex("launchSelfTests\\([\\s\\S]{0,120}?manual = true")
                .findAll(sources).count()
        )

        // The batch itself: app-scoped, manual pre-sets
        // Testing + parallel, background sequential
        // paced with no pre-set, cancellation resets an
        // orphaned Testing.
        val health = mainSource("data/SourceHealth.kt")
        assertTrue(health.contains("SupervisorJob() + Dispatchers.IO"))
        assertTrue(health.contains("fun launchSelfTests("))
        assertTrue(health.contains("beginManualTesting(it.id)"))
        assertTrue(health.contains("resetTestingIfOrphaned"))
        val launch = health.substringAfter("fun launchSelfTests(")
        val manualBranch = launch.substringAfter("if (manual) {")
            .substringBefore("} else {")
        assertTrue(manualBranch.contains("async {"))
        val backgroundBranch = launch
            .substringAfter("for (source in distinct)")
        assertTrue(
            backgroundBranch.contains("manual = false")
        )
        assertFalse(
            backgroundBranch.contains("beginManualTesting")
        )

        // Manual Check all is parallel again, manual
        // only: no 1-wide semaphore on that road.
        val installed = mainSource(
            "ui/screens/InstalledSourcesScreen.kt"
        )
        assertTrue(installed.contains("launchSelfTests("))
        assertTrue(installed.contains("manual = true"))
        assertFalse(installed.contains("Semaphore(1)"))

        // Startup sweep: app-scoped background batch,
        // no sweep timeout cancelling queued sources.
        val main = source(
            "src/main/java/com/xanyme/app/MainActivity.kt"
        )
        assertTrue(main.contains("launchSelfTests("))
        assertFalse(main.contains("withTimeoutOrNull(90_000L)"))

        // Scan: total deadline + cancellable (patch6 P2).
        val pack = mainSource("data/SourcePackImport.kt")
        assertTrue(pack.contains("suspend fun listTvCandidates("))
        assertTrue(pack.contains("TV_SCAN_TOTAL_MS"))
        assertTrue(pack.contains("shouldContinue"))
        assertTrue(sources.contains("tvCandidatesJob?.cancel()"))
    }
    @Test
    fun patch1PageZoomContracts() {
        // One column formula at every scale: Installed
        // edges are du(78)+safeH both sides (shell start
        // du(78), end du(24)+du(54)); Manage/Repositories
        // state the same pad, never fixed reference dp.
        assertEquals(126f, tvPageColumnPadDp(1f, 48f), 0.001f)
        assertEquals(
            78f * 1.333f + 48f,
            tvPageColumnPadDp(1.333f, 48f), 0.001f
        )
        assertEquals(
            tvPageColumnPadDp(0.75f, 60f),
            24f * 0.75f + 54f * 0.75f + 60f, 0.001f
        )
        val sources = mainSource("ui/screens/SourcesScreen.kt")
        assertTrue(sources.contains("tvPageColumnPadDp("))
        assertFalse(sources.contains("126.dp"))
        assertTrue(sources.contains("remember(installed, repoByPkg, diskCodes)"))
        assertTrue(sources.contains("remember(visibleRepoSources)"))
        val repos = mainSource("ui/screens/RepositoriesScreen.kt")
        assertTrue(repos.contains("tvPageColumnPadDp("))
        assertFalse(repos.contains("horizontal = if (isTv) 64.dp"))
        val installed = mainSource(
            "ui/screens/InstalledSourcesScreen.kt"
        )
        assertTrue(installed.contains("du(54f)"))
        assertFalse(installed.contains("54.dp"))

        // No page scale/slide tokens; TV NavHost cuts.
        val motion = mainSource("ui/tv/TvMotion.kt")
        for (banned in listOf(
            "initialScale = 0.985f", "initialScale = 0.94f",
            "initialScale = 1.04f", "targetScale = 1.04f",
            "targetScale = 0.94f", "slideInHorizontally",
            "slideOutHorizontally"
        )) {
            assertFalse(banned, motion.contains(banned))
        }
        val main = mainSource("MainActivity.kt")
        // Patch D: the NavHost cut is unconditional now;
        // TV's fade rides the incoming wrapper, no rise.
        assertTrue(main.contains("{ EnterTransition.None }"))
        assertTrue(main.contains("{ ExitTransition.None }"))
        assertTrue(main.contains("TabStage("))
        // Blur source only while its bar/rail composes.
        assertTrue(main.contains("!isPlayer && !isDetails"))
        val shell = mainSource("ui/tv/TvShell.kt")
        assertTrue(shell.contains("isTabRoute"))

        // Entry motion: fade only, no rise/scale replay.
        val surface = mainSource("ui/tv/TvSurfaceMotion.kt")
        assertFalse(surface.contains("1.04f - 0.04f"))
        assertFalse(surface.contains("(1f - v) * 18.dp"))
        val home = mainSource("ui/screens/HomeScreen.kt")
        assertFalse(home.contains("artScale"))
        // Focus ring/shadow snap universally (row 343).
        val focus = mainSource("ui/tv/TvFocus.kt")
        assertFalse(
            focus.contains("TvMotion.enter(TvMotion.Duration.Focus)")
        )
        assertTrue(focus.contains("animationSpec = snap()"))
    }

    // 1.22.55 code-cleaning splits: a contract that read the
    // old big file now reads its split group together.
    private fun splitGroupText(file: File): String {
        val siblings = when (file.name) {
            "PlayerScreen.kt" -> listOf(
                "PlayerLogic.kt", "PlayerPanels.kt"
            )
            "SourcesScreen.kt" -> listOf(
                "SourcesHelpers.kt", "SourcesRows.kt"
            )
            "SettingsScreen.kt" -> listOf(
                "SettingsComponents.kt", "SettingsTv.kt"
            )
            "ExtensionLoader.kt" -> listOf(
                "LoadedExtensions.kt", "TwinSwitch.kt",
                "SourceRateGate.kt", "ExtensionBridge.kt"
            )
            else -> emptyList()
        }
        return siblings.joinToString("\n") { name ->
            File(file.parentFile, name)
                .takeIf { it.isFile }?.readText().orEmpty()
        }
    }

}
