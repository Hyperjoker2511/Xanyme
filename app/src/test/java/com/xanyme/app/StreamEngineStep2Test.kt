package com.xanyme.app

import com.xanyme.app.data.StreamEngine
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.canonicalLanguageName
import com.xanyme.app.ui.screens.rankLinkIndices
import com.xanyme.app.ui.screens.toLinks
import eu.kanade.tachiyomi.animesource.model.TimeStamp
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamEngineStep2Test {

    @Test fun evidenceOneWriterEach() {
        val e = StreamEngine.StreamEvidence()
            .write(StreamEngine.EvidenceKind.SOURCE_FACT, "SUB HD-1")
            .write(StreamEngine.EvidenceKind.APP_GUESS, "soft")
            .write(StreamEngine.EvidenceKind.APP_GUESS, "hard")
            .write(StreamEngine.EvidenceKind.SOURCE_FACT, "DUB")
        assertEquals("SUB HD-1", e.sourceFact)
        assertEquals("soft", e.appGuess)
        assertFalse(e.isProven())
        val proven = e.write(
            StreamEngine.EvidenceKind.PLAYBACK_PROOF, "played"
        )
        assertTrue(proven.isProven())
        assertEquals("played", proven.display())
    }

    @Test fun lockedQualityUnionNeverShrinks() {
        val rows = listOf("a", "b")
        val locked = StreamEngine.LockedQualitySection(rows) { it }
        val after = locked.onLaterDiscovery(
            listOf("b", "a", "c"), mapOf("a" to "proven", "c" to "new")
        )
        assertEquals(listOf("a", "b", "c"), after)
        assertEquals(3, locked.rowCount)
        assertEquals("proven", locked.badgeFor("a"))
        assertEquals("new", locked.badgeFor("c"))
        assertEquals(
            listOf("a", "b", "c"),
            locked.onLaterDiscovery(listOf("a"), emptyMap())
        )
        locked.reopen(listOf("d"))
        assertEquals(listOf("a", "b", "c", "d"), locked.current())
    }

    @Test fun oneDeadlineClock() {
        var now = 1_000L
        val clock = StreamEngine.DeadlineClock(60_000L, now) { now }
        assertEquals(18_000L, clock.hosterCapMs(0))
        assertEquals(15_000L, clock.hosterCapMs(1))
        now += 8_000L
        assertTrue(clock.stillLoading())
        now += 55_000L
        assertTrue(clock.expired())
        assertEquals(0L, clock.legMs(10_000L))
    }

    @Test fun hedgeGuardsAnd429() {
        val ok = StreamEngine.HedgeInput(
            manual = true, concurrent = 1, sameSide = true,
            independentHosts = true, recent429 = false,
            serialFallback = false
        )
        assertTrue(StreamEngine.canHedge(ok))
        assertFalse(StreamEngine.canHedge(ok.copy(manual = false)))
        assertFalse(StreamEngine.canHedge(ok.copy(concurrent = 2)))
        assertFalse(StreamEngine.canHedge(ok.copy(sameSide = false)))
        assertFalse(StreamEngine.canHedge(ok.copy(independentHosts = false)))
        assertFalse(StreamEngine.canHedge(ok.copy(recent429 = true)))
        assertFalse(StreamEngine.canHedge(ok.copy(serialFallback = true)))
        assertEquals(
            "cancel-hedge+breaker+stop",
            StreamEngine.hedgeAction(StreamEngine.HedgeEvent.RATE_LIMITED)
        )
    }

    @Test fun honestLanguages() {
        assertEquals("Hindi", canonicalLanguageName("HI"))
        assertEquals("Hindi", canonicalLanguageName("hi-IN"))
        val englishHi = StreamEngine.classifyLanguage("English HI")
        assertEquals("English", englishHi.language)
        assertTrue(englishHi.hearingImpaired)
        assertEquals("Malayalam", canonicalLanguageName("ml"))
        assertEquals("Kannada", canonicalLanguageName("Kannada Dub"))
        assertEquals("Bengali", canonicalLanguageName("bn"))
        assertEquals("Marathi", canonicalLanguageName("mar"))
        assertEquals("Punjabi", canonicalLanguageName("Punjabi"))
        // Unknown words invent nothing.
        assertNull(canonicalLanguageName("VidStreaming"))
        assertNull(canonicalLanguageName("xyz"))
        assertEquals(
            "VidStreaming",
            StreamEngine.classifyLanguage("VidStreaming").rawLabel
        )
    }

    @Test fun metadataSurvivesToLinkAndHardKeepsFiles() {
        val video = Video(
            videoUrl = "https://cdn.example/v.m3u8",
            videoTitle = "Hard sub 1080p",
            resolution = 1080,
            bitrate = 5_000_000,
            preferred = true,
            subtitleTracks = listOf(
                Track("https://cdn.example/en.vtt", "English")
            ),
            audioTracks = listOf(
                Track("https://cdn.example/ja.m4a", "Japanese")
            ),
            timestamps = listOf(TimeStamp(0.0, 90.0, "Opening"))
        )
        val link = listOf(video).toLinks(null, "hard").links.single()
        assertTrue(link.preferred)
        assertEquals(5_000_000, link.bitrate)
        assertEquals(1, link.timestamps.size)
        assertEquals("Opening", link.timestamps[0].name)
        // Real subtitle file not discarded by hard title.
        assertEquals(1, link.subtitleUrls.size)
        assertEquals(1, link.audioUrls.size)
    }

    @Test fun preferredAndPriorityRank() {
        val plain = VideoLink(
            url = "https://a.example/1", quality = "Hard sub 1080p",
            subType = "hard", hardSubbed = true, resolution = 1080
        )
        val preferred = plain.copy(
            url = "https://b.example/1", preferred = true
        )
        val dub = plain.copy(
            url = "https://c.example/1", quality = "Dub 1080p",
            subType = "dub", hardSubbed = false
        )
        val ranked = rankLinkIndices(
            listOf(plain, preferred, dub), null, "hard"
        )
        assertEquals(1, ranked.first())
        val dubFirst = rankLinkIndices(
            listOf(plain, dub), null, "hard",
            priorityOrder = listOf("dub", "hard", "soft")
        )
        assertEquals(1, dubFirst.first())
    }

    @Test fun borrowedHeaderAllowlist() {
        val out = StreamEngine.borrowedHeaders(
            mapOf(
                "Referer" to "https://donor.example/",
                "Cookie" to "secret",
                "Authorization" to "Bearer x",
                "Accept-Language" to "en",
                "referer" to "https://donor2.example/"
            )
        )
        assertEquals(2, out.size)
        assertFalse(out.keys.any { it.equals("Cookie", true) })
        assertFalse(out.keys.any { it.equals("Authorization", true) })
    }

    @Test fun trackSelectionAndSide() {
        val tracks = listOf("Japanese", "Hindi", "English")
        assertEquals(
            1, StreamEngine.selectAudioIndex(tracks, "Hindi") { it }
        )
        assertEquals(
            0, StreamEngine.selectAudioIndex(tracks, "Tamil") { it }
        )
        assertEquals(
            StreamEngine.SideDecision.KEEP_SIDE_OFFER_CHOICE,
            StreamEngine.sideDecision("dub", setOf("sub"))
        )
        assertTrue(StreamEngine.qualityIntentAllowed("dub", "dub"))
        assertFalse(StreamEngine.qualityIntentAllowed("dub", "hard"))
    }

    @Test fun priorityRoundTrip() {
        val order = listOf("dub", "hard", "soft")
        assertEquals(
            order,
            StreamEngine.decodePriority(
                StreamEngine.encodePriority(order)
            )
        )
        assertEquals(
            StreamEngine.DEFAULT_PRIORITY,
            StreamEngine.decodePriority("garbage")
        )
        assertEquals(
            listOf("soft", "hard", "dub"),
            StreamEngine.movePriority(
                StreamEngine.DEFAULT_PRIORITY, 1, -1
            )
        )
    }

    @Test fun serverNameOnceAndCleanLoading() {
        val rows = listOf(
            StreamEngine.QualityPanelRow("1080p", server = "Vid"),
            StreamEngine.QualityPanelRow("720p", server = "Vid"),
            StreamEngine.QualityPanelRow("1080p", server = "Bird")
        )
        val out = StreamEngine.serverNameOnce(rows)
        assertEquals("Vid", out[0].server)
        assertEquals("", out[1].server)
        assertEquals("Bird", out[2].server)
        assertEquals("", StreamEngine.loadingLabel(1_000L))
        assertEquals(
            "Still loading…", StreamEngine.loadingLabel(9_000L)
        )
    }
}
