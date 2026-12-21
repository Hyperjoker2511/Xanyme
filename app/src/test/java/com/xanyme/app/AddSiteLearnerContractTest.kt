package com.xanyme.app

import com.xanyme.app.data.LearnedLeg
import com.xanyme.app.data.LearnedPageKind
import com.xanyme.app.data.LearnedProfile
import com.xanyme.app.data.classifyLearnedPage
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
