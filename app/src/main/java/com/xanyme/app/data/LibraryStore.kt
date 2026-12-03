package com.xanyme.app.data

import androidx.room.withTransaction

/**
 * The ONE choke point for library writes (1.10.0, AniList sync
 * spec §5.3 gap 3). Every screen — and backup import — writes
 * the library through here, never through `db.library()`
 * directly (a contract test greps the tree for stray call
 * sites), so no local change can slip past sync bookkeeping.
 *
 * Each write is ONE Room transaction spanning the library row
 * AND its sync-state side effects (spec §5.1 rule 2 — a power
 * cut on the box must never leave an entry that looks
 * unsynced-but-is or synced-but-isn't):
 *
 *  - [upsert] stamps `updatedAt = now` (epoch ms) on the entry
 *    before writing it — `lastWatched` is passed through
 *    untouched, its ordering meaning unchanged — and, for
 *    sync-eligible rows (`mediaId > 0`), marks the entry's
 *    sync-state row dirty, preserving the baseline fields a
 *    previous sync recorded. A fresh sync-state row starts
 *    with null baselines. Re-adding an entry also clears any
 *    tombstone its sync-state row carried: the entry exists
 *    locally again, so it is no longer deleted.
 *  - [delete] removes the library row and, for `mediaId > 0`,
 *    leaves a timestamped tombstone in sync-state instead of
 *    vanishing without a trace (spec §5.4 rule 6). An existing
 *    row keeps its baselines AND its dirty flag exactly as
 *    they were; a tombstone created from nothing starts with
 *    null baselines and dirty = false.
 *
 * Synthetic negative ids (source-road shows AniList could not
 * match, spec §5.3 gap 0) are NEVER sync-eligible: no
 * sync-state row is created or touched for them, on either
 * operation.
 */
class LibraryStore(private val db: AppDatabase) {

    suspend fun upsert(entry: LibraryEntry) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.library().upsert(entry.copy(updatedAt = now))
            if (entry.mediaId > 0) {
                val existing = db.anilistSync().get(entry.mediaId)
                db.anilistSync().upsert(
                    existing?.copy(
                        dirty = true,
                        deletedLocally = false,
                        deletedAt = null
                    ) ?: AniListSyncState(
                        mediaId = entry.mediaId,
                        dirty = true
                    )
                )
            }
        }
    }

    /** Same semantics as the DAO's delete it replaces: remove
     *  the library row for [mediaId] (a no-op when absent). */
    suspend fun delete(mediaId: Int) {
        db.withTransaction {
            db.library().delete(mediaId)
            if (mediaId > 0) {
                val now = System.currentTimeMillis()
                val existing = db.anilistSync().get(mediaId)
                db.anilistSync().upsert(
                    existing?.copy(
                        deletedLocally = true,
                        deletedAt = now
                    ) ?: AniListSyncState(
                        mediaId = mediaId,
                        dirty = false,
                        deletedLocally = true,
                        deletedAt = now
                    )
                )
            }
        }
    }
}
