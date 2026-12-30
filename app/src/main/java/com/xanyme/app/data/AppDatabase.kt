package com.xanyme.app.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

// ---- Entities ----
@Entity(tableName = "library")
data class LibraryEntry(
    @PrimaryKey val mediaId: Int,
    val title: String,
    val coverUrl: String?,
    val status: String, // WATCHING / PLANNING / COMPLETED
    val watchedEpisode: Int = 0,
    val totalEpisodes: Int? = null,
    val score: Int? = null,
    val lastWatched: Long = 0L,
    // Real last-modified stamp (1.10.0, AniList sync spec §5.3
    // gap 2): set by LibraryStore on EVERY library mutation,
    // distinct from lastWatched (the Continue Watching /
    // library ordering key, whose meaning must not change).
    // Epoch ms. The ColumnInfo default matches migration 4→5's
    // ADD COLUMN … DEFAULT 0 exactly, so Room's schema check
    // accepts the migrated table.
    @ColumnInfo(defaultValue = "0")
    val updatedAt: Long = 0L
)

/**
 * Per-entry AniList sync bookkeeping (1.10.0, spec §5.3 gap 1),
 * one row per sync-eligible library entry (mediaId > 0 only —
 * synthetic negative source-road ids never get a row). Holds the
 * remote baseline a sync run compares against, the dirty flag
 * that marks a local change AniList has not seen, and the
 * timestamped tombstone a local delete leaves behind.
 */
@Entity(tableName = "anilist_sync_state")
data class AniListSyncState(
    @PrimaryKey val mediaId: Int,
    /** AniList's own list-entry id (distinct from the media id). */
    val anilistEntryId: Int? = null,
    /** Last known remote MediaListStatus, raw (e.g. "CURRENT",
     *  "REPEATING") — the REPEATING preservation rule (§5.2)
     *  reads this, never the mapped local status. */
    val remoteStatus: String? = null,
    /** Last known remote progress baseline (migration 5→6):
     *  the three-way merge compares local and remote against
     *  this, so a deliberate untick (local below baseline,
     *  remote still at baseline) wins instead of max-merge
     *  resurrecting every tick. Null = legacy baseline built
     *  before this column; progress then merges by stamp /
     *  dirty hint until the next sync records it. */
    val baselineProgress: Int? = null,
    /** The remote entry's updatedAt baseline, epoch SECONDS as
     *  AniList sends it — the only stamp comparable to a fresh
     *  pull's stamps (same clock, same unit; §5.4 clock model). */
    val remoteUpdatedAt: Long = 0L,
    /** When this entry last synced successfully, epoch ms. */
    val lastSyncedAt: Long = 0L,
    /** A local change exists that AniList has not seen. */
    val dirty: Boolean = false,
    /** Tombstone: the library row was deleted locally and the
     *  delete has not been pushed yet. */
    val deletedLocally: Boolean = false,
    /** When the local delete happened, epoch ms (the tombstone's
     *  timestamp, §5.4 rule 6). Null unless [deletedLocally]. */
    val deletedAt: Long? = null
)

@Entity(tableName = "progress")
data class WatchProgress(
    @PrimaryKey val key: String, // "$mediaId:$episode"
    val mediaId: Int,
    val episode: Int,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "history",
    indices = [Index(value = ["mediaId", "episode"], unique = true)]
)
data class HistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: Int,
    val title: String,
    val coverUrl: String?,
    val episode: Int,
    val watchedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "recent_searches")
data class RecentSearch(
    @PrimaryKey val query: String,
    val searchedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "installed_sources")
data class InstalledSource(
    @PrimaryKey val id: String,
    val name: String,
    val language: String,
    val version: String,
    val repoUrl: String,
    val enabled: Boolean = true,
    val pkg: String = "",
    val apkUrl: String = "",
    // The extension's numeric version code, recorded at install /
    // update time from the downloaded APK itself (falling back to
    // the repo index's `code`). 0 = not recorded (installs made
    // before 1.1.4); update detection then reads the code from the
    // APK file on disk instead. See SourceUpdates.
    val versionCode: Int = 0,
    // Where this source came from (1.22.43, migration
    // 6 -> 7): builtin | pack | repo | file. Decides the
    // Ours mark/filter, twin suppression and the
    // public-build quarantine (only builtin leftovers
    // quarantine; pack/file sources the viewer installed
    // themselves load in any build). The ColumnInfo
    // default matches migration 6->7's ADD COLUMN
    // exactly, so Room's schema check accepts the
    // migrated table.
    @ColumnInfo(defaultValue = "'repo'")
    val origin: String = "repo"
)

/**
 * The installed our-sources pack (1.22.43): one row,
 * written when a pack install lands at least one source.
 * Manage shows it ("Our sources pack <version>") with a
 * Remove pack action; [sourcePkgs] is the comma-joined
 * package list the pack road owns.
 */
@Entity(tableName = "source_packs")
data class SourcePackRecord(
    @PrimaryKey val id: Int = 1,
    val version: String,
    val versionCode: Long,
    val installedAt: Long,
    val sourcePkgs: String
)

@Entity(tableName = "anime_source_pick")
data class AnimeSourcePick(
    @PrimaryKey val mediaId: Int,
    val sourceId: String
)

/**
 * Links a library entry to the exact show inside a source (plan
 * Step 1c): opening the library entry can go straight back to the
 * source's own show object instead of re-matching by title.
 *
 * 1.1.9: this row is ALSO the manual pairing record. When the
 * viewer pairs a title with a source entry by hand ("Find it on
 * X"), the pairing is stored here — the AniList id, the source,
 * the source's own entry URL and the title the source lists it
 * under — and title matching consults it before searching, so a
 * paired source is matched by construction, not by name luck.
 */
@Entity(tableName = "source_show_ref", primaryKeys = ["mediaId", "sourceId"])
data class SourceShowRef(
    val mediaId: Int,
    val sourceId: Long,
    val animeUrl: String,
    // The title the SOURCE lists this show under (1.1.9). Shown on
    // the source's card when it differs from AniList's name, so a
    // differently-named listing is visible instead of hidden.
    val animeTitle: String = ""
)

/**
 * One saved failure (1.1.9): every source failure the app meets —
 * the install check, a title load, a playback attempt — lands here
 * with the source, the stage, the time, a plain-words summary and
 * the FULL error text. The Diagnostics screen (Settings) reads
 * this table: the app keeps the evidence itself, so a problem can
 * be reported exactly without the viewer having to catch it live
 * on the TV.
 */
@Entity(tableName = "diagnostic_entries")
data class DiagnosticEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceName: String,
    val sourceId: String,
    val stage: String,
    val summary: String,
    val detail: String,
    val at: Long = System.currentTimeMillis()
)

/**
 * The four-leg source check's verdict (1.1.9), one row per source:
 * search → episodes → video links → playable-link check, each leg
 * with its own plain-words note. Stored so the verdict survives
 * restarts and every screen (Sources, Installed Sources, Details)
 * reads the same words.
 */
@Entity(tableName = "source_test_results")
data class SourceTestResult(
    @PrimaryKey val sourceId: Long,
    val sourceName: String,
    val testedAt: Long,
    val searchOk: Boolean,
    val episodesOk: Boolean,
    val videosOk: Boolean,
    val playableOk: Boolean,
    val searchNote: String,
    val episodesNote: String,
    val videosNote: String,
    val playableNote: String
) {
    val allOk: Boolean get() = searchOk && episodesOk && videosOk && playableOk

    /** The first leg that failed, in words — or null when all passed. */
    fun firstFailedLeg(): String? = when {
        !searchOk -> "Search"
        !episodesOk -> "Episodes"
        !videosOk -> "Video links"
        !playableOk -> "Playable link"
        else -> null
    }

    fun noteFor(leg: String): String = when (leg) {
        "Search" -> searchNote
        "Episodes" -> episodesNote
        "Video links" -> videosNote
        else -> playableNote
    }

    /** One line for a source row: the whole verdict in plain
     *  words. The playable note already names the server/
     *  language that answered ("Plays — English Soft sub"),
     *  so the pass line carries it instead of a generic
     *  four-leg sentence; whitespace is flattened so the
     *  result is always exactly one line. */
    fun summaryLine(): String = (if (allOk) {
        // Short plain line only (owner 2026-12-18): the
        // playable note can be a long server/language
        // sentence; the row says Working, Diagnostics
        // keeps the detail.
        "Working — passed its check"
    } else {
        // One short line, never the long red paragraph
        // (owner: ToonPlay/WAW showed a long "Not working
        // yet — ..." while browse/play worked). The leg
        // detail stays in Diagnostics.
        "Couldn't check — tap Browse to try it"
    }).replace(Regex("""\s+"""), " ").trim()
}

// ---- DAOs ----
@Dao
interface LibraryDao {
    @Query("SELECT * FROM library ORDER BY lastWatched DESC")
    fun all(): Flow<List<LibraryEntry>>

    @Query("SELECT * FROM library WHERE mediaId = :id")
    suspend fun get(id: Int): LibraryEntry?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: LibraryEntry)

    @Query("DELETE FROM library WHERE mediaId = :id")
    suspend fun delete(id: Int)

    @Query("SELECT * FROM library WHERE status = :status ORDER BY lastWatched DESC")
    fun byStatus(status: String): Flow<List<LibraryEntry>>
}

@Dao
interface AniListSyncDao {
    @Query("SELECT * FROM anilist_sync_state WHERE mediaId = :id")
    suspend fun get(id: Int): AniListSyncState?

    @Query("SELECT * FROM anilist_sync_state")
    suspend fun all(): List<AniListSyncState>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: AniListSyncState)

    @Query("DELETE FROM anilist_sync_state WHERE mediaId = :id")
    suspend fun delete(id: Int)

    @Query("DELETE FROM anilist_sync_state")
    suspend fun clear()
}

@Dao
interface ProgressDao {
    @Query("SELECT * FROM progress WHERE mediaId = :mediaId ORDER BY updatedAt DESC")
    suspend fun forMedia(mediaId: Int): List<WatchProgress>

    @Query("SELECT * FROM progress WHERE `key` = :key")
    suspend fun get(key: String): WatchProgress?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(p: WatchProgress)

    // Mark watched/unwatched from the episode row (1.2.0, R2)
    // clears the episode's saved position.
    @Query("DELETE FROM progress WHERE mediaId = :mediaId AND episode = :episode")
    suspend fun deleteForEpisode(mediaId: Int, episode: Int)

    // Remove from Continue Watching (1.3.0): clears every saved
    // position of one show, so its card leaves the row. Library
    // membership is a different table and is NOT touched; playing
    // the show again writes fresh progress and it re-enters.
    @Query("DELETE FROM progress WHERE mediaId = :mediaId")
    suspend fun deleteForMedia(mediaId: Int)

    // Every progress row (backup export, 1.3.0).
    @Query("SELECT * FROM progress")
    suspend fun allRows(): List<WatchProgress>

    @Query("SELECT * FROM progress ORDER BY updatedAt DESC LIMIT 50")
    suspend fun recent(): List<WatchProgress>

    // The same read as a Flow (1.17.9): Continue Watching
    // observes the table, so a progress write (the player
    // persisting a position) refreshes the row in the same
    // session — the one-shot [recent] load only ever ran
    // when Home composed, and a card's presence then still
    // depended on a network lookup (see HomeScreen).
    @Query("SELECT * FROM progress ORDER BY updatedAt DESC LIMIT 50")
    fun recentFlow(): Flow<List<WatchProgress>>
}

@Dao
abstract class HistoryDao {
    @Query("SELECT * FROM history ORDER BY watchedAt DESC LIMIT 2000")
    abstract fun all(): Flow<List<HistoryEntry>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertIgnore(e: HistoryEntry): Long

    // Replay of the same episode updates its one row:
    // newest time wins, and a blank title/cover from a
    // title-less road never erases the real one.
    @Query(
        "UPDATE history SET watchedAt = :watchedAt, " +
            "title = CASE WHEN TRIM(:title) <> '' THEN :title ELSE title END, " +
            "coverUrl = CASE WHEN :coverUrl IS NOT NULL AND TRIM(:coverUrl) <> '' " +
            "THEN :coverUrl ELSE coverUrl END " +
            "WHERE mediaId = :mediaId AND episode = :episode"
    )
    abstract suspend fun updateExisting(
        mediaId: Int, episode: Int, title: String,
        coverUrl: String?, watchedAt: Long
    )

    /**
     * One row per (mediaId, episode), always (1.23.17).
     * The old autogenerate-PK REPLACE insert could never
     * conflict, so every session added a duplicate row,
     * and a session-flag gate could skip the row for a
     * whole episode (progress saved, History missing).
     * INSERT OR IGNORE + UPDATE is used instead of
     * SQLite UPSERT syntax, which Android 9's SQLite
     * does not support.
     */
    @androidx.room.Transaction
    open suspend fun insert(e: HistoryEntry) {
        if (insertIgnore(e) == -1L) {
            updateExisting(
                e.mediaId, e.episode, e.title, e.coverUrl, e.watchedAt
            )
        }
    }

    /**
     * Self-heal (1.23.17): progress rows that never got
     * a history row (the skipped-gate loss) gain one,
     * titled from the Library when it knows the show.
     * Existing rows are never touched by this insert.
     */
    @Query(
        "INSERT OR IGNORE INTO history " +
            "(mediaId, title, coverUrl, episode, watchedAt) " +
            "SELECT p.mediaId, COALESCE(l.title, ''), l.coverUrl, " +
            "p.episode, p.updatedAt FROM progress p " +
            "LEFT JOIN library l ON l.mediaId = p.mediaId"
    )
    abstract suspend fun backfillFromProgress()

    /** Blank-title / missing-cover rows heal from Library. */
    @Query(
        "UPDATE history SET " +
            "title = CASE WHEN TRIM(title) = '' THEN COALESCE(" +
            "(SELECT l.title FROM library l WHERE l.mediaId = history.mediaId), title) " +
            "ELSE title END, " +
            "coverUrl = CASE WHEN coverUrl IS NULL OR TRIM(coverUrl) = '' THEN COALESCE(" +
            "(SELECT l.coverUrl FROM library l WHERE l.mediaId = history.mediaId), coverUrl) " +
            "ELSE coverUrl END " +
            "WHERE (TRIM(title) = '' OR coverUrl IS NULL OR TRIM(coverUrl) = '') " +
            "AND EXISTS (SELECT 1 FROM library l WHERE l.mediaId = history.mediaId " +
            "AND (TRIM(l.title) <> '' OR (l.coverUrl IS NOT NULL AND TRIM(l.coverUrl) <> '')))"
    )
    abstract suspend fun healBlankFromLibrary()

    @androidx.room.Transaction
    open suspend fun backfillAndHeal() {
        backfillFromProgress()
        healBlankFromLibrary()
    }

    @Query("DELETE FROM history WHERE watchedAt < :before")
    abstract suspend fun trimOlderThan(before: Long)
    @Query("DELETE FROM history WHERE mediaId = :mediaId AND episode = :episode")
    abstract suspend fun deleteOne(mediaId: Int, episode: Int)
    @Query("DELETE FROM history")
    abstract suspend fun clearAll()
}

@Dao
interface SearchDao {
    @Query("SELECT * FROM recent_searches ORDER BY searchedAt DESC LIMIT 8")
    fun recent(): Flow<List<RecentSearch>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(s: RecentSearch)

    @Query("DELETE FROM recent_searches")
    suspend fun clear()
}

@Dao
interface SourceDao {
    @Query("SELECT * FROM installed_sources ORDER BY name ASC")
    fun all(): Flow<List<InstalledSource>>

    @Query("SELECT * FROM installed_sources WHERE id = :id")
    suspend fun get(id: String): InstalledSource?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(s: InstalledSource)

    @Query("DELETE FROM installed_sources WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM anime_source_pick WHERE mediaId = :mediaId")
    suspend fun pick(mediaId: Int): AnimeSourcePick?

    // Every stored pick (backup export, 1.3.0).
    @Query("SELECT * FROM anime_source_pick")
    suspend fun allPicks(): List<AnimeSourcePick>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setPick(p: AnimeSourcePick)

    /** Drop every stored pick of one source (used when that source
     *  is uninstalled: its titles go back to unpicked instead of
     *  pointing at a source that no longer exists). */
    @Query("DELETE FROM anime_source_pick WHERE sourceId = :sourceId")
    suspend fun deletePick(sourceId: String)
}

@Dao
interface SourcePackDao {
    @Query("SELECT * FROM source_packs WHERE id = 1")
    fun record(): Flow<SourcePackRecord?>

    @Query("SELECT * FROM source_packs WHERE id = 1")
    suspend fun recordOnce(): SourcePackRecord?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: SourcePackRecord)

    @Query("DELETE FROM source_packs WHERE id = 1")
    suspend fun clear()
}

@Dao
interface SourceShowDao {
    /** The stored link/pairing of one title on one source (1.1.9:
     *  the key is the pair — a title can be paired with several
     *  sources, one entry each). */
    @Query("SELECT * FROM source_show_ref WHERE mediaId = :mediaId AND sourceId = :sourceId")
    suspend fun ref(mediaId: Int, sourceId: Long): SourceShowRef?

    @Query("SELECT * FROM source_show_ref WHERE sourceId = :sourceId AND animeUrl = :animeUrl")
    suspend fun refByShow(sourceId: Long, animeUrl: String): SourceShowRef?

    /** Any pairing/link stored for one source (the self-test's
     *  later legs prefer a paired show over a search probe). */
    @Query("SELECT * FROM source_show_ref WHERE sourceId = :sourceId LIMIT 1")
    suspend fun anyForSource(sourceId: Long): SourceShowRef?

    /** The stored link for a title on whichever source holds one
     *  (the Library's open-entry lookup: a source-carried entry
     *  opens on the source road). */
    @Query("SELECT * FROM source_show_ref WHERE mediaId = :mediaId LIMIT 1")
    suspend fun refForTitle(mediaId: Int): SourceShowRef?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(ref: SourceShowRef)

    // Every stored link/pairing (backup export, 1.3.0).
    @Query("SELECT * FROM source_show_ref")
    suspend fun allRefs(): List<SourceShowRef>

    /** Remove one title's pairing with one source (unpair, 1.1.9). */
    @Query("DELETE FROM source_show_ref WHERE mediaId = :mediaId AND sourceId = :sourceId")
    suspend fun deletePair(mediaId: Int, sourceId: Long)

    /** Drop EVERY stored link/pairing of one source (uninstall:
     *  the same no-ghost rule [SourceDao.deletePick] states for
     *  picks — a pairing must not keep pointing at a source that
     *  no longer exists, to revive silently on a reinstall). */
    @Query("DELETE FROM source_show_ref WHERE sourceId = :sourceId")
    suspend fun deleteAllForSource(sourceId: Long)
}

@Dao
interface DiagnosticsDao {
    @Query("SELECT * FROM diagnostic_entries ORDER BY at DESC LIMIT 100")
    fun recent(): Flow<List<DiagnosticEntry>>

    @Insert
    suspend fun insert(e: DiagnosticEntry)

    /** Recent only (1.22.55 Patch 2): keep the newest
     *  100 entries inside 14 days — evidence, not a log
     *  pile — but ALWAYS keep the latest report (max
     *  id), however old, so the copyable evidence the
     *  viewer may still need never auto-vanishes.
     *  Touches diagnostic_entries only: library,
     *  history, downloads, logins, source settings,
     *  domain profiles and installed sources are other
     *  tables/stores and are never cleaned here. */
    @Query(
        "DELETE FROM diagnostic_entries WHERE " +
            "(at < :cutoff OR id NOT IN " +
            "(SELECT id FROM diagnostic_entries ORDER BY at DESC LIMIT 100)) " +
            "AND id != (SELECT MAX(id) FROM diagnostic_entries)"
    )
    suspend fun trim(cutoff: Long = System.currentTimeMillis() - 14L * 24 * 60 * 60 * 1000)

    @Query("DELETE FROM diagnostic_entries")
    suspend fun clear()
}

@Dao
interface SourceTestDao {
    @Query("SELECT * FROM source_test_results")
    fun all(): Flow<List<SourceTestResult>>

    @Query("SELECT * FROM source_test_results WHERE sourceId = :sourceId")
    suspend fun get(sourceId: Long): SourceTestResult?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(r: SourceTestResult)

    @Query("DELETE FROM source_test_results WHERE sourceId = :sourceId")
    suspend fun delete(sourceId: Long)
}

@Database(
    entities = [LibraryEntry::class, WatchProgress::class, HistoryEntry::class,
        RecentSearch::class, InstalledSource::class, AnimeSourcePick::class,
        SourceShowRef::class, DiagnosticEntry::class, SourceTestResult::class,
        AniListSyncState::class, SourcePackRecord::class],
    version = 8,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
    abstract fun anilistSync(): AniListSyncDao
    abstract fun progress(): ProgressDao
    abstract fun history(): HistoryDao
    abstract fun search(): SearchDao
    abstract fun source(): SourceDao
    abstract fun sourcePacks(): SourcePackDao
    abstract fun sourceShow(): SourceShowDao
    abstract fun diagnostics(): DiagnosticsDao
    abstract fun sourceTests(): SourceTestDao

    companion object {

        /** 1 → 2 (2026-12-11 review): the destructive fallback is
         *  gone, so every reachable version needs a real road.
         *  Whether a v1 database ever shipped is unrecorded (the
         *  first public release already carried v5); this migration
         *  is defensive — it creates any missing v2 table and adds
         *  any missing v2 column, preserving whatever rows exist,
         *  and is a no-op on a database already in v2 shape. */
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                // v2 tables (later migrations add the rest).
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS library (" +
                        "mediaId INTEGER NOT NULL, title TEXT NOT NULL, coverUrl TEXT, " +
                        "status TEXT NOT NULL, watchedEpisode INTEGER NOT NULL, " +
                        "totalEpisodes INTEGER, score INTEGER, " +
                        "lastWatched INTEGER NOT NULL, PRIMARY KEY(mediaId))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS progress (" +
                        "key TEXT NOT NULL, mediaId INTEGER NOT NULL, " +
                        "episode INTEGER NOT NULL, positionMs INTEGER NOT NULL, " +
                        "durationMs INTEGER NOT NULL, updatedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(key))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS history (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "mediaId INTEGER NOT NULL, title TEXT NOT NULL, coverUrl TEXT, " +
                        "episode INTEGER NOT NULL, watchedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS recent_searches (" +
                        "query TEXT NOT NULL, searchedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(query))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS installed_sources (" +
                        "id TEXT NOT NULL, name TEXT NOT NULL, language TEXT NOT NULL, " +
                        "version TEXT NOT NULL, repoUrl TEXT NOT NULL, " +
                        "enabled INTEGER NOT NULL, pkg TEXT NOT NULL, apkUrl TEXT NOT NULL, " +
                        "PRIMARY KEY(id))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS anime_source_pick (" +
                        "mediaId INTEGER NOT NULL, sourceId TEXT NOT NULL, " +
                        "PRIMARY KEY(mediaId))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS source_show_ref (" +
                        "mediaId INTEGER NOT NULL, sourceId INTEGER NOT NULL, " +
                        "animeUrl TEXT NOT NULL, PRIMARY KEY(mediaId))"
                )
                // Columns a v1 table might predate.
                ensureColumn(db, "library", "coverUrl", "TEXT")
                ensureColumn(db, "library", "watchedEpisode", "INTEGER NOT NULL DEFAULT 0")
                ensureColumn(db, "library", "totalEpisodes", "INTEGER")
                ensureColumn(db, "library", "score", "INTEGER")
                ensureColumn(db, "library", "lastWatched", "INTEGER NOT NULL DEFAULT 0")
                ensureColumn(db, "installed_sources", "enabled", "INTEGER NOT NULL DEFAULT 1")
                ensureColumn(db, "installed_sources", "pkg", "TEXT NOT NULL DEFAULT ''")
                ensureColumn(db, "installed_sources", "apkUrl", "TEXT NOT NULL DEFAULT ''")
                ensureColumn(db, "source_show_ref", "sourceId", "INTEGER NOT NULL DEFAULT 0")
                ensureColumn(db, "source_show_ref", "animeUrl", "TEXT NOT NULL DEFAULT ''")
            }

            private fun ensureColumn(
                db: androidx.sqlite.db.SupportSQLiteDatabase,
                table: String, column: String, definition: String
            ) {
                val existing = mutableSetOf<String>()
                db.query("PRAGMA table_info($table)").use { c ->
                    val nameIdx = c.getColumnIndex("name")
                    while (c.moveToNext()) existing += c.getString(nameIdx)
                }
                if (column !in existing) {
                    db.execSQL("ALTER TABLE $table ADD COLUMN $column $definition")
                }
            }
        }

        /** 2 → 3 (1.1.4): installed_sources gains the recorded
         *  numeric versionCode used for source update detection.
         *  A real migration — the destructive fallback must never
         *  eat the library for a one-column addition. */
        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE installed_sources ADD COLUMN versionCode INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        /** 3 → 4 (1.1.9): the diagnostics table, the four-leg
         *  source-check verdicts, and the pairing title on
         *  source_show_ref. All additive — nothing existing moves. */
        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS diagnostic_entries (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "sourceName TEXT NOT NULL, sourceId TEXT NOT NULL, " +
                        "stage TEXT NOT NULL, summary TEXT NOT NULL, " +
                        "detail TEXT NOT NULL, at INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS source_test_results (" +
                        "sourceId INTEGER NOT NULL PRIMARY KEY, " +
                        "sourceName TEXT NOT NULL, testedAt INTEGER NOT NULL, " +
                        "searchOk INTEGER NOT NULL, episodesOk INTEGER NOT NULL, " +
                        "videosOk INTEGER NOT NULL, playableOk INTEGER NOT NULL, " +
                        "searchNote TEXT NOT NULL, episodesNote TEXT NOT NULL, " +
                        "videosNote TEXT NOT NULL, playableNote TEXT NOT NULL)"
                )
                // source_show_ref is REBUILT: its key becomes the
                // (mediaId, sourceId) pair so one title can pair
                // with several sources, and it gains the pairing
                // title column. Existing rows copy across.
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS source_show_ref_new (" +
                        "mediaId INTEGER NOT NULL, sourceId INTEGER NOT NULL, " +
                        "animeUrl TEXT NOT NULL, animeTitle TEXT NOT NULL DEFAULT '', " +
                        "PRIMARY KEY(mediaId, sourceId))"
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO source_show_ref_new (mediaId, sourceId, animeUrl) " +
                        "SELECT mediaId, sourceId, animeUrl FROM source_show_ref"
                )
                db.execSQL("DROP TABLE source_show_ref")
                db.execSQL("ALTER TABLE source_show_ref_new RENAME TO source_show_ref")
            }
        }

        /** 4 → 5 (1.10.0, AniList sync spec §5.3 gaps 1–2): the
         *  library gains its real last-modified stamp and the
         *  sync-state table appears. SQLite cannot default a new
         *  column FROM another column, so the backfill is an
         *  explicit UPDATE copying lastWatched — rows whose add
         *  path never set lastWatched honestly land on epoch 0
         *  (spec §5.3 gap 2 / §5.4 rule 5 give stamp-0 rows their
         *  own first-sync treatment). internal (not private like
         *  the older migrations) so the migration contract test
         *  can run this exact object against a manufactured v4
         *  database. */
        internal val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE library ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL("UPDATE library SET updatedAt = lastWatched")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS anilist_sync_state (" +
                        "mediaId INTEGER NOT NULL, " +
                        "anilistEntryId INTEGER, " +
                        "remoteStatus TEXT, " +
                        "remoteUpdatedAt INTEGER NOT NULL, " +
                        "lastSyncedAt INTEGER NOT NULL, " +
                        "dirty INTEGER NOT NULL, " +
                        "deletedLocally INTEGER NOT NULL, " +
                        "deletedAt INTEGER, " +
                        "PRIMARY KEY(mediaId))"
                )
            }
        }

        /** 5 → 6: sync-state gains the remote progress
         *  baseline for three-way merge. Additive nullable
         *  column — legacy rows read null (unknown baseline
         *  progress) and the next sync records the real one;
         *  nothing existing moves. internal so the migration
         *  contract test can run this exact object. */
        internal val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE anilist_sync_state ADD COLUMN baselineProgress INTEGER"
                )
            }
        }

        /** 6 -> 7 (1.22.43, Add source from files):
         *  installed_sources gains [InstalledSource.origin]
         *  (builtin | pack | repo | file) and the pack
         *  record table appears. Existing rows backfill
         *  from what they already say: the built-in repo
         *  URL, or a built-in package whose healed row
         *  lost its repoUrl, is builtin; everything else
         *  is repo. Pack/file rows only exist from this
         *  version on. Additive — nothing existing moves.
         *  internal so the migration contract test can run
         *  this exact object. */
        internal val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE installed_sources ADD COLUMN origin TEXT NOT NULL DEFAULT 'repo'"
                )
                db.execSQL(
                    "UPDATE installed_sources SET origin = 'builtin' WHERE " +
                        "repoUrl = 'builtin://xanyme/regional/index.min.json' OR " +
                        "((repoUrl = '' OR repoUrl IS NULL) AND pkg IN (" +
                        "'eu.kanade.tachiyomi.animeextension.all.animetadka'," +
                        "'eu.kanade.tachiyomi.animeextension.all.anihub'," +
                        "'eu.kanade.tachiyomi.animeextension.all.watchanimeworld'," +
                        "'eu.kanade.tachiyomi.animeextension.all.toonplay'," +
                        "'eu.kanade.tachiyomi.animeextension.all.animex'," +
                        "'eu.kanade.tachiyomi.animeextension.all.miruro'," +
                        "'eu.kanade.tachiyomi.animeextension.all.kickassanime'," +
                        "'eu.kanade.tachiyomi.animeextension.all.animepahe'))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS source_packs (" +
                        "id INTEGER NOT NULL, version TEXT NOT NULL, " +
                        "versionCode INTEGER NOT NULL, " +
                        "installedAt INTEGER NOT NULL, " +
                        "sourcePkgs TEXT NOT NULL, PRIMARY KEY(id))"
                )
            }
        }

        /** 7 -> 8 (1.23.17, owner History proof: Black
         *  Clover Ep1 three times + a blank-title row,
         *  Demon Slayer E19 missing): history gains a
         *  UNIQUE (mediaId, episode) index so one episode
         *  can only ever have one row. The table is
         *  rebuilt deduped — newest watchedAt wins, and
         *  title/cover come from the newest row that
         *  actually has them, so the blank-title twin
         *  heals into the real row instead of surviving.
         *  internal so the migration contract test can
         *  run this exact object. */
        internal val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS history_new (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "mediaId INTEGER NOT NULL, title TEXT NOT NULL, " +
                        "coverUrl TEXT, episode INTEGER NOT NULL, " +
                        "watchedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "INSERT INTO history_new (mediaId, title, coverUrl, episode, watchedAt) " +
                        "SELECT h.mediaId, " +
                        "COALESCE((SELECT h2.title FROM history h2 " +
                        "WHERE h2.mediaId = h.mediaId AND h2.episode = h.episode " +
                        "AND TRIM(h2.title) <> '' ORDER BY h2.watchedAt DESC LIMIT 1), ''), " +
                        "(SELECT h3.coverUrl FROM history h3 " +
                        "WHERE h3.mediaId = h.mediaId AND h3.episode = h.episode " +
                        "AND h3.coverUrl IS NOT NULL AND TRIM(h3.coverUrl) <> '' " +
                        "ORDER BY h3.watchedAt DESC LIMIT 1), " +
                        "h.episode, MAX(h.watchedAt) " +
                        "FROM history h GROUP BY h.mediaId, h.episode"
                )
                db.execSQL("DROP TABLE history")
                db.execSQL("ALTER TABLE history_new RENAME TO history")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS " +
                        "index_history_mediaId_episode " +
                        "ON history (mediaId, episode)"
                )
            }
        }

        @Volatile private var INSTANCE: AppDatabase? = null
        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java, "xanyme.db"
                ).addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4,
                    MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
                    MIGRATION_7_8
                )
                    // No destructive fallback (2026-12-11 review):
                    // a migration gap must fail loudly in testing,
                    // never silently erase the viewer's library.
                    .build().also { INSTANCE = it }
            }
    }
}
