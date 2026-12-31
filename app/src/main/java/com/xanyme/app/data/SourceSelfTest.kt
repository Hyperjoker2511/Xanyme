package com.xanyme.app.data

import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * The live mirror of the four-leg verdicts (the Room table is the
 * durable copy; this is what screens collect). MainActivity loads
 * the stored rows in at startup; every test run writes both.
 */
object SourceTestStore {
    // Patch 3 twins: verdicts keyed by IDENTITY in
    // memory; [results] publishes the ACTIVE copy
    // per id for existing screens. The Room table
    // stays id-keyed (no schema change in this
    // patch): a stored row loads only while its id
    // is unambiguous — with twins registered it is
    // dropped rather than inherited by either copy,
    // and each copy re-earns its verdict. In-session
    // verdicts survive switches under their identity.
    private val identityResults =
        MutableStateFlow<Map<String, SourceTestResult>>(
            emptyMap()
        )
    private val legacyResults =
        MutableStateFlow<Map<Long, SourceTestResult>>(
            emptyMap()
        )
    private val _results =
        MutableStateFlow<Map<Long, SourceTestResult>>(
            emptyMap()
        )
    val results: StateFlow<Map<Long, SourceTestResult>> =
        _results.asStateFlow()

    private fun keyForId(sourceId: Long): String =
        LoadedExtensions.activeIdentityForId(sourceId)
            ?: "id:$sourceId"

    fun of(sourceId: Long): SourceTestResult? =
        identityResults.value[keyForId(sourceId)]
            ?: if (
                !LoadedExtensions.isTwinAmbiguous(sourceId)
            ) {
                legacyResults.value[sourceId]
            } else {
                null
            }

    fun ofIdentity(identity: String): SourceTestResult? =
        identityResults.value[identity]

    fun set(result: SourceTestResult) {
        val key = keyForId(result.sourceId)
        identityResults.update { it + (key to result) }
        if (!key.startsWith("id:")) {
            legacyResults.update { it - result.sourceId }
        }
        republish()
    }

    fun loadAll(rows: List<SourceTestResult>) {
        val identity = mutableMapOf<String, SourceTestResult>()
        val legacy = mutableMapOf<Long, SourceTestResult>()
        for (row in rows) {
            if (LoadedExtensions
                    .isTwinAmbiguous(row.sourceId)
            ) {
                // Ambiguous legacy verdict: neither
                // twin inherits it.
                continue
            }
            val active = LoadedExtensions
                .activeIdentityForId(row.sourceId)
            if (active != null) {
                identity[active] = row
            } else {
                legacy[row.sourceId] = row
            }
        }
        identityResults.value = identity
        legacyResults.value = legacy
        republish()
    }

    fun claimLegacyForIdentity(
        sourceId: Long,
        identity: String
    ) {
        legacyResults.value[sourceId]?.let { result ->
            if (identity !in identityResults.value) {
                identityResults.update {
                    it + (identity to result)
                }
            }
            legacyResults.update { it - sourceId }
        }
        republish()
    }

    fun remove(sourceId: Long) {
        identityResults.update { it - keyForId(sourceId) }
        legacyResults.update { it - sourceId }
        republish()
    }

    fun removeIdentity(identity: String, sourceId: Long) {
        identityResults.update { it - identity }
        val active = LoadedExtensions
            .activeIdentityForId(sourceId)
        if (active == null ||
            identityKeysMatch(active, identity) ||
            LoadedExtensions.isTwinAmbiguous(sourceId)
        ) {
            legacyResults.update { it - sourceId }
        }
        republish()
    }

    fun republish() {
        val byId = mutableMapOf<Long, SourceTestResult>()
        for (entry in LoadedExtensions.allRegistered()) {
            if (!entry.active) continue
            of(entry.source.id)?.let {
                byId[entry.source.id] = it
            }
        }
        for ((id, result) in legacyResults.value) {
            if (id !in byId &&
                !LoadedExtensions.isTwinAmbiguous(id)
            ) {
                byId[id] = result
            }
        }
        _results.value = byId
    }
}
/**
 * The four-leg source check (1.1.9, the owner's stand-on-its-own
 * ruling): search → episodes → video links → playable-link check.
 * Each leg earns its own plain-words verdict, stored per source
 * and shown wherever the source's health is shown. A source is
 * "Working" only when all four legs answer; a failed leg is named
 * in words, and its full error text goes to Diagnostics.
 *
 * The probe title is a fixed, near-universal catalogue entry. The
 * later legs prefer a show the viewer has PAIRED with this source
 * (a pairing is ground truth about what the source carries) and
 * fall back to the search leg's first result.
 *
 * Fairness rule for leg 1 (2026-12-02, after two healthy-shape
 * sources failed it in one session): an empty probe answer, or a
 * single timed-out one, is not proof a source is broken — the
 * source's Popular/Latest pages then speak as reachability
 * evidence (see the fallback in the leg). A hard failure — the
 * site refusing, answering in an unreadable shape, putting up a
 * browser challenge — stays the verdict as thrown.
 */
object SourceSelfTest {

    /**
     * Consecutive-failure counters for the health write-off rule
     * (1.15.0, C-B8 slow-source grace): a source is marked down
     * (SourceStatus.Failed) only after [DOWN_AFTER_FAILURES]
     * CONSECUTIVE failed self-test outcomes; any passed outcome
     * resets its counter to zero. One slow or unlucky run must not
     * write a working source off. The counter lives here, beside
     * the single SourceHealth.set(..., Failed(...)) choke point
     * below, so no other caller can bypass the rule. In-memory
     * only: a cold start re-earns the grace, which is the patient
     * direction to err in.
     */
    private const val DOWN_AFTER_FAILURES = 2
    private val consecutiveFailures =
        java.util.concurrent.ConcurrentHashMap<Long, Int>()

    /**
     * Hard per-source timeout (Round 1): one check may take at
     * most this long before it is declared timed out and the
     * "Checking…" state ends with that honest verdict. The legs
     * run on [checkScope], NOT as a child of the caller, because
     * an extension call can block its IO thread inside a
     * synchronous execute() that coroutine cancellation cannot
     * interrupt — awaiting it under a plain withTimeout would
     * still wait for the stuck call. Here the timeout ends the
     * WAIT; the stuck leg is cancelled best-effort and, if it
     * ever returns, its verdict is discarded by the generation
     * guard below instead of overwriting the timeout verdict.
     */
    // Budget: search + episodes + the serial playable
    // probe (75 s background / 90 s manual, short
    // per-server timeouts, stops at the first playable
    // stream) must fit inside the hard cap — a 60 s check
    // cut exactly the slow-but-working sources it exists
    // to judge fairly. The check itself always runs in
    // the background after install (callers launch it;
    // legs run on checkScope, never inline).
    internal const val CHECK_TIMEOUT_MS = 180_000L
    private val checkScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val runGenerations =
        java.util.concurrent.ConcurrentHashMap<Long, Long>()

    /** In-flight checks by source (1.18.4): startup sweep +
     *  install check + "Test again" + "Check all" could each
     *  start a full four-leg run for the SAME source at once —
     *  verdicts were generation-discarded but the network work
     *  still hammered the source (rate-limit fuel) and
     *  "Testing…" never visibly ended. A second caller now
     *  joins the run already going. */
    private val inFlight =
        java.util.concurrent.ConcurrentHashMap<Long, kotlinx.coroutines.Deferred<SourceTestResult>>()

    /** Which in-flight run is the viewer's own manual
     *  tap, by source: a manual tap SUPERSEDES a
     *  background run (cancels it and takes its place)
     *  instead of running beside it — two four-leg
     *  probes hammering one source was rate-limit and
     *  socket-close fuel, and the background verdict
     *  was generation-discarded anyway. A second
     *  manual tap joins the manual run; a background
     *  caller joins whatever run stands. */
    private val inFlightManual =
        java.util.concurrent.ConcurrentHashMap<Long, kotlinx.coroutines.Deferred<SourceTestResult>>()
    private val inFlightLock = Any()
    private val generationCounter =
        java.util.concurrent.atomic.AtomicLong(0L)

    private fun isCurrentRun(sourceId: Long, generation: Long): Boolean =
        runGenerations[sourceId] == generation

    /** True while a probe for [sourceId] is actually in
     *  flight in [checkScope] (patch6): a Testing status
     *  with no probe behind it is an orphan a cancelled
     *  batch left behind and may be reset; a Testing a
     *  live probe owns ends with that probe's verdict. */
    internal fun isRunning(sourceId: Long): Boolean =
        inFlight[sourceId]?.isActive == true

    /** Test-visible read of one source's current failure streak. */
    internal fun consecutiveFailureCount(sourceId: Long): Int =
        consecutiveFailures[sourceId] ?: 0

    private const val PROBE_QUERY = "Naruto"
    private const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"

    private data class Leg(val ok: Boolean, val note: String, val detail: String = "")

    /** True when the failure chain is a timeout — the one search
     *  failure shape that is weak evidence on its own (a slow site
     *  or a slow network minute), so the fairness fallback applies
     *  to it as it does to an empty answer. */
    private fun isTimeoutish(t: Throwable): Boolean {
        var cur: Throwable? = t
        val seen = mutableSetOf<Throwable>()
        while (cur != null && seen.add(cur)) {
            val name = cur::class.simpleName ?: ""
            if (name.contains("SocketTimeout") || name.contains("TimeoutException")) return true
            cur = cur.cause
        }
        return false
    }

    /**
     * The fairness fallback's evidence: the source's
     * Popular page as (shows, page name) — ONE page
     * only, so a check never spends search + Popular
     * + Latest (a triple catalog POST for GraphQL
     * sources) against one host. Returns an empty
     * list when Popular answered empty; throws its
     * failure when it could not answer at all.
     */
    private suspend fun catalogueEvidence(
        source: AnimeCatalogueSource,
        manual: Boolean = false
    ): Pair<List<SAnime>, String> {
        // ONE fallback page, never two (browse
        // isolation): search already spent one catalog
        // request — for a GraphQL source that is one
        // POST to its API host — and Popular+Latest
        // behind it made a triple POST against a host
        // that had just socket-closed. Popular is the
        // canonical catalogue door; if it answers
        // empty or fails, that IS the evidence, and
        // the search failure (when there was one)
        // stays the named verdict in the caller.
        val popular = ExtensionBridge.popular(source, manual)
        return if (popular.isNotEmpty()) {
            popular to "Popular"
        } else {
            emptyList<SAnime>() to ""
        }
    }

    /**
     * One check, bounded (Round 1): parallel-safe (each source's
     * check is its own coroutine on [checkScope]; callers may run
     * every source at once), hard-timed-out at [CHECK_TIMEOUT_MS],
     * and guaranteed to leave [SourceStatus.Testing] behind — a
     * pass earns Working, a second consecutive failure earns
     * Failed, a first failure restores the status the source held
     * before the check (the slow-source grace), and a timeout
     * publishes its own honest failed verdict. Before this, a
     * first failed check left the status at Testing FOREVER (the
     * grace branch wrote nothing), which is the owner's
     * "source checking never stops".
     */
    suspend fun run(
        source: AnimeCatalogueSource,
        db: AppDatabase?,
        // The viewer's own "Test again" / "Check all" tap:
        // every leg is manual (never gate-blocked, 429 retry
        // once after the server wait). Startup/install checks
        // stay background.
        manual: Boolean = false
    ): SourceTestResult {
        while (true) {
            var joinTarget:
                kotlinx.coroutines.Deferred<SourceTestResult>? =
                null
            var own:
                kotlinx.coroutines.Deferred<SourceTestResult>? =
                null
            var superseded:
                kotlinx.coroutines.Deferred<SourceTestResult>? =
                null
            synchronized(inFlightLock) {
                // Not-completed, not isActive: a LAZY
                // run stands from the moment it is
                // registered, before start() lands.
                val existing = inFlight[source.id]
                    ?.takeIf { !it.isCompleted }
                val existingManual = existing != null &&
                    inFlightManual[source.id] === existing
                if (existing != null &&
                    (!manual || existingManual)
                ) {
                    // Background joins any run; a manual
                    // tap joins a manual run. One probe
                    // per source, ever.
                    joinTarget = existing
                } else {
                    // LAZY: a run that loses its place
                    // must never have started.
                    val deferred = checkScope.async(
                        start = kotlinx.coroutines
                            .CoroutineStart.LAZY
                    ) { runOnce(source, db, manual) }
                    inFlight[source.id] = deferred
                    if (manual) {
                        inFlightManual[source.id] = deferred
                    } else {
                        inFlightManual.remove(source.id)
                    }
                    deferred.invokeOnCompletion {
                        inFlight.remove(source.id, deferred)
                        inFlightManual.remove(
                            source.id, deferred
                        )
                    }
                    own = deferred
                    // Manual supersedes background: the
                    // background run is cancelled once
                    // the manual one stands (below), so
                    // "Testing…" always has a live owner
                    // and its caller joins the manual
                    // verdict instead of dying cancelled.
                    superseded = existing
                }
            }
            val join = joinTarget
            if (join != null) {
                try {
                    return join.await()
                } catch (e: CancellationException) {
                    // Superseded under us: join the run
                    // that replaced it. A caller whose
                    // own scope cancelled rethrows on
                    // the next await / check.
                    val current = inFlight[source.id]
                    if (current != null &&
                        current !== join && !current.isCompleted
                    ) {
                        continue
                    }
                    throw e
                }
            }
            val deferred = own!!
            deferred.start()
            superseded?.cancel()
            try {
                return deferred.await()
            } catch (e: CancellationException) {
                // Our own run was superseded by a
                // manual tap: join its verdict rather
                // than failing the background batch.
                val current = inFlight[source.id]
                if (current != null &&
                    current !== deferred &&
                    !current.isCompleted
                ) {
                    continue
                }
                throw e
            }
        }
    }

    private suspend fun runOnce(
        source: AnimeCatalogueSource,
        db: AppDatabase?,
        manual: Boolean = false
    ): SourceTestResult {
        val generation = generationCounter.incrementAndGet()
        runGenerations[source.id] = generation
        // A manual batch pre-sets Testing for instant
        // feedback (patch6); the verdict underneath it
        // is remembered by SourceHealth, so the grace /
        // cancel restore below returns to THAT, never to
        // a mistaken Unknown.
        val previous =
            SourceHealth.previousBeforeTesting(source.id)
        // 1.18.4: the failure streak used to live only in
        // memory, so a source that fails once per launch NEVER
        // reached Failed — every cold start looped
        // Testing -> Unknown -> Testing ("testing non stop").
        // Seed the streak from the stored verdict: a stored
        // failure counts as the first strike.
        val stored = SourceTestStore.of(source.id)
        if (stored != null && !stored.allOk) {
            consecutiveFailures.merge(source.id, 1) { old, _ -> maxOf(old, 1) }
        }
        SourceHealth.set(source.id, SourceStatus.Testing)
        val deferred = checkScope.async {
            runLegs(source, db, generation, previous, manual)
        }
        val checkBudgetMs =
            if (manual) CHECK_TIMEOUT_MS + 70_000L else CHECK_TIMEOUT_MS
        val result = try {
            // A manual leg may wait out a server-stated 429
            // wait (cap 60 s) before its one retry; the check
            // timeout must not cut that honest wait short.
            withTimeoutOrNull(checkBudgetMs) { deferred.await() }
        } catch (e: CancellationException) {
            deferred.cancel()
            // Invalidate this run BEFORE restoring the status:
            // a leg stuck in an uninterruptible execute() can
            // still return later, and its publish must find its
            // generation gone (or already claimed, the negated
            // form publishResult leaves — see there) instead of
            // overwriting the restored status. Only the run
            // that still owns the generation restores anything;
            // a newer run's Testing state is not ours to end.
            val wasCurrent = runGenerations.remove(source.id, generation) ||
                runGenerations.remove(source.id, -generation)
            if (wasCurrent &&
                SourceHealth.statusOf(source.id) is SourceStatus.Testing
            ) {
                SourceHealth.set(source.id, previous)
            }
            throw e
        }
        if (result != null) return result
        // Timed out: end the visible check NOW with an honest
        // verdict; the stuck legs are cancelled best-effort and
        // generation-guarded if they ever land.
        deferred.cancel()
        val timeoutNote =
            // The ACTUAL budget that fired (manual runs get
            // the 429-wait extension), named honestly.
            "The check timed out after ${checkBudgetMs / 1000} seconds — " +
                "the source didn't finish answering"
        val timeoutResult = SourceTestResult(
            sourceId = source.id,
            sourceName = source.name,
            testedAt = System.currentTimeMillis(),
            searchOk = false,
            episodesOk = false,
            videosOk = false,
            playableOk = false,
            searchNote = timeoutNote,
            episodesNote = "Not reached — the check timed out",
            videosNote = "Not reached — the check timed out",
            playableNote = "Not reached — the check timed out"
        )
        publishResult(
            timeoutResult,
            listOf("Search" to Leg(false, timeoutNote, timeoutNote)),
            db, generation, previous
        )
        return timeoutResult
    }

    private suspend fun runLegs(
        source: AnimeCatalogueSource,
        db: AppDatabase?,
        generation: Long,
        previous: SourceStatus,
        manual: Boolean = false
    ): SourceTestResult {
        // CallLedger armed for the check only
        // (Patch 3): failed legs carry the per-call
        // report into Diagnostics (publishResult).
        CallLedger.arm(source.id, "self-test")
        try {
            return runLegsArmed(
                source, db, generation, previous,
                manual
            )
        } finally {
            CallLedger.disarm(source.id)
        }
    }

    private suspend fun runLegsArmed(
        source: AnimeCatalogueSource,
        db: AppDatabase?,
        generation: Long,
        previous: SourceStatus,
        manual: Boolean = false
    ): SourceTestResult {

        // Leg 1 — search.
        var probeShow: SAnime? = null
        val searchLeg = try {
            // A paired show outranks the probe for the later legs.
            val pairedRef = try {
                db?.sourceShow()?.anyForSource(source.id)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            }
            if (pairedRef != null) {
                probeShow = SAnime.create().apply {
                    url = pairedRef.animeUrl
                    title = pairedRef.animeTitle
                }
            }
            var searchFailure: Throwable? = null
            val results = try {
                ExtensionBridge.search(source, PROBE_QUERY, manual)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                searchFailure = t
                emptyList()
            }
            if (probeShow == null) probeShow = results.firstOrNull()
            when {
                results.isNotEmpty() ->
                    Leg(true, "Search answered with ${results.size} result${if (results.size == 1) "" else "s"}")
                // A hard failure (refused, unparseable, challenged)
                // is the verdict — it is diagnostic, not noise, and
                // a catalogue retry would only muddy it.
                searchFailure != null && !isTimeoutish(searchFailure) ->
                    throw searchFailure
                else -> {
                    // Fairness fallback (2026-12-02): an EMPTY probe
                    // answer — or one slow answer that timed out —
                    // is weak evidence. A source may not carry the
                    // probe title, or its search may need a section
                    // the bare probe never picks (AnimeWorld India's
                    // nine language doors answered empty/timeout for
                    // "Naruto" on the owner's box while the site
                    // itself was alive). The source's own Popular
                    // page is the reachability
                    // evidence: if it lists shows, the source works,
                    // its first show becomes the probe for the
                    // deeper legs, and the note keeps the distinction
                    // visible rather than hiding it.
                    val (shows, pageName) = try {
                        catalogueEvidence(source, manual)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        throw (searchFailure ?: t)
                    }
                    when {
                        shows.isNotEmpty() -> {
                            if (probeShow == null) probeShow = shows.first()
                            val why = if (searchFailure != null) {
                                "Search took too long to answer"
                            } else {
                                "Search found nothing for '$PROBE_QUERY'"
                            }
                            Leg(true, "$why, but the source answers — its $pageName page lists ${shows.size} shows")
                        }
                        searchFailure != null -> throw searchFailure
                        else -> Leg(false, "Search came back empty")
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Leg(false, plainReason(t), t.fullReason())
        }

        // Leg 2 — episodes for the probe show.
        var probeEpisodes: List<eu.kanade.tachiyomi.animesource.model.SEpisode> = emptyList()
        val episodesLeg = try {
            val show = probeShow
            if (show == null) {
                Leg(false, "No show to open — the search leg found nothing")
            } else {
                probeEpisodes = ExtensionBridge.episodes(source, show, manual)
                    .sortedBy { it.episode_number }
                if (probeEpisodes.isEmpty()) {
                    Leg(false, "The show's page listed no episodes")
                } else {
                    Leg(true, "Found ${probeEpisodes.size} episode${if (probeEpisodes.size == 1) "" else "s"}")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Leg(false, plainReason(t), t.fullReason())
        }

        // Legs 3+4 — serial playable probe: servers and
        // languages are tried ONE at a time with short
        // timeouts, stopping at the FIRST playable stream.
        // A dead Hindi Dub server therefore never fails the
        // source on its own — the walk continues to the
        // next server/language (pending servers are
        // interleaved by kind in the bridge) until one
        // plays, the servers run out, or the probe budget
        // ends. Nothing is extracted in parallel and no
        // server beyond the first playable one is touched,
        // so the check stays light behind an install.
        var probeVideos: List<Video> = emptyList()
        val ep = probeEpisodes.firstOrNull {
            it.episode_number >= 1f
        } ?: probeEpisodes.firstOrNull()
        val (videosLeg, playableLeg) = if (ep == null) {
            Leg(false, "No episode to open — the episodes leg found nothing") to
                Leg(false, "No link to check — the episodes leg found nothing")
        } else {
            val collected = mutableListOf<Video>()
            val legs = try {
                serialPlayableProbe(source, ep, manual, collected)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Leg(false, plainReason(t), t.fullReason()) to
                    Leg(false, "No playable link — ${plainReason(t)}", t.fullReason())
            }
            probeVideos = collected
            legs
        }

        // The probe's local-proxy lease (if the source proxied
        // its links) ends with the check that used it — the
        // self-test must not leave a server running per source.
        if (probeVideos.isNotEmpty()) {
            LocalProxyServers.releaseForVideos(probeVideos)
        }

        val result = SourceTestResult(
            sourceId = source.id,
            sourceName = source.name,
            testedAt = System.currentTimeMillis(),
            searchOk = searchLeg.ok,
            episodesOk = episodesLeg.ok,
            videosOk = videosLeg.ok,
            playableOk = playableLeg.ok,
            searchNote = searchLeg.note,
            episodesNote = episodesLeg.note,
            videosNote = videosLeg.note,
            playableNote = playableLeg.note
        )
        publishResult(
            result,
            listOf(
                "Search" to searchLeg, "Episodes" to episodesLeg,
                "Video links" to videosLeg, "Playable link" to playableLeg
            ),
            db, generation, previous
        )
        return result
    }

    /**
     * Publish one verdict (Round 1): the live store, the durable
     * row, Diagnostics for failed legs, and the health status —
     * generation-guarded, so a superseded or timed-out run that
     * lands late can never overwrite a newer verdict. The health
     * write-off rule (1.15.0, C-B8) is applied HERE, the tree's
     * single SourceHealth.set(..., Failed(...)) choke point: a
     * pass resets the streak and earns Working at once; a failure
     * only increments the streak and writes Failed when it reaches
     * [DOWN_AFTER_FAILURES] — before that the source returns to
     * the status it held before the check ([previous]), so
     * "Checking…" always ends while the grace still holds.
     */
    private suspend fun publishResult(
        result: SourceTestResult,
        legs: List<Pair<String, Leg>>,
        db: AppDatabase?,
        generation: Long,
        previous: SourceStatus
    ) {
        // Claim the verdict atomically: the first publish for a
        // generation — the legs landing, or the timeout verdict
        // in run() — negates the stored generation, so any
        // second publish for the same run (a leg stuck in an
        // uninterruptible execute() returning after the 60 s
        // timeout already published) fails this replace and is
        // discarded whole: no verdict overwrite, no second
        // failure-streak increment, no duplicate Diagnostics.
        // Generations are counter-issued positives, so the
        // negated form can never collide with a newer run, and
        // run()'s cancel path removes either form.
        if (!runGenerations.replace(result.sourceId, generation, -generation)) return
        SourceTestStore.set(result)
        if (db != null) {
            try {
                db.sourceTests().upsert(result)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                // The in-memory verdict stands even if the write fails.
            }
            var ledgerAttached = false
            for ((legName, leg) in legs) {
                if (!leg.ok) {
                    // Per-call report rides the FIRST
                    // failed leg (Patch 3), bounded to
                    // the newest calls so the detail
                    // cap keeps the evidence readable.
                    val detail =
                        leg.detail.ifBlank { leg.note } +
                            if (!ledgerAttached &&
                                CallLedger.hasEntries(
                                    result.sourceId,
                                    "self-test"
                                )
                            ) {
                                ledgerAttached = true
                                "\n" + CallLedger.report(
                                    result.sourceName,
                                    "self-test",
                                    CallLedger.entriesFor(
                                        result.sourceId,
                                        "self-test"
                                    ),
                                    SourceDomain
                                        .ledgerProfileLineFor(
                                            result.sourceId
                                        ),
                                    maxEntries = 20
                                )
                            } else {
                                ""
                            }
                    Diagnostics.record(
                        db, result.sourceName, result.sourceId.toString(),
                        "Source check — $legName", leg.note,
                        detail
                    )
                }
            }
        }
        // Still ours? A newer run (or a cancel) during the
        // writes above replaces/removes the claimed generation;
        // then the health/streak write is theirs, not ours.
        if (!isCurrentRun(result.sourceId, -generation)) return
        // Stream health separate (1.22.44): a playable
        // link answering marks the stream road ready;
        // catalog legs passing while videos/playable fail
        // marks stream failing without touching catalog.
        if (result.playableOk) {
            SourceHealth.markStreamReady(result.sourceId)
        } else if (result.searchOk || result.episodesOk) {
            SourceHealth.markStreamFailing(
                result.sourceId, result.summaryLine()
            )
        }
        if (result.allOk) {
            consecutiveFailures.remove(result.sourceId)
            SourceHealth.set(
                result.sourceId,
                SourceStatus.Working("Working — a playable link answered")
            )
        } else {
            val streak = consecutiveFailures.merge(result.sourceId, 1, Int::plus) ?: 1
            if (streak >= DOWN_AFTER_FAILURES) {
                SourceHealth.set(
                    result.sourceId,
                    SourceStatus.Failed(result.summaryLine())
                )
            } else {
                // Grace: not written off yet — but the check is
                // OVER, so the status returns to what it was
                // instead of sitting at Testing forever.
                SourceHealth.set(result.sourceId, previous)
            }
        }
    }

    /** One bounded GET of the link's first bytes. Pass = the server
     *  answered with media-shaped bytes (anything that isn't an
     *  HTML page); the player still makes the final call at play
     *  time — this leg exists to catch dead/gated links early. */
    private suspend fun checkPlayable(
        source: AnimeCatalogueSource,
        video: Video,
        timeoutSeconds: Long = 5L
    ): Leg =
        withContext(Dispatchers.IO) {
            val baseUrl = SourceDomain.validatedSiteBase(
            (source as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.baseUrl
        )
            val url = eu.kanade.tachiyomi.network.normalizeUrlForHttp(video.videoUrl, baseUrl)
                ?: return@withContext Leg(false, "The link's address couldn't be used")
            val headers = mutableMapOf<String, String>()
            video.headers?.forEach { (name, value) -> headers[name] = value }
            // Headers exact: UA only when none stated.
            if (headers.isEmpty()) {
                headers["User-Agent"] = DEFAULT_UA
            }
            val client = NetworkHelper.get().client.newBuilder()
                .callTimeout(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            val req = Request.Builder()
                .url(url)
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .header("Range", "bytes=0-2047")
                .build()
            client.newCall(req).execute().use { res ->
                when {
                    res.code == 416 ->
                        Leg(true, "The play link answered")
                    !res.isSuccessful && res.code != 206 ->
                        Leg(false, "The link answered with an error (HTTP ${res.code})")
                    else -> {
                        val contentType = res.header("Content-Type")
                            .orEmpty().lowercase()
                        if ("json" in contentType) {
                            // A JSON answer is an error/status
                            // document, never media — it used
                            // to pass as "video data" because
                            // only HTML was refused (reviewer P1).
                            return@use Leg(
                                false,
                                "The link answered with an error " +
                                    "message instead of a video"
                            )
                        }
                        // Manual bounded read — readNBytes needs
                        // API 33 and the box runs Android 11.
                        val stream = res.body?.byteStream()
                        val buf = ByteArray(2048)
                        var read = 0
                        if (stream != null) {
                            while (read < buf.size) {
                                val n = stream.read(buf, read, buf.size - read)
                                if (n < 0) break
                                read += n
                            }
                        }
                        val bytes = buf.copyOf(read)
                        if (bytes.isEmpty()) {
                            Leg(false, "The link answered with nothing")
                        } else if (looksLikeHtml(bytes)) {
                            Leg(false, "The link answered with a web page instead of a video")
                        } else if (looksLikeJsonError(bytes)) {
                            Leg(false, "The link answered with an error message instead of a video")
                        } else {
                            Leg(true, "The play link answered with video data")
                        }
                    }
                }
            }
        }

    /** One candidate's identity for dedupe + the note:
     *  "Hindi Dub · VidStream" — type, language and server as
     *  the source itself named them in the video title and
     *  its track languages. Nothing is invented: unnamed
     *  parts simply do not appear. */
    private data class Candidate(
        val video: Video,
        val type: String,
        val server: String,
        val language: String
    ) {
        val label: String
            get() = listOf(language, type, server)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
                .ifBlank { video.videoTitle.ifBlank { "Unnamed server" } }
                // One-line plain result: a source title with
                // line breaks must not break the row.
                .replace(Regex("""\s+"""), " ").trim()
        val dedupeKey: String
            get() {
                val base = listOf(type, server, language)
                    .joinToString("|").lowercase()
                // Unnamed candidates must not collapse into
                // ONE (reviewer P1): with no type/server/
                // language stated, the host + title are the
                // identity — different hosts are different
                // doors and each earns a check.
                return if (server.isBlank() && type.isBlank() &&
                    language.isBlank()
                ) {
                    val host = Regex(
                        "^[a-zA-Z][a-zA-Z0-9+.-]*://([^/?#]+)"
                    ).find(video.videoUrl.trim())
                        ?.groupValues?.get(1)?.lowercase() ?: ""
                    base + "|" + host + "|" +
                        video.videoTitle.lowercase().trim()
                } else {
                    base
                }
            }
    }

    private val KNOWN_LANGUAGES = listOf(
        "Hindi", "English", "Telugu", "Tamil", "Malayalam",
        "Kannada", "Bengali", "Marathi", "Punjabi", "Urdu",
        "Gujarati", "Japanese", "Korean", "Chinese", "Spanish",
        "Portuguese", "French", "German", "Italian", "Russian",
        "Arabic", "Indonesian", "Thai", "Vietnamese", "Filipino"
    )

    private fun candidateOf(video: Video): Candidate {
        val title = video.videoTitle
        val lower = title.lowercase()
        val type = when {
            Regex("""\b(h-?sub|hard\s?-?sub)""").containsMatchIn(lower) ->
                "Hard sub"
            Regex("""\bdub(bed)?\b""").containsMatchIn(lower) -> "Dub"
            Regex("""\b(soft\s?-?sub|sub(bed|s)?)\b""")
                .containsMatchIn(lower) -> "Soft sub"
            video.subtitleTracks.isNotEmpty() -> "Soft sub"
            video.audioTracks.isNotEmpty() -> "Dub"
            else -> ""
        }
        val trackLangs = (video.audioTracks + video.subtitleTracks)
            .map { it.lang }
        // Language by POSITION in the title (reviewer P1):
        // English-first titles read English — list order
        // (Hindi first) used to win regardless of position.
        val language = KNOWN_LANGUAGES.mapNotNull { lang ->
            val at = Regex("""\b${lang.lowercase()}\b""")
                .find(lower)?.range?.first
            when {
                at != null -> lang to at
                trackLangs.any {
                    it.equals(lang, ignoreCase = true) ||
                        it.startsWith(lang, ignoreCase = true)
                } -> lang to Int.MAX_VALUE
                else -> null
            }
        }.minByOrNull { it.second }?.first ?: ""
        var server = title
            .replace(
                Regex(
                    """\b(h-?sub|hard\s?-?sub(bed)?|soft\s?-?sub|multi\s?-?sub|sub(bed)?|subs|dub(bed)?)\b""",
                    RegexOption.IGNORE_CASE
                ), " "
            )
            .replace(Regex("""\b\d{3,4}\s?p\b""", RegexOption.IGNORE_CASE), " ")
        for (lang in KNOWN_LANGUAGES) {
            server = server.replace(
                Regex("""\b$lang\b""", RegexOption.IGNORE_CASE), " "
            )
        }
        server = server
            .replace(Regex("""[\[\](){}|/\\:;,_]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (server.equals("auto", ignoreCase = true)) server = ""
        return Candidate(video, type, server, language)
    }

    /** Deduped candidates, diversity first (reviewer P1):
     *  one of each type+language before seconds, then one
     *  of each type, then the rest — a Hindi Dub and an
     *  English Dub are different doors, and the cap must
     *  not spend every slot on one kind. Capped at 8. */
    private fun playableCandidates(videos: List<Video>): List<Candidate> {
        val deduped = videos.map { candidateOf(it) }
            .distinctBy { it.dedupeKey }
        val firstOfKind = deduped.distinctBy {
            it.type.lowercase() to it.language.lowercase()
        }
        val firstOfType = deduped
            .filter { it !in firstOfKind }
            .distinctBy { it.type }
        val rest = deduped.filter {
            it !in firstOfKind && it !in firstOfType
        }
        return (firstOfKind + firstOfType + rest).take(8)
    }

    /**
     * The serial playable probe (legs 3+4): first walk
     * through the bridge's short probe budget, then one
     * pending server at a time ([ExtensionBridge
     * .fetchNextPending], 12 s each), checking each
     * server's distinct language/type doors one link at a
     * time (5 s each) and STOPPING at the first playable
     * stream. At most [MAX_PROBE_SERVERS] servers — the
     * bridge interleaves pending servers by language/type,
     * so those six already span the kinds on offer and a
     * Hindi-only failure cannot happen while another
     * language waits behind it. Overall probe budget
     * 75 s background / 90 s manual, inside the check's
     * hard timeout; every note is one plain line.
     */
    private suspend fun serialPlayableProbe(
        source: AnimeCatalogueSource,
        episode: eu.kanade.tachiyomi.animesource.model.SEpisode,
        manual: Boolean,
        collected: MutableList<Video>
    ): Pair<Leg, Leg> {
        val deadline = System.currentTimeMillis() +
            if (manual) 90_000L else 75_000L
        val triedLabels = mutableListOf<String>()
        var serversTried = 0
        var anyLinks = false
        var lastError: Throwable? = null

        // First batch: the bridge's serial walk under the
        // probe budget. It may throw (every server it tried
        // failed) while untried servers stay pending — that
        // is not the verdict yet, the walk continues below.
        var batch: List<Video> = try {
            ExtensionBridge.videos(
                source, episode, manual,
                extendedBudget = true,
                probeBudgetMs = if (manual) 32_000L else 28_000L
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            lastError = t
            emptyList()
        }
        serversTried = 1

        while (true) {
            if (batch.isNotEmpty()) {
                anyLinks = true
                collected += batch
                // Distinct doors on this server, diversity
                // first, checked serially; cap 4 so one
                // server cannot eat the whole probe.
                for (candidate in playableCandidates(batch).take(4)) {
                    if (System.currentTimeMillis() >= deadline) break
                    if (candidate.label !in triedLabels) {
                        triedLabels += candidate.label
                    }
                    val leg = try {
                        withTimeoutOrNull(6_000L) {
                            checkPlayable(source, candidate.video)
                        } ?: Leg(false, "The link took too long to answer")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Leg(false, plainReason(t), t.fullReason())
                    }
                    if (leg.ok) {
                        val triedNote = if (serversTried > 1) {
                            " (after trying earlier servers)"
                        } else {
                            ""
                        }
                        return Leg(
                            true,
                            "Server answered — ${candidate.label}"
                        ) to Leg(
                            true,
                            "Plays — ${candidate.label}$triedNote"
                        )
                    }
                }
            }
            if (serversTried >= MAX_PROBE_SERVERS ||
                System.currentTimeMillis() >= deadline ||
                // A 429 during the probe opens the stream
                // breaker: stop, never hammer (1.22.45).
                SourceRateGate.breakerRemainingSeconds(
                    source
                ) > 0
            ) {
                break
            }
            // Next server/language, serially, short budget.
            val next = try {
                ExtensionBridge.fetchNextPending(
                    source, episode, budgetMs = 12_000L,
                    manual = manual
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                lastError = t
                null
            } ?: break
            serversTried++
            batch = next
        }

        val triedText = when {
            triedLabels.isEmpty() ->
                lastError?.let { plainReason(it) }
                    ?: "no server gave a link"
            triedLabels.size <= 4 ->
                "tried " + triedLabels.joinToString(", ")
            else ->
                "tried " + triedLabels.take(4).joinToString(", ") +
                    " and ${triedLabels.size - 4} more"
        }
        // Full detail for Diagnostics: every server that
        // failed along the walk, named by the bridge.
        val droppedDetail = ExtensionBridge
            .takeDropped(source, episode)
            .joinToString("\n\n") {
                "${it.hosterName}\n${it.detail}"
            }
        val detail = listOf(
            lastError?.fullReason().orEmpty(), droppedDetail
        ).filter { it.isNotBlank() }.joinToString("\n\n")
            .ifBlank { triedText }
        val videosLeg = if (anyLinks) {
            Leg(true, "Servers gave links — $triedText", detail)
        } else {
            Leg(
                false,
                "No server gave a playable link — $triedText",
                detail
            )
        }
        val playableLeg = Leg(
            false,
            "No playable link — $triedText",
            detail
        )
        return videosLeg to playableLeg
    }

    private const val MAX_PROBE_SERVERS = 6

    /** JSON error detection on the first bytes (reviewer
     *  P1): a '{'/'[' body naming error/message/status/code
     *  (or success:false) is an API refusal, not media.
     *  Playlists start '#', containers with their magic —
     *  neither is JSON. */
    private fun looksLikeJsonError(bytes: ByteArray): Boolean {
        val text = String(
            bytes, Charsets.UTF_8
        ).trimStart('\uFEFF', ' ', '\t', '\n', '\r')
        if (!text.startsWith("{") && !text.startsWith("[")) {
            return false
        }
        val lower = text.lowercase()
        return listOf(
            "\"error\"", "\"message\"", "\"status\"",
            "\"code\"", "\"success\":false",
            "\"success\" : false"
        ).any { it in lower }
    }

    /** HTML detection on the first bytes: after whitespace/BOM, a
     *  '<' means a web page (a landing/challenge/gate), whatever
     *  the Content-Type claims. Playlists start with '#', media
     *  containers with their own magic — never '<'. */
    private fun looksLikeHtml(bytes: ByteArray): Boolean {
        var i = 0
        // UTF-8 BOM
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            i = 3
        }
        while (i < bytes.size && (bytes[i] == 0x20.toByte() || bytes[i] == 0x09.toByte() ||
                bytes[i] == 0x0A.toByte() || bytes[i] == 0x0D.toByte())
        ) {
            i++
        }
        return i < bytes.size && bytes[i] == '<'.code.toByte()
    }
}
