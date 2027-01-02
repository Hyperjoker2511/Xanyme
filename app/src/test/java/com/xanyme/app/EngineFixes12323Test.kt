package com.xanyme.app

import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.noSubtitlePanelNote
import com.xanyme.app.ui.screens.subtitleBorrowRecipient
import com.xanyme.app.ui.screens.AudioIntent
import com.xanyme.app.ui.screens.MasterExpandResult
import com.xanyme.app.ui.screens.ServerSlot
import com.xanyme.app.ui.screens.ServerSlotKey
import com.xanyme.app.ui.screens.ServerSlotState
import com.xanyme.app.ui.screens.audioIntentForServerPick
import com.xanyme.app.ui.screens.manifestHeights
import com.xanyme.app.ui.screens.masterExpandIsDone
import com.xanyme.app.ui.screens.mergeServerSlots
import com.xanyme.app.ui.screens.plainTypedServerFailure
import com.xanyme.app.ui.screens.playerSettingsSectionsForGroup
import com.xanyme.app.ui.screens.rememberedOriginalApplies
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
            listOf(1080, 720, 0), renditions.map { it.height } // 1.23.33 factless kept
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
            "",
            p.stageFetchingServers("AniSnatch")
        )
        assertEquals(
            "",
            p.stageResolving("Nero Sub")
        )
        assertFalse(
            p.stageFetchingServers("AniSnatch")
                .contains("AniSnatch")
        )
        assertFalse(
            p.stageResolving("Nero Sub").contains("Nero")
        )
        // Loading is spinner ONLY + Back (1.23.27):
        // no Finding servers / title / Source text
        // on the loading screen at all.
        val player = src("ui/screens/PlayerScreen.kt")
        assertFalse(
            player.contains(
                "resolveStage == \"Finding servers…\""
            )
        )
        assertTrue(
            player.contains("spinner\n            // ONLY")
        )
        assertTrue(player.contains("cancelDrain("))
        assertTrue(
            src("ui/screens/PlayerPanels.kt")
                .contains("Load all servers")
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

    @Test fun diagnosticsFirstInAdvanced() {
        // Flat six groups (1.23.28): no Advanced group;
        // the legacy advanced door lands in More, and
        // inside More the ADVANCED header + diagnostics
        // rows come before every other More row.
        assertEquals(
            listOf(
                "skipnext", "sleep", "lock", "decoder",
                "external", "stats", "download"
            ),
            playerSettingsSectionsForGroup("more")
        )
        assertEquals(
            emptyList<String>(),
            playerSettingsSectionsForGroup("advanced")
        )
        val panels = src("ui/screens/PlayerPanels.kt")
        val moreAt = panels.indexOf("if (group == \"more\")")
        val headAt = panels.indexOf("\"ADVANCED\"", moreAt)
        val copyAt = panels.indexOf(
            "\"Copy playback report\"", moreAt
        )
        val diagAt = panels.indexOf(
            "\"View diagnostics\"", moreAt
        )
        val decoderAt = panels.indexOf(
            "label = \"Decoder\"", moreAt
        )
        assertTrue(moreAt >= 0)
        assertTrue(headAt in (moreAt + 1) until copyAt)
        assertTrue(copyAt < diagAt)
        assertTrue(diagAt < decoderAt)
        val player = src("ui/screens/PlayerScreen.kt")
        assertTrue(player.contains("onCopyLatestReport = {"))
        assertTrue(player.contains("onOpenDiagnostics = {"))
    }

    @Test fun explicitDubBeatsRememberedOriginal() {
        assertFalse(
            rememberedOriginalApplies(
                AudioIntent.ExplicitDub(revision = 1),
                rememberedOriginal = true,
                manualAudioLanguage = null
            )
        )
        assertTrue(
            rememberedOriginalApplies(
                AudioIntent.ExplicitSub(revision = 1),
                rememberedOriginal = true,
                manualAudioLanguage = null
            )
        )
        val intent = audioIntentForServerPick(
            explicitPick = true, effectiveType = "dub",
            revision = 7
        )
        assertTrue(intent is AudioIntent.ExplicitDub)
        assertEquals(7, intent.revision)
    }

    @Test fun manifestHeightsInclude720() {
        assertEquals(
            listOf(1080, 720, 480),
            manifestHeights(
                trackHeights = listOf(1080, 480),
                trackWidths = listOf(1920, 854),
                manifestHeights = listOf(1080, 720, 480)
            )
        )
        assertTrue(
            manifestHeights(
                listOf(1080), listOf(1280), emptyList()
            ).contains(720)
        )
    }

    @Test fun masterExpandSingleVariantRetries() {
        assertFalse(
            masterExpandIsDone(
                MasterExpandResult.RetryableFailure("x")
            )
        )
        assertTrue(
            masterExpandIsDone(
                MasterExpandResult.Expanded(
                    listOf(1080, 720, 360)
                )
            )
        )
    }

    @Test fun serverSlotMergeKeepsOrderInPlace() {
        fun slot(
            name: String, state: ServerSlotState
        ) = ServerSlot(
            ServerSlotKey(1L, "ep1", 0, name),
            name, state
        )
        val first = mergeServerSlots(
            emptyList(),
            listOf(
                slot("SnatchCDN", ServerSlotState.PENDING),
                slot("AniYT", ServerSlotState.PENDING),
                slot("Pika", ServerSlotState.PENDING)
            )
        )
        val second = mergeServerSlots(
            first,
            listOf(
                slot("AniYT", ServerSlotState.READY),
                slot("SnatchCDN", ServerSlotState.PENDING)
            )
        )
        assertEquals(
            listOf("SnatchCDN", "AniYT", "Pika"),
            second.map { it.displayTitle }
        )
        assertEquals(
            ServerSlotState.READY, second[1].state
        )
    }

    @Test fun typedFailureWordsNoSubstringGuess() {
        assertEquals(
            "Server asked us to wait",
            plainTypedServerFailure(
                "Server asked us to wait"
            )
        )
        // Typed short reason passes through as-is;
        // panel never re-guesses from substrings.
        assertEquals(
            "weird raw 403 text",
            plainTypedServerFailure("weird raw 403 text")
        )
        assertEquals(
            "Server asked us to wait",
            plainTypedServerFailure(null, httpStatus = 429)
        )
        val panels = src("ui/screens/PlayerPanels.kt")
        assertFalse(
            panels.contains("plainServerFailureReason(")
        )
    }

    @Test fun tapToLoadAndGhostContracts() {
        val player = src("ui/screens/PlayerScreen.kt")
        assertTrue(player.contains("peekBySlot") ||
            src("data/ExtensionBridge.kt")
                .contains("peekBySlot"))
        assertTrue(player.contains("panelOpenNow"))
        val panels = src("ui/screens/PlayerPanels.kt")
        // Ghost guard is now frozen snapshots (Quality
        // rows + Audio/Subtitles track rows on entry),
        // never a frozenAudioKeys set; server rows keep
        // their own lazy content type.
        assertFalse(panels.contains("frozenAudioKeys"))
        assertTrue(panels.contains("frozenQualitySnapshot("))
        assertTrue(panels.contains("var audioSnapshot"))
        assertTrue(panels.contains("var subtitleSnapshot"))
        assertTrue(
            panels.contains("contentType = { \"yt_server\" }")
        )
        // Pending rows stay tappable; Load all /
        // Stop is the manual details retry door
        // (1.23.30 auto fill supersedes tap-only).
        assertTrue(panels.contains("\"Tap to load\""))
        assertTrue(panels.contains("Load all servers"))
    }

    // 1.23.27: generic Sub (AniYT) is a borrowing
    // recipient; Soft needs proof, hard never, and the
    // no-subtitle note always names the next action.
    @Test fun genericSubRecipientAndActionableNote() {
        val aniYt = VideoLink(
            url = "https://cdn.example/aniyt.m3u8",
            quality = "AniYT Sub",
            subType = "sub"
        )
        assertTrue(subtitleBorrowRecipient(aniYt))
        val soft = aniYt.copy(
            quality = "Bird Soft sub", subType = "soft"
        )
        assertFalse(subtitleBorrowRecipient(soft))
        assertTrue(
            subtitleBorrowRecipient(soft, setOf(soft.url))
        )
        val hard = aniYt.copy(
            quality = "Bird Hard sub",
            subType = "hard",
            hardSubbed = true
        )
        assertFalse(
            subtitleBorrowRecipient(hard, setOf(hard.url))
        )
        assertEquals(
            "No subtitles on this server \u2014 open " +
                "Subtitles to pick a donor server, or " +
                "switch server in Quality.",
            noSubtitlePanelNote(false, "sub")
        )
        // Loaded donor is named with the exact next
        // tap (Subtitles), never a borrow dead end.
        assertEquals(
            "No subtitles on this server \u2014 tap " +
                "Subtitles to load from Yuki Soft sub.",
            noSubtitlePanelNote(
                false, "sub", donorLabel = "Yuki Soft sub"
            )
        )
    }

    // 1.23.30: fetchRemaining stays a no-op (the
    // player starts the details fill after the
    // first frame), no status writes onto
    // extension objects, bounded details fill.
    @Test fun fetchRemainingIsNoOpAndDetailsFillBounded() {
        val bridge = src("data/ExtensionBridge.kt")
        val start = bridge.indexOf("fun fetchRemaining(")
        val end = bridge.indexOf("data class LoadAllProgress", start)
        assertTrue(start >= 0 && end > start)
        val body = bridge.substring(start, end)
        // The no-op road starts no work at all.
        assertFalse(body.contains("launch"))
        assertFalse(body.contains("fetchHoster"))
        assertFalse(body.contains("async"))
        // Details fill exists, bounded via the
        // scheduler, stoppable through cancelDrain.
        assertTrue(bridge.contains("fun loadAllServers("))
        assertTrue(bridge.contains("DetailsScheduler("))
        assertTrue(bridge.contains("detailsOnly = true"))
        assertTrue(bridge.contains("fun cancelDrain("))
        assertTrue(bridge.contains("drainJob?.cancel()"))
        // Yielding to a manual tap never resumes.
        val yieldStart = bridge.indexOf(
            "fun yieldDrainsToManualTap()"
        )
        val yieldBody = bridge.substring(
            yieldStart, yieldStart + 400
        )
        assertFalse(yieldBody.contains("delay("))
        assertFalse(yieldBody.contains("fetchRemaining"))
    }

    @Test fun extensionObjectsNeverWrittenStatus() {
        val bridge = src("data/ExtensionBridge.kt")
        // Our failure state lives beside the object
        // (SlotLedger), never on hoster.status.
        assertFalse(
            bridge.contains(".status = Hoster.State")
        )
        assertFalse(
            bridge.contains("status = Hoster.State.ERROR")
        )
        assertTrue(bridge.contains("SlotLedger"))
        assertTrue(
            bridge.contains("fun serverSlotAccounting(")
        )
    }

    @Test fun manualTapNotRefusedBySourceWideBreaker() {
        val bridge = src("data/ExtensionBridge.kt")
        val start = bridge.indexOf(
            "suspend fun fetchPendingManual("
        )
        val end = bridge.indexOf(
            "fun noteManualPickUnusable(", start
        )
        assertTrue(start >= 0 && end > start)
        val body = bridge.substring(start, end)
        // Only the slot/host 429 wait gates the tap;
        // the source-wide manual breaker does not.
        assertTrue(body.contains("manualTapWaitSeconds"))
        assertFalse(
            body.contains("manualBreakerRemainingSeconds")
        )
        assertFalse(body.contains("SourceRateGate.run("))
    }
}
