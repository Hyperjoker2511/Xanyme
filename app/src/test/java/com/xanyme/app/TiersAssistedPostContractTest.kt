package com.xanyme.app

import com.xanyme.app.data.LearnedLeg
import com.xanyme.app.data.LearnedPostShape
import com.xanyme.app.data.LearnedPrimaryRoad
import com.xanyme.app.data.LearnedTier
import com.xanyme.app.data.learnedLegPills
import com.xanyme.app.data.learnedLegTiers
import com.xanyme.app.data.learnedPostRecorderScript
import com.xanyme.app.data.learnedPostReplayBody
import com.xanyme.app.data.learnedPrimaryRoad
import com.xanyme.app.data.learnedStatusLabel
import com.xanyme.app.data.learnedTierVerdict
import com.xanyme.app.data.parseEmbeddedJsonItems
import com.xanyme.app.data.parseLearnedPostShapes
import com.xanyme.app.data.CaptureSeed
import com.xanyme.app.data.LearnedCapturePhase
import com.xanyme.app.data.cleanLearnedTitle
import com.xanyme.app.data.learnedSeedIds
import com.xanyme.app.data.learnedShowKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.22.62 tiers/assisted/POST contract:
 *  assisted never plain Working, portal never
 *  ticks catalog, POST secrets refused, exact
 *  origin only, shape proposes replay proves. */
class TiersAssistedPostContractTest {

    private fun legs(
        vararg proven: String
    ): Map<String, String> =
        listOf(
            "catalog", "search", "details",
            "episodes", "servers", "stream",
            "subtitles"
        ).associateWith {
            if (it in proven) {
                LearnedLeg.PROVEN.name
            } else {
                LearnedLeg.NOT_PROVEN.name
            }
        }

    @Test
    fun assistedNeverPlainWorking() {
        val all = legs(
            "catalog", "search", "details",
            "episodes", "servers", "stream"
        )
        assertEquals(
            "Working", learnedStatusLabel(all)
        )
        assertEquals(
            "Assisted · stream proven",
            learnedStatusLabel(
                all, "", assistedStream = true
            )
        )
        val tiers = learnedLegTiers(
            all, "", emptySet(),
            assistedStream = true
        )
        assertEquals(
            LearnedTier.ASSISTED, tiers["stream"]
        )
        assertEquals(
            LearnedTier.NATIVE, tiers["catalog"]
        )
        val verdict = learnedTierVerdict(
            all, tiers, "", "Anistream"
        )
        assertTrue("plays with help" in verdict)
        assertFalse(
            verdict.startsWith("Anistream is working")
        )
        assertTrue(
            learnedLegPills(all, tiers).any {
                it.label == "Stream · Assisted ✓"
            }
        )
    }

    @Test
    fun portalNeverTicksCatalog() {
        val portalLegs = legs(
            "search", "episodes", "servers",
            "stream"
        )
        val tiers = learnedLegTiers(
            portalLegs, "ANILIST",
            setOf("catalog"),
            assistedStream = true
        )
        assertEquals(
            LearnedTier.PORTAL, tiers["catalog"]
        )
        assertEquals(
            LearnedTier.ASSISTED, tiers["stream"]
        )
        assertEquals(
            "AniList portal · assisted stream",
            learnedStatusLabel(
                portalLegs, "ANILIST",
                assistedStream = true
            )
        )
        assertEquals(
            LearnedPrimaryRoad.USE_SOURCE,
            learnedPrimaryRoad(
                portalLegs, tiers, "ANILIST"
            )
        )
    }

    @Test
    fun terminalPrimaryIsCopyReport() {
        val none = legs()
        val tiers = learnedLegTiers(
            none, "", setOf("catalog"),
            nextRoad = "POST_CATALOG_TERMINAL"
        )
        assertEquals(
            LearnedTier.TERMINAL, tiers["catalog"]
        )
        assertEquals(
            LearnedPrimaryRoad.COPY_REPORT,
            learnedPrimaryRoad(
                none, tiers, "",
                "POST_CATALOG_TERMINAL"
            )
        )
    }

    @Test
    fun postShapeSecretRefusedAndOriginExact() {
        val pulled = """
        [
          {"url":"https://anistream.one/api/search",
           "ct":"application/json",
           "page":"/search",
           "body":{"query":"some show","page":1}},
          {"url":"https://anistream.one/api/login",
           "ct":"application/json","page":"/login",
           "body":{"password":"hunter2"}},
          {"url":"https://evil.example/api/search",
           "ct":"application/json","page":"/search",
           "body":{"query":"some show"}}
        ]
        """.trimIndent()
        val shapes = parseLearnedPostShapes(
            pulled,
            "https://anistream.one",
            mapOf("some show" to "{query}")
        )
        assertEquals(1, shapes.size)
        assertEquals("search", shapes[0].leg)
        assertTrue(shapes[0].replayable)
        assertEquals(
            "{\"query\":\"frieren\",\"page\":1}",
            learnedPostReplayBody(
                shapes[0],
                mapOf("query" to "frieren")
            )
        )
        // Missing placeholder value = no replay.
        assertNull(
            learnedPostReplayBody(
                shapes[0], emptyMap()
            )
        )
        // Encode/decode round trip, no raw secret.
        val decoded = LearnedPostShape.decode(
            shapes[0].encode()
        )
        assertEquals(shapes[0], decoded)
    }

    @Test
    fun postGraphqlTypeOnlyUnreplayable() {
        val pulled = """
        [{"url":"https://anistream.one/graphql",
          "ct":"application/json","page":"/",
          "body":{"query":{"__type":"string"},
                  "variables":{"page":1}}}]
        """.trimIndent()
        val shapes = parseLearnedPostShapes(
            pulled, "https://anistream.one",
            emptyMap()
        )
        assertEquals(1, shapes.size)
        assertFalse(shapes[0].replayable)
        assertNull(
            learnedPostReplayBody(
                shapes[0], emptyMap()
            )
        )
    }

    @Test
    fun recorderScriptGuards() {
        val script = learnedPostRecorderScript(
            "https://anistream.one"
        )
        assertTrue(
            "location.origin" in script
        )
        assertTrue("__xanymePostRec" in script)
        assertFalse(
            "addJavascriptInterface" in script
        )
        assertTrue("secret" in script)
    }

    @Test
    fun inlineJsonEasyAndNavRejected() {
        val html = """
        <html><body>
        <script>window.__NUXT__={"data":[
          {"title":"Frieren","id":154587,
           "slug":"frieren",
           "cover":"https://cdn.example/f.jpg"},
          {"title":"Explore","slug":"explore"},
          {"title":"Schedule","slug":"schedule"}
        ]};</script>
        </body></html>
        """.trimIndent()
        val items = parseEmbeddedJsonItems(
            html, "https://animegg.example"
        )
        assertEquals(1, items.size)
        assertEquals("Frieren", items[0].title)
    }

    @Test
    fun seedEvidenceOpensAssistedNoLegTick() {
        val seed = CaptureSeed(
            pageUrl = "https://anistream.one/watch/x",
            phase = LearnedCapturePhase.EPISODE,
            serverLabels = listOf("Ciro"),
            mediaHosts = listOf("s-95.bcdn2.se")
        )
        assertTrue(seed.hasEpisodeEvidence)
        assertFalse(seed.hasPlayedPage)
        val tiers = learnedLegTiers(
            legs(), "ANILIST", setOf("catalog"),
            assistedStream = true
        )
        assertEquals(LearnedTier.PORTAL, tiers["catalog"])
        assertEquals(LearnedTier.ASSISTED, tiers["stream"])
        assertEquals(
            "Assisted · play to prove",
            learnedStatusLabel(
                legs(), "ANILIST", assistedStream = true)
        )
    }

    @Test
    fun seedIdsQueryHashShapeSafe() {
        assertEquals(
            Triple("12345", "black-clover", "7"),
            learnedSeedIds(
                "https://x.example/watch?id=12345" +
                    "&slug=black-clover&ep=7&token=abc"))
        assertEquals(
            "frieren",
            learnedSeedIds(
                "https://x.example/#/watch/frieren/3")
                .second)
        assertEquals(
            "",
            learnedSeedIds(
                "https://x.example/watch?token=" +
                    "aaaaaaaaaaaaaaaaaaaaaaaa").first)
    }

    @Test
    fun easyTitleAndVariantDedupe() {
        assertEquals(
            "Naruto Shippuden",
            cleanLearnedTitle(
                "Naruto Shippuden 500 Episodes TV - 2007"))
        assertEquals(
            learnedShowKey(
                "https://x.example/anime/naruto-sub"),
            learnedShowKey(
                "https://x.example/anime/naruto-dub"))
    }
}
