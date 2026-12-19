package com.xanyme.app

import com.xanyme.app.data.ExternalPlayer
import com.xanyme.app.data.ExternalStreamProxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.22.34 targeted contracts: external subtitle group
 *  attach (variant already names a SUBTITLES group), dub
 *  audio DEFAULT promotion, SRT conversion robustness.
 *  Pure seams; VLC/device behaviour is owner proof. */
class Proof12234ContractTest {

    private val masterWithExistingGroup = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="subs",NAME="English",LANGUAGE="en",DEFAULT=YES,AUTOSELECT=YES,URI="en.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Japanese",LANGUAGE="ja",DEFAULT=YES,AUTOSELECT=YES,URI="ja.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Hindi",LANGUAGE="hi",DEFAULT=NO,AUTOSELECT=NO,URI="hi.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720,SUBTITLES="subs",AUDIO="aud"
        v720.m3u8
    """.trimIndent()

    @Test fun chosenSubtitleAttachesToExistingGroup() {
        val out = ExternalStreamProxy.rewritePlaylist(
            masterWithExistingGroup,
            "https://host.example/master.m3u8",
            subtitleRenditionUrl =
                "http://127.0.0.1:9/s/t/subtitle.m3u8"
        ) { it }
        // Injected into the group variants already name,
        // never an unreferenced xanyme-subs group. The
        // chosen rendition carries the chosen language
        // name (1.22.40; blank preference = "Subtitles"),
        // never the old "Xanyme Subtitles" label.
        assertTrue(out.contains("GROUP-ID=\"subs\",NAME=\"Subtitles\""))
        assertFalse(out.contains("xanyme-subs"))
        assertFalse(out.contains("Xanyme Subtitles"))
        // Chosen is DEFAULT; embedded demoted but stays
        // AUTOSELECT so VLC still lists it.
        assertTrue(
            out.contains("NAME=\"Subtitles\",DEFAULT=YES,AUTOSELECT=YES")
        )
        assertFalse(out.contains("AUTOSELECT=NO"))
        assertTrue(out.contains("NAME=\"English\",LANGUAGE=\"en\",DEFAULT=NO"))
    }

    @Test fun chosenSubtitleCreatesGroupWhenNoneExists() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720
            v720.m3u8
        """.trimIndent()
        val out = ExternalStreamProxy.rewritePlaylist(
            master,
            "https://host.example/master.m3u8",
            subtitleRenditionUrl =
                "http://127.0.0.1:9/s/t/subtitle.m3u8"
        ) { it }
        assertTrue(out.contains("GROUP-ID=\"xanyme-subs\""))
        assertTrue(out.contains("SUBTITLES=\"xanyme-subs\""))
    }

    @Test fun dubAudioPromotedToDefault() {
        val out = ExternalStreamProxy.rewritePlaylist(
            masterWithExistingGroup,
            "https://host.example/master.m3u8",
            preferredAudioLang = "Hindi"
        ) { it }
        assertTrue(out.contains("NAME=\"Hindi\",LANGUAGE=\"hi\",DEFAULT=YES"))
        assertTrue(out.contains("NAME=\"Japanese\",LANGUAGE=\"ja\",DEFAULT=NO"))
    }

    @Test fun srtConversionPadsShortMilliseconds() {
        val srt = ExternalPlayer.subtitleTextToSrt(
            "WEBVTT\n\n00:01.5 --> 00:03.25\nHello\n"
        )
        assertEquals(
            "1\n00:00:01,500 --> 00:00:03,250\nHello\n\n",
            srt
        )
    }
}
