package com.xanyme.app.data

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The AniList sync facade + engine (1.10.0, Packages B/C —
 * spec 190 §5). The facade signatures are the contract the
 * Settings door and the sign-in panel are built against and
 * do not change:
 *
 *  - [uiState] is what the Settings door renders while a run
 *    is in flight.
 *  - [syncNow] runs a sync and returns its plain-words summary.
 *    full=false is a push-flush only; full=true is the full
 *    pull → reconcile → push of §5.4.
 *  - [onAppOpen] / [onForeground] / [onScreenOpen] are the
 *    frequent-pull triggers: a full pull whenever the last
 *    complete pull is over [SYNC_PULL_FRESH_MS] old, plus the
 *    debounced dirty-watch for the process's life. A
 *    push-flush also pulls first when the pull is stale, so
 *    a local change never overwrites (or auto-creates over)
 *    a newer tracker entry unseen.
 *
 * All library / sync-state writes the engine makes live in
 * THIS file (the choke-point grep gate allowlists it beside
 * LibraryStore.kt).
 */
sealed class SyncUiState {
    object Idle : SyncUiState()
    data class Running(val text: String) : SyncUiState()
    data class Done(val summary: String) : SyncUiState()
}

// ---- §7.3 save documents (S5): two variants, chosen per call.
// A null status variable is NEVER emitted; the progress-only
// variant's document contains no status token at all.
const val SAVE_WITH_STATUS = """
mutation (${'$'}id: Int, ${'$'}mediaId: Int, ${'$'}status: MediaListStatus, ${'$'}progress: Int) {
  SaveMediaListEntry(id: ${'$'}id, mediaId: ${'$'}mediaId, status: ${'$'}status, progress: ${'$'}progress) {
    id
    mediaId
    status
    progress
    updatedAt
  }
}
"""

const val SAVE_PROGRESS_ONLY = """
mutation (${'$'}id: Int, ${'$'}mediaId: Int, ${'$'}progress: Int) {
  SaveMediaListEntry(id: ${'$'}id, mediaId: ${'$'}mediaId, progress: ${'$'}progress) {
    id
    mediaId
    progress
    updatedAt
  }
}
"""

const val COLLECTION_MAX_CHUNKS = 25
private const val ABSENCE_CAP_ENTRIES = 11_000

/**
 * Completeness sanity for absence-deletion, shared by both
 * trackers. A complete pull can still be a truncated or
 * wrong-account answer wearing a 200: if a large share of
 * the baselined shows is suddenly absent, that is suspect,
 * never a mass deletion. A handful of removals always
 * applies (the ordinary "removed it on the website" case,
 * including in a small library where it is a large share);
 * beyond that, absence applies only when at most a quarter
 * of the baselined shows are absent. A legit mass removal
 * past the threshold fails safe: the rows stay local and a
 * diagnostic says why, instead of the library being cleared
 * on a suspect answer. Pure.
 */
internal fun absenceDeletionSane(baselinedCount: Int, absentCount: Int): Boolean {
    if (absentCount <= 0 || baselinedCount <= 0) return false
    if (absentCount <= 10) return true
    return absentCount * 4 <= baselinedCount
}
/**
 * The status a push may send for a local row. COMPLETED is
 * only pushable against a VERIFIED total the watched count
 * has actually reached: both trackers inflate progress to
 * their own total on a completed push, so COMPLETED at
 * 21 watched with an unknown (or larger, or stale-smaller)
 * total ticks episodes never watched — the owner bug
 * "watched 21, full tick". Anything unverified pushes as
 * WATCHING with the honest progress; callers refresh the
 * total first (AniList media episodes / MAL num_episodes)
 * and heal the local row to match what was pushed. Pure.
 */
internal fun pushableStatus(
    status: String,
    progress: Int,
    totalEpisodes: Int?
): String =
    if (status == "COMPLETED" &&
        (totalEpisodes == null || totalEpisodes <= 0 ||
            progress != totalEpisodes)
    ) {
        "WATCHING"
    } else {
        status
    }

/** A deliberate local decrease against the recorded
 *  baseline (untick / untick-all). Such a change is exempt
 *  from pull-before-push: the pull is exactly what used to
 *  resurrect the ticks before the decrease could be sent. */
internal fun isDeliberateDecrease(
    baselineProgress: Int?,
    localProgress: Int
): Boolean = baselineProgress != null && localProgress < baselineProgress

/** One field's three-way merge outcome. */
internal data class FieldMerge<T>(
    val value: T,
    /** Both sides changed the field away from baseline. */
    val conflict: Boolean,
    /** The local value won (only meaningful on conflict /
     *  decrease bookkeeping for diagnostics). */
    val localWon: Boolean
)

/**
 * Three-way merge of ONE field (status or progress),
 * shared by both trackers — never max, never unconditional
 * higher-remote-wins (the 1.22.21 untick-resurrection bug:
 * MAL pulled its higher number over a deliberate local
 * decrease, AniList max-merged the same way, and whichever
 * sync ran second re-ticked everything).
 *
 *  - Local and remote agree: that value.
 *  - Baseline known, only one side changed: that side —
 *    a deliberate decrease wins while the remote is
 *    unchanged, and a remote decrease (unticked on the
 *    other device / website) lands locally the same way.
 *  - Baseline known, both changed: the NEWER stamp wins.
 *    A tie, or a missing stamp on the remote side with a
 *    dirty local change, keeps the deliberate local edit;
 *    otherwise the tracker wins ties (tracker-first).
 *  - Baseline unknown (legacy row / first sync): newer
 *    stamp wins when both stamps exist; a dirty local
 *    change wins over an unstamped remote; otherwise the
 *    remote wins. Stamps are epoch ms; 0 = unknown (MAL
 *    updated_at is sometimes absent — never invented).
 *
 * Pure, so unit tests pin every branch.
 */
internal fun <T> mergeField(
    baseline: T?,
    local: T,
    remote: T,
    localStampMs: Long,
    remoteStampMs: Long,
    localDirty: Boolean
): FieldMerge<T> {
    if (local == remote) return FieldMerge(local, conflict = false, localWon = false)
    if (baseline != null) {
        val localChanged = local != baseline
        val remoteChanged = remote != baseline
        return when {
            localChanged && !remoteChanged ->
                FieldMerge(local, conflict = false, localWon = true)
            remoteChanged && !localChanged ->
                FieldMerge(remote, conflict = false, localWon = false)
            else -> {
                // Both changed (neither-changed cannot reach
                // here: local != remote means at least one
                // differs from baseline).
                val localNewer = when {
                    localStampMs > 0L && remoteStampMs > 0L ->
                        localStampMs > remoteStampMs ||
                            (localStampMs == remoteStampMs &&
                                localDirty)
                    remoteStampMs <= 0L && localDirty -> true
                    else -> false
                }
                if (localNewer) {
                    FieldMerge(local, conflict = true, localWon = true)
                } else {
                    FieldMerge(remote, conflict = true, localWon = false)
                }
            }
        }
    }
    val localWins = when {
        localStampMs > 0L && remoteStampMs > 0L ->
            localStampMs > remoteStampMs ||
                (localStampMs == remoteStampMs && localDirty)
        localDirty -> true
        else -> false
    }
    return FieldMerge(
        if (localWins) local else remote,
        conflict = false,
        localWon = localWins
    )
}

private const val SKEW_LIMIT_MS = 120_000L
/** Tracker-first freshness: a pull older than this is stale.
 *  Foreground / Home / Library / Details triggers and any
 *  push-flush pull first when stale, so the other device's
 *  watching lands here within minutes, not hours. */
const val SYNC_PULL_FRESH_MS = 45_000L
private const val PERIODIC_PULL_MS = 2L * 60L * 1000L
private const val PUSH_DEBOUNCE_MS = 4_000L

/** Remote → local status (§5.2). REPEATING maps to WATCHING;
 *  the raw remote status is preserved in sync-state. */
fun mapRemoteStatusToLocal(remote: String): String? = when (remote) {
    "CURRENT" -> "WATCHING"
    "PLANNING" -> "PLANNING"
    "COMPLETED" -> "COMPLETED"
    "PAUSED" -> "ON_HOLD"
    "DROPPED" -> "DROPPED"
    "REPEATING" -> "REPEATING"
    else -> null
}

/** Local → remote status (§5.2). */
fun mapLocalStatusToRemote(local: String): String? = when (local) {
    "WATCHING" -> "CURRENT"
    "PLANNING" -> "PLANNING"
    "COMPLETED" -> "COMPLETED"
    "ON_HOLD" -> "PAUSED"
    "REPEATING" -> "REPEATING"
    "DROPPED" -> "DROPPED"
    else -> null
}

const val SYNC_EXPIRED_LINE = "Your AniList sign-in has expired — sign in again to keep syncing"
const val SYNC_BROKEN_TOKEN_LINE =
    "Your saved AniList sign-in can't be read on this device — sign in again to keep syncing"
const val SYNC_RATE_LIMIT_LINE = "AniList is busy right now — sync paused and will try again later"
const val SYNC_NO_CONNECTION_LINE =
    "Couldn't reach AniList — your changes are saved on this TV and will sync later"
const val SYNC_TOO_LARGE_LINE = "Your AniList list is too large to sync in one go — sync paused"
const val SYNC_PARTIAL_PUSH_LINE =
    "Some shows couldn't be updated on AniList — they're saved here and will be tried again"

/** The sync plain-words mapping (§5.6, S11) — GraphQL error
 *  maps + HTTP statuses, NOT Throwables (plainReason keeps
 *  serving the Throwable paths, unchanged). */
fun syncPlainReason(httpStatus: Int?, errors: List<Map<String, Any>>?): String = when {
    httpStatus == 401 -> SYNC_EXPIRED_LINE
    httpStatus == 429 -> SYNC_RATE_LIMIT_LINE
    httpStatus == 500 || httpStatus == 502 || httpStatus == 503 ->
        "AniList itself had a problem — sync will try again later"
    errors?.any { it["message"]?.toString() == "Not Found." } == true ->
        "AniList doesn't have that show on your list any more"
    !errors.isNullOrEmpty() -> "AniList refused that change"
    httpStatus != null -> "AniList refused that change"
    else -> SYNC_NO_CONNECTION_LINE
}


/** Settings sync detail lines (1.23.16, row 637):
 *  line 1 last pull / last push / pending count in
 *  plain words, line 2 the FULL last summary (never
 *  one-line-truncated). Username is the card's own
 *  first line. Pure. */
fun syncDetailLines(
    lastPullMs: Long,
    lastPushMs: Long,
    pending: Int?,
    summary: String?,
    nowMs: Long = System.currentTimeMillis()
): List<String> {
    fun whenText(atMs: Long): String {
        if (atMs <= 0L) return "never"
        val date = java.util.Date(atMs)
        val today = java.text.SimpleDateFormat(
            "yyyy-MM-dd", java.util.Locale.US
        ).format(date) == java.text.SimpleDateFormat(
            "yyyy-MM-dd", java.util.Locale.US
        ).format(java.util.Date(nowMs))
        val time = java.text.SimpleDateFormat(
            "HH:mm", java.util.Locale.US
        ).format(date)
        return if (today) {
            "today $time"
        } else {
            java.text.SimpleDateFormat(
                "yyyy-MM-dd", java.util.Locale.US
            ).format(date) + " $time"
        }
    }
    val pendingText = when {
        pending == null -> "pending changes unknown"
        pending == 0 -> "nothing waiting to send"
        pending == 1 -> "1 change waiting to send"
        else -> "$pending changes waiting to send"
    }
    return listOf(
        "Last pull " + whenText(lastPullMs) +
            " · Last push " + whenText(lastPushMs) +
            " · " + pendingText,
        summary?.takeIf { it.isNotBlank() }
            ?: "Not synced yet"
    )
}

object AniListSync {

    private val _uiState = MutableStateFlow<SyncUiState>(SyncUiState.Idle)
    val uiState: StateFlow<SyncUiState> = _uiState

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runMutex = Mutex()
    private val supervisorStarted = AtomicBoolean(false)

    @Volatile private var followUpFull: Boolean? = null
    @Volatile private var followUpManual: Boolean = false
    // Deferred retry (1.23.16, row 638, MAL's shape): a
    // trigger during backoff is queued, never discarded.
    private val retryLock = Any()
    private var retryJob: kotlinx.coroutines.Job? = null
    private var pendingRetryFull: Boolean? = null
    private var pushJob: kotlinx.coroutines.Job? = null
    // Frequent-pull triggers arrive in bursts (foreground +
    // Home composing together); one attempt per window, so a
    // burst never queues a duplicate follow-up pull.
    @Volatile private var lastPullTriggerMs = 0L

    // Auto-sync backoff (1.20.1), MalSync's ladder: a failed
    // auto run waits 30 s doubling to 15 min (429 starts at
    // 60 s) instead of the supervisor retrying a dirty push
    // every 5 s forever. Manual Sync now bypasses it.
    @Volatile private var nextAutoAttemptMs = 0L
    @Volatile private var consecutiveFailures = 0

    private fun noteFailure(rateLimited: Boolean = false) {
        consecutiveFailures++
        val shift = (consecutiveFailures - 1).coerceAtMost(5)
        var wait = 30_000L shl shift
        if (rateLimited) wait = maxOf(wait, 60_000L)
        nextAutoAttemptMs = nowMs() + wait.coerceAtMost(15L * 60L * 1000L)
    }

    private fun noteSuccess() {
        consecutiveFailures = 0
        nextAutoAttemptMs = 0L
    }

    private fun autoAllowed(): Boolean = nowMs() >= nextAutoAttemptMs

    /** Queue ONE auto run for when backoff expires,
     *  coalesced (full wins). Re-reads the deadline. */
    private fun scheduleDeferredRetry(
        context: Context, full: Boolean
    ) {
        val appContext = context.applicationContext
        synchronized(retryLock) {
            pendingRetryFull =
                (pendingRetryFull == true) || full
            if (retryJob?.isActive == true) return
            retryJob = appScope.launch {
                while (true) {
                    val waitMs = nextAutoAttemptMs - nowMs()
                    if (waitMs <= 0L) break
                    delay(waitMs)
                }
                val runFull = synchronized(retryLock) {
                    val pending = pendingRetryFull
                    pendingRetryFull = null
                    retryJob = null
                    pending
                }
                if (runFull != null &&
                    AniListAuth.isSignedIn(appContext) &&
                    !AniListAuth.isExpired(appContext)
                ) {
                    runCatching {
                        syncNow(appContext, runFull)
                    }
                }
            }
        }
    }

    /** Debounced push-flush after a watched write
     *  (1.23.16, row 639): bursts coalesce into one
     *  push; during backoff it queues deferred. */
    fun requestPush(context: Context) {
        val appContext = context.applicationContext
        if (!AniListAuth.isSignedIn(appContext) ||
            AniListAuth.isExpired(appContext)
        ) {
            return
        }
        startSupervisor(appContext, initialSync = false)
        pushJob?.cancel()
        pushJob = appScope.launch {
            delay(PUSH_DEBOUNCE_MS)
            runCatching {
                syncNow(appContext, full = false)
            }
        }
    }

    /** Immediate flush (player ON_STOP, 1.23.16): runs
     *  in the sync scope so leaving the player cannot
     *  cancel it; backoff queues it deferred instead. */
    fun flushPush(context: Context) {
        val appContext = context.applicationContext
        if (!AniListAuth.isSignedIn(appContext) ||
            AniListAuth.isExpired(appContext)
        ) {
            return
        }
        pushJob?.cancel()
        appScope.launch {
            // ON_STOP flush only when something is
            // actually dirty/watched-changed — leaving
            // the player cleanly costs no network.
            if (pendingCount(appContext) > 0) {
                runCatching {
                    syncNow(appContext, full = false)
                }
            }
        }
    }

    /** Changes waiting to send (Settings line). */
    suspend fun pendingCount(context: Context): Int =
        runCatching {
            val database = db(context.applicationContext)
            val localIds = database.library().all()
                .first().map { it.mediaId }.toSet()
            // Honest count: a dirty row with no local
            // entry and no deletion tombstone can never
            // push — it is not "waiting to send".
            database.anilistSync().all().count {
                it.deletedLocally ||
                    (it.dirty && it.mediaId in localIds)
            }
        }.getOrDefault(0)

    // ---- Test seams (production: always null / real clock) ----
    internal var dbOverride: AppDatabase? = null
    internal var authClientOverride: AniListAuthClient? = null
    internal var nowMs: () -> Long = { System.currentTimeMillis() }
    /** Total-episodes refresh for an unverified COMPLETED
     *  push (test seam; production asks AniList's media
     *  record, the same source the pull's episodes come
     *  from). Null = total still unknown. */
    internal var totalRefresherOverride: (suspend (Int) -> Int?)? = null

    /** Test-only isolation (row 659): the singleton's
     *  auto backoff / deferred retry / follow-up state
     *  is process state, so one scenario's 401/429 must
     *  never gate the next scenario's direct syncNow —
     *  in production that state is exactly what stops
     *  auto triggers hammering after a failure, while
     *  manual Sync now bypasses it. */
    internal fun resetStateForTest() {
        synchronized(retryLock) {
            retryJob?.cancel()
            retryJob = null
            pendingRetryFull = null
        }
        pushJob?.cancel()
        pushJob = null
        followUpFull = null
        followUpManual = false
        lastPullTriggerMs = 0L
        noteSuccess()
        _uiState.value = SyncUiState.Idle
    }

    private suspend fun refreshTotal(mediaId: Int): Int? =
        totalRefresherOverride?.invoke(mediaId)
            ?: AniListApi.mediaById(mediaId)?.episodes?.takeIf { it > 0 }

    private fun db(context: Context): AppDatabase =
        dbOverride ?: AppDatabase.get(context.applicationContext)

    private fun client(context: Context): AniListAuthClient =
        authClientOverride ?: AniListAuthClient(
            tokenProvider = { AniListAuth.token(context.applicationContext) }
        )

    /** [manual] = viewer tapped Sync now (or just
     *  signed in): bypasses auto backoff (1.23.16,
     *  row 638, MAL's shape). Auto triggers during
     *  backoff queue one deferred retry and leave the
     *  recorded summary untouched. */
    suspend fun syncNow(
        context: Context,
        full: Boolean,
        manual: Boolean = false
    ): String {
        val appContext = context.applicationContext
        if (!AniListAuth.isSignedIn(appContext)) {
            return if (AniListAuth.hasBrokenToken(appContext)) {
                SYNC_BROKEN_TOKEN_LINE
            } else {
                "Not signed in to AniList"
            }
        }
        if (!manual && !autoAllowed()) {
            scheduleDeferredRetry(appContext, full)
            return AniListAuth.lastSyncSummary(appContext)
                ?: SYNC_RATE_LIMIT_LINE
        }
        // Pull-before-push: a push-flush with a stale (or
        // never-done) pull becomes a full sync, so the push
        // phase only sends what still differs after the
        // tracker — including the other device's progress and
        // any entry auto-creation would otherwise duplicate
        // or overwrite — has been merged in.
        // EXEMPTION (owner untick bug): when every pending
        // change is a deliberate decrease against its
        // baseline (and no tombstone is pending), the push
        // goes straight out — a pull first is what used to
        // resurrect the unticked episodes before the
        // decrease could be sent. Mixed pending changes
        // still pull, and the three-way merge protects the
        // decrease inside that pull.
        val decreaseOnly = if (full) {
            false
        } else {
            runCatching {
                val database = db(appContext)
                val states = database.anilistSync().all()
                val dirty = states.filter { it.dirty && !it.deletedLocally }
                dirty.isNotEmpty() &&
                    states.none { it.deletedLocally } &&
                    dirty.all { state ->
                        val local = database.library().get(state.mediaId)
                        local != null && isDeliberateDecrease(
                            state.baselineProgress, local.watchedEpisode
                        ) && state.remoteStatus
                            ?.let { mapRemoteStatusToLocal(it) } ==
                            pushableStatus(
                                local.status, local.watchedEpisode,
                                local.totalEpisodes
                            )
                    }
            }.getOrDefault(false)
        }
        val effectiveFull = full ||
            (!decreaseOnly &&
                nowMs() - AniListAuth.lastPullAt(appContext) >= SYNC_PULL_FRESH_MS)
        if (!runMutex.tryLock()) {
            // Coalesce triggers during a run into at most one
            // follow-up run (§5.1 rule 3).
            val prev = followUpFull
            followUpFull = (prev == true) || effectiveFull
            followUpManual = followUpManual || manual
            return (_uiState.value as? SyncUiState.Running)?.text ?: "Sync already running"
        }
        try {
            return runSync(appContext, effectiveFull)
        } finally {
            runMutex.unlock()
            val follow = followUpFull
            val followManual = followUpManual
            followUpFull = null
            followUpManual = false
            if (follow != null) {
                // A queued manual follow-up never
                // hammers straight after a fresh 429:
                // backoff defers it like any auto run.
                if (autoAllowed()) {
                    appScope.launch {
                        runCatching {
                            syncNow(
                                appContext, follow,
                                manual = followManual
                            )
                        }
                    }
                } else {
                    scheduleDeferredRetry(appContext, follow)
                }
            } else if (!autoAllowed()) {
                // Offline/429 delayed retry: pending
                // changes retry once backoff expires,
                // coalesced — never an immediate loop.
                appScope.launch {
                    if (pendingCount(appContext) > 0) {
                        scheduleDeferredRetry(
                            appContext, full = false
                        )
                    }
                }
            }
        }
    }

    fun onAppOpen(context: Context) {
        val appContext = context.applicationContext
        // Round 1: MAL is an optional second tracker with its
        // own watcher/sync (MalSync); it starts here so a
        // MAL-only viewer syncs too, and no-ops when MAL is
        // signed out.
        MalSync.onAppOpen(appContext)
        if (!AniListAuth.isSignedIn(appContext)) return
        startSupervisor(appContext, initialSync = true)
    }

    /** Sign-in just completed in this process (1.20.1): the
     *  supervisor must start NOW — before, it only started
     *  at app open, so signing in during a session meant no
     *  auto push after watching until the next cold start.
     *  The caller runs the first full sync itself. */
    fun onSignedIn(context: Context) {
        val appContext = context.applicationContext
        if (!AniListAuth.isSignedIn(appContext)) return
        noteSuccess()
        startSupervisor(appContext, initialSync = false)
    }

    /** Library opened: frequent pull (see [onScreenOpen]). */
    fun onLibraryOpen(context: Context) = onScreenOpen(context)

    /** Home opened: frequent pull (see [onScreenOpen]). */
    fun onHomeOpen(context: Context) = onScreenOpen(context)

    /** Details opened: frequent pull (see [onScreenOpen]) —
     *  the page observes the library, so a pull landing while
     *  it is open refreshes watched/status in place. */
    fun onDetailsOpen(context: Context) = onScreenOpen(context)

    /** App returned to the foreground: frequent pull. */
    fun onForeground(context: Context) = onScreenOpen(context)

    /** Frequent-pull trigger: when the last COMPLETE pull is
     *  over [SYNC_PULL_FRESH_MS] old (or never happened), run
     *  a full pull → reconcile → push. Backoff-gated, IO
     *  scope only, no UI — focus-safe on both faces. Also a
     *  safety net that starts the supervisor if sign-in
     *  happened without [onSignedIn]. */
    fun onScreenOpen(context: Context) {
        val appContext = context.applicationContext
        MalSync.onScreenOpen(appContext)
        if (!AniListAuth.isSignedIn(appContext) ||
            AniListAuth.isExpired(appContext)
        ) {
            return
        }
        startSupervisor(appContext, initialSync = false)
        if (!autoAllowed()) {
            // Queued, not discarded (1.23.16, row 638):
            // the pull still happens when backoff ends,
            // even if no further screen opens.
            if (nowMs() - AniListAuth.lastPullAt(appContext) >=
                SYNC_PULL_FRESH_MS
            ) {
                scheduleDeferredRetry(appContext, full = true)
            }
            return
        }
        if (_uiState.value is SyncUiState.Running) return
        val sincePull = nowMs() - AniListAuth.lastPullAt(appContext)
        if (sincePull < SYNC_PULL_FRESH_MS) return
        if (nowMs() - lastPullTriggerMs < 20_000L) return
        lastPullTriggerMs = nowMs()
        appScope.launch {
            runCatching { syncNow(appContext, full = true) }
        }
    }

    private fun startSupervisor(context: Context, initialSync: Boolean) {
        if (!supervisorStarted.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        appScope.launch {
          try {
            if (initialSync && autoAllowed()) {
                // App open: full pull when the last complete
                // pull is stale (the normal case after the app
                // sat closed), else a push-flush of anything
                // dirty. lastPullAt, never lastSyncAt: a recent
                // push must not mask an old pull.
                val sincePull = nowMs() - AniListAuth.lastPullAt(appContext)
                runCatching {
                    syncNow(appContext, full = sincePull >= SYNC_PULL_FRESH_MS)
                }
            }
            // Debounced push watch (§5.5): while the process
            // lives, when dirty rows exist whose latest change
            // is >= 10 s old and no run is active, push-flush.
            // This is the after-watching / mark-watched auto
            // push (those writes mark rows dirty via
            // LibraryStore). Backoff-gated (1.20.1) so a
            // failing push is not retried every 5 s.
            while (true) {
                delay(5_000L)
                if (!AniListAuth.isSignedIn(appContext)) continue
                if (AniListAuth.isExpired(appContext)) continue
                if (!autoAllowed()) continue
                if (_uiState.value is SyncUiState.Running) continue
                runCatching {
                    val database = db(appContext)
                    val states = database.anilistSync().all()
                        .filter { it.dirty || it.deletedLocally }
                    val ready = states.any { state ->
                        val stamp = if (state.deletedLocally) {
                            state.deletedAt ?: 0L
                        } else {
                            database.library().get(state.mediaId)?.updatedAt ?: 0L
                        }
                        stamp > 0L && stamp <= nowMs() - PUSH_DEBOUNCE_MS
                    }
                    when {
                        ready -> syncNow(appContext, full = false)
                        nowMs() - AniListAuth.lastPullAt(appContext) >= PERIODIC_PULL_MS ->
                            syncNow(appContext, full = true)
                    }
                }
            }
          } catch (e: CancellationException) {
              throw e
          } catch (t: Throwable) {
              // Supervisor death must not wedge sync for
              // the process life (1.23.16, row 640): reset
              // the started flag so the next screen open
              // restarts it.
              supervisorStarted.set(false)
          }
        }
    }

    // ================= Engine =================

    private class RunAbort(val summary: String) : Exception()

    private suspend fun runSync(context: Context, full: Boolean): String {
        val database = db(context)
        val authClient = client(context)
        val now = nowMs()
        _uiState.value = SyncUiState.Running(if (full) "Syncing with AniList…" else "Sending your changes to AniList…")

        if (AniListAuth.isExpired(context)) {
            return failRun(context, database, "Sync push", SYNC_EXPIRED_LINE,
                "Stored token expiry has passed (JWT exp backstop)")
        }

        var updated = 0
        var added = 0
        var conflicts = 0
        var decreasesKept = 0
        var restored = 0
        var stamp0Merged = 0
        var skewConservative = false
        var skewOffsetMs = 0L
        var isFirstSync = false
        // The account this run is bound to. If a different
        // account signs in mid-run, the run aborts before
        // reconciling / pushing anything against it.
        var runAccountUserId: Int? = null
        // Absence-deletion is allowed only when the baselines
        // are proven to belong to this account (see
        // sanitizeBaselines) AND the pull passes the
        // completeness sanity threshold.
        var absenceTrusted = false
        // Entries skipped because they changed during the
        // pull: also excluded from this run's push, or the
        // push would send the stale local state over the
        // remote change the merge never judged. The next
        // pull merges first, then pushes.
        val generationSkipped = mutableSetOf<Int>()

        try {
            // ---------- Full sync: pull + reconcile ----------
            if (full) {
                // Local generations BEFORE any network: a row
                // the viewer changes while the pull is in
                // flight must be spared by reconcile and by
                // absence-deletion, which only works if the
                // snapshot predates the change. (Snapshotting
                // after the pull baked the change into the
                // "generation" and the guard never fired.)
                val libraryStampsAtPull = database.library().all().first()
                    .associate { it.mediaId to it.updatedAt }
                var userId = AniListAuth.userId(context)
                if (userId == null) {
                    val viewer = authClient.viewer()
                    checkAbort(context, database, viewer, "Sync import")
                    userId = viewer.body?.data?.Viewer?.id
                        ?: return failRun(context, database, "Sync import",
                            syncPlainReason(viewer.httpStatus, viewer.errors),
                            detailOf(viewer))
                }
                runAccountUserId = userId
                absenceTrusted = sanitizeBaselines(context, database, userId)
                // Sync-state snapshot after sanitising, still
                // before the collection network: reconcile and
                // absence judge against this, and re-check the
                // live row before writing.
                val statesSnapshot = database.anilistSync().all()
                    .associateBy { it.mediaId }
                isFirstSync = statesSnapshot.values.none { it.lastSyncedAt != 0L }

                // Complete pull (§5.1 rule 1): ALL chunks, or
                // reconcile NOTHING.
                val groups = mutableListOf<ListGroupDto>()
                var chunk = 1
                var firstDateMs: Long? = null
                var totalEntries = 0
                // Entries/groups AniList sent in a shape we
                // could not read. Any of these disables
                // absence-deletion for the run: an unreadable
                // entry must never read as a removed entry.
                var malformedEntries = 0
                while (true) {
                    if (chunk > COLLECTION_MAX_CHUNKS) {
                        return failRun(context, database, "Sync import",
                            SYNC_TOO_LARGE_LINE,
                            "Collection still had a next chunk after $COLLECTION_MAX_CHUNKS chunks")
                    }
                    val result = authClient.collection(userId, chunk)
                    if (firstDateMs == null) firstDateMs = result.dateMs
                    checkAbort(context, database, result, "Sync import")
                    if (!result.isSuccess) {
                        return failRun(context, database, "Sync import",
                            syncPlainReason(result.httpStatus, result.errors),
                            detailOf(result))
                    }
                    val collection = result.body?.data?.MediaListCollection
                        ?: return failRun(context, database, "Sync import",
                            syncPlainReason(result.httpStatus, result.errors),
                            detailOf(result))
                    if (collection.lists == null) malformedEntries++
                    val lists = collection.lists.orEmpty()
                    groups += lists
                    totalEntries += lists.sumOf { it.entries?.size ?: 0 }
                    if (collection.hasNextChunk == true) chunk++ else break
                }
                if (AniListAuth.userId(context) != runAccountUserId) {
                    return failRun(context, database, "Sync import",
                        "The AniList account changed during sync — nothing was changed here",
                        "Account changed while the collection was being pulled; reconcile aborted")
                }

                // Skew guard (§5.4 clock model): device vs the
                // first response's Date header.
                if (firstDateMs != null) {
                    skewOffsetMs = nowMs() - firstDateMs
                    if (kotlin.math.abs(skewOffsetMs) > SKEW_LIMIT_MS) {
                        skewConservative = true
                        Diagnostics.record(database, "AniList", "anilist", "Sync import",
                            "This TV's clock looks off — sync used the careful conflict rules",
                            "Clock offset vs AniList Date header: ${skewOffsetMs}ms")
                    }
                }

                // present over ALL groups; importable from
                // status groups only, status group wins.
                val allEntries = LinkedHashMap<Int, ListEntryDto>()
                val importable = LinkedHashMap<Int, ListEntryDto>()
                for (group in groups) {
                    if (group.entries == null) malformedEntries++
                    for (entry in group.entries.orEmpty()) {
                        val mediaId = entry.mediaId ?: entry.media?.id
                        if (mediaId == null || mediaId <= 0) {
                            malformedEntries++
                            continue
                        }
                        allEntries.putIfAbsent(mediaId, entry)
                        if (group.isCustomList != true) {
                            importable.putIfAbsent(mediaId, entry)
                        }
                    }
                }
                val present = allEntries.keys
                val absenceDisabled = totalEntries >= ABSENCE_CAP_ENTRIES ||
                    malformedEntries > 0 || !absenceTrusted
                // Primary tracker (1.20.1): when MAL is primary
                // AND connected, status is MAL's call — an
                // AniList pull must not overwrite the local
                // (MAL-aligned) status, or the two trackers
                // flip it back and forth. Progress still
                // merges three-way, and a local status
                // that differs from AniList is pushed to
                // AniList (both-push convergence). MAL primary
                // but signed out: AniList is the only
                // authority present, so it decides as before.
                val primaryIsMalConnected =
                    MalAuth.primaryTracker(context) == MalAuth.TRACKER_MAL &&
                        MalAuth.isSignedIn(context) &&
                        !MalAuth.isExpired(context)

                // ----- Tombstones (rule 6, local deletes) -----
                val tombstoneIds = statesSnapshot.values
                    .filter { it.deletedLocally && it.mediaId > 0 }.map { it.mediaId }.toSet()
                for (mediaId in tombstoneIds) {
                    val state = database.anilistSync().get(mediaId) ?: continue
                    if (!state.deletedLocally) continue
                    val remote = allEntries[mediaId] ?: continue // absent: push phase deletes
                    val remoteStampMs = (remote.updatedAt ?: 0L) * 1000L
                    val deletedAt = state.deletedAt ?: 0L
                    val correctedDeletedMs = deletedAt - skewOffsetMs
                    val remoteNewer = if (skewConservative) {
                        remoteStampMs >= correctedDeletedMs
                    } else {
                        remoteStampMs > correctedDeletedMs
                    }
                    if (remoteNewer) {
                        // The delete loses: restore locally.
                        // Partial COMPLETED heals on restore
                        // too (reviewer P1): restored as
                        // WATCHING and marked dirty, so this
                        // run's push phase re-pushes CURRENT
                        // instead of leaving AniList inflated
                        // behind a clean baseline.
                        val rawMapped = remote.status?.let {
                            mapRemoteStatusToLocal(it)
                        }
                        val mapped = rawMapped?.let {
                            effectiveWatchStatus(
                                it, remote.progress ?: 0,
                                remote.media?.episodes
                            )
                        }
                        if (mapped == null) {
                            Diagnostics.record(database, "AniList", "anilist", "Sync import",
                                "AniList sent a status Xanyme doesn't know — that show was skipped",
                                "mediaId=$mediaId remote status=${remote.status}")
                            continue
                        }
                        database.withTransaction {
                            val current = database.anilistSync().get(mediaId)
                            if (current?.deletedLocally == true) {
                                database.library().upsert(remoteToLibrary(remote, mediaId, mapped, existing = null))
                                database.anilistSync().upsert(
                                    AniListSyncState(
                                        mediaId = mediaId,
                                        anilistEntryId = remote.id,
                                        remoteStatus = remote.status,
                                        baselineProgress = remote.progress ?: 0,
                                        remoteUpdatedAt = remote.updatedAt ?: 0L,
                                        lastSyncedAt = nowMs(),
                                        dirty = mapped != rawMapped
                                    )
                                )
                            }
                        }
                        restored++
                    }
                    // else: delete wins — the push phase sends it.
                }

                // ----- Per-entry reconcile: three-way merge -----
                // Baseline = last remote state recorded
                // (remoteStatus + baselineProgress +
                // remoteUpdatedAt). Status and progress merge
                // as separate fields against that baseline —
                // never max, never unconditional remote-wins:
                // a deliberate local decrease wins while the
                // remote is unchanged, a remote change lands
                // while local is unchanged, and a true
                // both-changed conflict goes to the newer
                // stamp. The baseline always advances to the
                // remote just seen; if the merged result
                // differs from that remote, the row stays
                // dirty and this run's push phase sends it
                // (a failed push then re-merges next pull as
                // local-changed / remote-unchanged and
                // retries the same winner).
                for ((mediaId, remote) in importable) {
                    if (mediaId in tombstoneIds) continue
                    val remoteStatus = remote.status
                    val remoteProgress = remote.progress ?: 0
                    val rawMapped = remoteStatus?.let {
                        mapRemoteStatusToLocal(it)
                    }
                    // Total refresh rides every pull: the
                    // remote media record's episode count
                    // replaces a stale/unknown local total,
                    // which is what lets a partial COMPLETED
                    // be recognised (and healed) at all.
                    val knownTotal = remote.media?.episodes
                        ?: database.library().get(mediaId)?.totalEpisodes
                    val mapped = rawMapped?.let {
                        effectiveWatchStatus(it, remoteProgress, knownTotal)
                    }
                    if (remoteStatus == null || rawMapped == null || mapped == null) {
                        Diagnostics.record(database, "AniList", "anilist", "Sync import",
                            "AniList sent a status Xanyme doesn't know — that show was skipped",
                            "mediaId=$mediaId remote status=$remoteStatus")
                        continue
                    }
                    // Heal obligation: AniList still says
                    // COMPLETED below the known total. The
                    // merged result must differ from the raw
                    // remote (healed WATCHING) and stay dirty
                    // for the re-push, on every path.
                    val healNeeded = partialCompletedHeal(
                        rawMapped, remoteProgress, knownTotal
                    )
                    val remoteStamp = remote.updatedAt ?: 0L
                    val remoteStampMs = remoteStamp * 1000L
                    val snapshotState = statesSnapshot[mediaId]
                    val local = database.library().get(mediaId)

                    // Generation race: the row changed (or was
                    // created) after the pre-network snapshot —
                    // during the pull. Leave it entirely to the
                    // next pull instead of merging against a
                    // baseline/dirty picture from before the
                    // viewer's change.
                    if (local != null &&
                        libraryStampsAtPull[mediaId] != local.updatedAt
                    ) {
                        generationSkipped += mediaId
                        continue
                    }

                    if (local == null) {
                        // Only remote → import (§5.4 field table).
                        database.withTransaction {
                            val currentState = database.anilistSync().get(mediaId)
                            if (currentState?.deletedLocally != true &&
                                database.library().get(mediaId) == null
                            ) {
                                database.library().upsert(
                                    remoteToLibrary(remote, mediaId, mapped, existing = null)
                                )
                                database.anilistSync().upsert(
                                    AniListSyncState(
                                        mediaId = mediaId,
                                        anilistEntryId = remote.id,
                                        remoteStatus = remoteStatus,
                                        baselineProgress = remoteProgress,
                                        remoteUpdatedAt = remoteStamp,
                                        lastSyncedAt = nowMs(),
                                        // Partial COMPLETED import
                                        // heals dirty (see above).
                                        dirty = healNeeded
                                    )
                                )
                            }
                        }
                        added++
                        continue
                    }

                    val baselineStatus = snapshotState?.remoteStatus
                        ?.let { mapRemoteStatusToLocal(it) }
                    val baselineProgress = snapshotState?.baselineProgress
                    val hasBaseline = baselineStatus != null ||
                        baselineProgress != null
                    val localDirty = snapshotState?.dirty == true
                    if (!hasBaseline && local.updatedAt == 0L) stamp0Merged++
                    // Local stamp corrected onto AniList's
                    // clock for the both-changed comparison.
                    val localStampMs = if (local.updatedAt > 0L) {
                        local.updatedAt - skewOffsetMs
                    } else {
                        0L
                    }
                    // Status merge runs on RAW mapped statuses
                    // (the heal is not a remote status change
                    // and must not manufacture a conflict);
                    // the heal is applied to the result below.
                    // Primary MAL connected: local status is
                    // MAL's call and wins outright.
                    val statusMerge = if (primaryIsMalConnected) {
                        FieldMerge(local.status, conflict = false, localWon = true)
                    } else {
                        mergeField(
                            baseline = baselineStatus,
                            local = local.status,
                            remote = rawMapped,
                            localStampMs = localStampMs,
                            remoteStampMs = remoteStampMs,
                            localDirty = localDirty
                        )
                    }
                    val progressMerge = mergeField(
                        baseline = baselineProgress,
                        local = local.watchedEpisode,
                        remote = remoteProgress,
                        localStampMs = localStampMs,
                        remoteStampMs = remoteStampMs,
                        localDirty = localDirty
                    )
                    if (statusMerge.conflict || progressMerge.conflict) {
                        conflicts++
                    }
                    if (isDeliberateDecrease(
                            baselineProgress, local.watchedEpisode
                        ) && progressMerge.value == local.watchedEpisode &&
                        remoteProgress != local.watchedEpisode
                    ) {
                        decreasesKept++
                    }
                    val resultProgress = progressMerge.value
                    val resultStatus = effectiveWatchStatus(
                        statusMerge.value, resultProgress, knownTotal
                    )
                    // Differs from what AniList HOLDS
                    // (rawMapped / remoteProgress): a healed
                    // result differs and stays dirty for the
                    // re-push. A result that agrees with the
                    // remote is clean even when its pushable
                    // form would differ (remote COMPLETED with
                    // unknown total is AniList's own state —
                    // never downgrade it on a heal guess).
                    val differsFromRemote = healNeeded ||
                        resultStatus != rawMapped ||
                        resultProgress != remoteProgress
                    val differsFromLocal = resultStatus != local.status ||
                        resultProgress != local.watchedEpisode
                    val totalChanged = knownTotal != null &&
                        knownTotal != local.totalEpisodes
                    // Already in agreement, baseline already
                    // this remote, nothing to refresh: no
                    // write at all (no churn, no bounce).
                    if (!differsFromLocal && !differsFromRemote &&
                        !totalChanged && !localDirty &&
                        snapshotState?.remoteStatus == remoteStatus &&
                        snapshotState?.baselineProgress == remoteProgress &&
                        snapshotState?.remoteUpdatedAt == remoteStamp
                    ) {
                        continue
                    }
                    var appliedLocal = false
                    database.withTransaction {
                        val currentState = database.anilistSync().get(mediaId)
                        val currentLocal = database.library().get(mediaId)
                            ?: return@withTransaction
                        // Generation race: changed locally
                        // during the pull — the merge maths
                        // above used a stale row. Skip this
                        // entry entirely (baseline not
                        // advanced); the next frequent pull
                        // re-merges against the fresh row.
                        if (currentLocal.updatedAt != local.updatedAt ||
                            currentState?.deletedLocally == true
                        ) {
                            return@withTransaction
                        }
                        val merged = currentLocal.copy(
                            status = resultStatus,
                            watchedEpisode = resultProgress,
                            // CW ordering: a result that agrees
                            // with the remote raises lastWatched
                            // to the remote stamp (watched on
                            // the other device surfaces here in
                            // real order); a local winner keeps
                            // its own stamp — the remote stamp
                            // is the older state it replaced.
                            lastWatched = if (!differsFromRemote) {
                                maxOf(currentLocal.lastWatched, remoteStampMs)
                            } else {
                                currentLocal.lastWatched
                            },
                            totalEpisodes = knownTotal
                                ?: currentLocal.totalEpisodes,
                            title = remoteTitle(remote) ?: currentLocal.title,
                            coverUrl = remoteCover(remote) ?: currentLocal.coverUrl,
                            updatedAt = if (differsFromLocal) {
                                maxOf(currentLocal.updatedAt, remoteStampMs)
                            } else {
                                currentLocal.updatedAt
                            }
                        )
                        if (merged != currentLocal) {
                            database.library().upsert(merged)
                            appliedLocal = differsFromLocal
                        }
                        database.anilistSync().upsert(
                            (currentState ?: AniListSyncState(mediaId = mediaId)).copy(
                                anilistEntryId = remote.id
                                    ?: currentState?.anilistEntryId,
                                remoteStatus = remoteStatus,
                                baselineProgress = remoteProgress,
                                remoteUpdatedAt = remoteStamp,
                                lastSyncedAt = if (differsFromRemote) {
                                    currentState?.lastSyncedAt ?: 0L
                                } else {
                                    nowMs()
                                },
                                dirty = differsFromRemote,
                                deletedLocally = false,
                                deletedAt = null
                            )
                        )
                    }
                    if (appliedLocal) updated++
                }

                // ----- Remote absence (rule 6) -----
                // Only a COMPLETE pull reaches here (every
                // chunk landed above; a partial pull aborts
                // before any reconcile), so absence is a fact
                // about the tracker, never a guess. An entry
                // with a baseline that is absent was removed
                // on AniList:
                //  - AniList is the deciding tracker (primary,
                //    or MAL primary-but-absent): the removal
                //    clears the local row too, dirty or not —
                //    tracker-first. The generation re-check
                //    inside the transaction spares a row the
                //    viewer changed DURING this pull.
                //  - MAL is primary and connected: AniList's
                //    removal clears only AniList's baseline.
                //    The row stays (MAL decides), and with no
                //    entry id / remote status and dirty=false
                //    the push phase will not recreate it until
                //    a real local change marks it dirty.
                // An empty remote list against existing
                // baselines is treated as suspect (wrong
                // account / truncated answer), never as a
                // mass deletion. So is a pull where a large
                // share of baselined shows is suddenly absent
                // (absenceDeletionSane), a pull with unreadable
                // entries, and baselines not proven to belong
                // to this account (absenceDisabled covers the
                // last two; unproven baselines are stripped
                // before the pull, so they never reach here).
                val baselined = statesSnapshot.values.filter {
                    it.mediaId > 0 && !it.deletedLocally &&
                        it.lastSyncedAt != 0L &&
                        (it.anilistEntryId != null || it.remoteStatus != null)
                }
                val baselinedAbsent = baselined.filter { it.mediaId !in present }
                if (!absenceDisabled && !isFirstSync && baselinedAbsent.isNotEmpty()) {
                    if (totalEntries == 0) {
                        Diagnostics.record(database, "AniList", "anilist", "Sync import",
                            "AniList sent an empty list — nothing was removed here",
                            "${baselinedAbsent.size} shows have an AniList baseline but the pulled list was empty; absence was not applied")
                    } else if (!absenceDeletionSane(baselined.size, baselinedAbsent.size)) {
                        Diagnostics.record(database, "AniList", "anilist", "Sync import",
                            "AniList's list looked incomplete — nothing was removed here",
                            "${baselinedAbsent.size} of ${baselined.size} baselined shows were absent from the pulled list; absence was not applied")
                    } else if (AniListAuth.userId(context) != runAccountUserId) {
                        Diagnostics.record(database, "AniList", "anilist", "Sync import",
                            "The AniList account changed during sync — nothing was removed here",
                            "Account changed during reconcile; absence was not applied")
                    } else {
                        for (state in baselinedAbsent) {
                            val stampAtPull = libraryStampsAtPull[state.mediaId]
                                ?: continue
                            // Judge the LIVE row, never the
                            // snapshot alone: the snapshot can
                            // be stale by the time absence runs
                            // (the viewer, or the other
                            // tracker's sync, wrote during the
                            // pull/reconcile). The baseline must
                            // still be exactly the one absence
                            // was judged against, and the
                            // library generation must not have
                            // moved since before the network.
                            database.withTransaction {
                                val current = database.anilistSync().get(state.mediaId)
                                val currentLocal = database.library().get(state.mediaId)
                                val baselineUnchanged = current != null &&
                                    !current.deletedLocally &&
                                    current.anilistEntryId == state.anilistEntryId &&
                                    current.remoteStatus == state.remoteStatus &&
                                    current.baselineProgress == state.baselineProgress &&
                                    current.remoteUpdatedAt == state.remoteUpdatedAt &&
                                    current.lastSyncedAt == state.lastSyncedAt
                                if (!baselineUnchanged || currentLocal == null ||
                                    currentLocal.updatedAt != stampAtPull
                                ) {
                                    return@withTransaction
                                }
                                if (primaryIsMalConnected) {
                                    if (!current.dirty) {
                                        database.anilistSync().upsert(
                                            current.copy(
                                                anilistEntryId = null,
                                                remoteStatus = null,
                                                baselineProgress = null,
                                                remoteUpdatedAt = 0L,
                                                lastSyncedAt = 0L
                                            )
                                        )
                                    } else {
                                        // Local change pending
                                        // (live dirty flag, not the
                                        // snapshot's): keep it and
                                        // re-push as a NEW entry
                                        // (no entry id).
                                        database.anilistSync().upsert(
                                            current.copy(
                                                anilistEntryId = null,
                                                remoteStatus = null,
                                                baselineProgress = null,
                                                remoteUpdatedAt = 0L,
                                                lastSyncedAt = 0L
                                            )
                                        )
                                    }
                                } else {
                                    database.library().delete(state.mediaId)
                                    database.anilistSync().delete(state.mediaId)
                                }
                            }
                        }
                    }
                }
                // The pull is complete and reconciled: stamp
                // it even if the push below fails, so the
                // frequent-pull throttle measures pull age,
                // not push luck.
                if (AniListAuth.userId(context) == runAccountUserId) {
                    AniListAuth.recordPull(context, nowMs())
                }
            } else {
                // Push-flush: baselines are still judged
                // before use — a dirty entry's stored entry id
                // belongs to the account that built it and
                // must never be sent under a different (or
                // unproven) account.
                runAccountUserId = AniListAuth.userId(context)
                absenceTrusted = sanitizeBaselines(
                    context, database, runAccountUserId
                )
            }

            if (runAccountUserId != null &&
                AniListAuth.userId(context) != runAccountUserId
            ) {
                return failRun(context, database, "Sync push",
                    "The AniList account changed during sync — nothing was sent",
                    "Account changed before the push phase; push aborted")
            }

            // ---------- Push phase (rules 3/6; the whole of a
            // push-flush run) ----------
            val pushResult = pushPhase(
                context, database, authClient, isFirstSync,
                runAccountUserId, generationSkipped
            )
            if (pushResult.failed == 0) {
                AniListAuth.recordPush(context, nowMs())
            }
            if (pushResult.failed > 0) {
                return failRun(context, database, "Sync push", SYNC_PARTIAL_PUSH_LINE,
                    "${pushResult.failed} entr${if (pushResult.failed == 1) "y" else "ies"} failed to push and stayed dirty")
            }

            // Shows with no AniList identity can never sync;
            // counted out loud (1.20.1) instead of silently
            // absent from the numbers.
            val allLocal = runCatching {
                database.library().all().first()
            }.getOrDefault(emptyList())
            val unmatchedLocal = allLocal.count { it.mediaId < 0 }
            val matchedLocal = allLocal.count { it.mediaId > 0 }
            val summary = buildSuccessSummary(
                now, updated, added, pushResult.updated,
                conflicts, restored, stamp0Merged, unmatchedLocal,
                matchedLocal, decreasesKept
            )
            // Every successful run writes its count
            // breakdown to Diagnostics (re-check fix
            // 1.21.0, MAL's twin), so a surprising summary
            // can be traced to the exact branch.
            Diagnostics.record(
                database, "AniList", "anilist", "Sync", summary,
                "full=$full library=${allLocal.size} " +
                    "matched=$matchedLocal synthetic=$unmatchedLocal " +
                    "updated=$updated added=$added " +
                    "sent=${pushResult.updated} conflicts=$conflicts " +
                    "decreasesKept=$decreasesKept " +
                    "restored=$restored stamp0Merged=$stamp0Merged"
            )
            noteSuccess()
            AniListAuth.recordSync(context, summary, nowMs())
            _uiState.value = SyncUiState.Done(summary)
            return summary
        } catch (abort: RunAbort) {
            _uiState.value = SyncUiState.Done(abort.summary)
            return abort.summary
        } catch (e: kotlinx.coroutines.CancellationException) {
            _uiState.value = SyncUiState.Idle
            throw e
        } catch (t: Throwable) {
            // Never leave the door (and every auto trigger
            // gated on Running) wedged by an unexpected
            // failure: record it as a failed run instead.
            return failRun(context, database, "Sync",
                SYNC_NO_CONNECTION_LINE,
                "Unexpected sync failure: ${t.javaClass.simpleName}")
        }
    }

    private data class PushOutcome(val updated: Int, val failed: Int)

    /**
     * Account binding for baselines, judged before any
     * network use of them. Baselines (entry id / remote
     * status / last-synced) describe ONE account's list: if
     * they are not proven to belong to [userId] — a different
     * account signed in, or legacy baselines whose owner was
     * never recorded — they are stripped, never used. The
     * library itself is never cleared on an account change;
     * dirty flags and tombstones survive (a pending local
     * change pushes as a new entry under the current
     * account, a tombstone with no entry id deletes nothing
     * remotely). Returns true when absence-deletion may be
     * judged against the baselines this run.
     */
    private suspend fun sanitizeBaselines(
        context: Context,
        database: AppDatabase,
        userId: Int?
    ): Boolean {
        val states = database.anilistSync().all()
        val hasBaselines = states.any {
            it.anilistEntryId != null || it.remoteStatus != null ||
                it.baselineProgress != null || it.lastSyncedAt != 0L
        }
        if (userId != null && userId > 0 &&
            (!hasBaselines || AniListAuth.baselinesBelongTo(context, userId))
        ) {
            // No baselines, or proven same-account baselines:
            // baselines built from here belong to this account.
            AniListAuth.recordBaselineAccount(context, userId)
            return true
        }
        if (hasBaselines) {
            database.withTransaction {
                for (state in states) {
                    if (state.anilistEntryId != null ||
                        state.remoteStatus != null ||
                        state.baselineProgress != null ||
                        state.lastSyncedAt != 0L
                    ) {
                        database.anilistSync().upsert(
                            state.copy(
                                anilistEntryId = null,
                                remoteStatus = null,
                                baselineProgress = null,
                                remoteUpdatedAt = 0L,
                                lastSyncedAt = 0L
                            )
                        )
                    }
                }
            }
            Diagnostics.record(database, "AniList", "anilist", "Sync import",
                "AniList sync started fresh for this account — your library was kept",
                "Stored baselines were not proven to belong to the signed-in account and were cleared before use; absence-deletion was disabled for this run")
        }
        if (userId != null && userId > 0) {
            AniListAuth.recordBaselineAccount(context, userId)
        }
        return false
    }

    private suspend fun pushPhase(
        context: Context,
        database: AppDatabase,
        authClient: AniListAuthClient,
        isFirstSync: Boolean,
        runAccountUserId: Int?,
        skipMediaIds: Set<Int> = emptySet()
    ): PushOutcome {
        var pushed = 0
        var failed = 0

        // Dirty entries, most-recently-changed first (§5.5).
        val states = database.anilistSync().all()
        val dirtyEntries = states.filter {
            it.dirty && !it.deletedLocally && it.mediaId > 0 &&
                it.mediaId !in skipMediaIds
        }
            .mapNotNull { state -> database.library().get(state.mediaId)?.let { state to it } }
            .sortedByDescending { it.second.updatedAt }
        val total = dirtyEntries.size
        var done = 0
        for ((state, local) in dirtyEntries) {
            // Account changed mid-push: stop before sending
            // this account's entry ids under another account.
            if (runAccountUserId != null &&
                AniListAuth.userId(context) != runAccountUserId
            ) {
                throw RunAbort(failRun(context, database, "Sync push",
                    "The AniList account changed during sync — sending stopped",
                    "Account changed during the push phase"))
            }
            // Never push COMPLETED against an unknown or
            // unverified total: AniList inflates progress
            // to its own total on COMPLETED, ticking
            // episodes never watched (watched 21 → full
            // tick). Refresh the total from AniList's media
            // record first; still unverified pushes as
            // CURRENT with the honest progress and heals
            // the local row to match.
            var localRow = local
            if (localRow.status == "COMPLETED" &&
                pushableStatus(
                    localRow.status, localRow.watchedEpisode,
                    localRow.totalEpisodes
                ) != "COMPLETED"
            ) {
                val refreshed = refreshTotal(state.mediaId)
                if (refreshed != null && refreshed != localRow.totalEpisodes) {
                    // Metadata-only refresh: keep the row's
                    // generation stamp so the dirty change
                    // being pushed stays the same change.
                    val updatedRow = localRow.copy(totalEpisodes = refreshed)
                    database.library().upsert(updatedRow)
                    localRow = updatedRow
                }
            }
            val pushLocalStatus = pushableStatus(
                localRow.status, localRow.watchedEpisode,
                localRow.totalEpisodes
            )
            val baselineMapped = state.remoteStatus?.let { mapRemoteStatusToLocal(it) }
            // Remote already holds this exact COMPLETED
            // (unknown total is AniList's own state): the
            // dirty flag is stale bookkeeping, not a change
            // to send — pushing CURRENT would downgrade a
            // completion AniList itself recorded.
            if (localRow.status == "COMPLETED" &&
                pushLocalStatus != "COMPLETED" &&
                baselineMapped == "COMPLETED" &&
                state.baselineProgress == localRow.watchedEpisode
            ) {
                database.anilistSync().upsert(state.copy(dirty = false))
                done++
                continue
            }
            val remoteStatusForLocal =
                mapLocalStatusToRemote(pushLocalStatus)
            if (remoteStatusForLocal == null) {
                failed++
                done++
                continue
            }
            // REPEATING preservation (§5.2/§7.3): send status
            // only if the local status differs from what the
            // remembered remote status maps to. A healed
            // push (pushLocalStatus != local status) always
            // sends its status explicitly.
            // A REPEATING remote row whose local face is
            // WATCHING is progress-only: sending CURRENT
            // would destroy the repeating state (§5.2).
            val baselineForCompare =
                if (state.remoteStatus == "REPEATING" &&
                    pushLocalStatus == "WATCHING"
                ) {
                    "WATCHING"
                } else {
                    baselineMapped
                }
            val sendStatus = baselineForCompare == null ||
                baselineForCompare != pushLocalStatus ||
                pushLocalStatus != localRow.status
            val result = authClient.saveEntry(
                entryId = state.anilistEntryId,
                mediaId = state.mediaId,
                status = if (sendStatus) remoteStatusForLocal else null,
                progress = localRow.watchedEpisode
            )
            checkAbort(context, database, result, "Sync push")
            if (result.httpStatus == 429) {
                throw RunAbort(
                    failRun(context, database, "Sync push", SYNC_RATE_LIMIT_LINE, detailOf(result))
                )
            }
            val saved = result.body?.data?.SaveMediaListEntry
            if (!result.isSuccess || saved == null) {
                Diagnostics.record(database, "AniList", "anilist", "Sync push",
                    syncPlainReason(result.httpStatus, result.errors), detailOf(result))
                failed++
            } else {
                database.withTransaction {
                    val current = database.anilistSync().get(state.mediaId)
                    if (current != null) {
                        // Dirty-generation race: the viewer may
                        // have changed this show again while the
                        // save was in flight (LibraryStore moved
                        // updatedAt and re-marked dirty). Only
                        // clear dirty when the row still holds
                        // exactly what was pushed; otherwise the
                        // baseline advances but the newer change
                        // stays dirty for the next push.
                        val currentLocal = database.library().get(state.mediaId)
                        val unchanged = currentLocal != null &&
                            currentLocal.updatedAt == localRow.updatedAt &&
                            currentLocal.status == localRow.status &&
                            currentLocal.watchedEpisode == localRow.watchedEpisode &&
                            !current.deletedLocally
                        // Heal the local row itself when the
                        // push went out healed (unverified
                        // COMPLETED pushed as CURRENT): the
                        // local COMPLETED must not survive a
                        // clean baseline, or every later pull
                        // re-fights it.
                        if (unchanged && currentLocal != null &&
                            pushLocalStatus != localRow.status
                        ) {
                            database.library().upsert(
                                currentLocal.copy(
                                    status = pushLocalStatus
                                )
                            )
                        }
                        // Baseline = what AniList now holds,
                        // from the save response itself. If
                        // AniList adjusted the progress anyway
                        // (its own inflation), the baseline
                        // records THAT truth and the row stays
                        // dirty: the next pull merges local
                        // against the inflated baseline as a
                        // deliberate decrease and pushes the
                        // honest count back.
                        val savedProgress = saved.progress
                            ?: localRow.watchedEpisode
                        val savedStatus = saved.status
                            ?: if (sendStatus) {
                                remoteStatusForLocal
                            } else {
                                current.remoteStatus
                            }
                        database.anilistSync().upsert(
                            current.copy(
                                anilistEntryId = saved.id ?: current.anilistEntryId,
                                remoteStatus = savedStatus,
                                baselineProgress = savedProgress,
                                remoteUpdatedAt = saved.updatedAt ?: current.remoteUpdatedAt,
                                lastSyncedAt = nowMs(),
                                dirty = when {
                                    !unchanged -> current.dirty
                                    savedProgress != localRow.watchedEpisode -> true
                                    else -> false
                                }
                            )
                        )
                    }
                }
                pushed++
            }
            done++
            if (total > 0) {
                _uiState.value = SyncUiState.Running(
                    if (isFirstSync) "First sync — $done of $total shows…"
                    else "Syncing — $done of $total shows…"
                )
            }
        }

        // Tombstones (rule 6): delete remotely by entry id, or
        // just drop the sync-state row when there is nothing
        // on AniList to delete / the delete is confirmed.
        val tombstones = database.anilistSync().all()
            .filter { it.deletedLocally && it.mediaId > 0 }
        for (state in tombstones) {
            if (runAccountUserId != null &&
                AniListAuth.userId(context) != runAccountUserId
            ) {
                throw RunAbort(failRun(context, database, "Sync push",
                    "The AniList account changed during sync — sending stopped",
                    "Account changed during the push phase"))
            }
            val entryId = state.anilistEntryId
            if (entryId == null) {
                if (malDeletePending(context, state.mediaId)) {
                    // AniList side is done, MAL side is not:
                    // keep the tombstone (it blocks MAL
                    // re-import) with no stamp, so the
                    // supervisor does not re-trigger on it
                    // alone. It is dropped by a later run
                    // once MAL's baseline is gone.
                    if (state.deletedAt != null ||
                        state.remoteStatus != null ||
                        state.baselineProgress != null
                    ) {
                        database.anilistSync().upsert(
                            state.copy(
                                remoteStatus = null,
                                baselineProgress = null,
                                remoteUpdatedAt = 0L,
                                dirty = false,
                                deletedAt = null
                            )
                        )
                    }
                } else {
                    database.anilistSync().delete(state.mediaId)
                }
                continue
            }
            val result = authClient.deleteEntry(entryId)
            checkAbort(context, database, result, "Sync push")
            if (result.httpStatus == 429) {
                throw RunAbort(
                    failRun(context, database, "Sync push", SYNC_RATE_LIMIT_LINE, detailOf(result))
                )
            }
            val notFound = result.errors?.any { it["message"]?.toString() == "Not Found." } == true
            if (result.isSuccess || notFound) {
                if (malDeletePending(context, state.mediaId)) {
                    // Confirmed on AniList, still pending on
                    // MAL (see the entryId == null road):
                    // keep the tombstone so MAL cannot
                    // re-import the removed show.
                    database.anilistSync().upsert(
                        state.copy(
                            anilistEntryId = null,
                            remoteStatus = null,
                            baselineProgress = null,
                            remoteUpdatedAt = 0L,
                            dirty = false,
                            deletedAt = null
                        )
                    )
                } else {
                    database.anilistSync().delete(state.mediaId)
                }
            } else {
                Diagnostics.record(database, "AniList", "anilist", "Sync push",
                    syncPlainReason(result.httpStatus, result.errors), detailOf(result))
                failed++
            }
        }
        // Both-push: the same changes go to MAL too when it
        // is connected — once per phase, debounced inside
        // MalSync; a no-op when MAL is signed out.
        if (pushed > 0) {
            AniListAuth.recordPush(context, nowMs())
            MalSync.requestPush(context)
        }
        return PushOutcome(pushed, failed)
    }

    /** 401 from ANY authenticated call → the expired path
     *  (§5.6): stop the run, flip the auth store to the expired
     *  state the door renders, record the line, library
     *  untouched. 429 is handled by callers that can abort the
     *  whole run with its stage; here it also aborts via
     *  [RunAbort] for viewer/collection calls. */
    private suspend fun checkAbort(
        context: Context,
        database: AppDatabase,
        result: AuthCallResult<*>,
        stage: String
    ) {
        if (result.httpStatus == 401) {
            AniListAuth.markExpired(context)
            throw RunAbort(failRun(context, database, stage, SYNC_EXPIRED_LINE, detailOf(result)))
        }
        if (result.httpStatus == 429) {
            throw RunAbort(failRun(context, database, stage, SYNC_RATE_LIMIT_LINE, detailOf(result)))
        }
    }

    private suspend fun failRun(
        context: Context,
        database: AppDatabase,
        stage: String,
        summary: String,
        detail: String
    ): String {
        noteFailure(rateLimited = summary == SYNC_RATE_LIMIT_LINE)
        Diagnostics.record(database, "AniList", "anilist", stage, summary, detail)
        // The door shows the failure line, but the 6 h pull
        // throttle keys off the last SUCCESS — preserve it.
        AniListAuth.recordSync(context, summary, AniListAuth.lastSyncAt(context))
        _uiState.value = SyncUiState.Done(summary)
        return summary
    }

    private fun detailOf(result: AuthCallResult<*>): String = buildString {
        append("HTTP status: ").append(result.httpStatus?.toString() ?: "none (transport)")
        result.errors?.let { append(" · GraphQL errors: ").append(it.toString()) }
        result.transportError?.let { append(" · Transport: ").append(it) }
    }

    private fun remoteTitle(remote: ListEntryDto): String? {
        val title = remote.media?.title ?: return null
        val picked = title.romaji ?: title.english ?: title.native
        return picked?.takeIf { it.isNotBlank() }
    }

    private fun remoteCover(remote: ListEntryDto): String? =
        remote.media?.coverImage?.extraLarge ?: remote.media?.coverImage?.large

    /** Build a library row from a pulled entry per the §5.4
     *  field table. [existing] null = import (lastWatched =
     *  remote stamp × 1000, score null); non-null = pull-apply
     *  to an existing row (score NEVER touched; lastWatched
     *  only ever raised to the remote stamp,
     *  title/cover refreshed only when non-blank/non-null,
     *  totalEpisodes only when non-null, updatedAt = remote
     *  stamp × 1000). */
    private fun remoteToLibrary(
        remote: ListEntryDto,
        mediaId: Int,
        mappedStatus: String,
        existing: LibraryEntry?
    ): LibraryEntry {
        val remoteStampMs = (remote.updatedAt ?: 0L) * 1000L
        return if (existing == null) {
            LibraryEntry(
                mediaId = mediaId,
                title = remoteTitle(remote) ?: "Unknown",
                coverUrl = remoteCover(remote),
                status = mappedStatus,
                watchedEpisode = remote.progress ?: 0,
                totalEpisodes = remote.media?.episodes,
                score = null,
                lastWatched = remoteStampMs,
                updatedAt = remoteStampMs
            )
        } else {
            existing.copy(
                status = mappedStatus,
                watchedEpisode = remote.progress ?: 0,
                totalEpisodes = remote.media?.episodes ?: existing.totalEpisodes,
                title = remoteTitle(remote) ?: existing.title,
                coverUrl = remoteCover(remote) ?: existing.coverUrl,
                // Continue Watching ordering: a pull that
                // brings the other device's progress raises
                // lastWatched to the remote stamp (never
                // lowers it), so the show surfaces in CW in
                // the order it was actually watched.
                lastWatched = maxOf(existing.lastWatched, remoteStampMs),
                updatedAt = remoteStampMs
            )
        }
    }

    internal fun buildSuccessSummary(
        atMs: Long,
        updated: Int,
        added: Int,
        sent: Int,
        conflicts: Int,
        restored: Int,
        stamp0Merged: Int,
        unmatchedLocal: Int,
        matchedLocal: Int = 0,
        decreasesKept: Int = 0
    ): String {
        val date = Date(atMs)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date) ==
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs()))
        val whenText = if (today) {
            "today at " + SimpleDateFormat("HH:mm", Locale.US).format(date)
        } else {
            "on " + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date) +
                " at " + SimpleDateFormat("HH:mm", Locale.US).format(date)
        }
        return buildString {
            append("Last synced ").append(whenText)
            if (updated == 0 && added == 0 && sent == 0) {
                // Never self-contradict (re-check fix
                // 1.21.0): "everything already matches"
                // beside "N aren't matched" when every
                // library show is synthetic. MAL's wording
                // shape: say nothing changed / empty, and
                // let the unmatched clause explain why.
                when {
                    matchedLocal == 0 && unmatchedLocal > 0 ->
                        append(" — nothing changed")
                    matchedLocal == 0 && unmatchedLocal == 0 ->
                        append(" — your library is empty, so there was nothing to send")
                    else ->
                        append(" — everything already matches AniList")
                }
            } else {
                append(" — ").append(updated).append(" shows updated here, ")
                append(added).append(" added from AniList, ")
                append(sent).append(" sent to AniList")
            }
            if (unmatchedLocal > 0) {
                append(" — ").append(unmatchedLocal)
                    .append(
                        if (unmatchedLocal == 1) {
                            " show in your library isn't matched to AniList yet, so it can't sync"
                        } else {
                            " shows in your library aren't matched to AniList yet, so they can't sync"
                        }
                    )
            }
            if (conflicts > 0) {
                append(" — ").append(conflicts)
                    .append(" show's status was set on AniList and here — the newer change was kept")
            }
            if (decreasesKept > 0) {
                append(" — ").append(decreasesKept)
                    .append(
                        if (decreasesKept == 1) {
                            " show you unticked was kept as you set it"
                        } else {
                            " shows you unticked were kept as you set them"
                        }
                    )
            }
            if (restored > 0) {
                append(" — ").append(restored)
                    .append(" show you removed here was changed on AniList afterwards — it's back in your library")
            }
            if (stamp0Merged > 0) {
                append(" — ").append(stamp0Merged)
                    .append(" shows with no local stamp were merged by the newer change")
            }
        }
    }
}
