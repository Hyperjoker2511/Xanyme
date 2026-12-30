package com.xanyme.app

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.HistoryEntry
import com.xanyme.app.ui.screens.dedupeHistoryEntries
import com.xanyme.app.ui.screens.healHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * 1.23.17 gates (owner proof 2026-12-30):
 *  - Play tap crashed every time: VerifyError, the
 *    player content lambda captured 254 vars, dex
 *    invoke outs=257 over the 255 byte limit. Content
 *    is split into PlayerContentPart lambdas.
 *  - History missing/duplicates/blank: unique
 *    (mediaId, episode), migration dedupe, upsert on
 *    every persist, backfill from progress, heal.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class Fix12317ContractTest {

    private fun source(path: String): String {
        val candidates = listOf(
            File(path),
            File("app/$path"),
            File("../$path")
        )
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("source not found: $path")
    }

    @Test
    fun dedupe_sameEpisodeTwins_oneRowNewestNonBlank() {
        val rows = listOf(
            HistoryEntry(1, 10, "Black Clover", "cover-a", 1, 1000),
            HistoryEntry(2, 10, "Black Clover", "cover-a", 1, 3000),
            HistoryEntry(3, 10, "", null, 1, 2000),
            HistoryEntry(4, 11, "Demon Slayer", "cover-b", 19, 4000)
        )
        val out = dedupeHistoryEntries(rows)
        assertEquals(2, out.size)
        assertEquals("Demon Slayer", out[0].title)
        assertEquals(19, out[0].episode)
        assertEquals("Black Clover", out[1].title)
        assertEquals("cover-a", out[1].coverUrl)
        assertEquals(3000L, out[1].watchedAt)
    }

    @Test
    fun heal_blankTitle_neverEmptyRow() {
        val blank = HistoryEntry(1, 10, "", null, 1, 1000)
        assertEquals(
            "Black Clover",
            healHistoryEntry(blank, "Black Clover", "c").title
        )
        assertEquals("c", healHistoryEntry(blank, null, "c").coverUrl)
        assertEquals(
            "Episode 1",
            healHistoryEntry(blank, null, null).title
        )
        val real = HistoryEntry(1, 10, "Real", "real-cover", 1, 1000)
        assertEquals("Real", healHistoryEntry(real, "Other", "x").title)
        assertEquals(
            "real-cover",
            healHistoryEntry(real, "Other", "x").coverUrl
        )
    }

    @Test
    fun migration78_dedupesKeepsNewestNonBlank_andUniqueIndex() {
        val callback = object : SupportSQLiteOpenHelper.Callback(7) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE history (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "mediaId INTEGER NOT NULL, title TEXT NOT NULL, " +
                        "coverUrl TEXT, episode INTEGER NOT NULL, " +
                        "watchedAt INTEGER NOT NULL)"
                )
            }
            override fun onUpgrade(
                db: SupportSQLiteDatabase, o: Int, n: Int
            ) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration
            .builder(RuntimeEnvironment.getApplication())
            .name(null)
            .callback(callback)
            .build()
        val db = FrameworkSQLiteOpenHelperFactory()
            .create(config).writableDatabase
        // Owner's exact shape: same episode three times,
        // one blank-title twin, plus a different show.
        db.execSQL(
            "INSERT INTO history (mediaId,title,coverUrl,episode,watchedAt) " +
                "VALUES (10,'Black Clover','cover-a',1,1000)"
        )
        db.execSQL(
            "INSERT INTO history (mediaId,title,coverUrl,episode,watchedAt) " +
                "VALUES (10,'',NULL,1,2000)"
        )
        db.execSQL(
            "INSERT INTO history (mediaId,title,coverUrl,episode,watchedAt) " +
                "VALUES (10,'Black Clover','cover-a',1,3000)"
        )
        db.execSQL(
            "INSERT INTO history (mediaId,title,coverUrl,episode,watchedAt) " +
                "VALUES (11,'Demon Slayer','cover-b',19,4000)"
        )
        AppDatabase.MIGRATION_7_8.migrate(db)
        val rows = mutableListOf<String>()
        db.query(
            "SELECT mediaId,title,coverUrl,episode,watchedAt " +
                "FROM history ORDER BY watchedAt DESC"
        ).use { c ->
            while (c.moveToNext()) {
                rows += "${c.getInt(0)}|${c.getString(1)}|" +
                    "${c.getString(2)}|${c.getInt(3)}|${c.getLong(4)}"
            }
        }
        assertEquals(
            listOf(
                "11|Demon Slayer|cover-b|19|4000",
                "10|Black Clover|cover-a|1|3000"
            ),
            rows
        )
        // Unique index really blocks a second twin.
        var blocked = false
        try {
            db.execSQL(
                "INSERT INTO history (mediaId,title,coverUrl,episode,watchedAt) " +
                    "VALUES (10,'Twin',NULL,1,5000)"
            )
        } catch (e: Exception) {
            blocked = true
        }
        assertTrue("unique (mediaId,episode) must block twins", blocked)
    }

    @Test
    fun playerContentSplit_andHistoryUpsert_pinned() {
        val player = source(
            "src/main/java/com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        val panels = source(
            "src/main/java/com/xanyme/app/ui/screens/PlayerPanels.kt"
        )
        val database = source(
            "src/main/java/com/xanyme/app/data/AppDatabase.kt"
        )
        val history = source(
            "src/main/java/com/xanyme/app/ui/screens/HistoryScreen.kt"
        )
        // Six part lambdas built in PlayerCore, passed
        // as a list — NO outer union-capture lambda.
        assertTrue(player.contains("PlayerRootBoxParts("))
        assertTrue(player.contains("parts = listOf("))
        assertTrue(!player.contains("PlayerContentPart"))
        assertTrue(panels.contains("fun PlayerRootBoxParts("))
        // Session-flag gate gone; persist upserts history.
        assertTrue(!player.contains("historyLogged"))
        assertTrue(player.contains("db.history().insert("))
        // Unique index + migration + backfill wired.
        assertTrue(database.contains("unique = true"))
        assertTrue(database.contains("MIGRATION_7_8"))
        assertTrue(database.contains("backfillFromProgress"))
        assertTrue(history.contains("history_backfill_v8_done"))
        assertTrue(history.contains("dedupeHistoryEntries"))
        // Beautiful History doors, both faces.
        assertTrue(history.contains("▶ Resume"))
        assertTrue(history.contains("Watch again"))
    }
}
