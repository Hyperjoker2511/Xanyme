package com.xanyme.app

import com.xanyme.app.data.CacheCare
import com.xanyme.app.data.Diagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1.22.55 Patch 2 — automatic cache clean +
 * automatic diagnosis clean (owner request).
 *
 * Pins the safety shape: cache dirs only, throttled
 * daily, deferred past startup, never during
 * playback, managed/WebView/session stores never
 * file-deleted, recent diagnosis only with the
 * latest report always kept, and a Settings status
 * line on both faces. Library, history, downloads,
 * logins, source settings, domain profiles and
 * installed sources must be unreachable from here.
 */
class CacheCareContractTest {

    private fun src(path: String): String {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val f = File(dir, "app/src/main/java/$path")
            if (f.exists()) return f.readText()
            val g = File(dir, "src/main/java/$path")
            if (g.exists()) return g.readText()
            dir = dir.parentFile
        }
        error("source not found: $path")
    }

    private val day = 24L * 60 * 60 * 1000
    private val now = 100L * day

    @Test
    fun throttleDailyForceAndPlaybackWins() {
        // First ever run cleans; same-day rerun does not.
        assertTrue(CacheCare.shouldClean(now, 0L, false, false))
        assertFalse(
            CacheCare.shouldClean(now, now - day + 1, false, false)
        )
        assertTrue(
            CacheCare.shouldClean(now, now - day, false, false)
        )
        // Memory pressure / manual bypass the throttle…
        assertTrue(CacheCare.shouldClean(now, now, true, false))
        // …but nothing cleans during playback.
        assertFalse(CacheCare.shouldClean(now, 0L, true, true))
        assertFalse(CacheCare.shouldClean(now, 0L, false, true))
    }

    @Test
    fun playbackCounterSurvivesOverlap() {
        CacheCare.enterPlayback()
        CacheCare.enterPlayback()
        CacheCare.exitPlayback()
        assertTrue(CacheCare.playbackActive())
        CacheCare.exitPlayback()
        assertFalse(CacheCare.playbackActive())
        // Extra exit never goes negative / stuck.
        CacheCare.exitPlayback()
        assertFalse(CacheCare.playbackActive())
    }

    @Test
    fun protectedNamesNeverDeleted() {
        for (name in listOf(
            "playback-cache", "image_cache", "http_cache",
            "dns_cache", "app_webview", "WebView",
            "Cookies", "session_store", "auth_token.db",
            "login_state"
        )) {
            assertTrue(name, CacheCare.isProtectedName(name))
        }
        for (name in listOf(
            "external-subs", "tmp_download.part", "scratch"
        )) {
            assertFalse(name, CacheCare.isProtectedName(name))
        }
    }

    @Test
    fun evictionsAgeCapAndGrace() {
        fun f(
            path: String, mb: Long, ageDays: Long,
            maxAge: Long = CacheCare.MAX_AGE_DAYS
        ) = CacheCare.CacheFileInfo(
            path, mb * 1024 * 1024, now - ageDays * day, maxAge
        )
        val picks = CacheCare.pickEvictions(
            listOf(
                f("old.tmp", 1, 4),            // past 3 days
                f("subs.srt", 1, 3, 2),        // past 2 days
                f("fresh.tmp", 1, 1),          // kept
                f("unknown.tmp", 1, 0).copy(modifiedMs = 0L)
            ),
            now
        ).map { it.path }
        assertEquals(listOf("old.tmp", "subs.srt"), picks)

        // Over the 64 MB cap: oldest first, but a file
        // touched inside the 24 h grace window is kept
        // even when that leaves the total over cap.
        val capped = CacheCare.pickEvictions(
            listOf(
                f("a.bin", 40, 2),
                f("b.bin", 40, 1),
                CacheCare.CacheFileInfo(
                    "just-written.bin", 40L * 1024 * 1024,
                    now - 60_000L, CacheCare.MAX_AGE_DAYS
                )
            ),
            now
        ).map { it.path }
        assertEquals(listOf("a.bin", "b.bin"), capped)
    }

    @Test
    fun limitsAreBoundedAndRecentOnly() {
        assertEquals(64L * 1024 * 1024, CacheCare.UNMANAGED_CAP_BYTES)
        assertEquals(100, Diagnostics.MAX_ENTRIES)
        assertEquals(14L, Diagnostics.MAX_AGE_DAYS)
        assertTrue(CacheCare.START_DELAY_MS >= 10_000L)
    }

    @Test
    fun cacheDirsOnlyAndLatestReportKept() {
        val care = src("com/xanyme/app/data/CacheCare.kt")
        assertTrue(care.contains("app.cacheDir"))
        assertTrue(care.contains("app.externalCacheDir"))
        // No road to user data: filesDir, database,
        // downloads, library/history tables, logins.
        for (forbidden in listOf(
            "filesDir", "AppDatabase", "library()",
            "history()", "DownloadEngine", "AniListAuth",
            "MalAuth", "SourceDomain", "deleteRecursively"
        )) {
            assertFalse(
                forbidden,
                // The header doc names what is protected;
                // only code below the object may not use it.
                care.substringAfter("object CacheCare")
                    .contains(forbidden)
            )
        }
        val db = src("com/xanyme/app/data/AppDatabase.kt")
        assertTrue(db.contains("LIMIT 100"))
        assertTrue(
            db.contains(
                "id != (SELECT MAX(id) FROM diagnostic_entries)"
            )
        )
        assertTrue(db.contains("14L * 24 * 60 * 60 * 1000"))
    }

    @Test
    fun triggersDeferredAndPlayerRegistered() {
        val main = src("com/xanyme/app/MainActivity.kt")
        assertTrue(main.contains("CacheCare.START_DELAY_MS"))
        assertTrue(main.contains("force = true"))
        // Routine cleaning is not a diagnostic entry.
        assertFalse(main.contains("\"Cache care\""))
        val player = src(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        assertTrue(player.contains("CacheCare.enterPlayback()"))
        assertTrue(player.contains("CacheCare.exitPlayback()"))
    }

    @Test
    fun settingsStatusAndManualClearBothFaces() {
        val phone = src(
            "com/xanyme/app/ui/screens/SettingsScreen.kt"
        )
        val tv = src("com/xanyme/app/ui/screens/SettingsTv.kt")
        for (screen in listOf(phone, tv)) {
            assertTrue(screen.contains("CacheCare.statusLine"))
            assertTrue(
                screen.contains("CacheCare.clean") &&
                    screen.contains("force = true")
            )
            assertTrue(screen.contains("Playback cache"))
            assertTrue(screen.contains("cleared"))
        }
    }
}
