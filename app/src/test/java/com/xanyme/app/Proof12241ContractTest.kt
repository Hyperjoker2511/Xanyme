package com.xanyme.app

import com.xanyme.app.data.ExternalPlayer
import com.xanyme.app.data.ExternalStreamProxy
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.borrowSiblingSubtitles
import com.xanyme.app.ui.screens.effectiveSubType
import com.xanyme.app.ui.screens.titleLanguageOf
import com.xanyme.app.ui.screens.qualityGroupLabel
import com.xanyme.app.ui.screens.videoLinkDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Patch 1 (1.22.41): external position/single-tap,
 * KickAssAnime bounce shape fallback, universal dub
 * subtitle borrowing, Aniyomi-clear Quality labels.
 */
class Proof12241ContractTest {

    private val subServer = VideoLink(
        url = "https://cdn.example.com/jpn/index.m3u8",
        quality = "jpn",
        subtitleUrls = listOf(
            "English" to "https://cdn.example.com/subs/en.vtt",
            "Hindi" to "https://cdn.example.com/subs/hi.vtt"
        ),
        subType = "soft"
    )
    private val dubServer = VideoLink(
        url = "https://cdn.example.com/eng/index.m3u8",
        quality = "eng",
        subType = "dub"
    )
    private val hardServer = VideoLink(
        url = "https://cdn.example.com/bird/index.m3u8",
        quality = "Bird Hard sub",
        hardSubbed = true,
        subType = "hard"
    )

    @Test fun dubBorrowsSubServerSubtitles() {
        val out = borrowSiblingSubtitles(
            listOf(subServer, dubServer, hardServer)
        )
        val dub = out[1]
        assertEquals(2, dub.subtitleUrls.size)
        assertTrue(dub.borrowedSubtitlesFrom.isNotBlank())
        // Borrowed files never relabel the dub as Soft.
        assertEquals("dub", effectiveSubType(dub))
        // Hard-sub never borrows.
        assertTrue(out[2].subtitleUrls.isEmpty())
        // Donor untouched.
        assertEquals("", out[0].borrowedSubtitlesFrom)
    }

    @Test fun ownSubtitlesNeverBorrowedOver() {
        val own = dubServer.copy(
            subtitleUrls = listOf(
                "Spanish" to "https://cdn.example.com/es.vtt"
            )
        )
        val out = borrowSiblingSubtitles(listOf(subServer, own))
        assertEquals(1, out[1].subtitleUrls.size)
        assertEquals("", out[1].borrowedSubtitlesFrom)
    }

    @Test fun languageCodeServerNamesRead() {
        assertEquals("Japanese", titleLanguageOf(subServer))
        assertEquals("English", titleLanguageOf(dubServer))
    }

    @Test fun borrowedDetailIsHonest() {
        val dub = borrowSiblingSubtitles(
            listOf(subServer, dubServer)
        )[1]
        val detail = videoLinkDetail(dub, "dub")
        assertTrue(detail.contains("Subtitles from"))
        assertTrue(detail.contains("English"))
        assertTrue(detail.contains("timing may differ"))
    }

    @Test fun startOffsetRidesMediaPlaylistOnly() {
        val media = "#EXTM3U\n#EXT-X-VERSION:3\n" +
            "#EXT-X-TARGETDURATION:10\n" +
            "#EXT-X-PLAYLIST-TYPE:VOD\n" +
            "#EXTINF:10.0,\nseg1.ts\n#EXT-X-ENDLIST\n"
        val out = ExternalStreamProxy.withStartOffset(
            media, 612_500L
        )
        assertTrue(
            out.contains(
                "#EXT-X-START:TIME-OFFSET=612.500,PRECISE=YES"
            )
        )
        val master = "#EXTM3U\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=1\nv.m3u8\n"
        assertEquals(
            master,
            ExternalStreamProxy.withStartOffset(master, 612_500L)
        )
        assertEquals(
            media,
            ExternalStreamProxy.withStartOffset(media, 0L)
        )
    }

    @Test fun subtitleRenditionUrlFound() {
        val master = "#EXTM3U\n" +
            "#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"s\"," +
            "NAME=\"English\",URI=\"subs/en.m3u8\"\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=1\nv.m3u8\n"
        assertEquals(
            "https://cdn.example.com/ep/subs/en.m3u8",
            ExternalPlayer.hlsSubtitleRenditionUrl(
                master, "https://cdn.example.com/ep/master.m3u8"
            )
        )
    }
    @Test fun softEmbeddedServerNeverBorrows() {
        // Soft server with no files = embedded subs;
        // borrowing would double them.
        val embeddedSoft = VideoLink(
            url = "https://cdn.example.com/soft/index.m3u8",
            quality = "English Soft sub",
            subType = "soft"
        )
        val out = borrowSiblingSubtitles(
            listOf(subServer, embeddedSoft)
        )
        assertTrue(out[1].subtitleUrls.isEmpty())
        // Unknown type (remembered-hard shape) neither.
        val unknown = embeddedSoft.copy(
            quality = "Bird", subType = ""
        )
        assertTrue(
            borrowSiblingSubtitles(
                listOf(subServer, unknown)
            )[1].subtitleUrls.isEmpty()
        )
    }

    @Test fun donorHeadersRideWithBorrowedFiles() {
        val donor = subServer.copy(
            headers = mapOf("Referer" to "https://donor.example/")
        )
        val dub = borrowSiblingSubtitles(
            listOf(donor, dubServer)
        )[1]
        assertEquals(
            "https://donor.example/",
            dub.borrowedSubtitleHeaders["Referer"]
        )
    }

    @Test fun donorWithMostLanguagesWins() {
        val oneLangJapanese = subServer.copy(
            quality = "Japanese Soft sub",
            subtitleUrls = listOf(
                "English" to "https://cdn.example.com/en.vtt"
            )
        )
        val manyLangs = subServer.copy(
            url = "https://cdn.example.com/multi/index.m3u8",
            quality = "Multi Soft sub",
            subtitleUrls = listOf(
                "English" to "https://cdn.example.com/en.vtt",
                "Hindi" to "https://cdn.example.com/hi.vtt",
                "Spanish" to "https://cdn.example.com/es.vtt"
            )
        )
        val dub = borrowSiblingSubtitles(
            listOf(oneLangJapanese, manyLangs, dubServer)
        )[2]
        assertEquals(3, dub.subtitleUrls.size)
    }

    @Test fun qualityGroupLanguageHonest() {
        // KickAssAnime shape: Japanese audio stated.
        val kickAss = VideoLink(
            url = "https://cdn.example.com/vid/index.m3u8",
            quality = "VidStreaming · Japanese Soft sub · " +
                "Japanese audio · Subtitles: English, Hindi",
            subType = "soft"
        )
        assertEquals(
            "Japanese · Soft sub",
            qualityGroupLabel(kickAss, "soft")
        )
        // Title language alone on Soft = subtitle lang.
        val englishSoft = kickAss.copy(
            quality = "English Soft sub · Vid"
        )
        assertEquals(
            "Soft sub · English subtitles",
            qualityGroupLabel(englishSoft, "soft")
        )
        // AniDB bare codes stay audio-first.
        assertEquals(
            "Japanese · Soft sub",
            qualityGroupLabel(subServer, "soft")
        )
        assertEquals(
            "English · Dub",
            qualityGroupLabel(dubServer, "dub")
        )
    }

    @Test fun startOffsetAfterVersion() {
        val media = "#EXTM3U\n#EXT-X-VERSION:3\n" +
            "#EXT-X-TARGETDURATION:10\n" +
            "#EXTINF:10.0,\nseg1.ts\n#EXT-X-ENDLIST\n"
        val out = ExternalStreamProxy.withStartOffset(
            media, 61_000L
        )
        val lines = out.lines()
        assertTrue(
            lines.indexOfFirst {
                it.startsWith("#EXT-X-VERSION")
            } < lines.indexOfFirst {
                it.startsWith("#EXT-X-START")
            }
        )
        assertTrue(
            lines.indexOfFirst {
                it.startsWith("#EXT-X-START")
            } < lines.indexOfFirst {
                it.startsWith("#EXTINF")
            }
        )
    }

    @Test fun subtitlesOffPromotesNoEmbeddedDefault() {
        val master = "#EXTM3U\n" +
            "#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"s\"," +
            "NAME=\"English\",LANGUAGE=\"en\"," +
            "DEFAULT=YES,AUTOSELECT=YES," +
            "URI=\"subs/en.m3u8\"\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=1,SUBTITLES=\"s\"\n" +
            "v.m3u8\n"
        val off = ExternalStreamProxy.rewritePlaylist(
            master, "https://cdn.example.com/ep/master.m3u8",
            preferredSubLang = "off",
            subtitlesOff = true
        ) { it }
        assertFalse(off.contains("DEFAULT=YES"))
        val on = ExternalStreamProxy.rewritePlaylist(
            master, "https://cdn.example.com/ep/master.m3u8",
            preferredSubLang = "English"
        ) { it }
        assertTrue(on.contains("DEFAULT=YES"))
    }

}
