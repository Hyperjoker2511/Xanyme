package com.xanyme.app

import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.ui.screens.STALL_THRESHOLD_MS
import com.xanyme.app.ui.screens.firstFrameWatchdogDue
import com.xanyme.app.ui.screens.prefetchDue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Patch B (final-week proof) playback optimization:
 * B1 shared 3.5s post-processing deadline + shared
 * playlist cache, B2 chosen server leads exact-name
 * with the Sub/Dub gate winning, B3 anime+episodes
 * carried in resolve success (no second episodes
 * fetch), B4 black-stream first-frame watchdog on
 * the existing 20s stall bar + Diagnostics timings,
 * B5 shared bandwidth meter, B6 prefetch waits for
 * the first buffer. Pure policy driven directly;
 * source contracts pin the wiring that cannot run
 * on JVM. Device proof still owed — nothing here
 * claims phone/TV behaviour.
 */
class PatchBPlaybackOptimizationTest {

    private val p = StreamWalkPolicy

    // ---- B1 ----

    @Test
    fun postProcessingOneSharedDeadline() {
        assertEquals(3_500L, p.POST_PROCESS_TOTAL_MS)
        // 3.5s from post-processing start…
        assertEquals(
            13_500L, p.postProcessDeadlineMs(10_000L, 99_000L)
        )
        // …or the candidate deadline when sooner.
        assertEquals(
            12_000L, p.postProcessDeadlineMs(10_000L, 12_000L)
        )
    }

    @Test
    fun noLegMintsItsOwnFreshBudget() {
        val bridge = sourceText(
            "src/main/java/com/xanyme/app/data/" +
                "ExtensionBridge.kt"
        )
        // The old serial shape is gone everywhere.
        assertFalse(
            bridge.contains(
                "System.currentTimeMillis() + 3_500L"
            )
        )
        assertTrue(bridge.contains("postProcessDeadlineMs("))
        // One shared playlist cache; expansion reads
        // through it instead of fetching the master
        // a second time.
        assertTrue(bridge.contains("playlistTextCache"))
        // Expansion reads through the shared cache
        // WITH its HTTP status, so a master-fetch 429
        // stops launching instead of vanishing.
        assertTrue(
            bridge.contains("fetchPlaylistOutcome(")
        )
        assertTrue(
            bridge.contains("fetched.httpStatus == 429")
        )
    }

    // ---- B2 ----

    @Test
    fun chosenServerExactWholeNameOnly() {
        assertEquals("yuki", p.serverNameKey("Yuki Sub 1080p"))
        assertEquals("yuki", p.serverNameKey("Yuki"))
        assertEquals(
            "server 1", p.serverNameKey("Server 1 Dub")
        )
        // Exact match leads.
        assertEquals(
            0,
            p.chosenServerRank(
                "Yuki Sub", "soft", "Yuki", "soft"
            )
        )
        // Substring never claims a longer name.
        assertEquals(
            1,
            p.chosenServerRank(
                "Yukihime Sub", "soft", "Yuki", "soft"
            )
        )
        // Copy index is part of the name.
        assertEquals(
            1,
            p.chosenServerRank(
                "Server 2 Dub", "dub", "Server 1", "dub"
            )
        )
        // No chosen server: no promotion.
        assertEquals(
            1,
            p.chosenServerRank("Yuki Sub", "soft", null, "soft")
        )
        assertEquals(
            1,
            p.chosenServerRank("Yuki Sub", "soft", "", "soft")
        )
    }

    @Test
    fun typeGateWinsOverChosenServer() {
        // Chosen Dub server, viewer on Sub side: never
        // promoted across the gate.
        assertEquals(
            1,
            p.chosenServerRank(
                "Yuki Dub", "dub", "Yuki", "soft"
            )
        )
        assertEquals(
            1,
            p.chosenServerRank(
                "Yuki Hard Sub", "hard", "Yuki", "dub"
            )
        )
        // Same side (hard<->soft is one side): leads.
        assertEquals(
            0,
            p.chosenServerRank(
                "Yuki Hard Sub", "hard", "Yuki", "soft"
            )
        )
        // Unstated type may lead; unstated preference
        // promotes (the walk gate still judges).
        assertEquals(
            0,
            p.chosenServerRank("Yuki", "", "Yuki", "dub")
        )
        assertEquals(
            0,
            p.chosenServerRank("Yuki Dub", "dub", "Yuki", null)
        )
    }

    @Test
    fun chosenServerWiredIntoWalk() {
        val bridge = sourceText(
            "src/main/java/com/xanyme/app/data/" +
                "ExtensionBridge.kt"
        )
        assertTrue(bridge.contains("preferredServer"))
        assertTrue(bridge.contains("chosenServerRank("))
        val logic = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerLogic.kt"
        )
        assertTrue(logic.contains("storedPlaybackIntent("))
        // The auto walk consults the rank in
        // orderHosters: chosen rank is the FIRST sort
        // key (ahead of selected/type/language), and
        // a lazy chosen server is exempt from the
        // lazy hold. No preferred-index grace remains.
        assertFalse(bridge.contains("fun isPreferredIndex"))
        assertTrue(bridge.contains("val chosenSeparates"))
        assertTrue(
            bridge.contains("chosenRanks[it.index]")
        )
        val orderAt = bridge.indexOf("private fun orderHosters(")
        val chosenAt = bridge.indexOf(
            "chosenRanks[it.index]", orderAt
        )
        val selectedAt = bridge.indexOf(
            "selectedRanks[it.index]", orderAt
        )
        assertTrue(orderAt >= 0)
        assertTrue(chosenAt in (orderAt + 1) until selectedAt)
        // ...but the manual pick road never does: the
        // pending pick extracts its named server
        // directly, never re-ranked or gate-blocked.
        val manualPick = bridge
            .substringAfter("suspend fun fetchPendingManual(")
            .substringBefore("suspend fun fetchNextPending(")
        assertFalse(manualPick.contains("chosenServerRank("))
    }

    // ---- B3 ----

    @Test
    fun resolveSuccessCarriesAnimeAndEpisodes() {
        val logic = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerLogic.kt"
        )
        assertTrue(logic.contains("anime = match.anime"))
        assertTrue(logic.contains("episodes = match.episodes"))
        val player = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerScreen.kt"
        )
        // The second match/episodes fetch after a
        // successful session resolve is deleted.
        assertFalse(
            player.contains(
                "TitleMatcher.match(src, m, db)"
            )
        )
        assertTrue(player.contains("episodes = out.episodes"))
    }

    // ---- B4 ----

    @Test
    fun firstFrameWatchdogSameStallBar() {
        assertEquals(20_000L, STALL_THRESHOLD_MS)
        // 1.23.22: nothing advancing (still buffering,
        // no picture) walks at the policy's 10s.
        assertFalse(
            firstFrameWatchdogDue(
                9_999L, false, false, advancing = false
            )
        )
        assertTrue(
            firstFrameWatchdogDue(
                10_000L, false, false, advancing = false
            )
        )
        // Advancing playback (audio/position moving,
        // picture black) keeps the 20s bar — never
        // cut at 10s.
        assertFalse(
            firstFrameWatchdogDue(
                10_000L, false, false, advancing = true
            )
        )
        assertFalse(
            firstFrameWatchdogDue(
                19_999L, false, false, advancing = true
            )
        )
        assertTrue(
            firstFrameWatchdogDue(
                20_000L, false, false, advancing = true
            )
        )
        // Rendered frame clears it at any wait.
        assertFalse(
            firstFrameWatchdogDue(60_000L, true, false)
        )
        // Fires once per prepare.
        assertFalse(
            firstFrameWatchdogDue(60_000L, false, true)
        )
    }

    @Test
    fun firstFrameWiringAndDiagnostics() {
        val player = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerScreen.kt"
        )
        assertTrue(
            player.contains("override fun onRenderedFirstFrame()")
        )
        assertTrue(player.contains("prepare->first-frame "))
        assertTrue(player.contains("buffering \${bufferingMs}ms"))
        // 1.23.28 watchdog owns the black-picture
        // road: first frame stamps the watchdog, and
        // its actions (decoder fallback keeping the
        // clock, then failover) drive handleStall.
        assertTrue(
            player.contains(
                "watchdogState = watchdogState.onFirstFrame("
            )
        )
        assertTrue(player.contains("watchdogState.evaluate("))
        assertTrue(
            player.contains(
                "WatchdogAction.TRY_DECODER_FALLBACK_KEEP_CLOCK"
            )
        )
        assertTrue(
            player.contains(
                "WatchdogAction.FAILOVER_NEXT_SERVER"
            )
        )
        assertTrue(
            player.contains(
                "WatchdogAction.CANCEL_RESOLVE_AND_FAILOVER"
            )
        )
        assertTrue(
            player.contains(
                "handleStall(blackStream = !firstFrameRendered)"
            )
        )
        assertFalse(
            player.contains("handleStall(blackStream = true)")
        )
    }

    // ---- B5 ----

    @Test
    fun sharedBandwidthMeter() {
        val player = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerScreen.kt"
        )
        assertTrue(player.contains("setBandwidthMeter("))
        assertTrue(
            player.contains("getSingletonInstance(")
        )
    }

    // ---- B6 ----

    @Test
    fun prefetchWaitsFirstBufferHalfwayFallback() {
        val min = 60_000L
        // Opening seconds, thin buffer: wait.
        assertFalse(prefetchDue(2_000L, 24 * min, 10_000L))
        // First buffer filled (30s ahead): go.
        assertTrue(prefetchDue(2_000L, 24 * min, 32_000L))
        // Short episode fully buffered: go early.
        assertTrue(prefetchDue(1_000L, 20_000L, 20_000L))
        // Short episode, buffer never 30s ahead:
        // halfway fallback.
        assertFalse(prefetchDue(9_000L, 20_000L, 15_000L))
        assertTrue(prefetchDue(10_000L, 20_000L, 15_000L))
        // Unknown duration: buffered-ahead leg only.
        assertFalse(prefetchDue(5_000L, 0L, 20_000L))
        assertTrue(prefetchDue(5_000L, 0L, 35_000L))
    }

    @Test
    fun prefetchGateWired() {
        // 1.23.28: NO next-episode prefetch/background
        // loading at all (tap-to-load rule). The pure
        // prefetchDue gate above stays unit-tested, but
        // PlayerScreen must never wire or launch it:
        // no gate call, no launched flag set, and the
        // next-episode loader is never invoked behind
        // playback.
        val player = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerScreen.kt"
        )
        assertFalse(player.contains("prefetchDue("))
        assertFalse(
            player.contains("prefetchLaunched = true")
        )
        assertFalse(player.contains("nextLoader?.invoke"))
        assertFalse(player.contains("nextLoader()"))
        assertFalse(player.contains("nextLoader?.let"))
    }

    private fun sourceText(path: String): String {
        val candidates = listOf(
            File(path),
            File("app/$path"),
            File("../$path")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("missing $path")
        return file.readText()
    }
}
