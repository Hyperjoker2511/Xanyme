package com.xanyme.app

import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.cleanSubtitleLabel
import com.xanyme.app.ui.screens.parseSubType
import com.xanyme.app.ui.screens.sortLibraryEntries
import com.xanyme.app.ui.screens.subTypeLabel
import com.xanyme.app.ui.screens.videoLinkLabel
import com.xanyme.app.data.LibraryEntry
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 1.22.7 guards (rows 68-73 + customization): sub-type parsing
 * and plain server labels, subtitle label cleaning, library
 * sort. NOT run in the slim [skip-tests] gate.
 */
class Regression1227ContractTest {

    @Test
    fun subTypeParsedFromServerTitle() {
        assertEquals("soft", parseSubType("SUB HD-2", false))
        assertEquals("dub", parseSubType("DUB HD-1", false))
        assertEquals("hard", parseSubType("H-SUB HD-1", false))
        assertEquals("hard", parseSubType("Hardsub 1080p", true))
        assertEquals("soft", parseSubType("HD-1", true))
        assertEquals("", parseSubType("HD-1", false))
    }

    @Test
    fun serverLabelsSayTypeAndServer() {
        fun link(quality: String, subType: String, res: Int?) =
            VideoLink(
                url = "https://example.invalid/v",
                quality = quality, subType = subType,
                hardSubbed = subType == "hard", resolution = res
            )
        assertEquals(
            "Soft sub · HD-2 · 1080p",
            videoLinkLabel(link("SUB HD-2", "soft", 1080))
        )
        assertEquals(
            "Hard sub · 1080p",
            videoLinkLabel(link("H-SUB 1080p", "hard", 1080))
        )
        assertEquals(
            "Dub · 1080p",
            videoLinkLabel(link("DUB 1080p", "dub", 1080))
        )
        // Two 1080p rows are never identical twins.
        // 1.22.11 (row 98): unknown type is named plainly.
        assertEquals(
            "Type not stated · HD-1 · 720p",
            videoLinkLabel(link("HD-1", "", 720))
        )
        assertEquals("Hard sub", subTypeLabel("hard"))
        assertEquals("Type not stated", subTypeLabel(""))
    }

    @Test
    fun subtitleLabelsArePlainLanguageWords() {
        assertEquals("English", cleanSubtitleLabel("English soft sub"))
        assertEquals("English", cleanSubtitleLabel("en"))
        assertEquals("Hindi", cleanSubtitleLabel("Hindi Dub"))
        // Doubt review: non-listed language + type words must
        // canonicalise to the plain name or twins never merge.
        assertEquals("Spanish", cleanSubtitleLabel("Spanish subs"))
        assertEquals("Spanish", cleanSubtitleLabel("es"))
        assertEquals("hard", parseSubType("HSUB 720p", false))
        assertEquals("dub", parseSubType("Dubbed HD-1", true))
    }

    @Test
    fun librarySortOrders() {
        fun entry(id: Int, title: String, score: Int?, updated: Long) =
            LibraryEntry(
                mediaId = id, title = title, coverUrl = null,
                status = "WATCHING",
                score = score, updatedAt = updated
            )
        val entries = listOf(
            entry(1, "Beta", 90, 100L),
            entry(2, "alpha", 70, 300L),
            entry(3, "Gamma", null, 200L)
        )
        assertEquals(
            listOf(2, 3, 1),
            sortLibraryEntries(entries, "recent").map { it.mediaId }
        )
        assertEquals(
            listOf(2, 1, 3),
            sortLibraryEntries(entries, "az").map { it.mediaId }
        )
        assertEquals(
            listOf(1, 2, 3),
            sortLibraryEntries(entries, "score").map { it.mediaId }
        )
    }
}
