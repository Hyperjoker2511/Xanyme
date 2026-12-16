package com.xanyme.app

import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.effectiveSubType
import com.xanyme.app.ui.screens.encodeQualityTypeMemory
import com.xanyme.app.ui.screens.parseQualityTypeMemory
import com.xanyme.app.ui.screens.parseSubType
import com.xanyme.app.ui.screens.qualityTypeMemoryKey
import com.xanyme.app.ui.screens.videoLinkLabel
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 1.22.11 player guards (rows 97-99): quality type
 * evidence + honest unknown labels. Focus behaviour
 * (panel exit, Skip reach) is device-proof; these pin
 * the pure derivations it rides on.
 */
class Regression12211ContractTest {

    private fun link(
        quality: String,
        subType: String = "",
        res: Int? = 1080,
        subtitleUrls: List<Pair<String, String>> = emptyList(),
        audioUrls: List<Pair<String, String>> = emptyList()
    ) = VideoLink(
        url = "https://example.invalid/v",
        quality = quality, subType = subType,
        hardSubbed = subType == "hard", resolution = res,
        subtitleUrls = subtitleUrls, audioUrls = audioUrls
    )

    @Test
    fun urlAndTrackEvidenceNamesType() {
        // URL path tokens are the source's own words.
        assertEquals(
            "dub",
            parseSubType(
                "HD-1", false,
                urlEvidence = "https://cdn.example/dub/1080/index.m3u8"
            )
        )
        assertEquals(
            "hard",
            parseSubType(
                "HD-1", false,
                urlEvidence = "https://cdn.example/hsub/1080/index.m3u8"
            )
        )
        assertEquals(
            "soft",
            parseSubType(
                "HD-1", false,
                urlEvidence = "https://cdn.example/soft-sub/1080/index.m3u8"
            )
        )
        // A CDN name merely containing the letters is not
        // evidence: whole tokens only.
        assertEquals(
            "",
            parseSubType(
                "HD-1", false,
                urlEvidence = "https://dubbedcdn.example/subway/1080/index.m3u8"
            )
        )
        // Conflicting URL tokens prove nothing.
        assertEquals(
            "",
            parseSubType(
                "HD-1", false,
                urlEvidence = "https://cdn.example/sub/dub/index.m3u8"
            )
        )
        assertEquals("soft", parseSubType("Multi-Sub HD-1", false))
        // Dual explicit markers: no single type invented,
        // and the row keeps the source's own words.
        assertEquals("", parseSubType("Soft Sub / Dub HD-1", false))
        assertEquals(
            "Type not stated · Soft Sub Dub HD-1 · 1080p",
            videoLinkLabel(link("Soft Sub / Dub HD-1", ""))
        )
    }

    @Test
    fun embeddedAndRememberedEvidence() {
        val unknown = link("HD-1")
        assertEquals("", effectiveSubType(unknown))
        assertEquals(
            "soft",
            effectiveSubType(unknown, embeddedTextTracks = true)
        )
        // Dub-language audio with no original beside it.
        assertEquals(
            "dub",
            effectiveSubType(
                unknown, embeddedAudioLangs = listOf("en")
            )
        )
        // Multi-audio with the original present proves
        // nothing on its own.
        assertEquals(
            "",
            effectiveSubType(
                unknown,
                embeddedAudioLangs = listOf("ja", "en")
            )
        )
        assertEquals(
            "hard",
            effectiveSubType(unknown, remembered = "hard")
        )
        // The link's own files outrank memory.
        assertEquals(
            "soft",
            effectiveSubType(
                link(
                    "HD-1",
                    subtitleUrls = listOf("en" to "https://x/s.vtt")
                ),
                remembered = "dub"
            )
        )
        // Label carries the effective type.
        assertEquals(
            "Dub · HD-1 · 1080p",
            videoLinkLabel(unknown, "dub")
        )
        assertEquals(
            "Type not stated · HD-1 · 1080p",
            videoLinkLabel(unknown, "")
        )
    }

    @Test
    fun qualityTypeMemoryRoundTrips() {
        val key = qualityTypeMemoryKey("My Source", "HD-1 1080p")
        val memory = mapOf(key to "soft", "bad" to "nope")
        val parsed = parseQualityTypeMemory(
            encodeQualityTypeMemory(memory)
        )
        assertEquals("soft", parsed[key])
        assertEquals(null, parsed["bad"])
        assertEquals(
            emptyMap<String, String>(),
            parseQualityTypeMemory(null)
        )
        // Same source + same title on different hosts are
        // different servers: a type proved on one must not
        // label the other (fresh review).
        val hardHost = qualityTypeMemoryKey(
            "My Source", "1080p", "https://hard.example.com/v/1.m3u8"
        )
        val softHost = qualityTypeMemoryKey(
            "My Source", "1080p", "https://soft.example.com:8443/v/2.m3u8?x=1"
        )
        assertEquals(false, hardHost == softHost)
        assertEquals(
            "hard",
            parseQualityTypeMemory(
                encodeQualityTypeMemory(mapOf(hardHost to "hard"))
            )[hardHost]
        )
    }
}
