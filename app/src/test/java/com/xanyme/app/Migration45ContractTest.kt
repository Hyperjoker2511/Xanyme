package com.xanyme.app

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.xanyme.app.data.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * GATE for Room migration 4 → 5 (1.10.0, AniList sync spec
 * §5.3 gaps 1–2): the library gains `updatedAt`, backfilled
 * from `lastWatched` by an explicit UPDATE (SQLite cannot
 * default a new column from another column), and the
 * `anilist_sync_state` table is created empty.
 *
 * The v4 database is manufactured directly — the v4 `library`
 * table created with its pre-1.10.0 column set — and the REAL
 * production migration object (AppDatabase.MIGRATION_4_5) is
 * run against it, so what is pinned is the shipped migration,
 * not a copy of its SQL. The epoch-0 class is pinned on
 * purpose: a row whose add path never set lastWatched
 * (lastWatched = 0) must come out with updatedAt = 0, not
 * "now" — §5.4 rule 5 gives stamp-0 rows their own first-sync
 * treatment, and silently inventing a stamp here would break
 * that honesty.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class Migration45ContractTest {

    /** The v4 library table, exactly the columns a 1.9.0
     *  database carries (no updatedAt yet). */
    private fun createV4Library(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS library (" +
                "mediaId INTEGER NOT NULL, " +
                "title TEXT NOT NULL, " +
                "coverUrl TEXT, " +
                "status TEXT NOT NULL, " +
                "watchedEpisode INTEGER NOT NULL, " +
                "totalEpisodes INTEGER, " +
                "score INTEGER, " +
                "lastWatched INTEGER NOT NULL, " +
                "PRIMARY KEY(mediaId))"
        )
    }

    private fun openV4Database(): SupportSQLiteDatabase {
        val callback = object : SupportSQLiteOpenHelper.Callback(4) {
            override fun onCreate(db: SupportSQLiteDatabase) = createV4Library(db)
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration
            .builder(RuntimeEnvironment.getApplication())
            .name(null) // in-memory
            .callback(callback)
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase
    }

    @Test
    fun migration45_backfillsUpdatedAtFromLastWatched_andCreatesEmptySyncState() {
        val db = openV4Database()
        // Three rows: an ordinary stamped row, the epoch-0
        // class (an add path that never set lastWatched), and
        // a small non-zero stamp.
        db.execSQL(
            "INSERT INTO library (mediaId, title, coverUrl, status, watchedEpisode, totalEpisodes, score, lastWatched) " +
                "VALUES (101, 'Stamped Show', 'fake://a', 'WATCHING', 5, 12, NULL, 1700000000000)"
        )
        db.execSQL(
            "INSERT INTO library (mediaId, title, coverUrl, status, watchedEpisode, totalEpisodes, score, lastWatched) " +
                "VALUES (102, 'Epoch Zero Show', NULL, 'PLANNING', 0, NULL, NULL, 0)"
        )
        db.execSQL(
            "INSERT INTO library (mediaId, title, coverUrl, status, watchedEpisode, totalEpisodes, score, lastWatched) " +
                "VALUES (103, 'Small Stamp Show', 'fake://c', 'COMPLETED', 24, 24, 8, 42)"
        )

        AppDatabase.MIGRATION_4_5.migrate(db)

        // Library contents intact, and every row's updatedAt is
        // exactly its lastWatched — including the 0 row.
        val rows = mutableListOf<Triple<String, Long, Long>>()
        db.query("SELECT title, lastWatched, updatedAt FROM library ORDER BY mediaId").use { c ->
            while (c.moveToNext()) {
                rows += Triple(c.getString(0), c.getLong(1), c.getLong(2))
            }
        }
        assertEquals(
            listOf(
                Triple("Stamped Show", 1700000000000L, 1700000000000L),
                Triple("Epoch Zero Show", 0L, 0L),
                Triple("Small Stamp Show", 42L, 42L)
            ),
            rows
        )

        // The sync-state table exists and starts empty.
        var syncTableExists = false
        db.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'anilist_sync_state'"
        ).use { c -> syncTableExists = c.moveToFirst() }
        assertTrue("anilist_sync_state must exist after migration 4→5", syncTableExists)
        db.query("SELECT COUNT(*) FROM anilist_sync_state").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("anilist_sync_state must start empty", 0, c.getInt(0))
        }
        db.close()
    }

    @Test
    fun migration56_addsBaselineProgress_preservingRows() {
        // Manufacture the v5 sync-state table with a real
        // baseline row, run the shipped 5 -> 6 migration,
        // and pin: column exists, row intact, baseline
        // progress reads null (legacy unknown) until the
        // next sync records it.
        val callback = object : SupportSQLiteOpenHelper.Callback(5) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE anilist_sync_state (" +
                        "mediaId INTEGER NOT NULL, anilistEntryId INTEGER, " +
                        "remoteStatus TEXT, remoteUpdatedAt INTEGER NOT NULL, " +
                        "lastSyncedAt INTEGER NOT NULL, dirty INTEGER NOT NULL, " +
                        "deletedLocally INTEGER NOT NULL, deletedAt INTEGER, " +
                        "PRIMARY KEY(mediaId))"
                )
                db.execSQL(
                    "INSERT INTO anilist_sync_state VALUES " +
                        "(42, 9042, 'CURRENT', 1000, 2000, 0, 0, NULL)"
                )
            }
            override fun onUpgrade(
                db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int
            ) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration
            .builder(RuntimeEnvironment.getApplication())
            .name(null)
            .callback(callback)
            .build()
        val db = FrameworkSQLiteOpenHelperFactory()
            .create(config).writableDatabase

        AppDatabase.MIGRATION_5_6.migrate(db)

        db.query(
            "SELECT remoteStatus, baselineProgress FROM anilist_sync_state " +
                "WHERE mediaId = 42"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("CURRENT", c.getString(0))
            assertTrue("legacy baseline progress is null", c.isNull(1))
        }
        db.close()
    }
}
