package com.xanyme.app

import com.xanyme.app.data.TitleMatcher
import com.xanyme.app.ui.screens.ServerLinkQuality
import com.xanyme.app.ui.screens.ServerVariantQuality
import com.xanyme.app.ui.screens.headerLadderFor
import com.xanyme.app.ui.screens.planServerQualities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.23.34 proof-failure fixtures: wrong anime,
 *  duplicate quality keys, header ladder. */
class Fix12334Test {
    private val apothecary = listOf(
        "The Apothecary Diaries",
        "Kusuriya no Hitorigoto"
    )

    @Test fun narutoNeverAcceptedForApothecary() {
        assertFalse(
            TitleMatcher.titleAccepted("Naruto", apothecary)
        )
        assertEquals(
            0.0,
            TitleMatcher.titleScore("Naruto", apothecary),
            0.001
        )
    }

    @Test fun alternateTitleAccepted() {
        assertTrue(
            TitleMatcher.titleAccepted(
                "Apothecary Diaries", apothecary
            )
        )
        assertTrue(
            TitleMatcher.titleAccepted(
                "Kusuriya no Hitorigoto", apothecary
            )
        )
    }

    @Test fun seasonMismatchRejected() {
        assertFalse(
            TitleMatcher.titleAccepted(
                "The Apothecary Diaries Season 2",
                apothecary
            )
        )
    }

    @Test fun sameHeightVariantsUniqueKeys() {
        val rows = planServerQualities(
            links = listOf(
                ServerLinkQuality(720, 0, false, "VidStreaming"),
                ServerLinkQuality(720, 1, false, "Mirror")
            ),
            variants = listOf(
                ServerVariantQuality(
                    720, false, false,
                    detail = "English", slotId = "s1",
                    title = "720p", bitrate = 2000
                ),
                ServerVariantQuality(
                    720, false, false,
                    detail = "Hindi", slotId = "s2",
                    title = "720p", bitrate = 1500
                )
            )
        )
        assertEquals(
            rows.size, rows.map { it.key }.distinct().size
        )
        assertTrue(rows.size >= 3)
    }

    @Test fun headerLadderHostThenCleanNoSecrets() {
        val ladder = headerLadderFor(
            "https://cdn.example.com/v.m3u8",
            mapOf(
                "Referer" to "https://embed.example/",
                "Cookie" to "x=1",
                "Authorization" to "Bearer y",
                "User-Agent" to "UA"
            )
        )
        assertEquals(2, ladder.size)
        assertEquals(
            "https://cdn.example.com/",
            ladder[0]["Referer"]
        )
        assertFalse(ladder[1].containsKey("Referer"))
        assertFalse(ladder[1].containsKey("Cookie"))
        assertFalse(ladder[1].containsKey("Authorization"))
        assertEquals("UA", ladder[1]["User-Agent"])
    }
}
