package com.xanyme.app

import androidx.media3.common.MimeTypes
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.PlaybackIntent
import com.xanyme.app.ui.screens.buildVideoMediaItem
import com.xanyme.app.ui.screens.encodePlaybackIntent
import com.xanyme.app.ui.screens.encodeSubtitleProofMemory
import com.xanyme.app.ui.screens.nextFailoverLinkIndex
import com.xanyme.app.ui.screens.parsePlaybackIntent
import com.xanyme.app.ui.screens.parseSubtitleProofMemory
import com.xanyme.app.ui.screens.playbackIntentDivergenceNote
import com.xanyme.app.ui.screens.playbackIntentIdentity
import com.xanyme.app.ui.screens.playbackIntentPrefsKey
import com.xanyme.app.ui.screens.rankLinkIndices
import com.xanyme.app.ui.screens.sniffSubtitleMime
import com.xanyme.app.ui.screens.subtitleContentLooksDead
import com.xanyme.app.ui.screens.subtitleMime
import com.xanyme.app.ui.screens.subtitleParserFallbacks
import com.xanyme.app.ui.screens.subtitleProofKey
import com.xanyme.app.ui.screens.videoLinkDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Per-show playback intent + subtitle hardening contracts
 * (pure seams; playback itself stays device-proof):
 * a manual Dub/Reanime/1080p choice ranks the next episode,
 * failover takes the nearest untried link without rewriting
 * the intent, a new show rides the global hard default with
 * resolution order, Quality wording separates source-stated
 * from proved/dead, and subtitle format comes from content.
 */
@RunWith(RobolectricTestRunner::class)
class PlayerPlaybackIntentContractTest {

    private fun dub(
        server: String,
        res: Int,
        subs: List<Pair<String, String>> = listOf(
            "English" to "https://subs.example/en",
            "Hindi" to "https://subs.example/hi"
        )
    ) = VideoLink(
        url = "https://cdn.example/$server-$res.m3u8",
        quality = "Dub $server ${res}p",
        subtitleUrls = subs,
        subType = "dub",
        resolution = res
    )

    private fun hard(server: String, res: Int) = VideoLink(
        url = "https://cdn.example/$server-$res.m3u8",
        quality = "Hard sub $server ${res}p",
        hardSubbed = true,
        subType = "hard",
        resolution = res
    )

    private val dubIntent = PlaybackIntent(
        sourceName = "ReanimeSource",
        type = "dub",
        server = "Reanime",
        resolution = 1080,
        audioLang = "English",
        subtitleMode = "auto",
        subtitleLang = "English"
    )

    @Test
    fun intentRoundTripsAndKeysAreStablePerShow() {
        assertEquals(
            dubIntent,
            parsePlaybackIntent(encodePlaybackIntent(dubIntent))
        )
        assertNull(parsePlaybackIntent(null))
        assertNull(parsePlaybackIntent("garbage"))
        // Source-only identity is stable and distinct per show.
        val a = playbackIntentIdentity(
            null, "source:7:/anime/frieren", "Frieren"
        )
        val b = playbackIntentIdentity(
            null, "source:7:/anime/other", "Other"
        )
        assertEquals(
            playbackIntentPrefsKey(a), playbackIntentPrefsKey(a)
        )
        assertNotEquals(
            playbackIntentPrefsKey(a), playbackIntentPrefsKey(b)
        )
        // An explicit source identity wins over a later
        // pairing id, so the key never switches mid-session.
        assertEquals(
            "source:7:/anime/frieren",
            playbackIntentIdentity(
                123, "source:7:/anime/frieren", "Frieren"
            )
        )
        assertEquals(
            "anilist:123",
            playbackIntentIdentity(123, null, "Frieren")
        )
    }

    @Test
    fun manualDubIntentRanksNextEpisodeNearestFirst() {
        val links = listOf(
            hard("Reanime", 1080),
            dub("Other", 1080),
            dub("Reanime", 720),
            dub("Reanime", 1080)
        )
        val ranked = rankLinkIndices(
            links, dubIntent, "hard",
            sourceName = "ReanimeSource"
        )
        // Exact Dub/Reanime/1080 first, then same server,
        // then same type elsewhere, Hard last despite the
        // global hard default.
        assertEquals(listOf(3, 2, 1, 0), ranked)
        assertNull(
            playbackIntentDivergenceNote(dubIntent, links[3])
        )
        val note = playbackIntentDivergenceNote(
            dubIntent, links[0]
        )
        assertTrue(note!!.contains("playing nearest"))
        assertTrue(note.contains("kept"))
    }

    @Test
    fun failoverTakesNearestUntriedAndKeepsIntent() {
        val links = listOf(
            hard("Reanime", 1080),
            dub("Other", 1080),
            dub("Reanime", 720),
            dub("Reanime", 1080)
        )
        // Exact pick (3) tried and dead: same-server 720 is
        // the nearest rescue, not list order.
        assertEquals(
            2,
            nextFailoverLinkIndex(
                links, setOf(3), dubIntent, "hard",
                sourceName = "ReanimeSource"
            )
        )
        assertEquals(
            1,
            nextFailoverLinkIndex(
                links, setOf(3, 2), dubIntent, "hard",
                sourceName = "ReanimeSource"
            )
        )
        assertNull(
            nextFailoverLinkIndex(
                links, setOf(0, 1, 2, 3), dubIntent, "hard"
            )
        )
        // Ranking is a pure read: the intent is unchanged.
        assertEquals("dub", dubIntent.type)
        assertEquals(1080, dubIntent.resolution)
    }

    @Test
    fun newShowRidesGlobalHardDefaultWithResolutionOrder() {
        val links = listOf(
            dub("Reanime", 1080),
            hard("Reanime", 720),
            hard("Reanime", 1080),
            // Soft by stated files only (raw type unstated):
            // the preferred type must still see it.
            VideoLink(
                url = "https://cdn.example/soft.m3u8",
                quality = "HD-1 1080p",
                subtitleUrls = listOf(
                    "English" to "https://subs.example/en.srt"
                ),
                resolution = 1080
            ),
            // Dub by separate audio only.
            VideoLink(
                url = "https://cdn.example/dub.m3u8",
                quality = "HD-2 1080p",
                audioUrls = listOf(
                    "English" to "https://cdn.example/en.m4a"
                ),
                resolution = 1080
            )
        )
        // Hard default: Hard 1080, Hard 720, then Soft, Dub.
        assertEquals(
            listOf(2, 1, 3, 0, 4),
            rankLinkIndices(links, null, "hard")
        )
        // Preferred Soft honours the file-stated Soft server.
        assertEquals(
            3, rankLinkIndices(links, null, "soft").first()
        )
        // Preferred Dub honours the audio-stated Dub server
        // (1080 Dub rows ahead of Soft/Hard).
        val dubRanked = rankLinkIndices(links, null, "dub")
        assertTrue(dubRanked.first() in setOf(0, 4))
        assertTrue(dubRanked.indexOf(2) > dubRanked.indexOf(3))
    }

    @Test
    fun globalPreferredSubtitleLanguageBeatsResolution() {
        fun soft(res: Int, lang: String) = VideoLink(
            url = "https://cdn.example/soft-$res-$lang.m3u8",
            quality = "Soft sub HD-1 ${res}p",
            subtitleUrls = listOf(
                lang to "https://subs.example/$lang.srt"
            ),
            subType = "soft",
            resolution = res
        )
        val links = listOf(soft(1080, "Hindi"), soft(720, "English"))
        assertEquals(
            listOf(1, 0),
            rankLinkIndices(
                links, null, "soft",
                preferredSubtitleLang = "English"
            )
        )
        assertEquals(
            listOf(0, 1),
            rankLinkIndices(
                links, null, "soft",
                preferredSubtitleLang = "Hindi"
            )
        )
    }

    @Test
    fun offIntentAsksForNoSubtitleLanguage() {
        val offIntent = dubIntent.copy(
            subtitleMode = "off", subtitleLang = ""
        )
        val noSubs = dub("Reanime", 1080, subs = emptyList())
        val otherSubs = dub(
            "Reanime", 1080,
            subs = listOf("Hindi" to "https://subs.example/hi")
        )
        // Neither is penalised for its subtitle languages;
        // source order stands.
        assertEquals(
            listOf(0, 1),
            rankLinkIndices(
                listOf(noSubs, otherSubs), offIntent, "hard",
                sourceName = "ReanimeSource"
            )
        )
    }

    @Test
    fun proofMemoryExpiresAndRanksDeadBehindProven() {
        val now = 1_800_000_000_000L
        val deadLink = dub("Reanime", 1080)
        val provenLink = dub("Other", 1080)
        val proof = mapOf(
            subtitleProofKey(
                "ReanimeSource", deadLink, "dub", "English"
            ) to "dead:${now - 1_000}",
            subtitleProofKey(
                "ReanimeSource", provenLink, "dub", "English"
            ) to "proven:${now - 1_000}",
            // Dead proof older than 14 days expires.
            "old\tkey" to "dead:${now - 15L * 24 * 3600 * 1000}"
        )
        val parsed = parseSubtitleProofMemory(
            encodeSubtitleProofMemory(proof), now
        )
        assertEquals(2, parsed.size)
        // Same type: proved Other beats dead Reanime even
        // though the intent names Reanime.
        assertEquals(
            listOf(1, 0),
            rankLinkIndices(
                listOf(deadLink, provenLink), dubIntent, "hard",
                sourceName = "ReanimeSource",
                subtitleProof = parsed
            )
        )
    }

    @Test
    fun qualityDetailSeparatesStatedProvedAndDead() {
        val link = dub("Reanime", 1080)
        val stated = videoLinkDetail(link, "dub")
        assertTrue(stated.contains("source-stated, not checked yet"))
        assertTrue(stated.contains("English"))
        val proven = videoLinkDetail(
            link, "dub", subtitleProofState = "proven"
        )
        assertTrue(proven.contains("proved working"))
        val dead = videoLinkDetail(
            link, "dub", subtitleProofState = "dead"
        )
        assertTrue(dead.contains("gave none last check"))
        val unstated = videoLinkDetail(
            dub("Reanime", 1080, subs = emptyList()), "dub"
        )
        assertTrue(unstated.contains("not stated by source"))
        val hardDetail = videoLinkDetail(
            hard("Reanime", 1080), "hard"
        )
        assertTrue(hardDetail.contains("built into video"))
    }

    @Test
    fun subtitleMimeReadsExtensionTokensOnly() {
        assertEquals(
            MimeTypes.APPLICATION_SUBRIP,
            subtitleMime("https://x.example/subs/en.srt?tok=1")
        )
        assertEquals(
            MimeTypes.TEXT_SSA,
            subtitleMime("https://x.example/subs/en.ass")
        )
        assertEquals(
            MimeTypes.APPLICATION_TTML,
            subtitleMime("https://x.example/subs?file=en.ttml")
        )
        // No extension: WebVTT is only the starting guess.
        assertEquals(
            MimeTypes.TEXT_VTT,
            subtitleMime("https://x.example/subs/en")
        )
        // ".srt" inside a longer word is not an extension.
        assertEquals(
            MimeTypes.TEXT_VTT,
            subtitleMime("https://x.example/subs/en.srtx")
        )
        // ".srt" inside the host name is not an extension.
        assertEquals(
            MimeTypes.TEXT_VTT,
            subtitleMime("https://subs.srt.example.com/en")
        )
    }

    @Test
    fun offIntentIgnoresSubtitleProofRanking() {
        val offIntent = dubIntent.copy(
            subtitleMode = "off", subtitleLang = ""
        )
        val deadLink = dub("Reanime", 1080)
        val otherLink = dub("Other", 1080)
        val proof = mapOf(
            subtitleProofKey(
                "ReanimeSource", deadLink, "dub", "English"
            ) to "dead:1800000000000"
        )
        // Subtitles Off asks for no language, so dead
        // English proof must not demote the exact server.
        assertEquals(
            listOf(0, 1),
            rankLinkIndices(
                listOf(deadLink, otherLink), offIntent,
                "hard", sourceName = "ReanimeSource",
                subtitleProof = proof
            )
        )
    }

    @Test
    fun subtitleSniffReadsContentOverExtension() {
        assertEquals(
            MimeTypes.TEXT_VTT,
            sniffSubtitleMime("WEBVTT\n\n00:01.000 --> 00:02.000\nHi")
        )
        assertEquals(
            MimeTypes.APPLICATION_SUBRIP,
            sniffSubtitleMime(
                "1\n00:00:01,000 --> 00:00:02,000\nHi"
            )
        )
        assertEquals(
            MimeTypes.TEXT_SSA,
            sniffSubtitleMime(
                "[Script Info]\nTitle: x\n[Events]\n" +
                    "Dialogue: 0,0:00:01.00,0:00:02.00,Default,,Hi"
            )
        )
        assertEquals(
            MimeTypes.APPLICATION_TTML,
            sniffSubtitleMime(
                "<?xml version=\"1.0\"?><tt xmlns=\"http://www.w3.org/ns/ttml\">"
            )
        )
        assertNull(sniffSubtitleMime("not subtitles at all"))
        assertTrue(subtitleContentLooksDead("<html>404</html>", 200))
        assertTrue(subtitleContentLooksDead("", 404))
        assertFalse(
            subtitleContentLooksDead("WEBVTT\n\n00:01.000 -->", 200)
        )
        assertEquals(
            MimeTypes.APPLICATION_SUBRIP,
            subtitleParserFallbacks(MimeTypes.TEXT_VTT).first()
        )
    }

    @Test
    fun mediaItemCarriesSniffedSubtitleMime() {
        val link = dub(
            "Reanime", 1080,
            subs = listOf("English" to "https://subs.example/en")
        )
        val item = buildVideoMediaItem(
            link,
            subtitleMimeOverrides = mapOf(
                0 to MimeTypes.APPLICATION_SUBRIP
            )
        )
        val config = item.localConfiguration
            ?.subtitleConfigurations?.first()
        assertEquals(MimeTypes.APPLICATION_SUBRIP, config?.mimeType)
        assertEquals("external:0", config?.id)
    }
}
