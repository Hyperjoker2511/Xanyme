package com.xanyme.app

import com.xanyme.app.data.LearnedLeg
import com.xanyme.app.data.LearnedPageKind
import com.xanyme.app.data.LearnedProfile
import com.xanyme.app.data.LearnedCaptureKind
import com.xanyme.app.data.capturedApiTemplate
import com.xanyme.app.data.classifyCapturedRequest
import com.xanyme.app.data.LearnedCapturePhase
import com.xanyme.app.data.LearnedJsonKind
import com.xanyme.app.data.LearnedProbeKind
import com.xanyme.app.data.classifyLearnedJson
import com.xanyme.app.data.classifyProbeHead
import com.xanyme.app.data.diffCapturedTemplates
import com.xanyme.app.data.learnedPhaseFromUrl
import com.xanyme.app.data.classifyLearnedPage
import com.xanyme.app.data.cleanLearnedTitle
import com.xanyme.app.data.learnedExternalAllowed
import com.xanyme.app.data.learnedShowKey
import com.xanyme.app.data.learnedStatusLabel
import com.xanyme.app.data.mergeLearnedProfiles
import com.xanyme.app.data.learnedArchetype
import com.xanyme.app.data.learnedServerClass
import com.xanyme.app.data.learnedSubtitleLabel
import com.xanyme.app.data.fillCapturedTemplate
import com.xanyme.app.data.learnedCatalogProven
import com.xanyme.app.data.learnedSearchProven
import com.xanyme.app.data.learnedStreamScore
import com.xanyme.app.data.parseJsonCatalogText
import com.xanyme.app.data.redactLearnedReport
import com.xanyme.app.data.learnedPkg
import com.xanyme.app.data.learnedSourceId
import com.xanyme.app.data.normalizeSiteInput
import com.xanyme.app.data.parseLearnedCatalog
import com.xanyme.app.data.parseLearnedEpisodes
import com.xanyme.app.data.parseLearnedStreams
import com.xanyme.app.data.sourceOriginKind
import com.xanyme.app.data.sourceProvenanceLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Add site (Beta) pure contract: identity,
 *  parsers on real site shapes, honest legs. */
class AddSiteLearnerContractTest {

    @Test
    fun bareDomainNormalisesAndPrivateRefused() {
        assertEquals(
            "kanzentv.com" to "https://kanzentv.com",
            normalizeSiteInput("kanzentv.com")
        )
        assertEquals(
            "kanzentv.com" to "https://www.kanzentv.com",
            normalizeSiteInput("https://www.kanzentv.com/")
        )
        assertNull(normalizeSiteInput("http://127.0.0.1"))
        assertNull(normalizeSiteInput("localhost"))
        assertNull(normalizeSiteInput(""))
    }

    @Test
    fun learnedIdentityTwinSafe() {
        assertEquals(
            "learned.kanzentv-com",
            learnedPkg("kanzentv.com")
        )
        assertEquals(
            "learned",
            sourceOriginKind(
                "learned://kanzentv.com",
                "learned.kanzentv-com"
            )
        )
        assertEquals(
            "Learned site · kanzentv.com",
            sourceProvenanceLabel(
                "learned://kanzentv.com", "learned",
                "learned.kanzentv-com"
            )
        )
        assertTrue(learnedSourceId("kanzentv.com") > 0)
    }

    @Test
    fun catalogParsesKanzenShape() {
        val html = """
            <a href="/anime/195604/black-clover-season-2">
              <img src="https://cdn.example/p.jpg"
                   alt="Black Clover Season 2">
            </a>
            <a href="/watch/195604/black-clover-season-2/1">
              Watch EP 1</a>
            <a href="/login">Login</a>
        """.trimIndent()
        val items = parseLearnedCatalog(
            html, "https://kanzentv.com"
        )
        assertTrue(items.isNotEmpty())
        assertEquals(
            "Black Clover Season 2", items.first().title
        )
        assertEquals(
            "https://cdn.example/p.jpg",
            items.first().poster
        )
    }

    @Test
    fun episodesParseWatchLinks() {
        val html = """
            <a href="/watch/195604/black-clover/1">
              1 · The Battle Begins</a>
            <a href="/watch/195604/black-clover/2">
              2 · The Door</a>
            <a href="/anime/195604/black-clover">
              Black Clover</a>
        """.trimIndent()
        val eps = parseLearnedEpisodes(
            html, "https://kanzentv.com"
        )
        assertEquals(2, eps.size)
        assertEquals(1f, eps.first().number)
    }

    @Test
    fun streamsParseHlsEmbedSubtitles() {
        val html = """
            <iframe src="https://embed.example/e/abc">
            </iframe>
            <script>var s =
              "https://v.example/hls/master.m3u8?token=abc";
            var sub =
              "https://v.example/subs/en.vtt";</script>
        """.trimIndent()
        val got = parseLearnedStreams(
            html, "https://kanzentv.com"
        )
        assertTrue(got.any { it.kind == "hls" })
        assertTrue(got.any { it.kind == "embed" })
        assertTrue(
            got.any { it.subtitles.isNotEmpty() }
        )
        // Signed URL carried exactly.
        assertTrue(
            got.any { "token=abc" in it.url }
        )
    }

    @Test
    fun messyKanzenTitlesCleanAndDedupe() {
        assertEquals("", cleanLearnedTitle("Watch EP 1"))
        assertEquals("", cleanLearnedTitle("Rank 2"))
        assertEquals("", cleanLearnedTitle("EP 11"))
        assertEquals(
            "Black Clover Season 2",
            cleanLearnedTitle(
                "Rank 2 Black Clover Season 2 EP 11"
            )
        )
        val html = """
            <div><a href="/anime/195604/black-clover-season-2">
              <img data-src="https://cdn.example/p.jpg"
                   alt="Black Clover Season 2"></a></div>
            <a href="/watch/195604/black-clover-season-2/1">
              Watch EP 1</a>
            <a href="/watch/195604/black-clover-season-2/11">
              EP 11</a>
        """.trimIndent()
        val items = parseLearnedCatalog(
            html, "https://kanzentv.com"
        )
        assertEquals(1, items.size)
        assertEquals(
            "Black Clover Season 2", items.first().title
        )
        assertEquals(
            "https://kanzentv.com/anime/195604/" +
                "black-clover-season-2",
            items.first().url
        )
        assertEquals(
            learnedShowKey(
                "https://kanzentv.com/anime/195604/" +
                    "black-clover-season-2"
            ),
            learnedShowKey(
                "https://kanzentv.com/watch/195604/" +
                    "black-clover-season-2/1"
            )
        )
    }

    @Test
    fun workingLabelHonesty() {
        fun legs(
            search: String, stream: String
        ) = mapOf(
            "catalog" to "PROVEN",
            "details" to "PROVEN",
            "episodes" to "PROVEN",
            "servers" to "PROVEN",
            "search" to search,
            "stream" to stream,
            "subtitles" to "NOT_PROVEN"
        )
        assertEquals(
            "Working",
            learnedStatusLabel(legs("PROVEN", "PROVEN"))
        )
        assertEquals(
            "Working · search may not work",
            learnedStatusLabel(
                legs("NOT_PROVEN", "PROVEN")
            )
        )
        assertEquals(
            "Not ready to play yet",
            learnedStatusLabel(
                legs("PROVEN", "NOT_PROVEN")
            )
        )
        assertEquals(
            "Subtitles unknown",
            learnedSubtitleLabel(
                legs("PROVEN", "PROVEN")
            )
        )
    }

    @Test
    fun captureShapesAndRedaction() {
        assertEquals(
            LearnedCaptureKind.API_GET,
            classifyCapturedRequest(
                "GET",
                "https://kanzentv.com/api/watch/" +
                    "195604/servers?category=sub"
            )
        )
        assertEquals(
            LearnedCaptureKind.POST_UNOBSERVABLE,
            classifyCapturedRequest(
                "POST",
                "https://kanzentv.com/api/watch/servers"
            )
        )
        assertEquals(
            "https://kanzentv.com/api/watch/{id}/" +
                "servers?category=sub",
            capturedApiTemplate(
                "https://kanzentv.com/api/watch/" +
                    "195604/servers?category=sub",
                "195604", "black-clover-season-2", "1"
            )
        )
        assertNull(
            capturedApiTemplate(
                "https://v.example/hls.m3u8?token=abc",
                "1", "x", "1"
            )
        )
        val redacted = redactLearnedReport(
            "Cookie: abc123 https://v.example/" +
                "hls.m3u8?token=secret&x=1"
        )
        assertFalse("abc123" in redacted)
        assertFalse("secret" in redacted)
        val proven = LearnedProfile(
            domain = "kanzentv.com",
            legs = mapOf("stream" to "PROVEN")
        )
        assertTrue(
            learnedExternalAllowed(
                proven, "https://v.example/hls.m3u8"
            )
        )
        assertFalse(
            learnedExternalAllowed(
                proven,
                "https://v.example/hls.m3u8?token=a"
            )
        )
    }

    @Test
    fun navJsonCatalogRejectedAndLegsHonest() {
        // Owner 1.22.57 Anistream: nav JSON became
        // a 4-item catalog with search ticked.
        val html = """
            <script type="application/json">
            {"menu":[
              {"title":"Anistream","slug":"/"},
              {"title":"Explore","slug":"/explore"},
              {"title":"Browse Anime","slug":"/browse"},
              {"title":"Schedule","slug":"/schedule"}
            ]}
            </script>
        """.trimIndent()
        val items = parseLearnedCatalog(
            html, "https://anistream.one"
        )
        assertTrue(items.isEmpty())
        assertFalse(learnedCatalogProven(items))
        val real = parseJsonCatalogText(
            """[{"title":"Black Clover Season 2",
            "id":195604,"slug":"black-clover-season-2",
            "poster":"https://cdn.example/p.jpg"},
            {"title":"Blue Box Season 2","id":182205,
            "slug":"blue-box-season-2"},
            {"title":"Overgeared","id":170942,
            "slug":"overgeared"}]""",
            "https://anistream.one"
        )
        assertEquals(3, real.size)
        assertTrue(learnedCatalogProven(real))
        assertTrue(
            learnedSearchProven(real, real.first())
        )
        assertFalse(
            learnedSearchProven(
                real.drop(1), real.first()
            )
        )
    }

    @Test
    fun ownerPhotoTitlesClean() {
        assertEquals(
            "Black Clover Season 2",
            cleanLearnedTitle(
                "1 Black Clover Season 2 8.8 " +
                    "out of 10 average"
            )
        )
        assertEquals(
            "The Apothecary Diaries",
            cleanLearnedTitle(
                "2 The Apothecary Diaries"
            )
        )
        assertEquals(
            "Dragon Ball Super: Beerus",
            cleanLearnedTitle(
                "10 Dragon Ball Super: Beerus 8.5"
            )
        )
        assertEquals(
            "Overgeared",
            cleanLearnedTitle(
                "4 Overgeared 8.0 out of 10 average"
            )
        )
        assertEquals("86", cleanLearnedTitle("86"))
        assertEquals(
            "7 Seeds", cleanLearnedTitle("7 Seeds")
        )
        assertEquals(
            "", cleanLearnedTitle("Schedule")
        )
        assertEquals(
            "", cleanLearnedTitle("Explore")
        )
    }

    @Test
    fun streamRecognitionAndRecipeV2() {
        assertTrue(
            learnedStreamScore(
                "https://v.example/hls/master.m3u8"
            ) >= 90
        )
        assertEquals(
            -1,
            learnedStreamScore(
                "https://v.example/hls/seg1.ts"
            )
        )
        assertEquals(
            LearnedCaptureKind.SEGMENT,
            classifyCapturedRequest(
                "GET", "https://v.example/seg1.ts"
            )
        )
        assertEquals(
            LearnedCaptureKind.MEDIA,
            classifyCapturedRequest(
                "GET",
                "https://v.example/watch/manifest"
            )
        )
        val template = capturedApiTemplate(
            "https://anistream.one/api/servers" +
                "?id=195604&ep=1&server=yuki" +
                "&category=sub",
            "195604", "black-clover-season-2", "1"
        )
        assertEquals(
            "https://anistream.one/api/servers" +
                "?id={id}&ep={ep}&server={server}" +
                "&category=sub",
            template
        )
        assertEquals(
            "https://anistream.one/api/servers" +
                "?id=195604&ep=2&server=ciro" +
                "&category=sub",
            fillCapturedTemplate(
                template!!, "195604",
                "black-clover-season-2", "2", "ciro"
            )
        )
        // Stated JSON server list: names + Sub/Dub.
        val servers = parseLearnedStreams(
            """{"servers":[
              {"name":"Yuki","type":"sub",
               "url":"https://v.example/yuki/master.m3u8",
               "subtitles":[{"url":
                 "https://v.example/en.vtt",
                 "label":"English"}]},
              {"name":"Ciro","type":"dub",
               "url":"https://v.example/ciro/master.m3u8"}
            ]}""",
            "https://anistream.one"
        )
        assertTrue(
            servers.any {
                it.serverName == "Yuki" &&
                    it.subDub == "Sub" &&
                    it.subtitles.isNotEmpty()
            }
        )
        assertTrue(
            servers.any {
                it.serverName == "Ciro" &&
                    it.subDub == "Dub"
            }
        )
        // Subtitle objects never become servers,
        // tracks stay per-server.
        assertEquals(2, servers.size)
        assertTrue(
            servers.first {
                it.serverName == "Ciro"
            }.subtitles.isEmpty()
        )
        assertEquals(
            "The Seven Deadly Sins",
            cleanLearnedTitle(
                "The Seven Deadly Sins"
            )
        )
        assertEquals(
            "7 Deadly Sins",
            cleanLearnedTitle("7 Deadly Sins")
        )
    }

    @Test
    fun challengeAndLegHonesty() {
        assertEquals(
            LearnedPageKind.CHALLENGE,
            classifyLearnedPage(
                "<title>Just a moment...</title>", 403
            )
        )
        val notProven = LearnedProfile(
            domain = "kanzentv.com",
            legs = mapOf(
                "catalog" to LearnedLeg.PROVEN.name,
                "stream" to LearnedLeg.NOT_PROVEN.name
            )
        )
        assertTrue(notProven.catalogProven)
        assertFalse(notProven.streamProven)
    }

    @Test
    fun classifierHeaderDestinationWidening() {
        // Extensionless media by destination.
        assertEquals(
            LearnedCaptureKind.MEDIA,
            classifyCapturedRequest(
                "GET",
                "https://cdn.example.net/play/abc",
                mapOf("Sec-Fetch-Dest" to "video")
            )
        )
        assertEquals(
            LearnedCaptureKind.API_GET,
            classifyCapturedRequest(
                "GET",
                "https://site.example.net/data/list",
                mapOf(
                    "Accept" to "application/json"
                )
            )
        )
        // Proxy-query decode one level.
        assertEquals(
            LearnedCaptureKind.MEDIA,
            classifyCapturedRequest(
                "GET",
                "https://proxy.example.net/p?url=" +
                    "https%3A%2F%2Fcdn.example.net" +
                    "%2Fmaster.m3u8"
            )
        )
        // Range alone proves nothing.
        assertEquals(
            LearnedCaptureKind.OTHER,
            classifyCapturedRequest(
                "GET",
                "https://site.example.net/page",
                mapOf("Range" to "bytes=0-99")
            )
        )
    }

    @Test
    fun phaseTagging() {
        assertEquals(
            LearnedCapturePhase.HOME,
            learnedPhaseFromUrl(
                "https://anistream.one/"
            )
        )
        assertEquals(
            LearnedCapturePhase.EPISODE,
            learnedPhaseFromUrl(
                "https://anistream.one/watch/1/x/2"
            )
        )
        assertEquals(
            LearnedCapturePhase.SEARCH,
            learnedPhaseFromUrl(
                "https://site.example.net/search?q=x"
            )
        )
        assertEquals(
            LearnedCapturePhase.DETAILS,
            learnedPhaseFromUrl(
                "https://kanzentv.com/anime/1/x"
            )
        )
    }

    @Test
    fun structuralJsonAndProbeHead() {
        val catalog = (1..4).joinToString(
            ",", "[", "]"
        ) { i ->
            "{\"title\":\"Show $i\"," +
                "\"id\":$i," +
                "\"slug\":\"show-$i\"," +
                "\"poster\":\"https://img" +
                ".example.net/$i.jpg\"}"
        }
        assertEquals(
            LearnedJsonKind.CATALOG,
            classifyLearnedJson(
                catalog, "https://site.example.net"
            )
        )
        assertEquals(
            LearnedJsonKind.EPISODES,
            classifyLearnedJson(
                "[{\"number\":1},{\"number\":2}]",
                "https://site.example.net/anime/1/x"
            )
        )
        assertEquals(
            LearnedProbeKind.HLS,
            classifyProbeHead(
                200, "application/octet-stream",
                "#EXTM3U\n#EXT-X-STREAM-INF:B=1"
            )
        )
        assertEquals(
            LearnedProbeKind.UNRECOGNISED,
            classifyProbeHead(
                200, "application/octet-stream",
                "binary"
            )
        )
        assertEquals(
            LearnedProbeKind.DRM,
            classifyProbeHead(
                200, "application/dash+xml",
                "<MPD>widevine</MPD>"
            )
        )
        assertEquals(
            LearnedProbeKind.EXPIRED,
            classifyProbeHead(403, "text/html", "")
        )
        assertEquals(
            LearnedProbeKind.RATE_LIMITED,
            classifyProbeHead(429, "", "")
        )
    }

    @Test
    fun twoExampleDiffAndPortalHonesty() {
        assertEquals(
            "https://api.example.net/anime/" +
                "{id}/ep/{ep}?server={server}",
            diffCapturedTemplates(
                "https://api.example.net/anime/" +
                    "10/ep/1?server=yuki",
                "https://api.example.net/anime/" +
                    "20/ep/2?server=ciro"
            )
        )
        assertNull(
            diffCapturedTemplates(
                "https://api.example.net/a/1" +
                    "?token=secret",
                "https://api.example.net/a/2" +
                    "?token=secret"
            )
        )
        val legs = mapOf(
            "catalog" to LearnedLeg.NOT_PROVEN.name,
            "search" to LearnedLeg.PROVEN.name,
            "details" to LearnedLeg.PROVEN.name,
            "episodes" to LearnedLeg.PROVEN.name,
            "servers" to LearnedLeg.PROVEN.name,
            "stream" to LearnedLeg.PROVEN.name
        )
        assertEquals(
            "AniList portal · plays",
            learnedStatusLabel(legs, "ANILIST")
        )
        assertFalse(
            learnedStatusLabel(legs, "ANILIST") ==
                "Working"
        )
    }

    @Test
    fun relearnNeverDowngradesSavedEvidence() {
        val saved = LearnedProfile(
            domain = "anistream.one",
            legs = mapOf(
                "catalog" to "NOT_PROVEN",
                "episodes" to "PROVEN",
                "servers" to "PROVEN",
                "stream" to "PROVEN",
                "subtitles" to "PROVEN"
            ),
            verdict = "Plays with help",
            portalMode = "ANILIST",
            legTiers = mapOf(
                "stream" to "ASSISTED",
                "catalog" to "PORTAL"
            ),
            assistedStream = true,
            seedTitle = "Naruto",
            seedAniListId = 20,
            seedPoster = "https://img.example/n.jpg",
            seedEpisode = "3",
            seedMediaHosts = listOf("cdn.example"),
            seedStreamSeen = true,
            seedSubtitleSeen = true
        )
        val weak = LearnedProfile(
            domain = "anistream.one",
            legs = mapOf(
                "catalog" to "FAILED",
                "episodes" to "NOT_PROVEN",
                "stream" to "NOT_PROVEN",
                "subtitles" to "NOT_PROVEN"
            ),
            verdict = "Not ready",
            legTiers = mapOf(
                "stream" to "TERMINAL"
            )
        )
        val merged = mergeLearnedProfiles(weak, saved)
        assertEquals("PROVEN", merged.legs["stream"])
        assertEquals("PROVEN", merged.legs["subtitles"])
        assertEquals("ANILIST", merged.portalMode)
        assertEquals("ASSISTED", merged.legTiers["stream"])
        assertTrue(merged.assistedStream)
        assertEquals("Naruto", merged.seedTitle)
        assertEquals(20, merged.seedAniListId)
        assertTrue(merged.seedStreamSeen)
        assertTrue(
            merged.verdict.contains("saved source kept")
        )
        assertEquals(
            "AniList portal · plays with help",
            merged.statusLabel
        )
    }

    @Test
    fun archetypeRoadsNamed() {
        assertEquals(
            "WORDPRESS",
            learnedArchetype(
                "SSR", "<link wp-content>",
                emptyList(), emptyList(),
                emptyList()
            )
        )
        assertEquals(
            "INLINE_JSON",
            learnedArchetype(
                "SSR", "__NEXT_DATA__",
                emptyList(), emptyList(),
                emptyList()
            )
        )
        assertEquals(
            "GRAPHQL",
            learnedArchetype(
                "SPA_SHELL", "",
                listOf("https://x/graphql"),
                emptyList(), emptyList()
            )
        )
        assertEquals(
            "POST_TERMINAL",
            learnedArchetype(
                "SPA_SHELL", "", emptyList(),
                listOf("catalog x/api"),
                emptyList()
            )
        )
        assertEquals(
            "CHALLENGE",
            learnedArchetype(
                "CHALLENGE", "", emptyList(),
                emptyList(), emptyList()
            )
        )
        assertEquals(
            "SSR_HTML",
            learnedArchetype(
                "SSR", "<html>", emptyList(),
                emptyList(), emptyList()
            )
        )
    }

    @Test
    fun serverClassFromEvidenceOnly() {
        assertEquals(
            "Embed",
            learnedServerClass(
                "https://embed.example/v",
                "site.example", "embed"
            )
        )
        assertEquals(
            "Built-in",
            learnedServerClass(
                "https://cdn.site.example/v.m3u8",
                "site.example", "hls"
            )
        )
        assertEquals(
            "Unknown",
            learnedServerClass(
                "https://other.example/v.m3u8",
                "site.example", "hls"
            )
        )
    }
}
