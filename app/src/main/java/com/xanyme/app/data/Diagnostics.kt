package com.xanyme.app.data

import kotlinx.coroutines.CancellationException

/**
 * The diagnostics recorder (1.1.9): every source failure — the
 * install check, a title load, a playback attempt — is saved with
 * the source, the stage, a plain-words summary and the FULL error
 * text, and read back on the Diagnostics screen (Settings). This
 * is the owner's "I can't always refer to you" answer: the app
 * keeps the evidence itself.
 *
 * Recording never fails the caller: a diagnostics write that
 * itself errors is dropped quietly (a failure to record a failure
 * must not become a second failure on screen).
 */
object Diagnostics {

    /** Bounded retention (verified, 1.22.37): newest
     *  [MAX_ENTRIES] entries, [MAX_AGE_DAYS] days,
     *  summary truncated to [SUMMARY_MAX] chars, detail
     *  to [DETAIL_MAX] — worst case about 0.9 MB.
     *  Trim runs on every insert and at app start. */
    const val MAX_ENTRIES = 200
    const val MAX_AGE_DAYS = 30L
    const val SUMMARY_MAX = 300
    const val DETAIL_MAX = 4000

    suspend fun record(
        db: AppDatabase,
        sourceName: String,
        sourceId: String,
        stage: String,
        summary: String,
        detail: String
    ) {
        try {
            db.diagnostics().insert(
                DiagnosticEntry(
                    sourceName = sourceName,
                    sourceId = sourceId,
                    stage = stage,
                    summary = summary.take(SUMMARY_MAX),
                    detail = detail.take(DETAIL_MAX)
                )
            )
            db.diagnostics().trim()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // Dropped quietly, by design (see above).
        }
    }

    suspend fun record(
        db: AppDatabase,
        sourceName: String,
        sourceId: String,
        stage: String,
        error: Throwable
    ) {
        if (error is CancellationException) throw error
        record(db, sourceName, sourceId, stage, plainReason(error), error.fullReason())
    }
}
