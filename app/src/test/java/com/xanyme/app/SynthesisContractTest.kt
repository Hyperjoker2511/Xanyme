package com.xanyme.app

import com.xanyme.app.data.CaptureSeed
import com.xanyme.app.data.LearnedCapture
import com.xanyme.app.data.LearnedCapturePhase
import com.xanyme.app.data.LearnedLeg
import com.xanyme.app.data.LearnedProfile
import com.xanyme.app.data.TemplateEvidence
import com.xanyme.app.data.learnedAntiLoopVerdict
import com.xanyme.app.data.learnedAttemptShapes
import com.xanyme.app.data.learnedFieldMapFromJson
import com.xanyme.app.data.learnedGuidedStep
import com.xanyme.app.data.learnedPostLeg
import com.xanyme.app.data.learnedPostLegLines
import com.xanyme.app.data.learnedSeedIds
import com.xanyme.app.data.learnedSeedPageUrl
import com.xanyme.app.data.learnedStatusLabel
import com.xanyme.app.data.mergeLearnedProfiles
import com.xanyme.app.data.rankLearnedTemplates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.22.61 recipe-synthesis contract (owner
 *  1.22.60 Anistream proof: capture saw 315,
 *  10 API shapes, Amini playing — Done gave
 *  catalog 0, every leg not proven, verdict
 *  repeated Unlock/Repair). Capture proposes,
 *  re-derivation proves; seed alone proves
 *  nothing; anti-loop never repeats. */
class SynthesisContractTest {

    @Test
    fun seedIdsAndShapeSafePage() {
        val (id, slug, ep) = learnedSeedIds(
            "https://anistream.one/watch/12345/" +
                "some-show/7?token=secret"
        )
        assertEquals("12345", id)
        assertEquals("some-show", slug)
        assertEquals("7", ep)
        assertEquals(
            "https://anistream.one/watch/12345/" +
                "some-show/7",
            learnedSeedPageUrl(
                "https://anistream.one/watch/12345/" +
                    "some-show/7?token=secret#x"
            )
        )
        // Opaque segment refuses the seed page.
        assertEquals(
            "",
            learnedSeedPageUrl(
                "https://example.com/watch/" +
                    "abcdefghijklmnopqrstuvwxyz012345"
            )
        )
        val seed = CaptureSeed(
            pageUrl = "https://anistream.one/" +
                "watch/12345/some-show/7",
            showId = "12345",
            slug = "some-show",
            episode = "7"
        )
        assertTrue(seed.hasPlayedPage)
        assertEquals(
            "https://anistream.one/anime/12345/" +
                "some-show",
            seed.detailUrl("https://anistream.one")
        )
    }

    @Test
    fun seedAloneProvesNoLeg() {
        // Even a perfect seed + stream tick cannot
        // fake Working without catalog/details/
        // episodes/servers re-derived.
        val legs = mapOf(
            "catalog" to LearnedLeg.FAILED.name,
            "search" to LearnedLeg.NOT_PROVEN.name,
            "details" to LearnedLeg.NOT_PROVEN.name,
            "episodes" to LearnedLeg.NOT_PROVEN.name,
            "servers" to LearnedLeg.PROVEN.name,
            "stream" to LearnedLeg.PROVEN.name
        )
        assertEquals(
            "Stream proven · repair needed",
            learnedStatusLabel(legs, "")
        )
        // Portal: honest label, never Working,
        // catalog leg stays not proven.
        val portalLegs = legs + mapOf(
            "search" to LearnedLeg.PROVEN.name,
            "details" to LearnedLeg.PROVEN.name,
            "episodes" to LearnedLeg.PROVEN.name
        )
        assertEquals(
            "AniList portal · stream proven",
            learnedStatusLabel(portalLegs, "ANILIST")
        )
        assertFalse(
            learnedStatusLabel(portalLegs, "ANILIST")
                .startsWith("Working")
        )
    }

    @Test
    fun rankingSkipsWithEvidence() {
        val evidence = listOf(
            TemplateEvidence(
                "https://api.example.net/trending",
                LearnedCapturePhase.HOME,
                host = "api.example.net",
                pageHost = "example.net"
            ),
            TemplateEvidence(
                "https://api.example.net/episodes/{id}",
                LearnedCapturePhase.EPISODE,
                host = "api.example.net"
            ),
            TemplateEvidence(
                "https://other.example.org/trending",
                LearnedCapturePhase.HOME,
                host = "other.example.org"
            ),
            TemplateEvidence(
                "POST https://api.example.net/graphql",
                LearnedCapturePhase.HOME,
                host = "api.example.net"
            ),
            TemplateEvidence(
                "https://api.example.net/x?token=abc",
                LearnedCapturePhase.HOME,
                host = "api.example.net"
            )
        )
        val ranked = rankLearnedTemplates(
            evidence = evidence,
            leg = "catalog",
            wantedPhases = setOf(
                LearnedCapturePhase.HOME
            ),
            fillable = emptySet(),
            domain = "example.net",
            statedHosts = setOf("api.example.net")
        )
        assertEquals(
            listOf(
                "https://api.example.net/trending"
            ),
            ranked.usable
        )
        val skips = ranked.skipLines.joinToString("\n")
        assertTrue(skips.contains("wrong phase"))
        assertTrue(skips.contains("host not stated"))
        assertTrue(skips.contains("POST-only"))
        assertTrue(skips.contains("signed"))
    }

    @Test
    fun postLegsNamedPerLeg() {
        assertEquals(
            "catalog",
            learnedPostLeg(
                LearnedCapturePhase.HOME,
                "POST https://x.example/graphql"
            )
        )
        assertEquals(
            "search",
            learnedPostLeg(
                LearnedCapturePhase.UNKNOWN,
                "POST https://x.example/api/search"
            )
        )
        assertEquals(
            "resolve",
            learnedPostLeg(
                LearnedCapturePhase.EPISODE,
                "POST https://x.example/api/source"
            )
        )
        val lines = learnedPostLegLines(
            listOf("catalog x.example/graphql")
        ).joinToString(" ")
        assertTrue(lines.contains("POST road"))
        assertTrue(lines.contains("catalogue"))
        assertFalse(lines.contains("Unlock earns"))
    }

    @Test
    fun antiLoopNeverRepeatsUnlockRepair() {
        val legs = mapOf(
            "catalog" to LearnedLeg.FAILED.name,
            "stream" to LearnedLeg.NOT_PROVEN.name
        )
        val afterCapture = learnedAntiLoopVerdict(
            legs = legs,
            realShows = 0,
            captureRan = true,
            apiShapes = 10,
            mediaHosts = listOf("cdn.example.net"),
            postRoads = listOf(
                "catalog api.example.net/graphql",
                "resolve api.example.net/source",
                "unknown api.example.net/x"
            ),
            phasesSeen = setOf(
                LearnedCapturePhase.EPISODE
            ),
            attemptShapes = "API_GET:EPISODE=10",
            previousShapes = "",
            portalMode = ""
        )
        assertTrue(
            afterCapture.verdict
                .contains("Capture saw 10 API")
        )
        assertTrue(
            afterCapture.verdict
                .contains("POST road for catalogue")
        )
        assertFalse(
            afterCapture.verdict.contains(
                "Unlock site, play an episode " +
                    "once, then Repair"
            )
        )
        assertEquals(
            "POST_CATALOG_TERMINAL",
            afterCapture.nextRoad
        )
        // Same shapes again = terminal, no loop.
        val again = learnedAntiLoopVerdict(
            legs = legs,
            realShows = 0,
            captureRan = true,
            apiShapes = 2,
            mediaHosts = emptyList(),
            postRoads = emptyList(),
            phasesSeen = setOf(
                LearnedCapturePhase.HOME,
                LearnedCapturePhase.EPISODE
            ),
            attemptShapes = "API_GET:EPISODE=2",
            previousShapes = "API_GET:EPISODE=2",
            portalMode = ""
        )
        assertEquals("TERMINAL", again.nextRoad)
        assertTrue(
            again.verdict.contains("cannot learn")
        )
        // No capture yet: first road is capture.
        val first = learnedAntiLoopVerdict(
            legs = legs,
            realShows = 0,
            captureRan = false,
            apiShapes = 0,
            mediaHosts = emptyList(),
            postRoads = emptyList(),
            phasesSeen = emptySet(),
            attemptShapes = "",
            previousShapes = "",
            portalMode = ""
        )
        assertEquals("CAPTURE_PLAY", first.nextRoad)
    }

    @Test
    fun mergeKeepsPhasesAndRecipe() {
        val old = LearnedProfile(
            domain = "example.net",
            apiTemplates = listOf(
                "https://api.example.net/trending"
            ),
            apiTemplatePhases = mapOf(
                "https://api.example.net/trending" to
                    "HOME"
            ),
            embedHosts = listOf("api.example.net"),
            serverNames = listOf("Yuki"),
            seedPageUrl = "https://example.net/" +
                "watch/1/show/1"
        )
        val learned = LearnedProfile(
            domain = "example.net",
            apiTemplates = listOf(
                "https://api.example.net/episodes/{id}"
            ),
            apiTemplatePhases = mapOf(
                "https://api.example.net/" +
                    "episodes/{id}" to "EPISODE"
            ),
            legs = mapOf(
                "catalog" to LearnedLeg.FAILED.name
            )
        )
        val merged = mergeLearnedProfiles(learned, old)
        assertEquals(2, merged.apiTemplates.size)
        assertEquals(
            "HOME",
            merged.apiTemplatePhases[
                "https://api.example.net/trending"
            ]
        )
        assertEquals(
            "EPISODE",
            merged.apiTemplatePhases[
                "https://api.example.net/" +
                    "episodes/{id}"
            ]
        )
        assertTrue(merged.seedPageUrl.isNotBlank())
        assertTrue(
            merged.serverNames.contains("Yuki")
        )
    }

    @Test
    fun fieldMapAndGuidedSteps() {
        val map = learnedFieldMapFromJson(
            """{"data":[{"title":"Show","id":1,""" +
                """"slug":"show","cover":"https://x/y.jpg",""" +
                """"synopsis":"Story"}]}"""
        )
        assertEquals("title", map["title"])
        assertEquals("id", map["id"])
        assertEquals("cover", map["poster"])
        assertTrue(
            learnedGuidedStep(
                emptySet(),
                LearnedCapturePhase.UNKNOWN
            ).contains("Step 1")
        )
        assertTrue(
            learnedGuidedStep(
                setOf(LearnedCapturePhase.EPISODE),
                LearnedCapturePhase.EPISODE
            ).contains("Step 4")
        )
    }

    @Test
    fun captureSeedLineageAndBinding() {
        val id = 910061L
        LearnedCapture.clear(id)
        LearnedCapture.beginSession(id)
        LearnedCapture.recordPageContext(
            id,
            "https://anistream.one/watch/12345/" +
                "some-show/7?token=secret"
        )
        LearnedCapture.recordServerLabels(
            id,
            listOf("Yuki", "Ciro", "Amini", "Home"),
            selected = "Amini",
            subDub = "Sub"
        )
        LearnedCapture.record(
            id, "GET",
            "https://api.anistream.one/api/" +
                "episode/servers?id=12345&server=amini",
            showId = "12345",
            slug = "some-show",
            episode = "7",
            headers = mapOf(
                "Referer" to "https://anistream.one/" +
                    "watch/12345/some-show/7"
            ),
            phase = LearnedCapturePhase.EPISODE,
            pageHost = "anistream.one"
        )
        LearnedCapture.record(
            id, "GET",
            "https://cdn.example.net/master.m3u8",
            phase = LearnedCapturePhase.EPISODE,
            pageHost = "anistream.one"
        )
        val seed = LearnedCapture.seedFor(id)
        assertEquals("12345", seed.showId)
        assertEquals("Amini", seed.selectedServer)
        assertEquals("Sub", seed.subDub)
        assertTrue(
            seed.mediaHosts.contains("cdn.example.net")
        )
        assertFalse(seed.pageUrl.contains("token"))
        // Lineage hosts only, no URL values.
        val shape = LearnedCapture.shapesFor(id)
            .first { it.host == "api.anistream.one" }
        assertEquals("anistream.one", shape.pageHost)
        assertEquals(
            "anistream.one", shape.refererHost
        )
        assertEquals("Amini", shape.serverName)
        // Selected server bound to media host.
        assertTrue(
            LearnedCapture.serverHostsFor(id)["Amini"]
                .orEmpty()
                .contains("cdn.example.net")
        )
        assertTrue(
            learnedAttemptShapes(
                LearnedCapture.shapesFor(id)
            ).contains("API_GET:EPISODE=1")
        )
        // Fresh session clears stale shapes.
        LearnedCapture.beginSession(id)
        assertTrue(
            LearnedCapture.shapesFor(id).isEmpty()
        )
        assertEquals(
            0, LearnedCapture.staleShapeCount(id)
        )
        LearnedCapture.clear(id)
    }
}
