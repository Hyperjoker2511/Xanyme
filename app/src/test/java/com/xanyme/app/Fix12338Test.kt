package com.xanyme.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.StreamWalkPolicy
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Headers
import org.junit.Test
import java.io.File

/**
 * 1.23.38 crash split (Gemini VerifyError):
 * PlayerCore took 31 parameters and captured
 * hundreds of locals, so its dex method needed
 * 466+ registers and ART rejected it on play.
 * The split is Args + Controller (state/methods)
 * + PlayerUnlockEffect + PlayerContent, with
 * PlayerCore itself a thin one-argument shell.
 * Behaviour is unchanged; this contract pins the
 * shape so the union-capture cannot creep back.
 */
class Fix12338Test {

    private fun playerScreen(): String {
        val candidates = listOf(
            File("src/main/java/com/xanyme/app/ui/screens/PlayerScreen.kt"),
            File("app/src/main/java/com/xanyme/app/ui/screens/PlayerScreen.kt"),
            File("../app/src/main/java/com/xanyme/app/ui/screens/PlayerScreen.kt")
        )
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("PlayerScreen.kt not found")
    }

    @Test fun narrowUnlockDoneEffectOnly() {
        val src = playerScreen()
        // Signature and remember helpers stay:
        // no broad Args/Controller/Content split.
        assertFalse(src.contains("PlayerCoreArgs"))
        assertFalse(src.contains("PlayerController"))
        assertTrue(src.contains(
            "PlayerUnlockDoneEffect(unlockDoor)"))
        val helper = java.io.File(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerUnlockEffect.kt"
        ).readText()
        assertTrue(helper.contains(
            "internal fun PlayerUnlockDoneEffect("))
        assertTrue(helper.contains(
            "SourceWebUnlock.completed"))
        assertTrue(helper.contains(
            "shouldRetrySameSource"))
        // UnlockDone collection left PlayerCore.
        assertFalse(src.contains("val unlockDone by"))
    }

    @Test fun dedupeTwinsExactSet() {
        fun v(
            url: String = "https://cdn.example/v.m3u8",
            headers: Headers? = null,
            internalData: String = "",
            memo: JsonObject = JsonObject(emptyMap()),
            audios: List<Track> = emptyList()
        ) = Video(
            videoUrl = url, videoTitle = "720p",
            resolution = 720, headers = headers,
            audioTracks = audios,
            internalData = internalData, memo = memo,
            initialized = true
        )
        val twins = listOf(
            v(),
            v(url = "https://cdn.example/other.m3u8"),
            v(headers = Headers.headersOf(
                "Cookie", "session=abc")),
            // Codec/action fact only in internalData.
            v(internalData = "codec=h265"),
            // Codec fact only in memo.
            v(memo = JsonObject(mapOf(
                "codec" to JsonPrimitive("av1")))),
            v(audios = listOf(
                Track("https://cdn.example/hi.m4a", "hi")))
        )
        // Exact set: all six survive dedupe; an
        // exact copy of the first does not add one.
        val keys = (twins + v()).map {
            ExtensionBridge.videoDedupeKey(it)
        }.toSet()
        assertEquals(6, keys.size)
    }

    @Test fun downloadOriginNeverStrikesOrParks() {
        val p = StreamWalkPolicy
        val download = StreamWalkPolicy.RoadOrigin.DOWNLOAD
        assertFalse(p.originManual(download))
        assertFalse(p.strikeAllowed(download, false, false))
        assertFalse(p.parkDroppedAllowed(download))
        // Only actual Play/Tap park a dropped row.
        assertEquals(
            listOf(true, true, false, false, false, false),
            StreamWalkPolicy.RoadOrigin.values()
                .map { p.parkDroppedAllowed(it) }
        )
    }
}

class Fix12338TracksTest {
    @Test fun masterCodecAudioTwinsExact() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720,CODECS="avc1.64001f,mp4a.40.2",AUDIO="aud-en",SUBTITLES="sub-en"
            720-avc.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720,CODECS="hvc1.1.6,mp4a.40.2",AUDIO="aud-hi",SUBTITLES="sub-en"
            720-hevc.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720,CODECS="avc1.64001f,mp4a.40.2",AUDIO="aud-en",SUBTITLES="sub-en"
            720-avc.m3u8
        """.trimIndent()
        val rows = com.xanyme.app.data.StreamWalkPolicy
            .parseMasterRenditions(master)
        // Exact duplicate collapses; codec/audio
        // twin stays. Exact set, not contains.
        org.junit.Assert.assertEquals(
            listOf("aud-en", "aud-hi"),
            rows.map { it.audioGroup }.sorted()
        )
        org.junit.Assert.assertEquals(2, rows.size)
        org.junit.Assert.assertEquals(
            2, rows.map { it.identity }.distinct().size
        )
    }

    @Test fun renditionCharacteristicsExact() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="s",NAME="English",LANGUAGE="en-US",URI="en.vtt"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="s",NAME="English SDH",LANGUAGE="en-US",CHARACTERISTICS="public.accessibility.describes-music-and-sound",URI="en.vtt"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="s",NAME="English Forced",LANGUAGE="en-GB",FORCED=YES,AUTOSELECT=YES,URI="en.vtt"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Hindi",LANGUAGE="hi",CHANNELS="2",URI="hi.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Hindi 5.1",LANGUAGE="hi",CHANNELS="6",URI="hi.m3u8"
        """.trimIndent()
        val rows = com.xanyme.app.data
            .parseHlsMediaRenditions(master)
        org.junit.Assert.assertEquals(5, rows.size)
        org.junit.Assert.assertEquals(
            5, rows.map { it.identity }.distinct().size
        )
        org.junit.Assert.assertEquals(
            listOf(false, false, true, false, false),
            rows.map { it.forced }
        )
    }

    @Test fun rangeIntegrityExact() {
        val p: (String?) -> Pair<Long?, Long?> =
            { com.xanyme.app.data.parseContentRange(it) }
        org.junit.Assert.assertEquals(
            100L to 500L, p("bytes 100-499/500")
        )
        org.junit.Assert.assertEquals(
            null to 500L, p("bytes */500")
        )
        org.junit.Assert.assertTrue(
            com.xanyme.app.data.range416ProvesWhole(
                500, "bytes */500"
            )
        )
        org.junit.Assert.assertFalse(
            com.xanyme.app.data.range416ProvesWhole(
                499, "bytes */500"
            )
        )
        org.junit.Assert.assertFalse(
            com.xanyme.app.data.range416ProvesWhole(
                500, null
            )
        )
    }

    @Test fun indianLanguagesExact() {
        val c: (String?) -> String? = {
            com.xanyme.app.data.StreamEngine
                .canonicalLanguage(it)
        }
        org.junit.Assert.assertEquals(
            listOf(
                "Marathi", "Marathi", "Punjabi",
                "Punjabi", "Urdu", "Urdu", "Odia",
                "Assamese"
            ),
            listOf(
                c("mr"), c("mar"), c("pa"), c("pan"),
                c("ur"), c("urd"), c("or"), c("as")
            )
        )
    }
}

class Fix12338AuditTest {
    @Test fun languageCodesExact() {
        val f: (String) -> String? = {
            com.xanyme.app.ui.screens
                .subtitleLanguageCode(it)
        }
        org.junit.Assert.assertEquals(
            listOf("mr", "pa", "ur", "gu", "or",
                "as", "en-US", "pt-BR"),
            listOf(
                f("Marathi"), f("Punjabi"),
                f("Urdu"), f("Gujarati"),
                f("Odia"), f("Assamese"),
                f("en-US"), f("pt-BR")
            )
        )
    }

    @Test fun signedShapesExact() {
        val f: (String) -> Boolean = {
            com.xanyme.app.data.StreamWalkPolicy
                .looksSignedUrl(it)
        }
        org.junit.Assert.assertEquals(
            listOf(true, true, true, true, true,
                true, false, false),
            listOf(
                f("https://x/v.m3u8?exp=1&policy=a"),
                f("https://x/v.m3u8?md5=a"),
                f("https://x/token/a/v.m3u8"),
                f("https://x/v.m3u8?x-goog-signature=a"),
                f("https://x/v.m3u8?auth_key=a"),
                f("https://x/v.m3u8?a=1;token=b"),
                f("https://x/v.m3u8?quality=720"),
                f("https://x/v.m3u8")
            )
        )
    }
}
