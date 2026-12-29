package com.xanyme.app

import com.xanyme.app.data.DownloadItem
import com.xanyme.app.data.DownloadState
import com.xanyme.app.data.cornerBadgeLabel
import com.xanyme.app.data.downloadBadges
import com.xanyme.app.ui.screens.historyTotalsLabel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Aperture batch B (mobile adopt): single badge, CW undo
 *  road, watched-up-to-here, library filter, history
 *  totals, download badges. */
class ApertureMobileBatchContractTest {
    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        return File(root, path).readText()
    }

    @Test
    fun singleCornerBadgeRule() {
        assertEquals("Airing", cornerBadgeLabel("RELEASING", "TV", 12))
        assertEquals("Movie", cornerBadgeLabel("FINISHED", "MOVIE", 1))
        assertEquals("12 eps", cornerBadgeLabel("FINISHED", "TV", 12))
        assertNull(cornerBadgeLabel("FINISHED", "TV", 1))
        assertNull(cornerBadgeLabel(null, null, null))
        val common = src("ui/components/Common.kt")
        assertTrue(common.contains("Single corner badge discipline"))
    }

    @Test
    fun historyTotals() {
        assertEquals(
            "12 episodes · 3 shows watched on this device",
            historyTotalsLabel(12, 3)
        )
        assertEquals(
            "1 episode · 1 show watched on this device",
            historyTotalsLabel(1, 1)
        )
        assertTrue(historyTotalsLabel(0, 0).contains("newest first"))
    }

    @Test
    fun downloadBadgesOnlyWhenKnown() {
        fun item(res: Int?, subs: List<String>) = DownloadItem(
            id = "x", mediaId = 1, title = "T", coverUrl = null,
            episodeNumber = 1, episodeTitle = "", sourceId = "",
            animeUrl = "", episodeUrl = "",
            state = DownloadState.DONE, downloadedBytes = 1,
            totalBytes = 1, localPath = null, plainError = null,
            createdAt = 0, subtitlePaths = subs, resolution = res
        )
        assertEquals(listOf("720p", "CC"), downloadBadges(item(720, listOf("a.vtt"))))
        assertEquals(listOf("CC"), downloadBadges(item(null, listOf("a.vtt"))))
        assertEquals(emptyList<String>(), downloadBadges(item(null, emptyList())))
    }

    @Test
    fun cwUndoAndWatchedUpToHereAndLibraryFilter() {
        val cw = src("data/ContinueWatching.kt")
        assertTrue(cw.contains("fun undismiss("))
        val details = src("ui/screens/DetailsScreen.kt")
        assertTrue(details.contains("Watched up to here"))
        val library = src("ui/screens/LibraryScreen.kt")
        assertTrue(library.contains("phoneTitleFilter"))
        assertTrue(library.contains("library.size > 24"))
    }
}
