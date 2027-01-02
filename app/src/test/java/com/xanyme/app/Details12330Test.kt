package com.xanyme.app

import com.xanyme.app.data.Diagnostics
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.ui.screens.ServerLinkQuality
import com.xanyme.app.ui.screens.ServerQualityAction
import com.xanyme.app.ui.screens.ServerVariantQuality
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.StreamEngine
import com.xanyme.app.ui.screens.QualityPanelSnapshot
import com.xanyme.app.ui.screens.appendQualitySnapshot
import com.xanyme.app.ui.screens.serverQualitiesClaimant
import com.xanyme.app.ui.screens.snapshotTickConsumed
import com.xanyme.app.ui.screens.ServerListSlot
import com.xanyme.app.ui.screens.ServerTabBlock
import com.xanyme.app.ui.screens.orderServerSlots
import com.xanyme.app.ui.screens.planServerQualities
import com.xanyme.app.ui.screens.plainTapFailureReason
import com.xanyme.app.ui.screens.serverExtensionIndex
import com.xanyme.app.ui.screens.tapFailureOutcome
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.23.30: details-only background fill (bounded,
 *  per-host 1, 429 stop, buffering pause), full
 *  stated qualities, honest failover wording. */
class Details12330Test {

    @Test fun detailsConcurrencyByTier() {
        assertEquals(
            1, StreamWalkPolicy
                .detailsConcurrency(weak = true, powerful = false)
        )
        assertEquals(
            2, StreamWalkPolicy
                .detailsConcurrency(weak = false, powerful = false)
        )
        assertEquals(
            3, StreamWalkPolicy
                .detailsConcurrency(weak = false, powerful = true)
        )
        // Weak wins even if powerful also claimed.
        assertEquals(
            1, StreamWalkPolicy
                .detailsConcurrency(weak = true, powerful = true)
        )
        assertEquals(
            3, StreamWalkPolicy.SAME_SOURCE_FAILOVER_MAX
        )
    }

    @Test fun schedulerCapPerHostAndOrder() {
        val scheduler = StreamWalkPolicy.DetailsScheduler(
            listOf(
                "a" to "host1", "b" to "host1",
                "c" to "host2", "d" to "host3",
                "a" to "host9", "" to "host4"
            ),
            cap = 2
        )
        assertEquals(4, scheduler.total)
        // Cap 2, per-host 1: a + c launch, b waits
        // for host1 even though it is listed second.
        assertEquals("a", scheduler.tryAcquire())
        assertEquals("c", scheduler.tryAcquire())
        assertNull(scheduler.tryAcquire())
        scheduler.release("a", rateLimited = false)
        assertEquals("b", scheduler.tryAcquire())
        assertNull(scheduler.tryAcquire())
        scheduler.release("c", rateLimited = false)
        assertEquals("d", scheduler.tryAcquire())
        assertEquals(4, scheduler.attempted)
        assertFalse(scheduler.isDone())
        scheduler.release("b", rateLimited = false)
        scheduler.release("d", rateLimited = false)
        assertTrue(scheduler.isDone())
    }

    @Test fun schedulerPauseAnd429StopAll() {
        val scheduler = StreamWalkPolicy.DetailsScheduler(
            listOf(
                "a" to "h1", "b" to "h2", "c" to "h3"
            ),
            cap = 3
        )
        scheduler.paused = true
        assertNull(scheduler.tryAcquire())
        scheduler.paused = false
        assertEquals("a", scheduler.tryAcquire())
        // 429 stops every further launch; the slot
        // already in flight still releases.
        scheduler.release("a", rateLimited = true)
        assertTrue(scheduler.stopped)
        assertTrue(scheduler.rateLimited)
        assertNull(scheduler.tryAcquire())
        assertEquals(0, scheduler.remaining())
        assertTrue(scheduler.isDone())

        val cancelled = StreamWalkPolicy.DetailsScheduler(
            listOf("x" to "h1", "y" to "h2"), cap = 2
        )
        assertEquals("x", cancelled.tryAcquire())
        cancelled.cancel()
        assertNull(cancelled.tryAcquire())
        cancelled.release("x", rateLimited = false)
        assertTrue(cancelled.isDone())
    }

    @Test fun failoverLinesNameTriedSkippedWhy() {
        val attempts = listOf(
            Diagnostics.FailoverAttempt(
                "Koto", tried = true, "didn't answer"
            ),
            Diagnostics.FailoverAttempt(
                "Yuki", tried = false,
                "rate-limited — stopped"
            ),
            Diagnostics.FailoverAttempt(
                "Other sources", tried = true,
                "AnimeX — Loading videos: " +
                    "No playable videos came back"
            )
        )
        assertEquals(
            listOf(
                "Tried Koto — didn't answer",
                "Skipped Yuki — rate-limited — stopped",
                "Tried Other sources — AnimeX — " +
                    "Loading videos: No playable " +
                    "videos came back"
            ),
            Diagnostics.failoverLines(attempts)
        )
        val headline =
            Diagnostics.failoverHeadline(attempts)
        assertTrue(headline.contains("Tried Koto"))
        assertTrue(headline.contains("Skipped Yuki"))
        assertFalse(headline.contains("Source problem"))
        assertEquals(
            "Nothing else was left to try " +
                "for this episode.",
            Diagnostics.failoverHeadline(emptyList())
        )
    }

    @Test fun verdictNeverGeneric() {
        // Failover report: verdict names the first
        // tried server and its real reason.
        assertEquals(
            "Tried Koto — didn't answer",
            Diagnostics.plainVerdict(
                "Playing the stream",
                "Tried Koto — didn't answer  •  " +
                    "Skipped Yuki — rate-limited",
                "Tried Koto — didn't answer\n" +
                    "Skipped Yuki — rate-limited"
            )
        )
        // Unknown failure: the real summary line,
        // never the old generic catch-all.
        assertEquals(
            "Extractor returned an empty page",
            Diagnostics.plainVerdict(
                "Loading videos",
                "Extractor returned an empty page", ""
            )
        )
        assertEquals(
            "Failed while Loading videos — " +
                "details below",
            Diagnostics.plainVerdict(
                "Loading videos", "", ""
            )
        )
        assertFalse(
            Diagnostics.plainVerdict(
                "catalog", "something odd", ""
            ).contains("Source problem")
        )
        // Specific classes still win.
        assertEquals(
            "Rate limited — wait, not Unlock",
            Diagnostics.plainVerdict(
                "catalog", "HTTP 429", ""
            )
        )
        assertTrue(
            Diagnostics.plainVerdict(
                "Loading videos",
                "Unable to resolve host example",
                ""
            ).contains("DNS")
        )
    }

    @Test fun statedQualitiesFullDedupeNoFakeAuto() {
        val planned = planServerQualities(
            links = listOf(
                ServerLinkQuality(1080, 0, false)
            ),
            variants = listOf(
                ServerVariantQuality(
                    1080, false, false,
                    detail = "5 Mbps",
                    slotId = "slot1",
                    title = "Server 1080p"
                ),
                ServerVariantQuality(
                    720, false, false,
                    detail = "2 Mbps",
                    slotId = "slot1",
                    title = "Server 720p"
                ),
                ServerVariantQuality(
                    480, false, false,
                    slotId = "slot1",
                    title = "Server 480p"
                ),
                ServerVariantQuality(
                    360, false, false,
                    slotId = "slot1",
                    title = "Server 360p"
                ),
                ServerVariantQuality(
                    240, false, false,
                    slotId = "slot1",
                    title = "Server 240p"
                ),
                ServerVariantQuality(
                    144, false, false,
                    slotId = "slot1",
                    title = "Server 144p"
                )
            )
        )
        assertEquals(
            listOf(1080, 1080, 720, 480, 360, 240, 144) // 1.23.33 distinct kept,
            planned.map { it.height }
        )
        // No fake Auto from stated variants.
        assertTrue(
            planned.none { it.label.contains("Auto") }
        )
        // Playable 1080 link beats the stated 1080;
        // the rest resolve on tap as stated rows.
        assertEquals(
            ServerQualityAction.LINK,
            planned.first { it.height == 1080 }.action
        )
        val stated720 =
            planned.first { it.height == 720 }
        assertEquals(
            ServerQualityAction.STATED_VARIANT,
            stated720.action
        )
        assertEquals("slot1", stated720.slotId)
        assertEquals("Server 720p", stated720.title)
        assertTrue(
            (stated720.detail ?: "").contains("2 Mbps")
        )
        // Exactly one tick owner at most.
        assertTrue(
            planned.count { it.selected || it.playing } <= 1
        )
    }

    @Test fun fixedSlotsExtensionOrderFailedAtEnd() {
        fun ready(name: String, idx: Int, fb: Int) =
            ServerListSlot.Ready(
                block = ServerTabBlock(
                    key = name,
                    slotId = "slot:idx:$idx|fp:x",
                    sectionHeader = "", group = "",
                    server = name, language = "",
                    rows = emptyList()
                ),
                key = "server:slot:slot:idx:$idx|fp:x",
                extensionIndex = idx,
                fallbackIndex = fb
            )
        fun pending(
            name: String, idx: Int, failed: Boolean,
            fb: Int
        ) = ServerListSlot.Pending(
            row = ExtensionBridge.PendingServerRow(
                name = name, failed = failed,
                slotId = "slot:idx:$idx|fp:x",
                hosterIndex = idx
            ),
            key = "server:slot:slot:idx:$idx|fp:x",
            extensionIndex = idx,
            fallbackIndex = fb
        )
        // Arrival/state order is shuffled; the list
        // settles in extension order, failed last,
        // each slot keeping its key in every state.
        val ordered = orderServerSlots(
            listOf(
                pending("C", 2, false, 0),
                ready("A", 0, 1),
                ServerListSlot.Dropped(
                    name = "B",
                    slotId = "slot:idx:1|fp:x",
                    droppedIndex = 0,
                    key = "server:slot:slot:idx:1|fp:x",
                    extensionIndex = 1,
                    fallbackIndex = 2
                ),
                pending("D", 3, true, 3),
                ready("E", 4, 4)
            )
        )
        assertEquals(
            listOf(0, 2, 4, 1, 3),
            ordered.map { it.extensionIndex }
        )
        assertEquals(
            listOf(false, false, false, true, true),
            ordered.map { it.failed }
        )
        // Extension index parses from composite
        // identities; unstated stays -1.
        assertEquals(
            7,
            serverExtensionIndex(
                "sub|koto|slot:idx:7|fp:ab"
            )
        )
        assertEquals(-1, serverExtensionIndex(""))
        assertEquals(
            5, serverExtensionIndex("", hosterIndex = 5)
        )
    }

    @Test fun everyTapPlaysOrPlainReason() {
        // The named causes stay distinct.
        assertTrue(
            plainTapFailureReason("HTTP 429")
                .contains("Rate-limited (429)")
        )
        assertTrue(
            plainTapFailureReason("", httpStatus = 429)
                .contains("wait")
        )
        assertTrue(
            plainTapFailureReason("HTTP 403 blocked")
                .contains("Server blocked us")
        )
        assertTrue(
            plainTapFailureReason("unusable link shape")
                .contains("Our link handling failed")
        )
        assertTrue(
            plainTapFailureReason("SocketTimeout")
                .contains("took too long")
        )
        assertTrue(
            plainTapFailureReason("gave no playable video")
                .contains("no playable video")
        )
        assertTrue(
            plainTapFailureReason("wasn't tried in time")
                .contains("didn't get to try")
        )
        // Blank/technical never reaches the viewer
        // as-is, and the outcome always names the
        // tapped server — no silent revert.
        val outcome = tapFailureOutcome(
            "Koto", "java.lang.NullPointerException http"
        )
        assertTrue(outcome.startsWith("Koto — "))
        assertFalse(outcome.contains("Exception"))
        assertTrue(
            tapFailureOutcome("", "")
                .startsWith("That server — ")
        )
    }

    @Test fun failoverVerdictNamesBeforeGeneric() {
        val verdict = Diagnostics.plainVerdict(
            "Playing the stream",
            "Tried Koto — no playable video " +
                "• Skipped Yuki — rate-limited (429)",
            ""
        )
        assertTrue(verdict.contains("Koto"))
        assertFalse(verdict.contains("Source problem"))
        assertFalse(
            verdict == "No playable server answered"
        )
    }

    @Test fun fixedSlotAndNoSilentRevertWiring() {
        fun src(path: String): String {
            val f = File(path)
            return if (f.exists()) f.readText()
            else File(
                path.removePrefix("app/")
            ).readText()
        }
        val panels = src(
            "app/src/main/java/com/xanyme/app/ui/" +
                "screens/PlayerPanels.kt"
        )
        val screen = src(
            "app/src/main/java/com/xanyme/app/ui/" +
                "screens/PlayerScreen.kt"
        )
        // One fixed-slot list, qualities grouped
        // inside the server, outcome visible on
        // both Quality pages.
        assertTrue(panels.contains("orderServerSlots("))
        assertTrue(panels.contains("listedSlots"))
        assertEquals(
            2,
            panels.split("quality:pick-outcome").size - 1
        )
        // Playing only on the tapped link's first
        // frame; error/stall name the reason.
        assertTrue(screen.contains("manualPickUrl"))
        assertTrue(screen.contains("tapFailureOutcome("))
        assertTrue(
            screen.contains("didn't play — switched")
        )
    }

    @Test fun snapshotSlotUpdatesInPlaceFailFill() {
        fun pending(
            name: String, slot: String, failed: Boolean
        ) = ExtensionBridge.PendingServerRow(
            name = name, failed = failed, slotId = slot
        )
        val shown = QualityPanelSnapshot(
            rows = emptyList(),
            pending = listOf(
                pending("A", "slot1", false),
                pending("B", "slot2", false)
            ),
            droppedNames = listOf("C"),
            droppedSlotIds = listOf("slot3"),
            droppedReasons = mapOf("C" to "old")
        )
        // A fails: same place, failed content and
        // fresh reason; its dropped twin is not a
        // second row beside the failed pending row.
        val failed = appendQualitySnapshot(
            shown,
            shown.copy(
                pending = listOf(
                    pending("A", "slot1", true),
                    pending("B", "slot2", false)
                ),
                droppedNames = listOf("A", "C"),
                droppedSlotIds = listOf("slot1", "slot3"),
                droppedReasons = mapOf(
                    "A" to "didn't answer",
                    "C" to "new reason"
                )
            )
        )
        assertEquals(
            listOf("slot1", "slot2"),
            failed.pending.map { it.slotId }
        )
        assertTrue(failed.pending[0].failed)
        assertFalse(failed.pending[1].failed)
        assertEquals(listOf("C"), failed.droppedNames)
        assertEquals(
            "new reason", failed.droppedReasons["C"]
        )
        // A fills: pending twin leaves, ready row
        // carries the slot; unrelated dropped C
        // (absent from fresh) is never ghost-deleted.
        val readyRow = StreamEngine.QualityPanelRow(
            label = "A 1080p", server = "A",
            resolution = 1080, linkIndex = 0,
            slotId = "slot1"
        )
        val filled = appendQualitySnapshot(
            failed,
            QualityPanelSnapshot(
                rows = listOf(readyRow),
                pending = listOf(
                    pending("B", "slot2", false)
                ),
                droppedNames = emptyList(),
                droppedSlotIds = emptyList(),
                droppedReasons = emptyMap()
            )
        )
        assertEquals(
            listOf("slot2"),
            filled.pending.map { it.slotId }
        )
        assertEquals(listOf(readyRow), filled.rows)
        assertEquals(listOf("C"), filled.droppedNames)
        // Scroll-deferred tick: not consumed while
        // scrolling, consumed on idle / entry.
        assertFalse(snapshotTickConsumed(false, false))
        assertTrue(snapshotTickConsumed(true, false))
        assertTrue(snapshotTickConsumed(false, true))
    }

    @Test fun bandwidthStatedAndTvClaimant() {
        val planned = planServerQualities(
            links = listOf(
                ServerLinkQuality(1080, 0, false)
            ),
            variants = listOf(
                ServerVariantQuality(
                    0, false, false,
                    slotId = "slot1", title = "",
                    bitrate = 2_000_000
                ),
                ServerVariantQuality(
                    0, false, false,
                    slotId = "slot1", title = "",
                    bitrate = 800_000
                )
            )
        )
        // Bandwidth-only stated variants show by
        // bitrate, selectable as stated rows, after
        // height rows, no fake Auto/Default.
        assertEquals(
            listOf("1080p", "2 Mbps", "800 kbps"),
            planned.map { it.label }
        )
        val bw = planned[1]
        assertEquals(
            ServerQualityAction.STATED_VARIANT,
            bw.action
        )
        assertEquals(2_000_000, bw.bitrate)
        assertNull(bw.height)
        assertEquals("bw:2000000", bw.key)
        // TV qualities claimant is a real row even
        // with nothing selected/playing.
        assertEquals(
            "srvq:block:h:1080",
            serverQualitiesClaimant("block", planned)
        )
        val selected = planServerQualities(
            links = emptyList(),
            variants = listOf(
                ServerVariantQuality(720, true, false),
                ServerVariantQuality(480, false, false)
            )
        )
        assertEquals(
            "srvq:block:h:720",
            serverQualitiesClaimant("block", selected)
        )
    }

    @Test fun gateFixWiring() {
        fun src(path: String): String {
            val f = File(path)
            return if (f.exists()) f.readText()
            else File(
                path.removePrefix("app/")
            ).readText()
        }
        val bridge = src(
            "app/src/main/java/com/xanyme/app/data/" +
                "ExtensionBridge.kt"
        )
        val screen = src(
            "app/src/main/java/com/xanyme/app/ui/" +
                "screens/PlayerScreen.kt"
        )
        val panels = src(
            "app/src/main/java/com/xanyme/app/ui/" +
                "screens/PlayerPanels.kt"
        )
        // P1-2 final note on every fill exit.
        assertTrue(bridge.contains("noteFinalProgress()"))
        assertTrue(bridge.contains("abnormalStop"))
        // P1-3 auto excludes failed, manual includes.
        assertTrue(
            bridge.contains("includeFailedServers")
        )
        assertTrue(
            screen.contains(
                "includeFailedServers = !auto"
            )
        )
        // P1-4 CAS retry, no burned auto identity;
        // failed taps re-arm via the effect tick.
        assertTrue(
            bridge.contains("ALREADY_RUNNING")
        )
        assertTrue(screen.contains("attemptLoadAll("))
        assertTrue(
            screen.contains("detailsAutoRearmTick")
        )
        assertTrue(
            screen.contains("rearmDetailsAutoFill()")
        )
        // P1-1 scroll tick + dropped dedupe keys.
        assertTrue(
            panels.contains("snapshotTickConsumed(")
        )
        // P2 stated busy/generation, initialized
        // usable variant, leave-cancel latest road.
        assertTrue(screen.contains("statedVariantBusy"))
        assertTrue(
            screen.contains(
                "statedVariantGeneration"
            )
        )
        assertFalse(
            bridge.contains(
                "if (match.video.initialized) " +
                    "return null"
            )
        )
        assertTrue(screen.contains("stopLoadAllNow"))
        assertTrue(
            panels.contains("serverQualitiesClaimant(")
        )
    }
}
