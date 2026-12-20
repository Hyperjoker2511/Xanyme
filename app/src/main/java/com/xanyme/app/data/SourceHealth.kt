package com.xanyme.app.data

import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Short, plain reason for a failure — the app shows these on screen
 * instead of swallowing errors (plan Step 0: honest errors, always).
 * Cancellation is never converted into a "reason"; it propagates.
 *
 * This delegates to the PlainWords table ([plainUserReason]) since
 * the 1.2.0 conviction: the old body built the string as
 * `"$name: $msg"` — the exception's CLASS NAME prefixed onto its
 * message — so every screen that reached for this helper leaked a
 * raw class name to the TV (the owner's photo of the source-opened
 * title page: "HttpException: HTTP error 500", character-exact this
 * function's output for the host's HttpException). PlainWords is
 * the one translation table; this helper remains so existing call
 * sites keep compiling, and every one of them now speaks plainly.
 * The full technical chain lives in [fullReason] / Diagnostics.
 */
fun Throwable.userReason(): String = plainUserReason()

/**
 * The FULL cause chain, one line per cause — the player's error
 * surface shows this verbatim (1.1.7). The short [userReason] form
 * cost a diagnosis round in 1.1.6: the owner could only read
 * "https and http something" off the TV because the screen showed
 * a friendly summary plus an error-code name, while the real
 * exception text (which names the exact cause) stayed hidden.
 * Nothing here is truncated per-line; the chain is capped at 8
 * causes so a pathological chain can't flood the screen (the view
 * scrolls and the text is selectable regardless).
 */
fun Throwable.fullReason(): String {
    val parts = mutableListOf<String>()
    var t: Throwable? = this
    val seen = mutableSetOf<Throwable>()
    while (t != null && seen.add(t) && parts.size < 8) {
        val name = t::class.simpleName ?: "Error"
        val msg = t.message?.trim().orEmpty()
        parts += if (msg.isBlank() || msg == name) name else "$name: $msg"
        t = t.cause
    }
    return parts.joinToString("\ncaused by: ")
}

/** Proven-working state of one loaded source (plan Step 1b). */
sealed interface SourceStatus {
    data object Unknown : SourceStatus
    data object Testing : SourceStatus
    data class Working(val proof: String) : SourceStatus
    data class Failed(val reason: String) : SourceStatus
}

/**
 * Stream health, separate from catalog health (1.22.44):
 * a source can be Working for catalog (browse/details/
 * episodes answer) while its stream road is failing —
 * AnimePahe's exact shape. Catalog success NEVER marks
 * streaming ready; only a successful play clears a
 * stream-failing mark.
 */
sealed interface StreamStatus {
    data object Unknown : StreamStatus
    data object Ready : StreamStatus
    data class Failing(val reason: String) : StreamStatus
}

/**
 * Per-source health registry. A source only earns "working" by
 * completing a real catalogue call (the self-test); failures keep
 * their real reason here so every screen can show it.
 */
object SourceHealth {
    private val _statuses = MutableStateFlow<Map<Long, SourceStatus>>(emptyMap())
    val statuses: StateFlow<Map<Long, SourceStatus>> = _statuses.asStateFlow()

    fun statusOf(sourceId: Long): SourceStatus = _statuses.value[sourceId] ?: SourceStatus.Unknown

    /**
     * True only when at least one currently-loaded source has PROVEN
     * working (passed its self-test). Playback entry points check
     * this: with no working source there is nothing to play through,
     * so the viewer is routed to the Sources screen instead of
     * landing on a bare player error (1.1.1 no-source routing).
     */
    fun hasWorkingSource(): Boolean =
        LoadedExtensions.all().any { statusOf(it.id) is SourceStatus.Working }

    /** The loaded sources that have proven working right now. */
    fun workingSources(): List<AnimeCatalogueSource> =
        LoadedExtensions.all().filter { statusOf(it.id) is SourceStatus.Working }

    fun set(sourceId: Long, status: SourceStatus) {
        _statuses.update { it + (sourceId to status) }
    }

    /** Forget one source's status entirely (used on uninstall, so
     *  nothing keeps reporting the state of a removed source). */
    fun remove(sourceId: Long) {
        _statuses.update { it - sourceId }
        _streamStatuses.update { it - sourceId }
        persistStream()
    }

    // Stream-failing marks persist across restart
    // (1.22.45 P2): a source whose stream road failed
    // yesterday still says so today until a play
    // clears it — never silently reset by a restart.
    private var appContext: android.content.Context? = null

    fun init(context: android.content.Context) {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences(
            "source_stream_health",
            android.content.Context.MODE_PRIVATE
        )
        val restored = prefs.getStringSet("failing", emptySet())
            .orEmpty().mapNotNull { line ->
                val id = line.substringBefore('|')
                    .toLongOrNull() ?: return@mapNotNull null
                id to StreamStatus.Failing(
                    line.substringAfter('|', "stream failing")
                )
            }.toMap()
        if (restored.isNotEmpty()) {
            _streamStatuses.update { restored + it }
        }
    }

    private fun persistStream() {
        val context = appContext ?: return
        val lines = _streamStatuses.value.entries
            .mapNotNull { (id, status) ->
                (status as? StreamStatus.Failing)?.let {
                    "$id|${it.reason.replace('|', '/')}"
                }
            }.toSet()
        context.getSharedPreferences(
            "source_stream_health",
            android.content.Context.MODE_PRIVATE
        ).edit().putStringSet("failing", lines).apply()
    }

    private val _streamStatuses =
        MutableStateFlow<Map<Long, StreamStatus>>(emptyMap())
    val streamStatuses: StateFlow<Map<Long, StreamStatus>> =
        _streamStatuses.asStateFlow()

    fun streamStatusOf(sourceId: Long): StreamStatus =
        _streamStatuses.value[sourceId] ?: StreamStatus.Unknown

    /** The stream road failed (extraction gave nothing
     *  playable). Catalog status is untouched. */
    fun markStreamFailing(sourceId: Long, reason: String) {
        if (sourceId == 0L) return
        _streamStatuses.update {
            it + (sourceId to StreamStatus.Failing(reason))
        }
        persistStream()
    }

    /** A stream actually played: the only clear. */
    fun markStreamReady(sourceId: Long) {
        if (sourceId == 0L) return
        _streamStatuses.update {
            it + (sourceId to StreamStatus.Ready)
        }
        persistStream()
    }

    /** Plain suffix for status lines, or null when the
     *  stream road has no failing mark to name. */
    fun streamFailingWords(sourceId: Long): String? =
        (streamStatusOf(sourceId) as? StreamStatus.Failing)
            ?.let { "stream failing — ${it.reason}" }

    /**
     * The self-test (1.1.9): the four-leg check — search →
     * episodes → video links → playable-link check — run by
     * [SourceSelfTest], which sets this registry's status from the
     * verdict (Working only when all four legs answer) and stores
     * the per-leg words. [db] enables pairing-aware legs,
     * persistence and Diagnostics recording; without it the check
     * still runs and the verdict lives in [SourceTestStore].
     */

    /**
     * Manual play is ground truth (owner 2026-12-18: ToonPlay
     * "Check failed" while the video played). The first real
     * playing frame from a source marks it Working everywhere —
     * health registry, live test store and the durable row —
     * so a stale failed check never lies against proven play.
     */
    suspend fun markPlayedWorking(
        sourceId: Long,
        sourceName: String,
        db: AppDatabase?
    ) {
        // Successful play clears the stream-failing mark
        // (and only play does — browsing does not).
        markStreamReady(sourceId)
        markProvenWorking(
            sourceId, sourceName, db, "Played on this device"
        )
    }

    /**
     * Manual use is ground truth (owner 2026-12-18): a
     * source the viewer just browsed (shows listed) or
     * opened episodes from is Working, whatever an older
     * background check said. Same durable write as play.
     */
    suspend fun markProvenWorking(
        sourceId: Long,
        sourceName: String,
        db: AppDatabase?,
        proof: String
    ) {
        if (sourceId == 0L) return
        // A check running right now keeps its Testing
        // words until it lands; proven use still records
        // the durable verdict underneath it.
        if (statusOf(sourceId) !is SourceStatus.Testing) {
            set(sourceId, SourceStatus.Working("Working — $proof"))
        }
        val result = SourceTestResult(
            sourceId = sourceId,
            sourceName = sourceName,
            testedAt = System.currentTimeMillis(),
            searchOk = true,
            episodesOk = true,
            videosOk = true,
            playableOk = true,
            searchNote = proof,
            episodesNote = proof,
            videosNote = proof,
            playableNote = proof
        )
        SourceTestStore.set(result)
        if (db != null) {
            try {
                db.sourceTests().upsert(result)
            } catch (t: Throwable) {
                // In-memory verdict stands if the write fails.
            }
        }
    }

    suspend fun selfTest(
        source: AnimeCatalogueSource,
        db: AppDatabase? = null,
        manual: Boolean = false
    ): SourceStatus {
        // Row 307 pacing: background checks (startup /
        // install / pack / update) wait for navigation
        // idle, run 1-wide on phone and TV, and never
        // start while a drill-in or the player is in
        // front. A manual tap runs at once, unpaced.
        if (manual) {
            SourceSelfTest.run(source, db, manual = true)
        } else {
            SelfTestPacing.runBackground {
                SourceSelfTest.run(source, db, manual = false)
            }
        }
        return statusOf(source.id)
    }
}
