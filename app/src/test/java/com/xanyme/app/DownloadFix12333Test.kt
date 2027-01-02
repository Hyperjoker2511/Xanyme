package com.xanyme.app

import com.xanyme.app.data.detectSubtitleExtension
import com.xanyme.app.data.isDashContentType
import com.xanyme.app.data.isDashManifestUrl
import com.xanyme.app.data.looksLikeDashManifest
import com.xanyme.app.data.parseHlsMediaRenditions
import com.xanyme.app.data.statedSubtitleExtension
import com.xanyme.app.data.stripHlsAttribute
import com.xanyme.app.data.subtitleContentLooksValid
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.23.33: downloads must never finish DONE silent or as a
 *  manifest. Pure guards + the wiring contract. */
class DownloadFix12333Test {

    @Test fun dashManifestIsRecognisedEveryWayItArrives() {
        assertTrue(isDashManifestUrl("https://x.test/v/manifest.mpd"))
        assertTrue(isDashManifestUrl("https://x.test/v.MPD?token=1"))
        assertFalse(isDashManifestUrl("https://x.test/v.mp4"))
        assertFalse(isDashManifestUrl("https://x.test/mpd/video"))
        assertTrue(isDashContentType("application/dash+xml"))
        assertTrue(isDashContentType("video/vnd.mpeg.dash.mpd"))
        assertFalse(isDashContentType("video/mp4"))
        assertTrue(
            looksLikeDashManifest(
                "<?xml version=\"1.0\"?>\n" +
                    "<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\">"
            )
        )
        assertFalse(looksLikeDashManifest("#EXTM3U\n#EXT-X-VERSION:3"))
        assertFalse(looksLikeDashManifest(""))
    }

    @Test fun masterRenditionsAllParse() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Japanese, main",LANGUAGE="ja",DEFAULT=YES,URI="audio/ja.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",DEFAULT=NO,URI="audio/en.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="subs",NAME="English",LANGUAGE="en",URI="subs/en.m3u8"
            #EXT-X-MEDIA:TYPE=CLOSED-CAPTIONS,GROUP-ID="cc",NAME="CC",INSTREAM-ID="CC1"
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720,AUDIO="aud",SUBTITLES="subs"
            720.m3u8
        """.trimIndent()
        val r = parseHlsMediaRenditions(master)
        assertEquals(4, r.size)
        assertEquals("AUDIO", r[0].type)
        assertEquals("Japanese, main", r[0].name)
        assertTrue(r[0].isDefault)
        assertEquals("audio/ja.m3u8", r[0].uri)
        assertFalse(r[1].isDefault)
        assertEquals("SUBTITLES", r[2].type)
        assertNull(r[3].uri)
        // A group that could not land is unnamed, not dangled.
        assertEquals(
            "#EXT-X-STREAM-INF:BANDWIDTH=2500000,AUDIO=\"aud\"",
            stripHlsAttribute(
                "#EXT-X-STREAM-INF:BANDWIDTH=2500000," +
                    "SUBTITLES=\"subs\",AUDIO=\"aud\"",
                "SUBTITLES"
            )
        )
    }

    @Test fun subtitleSidecarContentIsValidated() {
        assertFalse(subtitleContentLooksValid(""))
        assertFalse(
            subtitleContentLooksValid(
                "<!DOCTYPE html><html><body>403</body></html>"
            )
        )
        assertFalse(subtitleContentLooksValid("not a subtitle"))
        assertEquals(
            ".vtt",
            detectSubtitleExtension("WEBVTT\n\n00:01.000 --> 00:02.000\nHi")
        )
        assertEquals(
            ".srt",
            detectSubtitleExtension("1\n00:00:01,000 --> 00:00:02,000\nHi")
        )
        assertEquals(
            ".ttml",
            detectSubtitleExtension(
                "<?xml version=\"1.0\"?><tt xmlns=\"http://www.w3.org/ns/ttml\">"
            )
        )
        assertEquals(
            ".ass",
            detectSubtitleExtension("[Script Info]\nTitle: x")
        )
        // TTML keeps its own extension, never renamed .vtt.
        assertEquals(
            ".ttml", statedSubtitleExtension("https://x.test/s.ttml?k=1")
        )
        assertEquals(
            ".dfxp", statedSubtitleExtension("https://x.test/s.dfxp")
        )
        assertNull(statedSubtitleExtension("https://x.test/s.bin"))
    }

    @Test fun engineNeverFinishesSilentOrManifest() {
        val engine = File(
            "src/main/java/com/xanyme/app/data/DownloadEngine.kt"
        ).readText()
        // DASH refused before transfer, in sniff, and at DONE.
        assertTrue(engine.contains("isDashManifestUrl(row.videoUrl)"))
        assertTrue(engine.contains("looksLikeDashManifest(readHead(file))"))
        // Master renditions are downloaded, default audio is
        // required, and the local master is what finishes.
        assertTrue(engine.contains("parseHlsMediaRenditions(text)"))
        assertTrue(engine.contains("requiredAudioUri"))
        assertTrue(engine.contains("\"master.m3u8\""))
        assertTrue(engine.contains("audioPaths"))
        // Re-resolution cannot sneak separate sound back in.
        assertTrue(
            engine.split("throw NotDownloadable(SEPARATE_AUDIO_PLAIN)")
                .size >= 3
        )
        // Subtitle sidecars validate content before counting.
        assertTrue(engine.contains("detectSubtitleExtension(readHead(part))"))
        val store = File(
            "src/main/java/com/xanyme/app/data/DownloadStore.kt"
        ).readText()
        assertTrue(store.contains("put(\"audioPaths\""))
        assertTrue(store.contains("optJSONArray(\"audioPaths\")"))
    }
}
