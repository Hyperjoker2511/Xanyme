package com.xanyme.app

import com.xanyme.app.data.StreamWalkPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Engine fixes after the 1.23.23 proof: master
 * variants without RESOLUTION keep a bitrate row
 * (never an invented height), attribute spacing /
 * quoting parses, the audio key claims only on a
 * supported selection, a repeat tap on the busy
 * pending row is a no-op, the phone seek bar shows
 * buffered-ahead with tick markers, loading stage
 * words stay plain and nameless, and episode rows
 * reserve height against async AniZip data.
 * Pure policy + source contract; no network.
 */
class EngineFixes12323Test {

    private val p = StreamWalkPolicy

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() }
            ?: roots[0]
        return File(root, path).readText()
    }

    @Test fun bandwidthOnlyVariantKeepsBitrateRow() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
            1080/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000
            mid/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            360/index.m3u8
        """.trimIndent()
        val renditions = p.parseMasterRenditions(master)
        assertEquals(3, renditions.size)
        // Heights first best-first, then the
        // bandwidth-only row — never dropped, never
        // dressed as an invented 720p.
        assertEquals(
            listOf("1080p", "360p", "2.5 Mbps"),
            renditions.map { it.label }
        )
        assertTrue(renditions.last().height < 0)
        val rows = p.masterQualityRows(renditions)
        assertEquals(
            listOf("1080p", "360p", "2.5 Mbps", "Auto"),
            rows.map { it.label }
        )
        assertEquals(2_500_000L, rows[2].bandwidth)
        assertFalse(rows.any { it.height == 720 })
    }

    @Test fun allBandwidthMasterExpandsByBitrate() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5000000
            high/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000
            mid/index.m3u8
        """.trimIndent()
        val renditions = p.parseMasterRenditions(master)
        assertEquals(
            listOf("5 Mbps", "2.5 Mbps", "800 kbps"),
            renditions.map { it.label }
        )
        // Distinct pin identities per bitrate, so
        // downstream height-keyed rows never collapse
        // two bitrate choices into one.
        assertEquals(
            3, renditions.map { it.height }.distinct().size
        )
        assertEquals(
            listOf("5 Mbps", "2.5 Mbps", "800 kbps", "Auto"),
            p.masterQualityRows(renditions).map { it.label }
        )
    }

    @Test fun spacedQuotedAttributesParse() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF: BANDWIDTH = "2500000" , CODECS="avc1.640028,mp4a.40.2" , RESOLUTION = "1280 x 720"
            720/index.m3u8
            #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=900000,BANDWIDTH = '5000000',RESOLUTION='1920x1080'
            1080/index.m3u8
            #EXT-X-STREAM-INF:CODECS="avc1.42,mp4a.40"
            mystery/index.m3u8
        """.trimIndent()
        val renditions = p.parseMasterRenditions(master)
        // Spaced/quoted attrs parse; BANDWIDTH wins
        // over AVERAGE-BANDWIDTH; a variant stating
        // neither height nor bandwidth makes no row.
        assertEquals(
            listOf(1080, 720), renditions.map { it.height }
        )
        assertEquals(5_000_000L, renditions[0].bandwidth)
        assertEquals(2_500_000L, renditions[1].bandwidth)
    }

    @Test fun singleBandwidthRenditionMakesNoRows() {
        val single = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=2500000
            only/index.m3u8
        """.trimIndent()
        assertEquals(
            1, p.parseMasterRenditions(single).size
        )
        assertTrue(
            p.masterQualityRows(
                p.parseMasterRenditions(single)
            ).isEmpty()
        )
        assertEquals(
            "Quality not stated", p.masterBitrateLabel(0L)
        )
    }

    @Test fun stageWordsPlainAndNameless() {
        assertEquals(
            "Finding servers…",
            p.stageFetchingServers("AniSnatch")
        )
        assertEquals(
            "Loading server…",
            p.stageResolving("Nero Sub")
        )
        assertFalse(
            p.stageFetchingServers("AniSnatch")
                .contains("AniSnatch")
        )
        assertFalse(
            p.stageResolving("Nero Sub").contains("Nero")
        )
        // Player shows stage words by exact allowlist
        // only — no producer can leak a name there.
        val player = src("ui/screens/PlayerScreen.kt")
        assertTrue(
            player.contains(
                "resolveStage == \"Finding servers…\""
            )
        )
        assertTrue(
            player.contains(
                "resolveStage == \"Loading server…\""
            )
        )
    }

    @Test fun audioKeyClaimsOnlyOnSupportedSelection() {
        val player = src("ui/screens/PlayerScreen.kt")
        // No early claim on the first Tracks update.
        assertFalse(
            player.contains(
                "appliedAudioKey = audioKey\n" +
                    "                    val audioGroups"
            )
        )
        assertTrue(player.contains("if (supportedSelected &&"))
        assertTrue(
            player.contains("appliedAudioKey = audioKey")
        )
        // Nothing-supported-selected pins first
        // supported even for a merged separate file,
        // gated behind override/re-prepare this pass.
        assertTrue(player.contains("!supportedSelected &&"))
        assertTrue(player.contains("!audioOverrideApplied &&"))
        assertTrue(player.contains("!audioRepreparing"))
        assertFalse(
            player.contains(
                "selectedAudio.isEmpty() &&\n" +
                    "                        audioPick < 0"
            )
        )
        assertTrue(
            player.contains("That audio didn't load")
        )
    }

    @Test fun repeatTapOnBusyPendingRowIsNoOp() {
        val player = src("ui/screens/PlayerScreen.kt")
        assertTrue(player.contains("pendingPickIdentity =="))
        assertTrue(
            player.contains(
                "pendingPickJob?.isActive == true"
            )
        )
        // Supersede for a different server stands.
        assertTrue(player.contains("pendingPickJob?.cancel()"))
        assertTrue(
            player.contains("val pickGeneration = ++sourceGeneration")
        )
    }

    @Test fun phoneSeekBufferedAndTickMarkers() {
        val player = src("ui/screens/PlayerScreen.kt")
        assertTrue(player.contains("val bufferedFraction"))
        assertTrue(
            player.contains("alpha = 0.45f")
        )
        // Markers are ticks: reduced height/alpha,
        // never the full-height 85% segment.
        assertTrue(player.contains("val tickH"))
        assertFalse(
            player.contains(
                "SemanticColors.Info.copy(alpha = 0.85f)"
            )
        )
        assertFalse(
            player.contains(
                "SemanticColors.Warning.copy(alpha = 0.85f)"
            )
        )
    }

    @Test fun episodeRowsReserveMinHeight() {
        val details = src("ui/screens/DetailsScreen.kt")
        val row = details.substringAfter(
            "internal fun DetailsEpisodeRow("
        )
        // Both the unavailable and available rows
        // reserve height against async AniZip data.
        assertTrue(
            row.split(".heightIn(").size - 1 >= 2
        )
        assertTrue(row.contains("118.dp"))
    }
}
