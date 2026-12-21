package com.xanyme.app

import com.xanyme.app.data.LearnedLeg
import com.xanyme.app.data.LearnedPageKind
import com.xanyme.app.data.LearnedProfile
import com.xanyme.app.data.LearnedCaptureKind
import com.xanyme.app.data.capturedApiTemplate
import com.xanyme.app.data.classifyCapturedRequest
import com.xanyme.app.data.classifyLearnedPage
import com.xanyme.app.data.cleanLearnedTitle
import com.xanyme.app.data.learnedExternalAllowed
import com.xanyme.app.data.learnedShowKey
import com.xanyme.app.data.learnedStatusLabel
import com.xanyme.app.data.learnedSubtitleLabel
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
            "Working · search not proven",
            learnedStatusLabel(
                legs("NOT_PROVEN", "PROVEN")
            )
        )
        assertEquals(
            "Stream not proven",
            learnedStatusLabel(
                legs("PROVEN", "NOT_PROVEN")
            )
        )
        assertEquals(
            "Subtitles not proven",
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
}
