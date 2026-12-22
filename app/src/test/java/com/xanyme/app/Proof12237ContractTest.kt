package com.xanyme.app

import com.xanyme.app.data.ExternalStreamProxy
import com.xanyme.app.data.TrackRecovery
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.qualityRowIndices
import com.xanyme.app.ui.screens.videoLinkDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Universal shapes (1.22.37): every source/title, never
 * one title. Separate language videos, audioTracks /
 * subtitleTracks, HLS master split variants, DASH
 * adaptation sets, embedded-only, hard-sub separate
 * audio, soft-sub separate original, multi-audio +
 * multi-subtitle, same URL under several labels.
 */
class Proof12237ContractTest {

    private val variant =
        "https://cdn.example.com/hls/ep1/720p/index.m3u8?token=secret123"
    private val master = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Hindi",LANGUAGE="hi",URI="audio/hi.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Japanese",LANGUAGE="ja",URI="audio/ja.m3u8"
        #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="English",LANGUAGE="en",URI="subs/en.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=3500000,AUDIO="aud",SUBTITLES="sub"
        720p/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=800000,AUDIO="aud",SUBTITLES="sub"
        360p/index.m3u8
    """.trimIndent()

    @Test fun masterCandidatesBoundedAndQueryPreserved() {
        val c = TrackRecovery.masterCandidates(variant)
        assertTrue(c.size in 1..4)
        assertTrue(c.all { it.contains("token=secret123") })
        assertTrue(c.any { it.contains("master.m3u8") })
    }

    @Test fun verifiedMasterDonatesAllRenditions() {
        val r = TrackRecovery.parseVerifiedMaster(
            master,
            "https://cdn.example.com/hls/ep1/master.m3u8?token=secret123",
            variant
        )
        assertNotNull(r)
        assertEquals(2, r!!.audio.size)
        assertEquals(1, r.subs.size)
        assertTrue(r.audio.any { it.lang.contains("Hindi") })
    }

    @Test fun unverifiedMasterRejected() {
        // Same shape, different episode: must not donate.
        val r = TrackRecovery.parseVerifiedMaster(
            master,
            "https://cdn.example.com/hls/ep2/master.m3u8",
            variant
        )
        assertNull(r)
    }

    @Test fun masterAsHandedOverAccepted() {
        val url = "https://cdn.example.com/hls/ep1/master.m3u8"
        val r = TrackRecovery.parseVerifiedMaster(master, url, url)
        assertNotNull(r)
        assertEquals(2, r!!.audio.size)
    }

    @Test fun sameUrlSeveralLabelsKept() {
        val text = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Hindi",URI="audio/all.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Tamil",URI="audio/all.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=1,AUDIO="a"
            720p/index.m3u8
        """.trimIndent()
        val r = TrackRecovery.parseVerifiedMaster(
            text, "https://cdn.example.com/hls/ep1/master.m3u8", variant
        )
        assertEquals(2, r!!.audio.size)
    }

    @Test fun dashGenericAndBandwidthLabels() {
        val mpd = """
            <MPD><Period>
            <AdaptationSet mimeType="audio/mp4" lang="hi">
              <BaseURL>audio-hi.m4a</BaseURL>
              <Representation bandwidth="128000"/>
            </AdaptationSet>
            <AdaptationSet mimeType="audio/mp4">
              <BaseURL>audio-2.m4a</BaseURL>
              <Representation bandwidth="96000"/>
            </AdaptationSet>
            <AdaptationSet mimeType="text/vtt" lang="en">
              <BaseURL>subs-en.vtt</BaseURL>
            </AdaptationSet>
            <AdaptationSet mimeType="audio/mp4" lang="ja">
              <SegmentTemplate media="seg-${'$'}Number${'$'}.m4s"/>
            </AdaptationSet>
            </Period></MPD>
        """.trimIndent()
        val r = TrackRecovery.parseDashTracks(
            mpd, "https://cdn.example.com/ep1/manifest.mpd"
        )
        assertNotNull(r)
        assertEquals(2, r!!.audio.size)
        assertEquals(1, r.subs.size)
        assertTrue(r.audio.any { it.lang.contains("96 kbps") })
        assertTrue(r.result.contains("embedded-only"))
    }

    @Test fun redactedShapeHidesSecrets() {
        val shape = TrackRecovery.redactedShape(
            "https://cdn.example.com/hls/720p/" +
                "abcdef0123456789abcdef01/index.m3u8?token=secret123"
        )
        assertFalse(shape.contains("secret123"))
        assertFalse(shape.contains("abcdef0123456789"))
        assertTrue(shape.contains("<quality>"))
    }

    @Test fun externalMasterLanguageGroupsAndDedupe() {
        val text = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="g1",NAME="Japanese",URI="ja.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,AUDIO="g1",SUBTITLES="s1"
            v1080.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=900000,AUDIO="g2",SUBTITLES="s2"
            v360.m3u8
        """.trimIndent()
        val out = ExternalStreamProxy.rewritePlaylist(
            text, "https://example.com/master.m3u8",
            extraAudio = listOf(
                "Hindi" to "https://example.com/hi.m3u8",
                "Japanese" to "https://example.com/ja2.m3u8"
            ),
            extraSubs = listOf(
                "English" to "https://example.com/en.vtt"
            )
        ) { it }
        assertTrue(out.contains("LANGUAGE=\"hi\""))
        assertTrue(out.contains("LANGUAGE=\"en\""))
        // ONE group per type (1.22.39 dedupe, current
        // behaviour): injecting into every referenced
        // group multiplied VLC's track list. Existing
        // renditions and variant attrs merge into the
        // first group instead.
        assertTrue(out.contains("GROUP-ID=\"g1\""))
        assertFalse(out.contains("GROUP-ID=\"g2\""))
        assertFalse(out.contains("GROUP-ID=\"s2\""))
        assertFalse(out.contains("AUDIO=\"g2\""))
        assertFalse(out.contains("SUBTITLES=\"s2\""))
        assertTrue(out.contains("AUDIO=\"g1\""))
        assertTrue(out.contains("SUBTITLES=\"s1\""))
        // Existing Japanese not duplicated.
        assertEquals(
            1, Regex("NAME=\"Japanese\"").findAll(out).count()
        )
    }

    @Test fun perServerDetailCountsAndMissingSubs() {
        val link = VideoLink(
            url = "https://example.com/v.m3u8",
            quality = "VidStream 1080p Dub",
            subtitleUrls = listOf(
                "English" to "https://example.com/en.vtt",
                "Japanese" to "https://example.com/ja.vtt"
            ),
            audioUrls = listOf(
                "Hindi" to "https://example.com/hi.m3u8"
            ),
            subType = "dub"
        )
        val detail = videoLinkDetail(link, "dub")
        assertTrue(detail.contains("Audio"))
        assertTrue(detail.contains("Hindi"))
        assertTrue(detail.contains("English"))
        // Plain detail: audio + subtitle languages named,
        // no invented missing-language claim.
        assertTrue(detail.contains("Subtitles: English, Japanese"))
        assertFalse(detail.contains("No Hindi subtitles"))
    }

    @Test fun separateLanguageVideosNotCollapsed() {
        val hindi = VideoLink(
            url = "https://example.com/hi.m3u8",
            quality = "Hindi Dub VidStream 1080p",
            subType = "dub"
        )
        val tamil = VideoLink(
            url = "https://example.com/ta.m3u8",
            quality = "Tamil Dub VidStream 1080p",
            subType = "dub"
        )
        val rows = qualityRowIndices(
            listOf(hindi, tamil), listOf("dub", "dub"), 0
        )
        assertEquals(2, rows.size)
    }
}
