package com.xanyme.app

import com.xanyme.app.data.ChapterMark
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.borrowAfterNoTextProof
import com.xanyme.app.ui.screens.borrowSiblingSubtitles
import com.xanyme.app.ui.screens.noSubtitlePlayerNote
import com.xanyme.app.ui.screens.rankedSubtitleDonors
import com.xanyme.app.ui.screens.subtitleDonorChoices
import com.xanyme.app.ui.screens.subtitleEncodeMatch
import org.junit.Assert.assertTrue
import com.xanyme.app.data.streamHeadersFor
import com.xanyme.app.data.subtitleHeadersFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 1.22.67 Anistream play fix: borrowed subtitle headers
 * apply to subtitle files ONLY. The stream keeps its own
 * stated Referer/Origin/UA byte-exact (Nero Dub wants
 * animex.one; donor Yuki wants megaplay.buzz — merging
 * donor identity over the stream killed playback).
 * Routing wiring in PlayerScreen.prepare is traced,
 * device proof owed.
 */
class BorrowedSubtitleHeadersContractTest {

    private val neroDub = VideoLink(
        url = "https://s-91.megavid.se/master.m3u8",
        quality = "Nero (Dub)",
        headers = mapOf(
            "Referer" to "https://animex.one/",
            "User-Agent" to "UA-stream"
        ),
        subtitleUrls = listOf(
            "English" to "https://subs.example/en.vtt"
        ),
        borrowedSubtitlesFrom = "Yuki (Sub)",
        borrowedSubtitleHeaders = mapOf(
            "Referer" to "https://megaplay.buzz/",
            "Origin" to "https://megaplay.buzz",
            "User-Agent" to "UA-donor",
            "Cookie" to "donor-cookie-must-not-ride"
        )
    )

    @Test fun streamKeepsOwnHeadersByteExact() {
        assertEquals(neroDub.headers, streamHeadersFor(neroDub))
        assertFalse(
            streamHeadersFor(neroDub).values
                .any { it.contains("megaplay") }
        )
    }

    @Test fun subtitleFilesGetDonorIdentityOnly() {
        val headers = subtitleHeadersFor(neroDub)
        assertEquals("https://megaplay.buzz/", headers["Referer"])
        assertEquals("https://megaplay.buzz", headers["Origin"])
        assertEquals("UA-donor", headers["User-Agent"])
        // Non-identity donor headers never ride.
        assertFalse(headers.containsKey("Cookie"))
    }

    @Test fun ownFileLinkUnchanged() {
        val own = neroDub.copy(
            borrowedSubtitlesFrom = "",
            borrowedSubtitleHeaders = emptyMap()
        )
        assertEquals(own.headers, streamHeadersFor(own))
        assertEquals(own.headers, subtitleHeadersFor(own))
    }

    @Test fun donorExactIdentityDropsRecipientIdentity() {
        // Donor states Origin only: recipient Referer/UA
        // must not ride beside it (mixed identity).
        val link = neroDub.copy(
            borrowedSubtitleHeaders = mapOf(
                "Origin" to "https://megaplay.buzz"
            )
        )
        val headers = subtitleHeadersFor(link)
        assertEquals("https://megaplay.buzz", headers["Origin"])
        assertFalse(headers.keys.any { it.equals("Referer", true) })
        assertFalse(
            headers.keys.any { it.equals("User-Agent", true) }
        )
    }

    @Test fun donorIdentityReplacesCaseInsensitively() {
        val link = neroDub.copy(
            headers = mapOf(
                "referer" to "https://animex.one/",
                "X-Custom" to "keep-me"
            )
        )
        val headers = subtitleHeadersFor(link)
        assertEquals(
            1,
            headers.keys.count { it.equals("Referer", true) }
        )
        assertEquals("https://megaplay.buzz/", headers["Referer"])
        assertEquals("keep-me", headers["X-Custom"])
    }

    // 1.23.27 donor matching: same server family beats
    // a many-language donor from another encode.
    @Test fun sameFamilyDonorBeatsMostLanguages() {
        val dub = VideoLink(
            url = "https://cdn.example/yuki-dub.m3u8",
            quality = "Yuki Dub",
            subType = "dub"
        )
        val yukiSoft = VideoLink(
            url = "https://cdn.example/yuki-sub.m3u8",
            quality = "Yuki Soft sub",
            subtitleUrls = listOf(
                "English" to "https://subs.example/yuki-en.vtt"
            ),
            subType = "soft"
        )
        val manyLangs = VideoLink(
            url = "https://other.example/multi.m3u8",
            quality = "Other Soft sub",
            subtitleUrls = listOf(
                "English" to "https://subs.example/o-en.vtt",
                "Hindi" to "https://subs.example/o-hi.vtt",
                "Spanish" to "https://subs.example/o-es.vtt"
            ),
            subType = "soft"
        )
        val out = borrowSiblingSubtitles(
            listOf(manyLangs, yukiSoft, dub)
        )
        assertEquals(
            listOf(
                "English" to
                    "https://subs.example/yuki-en.vtt"
            ),
            out[2].subtitleUrls
        )
        assertTrue(
            out[2].borrowedSubtitlesFrom.contains("Yuki")
        )
    }

    // Chapter/OP/duration-proxy match beats language
    // count: cues for a cut 90 s longer would drift.
    @Test fun encodeMatchBeatsLanguageCount() {
        fun marks(opStart: Double, end: Double) = listOf(
            ChapterMark(opStart, opStart + 90.0, "OP", "Opening"),
            ChapterMark(opStart + 90.0, end, "Episode", "Other")
        )
        val dub = VideoLink(
            url = "https://cdn.example/dub.m3u8",
            quality = "Bird Dub",
            subType = "dub",
            timestamps = marks(10.0, 1420.0)
        )
        val closeDonor = VideoLink(
            url = "https://a.example/sub.m3u8",
            quality = "Alpha Soft sub",
            subtitleUrls = listOf(
                "English" to "https://subs.example/a-en.vtt"
            ),
            subType = "soft",
            timestamps = marks(11.0, 1421.0)
        )
        val farDonor = VideoLink(
            url = "https://b.example/sub.m3u8",
            quality = "Beta Soft sub",
            subtitleUrls = listOf(
                "English" to "https://subs.example/b-en.vtt",
                "Hindi" to "https://subs.example/b-hi.vtt",
                "Spanish" to "https://subs.example/b-es.vtt"
            ),
            subType = "soft",
            timestamps = marks(100.0, 1510.0)
        )
        assertEquals(
            0, subtitleEncodeMatch(dub, closeDonor).first
        )
        assertEquals(
            3, subtitleEncodeMatch(dub, farDonor).first
        )
        val ranked = rankedSubtitleDonors(
            listOf(farDonor, closeDonor, dub), dub
        )
        assertEquals(closeDonor.url, ranked.first().url)
        // Unknown-language files ride in donor order.
        val unknownDonor = closeDonor.copy(
            subtitleUrls = listOf(
                "und" to "https://subs.example/und.vtt",
                "English" to "https://subs.example/a-en.vtt"
            )
        )
        val borrowed = borrowSiblingSubtitles(
            listOf(unknownDonor, dub)
        )[1]
        assertEquals(
            unknownDonor.subtitleUrls, borrowed.subtitleUrls
        )
    }

    // AniYT shape: generic Sub, no files — eligible in
    // the loaded set, no proof wait, no toast dead end.
    @Test fun aniYtGenericSubBorrowsFromLoadedDonor() {
        val aniYt = VideoLink(
            url = "https://cdn.example/aniyt.m3u8",
            quality = "AniYT Sub",
            subType = "sub"
        )
        val donor = VideoLink(
            url = "https://cdn.example/yuki.m3u8",
            quality = "Yuki Soft sub",
            subtitleUrls = listOf(
                "English" to "https://subs.example/en.vtt"
            ),
            subType = "soft"
        )
        val out = borrowSiblingSubtitles(listOf(donor, aniYt))
        assertEquals(1, out[1].subtitleUrls.size)
        assertTrue(out[1].borrowedSubtitlesFrom.isNotBlank())
        // Donor choice is offerable by name; the note
        // names the next action either way.
        val choices = subtitleDonorChoices(
            listOf(donor, aniYt), aniYt
        )
        assertEquals(1, choices.size)
        assertTrue(choices[0].second.contains("Yuki"))
        // 1.23.28 wording: the note sends the viewer
        // to Subtitles to load from the named donor
        // (generic Sub is first-class, no dead end).
        assertEquals(
            "No subtitles on this server \u2014 tap " +
                "Subtitles to load from " +
                choices[0].second + ".",
            noSubtitlePlayerNote(
                "sub", false, false, choices[0].second
            )
        )
        assertEquals(
            "No subtitles on this server \u2014 open " +
                "Subtitles to pick a donor server, or " +
                "switch server in Quality.",
            noSubtitlePlayerNote("sub", false, false)
        )
    }

    // Proof of no text re-runs donor search over the
    // loaded set only; without proof a Soft server
    // keeps its (embedded) subtitles un-doubled.
    @Test fun proofOfNoTextRetriggersLoadedDonorSearch() {
        val soft = VideoLink(
            url = "https://cdn.example/soft.m3u8",
            quality = "Bird Soft sub",
            subType = "soft"
        )
        val donor = VideoLink(
            url = "https://cdn.example/donor.m3u8",
            quality = "Yuki Soft sub",
            subtitleUrls = listOf(
                "English" to "https://subs.example/en.vtt"
            ),
            subType = "soft"
        )
        assertTrue(
            borrowSiblingSubtitles(listOf(donor, soft))[1]
                .subtitleUrls.isEmpty()
        )
        val after = borrowAfterNoTextProof(
            listOf(donor, soft), soft.url
        )
        assertEquals(1, after[1].subtitleUrls.size)
        // Blank proof never borrows.
        assertTrue(
            borrowAfterNoTextProof(listOf(donor, soft), "")[1]
                .subtitleUrls.isEmpty()
        )
    }
}
