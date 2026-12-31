package com.xanyme.app

import com.xanyme.app.data.Diagnostics
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.StreamWalkPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * All-qualities master expansion + failed-server
 * classification + fast-start legs (1.23.21 proof):
 * a 1080p-labelled master still declares its other
 * heights, rows play master+pin (never a bare
 * variant), Auto is its own row, a 429 stops and
 * never earns Unlock, never-asked servers read
 * ours/not-tried, and grace/drain/watchdog numbers
 * hold their shape. Pure policy + source contract;
 * no network, no device.
 */
class MasterQualityFailurePolicyTest {

    private val p = StreamWalkPolicy

    private fun bridgeSrc(): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() }
            ?: roots[0]
        return File(
            root, "data/ExtensionBridge.kt"
        ).readText()
    }

    private val master = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Japanese",URI="audio.m3u8"
        #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="English",URI="subs.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
        360/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
        1080/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720
        720/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=4000000,RESOLUTION=1920x1080
        1080/low.m3u8
    """.trimIndent()

    @Test fun masterDeclaresEveryHeightBestFirst() {
        val renditions = p.parseMasterRenditions(master)
        assertEquals(
            listOf(1080, 720, 360),
            renditions.map { it.height }
        )
        // Highest bandwidth wins per height.
        assertEquals(5_000_000L, renditions[0].bandwidth)
        // Separate audio/subtitle renditions do not
        // refuse the parse: master+pin keeps them.
        val rows = p.masterQualityRows(renditions)
        assertEquals(
            listOf(1080, 720, 360, null),
            rows.map { it.height }
        )
        assertTrue(rows.last().isAuto)
        assertFalse(rows.first().isAuto)
    }

    @Test fun variantAndSingleHeightMakeNoRows() {
        val variant = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.0,
            seg1.ts
        """.trimIndent()
        assertTrue(p.parseMasterRenditions(variant).isEmpty())
        assertTrue(
            p.masterQualityRows(
                p.parseMasterRenditions(variant)
            ).isEmpty()
        )
        val single = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
            1080/index.m3u8
        """.trimIndent()
        assertEquals(
            1, p.parseMasterRenditions(single).size
        )
        // No new choice: stated row stands as given.
        assertTrue(
            p.masterQualityRows(
                p.parseMasterRenditions(single)
            ).isEmpty()
        )
        assertTrue(p.parseMasterRenditions("").isEmpty())
        assertTrue(
            p.parseMasterRenditions("<html>no</html>")
                .isEmpty()
        )
    }

    @Test fun expansionHasNoLabelGateAndPlaysMaster() {
        val src = bridgeSrc()
        val expand = src.substringAfter(
            "private fun expandAutoMaster("
        )
        // The AniSnatch refusal is gone: no stated-
        // resolution gate, no 1080p-title gate.
        assertFalse(
            expand.contains("video.resolution != null")
        )
        // Rows copy the stated video (master URL,
        // headers, tracks, internalData verbatim) —
        // no bare variant URL is ever written.
        assertFalse(expand.contains("videoUrl ="))
        assertTrue(src.contains("fun expandKnownMasters("))
        assertTrue(src.contains("fun masterPinFor("))
        // Dedupe key carries the height, so master+pin
        // rows sharing one URL never collapse.
        assertTrue(src.contains("\"|h:\""))
        // A playlist-fetch 429 is seen, not swallowed.
        assertTrue(
            src.contains("fetched.httpStatus == 429")
        )
    }

    @Test fun neverAskedReadsOursNotTried() {
        val pending = p.classifyFailedServer(
            "", asked = false
        )
        assertEquals(
            StreamWalkPolicy.ServerFault.OURS, pending.fault
        )
        assertTrue(pending.neverAsked)
        assertTrue(pending.retryable)
        assertEquals("Not tried yet", pending.shortReason)
        listOf(
            "AbandonCapRefusal: earlier calls inside " +
                "this source are still running",
            "skipped — its server domain already failed",
            "not auto-tried — different Sub/Dub side",
            "3 more servers not tried in time"
        ).forEach { detail ->
            val verdict = p.classifyFailedServer(detail)
            assertEquals(detail, StreamWalkPolicy.ServerFault.OURS,
                verdict.fault)
            assertTrue(detail, verdict.neverAsked)
        }
        val row = ExtensionBridge.PendingServerRow(
            name = "Megaplay", failed = false
        )
        assertTrue(row.neverAsked)
        assertEquals("Not tried yet", row.shortReason)
    }

    @Test fun serverFaultsReadServer() {
        val gone = p.classifyFailedServer("HTTP error 404")
        assertEquals(StreamWalkPolicy.ServerFault.SERVER, gone.fault)
        assertEquals(404, gone.httpStatus)
        assertFalse(gone.retryable)
        val gone410 = p.classifyFailedServer(
            "", httpStatus = 410
        )
        assertEquals(StreamWalkPolicy.ServerFault.SERVER, gone410.fault)
        val five = p.classifyFailedServer("HTTP 503")
        assertEquals(StreamWalkPolicy.ServerFault.SERVER, five.fault)
        assertTrue(five.retryable)
        val noVideos = p.classifyFailedServer(
            "Server Megaplay gave no videos"
        )
        assertEquals(StreamWalkPolicy.ServerFault.SERVER, noVideos.fault)
        assertEquals(
            "No videos from server", noVideos.shortReason
        )
        val manifest = p.classifyFailedServer(
            "manifest error: invalid playlist"
        )
        assertEquals(StreamWalkPolicy.ServerFault.SERVER, manifest.fault)
    }

    @Test fun oursFaultsReadOurs() {
        val shape = p.classifyFailedServer(
            "unusable link shape (blob)"
        )
        assertEquals(StreamWalkPolicy.ServerFault.OURS, shape.fault)
        assertFalse(shape.retryable)
        // 403 without proven headers: ours-ish.
        val refused = p.classifyFailedServer(
            "HTTP error 403", headersStated = false
        )
        assertEquals(StreamWalkPolicy.ServerFault.OURS, refused.fault)
        assertFalse(refused.unlockAllowed)
        val unknown = p.classifyFailedServer(
            "HTTP error 403"
        )
        assertEquals(StreamWalkPolicy.ServerFault.OURS, unknown.fault)
        // 403 with correct headers: the server refused.
        val correct = p.classifyFailedServer(
            "HTTP error 403", headersStated = true
        )
        assertEquals(StreamWalkPolicy.ServerFault.SERVER, correct.fault)
        assertTrue(correct.unlockAllowed)
        val check = p.classifyFailedServer(
            "HTTP 403 cf-mitigated: challenge"
        )
        assertEquals(StreamWalkPolicy.ServerFault.SERVER, check.fault)
        assertTrue(check.unlockAllowed)
    }

    @Test fun rateLimitWaitsNeverUnlocks() {
        listOf(
            "HTTP error 429",
            "429 Too Many Requests",
            // Even beside challenge words, 429 wins.
            "HTTP 429 cf-mitigated: challenge"
        ).forEach { detail ->
            val verdict = p.classifyFailedServer(detail)
            assertEquals(detail, StreamWalkPolicy.ServerFault.SERVER,
                verdict.fault)
            assertEquals(
                detail, "Rate-limited — wait",
                verdict.shortReason
            )
            assertFalse(detail, verdict.retryable)
            assertFalse(detail, verdict.unlockAllowed)
            assertFalse(detail, verdict.neverAsked)
        }
    }

    @Test fun droppedRowCarriesVerdict() {
        val dropped = ExtensionBridge.DroppedHoster(
            hosterName = "Megaplay",
            detail = "HTTP error 404"
        )
        assertEquals(StreamWalkPolicy.ServerFault.SERVER, dropped.fault)
        assertEquals(404, dropped.httpStatus)
        assertFalse(dropped.retryable)
        assertTrue(
            dropped.shortReason.split(" ").size <= 5
        )
    }

    @Test fun graceFastUnlessChosen() {
        assertEquals(300L, p.graceMs(false))
        assertEquals(1_200L, p.graceMs(true))
        assertEquals(300L, p.collectMs(false))
        assertEquals(800L, p.collectMs(true))
    }

    @Test fun drainWaitsForFirstFrameOrFallback() {
        // No signal, early: hold off the buffer.
        assertFalse(
            p.drainAutoStartDue(8_000L, false, 0L, false)
        )
        // First frame + buffered media: go early.
        assertTrue(
            p.drainAutoStartDue(
                4_000L, true, 6_000L, false
            )
        )
        // First frame but thin buffer: still hold.
        assertFalse(
            p.drainAutoStartDue(
                4_000L, true, 1_000L, false
            )
        )
        // No signal ever: longer fallback releases.
        assertTrue(
            p.drainAutoStartDue(
                p.DRAIN_AUTO_DELAY_MS, false, 0L, false
            )
        )
        // The viewer's hand always wins.
        assertTrue(
            p.drainAutoStartDue(0L, false, 0L, true)
        )
    }

    @Test fun watchdogAndPostProcessShape() {
        assertEquals(10_000L, p.FIRST_FRAME_WATCHDOG_MS)
        assertFalse(p.firstFrameWatchdogDue(9_999L, false))
        assertTrue(p.firstFrameWatchdogDue(10_000L, false))
        assertFalse(p.firstFrameWatchdogDue(20_000L, true))
        // Subtitled representative: defer to drain.
        assertTrue(
            p.postProcessDeferrable(
                "soft", true, false, false
            )
        )
        // Soft with no subtitles: recovery stays.
        assertFalse(
            p.postProcessDeferrable(
                "soft", false, false, false
            )
        )
        // Hard/dub need no subtitle recovery.
        assertTrue(
            p.postProcessDeferrable(
                "hard", false, false, false
            )
        )
        assertTrue(
            p.postProcessDeferrable(
                "dub", false, false, false
            )
        )
        // Separate-audio playlist: strip check stays.
        assertFalse(
            p.postProcessDeferrable(
                "hard", true, true, false
            )
        )
        // The drain itself never defers.
        assertFalse(
            p.postProcessDeferrable(
                "hard", true, false, true
            )
        )
    }

    @Test fun attemptRecordNamesEveryLeg() {
        val record = Diagnostics.AttemptRecord(7L, 1_000L)
        record.mark("tap", 1_000L)
        record.mark("list", 3_000L)
        record.mark("extract", 9_000L)
        record.mark("first-frame", 17_000L)
        record.serverLabel = "Megaplay"
        record.height = 1080
        val line = record.line()
        assertTrue(line.contains("tap=0ms"))
        assertTrue(line.contains("list=2000ms"))
        assertTrue(line.contains("extract=8000ms"))
        assertTrue(line.contains("resolve=-"))
        assertTrue(line.contains("first-frame=16000ms"))
        assertTrue(line.contains("server=Megaplay"))
        assertTrue(line.contains("height=1080"))
        assertTrue(line.contains("drain=false"))
        // First mark of a stage wins.
        record.mark("list", 99_000L)
        assertEquals(2_000L, record.offsetOf("list"))
    }
}
