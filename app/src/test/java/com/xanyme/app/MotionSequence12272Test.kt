package com.xanyme.app

import com.xanyme.app.ui.theme.CurtainRetarget
import com.xanyme.app.ui.theme.MotionPolicy
import com.xanyme.app.ui.theme.TabTransitionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * Fresh-review NOT READY sequences for 1.22.72: rapid-tap
 * orders driven through the pure policy exactly as
 * TabStage / the pill apply it, plus source traces for
 * the wiring that cannot run on the JVM (Back handler,
 * keyed slots, gate blocking, sheet/synopsis focus).
 */
class MotionSequence12272Test {

    private fun mainRoot(): File {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        return roots.firstOrNull { it.exists() } ?: roots[0]
    }

    private fun src(path: String): String =
        File(mainRoot(), path).readText()

    // ── Curtain sequence model (mirrors TabStage) ──────

    private val order = listOf(
        "home", "library", "history",
        "downloads", "installed", "settings"
    )

    private inner class Stage(var base: String) {
        var incoming: String? = null
        var target: String = base
        var reversing: Boolean = false
        var direction: Int = 1
        var progress: Float = 0f

        fun tap(route: String) {
            when (
                MotionPolicy.curtainRetarget(
                    base, incoming, route, progress,
                    currentTarget = target,
                    reversing = reversing
                )
            ) {
                CurtainRetarget.AlreadyTarget -> Unit
                CurtainRetarget.ReverseToBase -> {
                    target = base
                    reversing = true
                }
                CurtainRetarget.ResumeIncoming -> {
                    target = route
                    reversing = false
                }
                CurtainRetarget.SwapIncomingUnderClip -> {
                    if (incoming == null) progress = 0f
                    direction = MotionPolicy.curtainDirection(
                        direction, progress,
                        order.indexOf(base),
                        order.indexOf(route)
                    )
                    incoming = route
                    target = route
                    reversing = false
                }
            }
        }

        /** Driver runs to the end of its current heading. */
        fun settle() {
            if (reversing) {
                progress = 0f
            } else {
                incoming?.let { base = it }
                progress = 0f
            }
            incoming = null
            reversing = false
            target = base
        }
    }

    @Test
    fun reverseRetapResumesIncomingAndSettlesThere() {
        // P0: home -> library, tap home (reverse), tap
        // library again. Used to settle on home while the
        // pill showed library.
        val stage = Stage("home")
        stage.tap("library")
        stage.progress = 0.4f
        stage.tap("home")
        assertTrue(stage.reversing)
        assertEquals("home", stage.target)
        stage.progress = 0.25f
        stage.tap("library")
        assertFalse(stage.reversing)
        assertEquals("library", stage.target)
        assertEquals(0.25f, stage.progress, 0.0001f)
        stage.settle()
        assertEquals("library", stage.base)
    }

    @Test
    fun reverseToBaseSettlesOnBase() {
        val stage = Stage("library")
        stage.tap("settings")
        stage.progress = 0.6f
        stage.tap("library")
        stage.settle()
        assertEquals("library", stage.base)
        // And a fresh tap after settle starts clean:
        // home is LEFT of library, so direction must be
        // recomputed to -1, not leak the stale +1 from
        // the reversed settings switch. (History sits
        // right of library and would read +1 either way,
        // proving nothing.)
        stage.tap("home")
        assertEquals("home", stage.incoming)
        assertEquals(0f, stage.progress, 0.0001f)
        assertEquals(-1, stage.direction)
        stage.settle()
        assertEquals("home", stage.base)
    }

    @Test
    fun thirdTabLateSwapsUnderClipKeepingEdgeAndDirection() {
        // Base library, heading right to settings at 80%,
        // tap home (left of base): edge/direction/progress
        // must not teleport or flip.
        val stage = Stage("library")
        stage.tap("settings")
        assertEquals(1, stage.direction)
        stage.progress = 0.8f
        stage.tap("home")
        assertEquals("home", stage.incoming)
        assertEquals(1, stage.direction)
        assertEquals(0.8f, stage.progress, 0.0001f)
        stage.settle()
        assertEquals("home", stage.base)
    }

    @Test
    fun thirdTabDuringReverseSwapsAndSettles() {
        val stage = Stage("home")
        stage.tap("settings")
        stage.progress = 0.5f
        stage.tap("home")
        stage.progress = 0.3f
        stage.tap("downloads")
        assertFalse(stage.reversing)
        assertEquals("downloads", stage.target)
        assertEquals(0.3f, stage.progress, 0.0001f)
        stage.settle()
        assertEquals("downloads", stage.base)
    }

    @Test
    fun rapidTapStormEndsOnLastTap() {
        val stage = Stage("home")
        val taps = listOf(
            "library", "settings", "home", "settings",
            "history", "home", "installed", "home",
            "downloads"
        )
        for ((i, route) in taps.withIndex()) {
            stage.tap(route)
            // Partial travel between taps, both headings.
            stage.progress =
                (stage.progress + 0.17f).coerceAtMost(0.9f)
            assertEquals(
                "after tap $i ($route)",
                route, stage.target
            )
        }
        stage.settle()
        assertEquals("downloads", stage.base)
    }

    // ── Pill capture sequences ─────────────────────────

    private inner class Pill(var target: Int) {
        var from: List<Float> =
            List(6) { if (it == target) 1f else 0f }
        var clock: Float = 1f

        fun tap(index: Int) {
            from = MotionPolicy.pillCapture(from, target, clock)
            target = index
            clock = 0f
        }

        fun shares(): List<Float> =
            MotionPolicy.pillShares(from, target, clock)
    }

    @Test
    fun pillMorphsFromRestInsteadOfTeleporting() {
        // P0: capture at rest returned the destination.
        val pill = Pill(0)
        pill.tap(3)
        // Start of morph: still fully on home.
        assertEquals(1f, pill.shares()[0], 0.0001f)
        assertEquals(0f, pill.shares()[3], 0.0001f)
        pill.clock = 0.5f
        assertEquals(0.5f, pill.shares()[0], 0.0001f)
        assertEquals(0.5f, pill.shares()[3], 0.0001f)
        pill.clock = 1f
        assertEquals(1f, pill.shares()[3], 0.0001f)
    }

    @Test
    fun pillReverseAndThirdTapConserveShares() {
        val pill = Pill(0)
        pill.tap(5)
        pill.clock = 0.4f
        pill.tap(0) // reverse mid-flight
        assertEquals(0.6f, pill.shares()[0], 0.0001f)
        assertEquals(0.4f, pill.shares()[5], 0.0001f)
        pill.clock = 0.5f
        pill.tap(2) // third door
        for (clock in listOf(0f, 0.3f, 0.7f, 1f)) {
            pill.clock = clock
            assertTrue(abs(pill.shares().sum() - 1f) < 0.0001f)
            assertTrue(
                abs(
                    MotionPolicy.pillWeights(pill.shares())
                        .sum() - 7.3f
                ) < 0.0001f
            )
        }
        assertEquals(1f, pill.shares()[2], 0.0001f)
    }

    @Test
    fun pillToDrillAndBack() {
        val pill = Pill(1)
        pill.tap(-1) // drill showing, no door selected
        pill.clock = 1f
        assertTrue(pill.shares().all { it == 0f })
        pill.tap(1)
        assertEquals(0f, pill.shares()[1], 0.0001f)
        pill.clock = 1f
        assertEquals(1f, pill.shares()[1], 0.0001f)
    }

    // ── Phone Back ─────────────────────────────────────

    @Test
    fun phoneBackFromNonHomeTabGoesHome() {
        for (route in order) {
            assertEquals(
                route,
                route != "home",
                phoneTabBackGoesHome(
                    isTv = false, onTabs = true,
                    selectedTab = route
                )
            )
        }
        // Drills keep NavHost Back; TV keeps shell Back.
        assertFalse(
            phoneTabBackGoesHome(false, false, "library")
        )
        assertFalse(
            phoneTabBackGoesHome(true, true, "library")
        )
    }

    // ── Drill gate decisions ───────────────────────────

    @Test
    fun drillGateNeverDoublesStageOrPlayer() {
        val curtain = TabTransitionKind.Curtain
        val veil = TabTransitionKind.Veil
        val instant = TabTransitionKind.Instant
        // First composition never gated.
        assertEquals(
            instant,
            MotionPolicy.drillGateKind(curtain, null, "tabs")
        )
        // Stage -> drill and drill -> drill gated.
        assertEquals(
            curtain,
            MotionPolicy.drillGateKind(
                curtain, "tabs", "details/{id}"
            )
        )
        assertEquals(
            veil,
            MotionPolicy.drillGateKind(
                veil, "details/{id}", "details/{id}"
            )
        )
        assertEquals(
            veil,
            MotionPolicy.drillGateKind(
                veil, "search", "details/{id}"
            )
        )
        // Drill -> stage: stage carries it, no double veil.
        assertEquals(
            instant,
            MotionPolicy.drillGateKind(
                veil, "details/{id}", "tabs"
            )
        )
        // Player in/out always cuts.
        assertEquals(
            instant,
            MotionPolicy.drillGateKind(
                curtain, "details/{id}", "player/{id}/{episode}"
            )
        )
        assertEquals(
            instant,
            MotionPolicy.drillGateKind(
                curtain, "player/{id}/{episode}",
                "details/{id}"
            )
        )
    }

    // ── Wiring source traces ───────────────────────────

    @Test
    fun wiringTraces() {
        val main = src("MainActivity.kt")
        // Pill capture toward the PREVIOUS target, and the
        // phone Back handler is registered.
        assertTrue(
            main.contains(
                "MotionPolicy.pillCapture(\n" +
                    "                        pill.from, pill.target"
            )
        )
        assertTrue(main.contains("phoneTabBackGoesHome("))
        assertTrue(main.contains("BackHandler("))
        // Glass freeze pop removed.
        assertFalse(main.contains("frozen = tabKind"))
        // Per-slot TV inset; shell stands down on stage.
        assertTrue(main.contains("stageActive = onTabs"))
        assertTrue(main.contains("du(78f)"))
        val shell = src("ui/tv/TvShell.kt")
        assertTrue(shell.contains("!stageActive"))

        val stage = src("ui/components/TabStage.kt")
        // Keyed slots: settle does not remount incoming.
        assertTrue(stage.contains("key(route)"))
        // Key blocking during switches and drill gate.
        assertTrue(stage.contains("switchKeyBlock(blocked)"))
        assertTrue(stage.contains("fun DrillTransitionGate("))
        assertTrue(stage.contains("drillGateKind("))

        val motion = src("ui/theme/Motion.kt")
        // Sheet: Off starts arrived (scrim up), travel
        // blocks focus/semantics, full-height travel.
        assertTrue(
            motion.contains(
                "if (kind == TabTransitionKind.Instant) 1f else 0f"
            )
        )
        val sheet = motion.substringAfter("fun MotionBottomSheet")
        assertTrue(sheet.contains("clearAndSetSemantics"))
        // Focus entry refused while travelling, and focus
        // already inside drops when leaving starts.
        assertTrue(sheet.contains("FocusRequester.Cancel"))
        assertTrue(sheet.contains("dialogFocusManager.clearFocus()"))
        assertTrue(sheet.contains("else -> size.height"))

        val details = src("ui/screens/DetailsScreen.kt")
        // TV synopsis: reserved More slot, scrollable
        // focusable text, focus returns to More.
        assertTrue(details.contains("Modifier.height(28.dp)"))
        assertTrue(details.contains("canScrollForward"))
        assertTrue(details.contains("canScrollBackward"))
        assertTrue(details.contains("moreGate.claim(1_500L)"))
        assertTrue(details.contains("minLines = if (isTv) 3 else 1"))
    }
}
