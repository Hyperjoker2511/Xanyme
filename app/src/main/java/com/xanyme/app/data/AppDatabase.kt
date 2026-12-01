package com.xanyme.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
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
    val lastWatched: Long = 0L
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

@Entity(tableName = "history")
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
    val versionCode: Int = 0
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
 */
@Entity(tableName = "source_show_ref")
data class SourceShowRef(
    @PrimaryKey val mediaId: Int,
    val sourceId: Long,
    val animeUrl: String
)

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
interface ProgressDao {
    @Query("SELECT * FROM progress WHERE mediaId = :mediaId ORDER BY updatedAt DESC")
    suspend fun forMedia(mediaId: Int): List<WatchProgress>

    @Query("SELECT * FROM progress WHERE `key` = :key")
    suspend fun get(key: String): WatchProgress?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(p: WatchProgress)

    @Query("SELECT * FROM progress ORDER BY updatedAt DESC LIMIT 50")
    suspend fun recent(): List<WatchProgress>
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY watchedAt DESC LIMIT 100")
    fun all(): Flow<List<HistoryEntry>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(e: HistoryEntry)

    @Query("DELETE FROM history WHERE watchedAt < :before")
    suspend fun trimOlderThan(before: Long)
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setPick(p: AnimeSourcePick)

    /** Drop every stored pick of one source (used when that source
     *  is uninstalled: its titles go back to unpicked instead of
     *  pointing at a source that no longer exists). */
    @Query("DELETE FROM anime_source_pick WHERE sourceId = :sourceId")
    suspend fun deletePick(sourceId: String)
}

@Dao
interface SourceShowDao {
    @Query("SELECT * FROM source_show_ref WHERE mediaId = :mediaId")
    suspend fun ref(mediaId: Int): SourceShowRef?

    @Query("SELECT * FROM source_show_ref WHERE sourceId = :sourceId AND animeUrl = :animeUrl")
    suspend fun refByShow(sourceId: Long, animeUrl: String): SourceShowRef?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(ref: SourceShowRef)
}

@Database(
    entities = [LibraryEntry::class, WatchProgress::class, HistoryEntry::class,
        RecentSearch::class, InstalledSource::class, AnimeSourcePick::class,
        SourceShowRef::class],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
    abstract fun progress(): ProgressDao
    abstract fun history(): HistoryDao
    abstract fun search(): SearchDao
    abstract fun source(): SourceDao
    abstract fun sourceShow(): SourceShowDao

    companion object {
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

        @Volatile private var INSTANCE: AppDatabase? = null
        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java, "xanyme.db"
                ).addMigrations(MIGRATION_2_3).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
    }
}
