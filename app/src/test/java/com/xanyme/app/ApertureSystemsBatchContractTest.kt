package com.xanyme.app

import com.xanyme.app.data.Diagnostics
import com.xanyme.app.data.StreamWalkPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Aperture batch C: systems small borrowings. */
class ApertureSystemsBatchContractTest {

    @Test
    fun latencyEmaSeedsThenSmooths() {
        assertEquals(1_000L, StreamWalkPolicy.latencyEma(null, 1_000L))
        assertEquals(1_500L, StreamWalkPolicy.latencyEma(1_000L, 3_000L))
        assertEquals(120_000L, StreamWalkPolicy.latencyEma(null, 999_999L))
    }

    @Test
    fun cooldownOrdersLaterNeverDisables() {
        val order = StreamWalkPolicy.failoverOrder(
            picked = listOf(false, false, false),
            lastSuccessAtMs = listOf(900L, 0L, 0L),
            healthRank = listOf(0, 0, 0),
            latencyEmaMs = listOf(100L, 5_000L, 500L),
            coolingDown = listOf(true, false, false)
        )
        // Cooling source still present, just later;
        // latency breaks the remaining tie.
        assertEquals(listOf(2, 1, 0), order)
        // Manual pick still leads even while cooling.
        val picked = StreamWalkPolicy.failoverOrder(
            picked = listOf(true, false),
            lastSuccessAtMs = listOf(0L, 900L),
            healthRank = listOf(2, 0),
            coolingDown = listOf(true, false)
        )
        assertEquals(listOf(0, 1), picked)
    }

    @Test
    fun diagnosticsCategoriesAndCounts() {
        assertEquals("Playback", Diagnostics.categoryOf("Playback resolve"))
        assertEquals("Sources", Diagnostics.categoryOf("Source check"))
        assertEquals("System", Diagnostics.categoryOf("Window"))
        assertEquals(
            "3 reports · 1 playback · 1 sources · 1 system",
            Diagnostics.summaryCounts(
                listOf("Playback", "Source check", "Window")
            )
        )
        assertEquals(
            "No reports saved",
            Diagnostics.summaryCounts(emptyList())
        )
    }

    @Test
    fun backupPreviewAndNewerProgressWins() {
        val backup = File(
            "src/main/java/com/xanyme/app/data/Backup.kt"
        ).readText()
        assertTrue(backup.contains("suspend fun preview("))
        assertTrue(backup.contains("p.updatedAt >= existing.updatedAt"))
        val settings = File(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "SettingsScreen.kt"
        ).readText()
        assertTrue(settings.contains("Tap Restore again"))
        assertTrue(settings.contains("nothing is deleted"))
    }

    @Test
    fun skipThisVersionAndRememberedClear() {
        val sheet = File(
            "src/main/java/com/xanyme/app/ui/components/" +
                "UpdateSheet.kt"
        ).readText()
        assertTrue(sheet.contains("Skip this version"))
        val last = File(
            "src/main/java/com/xanyme/app/data/LastPlayed.kt"
        ).readText()
        assertTrue(last.contains("fun clear(context: Context, mediaId: Int)"))
        val home = File(
            "src/main/java/com/xanyme/app/ui/screens/HomeScreen.kt"
        ).readText()
        assertTrue(home.contains("Remembered:"))
    }
}
