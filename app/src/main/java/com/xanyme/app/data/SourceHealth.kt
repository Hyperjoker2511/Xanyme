package com.xanyme.app.data

import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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
    /** Browse/catalog answered, stream not proven:
     *  never shown as Working. */
    data class NotProven(val reason: String) : SourceStatus
    data class Failed(val reason: String) : SourceStatus
}

/**
 * Stream health, separate from catalog health (1.22.44):
 * a source can be Working for catalog (browse/details/
 * episodes answer) while its stream road is failing —
 * exactly that shape. Catalog success NEVER marks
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
    // Patch 3 twins: health is keyed by IDENTITY
    // (origin + package + name + language), never by
    // the bare source id twins share. The id-keyed
    // StateFlows below are a published view of the
    // ACTIVE copy per id, so existing screens keep
    // reading [statuses]/[streamStatuses] by id and
    // always see the active twin's verdict. Legacy
    // id-keyed records apply only while the id is
    // unambiguous (one registered copy); once twins
    // exist they are claimed by the then-active copy
    // at install time or ignored — never inherited
    // by the other copy.
    private val identityStatuses =
        MutableStateFlow<Map<String, SourceStatus>>(
            emptyMap()
        )
    private val legacyStatuses =
        MutableStateFlow<Map<Long, SourceStatus>>(
            emptyMap()
        )
    private val _statuses =
        MutableStateFlow<Map<Long, SourceStatus>>(
            emptyMap()
        )
    val statuses: StateFlow<Map<Long, SourceStatus>> =
        _statuses.asStateFlow()

    private fun keyForId(sourceId: Long): String =
        LoadedExtensions.activeIdentityForId(sourceId)
            ?: "id:$sourceId"

    private fun legacyApplies(sourceId: Long): Boolean =
        !LoadedExtensions.isTwinAmbiguous(sourceId)

    fun statusOf(sourceId: Long): SourceStatus {
        identityStatuses.value[keyForId(sourceId)]
            ?.let { return it }
        if (legacyApplies(sourceId)) {
            legacyStatuses.value[sourceId]?.let { return it }
        }
        return SourceStatus.Unknown
    }

    /** Verdict of one exact copy (Manage twin row). */
    fun statusOfIdentity(identity: String): SourceStatus =
        identityStatuses.value[identity]
            ?: SourceStatus.Unknown

    /** Republish the id-keyed active view (twin
     *  switch / registration changes). */
    fun republish() {
        val statusById = mutableMapOf<Long, SourceStatus>()
        val streamById = mutableMapOf<Long, StreamStatus>()
        for (entry in LoadedExtensions.allRegistered()) {
            if (!entry.active) continue
            val id = entry.source.id
            val status = statusOf(id)
            if (status !is SourceStatus.Unknown) {
                statusById[id] = status
            }
            val stream = streamStatusOf(id)
            if (stream !is StreamStatus.Unknown) {
                streamById[id] = stream
            }
        }
        for ((id, status) in legacyStatuses.value) {
            if (id !in statusById && legacyApplies(id)) {
                statusById[id] = status
            }
        }
        for ((id, stream) in legacyStreamStatuses.value) {
            if (id !in streamById && legacyApplies(id)) {
                streamById[id] = stream
            }
        }
        _statuses.value = statusById
        _streamStatuses.value = streamById
    }

    /** Claim legacy id-keyed health for the copy that
     *  was active when its twin installed. */
    fun claimLegacyForIdentity(
        sourceId: Long,
        identity: String
    ) {
        legacyStatuses.value[sourceId]?.let { status ->
            if (identity !in identityStatuses.value) {
                identityStatuses.update {
                    it + (identity to status)
                }
            }
            legacyStatuses.update { it - sourceId }
        }
        legacyStreamStatuses.value[sourceId]?.let { stream ->
            if (identity !in identityStreamStatuses.value) {
                identityStreamStatuses.update {
                    it + (identity to stream)
                }
            }
            legacyStreamStatuses.update { it - sourceId }
            persistStream()
        }
        legacyLastSuccess.remove(sourceId)?.let { at ->
            lastStreamSuccessAt.putIfAbsent(identity, at)
        }
        republish()
    }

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
        val key = keyForId(sourceId)
        identityStatuses.update { it + (key to status) }
        if (!key.startsWith("id:")) {
            legacyStatuses.update { it - sourceId }
        }
        republish()
    }

    fun setForIdentity(
        identity: String,
        status: SourceStatus
    ) {
        identityStatuses.update {
            it + (identity to status)
        }
        republish()
    }

    /** Forget one source's status entirely (used on uninstall, so
     *  nothing keeps reporting the state of a removed source). */
    fun remove(sourceId: Long) {
        val key = keyForId(sourceId)
        testingPrevious.remove(key)
        identityStatuses.update { it - key }
        identityStreamStatuses.update { it - key }
        lastStreamSuccessAt.remove(key)
        legacyStatuses.update { it - sourceId }
        legacyStreamStatuses.update { it - sourceId }
        legacyLastSuccess.remove(sourceId)
        persistStream()
        republish()
    }

    /** Forget ONE copy's health (uninstall). The
     *  twin's verdict is untouched; legacy id state
     *  is dropped only when this copy was the active
     *  one (or the id is ambiguous), so it can never
     *  pass to the promoted twin. */
    fun removeIdentity(identity: String, sourceId: Long) {
        testingPrevious.remove(identity)
        identityStatuses.update { it - identity }
        identityStreamStatuses.update { it - identity }
        lastStreamSuccessAt.remove(identity)
        val active = LoadedExtensions
            .activeIdentityForId(sourceId)
        if (active == null ||
            identityKeysMatch(active, identity) ||
            LoadedExtensions.isTwinAmbiguous(sourceId)
        ) {
            legacyStatuses.update { it - sourceId }
            legacyStreamStatuses.update { it - sourceId }
            legacyLastSuccess.remove(sourceId)
        }
        persistStream()
        republish()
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
        // Patch 3 lines: "idn\t<identity>\t<reason>"
        // for a named copy; legacy "id|reason" applies
        // only while that id is unambiguous.
        val identityRestored =
            mutableMapOf<String, StreamStatus>()
        val legacyRestored =
            mutableMapOf<Long, StreamStatus>()
        for (line in prefs.getStringSet(
            "failing", emptySet()
        ).orEmpty()) {
            if (line.startsWith("idn\t")) {
                val parts = line.split('\t', limit = 3)
                val identity = parts.getOrNull(1)
                    ?: continue
                identityRestored[identity] =
                    StreamStatus.Failing(
                        parts.getOrNull(2)
                            ?: "stream failing"
                    )
            } else {
                val id = line.substringBefore('|')
                    .toLongOrNull() ?: continue
                legacyRestored[id] = StreamStatus.Failing(
                    line.substringAfter(
                        '|', "stream failing"
                    )
                )
            }
        }
        if (identityRestored.isNotEmpty()) {
            identityStreamStatuses.update {
                identityRestored + it
            }
        }
        if (legacyRestored.isNotEmpty()) {
            legacyStreamStatuses.update {
                legacyRestored + it
            }
        }
        // Per-server health memory (1.23.16, row 634):
        // "identity\tserverKey\tsuccess\tfail\tstreak".
        for (line in prefs.getStringSet(
            "server_health", emptySet()
        ).orEmpty()) {
            val parts = line.split('\t')
            if (parts.size != 5) continue
            serverHealth[parts[0] + "\t" + parts[1]] =
                StreamWalkPolicy.ServerHealthMemory(
                    lastSuccessMs = parts[2].toLongOrNull() ?: 0L,
                    lastFailMs = parts[3].toLongOrNull() ?: 0L,
                    failStreak = parts[4].toIntOrNull() ?: 0
                )
        }
        republish()
    }

    private fun persistStream() {
        val context = appContext ?: return
        val lines = mutableSetOf<String>()
        for ((identity, status) in
            identityStreamStatuses.value) {
            (status as? StreamStatus.Failing)?.let {
                lines += "idn\t" + identity + "\t" +
                    it.reason.replace('\t', ' ')
                        .replace('\n', ' ')
            }
        }
        for ((id, status) in legacyStreamStatuses.value) {
            (status as? StreamStatus.Failing)?.let {
                lines += "$id|${it.reason.replace('|', '/')}"
            }
        }
        context.getSharedPreferences(
            "source_stream_health",
            android.content.Context.MODE_PRIVATE
        ).edit().putStringSet("failing", lines).apply()
    }

    private val identityStreamStatuses =
        MutableStateFlow<Map<String, StreamStatus>>(
            emptyMap()
        )
    private val legacyStreamStatuses =
        MutableStateFlow<Map<Long, StreamStatus>>(
            emptyMap()
        )
    private val _streamStatuses =
        MutableStateFlow<Map<Long, StreamStatus>>(
            emptyMap()
        )
    val streamStatuses: StateFlow<Map<Long, StreamStatus>> =
        _streamStatuses.asStateFlow()

    fun streamStatusOf(sourceId: Long): StreamStatus {
        identityStreamStatuses.value[keyForId(sourceId)]
            ?.let { return it }
        if (legacyApplies(sourceId)) {
            legacyStreamStatuses.value[sourceId]
                ?.let { return it }
        }
        return StreamStatus.Unknown
    }

    fun streamStatusOfIdentity(
        identity: String
    ): StreamStatus =
        identityStreamStatuses.value[identity]
            ?: StreamStatus.Unknown

    // Last stream success per source (1.22.54 Patch 1):
    // failover order is pick / last-working / health,
    // never package alphabet. In-memory (a restart
    // falls back to health rank, honestly).
    private val lastStreamSuccessAt =
        java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val legacyLastSuccess =
        java.util.concurrent.ConcurrentHashMap<Long, Long>()

    // Aperture adapt: resolve-latency EMA + short
    // cooldown, in-memory only. Order shaping only —
    // never auto-disable, never hide a source.
    private val latencyEmaMs =
        java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val cooldownUntilMs =
        java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun recordResolveLatency(sourceId: Long, elapsedMs: Long) {
        if (sourceId == 0L) return
        val key = keyForId(sourceId)
        latencyEmaMs[key] = StreamWalkPolicy.latencyEma(
            latencyEmaMs[key], elapsedMs
        )
    }

    fun latencyEmaMs(sourceId: Long): Long =
        latencyEmaMs[keyForId(sourceId)] ?: Long.MAX_VALUE

    fun isCoolingDown(
        sourceId: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean =
        (cooldownUntilMs[keyForId(sourceId)] ?: 0L) > nowMs

    fun lastStreamSuccessAtMs(sourceId: Long): Long =
        lastStreamSuccessAt[keyForId(sourceId)]
            ?: if (legacyApplies(sourceId)) {
                legacyLastSuccess[sourceId] ?: 0L
            } else {
                0L
            }

    /** Health rank for failover order: 0 ready/working,
     *  1 unknown/testing, 2 failed/failing. Breaker-open
     *  (3) is judged by the caller at attempt time. */
    fun failoverHealthRank(sourceId: Long): Int = when {
        streamStatusOf(sourceId) is StreamStatus.Ready -> 0
        streamStatusOf(sourceId) is StreamStatus.Failing -> 2
        statusOf(sourceId) is SourceStatus.Working -> 0
        statusOf(sourceId) is SourceStatus.Failed -> 2
        else -> 1
    }


    // ---- Per-server health memory (1.23.16, row 634) ----
    // Remembered-working servers walk first, known-dead
    // last (still visible/tappable). Keyed by source
    // identity + server key, persisted beside the stream
    // marks so a restart keeps the lesson.
    private val serverHealth =
        java.util.concurrent.ConcurrentHashMap<
            String, StreamWalkPolicy.ServerHealthMemory>()

    private fun serverHealthKey(
        sourceId: Long, serverKey: String
    ): String = keyForId(sourceId) + "\t" +
        serverKey.replace('\t', ' ').replace('\n', ' ')

    fun serverHealthRank(
        sourceId: Long,
        serverKey: String,
        nowMs: Long = System.currentTimeMillis()
    ): Int = StreamWalkPolicy.serverHealthRank(
        serverHealth[serverHealthKey(sourceId, serverKey)],
        nowMs
    )

    fun recordServerOutcome(
        sourceId: Long,
        serverKey: String,
        playable: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (sourceId == 0L || serverKey.isBlank()) return
        val key = serverHealthKey(sourceId, serverKey)
        val previous = serverHealth[key]
            ?: StreamWalkPolicy.ServerHealthMemory()
        serverHealth[key] = if (playable) {
            previous.onSuccess(nowMs)
        } else {
            previous.onFailure(nowMs)
        }
        // Bound the memory: oldest failures fall out first.
        if (serverHealth.size > 512) {
            serverHealth.entries
                .sortedBy {
                    maxOf(
                        it.value.lastSuccessMs,
                        it.value.lastFailMs
                    )
                }
                .take(serverHealth.size - 512)
                .forEach { serverHealth.remove(it.key) }
        }
        persistServerHealth()
    }

    private fun persistServerHealth() {
        val context = appContext ?: return
        val lines = serverHealth.entries.map { (key, memory) ->
            key + "\t" + memory.lastSuccessMs + "\t" +
                memory.lastFailMs + "\t" + memory.failStreak
        }.toSet()
        context.getSharedPreferences(
            "source_stream_health",
            android.content.Context.MODE_PRIVATE
        ).edit().putStringSet("server_health", lines).apply()
    }

    /** The stream road failed (extraction gave nothing
     *  playable). Catalog status is untouched. */
    fun markStreamFailing(sourceId: Long, reason: String) {
        if (sourceId == 0L) return
        val key = keyForId(sourceId)
        lastStreamSuccessAt.remove(key)
        // Short cooldown (5 min): tried later in
        // failover, never disabled.
        cooldownUntilMs[key] =
            System.currentTimeMillis() + 5L * 60_000L
        identityStreamStatuses.update {
            it + (key to StreamStatus.Failing(reason))
        }
        if (!key.startsWith("id:")) {
            legacyStreamStatuses.update { it - sourceId }
        }
        persistStream()
        republish()
    }

    /** A stream actually played: the only clear. */
    fun markStreamReady(sourceId: Long) {
        if (sourceId == 0L) return
        val key = keyForId(sourceId)
        cooldownUntilMs.remove(key)
        lastStreamSuccessAt[key] =
            System.currentTimeMillis()
        identityStreamStatuses.update {
            it + (key to StreamStatus.Ready)
        }
        if (!key.startsWith("id:")) {
            legacyStreamStatuses.update { it - sourceId }
        }
        persistStream()
        republish()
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

    // Patch6 reviewer P1: what a source said before a
    // MANUAL batch pre-set Testing for instant feedback,
    // so a cancelled check (or a first-failure grace
    // restore inside SourceSelfTest) returns to that
    // verdict instead of Unknown. Background batches
    // never pre-set Testing at all (below).
    private val testingPrevious =
        java.util.concurrent.ConcurrentHashMap<String, SourceStatus>()

    /** Manual tap feedback: Testing NOW, remembering the
     *  verdict underneath it. Only for the viewer's own
     *  tap — a background queue must never claim a check
     *  is running while it is still paced/queued. */
    fun beginManualTesting(sourceId: Long) {
        val current = statusOf(sourceId)
        if (current !is SourceStatus.Testing) {
            testingPrevious[keyForId(sourceId)] = current
            set(sourceId, SourceStatus.Testing)
        }
    }

    /** The verdict under a Testing state, consumed once:
     *  SourceSelfTest's grace/cancel restore reads this
     *  instead of mistaking a manual pre-set for Unknown. */
    internal fun previousBeforeTesting(
        sourceId: Long
    ): SourceStatus =
        testingPrevious.remove(keyForId(sourceId))
            ?: statusOf(sourceId)
                .takeUnless { it is SourceStatus.Testing }
            ?: SourceStatus.Unknown

    /** Cancellation must never strand Checking… (patch6
     *  reviewer P1): if Testing is showing but no probe
     *  actually owns it (the batch was cancelled while
     *  queued/paced, before SourceSelfTest started),
     *  restore the verdict underneath. A probe still
     *  running in SourceSelfTest's own scope keeps its
     *  Testing — it will publish its verdict itself. */
    internal fun resetTestingIfOrphaned(sourceId: Long) {
        if (statusOf(sourceId) is SourceStatus.Testing &&
            !SourceSelfTest.isRunning(sourceId)
        ) {
            set(sourceId, previousBeforeTesting(sourceId))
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
        try {
            if (manual) {
                SourceSelfTest.run(source, db, manual = true)
            } else {
                SelfTestPacing.runBackground {
                    SourceSelfTest.run(source, db, manual = false)
                }
            }
        } catch (e: CancellationException) {
            // Cancelled while paced/queued (or while
            // awaiting a probe that lives on in its own
            // scope): never leave Checking… stranded.
            resetTestingIfOrphaned(source.id)
            throw e
        }
        return statusOf(source.id)
    }

    // Patch6 reviewer P1: batches live in an APP scope,
    // never a screen's rememberCoroutineScope. Leaving
    // Sources (or the sheet closing) used to cancel the
    // batch mid-queue while every queued row had been
    // pre-set to Testing — Checking… stranded forever,
    // because SourceSelfTest never started for them.
    private val appScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Launch a batch of self-tests app-scoped.
     *
     * Background ([manual] false — startup / install /
     * pack / update): NO Testing pre-set. A queued or
     * paced source keeps showing its last verdict;
     * Testing appears only when its probe actually
     * starts (SourceSelfTest sets it), and the batch
     * runs sequentially under the pacing gate, so
     * leaving the screen neither cancels it nor strands
     * a row.
     *
     * Manual ([manual] true — the viewer's own Test
     * again / Check all tap): Testing is pre-set at
     * once for immediate feedback, and the checks run
     * in PARALLEL again (the Round 1 shape row 307's
     * 1-wide pacing wrongly took from manual taps;
     * background stays 1-wide paced). Cancellation of
     * the returned job resets any Testing no probe owns.
     */
    fun launchSelfTests(
        sources: List<AnimeCatalogueSource>,
        db: AppDatabase? = null,
        manual: Boolean = false,
        // Install/update/pack batches earn the pacing
        // quiet window; the startup sweep already had
        // the process-start one and must not re-arm it.
        installQuiet: Boolean = !manual
    ): Job {
        // Patch 4 reviewer: a background sweep never
        // probes a switched-off source (disabled, or
        // its repository off — installing from an
        // explicitly opened off repo must not wake it).
        // A hand test (manual) still may: management
        // roads test a disabled source on purpose.
        // Patch 3: one check per IDENTITY; an
        // inactive twin never checks (its health /
        // domain / settings are its own and only the
        // active copy may earn them) — switch first.
        val distinct = sources.distinctBy {
            LoadedExtensions.identityOf(it)
                ?: "id:" + it.id
        }.filter {
            val entry = LoadedExtensions.entryOf(it)
            (entry == null || entry.active) &&
                (manual || LoadedExtensions.isEnabled(it))
        }
        if (manual) {
            distinct.forEach { beginManualTesting(it.id) }
        } else if (installQuiet && distinct.isNotEmpty()) {
            SelfTestPacing.noteInstall()
        }
        return appScope.launch {
            try {
                if (manual) {
                    coroutineScope {
                        distinct.map { source ->
                            async {
                                try {
                                    selfTest(source, db, manual = true)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (t: Throwable) {
                                    // One source's failure is
                                    // its row's verdict, never
                                    // the batch's crash.
                                }
                            }
                        }.awaitAll()
                    }
                } else {
                    for (source in distinct) {
                        try {
                            selfTest(source, db, manual = false)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            // As above: per-source verdict.
                        }
                    }
                }
            } catch (e: CancellationException) {
                distinct.forEach { resetTestingIfOrphaned(it.id) }
                throw e
            }
        }
    }
}
