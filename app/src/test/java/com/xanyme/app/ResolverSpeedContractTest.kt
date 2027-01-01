package com.xanyme.app

import com.xanyme.app.data.StreamWalkPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1.22.54 Patch 1 pure contracts: bounded health-
 * ordered failover, matcher fan-out caps, mirror
 * fallback deadline guard, drain rounds, manual
 * abandon lane, attempt timing shape. Source-text
 * contracts pin the roads that cannot run on JVM
 * (deadline cancellation, Seanime timeout, deferred
 * matcher, behind-playback drain).
 */
class ResolverSpeedContractTest {

    private val p = StreamWalkPolicy

    @Test
    fun failoverBoundedWellUnder120() {
        assertEquals(60_000L, p.RESOLVE_TOTAL_MANUAL_MS)
        assertTrue(p.RESOLVE_TOTAL_MANUAL_MS < 120_000L)
        // Picked keeps full manual room nested inside.
        assertTrue(
            p.TITLE_MATCH_MS + p.PLAYER_VIDEO_ATTEMPT_MS <
                p.RESOLVE_TOTAL_MANUAL_MS
        )
        assertEquals(3, p.FAILOVER_MAX_ALTERNATIVES)
        // Alternatives: short probe share only.
        assertTrue(p.FAILOVER_ALT_MATCH_MS <= 6_000L)
        assertTrue(p.FAILOVER_ALT_PROBE_MS <= 10_000L)
        assertTrue(
            p.FAILOVER_ALT_MATCH_MS +
                p.FAILOVER_ALT_PROBE_MS + 3_000L <
                p.PLAYER_VIDEO_ATTEMPT_MS / 2
        )
    }

    @Test
    fun failoverOrderPickLastWorkingHealth() {
        // Picked first even when unhealthy; then most
        // recent last-working; then health; never
        // package alphabet (input order is the only
        // tie-break).
        val order = p.failoverOrder(
            picked = listOf(false, false, true, false),
            lastSuccessAtMs = listOf(100L, 500L, 0L, 0L),
            healthRank = listOf(0, 2, 2, 0)
        )
        assertEquals(listOf(2, 1, 0, 3), order)
        // No pick: last-working beats health, health
        // beats unknown/failing.
        val auto = p.failoverOrder(
            picked = listOf(false, false, false),
            lastSuccessAtMs = listOf(0L, 0L, 900L),
            healthRank = listOf(2, 0, 2)
        )
        assertEquals(listOf(2, 1, 0), auto)
    }

    @Test
    fun matcherFanoutDeferredCaps() {
        assertEquals(3, p.MATCHER_FANOUT_CONCURRENCY)
        assertEquals(20_000L, p.MATCHER_FANOUT_TIMEOUT_MS)
    }

    @Test
    fun mirrorFallbackNeverDoublesSlowFailure() {
        // Fast failure, plenty deadline: replay allowed.
        assertTrue(p.mirrorFallbackAllowed(500L, 15_000L))
        // Slow failure burning past what remains: no.
        assertFalse(p.mirrorFallbackAllowed(12_000L, 5_000L))
        // Almost no deadline left: no.
        assertFalse(p.mirrorFallbackAllowed(100L, 2_000L))
        // No deadline known: only fast failures replay.
        assertTrue(p.mirrorFallbackAllowed(2_000L, null))
        assertFalse(p.mirrorFallbackAllowed(20_000L, null))
    }

    @Test
    fun drainRoundsContinuePastEight() {
        assertEquals(8, p.DRAIN_MAX_HOSTERS)
        assertEquals(60_000L, p.DRAIN_TOTAL_MS)
        // No round cap (1.23.18): rounds continue
        // until pending empty; pacing bounds stay.
        val bridge = sourceText(
            "src/main/java/com/xanyme/app/data/" +
                "ExtensionBridge.kt"
        )
        assertFalse(bridge.contains("DRAIN_MAX_ROUNDS"))
    }

    @Test
    fun manualAbandonLaneNeverRefusedByLingering() {
        // Finite manual abandoned cap (1.23.18):
        // strong tolerates 4 lingering, then refuses —
        // never unlimited pile-up.
        val cap = StreamWalkPolicy.AbandonCap()
        repeat(4) {
            assertTrue(cap.tryReserve(manual = true))
            cap.onAbandon(manual = true)
        }
        // First manual exempt (1.23.19), parallel bounded.
        assertTrue(cap.tryReserve(manual = true))
        assertFalse(cap.tryReserve(manual = true))
        // Background lane still bounded in its lane.
        val bg = StreamWalkPolicy.AbandonCap()
        assertTrue(bg.tryReserve(manual = false))
        assertTrue(bg.tryReserve(manual = false))
        bg.onAbandon(manual = false)
        bg.onAbandon(manual = false)
        assertFalse(bg.tryReserve(manual = false))
        assertTrue(bg.tryReserve(manual = true))
    }

    @Test
    fun attemptTimingLineShape() {
        assertEquals(
            "Gotaku | server Soft sub | 1234ms | ok 3 videos",
            p.attemptTimingLine(
                "Gotaku", "server Soft sub", 1234L,
                "ok 3 videos"
            )
        )
    }

    private fun sourceText(path: String): String {
        val candidates = listOf(
            File(path),
            File("app/$path"),
            File("../$path")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("missing $path")
        return file.readText() + splitGroupText(file)
    }

    @Test
    fun deadlineRoadCancelsHttpEveryClientShape() {
        val network = sourceText(
            "src/main/java/eu/kanade/tachiyomi/" +
                "network/NetworkHelper.kt"
        )
        assertTrue(network.contains("object RequestDeadline"))
        assertTrue(network.contains("call.cancel()"))
        // Shared + scoped roads both register/shrink.
        assertTrue(
            network.split("applyToChain").size >= 4
        )
        // Scoped fast path when no profile.
        assertTrue(network.contains("hasActiveProfile"))
        val loader = sourceText(
            "src/main/java/com/xanyme/app/data/" +
                "ExtensionLoader.kt"
        )
        assertTrue(loader.contains("RequestDeadline.begin"))
        assertTrue(loader.contains("RequestDeadline\n                .cancel(deadlineEntry)") ||
            loader.contains(".cancel(deadlineEntry)"))
    }

    @Test
    fun seanimeTimeoutIsRemainingBudgetNever75() {
        val source = sourceText(
            "src/main/java/com/xanyme/app/data/" +
                "SeanimeSource.kt"
        )
        assertFalse(source.contains("75, java.util"))
        assertTrue(source.contains("remainingMs(id)"))
        // Settings failure never cached empty/Default.
        assertFalse(
            source.contains(
                "settings().first\n            .ifEmpty"
            )
        )
        assertTrue(source.contains("warmSettings()"))
        val runtime = sourceText(
            "src/main/java/com/xanyme/app/data/" +
                "SeanimeRuntime.kt"
        )
        assertTrue(runtime.contains("SeanimeRunGate"))
        assertFalse(runtime.contains("Semaphore(2"))
    }

    @Test
    fun matcherDeferredAndDrainBehindPlayback() {
        val player = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerScreen.kt"
        )
        assertTrue(
            player.contains("refineSourceOptionsDeferred")
        )
        assertFalse(player.contains("withTimeoutOrNull(45_000L)"))
        assertTrue(player.contains("manualOpen = true"))
        // Panel close no longer cancels the drain.
        assertFalse(player.contains("cancelDrain("))
        val loader = sourceText(
            "src/main/java/com/xanyme/app/data/" +
                "ExtensionLoader.kt"
        )
        assertTrue(loader.contains("DRAIN_AUTO_DELAY_MS"))
        assertFalse(loader.contains("DRAIN_MAX_ROUNDS"))
        assertTrue(loader.contains("breakerManualTry"))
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
