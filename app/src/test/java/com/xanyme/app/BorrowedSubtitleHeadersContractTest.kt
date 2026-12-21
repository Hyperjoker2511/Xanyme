package com.xanyme.app

import com.xanyme.app.data.VideoLink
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
}
