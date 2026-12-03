package com.xanyme.app

import androidx.room.Room
import com.xanyme.app.data.AniListSyncState
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.LibraryStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * GATE for LibraryStore (1.10.0, AniList sync spec §5.3 gap 3 /
 * §5.1 rule 2): the single choke point every library write
 * goes through. Pinned here, against a real in-memory Room
 * database (the HeroStageContractTest construction):
 *
 *  - an upsert stamps updatedAt (epoch ms, > 0) and creates a
 *    dirty sync-state row for a sync-eligible id;
 *  - a synthetic negative id (source-road show, §5.3 gap 0)
 *    gets NO sync-state row, ever;
 *  - a second upsert preserves the baseline fields a previous
 *    sync recorded while re-marking the entry dirty;
 *  - a delete removes the library row and leaves a timestamped
 *    tombstone (dirty preserved as-is; a tombstone created
 *    from nothing starts dirty = false);
 *  - a delete of a negative id leaves no tombstone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class LibraryStoreContractTest {

    private lateinit var db: AppDatabase
    private lateinit var store: LibraryStore

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
        store = LibraryStore(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entry(mediaId: Int, status: String = "WATCHING") = LibraryEntry(
        mediaId = mediaId,
        title = "Show $mediaId",
        coverUrl = "fake://cover$mediaId",
        status = status,
        watchedEpisode = 3,
        totalEpisodes = 12,
        lastWatched = 777L
    )

    @Test
    fun upsert_positiveId_stampsUpdatedAt_andCreatesDirtySyncState() = runBlocking {
        store.upsert(entry(42))

        val saved = db.library().get(42)
        assertNotNull(saved)
        assertTrue("upsert must stamp updatedAt with the write time", saved!!.updatedAt > 0L)
        assertEquals("lastWatched passes through untouched", 777L, saved.lastWatched)

        val state = db.anilistSync().get(42)
        assertNotNull("a sync-eligible upsert must create its sync-state row", state)
        assertTrue("a fresh local change is dirty", state!!.dirty)
        assertNull("a fresh sync-state row starts with a null entry-id baseline", state.anilistEntryId)
        assertNull("a fresh sync-state row starts with a null remote-status baseline", state.remoteStatus)
        assertFalse(state.deletedLocally)
        assertNull(state.deletedAt)
    }

    @Test
    fun upsert_negativeId_createsNoSyncState() = runBlocking {
        store.upsert(entry(-123))

        assertNotNull(db.library().get(-123))
        assertNull("synthetic ids are never sync-eligible", db.anilistSync().get(-123))
        assertTrue(db.anilistSync().all().isEmpty())
    }

    @Test
    fun upsert_secondTime_preservesBaselines_andRemarksDirty() = runBlocking {
        // A previous sync recorded real baselines and cleared dirty.
        db.anilistSync().upsert(
            AniListSyncState(
                mediaId = 7,
                anilistEntryId = 9001,
                remoteStatus = "REPEATING",
                remoteUpdatedAt = 1_700_000_000L,
                lastSyncedAt = 1_700_000_100_000L,
                dirty = false
            )
        )

        store.upsert(entry(7, status = "COMPLETED"))

        val state = db.anilistSync().get(7)!!
        assertTrue("the new local change re-marks the entry dirty", state.dirty)
        assertEquals(9001, state.anilistEntryId)
        assertEquals("REPEATING", state.remoteStatus)
        assertEquals(1_700_000_000L, state.remoteUpdatedAt)
        assertEquals(1_700_000_100_000L, state.lastSyncedAt)
    }

    @Test
    fun delete_positiveId_removesRow_andLeavesTombstone() = runBlocking {
        store.upsert(entry(55))
        store.delete(55)

        assertNull("the library row is gone", db.library().get(55))
        val state = db.anilistSync().get(55)
        assertNotNull("the delete leaves a tombstone, not a vanishing", state)
        assertTrue(state!!.deletedLocally)
        assertNotNull("the tombstone is timestamped", state.deletedAt)
        assertTrue(state.deletedAt!! > 0L)
        assertTrue("dirty from the earlier upsert is preserved as-is", state.dirty)
    }

    @Test
    fun delete_withoutPriorSyncState_createsCleanTombstone() = runBlocking {
        // A library row that exists with no sync-state row at
        // all (e.g. written before 1.10.0): the tombstone is
        // created from nothing, with null baselines and
        // dirty = false (spec §5.3 gap 3).
        db.library().upsert(entry(56))
        store.delete(56)

        assertNull(db.library().get(56))
        val state = db.anilistSync().get(56)!!
        assertTrue(state.deletedLocally)
        assertNotNull(state.deletedAt)
        assertFalse(state.dirty)
        assertNull(state.anilistEntryId)
        assertNull(state.remoteStatus)
    }

    @Test
    fun delete_negativeId_leavesNoTombstone() = runBlocking {
        store.upsert(entry(-9))
        store.delete(-9)

        assertNull(db.library().get(-9))
        assertNull(db.anilistSync().get(-9))
        assertTrue(db.anilistSync().all().isEmpty())
    }
}
