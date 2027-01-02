package com.xanyme.app

import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.ui.screens.PLAYER_SETTINGS_GROUPS
import com.xanyme.app.ui.screens.PlannedServerQuality
import com.xanyme.app.ui.screens.PlaybackWatchdogState
import com.xanyme.app.ui.screens.ServerLinkQuality
import com.xanyme.app.ui.screens.ServerQualityAction
import com.xanyme.app.ui.screens.ServerVariantQuality
import com.xanyme.app.ui.screens.WatchdogAction
import com.xanyme.app.ui.screens.dedupeSlotIndices
import com.xanyme.app.ui.screens.onePlayingMarker
import com.xanyme.app.ui.screens.oneTickIndex
import com.xanyme.app.ui.screens.planServerQualities
import com.xanyme.app.ui.screens.playerSettingsGroupForDoor
import com.xanyme.app.ui.screens.subtitleTickOwner
import org.junit.Assert.assertTrue
import com.xanyme.app.ui.screens.heightFromWidth
import com.xanyme.app.ui.screens.volumePercent
import org.junit.Assert.assertEquals
import org.junit.Test

class Gemini12328Test {
    @Test fun watchdogResolveDeadline() {
        val st = PlaybackWatchdogState().onResolveStart(0L, true)
        assertEquals(WatchdogAction.NONE,
            st.evaluate(19_000L, true, true, 0L, false, false).second)
        assertEquals(WatchdogAction.CANCEL_RESOLVE_AND_FAILOVER,
            st.evaluate(20_000L, true, true, 0L, false, false).second)
    }
    @Test fun watchdogDeferDoesNotConsume() {
        // RESOLVING (1.23.29): generic defer and
        // !playWhenReady never hold a resolve open;
        // only an explicit user pause defers.
        val st = PlaybackWatchdogState().onResolveStart(0L, true)
        assertEquals(WatchdogAction.CANCEL_RESOLVE_AND_FAILOVER,
            st.evaluate(99_000L, false, true, 0L, true, true).second)
        assertEquals(WatchdogAction.NONE,
            st.evaluate(99_000L, false, true, 0L, true, true,
                explicitUserPaused = true).second)
    }
    @Test fun watchdogAutoDeadline20() {
        val st = PlaybackWatchdogState().onResolveStart(0L, false)
        assertEquals(WatchdogAction.NONE,
            st.evaluate(19_000L, false, true, 0L, true, false).second)
        assertEquals(WatchdogAction.CANCEL_RESOLVE_AND_FAILOVER,
            st.evaluate(20_000L, false, true, 0L, true, false).second)
    }
    @Test fun gearSevenSourceUnderQuality() {
        assertEquals(7, PLAYER_SETTINGS_GROUPS.size)
        assertEquals("quality", PLAYER_SETTINGS_GROUPS[0].first)
        assertEquals("source", PLAYER_SETTINGS_GROUPS[1].first)
        assertEquals(null, playerSettingsGroupForDoor("source"))
    }
    @Test fun oneTickOwners() {
        fun row(key: String, sel: Boolean, play: Boolean) =
            PlannedServerQuality(key, key, 720,
                ServerQualityAction.LINK, 0, sel, play)
        val marked = onePlayingMarker(listOf(
            row("a", true, false), row("b", true, true),
            row("c", false, true)))
        assertEquals(1, marked.count { it.selected || it.playing })
        assertTrue(marked[1].selected && marked[1].playing)
        assertEquals(1, oneTickIndex(
            listOf(true, true, false), listOf(false, true, true)))
        assertEquals(-1, oneTickIndex(listOf(false, false)))
        assertEquals("auto", subtitleTickOwner("auto", false, 2))
        assertEquals("option:2", subtitleTickOwner("auto", true, 2))
        assertEquals("off", subtitleTickOwner("off", true, 2))
    }
    @Test fun slotDedupeReadyFailedPendingTwins() {
        val (pending, dropped) = dedupeSlotIndices(
            readySlotIds = listOf("ready1"),
            pending = listOf(
                "ready1" to false,   // ready wins: hidden
                "slotA" to false,    // pending twin
                "slotA" to true,     // failed beats pending
                "slotB" to false,    // distinct twin kept
                "" to false          // slotless kept
            ),
            droppedSlotIds = listOf("ready1", "slotA", "slotC", "")
        )
        assertEquals(listOf(2, 3, 4), pending)
        assertEquals(listOf(2, 3), dropped)
    }
    @Test fun qualityHeightsDedupeRealAutoOnly() {
        val planned = planServerQualities(
            links = listOf(
                ServerLinkQuality(1080, 0, true),
                ServerLinkQuality(1080, 1, false),
                ServerLinkQuality(720, 2, false),
                ServerLinkQuality(360, 3, false)
            ),
            variants = emptyList()
        )
        assertEquals(listOf(1080, 720, 360),
            planned.map { it.height })
        assertTrue(planned.none { it.label.contains("Auto") })
        assertEquals(listOf("link:0:1080:", "link:2:720:", "link:3:360:"),
            planned.map { it.key })
        val adaptive = planServerQualities(
            links = listOf(
                ServerLinkQuality(null, 0, true, isMasterAuto = true)
            ),
            variants = listOf(
                ServerVariantQuality(1080, false, false),
                ServerVariantQuality(720, false, false)
            )
        )
        assertTrue(adaptive.any { it.label.contains("Auto") })
        val single = planServerQualities(
            links = listOf(
                ServerLinkQuality(null, 0, true, isMasterAuto = true)
            ),
            variants = listOf(
                ServerVariantQuality(720, false, false)
            )
        )
        assertTrue(single.any { it.label.contains("Auto") }) // 1.23.37 master Auto beside single height
    }
    @Test fun budgetsShortenedManualFullJoinFree() {
        val p = StreamWalkPolicy
        assertEquals(8_000L, p.HOSTER_LIST_MS)
        assertEquals(12_000L, p.FIRST_CANDIDATE_MS)
        assertEquals(10_000L, p.LATER_CANDIDATE_MS)
        assertEquals(20_000L, p.WALK_EXTENDED_MS)
        assertEquals(15_000L, p.MANUAL_PENDING_MS)
        assertEquals(20_000L, p.MANUAL_PENDING_TOTAL_MS)
        // Load-all join (<=5s) not charged to the tap.
        assertEquals(
            p.manualPendingOwnBudgetMs(0L),
            p.manualPendingOwnBudgetMs(5_000L, 5_000L)
        )
        assertEquals(p.WALK_EXTENDED_MS, p.BRIDGE_MANUAL_MS)
        assertEquals(p.BRIDGE_MANUAL_MS, p.PLAYER_VIDEO_ATTEMPT_MS)
    }
    @Test fun watchdogBlackPictureDecoderThenFailover() {
        var st = PlaybackWatchdogState().onPrepare(0L, "a")
        st = st.evaluate(5_000L, true, false, 4_000L, false, false).first
        val (st2, act) = st.evaluate(10_500L, true, false, 9_000L, false, false)
        assertEquals(WatchdogAction.TRY_DECODER_FALLBACK_KEEP_CLOCK, act)
        assertEquals(WatchdogAction.FAILOVER_NEXT_SERVER,
            st2.evaluate(15_500L, true, false, 14_000L, false, false).second)
    }
    @Test fun watchdogSameLinkPreservesClock() {
        val st = PlaybackWatchdogState().onPrepare(0L, "a")
        assertEquals(0L, st.onPrepare(8_000L, "a").phaseStartedAtMs)
    }
    @Test fun widthHeights() {
        assertEquals(2160, heightFromWidth(3840))
        assertEquals(1080, heightFromWidth(1920))
        assertEquals(720, heightFromWidth(1280))
        assertEquals(480, heightFromWidth(854))
        assertEquals(360, heightFromWidth(640))
        assertEquals(0, heightFromWidth(1000))
    }
    @Test fun volumePercentStaleBoost() {
        assertEquals(50, volumePercent(0.5f, 600))
        assertEquals(100, volumePercent(1f, 0))
    }
}
