package com.xanyme.app.data

import android.content.Context
import dalvik.system.DexClassLoader
import dalvik.system.DexFile
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.SourceUrlContext
import eu.kanade.tachiyomi.network.UnusableUrlException
import eu.kanade.tachiyomi.network.normalizeUrlForHttp
import eu.kanade.tachiyomi.network.normalizeUrlForPlayback
import eu.kanade.tachiyomi.network.urlShapeClass
import eu.kanade.tachiyomi.util.system.ChildFirstPathClassLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.File
import java.lang.reflect.Modifier

// ============================================================
// Extension bridge
// Owns: the one choke point every source call passes through, dispatcher and deadline road
// Must never break: catalog/episodes/servers for every extension shape, abandoned calls never poison siblings
// Split out of the original big file in the 1.22.55 code-cleaning
// update. Behaviour-preserving move only — same package, same
// names, no logic change. See CODEMAP.md at the repo root.
// ============================================================

/**
 * Outcome state of one hand pick of a pending server
 * (1.23.25): the tap always answers with one of these,
 * never a bare empty/null the player must guess at.
 * Only FAILED is a proven dead answer; NOT_TRIED /
 * DEADLINE_DEFERRED / RATE_LIMITED / STALE rows stay
 * tappable and are never dressed as failures.
 */
enum class ManualPickState {
    PLAYABLE, FAILED, NOT_TRIED, DEADLINE_DEFERRED,
    RATE_LIMITED, STALE
}

/** One hand pick's answer: its videos (empty unless
 *  PLAYABLE), the typed state, a plain reason for
 *  every non-playable state, and the exact pending
 *  slot the tap named. */
data class ManualPickResult(
    val videos: List<Video>,
    val state: ManualPickState,
    val reason: String = "",
    val slotId: String = ""
)

object ExtensionBridge {

    /** Step 2 serial fallback: true reverts guarded
     *  hedging to the old one-at-a-time walk. */
    @Volatile var serialFallback: Boolean =
        StreamEngine.SERIAL_FALLBACK_DEFAULT

    /** Run one source call with ITS base as the current
     *  base (1.23.16, row 629; coroutine element fresh-
     *  review P1): extension helpers that take no base
     *  argument (Requests/keiyoushi GET) resolve relative
     *  links against this source, never a neighbour's.
     *  The base rides the coroutine context, so it
     *  survives the extension's own dispatcher switches
     *  and parallel sibling extractions. */
    private suspend fun <T> withSourceBase(
        source: AnimeCatalogueSource,
        block: suspend () -> T
    ): T = SourceUrlContext.withBaseSuspend(
        (source as? AnimeHttpSource)?.baseUrl, block
    )

    /** Fetch-door form of a hoster address: normalized
     *  against the source base for CONTEXT only (relative
     *  video/track resolution, host identity). The
     *  hoster object handed to the extension is NEVER
     *  rewritten (fresh-review P1): hosterUrl is often an
     *  opaque ID/token the extension parses itself, and
     *  normalizing it into an invented https address
     *  broke exactly those sources. The extension's own
     *  fetch doors (videoListRequest / Requests /
     *  keiyoushi) normalize when they actually fetch. */
    private fun hosterFetchBase(
        source: AnimeCatalogueSource,
        hoster: Hoster
    ): String? {
        val raw = hoster.hosterUrl
        if (raw.isBlank() || raw == Hoster.NO_HOSTER_LIST) {
            return sourceBaseOf(source)
        }
        return normalizeUrlForHttp(raw, sourceBaseOf(source))
            ?: sourceBaseOf(source)
    }

    private fun sourceBaseOf(
        source: AnimeCatalogueSource
    ): String? = (source as? AnimeHttpSource)?.baseUrl

    /** Health-memory key of one server (name + stated
     *  language; host when unnamed). */
    private fun serverHealthKeyOf(hoster: Hoster): String {
        val titles = hoster.videoList.orEmpty()
            .map { it.videoTitle }
        val nameKey = StreamWalkPolicy
            .serverNameKey(hoster.hosterName)
        // Collision guard (fresh-review P2): same-named
        // servers on different hosts / sides are different
        // servers — one dead twin must not poison the
        // other's health. Name + host + type + language.
        val host = StreamWalkPolicy.urlHost(hoster.hosterUrl)
            .ifBlank {
                hoster.videoList.orEmpty()
                    .firstNotNullOfOrNull {
                        StreamWalkPolicy.urlHost(it.videoUrl)
                            .takeIf { h -> h.isNotBlank() }
                    }.orEmpty()
            }
        val base = nameKey.ifBlank { host }
        return base + "|" + host + "|" +
            statedTypeOf(hoster) + "|" + StreamWalkPolicy
            .languageSegment(hoster.hosterName, titles)
    }

    /**
     * Stage message while a stream resolves (1.22.44;
     * Patch A clean loading): plain words only — never
     * a server/source/resolving name in player UI
     * (names live in Diagnostics / Copy report). One
     * line, latest wins; the player shows spinner +
     * title/episode and only surfaces the rate-limited
     * wait or, after ~9s, "Still loading…".
     */
    private val _resolveStage = MutableStateFlow<String?>(null)
    val resolveStage: StateFlow<String?> =
        _resolveStage.asStateFlow()

    // Stage ownership (1.22.45 P2): a background resolve
    // (prefetch/self-test) never overwrites the manual
    // stage the viewer is watching, and the stage is
    // cleared when its resolve ends instead of lingering
    // into the next loading screen.
    private var stageOwnerManual = true

    @Synchronized
    fun setResolveStage(stage: String?, manual: Boolean = true) {
        if (stage == null) {
            if (manual || !stageOwnerManual) {
                _resolveStage.value = null
            }
            return
        }
        if (!manual && stageOwnerManual &&
            _resolveStage.value != null
        ) {
            return
        }
        stageOwnerManual = manual
        _resolveStage.value = stage
    }

    @Synchronized
    fun clearResolveStage(manual: Boolean = true) {
        if (manual || !stageOwnerManual) {
            _resolveStage.value = null
            stageOwnerManual = true
        }
    }

    // Abandoned blocking calls (1.22.45 P1-1): a source
    // on a blocking execute()/latch cannot be
    // interrupted by coroutine cancellation, and a
    // coroutineScope/withTimeout JOIN would hold the
    // walk return hostage until it finishes (source
    // callTimeout ~45s). The call therefore runs as a
    // detached supervisor child: on budget expiry the
    // walk returns at once with a plain bounded error,
    // the child is cancelled (cooperative sources stop)
    // and generation-invalidated (a late answer is
    // discarded, never parked/played). Residual, honest:
    // the blocking thread itself may linger until its
    // own socket timeout — capped per source below so
    // lingering threads cannot pile up unbounded.
    // 1.22.46: admission counts in-flight +
    // abandoned-lingering in ONE atomic decision
    // (AbandonCap) — concurrent starts can no
    // longer all pass a check-then-abandon count
    // and linger past the cap together.
    private val abandonCaps =
        ConcurrentHashMap<Long, StreamWalkPolicy.AbandonCap>()

    // Manual resolve activity (1.22.54): the Source-
    // door matcher fan-out defers while this is > 0,
    // so background matching never competes with the
    // viewer's loading Play/switch.
    private val manualResolveActiveCount =
        java.util.concurrent.atomic.AtomicInteger(0)

    fun isManualResolveActive(): Boolean =
        manualResolveActiveCount.get() > 0

    /** Hold manual-resolve activity across a whole
     *  multi-source resolve (probe alternatives ride
     *  the background lane but are still the viewer's
     *  loading Play — matcher fan-out stays deferred). */
    fun beginManualResolve() {
        manualResolveActiveCount.incrementAndGet()
    }

    fun endManualResolve() {
        manualResolveActiveCount.decrementAndGet()
    }

    /** Breaker wait that blocks a manual attempt
     *  (background-origin first try reads 0). */
    fun manualBreakerWaitSeconds(
        source: AnimeCatalogueSource
    ): Long = SourceRateGate
        .manualBreakerRemainingSeconds(source)

    fun breakerWaitSeconds(
        source: AnimeCatalogueSource
    ): Long = SourceRateGate
        .breakerRemainingSeconds(source)

    // Per-attempt timing notes for Diagnostics
    // (source/stage/ms/outcome), drained by the
    // resolver into its record. Bounded, no URLs.
    private val attemptTimingNotes =
        java.util.Collections.synchronizedList(
            mutableListOf<String>()
        )

    fun noteAttemptTiming(
        sourceName: String, stage: String,
        elapsedMs: Long, outcome: String
    ) {
        synchronized(attemptTimingNotes) {
            attemptTimingNotes += StreamWalkPolicy
                .attemptTimingLine(
                    sourceName, stage, elapsedMs, outcome
                )
            while (attemptTimingNotes.size > 96) {
                attemptTimingNotes.removeAt(0)
            }
        }
    }

    /**
     * Incremental Diagnostics walk record: one line
     * per launch / outcome / abandon / hedge / stop,
     * noted AS it happens into both the attempt-timing
     * notes (drained into the persisted Diagnostics
     * record for this source) and the live
     * Diagnostics walk buffer. Host/root/family/
     * serial lane/budget/caps/breaker/health/plain
     * outcome — no path, query or secret rides it.
     */
    private fun noteWalkEvent(
        source: AnimeCatalogueSource,
        hoster: Hoster?,
        event: String,
        budgetMs: Long = 0L,
        elapsedMs: Long = 0L,
        parallelCap: Int = 0,
        perRootCap: Int = 0,
        outcome: String = ""
    ) {
        val host = hoster?.let {
            StreamWalkPolicy.urlHost(it.hosterUrl)
                .ifBlank {
                    it.videoList.orEmpty()
                        .firstNotNullOfOrNull { v ->
                            StreamWalkPolicy
                                .urlHost(v.videoUrl)
                                .takeIf { h ->
                                    h.isNotBlank()
                                }
                        }.orEmpty()
                }
        }.orEmpty()
        val line = StreamWalkPolicy.walkRecordLine(
            sourceName = source.name,
            serverLabel = hoster?.let {
                hosterDisplayName(it)
            }.orEmpty(),
            host = host,
            root = StreamWalkPolicy.hostRoot(host)
                .ifBlank {
                    hoster?.let {
                        StreamWalkPolicy.sourceRootOf(
                            sourceBaseOf(source),
                            it.hosterUrl,
                            it.videoList.orEmpty()
                                .map { v -> v.videoUrl }
                        )
                    }.orEmpty()
                },
            family = hoster?.let {
                StreamWalkPolicy.serverFamily(it.hosterName)
            }.orEmpty(),
            serialKey = hoster?.let {
                hostSerialKeyOf(source, it)
            }.orEmpty(),
            event = event,
            budgetMs = budgetMs,
            elapsedMs = elapsedMs,
            parallelCap = parallelCap,
            perRootCap = perRootCap,
            breakerWaitSeconds = runCatching {
                SourceRateGate
                    .breakerRemainingSeconds(source)
            }.getOrDefault(0L),
            healthRank = hoster?.let {
                runCatching {
                    SourceHealth.serverHealthRank(
                        source.id, serverHealthKeyOf(it)
                    )
                }.getOrDefault(1)
            } ?: 1,
            outcome = outcome
        )
        synchronized(attemptTimingNotes) {
            attemptTimingNotes += line
            while (attemptTimingNotes.size > 96) {
                attemptTimingNotes.removeAt(0)
            }
        }
        Diagnostics.noteWalkRecord(line)
    }

    fun drainAttemptTimingNotes(): List<String> =
        synchronized(attemptTimingNotes) {
            val out = attemptTimingNotes.toList()
            attemptTimingNotes.clear()
            out
        }

    /** Drain only ONE source's timing notes (strip
     *  old-server bias): after an in-player switch the
     *  new source's Diagnostics record must carry its
     *  own attempts, never the old source/server lines
     *  a global drain would fold into it. Other
     *  sources' notes stay for their own record. */
    fun drainAttemptTimingNotesFor(
        sourceName: String
    ): List<String> = synchronized(attemptTimingNotes) {
        val prefix = "${sourceName.take(60)} | "
        val out = attemptTimingNotes.filter {
            it.startsWith(prefix)
        }
        attemptTimingNotes.removeAll(out.toSet())
        out
    }

    // Resolve epochs (1.22.46 P1-E): keyed by
    // source+episode; a newer resolve or an
    // abandonment supersedes the old epoch and its
    // late side-effects are rejected at each site.
    private val resolveEpochs =
        StreamWalkPolicy.KeyedEpochs()

    private fun epochLive(key: String, epoch: Long): Boolean =
        resolveEpochs.accept(key, epoch)

    private suspend fun <T> abandonable(
        sourceId: Long,
        budgetMs: Long,
        what: String,
        onAbandon: () -> Unit = {},
        // Manual road tolerates more lingering calls
        // (tier finite cap) than background (2/4).
        manual: Boolean = false,
        // Nested legs of one candidate (resolveVideo
        // inside its hoster extraction, the server list
        // inside the bounded stage) do not double-count
        // against the abandon cap (1.23.18): the cap
        // bounds candidates, not call nesting.
        countInCap: Boolean = true,
        block: suspend () -> T
    ): T {
        val cap = abandonCaps.computeIfAbsent(sourceId) {
            StreamWalkPolicy.AbandonCap(
                weak = com.xanyme.app.ui.theme
                    .DeviceTier.weak,
                powerful = com.xanyme.app.ui.theme
                    .DeviceTier.powerful
            )
        }
        if (countInCap && !cap.tryReserve(manual)) {
            throw AbandonCapRefusalException(what)
        }
        // One deadline road (1.22.54): register the
        // candidate deadline so every host client shape
        // shrinks to it and abandonment cancels the
        // actual HTTP calls this candidate started.
        val deadlineEntry = eu.kanade.tachiyomi.network
            .RequestDeadline.begin(
                sourceId, budgetMs, manual
            )
        if (manual) {
            manualResolveActiveCount.incrementAndGet()
        }
        val guard = StreamWalkPolicy.GenerationGuard()
        val generation = guard.begin()
        val abandoned =
            java.util.concurrent.atomic.AtomicBoolean(false)
        // Per-candidate deadline attribution
        // (second-review P1): the entry rides this
        // candidate's coroutine context, so its HTTP
        // registers under IT alone — abandoning this
        // candidate cancels only its own calls, a
        // parallel sibling (AnimeX's other servers
        // included) keeps its road.
        val child = CoroutineScope(
            SupervisorJob() + Dispatchers.IO +
                eu.kanade.tachiyomi.network
                    .RequestDeadline
                    .element(deadlineEntry)
        ).async { block() }
        child.invokeOnCompletion {
            if (countInCap) {
                cap.onComplete(abandoned.get(), manual)
            }
            eu.kanade.tachiyomi.network.RequestDeadline
                .end(deadlineEntry)
            if (manual) {
                manualResolveActiveCount.decrementAndGet()
            }
        }
        fun abandon() {
            if (child.isCompleted) return
            if (!abandoned.compareAndSet(false, true)) {
                return
            }
            guard.invalidate()
            // Kill this candidate's HTTP now: timeout ->
            // next server immediately, abandoned calls
            // never poison siblings.
            eu.kanade.tachiyomi.network.RequestDeadline
                .cancel(deadlineEntry)
            // Supersede the resolve epoch BEFORE the
            // child can finish late: its pending
            // store / health / breaker side-effects
            // then fail their epoch checks.
            onAbandon()
            if (countInCap) cap.onAbandon(manual)
            child.cancel()
        }
        try {
            val result = withTimeoutOrNull(
                budgetMs.coerceAtLeast(1L)
            ) { child.await() }
            if (result == null && !child.isCompleted) {
                abandon()
                throw java.util.concurrent.TimeoutException(
                    "$what timed out (cancellation sent; " +
                        "a blocking call inside the source " +
                        "may still be running, its result " +
                        "will be discarded)"
                )
            }
            if (!guard.accept(generation)) {
                throw java.util.concurrent.TimeoutException(
                    "$what timed out (late result discarded)"
                )
            }
            @Suppress("UNCHECKED_CAST")
            return result as T
        } catch (e: CancellationException) {
            if (!child.isCompleted) abandon()
            // Internal cancellation is a FAILURE, not
            // the viewer's leaving (1.23.20 browse
            // skeleton): an extension's own withTimeout
            // (TimeoutCancellationException), a source
            // cancelling its own job, or a cancelled
            // sibling leg all surface here as
            // CancellationException while THIS caller
            // is still active and waiting. Rethrowing
            // it as cancellation told every caller
            // "you were cancelled" — browse rethrew
            // and never cleared its skeleton, with no
            // replacement load coming. Only a caller
            // that is itself cancelled (tab switch,
            // leaving the screen) propagates
            // cancellation; a live caller gets the
            // same plain bounded timeout as a hang.
            if (kotlinx.coroutines
                    .currentCoroutineContext().isActive
            ) {
                throw java.util.concurrent
                    .TimeoutException(
                        "$what timed out (the source " +
                            "cancelled its own call)"
                    )
            }
            throw e
        }
    }

    /**
     * Stage bound (row 184, source endless loading): every
     * bridge call — the one choke point search/browse/
     * details/episodes/videos all pass — is hard-bounded,
     * so a source that hangs in its own code (own client,
     * parse loop, sequential calls) fails with a plain
     * timeout instead of spinning forever. Manual gets
     * longer (a real 429 wait may ride inside); the
     * source client's callTimeout kills the actual HTTP
     * call underneath. Timeout surfaces as
     * TimeoutException -> "The site took too long to
     * answer" (PlainWords).
     */
    private suspend fun <T> bounded(
        manual: Boolean,
        manualMs: Long = 60_000L,
        backgroundMs: Long = 45_000L,
        sourceId: Long = 0L,
        onAbandon: () -> Unit = {},
        // The outer videos() stage wraps the whole
        // walk: counting it in the abandon cap
        // double-counted every candidate inside it
        // and let lingering calls refuse the viewer's
        // first manual Play before any server was
        // asked. Outer stage: countInCap = false; the
        // candidates inside still count, and the
        // first manual candidate is exempt from
        // refusal (AbandonCap).
        countInCap: Boolean = true,
        block: suspend () -> T
    ): T = abandonable(
        sourceId,
        if (manual) manualMs else backgroundMs,
        "source stage",
        onAbandon,
        manual = manual,
        countInCap = countInCap
    ) { block() }

    /** Patch 4: observe the real website host from
     *  catalog result URLs (placeholder-baseUrl
     *  sources state no site). Identity-keyed in
     *  SourceDomain; poster URLs never passed. */
    private fun observeWebsite(
        source: AnimeCatalogueSource,
        animes: List<SAnime>
    ) {
        if (animes.isEmpty()) return
        runCatching {
            SourceDomain.observeWebsiteFromCatalog(
                source.id, animes.map { it.url }
            )
        }
    }

    /** Search a loaded source by title. Returns the matching shows. */
    suspend fun search(
        source: AnimeCatalogueSource,
        query: String,
        manual: Boolean = false
    ): List<SAnime> =
        bounded(manual, sourceId = source.id) {
            SourceRateGate.run(source, manual) {
                withContext(Dispatchers.IO) {
                    val page: AnimesPage = withSourceBase(source) {
                        source.getSearchAnime(1, query, AnimeFilterList(emptyList()))
                    }
                    observeWebsite(source, page.animes)
                    page.animes
                }
            }
        }

    /** First page of a source's Popular catalogue. Used by the
     *  self-test's fairness fallback (an empty probe search is not
     *  proof a source is broken) — see SourceSelfTest. */
    suspend fun popular(
        source: AnimeCatalogueSource,
        manual: Boolean = false
    ): List<SAnime> =
        bounded(manual, sourceId = source.id) {
            SourceRateGate.run(source, manual) {
                withContext(Dispatchers.IO) {
                    withSourceBase(source) { source.getPopularAnime(1) }.animes
                        .also { observeWebsite(source, it) }
                }
            }
        }

    /** First page of a source's Latest catalogue (same fallback). */
    suspend fun latest(
        source: AnimeCatalogueSource,
        manual: Boolean = false
    ): List<SAnime> =
        bounded(manual, sourceId = source.id) {
            SourceRateGate.run(source, manual) {
                withContext(Dispatchers.IO) {
                    withSourceBase(source) { source.getLatestUpdates(1) }.animes
                        .also { observeWebsite(source, it) }
                }
            }
        }

    /**
     * One browse page (Popular / Latest / in-source search)
     * for the source's own catalogue screen (1.22.2). That
     * screen used to call the extension directly from a
     * LaunchedEffect — the MAIN thread — so a source doing
     * synchronous network died with
     * NetworkOnMainThreadException ("app tried to load this
     * the wrong way") and also bypassed the rate gate.
     * Aniyomi always calls catalogue methods off-main; now
     * browse does too, manual: straight to the extension
     * like Aniyomi, never queued or cooldown-blocked.
     */
    suspend fun browsePage(
        source: AnimeCatalogueSource,
        page: Int,
        query: String?,
        latest: Boolean,
        // The browse session's ONE filter instance
        // (fetched once, mutated by the filter sheet).
        // Null only before that fetch lands — the
        // source's fresh defaults stand in, as before.
        filters: AnimeFilterList? = null,
        // Non-default filters applied: search mode even
        // with a blank query (genre-only browsing).
        // Popular/Latest never see filters — the API
        // has no filtered catalogue call.
        filtersApplied: Boolean = false
    ): AnimesPage =
        bounded(manual = true, sourceId = source.id) {
            SourceRateGate.run(source, manual = true) {
                withContext(Dispatchers.IO) {
                    withSourceBase(source) {
                        when {
                            filtersApplied || !query.isNullOrBlank() ->
                                source.getSearchAnime(
                                    page,
                                    query.orEmpty(),
                                    filters ?: source.getFilterList()
                                )
                            latest -> source.getLatestUpdates(page)
                            else -> source.getPopularAnime(page)
                        }
                    }.also { observeWebsite(source, it.animes) }
                }
            }
        }

    /** Episodes for a show the caller already holds as an [SAnime].
     *  [manual] when the viewer opened the show; background
     *  (matcher, self-test, downloads) leaves it false and yields. */
    suspend fun episodes(
        source: AnimeCatalogueSource,
        anime: SAnime,
        manual: Boolean = false
    ): List<SEpisode> =
        bounded(manual, sourceId = source.id) {
            SourceRateGate.run(source, manual) {
                withContext(Dispatchers.IO) {
                    // Season-aware dedupe at the one choke
                    // point (AnimeNest listed the same
                    // episode more than once; only the
                    // AniList-anchored Details list deduped,
                    // so the source's own episode page and
                    // the player's next-episode walk still
                    // saw the duplicates). Identity is
                    // season + number + stated language/type
                    // variant — see dedupeEpisodes.
                    dedupeEpisodes(withSourceBase(source) {
                        source.getEpisodeList(anime)
                    })
                }
            }
        }

    /** Episodes for a show (by its source URL). */
    suspend fun episodes(source: AnimeCatalogueSource, animeUrl: String): List<SEpisode> {
        val anime = SAnime.create().apply { url = animeUrl }
        return episodes(source, anime)
    }

    /** Full details for a show, from the source itself.
     *  [manual] when the viewer opened the show. */
    suspend fun details(
        source: AnimeCatalogueSource,
        anime: SAnime,
        manual: Boolean = false
    ): SAnime =
        bounded(manual, sourceId = source.id) {
        SourceRateGate.run(source, manual) {
        withContext(Dispatchers.IO) {
            val detailed = withSourceBase(source) {
                source.getAnimeDetails(anime)
            }
            // Same guard as the host's getAnimeDetails, at the
            // bridge choke point: a source that OVERRIDES
            // getAnimeDetails (bypassing the host default) can
            // still hand back a url-less result, and the caller's
            // next step (episodes) would build from an empty url.
            if (detailed.url.isBlank()) detailed.url = anime.url
            detailed
        }
        }
        }

    /**
     * One hoster whose video fetch failed while others answered
     * (1.22.9, row 84): before this, a partial failure was
     * silently dropped — if the soft-sub hoster timed out on
     * the TV, hard-sub simply became the first link and nothing
     * anywhere said why. [hosterName] is the source's own name
     * for that server (often carries SUB / DUB / H-SUB, which
     * the player parses to name the type); [detail] is the
     * full failure text for Diagnostics.
     */
    data class DroppedHoster(
        val hosterName: String,
        val detail: String,
        // Plain row label (language in plain words:
        // "AniDB · Japanese", never a bare ja code) and
        // the plain reason it didn't answer. The full
        // failure text stays in [detail] for
        // Diagnostics; Quality/Server rows show
        // [label] + [reason], never a bare "Error".
        val displayName: String = "",
        val plainReason: String = "",
        // Server-vs-ours verdict as data (1.23.21
        // proof): whose fault, plain short reason,
        // retryable, never-asked, Unlock allowed,
        // HTTP status. Derived from the detail when
        // the caller states nothing sharper.
        val verdict: StreamWalkPolicy.FailedServerVerdict =
            StreamWalkPolicy.classifyFailedServer(detail),
        // Exact pending slot this failure belongs to
        // (hosterKey), so its Retry row extracts THIS
        // server — same-named twins included — instead
        // of a synthesised name identity the bridge
        // can only answer STALE. Blank only when the
        // caller truly never knew the hoster; the tap
        // then resolves by name+type/language.
        val slotId: String = ""
    ) {
        val label: String
            get() = displayName.ifBlank {
                StreamWalkPolicy.hosterDisplayLabel(
                    hosterName
                )
            }
        val reason: String
            get() = plainReason.ifBlank {
                StreamWalkPolicy.failedPlainReason(detail)
            }
        /** Collapsed-row reason, five words or fewer. */
        val shortReason: String get() = verdict.shortReason
        val fault: StreamWalkPolicy.ServerFault
            get() = verdict.fault
        val retryable: Boolean get() = verdict.retryable
        val neverAsked: Boolean get() = verdict.neverAsked
        val unlockAllowed: Boolean
            get() = verdict.unlockAllowed
        val httpStatus: Int? get() = verdict.httpStatus
    }

    /** The plain label one hoster answers to, language
     *  included ("AniDB · Japanese"), derived ONE way
     *  for its dropped row and for its late success
     *  arrival alike — the two must agree exactly, or a
     *  success cannot tell which dropped row is its own
     *  among same-named language servers. */
    private fun hosterDisplayName(hoster: Hoster): String =
        StreamWalkPolicy.hosterDisplayLabel(
            hoster.hosterName,
            hoster.videoList.orEmpty().map { it.videoTitle },
            hoster.internalData
        )

    /** Typed identity of one hoster (1.23.18), derived
     *  ONE way for outcome, late arrival and VideoLink. */
    private fun hosterIdentityOf(hoster: Hoster): HosterIdentity =
        StreamWalkPolicy.hosterIdentity(
            hoster.hosterName,
            hoster.videoList.orEmpty().map { it.videoTitle },
            hoster.internalData,
            hoster.memo.toString()
        )

    // Video -> hoster identity registry (1.23.18): the
    // extension Video shape carries no hoster field and
    // must not gain one (binary shape), so identity rides
    // beside it and is re-registered after every URL
    // rewrite (local proxy). Identity-aware (gate
    // P1-3): the dedupe key alone is NOT identity —
    // Japanese and English videos sharing URL, title
    // and tracks overwrote each other in a plain
    // dedupe-keyed map. The exact Video instance the
    // player was handed answers first (identity map,
    // never equals: two equal JP/EN videos are two
    // entries); the dedupe-keyed list is only a
    // fallback and answers only when every live entry
    // agrees on ONE identity — ambiguity reads
    // unstated, never the other language's facts.
    // Bounded + TTL-pruned.
    private val identityByVideoInstance =
        java.util.Collections.synchronizedMap(
            java.util.IdentityHashMap<
                Video, Pair<HosterIdentity, Long>>()
        )
    private val identitiesByVideoKey =
        ConcurrentHashMap<
            String, List<Pair<HosterIdentity, Long>>>()

    /** Identity-aware key of one video (gate P1-3). */
    internal fun videoIdentityKey(
        video: Video, identity: HosterIdentity
    ): String = StreamWalkPolicy.videoIdentityKey(
        videoDedupeKey(video), identity.key
    )

    internal fun registerHosterIdentity(
        video: Video, identity: HosterIdentity
    ) {
        if (!identity.isStated) return
        val now = System.currentTimeMillis()
        synchronized(identityByVideoInstance) {
            if (identityByVideoInstance.size > 512) {
                val stale = identityByVideoInstance.entries
                    .filter {
                        now - it.value.second > 30 * 60_000L
                    }.map { it.key }
                stale.forEach {
                    identityByVideoInstance.remove(it)
                }
                if (identityByVideoInstance.size > 512) {
                    identityByVideoInstance.entries
                        .sortedBy { it.value.second }
                        .take(
                            identityByVideoInstance.size - 512
                        )
                        .map { it.key }
                        .forEach {
                            identityByVideoInstance
                                .remove(it)
                        }
                }
            }
            identityByVideoInstance[video] = identity to now
        }
        val key = videoDedupeKey(video)
        identitiesByVideoKey.compute(key) { _, old ->
            val live = old.orEmpty().filter {
                now - it.second <= 30 * 60_000L &&
                    it.first.key != identity.key
            }
            live + (identity to now)
        }
        if (identitiesByVideoKey.size > 512) {
            identitiesByVideoKey.entries
                .filter { entry ->
                    entry.value.all {
                        now - it.second > 30 * 60_000L
                    }
                }
                .forEach {
                    identitiesByVideoKey.remove(it.key)
                }
        }
    }

    /** Identity the source stated for this video's
     *  server, or null when none was threaded — or
     *  when the dedupe key is ambiguous between
     *  languages and this exact instance was never
     *  registered (gate P1-3). */
    fun hosterIdentityFor(video: Video): HosterIdentity? {
        val now = System.currentTimeMillis()
        synchronized(identityByVideoInstance) {
            identityByVideoInstance[video]
                ?.takeIf { now - it.second <= 30 * 60_000L }
                ?.let { return it.first }
        }
        val live = identitiesByVideoKey[
            videoDedupeKey(video)
        ].orEmpty().filter {
            now - it.second <= 30 * 60_000L
        }
        val distinct = live.map { it.first.key }.distinct()
        return if (distinct.size == 1) {
            live.first().first
        } else {
            null
        }
    }

    /** One dropped hoster with its plain label/reason
     *  filled from the hoster itself (carried titles /
     *  explicit internal data state its language). */
    private fun droppedHoster(
        hoster: Hoster,
        detail: String,
        error: Throwable? = null
    ): DroppedHoster = DroppedHoster(
        hosterName = hoster.hosterName,
        detail = detail,
        displayName = hosterDisplayName(hoster),
        plainReason = error?.let { plainReason(it) }
            ?: StreamWalkPolicy.failedPlainReason(detail),
        verdict = StreamWalkPolicy.classifyFailedServer(
            detail,
            httpStatus = (error as? HttpException)?.code,
            // A carried video stating headers proves
            // the request shape; none stated reads
            // unknown (a 403 then reads ours-ish —
            // we cannot prove we asked correctly).
            headersStated = hoster.videoList.orEmpty()
                .takeIf { it.isNotEmpty() }
                ?.any { (it.headers?.size ?: 0) > 0 }
        ),
        slotId = hosterKey(hoster)
    )

    /**
     * Identity of one dropped server for dedupe (second
     * check P2-2): raw name + plain label + failure
     * detail. Name + detail alone collapsed same-named
     * language servers — two "AniDB" hosters (Japanese,
     * English) failing the same way produced identical
     * details, so one language's dropped row vanished.
     * The label carries the stated language, so both
     * survive; a true repeat of the same server failing
     * the same way still dedupes to one row. Pure, for
     * the contract tests.
     */
    internal fun droppedHosterDedupeKey(
        dropped: DroppedHoster
    ): String = dropped.hosterName.trim().lowercase() +
        "|" + dropped.label.trim().lowercase() +
        "|" + dropped.detail +
        // Known slot is identity: same-named twins
        // failing identically keep both rows (and
        // both Retries); a slotless row keys exactly
        // as before.
        if (dropped.slotId.isBlank()) {
            ""
        } else {
            "|slot:" + dropped.slotId
        }

    /**
     * Dropped rows left after one hoster finally answers
     * (second check P2-2): only the row that is THIS
     * server — same raw name AND same plain label
     * (language included) — is removed. Removing by raw
     * name alone took every same-named language server's
     * dropped row with it, so a still-dead English
     * server vanished from Quality the moment its
     * Japanese namesake answered. A blank [displayName]
     * (no label was threaded) falls back to the label
     * the raw name alone derives, which matches only a
     * dropped row that likewise stated no language —
     * never a language row it cannot prove is its own.
     * Pure, for the contract tests.
     */
    internal fun droppedAfterArrivalSuccess(
        current: List<DroppedHoster>,
        hosterName: String,
        displayName: String
    ): List<DroppedHoster> {
        val wantLabel = displayName.ifBlank {
            StreamWalkPolicy.hosterDisplayLabel(hosterName)
        }
        return current.filterNot {
            it.hosterName.equals(hosterName, ignoreCase = true) &&
                it.label.equals(wantLabel, ignoreCase = true)
        }
    }

    /**
     * Merge late dropped rows into the ones already
     * shown (second check P2-2): an incoming row is a
     * duplicate only when name, label (language),
     * plain reason and detail all match a row already
     * present. Deduping by raw name alone refused the
     * second language's dropped row outright — it
     * vanished before ever being shown. Rows already
     * shown are kept exactly as they are (their order
     * and any same-label twins among them are the
     * viewer's current truth); only incoming repeats
     * are refused. Pure, for the contract tests.
     */
    internal fun mergeLateDropped(
        current: List<DroppedHoster>,
        incoming: List<DroppedHoster>
    ): List<DroppedHoster> {
        fun key(d: DroppedHoster): String =
            droppedHosterDedupeKey(d) + "|" +
                d.reason.trim().lowercase()
        val known = current.map { key(it) }.toMutableSet()
        return current + incoming.filter { known.add(key(it)) }
    }

    // Dropped hosters from the most recent videos() call per
    // source+episode, consumed once by the caller that asked
    // (the player's resolver / session loader) so it can name
    // them in the on-screen note + Diagnostics. Keyed, not a
    // single slot: a next-episode prefetch resolving beside a
    // manual play must not steal or overwrite its record.
    private val droppedByKey =
        ConcurrentHashMap<String, List<DroppedHoster>>()

    private fun droppedKey(
        source: AnimeCatalogueSource,
        episode: SEpisode
    ): String = "${source.id}|${episode.url}"

    /** Take (and clear) the dropped-hosters record the last
     *  [videos] call for this source+episode left behind. */
    fun takeDropped(
        source: AnimeCatalogueSource,
        episode: SEpisode
    ): List<DroppedHoster> =
        droppedByKey.remove(droppedKey(source, episode)).orEmpty()

    /**
     * Every hoster failed: ONE error naming ALL of them with
     * each one's plain reason (the old road threw only the
     * first failure, so a Hindi-Dub hoster dying behind a
     * hard-sub timeout was invisible). Causes ride as
     * suppressed for Diagnostics' full chain.
     */
    class AllHostersFailedException(
        message: String,
        causes: List<Throwable>
    ) : Exception(message, causes.firstOrNull()) {
        init {
            causes.drop(1).forEach { addSuppressed(it) }
        }
    }

    // Background drain for Quality-on-open: pending hosters
    // extract serially here (never in parallel, never
    // upfront) and park their videos in [lateByKey]; the
    // next resolve of the same episode (retry, switch back)
    // merges them instead of refetching, and [lateArrivals]
    // lets the playing screen merge them into Quality LIVE,
    // so a lazy-only Dub is reachable by hand the moment
    // Quality opens.
    private val fillScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Parked answers live 5 minutes (reviewer P1): a signed
     *  URL parked indefinitely is a dead link waiting to be
     *  merged as if fresh. */
    private const val LATE_TTL_MS = 5 * 60_000L

    private class Parked(
        val videos: List<Video>,
        val dropped: List<DroppedHoster>,
        val atMs: Long,
        // Identity aligned with [videos] (gate P1-3):
        // one parked set can hold Japanese AND English
        // answers sharing URL/title/tracks — a single
        // parked identity overwrote one language with
        // the other on merge.
        val identities: List<HosterIdentity> =
            videos.map { HosterIdentity() }
    )

    private val lateByKey = ConcurrentHashMap<String, Parked>()

    /** Identity keys ([videoIdentityKey]) of videos a
     *  resolve already RETURNED, per source+episode
     *  (reviewer P1 + gate P1-3): a pending hoster
     *  drained for Quality must not park a copy of what
     *  the viewer already has — but the other language
     *  sharing that URL/title/tracks is NOT a copy and
     *  must still park. Same 5-minute life. */
    private val returnedByKey =
        ConcurrentHashMap<String, Pair<Set<String>, Long>>()

    /** One hoster's late answer, for the playing screen's
     *  live Quality merge. [seq] is monotone so a collector
     *  can tell a replayed arrival from a new one. */
    data class LateArrival(
        val seq: Long,
        val sourceId: Long,
        val sourceName: String,
        val episodeUrl: String,
        val hosterName: String,
        val videos: List<Video>,
        val dropped: List<DroppedHoster> = emptyList(),
        val atMs: Long,
        // Plain label (language included) of the hoster
        // that answered, derived exactly as its dropped
        // row's label was: a success removes only its
        // own dropped row among same-named servers.
        val displayName: String = "",
        // Play road resolved the preferred/representative
        // videos only; the other variants defer to the
        // Quality drain (1.23.16, row 635), so the walk
        // keeps this hoster pending for that drain.
        val deferredVariants: Boolean = false,
        // Typed hoster identity (1.23.18): the merge
        // consumes THIS, never arrival.hosterName alone.
        val identity: HosterIdentity = HosterIdentity()
    )

    private val lateSeq = java.util.concurrent.atomic.AtomicLong(0L)
    private val _lateArrivals = MutableSharedFlow<LateArrival>(
        replay = 16, extraBufferCapacity = 16
    )
    val lateArrivals: SharedFlow<LateArrival> =
        _lateArrivals.asSharedFlow()

    /** Bridge dedupe identity (reviewer P1): URL + title is
     *  not enough — the same stream carrying Hindi subs and
     *  the same stream carrying none (or a different dub
     *  audio file) are different choices, so the subtitle/
     *  audio track signature rides in the key. */
    internal fun videoDedupeKey(video: Video): String {
        fun tracks(list: List<eu.kanade.tachiyomi.animesource.model.Track>) =
            list.map { "${it.lang.lowercase()}=${it.url}" }
                .sorted().joinToString(",")
        // Stated language rides in the key too: the
        // same URL/title carrying Japanese audio and
        // the same carrying English (embedded tracks,
        // no separate files to differ) are different
        // choices — dedupe must never collapse one
        // language away.
        val languages = StreamWalkPolicy
            .videoLanguageSignature(
                video.videoTitle,
                video.subtitleTracks.map { it.lang },
                video.audioTracks.map { it.lang },
                video.internalData
            )
        // Height rides in the key: master+pin quality
        // rows share ONE master URL and differ only by
        // pinned height — without it every height (and
        // Auto) collapsed into one row.
        return video.videoUrl + "|" + video.videoTitle +
            "|h:" + (video.resolution?.toString() ?: "auto") +
            "|lang:" + languages +
            "|sub:" + tracks(video.subtitleTracks) +
            "|aud:" + tracks(video.audioTracks)
    }

    private fun pruneLate(now: Long = System.currentTimeMillis()) {
        lateByKey.entries.removeIf { now - it.value.atMs > LATE_TTL_MS }
        returnedByKey.entries.removeIf { now - it.value.second > LATE_TTL_MS }
        if (lateByKey.size > 32) {
            // Oldest out first, never a wholesale clear that
            // drops the answer just parked for this episode.
            lateByKey.entries.sortedBy { it.value.atMs }
                .take(lateByKey.size - 32)
                .forEach { lateByKey.remove(it.key) }
        }
    }

    private fun parkLate(
        key: String,
        source: AnimeCatalogueSource,
        episode: SEpisode,
        outcome: HosterOutcome
    ) {
        val now = System.currentTimeMillis()
        pruneLate(now)
        val returned = returnedByKey[key]
            ?.takeIf { now - it.second <= LATE_TTL_MS }?.first
            .orEmpty()
        // Local-proxy placeholder URLs are rewritten BEFORE
        // parking/publishing, exactly as the resolve road
        // does — a late link merged live must play, not
        // carry a placeholder into the player.
        // Already-returned check is identity-aware
        // (gate P1-3): the same dedupe key under a
        // DIFFERENT stated identity is a different
        // choice and parks; the same identity, or a
        // returned copy whose identity was unstated,
        // is the copy the viewer already has.
        fun alreadyReturned(video: Video): Boolean {
            val identityKey = videoIdentityKey(
                video, outcome.identity
            )
            if (identityKey in returned) return true
            val unstatedKey = StreamWalkPolicy
                .videoIdentityKey(
                    videoDedupeKey(video),
                    HosterIdentity().key
                )
            return unstatedKey in returned
        }
        val fresh = outcome.videos
            .filter { !alreadyReturned(it) }
            .let { candidates ->
                if (candidates.isEmpty()) candidates else
                    LocalProxyServers.startAndRewrite(
                        createServer = {
                            (source as? AnimeHttpSource)
                                ?.createHttpServer()
                        },
                        videos = candidates
                    )
            }
            .filter { !alreadyReturned(it) }
        if (fresh.isNotEmpty() || outcome.dropped.isNotEmpty()) {
            lateByKey.merge(
                key,
                Parked(
                    fresh, outcome.dropped, now,
                    fresh.map { outcome.identity }
                )
            ) { old, add ->
                // Identity-aware distinct (gate P1-3):
                // JP/EN sharing URL/title/tracks both
                // survive the parked merge, each with
                // its own aligned identity.
                val seen = mutableSetOf<String>()
                val keptVideos = mutableListOf<Video>()
                val keptIdentities =
                    mutableListOf<HosterIdentity>()
                (old.videos.zip(old.identities) +
                    add.videos.zip(add.identities))
                    .forEach { (video, identity) ->
                        if (seen.add(
                                videoIdentityKey(
                                    video, identity
                                )
                            )
                        ) {
                            keptVideos += video
                            keptIdentities += identity
                        }
                    }
                Parked(
                    keptVideos,
                    (old.dropped + add.dropped).distinctBy {
                        droppedHosterDedupeKey(it)
                    },
                    add.atMs,
                    keptIdentities
                )
            }
        }
        fresh.forEach {
            registerHosterIdentity(it, outcome.identity)
        }
        if (fresh.isNotEmpty() || outcome.dropped.isNotEmpty()) {
            _lateArrivals.tryEmit(
                LateArrival(
                    seq = lateSeq.incrementAndGet(),
                    sourceId = source.id,
                    sourceName = source.name,
                    episodeUrl = episode.url,
                    hosterName = outcome.hosterName,
                    videos = fresh,
                    dropped = outcome.dropped,
                    atMs = now,
                    displayName = outcome.displayName,
                    identity = outcome.identity
                )
            )
        }
    }

    /**
     * Hosters a serial resolve did NOT extract yet (lazy
     * on-demand extraction): playback starts on the first
     * server that answers, and the rest wait here — unfetched,
     * so no parallel extraction hammers the source (the
     * AnimeX-proven serial shape) and no signed link ages
     * while it waits. They are extracted one by one, in
     * order, only when the viewer opens Quality
     * ([fetchRemaining]) or the self-test walks past a dead
     * server ([fetchNextPending]); each answer parks +
     * publishes through [parkLate], so Quality merges it
     * live and the failover ladder gains it. 30-minute life:
     * nothing here is a fetched link yet, only the source's
     * own server list for this episode.
     */
    private class PendingHosters(
        val source: AnimeCatalogueSource,
        val episode: SEpisode,
        hosters: List<Hoster>,
        val atMs: Long,
        val primaryType: String = ""
    ) {
        private val queue =
            StreamWalkPolicy.PendingQueue(hosters)
        // Failed-but-retained servers (vanish fix): a
        // server that was tried and gave nothing is
        // NOT consumed — it stays named and tappable
        // for a hand retry, but the auto drain never
        // re-tries it on its own (no hammering).
        private val failedQueue =
            StreamWalkPolicy.PendingQueue<Hoster>(emptyList())
        // Viewer's preferred/remembered audio (or sub)
        // language for this episode: pending rows and
        // the Quality drain lead with it, so the
        // language the viewer actually watches is
        // extracted/shown first, never buried behind
        // another language's servers.
        @Volatile var preferredLanguage: String = ""
        // Donor-first drain only while the playing link
        // has no subtitles of its own (fresh-review P2).
        @Volatile var needsSubtitleDonor: Boolean = false
        // Hosters pending ONLY to resolve deferred
        // variants: they already have a working row, so
        // they never show as a pending row beside it.
        val deferredOnlyKeys =
            java.util.concurrent.ConcurrentHashMap
                .newKeySet<String>()
        val draining = java.util.concurrent.atomic.AtomicBoolean(false)
        @Volatile var drainJob: kotlinx.coroutines.Job? = null
        // Quality opened while the behind-playback auto
        // drain was still in its start delay: expedite.
        @Volatile var drainExpedite: Boolean = false
        @Volatile var drainManualOpen: Boolean = false
        // First-frame signal for the auto-drain gate:
        // the player notes it (noteFirstFrame) with
        // buffered-ahead media; until then the auto
        // drain holds off the opening buffer.
        @Volatile var firstFrameSeen: Boolean = false
        @Volatile var bufferedAheadMs: Long = 0L
        // Challenge/429-retained drain domains (1.23.18):
        // held on the pending set so opening Quality can
        // clear them for one fresh retained-domain retry
        // instead of the drain forgetting them at exit.
        val retainedDomains: MutableSet<String> =
            java.util.Collections.synchronizedSet(
                mutableSetOf<String>()
            )
        // Verdict carried per failed slot (1.23.25):
        // the row shows WHY this exact server failed
        // (server-vs-ours, short reason), not a generic
        // "Didn't answer" re-derived at publish time.
        // Keyed by hosterKey (index+type identity), so
        // same-named twins never share a verdict.
        val verdictByKey =
            ConcurrentHashMap<
                String,
                StreamWalkPolicy.FailedServerVerdict>()

        fun verdictFor(
            hoster: Hoster
        ): StreamWalkPolicy.FailedServerVerdict? =
            verdictByKey[hosterKey(hoster)]

        fun pop(): Hoster? = queue.pop()

        fun remove(hoster: Hoster): Boolean =
            queue.remove(hoster)

        /** Every pickable server with its plain,
         *  unique row label: language in plain words,
         *  same-named servers told apart (host/stable
         *  mark), unnamed servers still named. Dedup
         *  is by server identity, never by name — two
         *  "AniDB" rows (Japanese, English) are two
         *  rows. Untried pending first, then failed. */
        fun labelledPickable(): List<Pair<Hoster, String>> {
            val pending = queue.snapshot().filter {
                // A source-stated ERROR server always
                // shows as its failed row, even when it
                // was deferred-only (1.23.25).
                hosterKey(it) !in deferredOnlyKeys ||
                    it.status == Hoster.State.ERROR
            }
            val failed = failedQueue.snapshot()
            val all = (pending + failed)
                .distinctBy { hosterKey(it) }
            val labels = StreamWalkPolicy.uniqueHosterLabels(
                identities = all.map { hosterKey(it) },
                labels = all.map {
                    StreamWalkPolicy.hosterDisplayLabel(
                        it.hosterName,
                        it.videoList.orEmpty()
                            .map { v -> v.videoTitle },
                        it.internalData
                    )
                },
                hosts = all.map {
                    StreamWalkPolicy.urlHost(it.hosterUrl)
                }
            )
            return all.zip(labels)
        }

        /** Take one named pending server for a hand
         *  pick: the exact row label the viewer tapped
         *  wins (same-named language rows extract
         *  exactly that server); a raw source name is
         *  the back-compat fallback, untried first,
         *  then failed — a failed server stays
         *  hand-pickable. */
        /** The named server without taking it (gate
         *  P1-5): a hand pick first checks whether this
         *  exact server is already extracting. */
        fun peekByName(name: String): Hoster? =
            labelledPickable()
                .firstOrNull {
                    it.second.equals(name, ignoreCase = true)
                }?.first
                ?: queue.snapshot().firstOrNull {
                    it.hosterName.equals(name, ignoreCase = true)
                }
                ?: failedQueue.snapshot().firstOrNull {
                    it.hosterName.equals(name, ignoreCase = true)
                }

        fun peekBySlot(slotId: String): Hoster? =
            pickableSnapshot().firstOrNull {
                hosterKey(it) == slotId
            }

        fun removeBySlot(slotId: String): Hoster? {
            val hoster = peekBySlot(slotId) ?: return null
            return when {
                queue.remove(hoster) -> hoster
                failedQueue.remove(hoster) -> hoster
                else -> null
            }
        }

        fun removeByName(name: String): Hoster? {
            val hoster = peekByName(name) ?: return null
            return when {
                queue.remove(hoster) -> hoster
                failedQueue.remove(hoster) -> hoster
                else -> null
            }
        }

        /** Tried and gave nothing: retain as a named,
         *  tappable failed row instead of consuming it.
         *  MOVES the server out of the untried queue
         *  (gate P1-8): pending is published during the
         *  walk with every server untried, so a
         *  walk-failed server left in that queue read
         *  as untried and the drain auto-retried it.
         *  Failed stays failed — named, tappable, and
         *  the drain (which pops only the untried
         *  queue) never auto-retries it. */
        fun markFailed(
            hoster: Hoster,
            verdict:
                StreamWalkPolicy.FailedServerVerdict? =
                null
        ) {
            val key = hosterKey(hoster)
            queue.snapshot()
                .filter { hosterKey(it) == key }
                .forEach { queue.remove(it) }
            if (failedQueue.snapshot().none {
                    hosterKey(it) == key
                }
            ) {
                failedQueue.restoreFront(hoster)
            }
            // A stated verdict replaces; a silent
            // re-mark (union merge) keeps the verdict
            // already carried for this slot.
            if (verdict != null) {
                verdictByKey[key] = verdict
            }
        }

        /** Union-merge newly stored servers into the
         *  live queues (drain identity preserved). A
         *  server explicitly stored pending again
         *  (deadline-deferred, fresh resolve) moves
         *  OUT of failed with its verdict cleared —
         *  pending word wins over an older failure.
         *  Same-named twins key apart (index+type),
         *  so one twin's move never touches the other. */
        fun addPending(hosters: List<Hoster>) {
            val keys = hosters.map { hosterKey(it) }.toSet()
            failedQueue.snapshot()
                .filter { hosterKey(it) in keys }
                .forEach { failedQueue.remove(it) }
            keys.forEach { verdictByKey.remove(it) }
            val known = queue.snapshot()
                .map { hosterKey(it) }.toSet()
            queue.addAll(hosters.filter {
                hosterKey(it) !in known
            })
        }

        fun failedSnapshot(): List<Hoster> =
            failedQueue.snapshot()

        /** Every server the viewer can still pick:
         *  untried pending first, then failed. */
        fun pickableSnapshot(): List<Hoster> =
            queue.snapshot() + failedQueue.snapshot()

        /** Cancel-before-outcome restore (1.22.46):
         *  the in-flight server goes back pending,
         *  never lost; extracted/dropped servers are
         *  consumed and never restored. */
        fun restoreFront(hoster: Hoster) {
            // Back to untried pending: any failed
            // verdict for this exact slot clears, and
            // it leaves the failed queue — a restored
            // server is never both rows at once.
            val key = hosterKey(hoster)
            failedQueue.snapshot()
                .filter { hosterKey(it) == key }
                .forEach { failedQueue.remove(it) }
            verdictByKey.remove(key)
            queue.restoreFront(hoster)
        }

        fun snapshot(): List<Hoster> = queue.snapshot()

        /** Remove servers that ANSWERED (pending was
         *  published during the walk, 1.23.18): a working
         *  server leaves pending/failed; deferred-variant
         *  hosters are re-added by the caller. */
        fun removeHosters(hosters: List<Hoster>) {
            val keys = hosters.map { hosterKey(it) }.toSet()
            queue.snapshot().filter {
                hosterKey(it) in keys
            }.forEach { queue.remove(it) }
            failedQueue.snapshot().filter {
                hosterKey(it) in keys
            }.forEach { failedQueue.remove(it) }
            keys.forEach {
                verdictByKey.remove(it)
                deferredOnlyKeys.remove(it)
            }
        }

        fun isEmpty(): Boolean =
            queue.isEmpty() && failedQueue.isEmpty()
    }

    /** Identity of one pending/failed server for union
     *  merges (gate P1-2): name + address + internal
     *  data + typed identity + carried-title/internal
     *  languages ([StreamWalkPolicy.hosterPendingKey]).
     *  Two same-named servers at one address whose
     *  carried titles state Japanese vs English are
     *  different rows and both survive pending/failed. */
    // Original hoster index per hoster OBJECT
    // (1.23.25): the extension's own list position,
    // registered when the list lands and carried by
    // identity through ordering / pending / drain /
    // tap, so same-named Sub/Soft/Dub twins at one
    // address keep distinct slots. Weak keys: a
    // superseded episode's hosters fall out alone.
    private val hosterIndexByInstance =
        java.util.Collections.synchronizedMap(
            java.util.WeakHashMap<Hoster, Int>()
        )

    private fun noteHosterIndices(hosters: List<Hoster>) {
        synchronized(hosterIndexByInstance) {
            hosters.forEachIndexed { index, hoster ->
                if (hoster !in hosterIndexByInstance) {
                    hosterIndexByInstance[hoster] = index
                }
            }
        }
    }

    private fun hosterIndexOf(hoster: Hoster): Int =
        synchronized(hosterIndexByInstance) {
            hosterIndexByInstance[hoster] ?: -1
        }

    /** Verdict for a source-stated ERROR server:
     *  shown failed, auto roads skip it, a hand tap
     *  may still retry it (1.23.25). */
    private fun statusErrorVerdict() =
        StreamWalkPolicy.FailedServerVerdict(
            StreamWalkPolicy.ServerFault.SERVER,
            "Server reported an error",
            retryable = true
        )

    private fun hosterKey(hoster: Hoster): String =
        StreamWalkPolicy.hosterPendingKey(
            hoster.hosterName,
            hoster.hosterUrl,
            hoster.internalData,
            hoster.videoList.orEmpty().map { it.videoTitle },
            hosterIndex = hosterIndexOf(hoster),
            memoText = hoster.memo.toString()
        )

    private val pendingByKey =
        ConcurrentHashMap<String, PendingHosters>()

    /**
     * One tappable pending/failed server row, as data:
     * plain unique label + whether it already failed
     * (plain retry) or is still untried. These rows
     * live ONLY in the player's Quality/Server tab
     * (owner, 1.23.20: no server names or buttons on
     * the loading/error screen); a tap there calls
     * [fetchPendingManual] with [name].
     */
    data class PendingServerRow(
        val name: String,
        val failed: Boolean,
        // Stable slot identity (1.23.25): source+
        // episode+hoster key, never display label.
        val slotId: String = "",
        val rawHosterName: String = "",
        val hosterIndex: Int = -1,
        // Server-vs-ours as data: an untried row was
        // never asked (our cap/lane/queue held it) —
        // "Not tried yet", tappable, never dressed as
        // a dead server. A failed row's full verdict
        // rides its DroppedHoster; here it reads the
        // honest short form.
        val verdict: StreamWalkPolicy.FailedServerVerdict =
            if (failed) {
                StreamWalkPolicy.FailedServerVerdict(
                    StreamWalkPolicy.ServerFault.SERVER,
                    "Didn't answer", retryable = true
                )
            } else {
                StreamWalkPolicy.classifyFailedServer(
                    "", asked = false
                )
            },
        // Stated type, verbatim-ish (1.23.25): one of
        // "sub" / "soft" / "dub" / "hard" / "" parsed
        // from hosterName / internalData / memo — a
        // generic Sub is "sub", never dressed as soft.
        val type: String = "",
        // Status words the source stated for this
        // server (hosterName / internalData / memo /
        // hoster status), or "" when it stated none.
        val statusText: String = ""
    ) {
        val shortReason: String get() = verdict.shortReason
        val fault: StreamWalkPolicy.ServerFault
            get() = verdict.fault
        val retryable: Boolean get() = verdict.retryable
        val neverAsked: Boolean get() = verdict.neverAsked
    }

    // Live pending rows keyed "sourceId|episodeUrl",
    // published incrementally as the walk stores /
    // answers / fails servers — the Server tab
    // collects this instead of polling after the
    // resolve ends. Empty list = nothing pending.
    private val _pendingServersFlow =
        MutableStateFlow<Map<String, List<PendingServerRow>>>(
            emptyMap()
        )
    val pendingServersFlow:
        StateFlow<Map<String, List<PendingServerRow>>> =
        _pendingServersFlow.asStateFlow()

    /** The latest MANUAL resolve's pending identity
     *  ("sourceId|episodeUrl" + when it published).
     *  The player only learns its serving identity
     *  when a load SUCCEEDS, so during loading and
     *  after failure it cannot name whose pending
     *  servers these are — every row/tap keyed on the
     *  serving identity was dead exactly when the
     *  viewer needed it (1.23.20). The walk itself
     *  knows, so the walk publishes it. Background /
     *  prefetch / probe roads never publish here. */
    data class ManualPendingIdentity(
        val key: String,
        val atMs: Long
    )

    private val _manualPendingIdentity =
        MutableStateFlow<ManualPendingIdentity?>(null)
    val manualPendingIdentity:
        StateFlow<ManualPendingIdentity?> =
        _manualPendingIdentity.asStateFlow()

    private fun noteManualPendingIdentity(
        source: AnimeCatalogueSource, episode: SEpisode
    ) {
        _manualPendingIdentity.value =
            ManualPendingIdentity(
                droppedKey(source, episode),
                System.currentTimeMillis()
            )
    }

    /** Publish the current rows for one
     *  source+episode (called on every store /
     *  outcome / pick, never on a timer). */
    private fun publishPendingServers(key: String) {
        val parts = key.split("|", limit = 2)
        if (parts.size != 2) return
        val sourceId = parts[0].toLongOrNull() ?: return
        val rows = pendingServerRows(sourceId, parts[1])
        _pendingServersFlow.update { current ->
            if (rows.isEmpty()) {
                current - key
            } else {
                current + (key to rows)
            }
        }
    }

    // One extraction per server identity (gate P1-5):
    // pending is published DURING the walk, so a hand
    // pick (or the drain, or a second pick) could start
    // extracting a server the walk was already
    // extracting — two concurrent extractions of one
    // identity against one source. Every road
    // registers its extraction here keyed by
    // source|episode|hoster identity; a road that
    // finds its server already in flight JOINS that
    // outcome instead of extracting again. Entries
    // remove themselves on completion.
    /** One running extraction + ITS OWN deadline
     *  (1.23.25): a hand pick joining it waits to
     *  deadline+1s exactly — never a fresh manual
     *  budget, never cancelling the owner. */
    private class InFlightExtraction(
        val deferred:
            kotlinx.coroutines.Deferred<HosterOutcome>,
        val deadlineAtMs: Long
    )

    private val inFlightExtractions = ConcurrentHashMap<
        String, InFlightExtraction>()

    private fun extractionKey(
        sourceId: Long, episodeUrl: String, hoster: Hoster
    ): String =
        "$sourceId|$episodeUrl|" + hosterKey(hoster)

    private fun activeExtraction(
        sourceId: Long, episodeUrl: String, hoster: Hoster
    ): InFlightExtraction? =
        inFlightExtractions[
            extractionKey(sourceId, episodeUrl, hoster)
        ]?.takeIf { !it.deferred.isCompleted }

    private fun registerExtraction(
        sourceId: Long, episodeUrl: String, hoster: Hoster,
        deferred: kotlinx.coroutines.Deferred<HosterOutcome>,
        deadlineAtMs: Long
    ) {
        val key = extractionKey(sourceId, episodeUrl, hoster)
        val entry = InFlightExtraction(deferred, deadlineAtMs)
        inFlightExtractions.putIfAbsent(key, entry)
        deferred.invokeOnCompletion {
            inFlightExtractions.remove(key, entry)
        }
    }

    private const val PENDING_TTL_MS = 30 * 60_000L

    /** Per-server budget when Quality asks for the rest:
     *  generous (a proven-slow server answers ~35 s) but
     *  serial, so one dead server delays only the rows
     *  behind it, never playback. */
    private const val REMAINING_HOSTER_BUDGET_MS =
        StreamWalkPolicy.REMAINING_HOSTER_MS

    private fun storePending(
        source: AnimeCatalogueSource,
        episode: SEpisode,
        remaining: List<Hoster>,
        primaryType: String = "",
        failed: List<Hoster> = emptyList(),
        preferredLanguage: String? = null,
        deferredOnly: List<Hoster> = emptyList(),
        // Servers that answered during the walk leave
        // the published pending set (1.23.18).
        answered: List<Hoster> = emptyList(),
        // Verdict per failed slot (hosterKey ->
        // verdict), carried onto the failed rows.
        failedVerdicts: Map<
            String,
            StreamWalkPolicy.FailedServerVerdict> =
            emptyMap()
    ) {
        val key = droppedKey(source, episode)
        // A server actively extracting on another road
        // (hand pick joined/owning it, gate P1-5) is
        // neither untried nor failed here: storing it
        // would let the drain extract it a second time
        // or resurrect it after its answer. Its own
        // road parks/marks the outcome.
        val remainingStored = remaining.filter {
            activeExtraction(source.id, episode.url, it) ==
                null
        }
        val failedStored = failed.filter {
            activeExtraction(source.id, episode.url, it) ==
                null
        }
        // Union only (vanish fix): a later resolve /
        // drain / failover store MERGES with what is
        // already pending or failed for this episode —
        // it never wholesale-overwrites a longer list
        // with a shorter one, and an empty store never
        // deletes servers the viewer could still pick.
        val existing = livePending(key)
        // Walk-failed servers are failed, never untried
        // (gate P1-8): the during-walk publish put every
        // server in the untried queue, so the end-of-walk
        // store must not carry a failed server back into
        // merged pending from that snapshot — the drain
        // would auto-retry it. A server named in
        // [remaining] by THIS store is untried by the
        // caller's word and wins over an older failure.
        val remainingKeys = remainingStored
            .map { hosterKey(it) }.toSet()
        val failedKeys = failedStored.map { hosterKey(it) }
            .toSet() - remainingKeys
        // Answered servers leave pending/failed for
        // good (unless this same store re-adds one as
        // deferred-variant remaining): the union merge
        // must not resurrect them from the during-walk
        // snapshot beside their own working row.
        val answeredKeys = answered.map { hosterKey(it) }
            .toSet() - remainingKeys
        val mergedPending = LinkedHashMap<String, Hoster>()
        existing?.snapshot()?.forEach {
            if (hosterKey(it) !in failedKeys &&
                hosterKey(it) !in answeredKeys
            ) {
                mergedPending[hosterKey(it)] = it
            }
        }
        interleaveByKind(remainingStored).forEach {
            mergedPending.putIfAbsent(hosterKey(it), it)
        }
        val mergedFailed = LinkedHashMap<String, Hoster>()
        existing?.failedSnapshot()?.forEach {
            if (hosterKey(it) !in mergedPending &&
                hosterKey(it) !in answeredKeys
            ) {
                mergedFailed[hosterKey(it)] = it
            }
        }
        failedStored.forEach {
            if (hosterKey(it) !in mergedPending) {
                mergedFailed.putIfAbsent(hosterKey(it), it)
            }
        }
        if (mergedPending.isEmpty() && mergedFailed.isEmpty()) {
            if (existing == null) {
                pendingByKey.remove(key)
            } else if (answered.isNotEmpty()) {
                existing.removeHosters(answered)
                if (existing.isEmpty()) {
                    pendingByKey.remove(key, existing)
                }
            }
            publishPendingServers(key)
            return
        }
        if (pendingByKey.size > 32) {
            pendingByKey.entries
                .filter { it.key != key }
                .sortedBy { it.value.atMs }
                .take(pendingByKey.size - 32)
                .forEach { pendingByKey.remove(it.key, it.value) }
        }
        if (existing != null) {
            // A fresh resolve of this episode earns a
            // fresh first-frame signal: last play's
            // buffered-ahead must not release this
            // play's drain into its opening buffer.
            existing.firstFrameSeen = false
            existing.bufferedAheadMs = 0L
            if (answered.isNotEmpty()) {
                existing.removeHosters(answered)
            }
            if (!preferredLanguage.isNullOrBlank()) {
                existing.preferredLanguage =
                    preferredLanguage
            }
            // Merge into the live object: a running
            // drain keeps popping the same queue and
            // no server is lost to an object swap.
            existing.addPending(mergedPending.values.toList())
            existing.deferredOnlyKeys +=
                deferredOnly.map { hosterKey(it) }
            mergedFailed.values.forEach {
                existing.markFailed(
                    it, failedVerdicts[hosterKey(it)]
                )
            }
            publishPendingServers(key)
            return
        }
        val stored = PendingHosters(
            source, episode,
            mergedPending.values.toList(),
            System.currentTimeMillis(),
            primaryType
        )
        stored.preferredLanguage =
            preferredLanguage.orEmpty()
        stored.deferredOnlyKeys +=
            deferredOnly.map { hosterKey(it) }
        mergedFailed.values.forEach {
            stored.markFailed(
                it, failedVerdicts[hosterKey(it)]
            )
        }
        pendingByKey[key] = stored
        publishPendingServers(key)
    }

    private fun livePending(key: String): PendingHosters? {
        val pending = pendingByKey[key] ?: return null
        if (System.currentTimeMillis() - pending.atMs >
            PENDING_TTL_MS
        ) {
            pendingByKey.remove(key, pending)
            return null
        }
        return pending
    }

    /** One hoster, failures as an outcome (never thrown):
     *  the serial walk and the Quality drain both continue
     *  past a dead server instead of dying with it. Caller
     *  cancellation still propagates. */
    private suspend fun fetchHosterGuarded(
        source: AnimeCatalogueSource,
        hoster: Hoster,
        budgetMs: Long,
        expandAuto: Boolean = false,
        manual: Boolean = false,
        abandonManual: Boolean = manual,
        resolveAllVariants: Boolean = false,
        // Representative-only resolve (hand pick): the
        // preferred/representative per group resolves
        // now, other variants ride stated or defer to
        // the drain — never serial variant resolves
        // behind a tap. Independent of master
        // expansion, which the pick also asks for.
        representativeOnly: Boolean = false
    ): HosterOutcome = try {
        val outcome = fetchHoster(
            source, hoster, budgetMs, expandAuto, manual,
            abandonManual, resolveAllVariants,
            representativeOnly
        )
        // Health memory (1.23.16, row 634): a playable
        // answer is remembered-working; a failure is a
        // strike — except a 429 (rate limit is not a dead
        // server) and an abandon-cap refusal (never tried).
        val rateLimited = outcome.errors.any {
            SourceRateGate.isRateLimited(it)
        }
        val neverTried = outcome.errors.any {
            it.javaClass.simpleName ==
                "AbandonCapRefusal" ||
                (it.message ?: "").contains(
                    "earlier calls inside this source"
                )
        }
        // A timeout is not a dead server (fresh-review
        // P2): slow-once must not earn a dead strike —
        // the next episode may answer in time. Only a
        // real failure answer strikes.
        val timedOut = outcome.videos.isEmpty() &&
            outcome.errors.isNotEmpty() &&
            outcome.errors.all {
                StreamWalkPolicy.isTimeoutFailure(it)
            }
        if (!rateLimited && !neverTried && !timedOut &&
            !outcome.deadlineDeferred
        ) {
            SourceHealth.recordServerOutcome(
                source.id, serverHealthKeyOf(hoster),
                playable = outcome.videos.isNotEmpty()
            )
        }
        outcome
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        HosterOutcome(
            hoster.hosterName, emptyList(),
            listOf(
                droppedHoster(hoster, t.stackTraceToString(), t)
            ),
            listOf(t),
            displayName = hosterDisplayName(hoster),
            identity = hosterIdentityOf(hoster)
        )
    }

    /**
     * The viewer opened Quality: extract the servers the
     * serial resolve left pending, ONE at a time, merging
     * each answer live through [lateArrivals] (and parking
     * it for a re-resolve). No-op when nothing is pending
     * or a drain is already running — reopening Quality
     * never restarts extraction.
     */
    fun fetchRemaining(
        sourceId: Long, episodeUrl: String,
        preferredType: String? = null,
        // Preferred/remembered language leads the
        // drain inside its side (see PendingHosters).
        preferredLanguage: String? = null,
        // Show identity for a door this drain records
        // (reviewer P1): the player adopts only its
        // own show's door.
        mediaId: Int? = null,
        // Quality-open drain (viewer's hand): not
        // blocked by a background-origin breaker.
        manualOpen: Boolean = false,
        // Playing link has no subtitle files / proven no
        // text track: only then may soft donors lead.
        needsSubtitleDonor: Boolean = false,
        // Behind-playback auto drain starts after a
        // short delay so first playback is stable;
        // opening Quality expedites it.
        autoDelayMs: Long = 0L
    ) {
        // TAP-TO-LOAD ONLY (owner + Gemini Build 1):
        // unselected servers get ZERO network traffic —
        // no background drain, no Server-tab-open drain,
        // no check-only probe. Opening/checking other
        // servers can break the website's selected-server
        // session and earn a 403/ban. Pending rows stay
        // listed as "Tap to load"; only the viewer's tap
        // (fetchPendingManual) extracts that one server.
        // Sole exception: deferred variants of the
        // SELECTED/playing server itself (same hoster,
        // representative already playing) may finish
        // serially so its qualities arrive. No other
        // pending server is ever touched here.
        val key = "$sourceId|$episodeUrl"
        val pending = livePending(key) ?: return
        if (pending.deferredOnlyKeys.isEmpty()) return
        if (!preferredLanguage.isNullOrBlank()) {
            pending.preferredLanguage = preferredLanguage
        }
        pending.needsSubtitleDonor = needsSubtitleDonor
        if (manualOpen) {
            pending.drainExpedite = true
            pending.drainManualOpen = true
            // Quality-open upgrades a running auto drain
            // (1.23.18): retained challenge/429 domains
            // get one fresh retry under the viewer's hand;
            // caps/budgets stay the drain tier's.
            pending.retainedDomains.clear()
        }
        if (!pending.draining.compareAndSet(false, true)) return
        pending.drainJob = fillScope.launch {
            try {
                if (autoDelayMs > 0 && !manualOpen) {
                    // Gated on playback, not the clock
                    // alone: a first frame with
                    // buffered-ahead media releases the
                    // drain early; no signal falls back
                    // to the full delay. Quality-open
                    // (drainExpedite) still releases at
                    // once — the viewer's hand wins.
                    var waited = 0L
                    while (!pending.drainExpedite &&
                        !StreamWalkPolicy
                            .drainAutoStartDue(
                                elapsedSinceResolveMs =
                                    waited,
                                firstFrameSeen =
                                    pending.firstFrameSeen,
                                bufferedAheadMs =
                                    pending.bufferedAheadMs,
                                manualOpen = false
                            ) &&
                        waited < autoDelayMs
                    ) {
                        delay(500L)
                        waited += 500L
                    }
                }
                // Lane isolation: the automatic drain
                // rides the BACKGROUND lane — any open
                // breaker stops it instantly, strikes
                // are background origin, and it never
                // consumes the first manual try. The
                // Quality-open drain is the viewer's
                // hand: a background-origin breaker does
                // not block it (manual-strike still
                // does). Pending rows stay tappable.
                val breakerBlocks = if (
                    pending.drainManualOpen
                ) {
                    SourceRateGate
                        .manualBreakerRemainingSeconds(
                            pending.source
                        ) > 0
                } else {
                    SourceRateGate.breakerRemainingSeconds(
                        pending.source
                    ) > 0
                }
                if (breakerBlocks) {
                    return@launch
                }
                // Drain bounds: 60s total, at most 8
                // hosters, 18s each; stops when Quality
                // closes (cancelDrain — a hand pick in
                // flight is NOT the drain and is not
                // stopped by it). Only challenge/429
                // siblings are RETAINED pending; every
                // other failure's siblings drain and get
                // their try. Same-side servers first;
                // other-side rows still arrive for a hand
                // pick, after same-side — no auto road
                // plays them.
                var roundStartedAt =
                    System.currentTimeMillis()
                var drainRound = 1
                // Epoch at drain start (1.22.46): a
                // newer resolve for this episode
                // supersedes this drain — its late
                // park/breaker side-effects are then
                // rejected and the drain stops.
                val epoch = resolveEpochs.current(key)
                fun live(): Boolean =
                    epoch == 0L || epochLive(key, epoch)
                val wantSide = StreamWalkPolicy.sideOf(
                    preferredType ?: pending.primaryType
                )
                val retainedDomains = pending.retainedDomains
                var extracted = 0
                while (true) {
                    if (!live()) break
                    val elapsed =
                        System.currentTimeMillis() -
                            roundStartedAt
                    val ordered = pending.snapshot()
                        .filter {
                            hosterKey(it) in
                                pending.deferredOnlyKeys &&
                                // Source-stated ERROR: no
                                // auto extraction; a hand
                                // tap may still retry it.
                                it.status !=
                                Hoster.State.ERROR
                        }
                        .withIndex()
                        .sortedWith(
                            compareBy<IndexedValue<Hoster>> {
                                val side = StreamWalkPolicy
                                    .sideOf(statedTypeOf(it.value))
                                if (wantSide.isBlank() ||
                                    side.isBlank() ||
                                    side == wantSide
                                ) 0 else 1
                            }.thenBy {
                                // Preferred/remembered
                                // language FIRST inside the
                                // side (fresh-review P2).
                                StreamWalkPolicy.languageRank(
                                    it.value.hosterName,
                                    it.value.videoList
                                        .orEmpty()
                                        .map { v ->
                                            v.videoTitle
                                        },
                                    pending.preferredLanguage
                                )
                            }.thenBy {
                                // Soft donor next, ONLY when
                                // the playing link has no
                                // subtitles to borrow for.
                                if (pending.needsSubtitleDonor) {
                                    StreamWalkPolicy.softDonorRank(
                                        it.value.hosterName,
                                        it.value.videoList
                                            .orEmpty()
                                            .map { v -> v.videoTitle },
                                        it.value.videoList
                                            .orEmpty().any { v ->
                                                v.subtitleTracks
                                                    .isNotEmpty()
                                            }
                                    )
                                } else {
                                    0
                                }
                            }.thenBy {
                                SourceHealth.serverHealthRank(
                                    pending.source.id,
                                    serverHealthKeyOf(it.value)
                                )
                            }.thenBy { it.index }
                        ).map { it.value }
                    val tryable = ordered.filter { hoster ->
                        // One extraction per identity
                        // (gate P1-5): a server the walk
                        // or a hand pick is already
                        // extracting is not drained again;
                        // it stays pending for its own
                        // road's outcome.
                        activeExtraction(
                            pending.source.id,
                            pending.episode.url, hoster
                        ) == null &&
                        StreamWalkPolicy.drainDecision(
                            domainKeyOf(pending.source, hoster),
                            retainedDomains, elapsed, extracted
                        ) == StreamWalkPolicy.DrainDecision.TRY
                    }
                    // Bounded parallel drain (auto weak1/
                    // strong2/powerful3; Quality-open
                    // manual caps weak2/strong3/
                    // powerful4; per-root cap binds;
                    // source-root distinct lanes, external
                    // family serial): fixed batch slots,
                    // answers published in batch order —
                    // no live re-sort of Quality rows.
                    // The batch counts against the round
                    // cap as a batch (second-review P2):
                    // at 7 extracted a 3-wide batch may
                    // launch only the 1 the cap allows.
                    val batch =
                        StreamWalkPolicy.parallelBatchTiered(
                        tryable.indices.toList(),
                        domainOf = { i ->
                            hostSerialKeyOf(
                                pending.source, tryable[i]
                            )
                        },
                        inFlightDomains = emptySet(),
                        perRootCap = StreamWalkPolicy
                            .perRootCap(
                                weak = com.xanyme.app
                                    .ui.theme.DeviceTier.weak,
                                powerful = com.xanyme.app
                                    .ui.theme.DeviceTier
                                    .powerful
                            ),
                        cap = minOf(
                            1,
                            StreamWalkPolicy
                                .drainHosterCap(
                                    manualOpen = pending
                                        .drainManualOpen,
                                    weak = com.xanyme.app
                                        .ui.theme.DeviceTier.weak,
                                    powerful = com.xanyme.app
                                        .ui.theme.DeviceTier
                                        .powerful
                                ),
                            StreamWalkPolicy
                                .DRAIN_MAX_HOSTERS - extracted
                        )
                    ).map { tryable[it] }
                        .filter { pending.remove(it) }
                    if (batch.isEmpty()) {
                        val capHit = extracted >=
                            StreamWalkPolicy.DRAIN_MAX_HOSTERS ||
                            elapsed >=
                            StreamWalkPolicy.DRAIN_TOTAL_MS
                        // Rounds continue until pending is
                        // empty (1.23.18, no round cap);
                        // pacing bounds per round stay.
                        if (capHit && ordered.isNotEmpty() &&
                            ordered.any { hoster ->
                                domainKeyOf(
                                    pending.source, hoster
                                ) !in retainedDomains
                            }
                        ) {
                            drainRound++
                            extracted = 0
                            roundStartedAt =
                                System.currentTimeMillis()
                            continue
                        }
                        break
                    }
                    // Reserve the whole batch against
                    // the round cap BEFORE launching:
                    // counting per outcome let a batch
                    // overshoot the cap it was checked
                    // against. A gate-refused member is
                    // restored pending and the drain
                    // stops, so the reservation never
                    // hides a server.
                    extracted += batch.size
                    val budget = minOf(
                        REMAINING_HOSTER_BUDGET_MS,
                        StreamWalkPolicy.DRAIN_TOTAL_MS -
                            elapsed -
                            (batch.size - 1) * 1_000L
                    ).coerceAtLeast(1_000L)
                    val drainAttemptStartedAt =
                        System.currentTimeMillis()
                    // Written from parallel batch members:
                    // atomic, never a plain var a sibling
                    // thread's write can be lost from.
                    val gateRefused =
                        java.util.concurrent.atomic
                            .AtomicBoolean(false)
                    // 429 same-host stop (1.23.18): a batch
                    // member that has not started extraction
                    // yet never starts behind a same-root
                    // rate limit; it returns to pending.
                    val rateLimitedRoots =
                        java.util.Collections
                            .synchronizedSet(mutableSetOf<String>())
                    val batchOutcomes =
                        kotlinx.coroutines.coroutineScope {
                            batch.map { hoster ->
                                async {
                                    val root = StreamWalkPolicy
                                        .serialRootOf(
                                            hostSerialKeyOf(
                                                pending.source,
                                                hoster
                                            )
                                        )
                                    if (root in rateLimitedRoots) {
                                        pending.restoreFront(hoster)
                                        return@async null
                                    }
                                    try {
                                        SourceRateGate.run(
                                            pending.source,
                                            manual = false,
                                            road = SourceRateGate
                                                .Road.STREAM,
                                            clearOnSuccess = false,
                                            sideEffectGuard = {
                                                live()
                                            },
                                            breakerManualTry =
                                                pending
                                                    .drainManualOpen,
                                            // Admission serial,
                                            // extraction parallel:
                                            // the gate mutex must
                                            // not serialise the
                                            // batch it admitted.
                                            parallelBatch = true
                                        ) {
                                            // Join-or-create,
                                            // atomic (gate
                                            // P1-5): a hand
                                            // pick extracting
                                            // this server is
                                            // joined, never
                                            // duplicated; the
                                            // drain's own
                                            // extraction is
                                            // registered so a
                                            // pick joins it.
                                            val (deferred, owned) =
                                                synchronized(
                                                    inFlightExtractions
                                                ) {
                                                    val joined =
                                                        activeExtraction(
                                                            pending
                                                                .source
                                                                .id,
                                                            pending
                                                                .episode
                                                                .url,
                                                            hoster
                                                        )
                                                    if (joined !=
                                                        null
                                                    ) {
                                                        joined
                                                            .deferred to
                                                            false
                                                    } else {
                                                        val created =
                                                            fillScope
                                                                .async(
                                                                    Dispatchers.IO
                                                                ) {
                                                                    fetchHosterGuarded(
                                                                        pending.source,
                                                                        hoster,
                                                                        budget,
                                                                        expandAuto = true,
                                                                        manual = true,
                                                                        abandonManual = false
                                                                    )
                                                                }
                                                        registerExtraction(
                                                            pending.source.id,
                                                            pending.episode.url,
                                                            hoster,
                                                            created,
                                                            System
                                                                .currentTimeMillis() +
                                                                budget
                                                        )
                                                        created to
                                                            true
                                                    }
                                                }
                                            try {
                                                deferred.await()
                                            } catch (
                                                e: CancellationException
                                            ) {
                                                if (owned) {
                                                    deferred
                                                        .cancel()
                                                }
                                                throw e
                                            }
                                        }
                                    } catch (
                                        e: CancellationException
                                    ) {
                                        pending.restoreFront(hoster)
                                        throw e
                                    } catch (t: Throwable) {
                                        pending.restoreFront(hoster)
                                        gateRefused.set(true)
                                        null
                                    }
                                }
                            }.map { it.await() }
                        }
                    var breakerStop = false
                    for ((next, outcomeOrNull) in
                        batch.zip(batchOutcomes)
                    ) {
                        val outcome = outcomeOrNull ?: continue
                    noteAttemptTiming(
                        pending.source.name,
                        "Quality drain ${next.hosterName}",
                        System.currentTimeMillis() -
                            drainAttemptStartedAt,
                        if (outcome.videos.isNotEmpty()) {
                            "ok ${outcome.videos.size} videos"
                        } else {
                            "no videos"
                        }
                    )
                    noteWalkEvent(
                        pending.source, next,
                        "drain-outcome",
                        budgetMs = budget,
                        elapsedMs = System
                            .currentTimeMillis() -
                            drainAttemptStartedAt,
                        parallelCap = StreamWalkPolicy
                            .drainHosterCap(
                                pending.drainManualOpen,
                                com.xanyme.app.ui.theme
                                    .DeviceTier.weak,
                                com.xanyme.app.ui.theme
                                    .DeviceTier.powerful
                            ),
                        perRootCap = StreamWalkPolicy
                            .perRootCap(
                                com.xanyme.app.ui.theme
                                    .DeviceTier.weak,
                                com.xanyme.app.ui.theme
                                    .DeviceTier.powerful
                            ),
                        outcome = if (
                            outcome.videos.isNotEmpty()
                        ) {
                            "ok ${outcome.videos.size} videos"
                        } else {
                            outcome.errors.firstOrNull()
                                ?.let { plainReason(it) }
                                ?: "no videos"
                        }
                    )
                    if (outcome.videos.isNotEmpty()) {
                        next.status = Hoster.State.READY
                        // Success beside a 429 video never
                        // strikes and never retains siblings.
                        SourceRateGate.noteStreamSuccess(
                            pending.source
                        ) { live() }
                        if (outcome.deadlineDeferred) {
                            // Variants not tried in time:
                            // back pending deferred-only,
                            // drain stops this round
                            // (1.23.25) — never failed,
                            // never re-asked in a loop.
                            pending.deferredOnlyKeys +=
                                hosterKey(next)
                            pending.restoreFront(next)
                            gateRefused.set(true)
                        }
                    } else if (outcome.deadlineDeferred) {
                        // Not tried in time: restore
                        // pending + stop the round.
                        pending.restoreFront(next)
                        gateRefused.set(true)
                        SourceRateGate
                            .notePossibleRateLimit(
                                pending.source,
                                outcome.errors,
                                manualOrigin = false
                            ) { live() }
                    } else if (
                        isAbandonRefusalOutcome(
                            outcome.errors
                        )
                    ) {
                        // Never tried: back to pending,
                        // drain stops this round instead
                        // of refusing every sibling into
                        // the failed list.
                        pending.restoreFront(next)
                        gateRefused.set(true)
                    } else {
                        // Failed pending is retained as a
                        // tappable row, never consumed.
                        next.status = Hoster.State.ERROR
                        pending.markFailed(
                            next,
                            outcome.dropped
                                .firstOrNull()?.verdict
                        )
                        if (drainRetainsOf(outcome.errors)) {
                            retainedDomains +=
                                domainKeyOf(pending.source, next)
                        }
                        SourceRateGate.notePossibleRateLimit(
                            pending.source, outcome.errors,
                            manualOrigin = false
                        ) { live() }
                    }
                    // Quality-drain door: a pending server
                    // (the Dub side a viewer came to pick)
                    // failing on a second domain's check
                    // records the same Unlock video server
                    // door as the play road; it surfaces
                    // when the panel closes, beside the
                    // still-playing picture. 429 = no door:
                    // judged over the WHOLE outcome before
                    // any door is recorded — one error's
                    // marker must not earn a door while a
                    // sibling error is the rate limit that
                    // says stop (reviewer P1).
                    val drainDoor = if (
                        outcome.deadlineDeferred
                    ) {
                        null
                    } else {
                        unlockDoorCandidate(
                            next, outcome.errors,
                            outcome.dropped
                                .map { it.detail }
                        )
                    }
                    if (live() && drainDoor != null) {
                        val facts = doorFactsOf(next)
                        SourceWebUnlock.noteVideoServerDoor(
                            pending.source,
                            pending.episode.episode_number
                                .toInt(),
                            evidence = null,
                            rateLimited = false,
                            mediaId = mediaId,
                            episodeUrl = pending.episode.url,
                            hosterType = facts.first,
                            hosterLanguage = facts.second,
                            resolution = facts.third,
                            targetUrl = drainDoor.second,
                            hostOverride = drainDoor.first
                        )
                    }
                    if (live()) {
                        parkLate(
                            key, pending.source,
                            pending.episode, outcome
                        )
                    }
                    // ANY 429 stops the drain launching
                    // another batch (second-review P1),
                    // even beside a success in this one:
                    // the landed rows park above, nothing
                    // new is asked behind a rate limit.
                    if (outcome.errors.any {
                            SourceRateGate
                                .isRateLimited(it)
                        } || (outcome.videos.isEmpty() &&
                            SourceRateGate
                                .breakerRemainingSeconds(
                                    pending.source
                                ) > 0)
                    ) {
                        breakerStop = true
                        rateLimitedRoots += StreamWalkPolicy
                            .serialRootOf(
                                hostSerialKeyOf(
                                    pending.source, next
                                )
                            )
                    }
                    publishPendingServers(key)
                    }
                    if (breakerStop || gateRefused.get()) break
                }
            } finally {
                publishPendingServers(key)
                pending.draining.set(false)
                pending.drainJob = null
                if (pending.isEmpty()) {
                    pendingByKey.remove(key, pending)
                }
            }
        }
    }

    /** Quality panel closed: stop the DRAIN between
     *  servers (an in-flight drain extraction is
     *  cancelled/abandoned, its late answer discarded,
     *  the server restored pending). A manual pending
     *  pick ([fetchPendingManual]) is not the drain:
     *  closing the panel does not stop it. Pending
     *  servers stay pending for the next open. */
    fun cancelDrain(sourceId: Long, episodeUrl: String) {
        livePending("$sourceId|$episodeUrl")
            ?.drainJob?.cancel()
    }

    /**
     * The player reached its first frame for this
     * source+episode, with [bufferedAheadMs] of media
     * already buffered. Releases the behind-playback
     * auto drain early (see
     * [StreamWalkPolicy.drainAutoStartDue]) and closes
     * the play-attempt record. Safe to call repeatedly
     * (buffered-ahead only grows the signal); a no-op
     * when no pending set is live. [serverLabel] /
     * [height] name what actually played in
     * Diagnostics — labels only, never a URL.
     */
    fun noteFirstFrame(
        sourceId: Long,
        episodeUrl: String,
        bufferedAheadMs: Long,
        serverLabel: String = "",
        height: Int? = null,
        fromDrain: Boolean = false
    ) {
        livePending("$sourceId|$episodeUrl")?.let {
            it.firstFrameSeen = true
            if (bufferedAheadMs > it.bufferedAheadMs) {
                it.bufferedAheadMs = bufferedAheadMs
            }
        }
        Diagnostics.noteAttemptStage(
            "first-frame",
            serverLabel = serverLabel,
            height = height,
            fromDrain = fromDrain
        )
    }

    /** Drain yields to the viewer's tap (Patch A): a
     *  Resume/Play tap (or any manual resolve) stops every
     *  behind-playback Quality drain first, so background
     *  extraction never competes with the road the viewer
     *  just asked for. Each drain's in-flight server is
     *  restored pending by its cancel path — nothing is
     *  lost, and reopening Quality drains again. */
    fun yieldDrainsToManualTap() {
        // Pause, never cancel away (1.23.18): the manual
        // resolve goes first; paused drains resume on
        // their own after the manual walk's longest road
        // (list 12s + walk 60s + margin) if their pending
        // set is still live and non-empty. A Quality open
        // or hand pick resumes sooner through its own
        // fetchRemaining call (CAS-guarded, no double).
        val paused = pendingByKey.entries.filter {
            it.value.draining.get()
        }
        paused.forEach { it.value.drainJob?.cancel() }
        if (paused.isEmpty()) return
        fillScope.launch {
            delay(90_000L)
            paused.forEach { (key, pending) ->
                if (livePending(key) === pending &&
                    !pending.isEmpty() &&
                    !pending.draining.get()
                ) {
                    val parts = key.split("|", limit = 2)
                    if (parts.size == 2) {
                        fetchRemaining(
                            parts[0].toLongOrNull() ?: 0L,
                            parts[1],
                            manualOpen =
                                pending.drainManualOpen,
                            needsSubtitleDonor =
                                pending.needsSubtitleDonor
                        )
                    }
                }
            }
        }
    }

    /** Plain labels of the servers still pickable for
     *  this episode (skipped/untried by the walk,
     *  retained behind the Quality drain, failed but
     *  tappable) — the Quality/Server panels show them
     *  as tappable rows and a tap extracts exactly that
     *  server ([fetchPendingManual] matches the label).
     *  Every server is listed once: dedup is by server
     *  identity, never by name, so same-named Japanese
     *  and English rows both stay visible; unnamed
     *  servers are named by their stated language.
     *  Untried first, then failed; the preferred/
     *  remembered language leads inside each group. */
    fun pendingServerNames(
        sourceId: Long, episodeUrl: String
    ): List<String> =
        pendingServerRows(sourceId, episodeUrl)
            .map { it.name }

    /** Tappable pending/failed rows for this
     *  source+episode, untried first then failed,
     *  preferred language leading, known-dead last
     *  but visible. Same order as
     *  [pendingServerNames]; [pendingServersFlow]
     *  publishes this incrementally during loading. */
    fun pendingServerRows(
        sourceId: Long, episodeUrl: String
    ): List<PendingServerRow> {
        val pending = livePending("$sourceId|$episodeUrl")
            ?: return emptyList()
        val failedKeys = pending.failedSnapshot()
            .map { hosterKey(it) }.toSet() +
            pending.pickableSnapshot()
                .filter { it.status == Hoster.State.ERROR }
                .map { hosterKey(it) }.toSet()
        return pending.labelledPickable()
            .withIndex()
            .sortedWith(
                compareBy<IndexedValue<Pair<Hoster, String>>> {
                    if (hosterKey(it.value.first) in
                        failedKeys
                    ) 1 else 0
                }.thenBy {
                    // Source-selected server leads its
                    // group (1.23.25).
                    if (it.value.first.selected) 0 else 1
                }.thenBy {
                    StreamWalkPolicy.languageRank(
                        it.value.first.hosterName,
                        it.value.first.videoList.orEmpty()
                            .map { v -> v.videoTitle },
                        pending.preferredLanguage
                    )
                }.thenBy {
                    // Known-dead last, still visible and
                    // tappable (1.23.16, row 634).
                    SourceHealth.serverHealthRank(
                        sourceId,
                        serverHealthKeyOf(it.value.first)
                    )
                }.thenBy { it.index }
            )
            .map {
                val hoster = it.value.first
                val failed = hosterKey(hoster) in failedKeys
                PendingServerRow(
                    name = it.value.second,
                    failed = failed,
                    slotId = hosterKey(hoster),
                    rawHosterName = hoster.hosterName,
                    // ORIGINAL list index, never the
                    // display position (1.23.25).
                    hosterIndex = hosterIndexOf(hoster),
                    verdict = if (failed) {
                        pending.verdictFor(hoster)
                            ?: StreamWalkPolicy
                                .FailedServerVerdict(
                                    StreamWalkPolicy
                                        .ServerFault.SERVER,
                                    if (hoster.status ==
                                        Hoster.State.ERROR
                                    ) {
                                        "Server reported " +
                                            "an error"
                                    } else {
                                        "Didn't answer"
                                    },
                                    retryable = true
                                )
                    } else {
                        StreamWalkPolicy
                            .classifyFailedServer(
                                "", asked = false
                            )
                    },
                    type = statedTypeOf(hoster),
                    statusText = StreamWalkPolicy
                        .hosterStatusText(
                            hoster.hosterName,
                            hoster.internalData,
                            hoster.memo.toString(),
                            hoster.status.name
                        )
                )
            }
    }

    // Last hand pick per slot (1.23.25): conversion
    // of a PLAYABLE pick can still come back empty in
    // the player; [noteManualPickUnusable] needs the
    // exact hoster object to mark that slot failed.
    private class ManualPickRecord(
        val pending: PendingHosters,
        val hoster: Hoster,
        val atMs: Long
    )

    private val lastManualPicks =
        ConcurrentHashMap<String, ManualPickRecord>()

    /** A racing extraction outlived its deadline+1s
     *  join: typed DEADLINE_DEFERRED, never a cancel
     *  of the owner and never a failed mark. */
    private class ManualJoinDeferredException :
        Exception("join deadline deferred")

    private fun noteManualPickRecord(
        sourceId: Long, episodeUrl: String,
        pending: PendingHosters, hoster: Hoster
    ) {
        if (lastManualPicks.size > 32) {
            lastManualPicks.entries
                .sortedBy { it.value.atMs }
                .take(lastManualPicks.size - 32)
                .forEach {
                    lastManualPicks.remove(it.key, it.value)
                }
        }
        lastManualPicks[
            "$sourceId|$episodeUrl|" + hosterKey(hoster)
        ] = ManualPickRecord(
            pending, hoster, System.currentTimeMillis()
        )
    }

    /**
     * The viewer's hand pick of ONE pending/skipped
     * server from the Quality/Server tab (typed
     * answer, 1.23.25): a real manual extraction of
     * exactly that server inside ONE total budget
     * ([StreamWalkPolicy.MANUAL_PENDING_TOTAL_MS]),
     * bypassing the walk's domain gate and the Sub/Dub
     * non-crossing gate entirely (the hand pick always
     * works — even a server the source stated ERROR).
     * The breaker is checked BEFORE anything is
     * touched; an already-running extraction of this
     * exact slot is joined to ITS deadline+1s, never
     * cancelled and never marked failed by the join.
     * Only a FAILED answer parks a dropped row and
     * marks the slot failed; NOT_TRIED /
     * DEADLINE_DEFERRED / RATE_LIMITED restore it
     * pending and tappable. The drain yields to the
     * pick (serial, never parallel against one
     * source); closing the panel stops the drain,
     * never this pick.
     */
    suspend fun fetchPendingManual(
        sourceId: Long,
        episodeUrl: String,
        hosterName: String,
        mediaId: Int? = null
    ): ManualPickResult {
        val key = "$sourceId|$episodeUrl"
        val pending = livePending(key) ?: return ManualPickResult(
            emptyList(), ManualPickState.STALE,
            "That server list changed — reopen Quality",
            hosterName
        )
        val epoch = resolveEpochs.current(key)
        fun live(): Boolean =
            epoch == 0L || epochLive(key, epoch)
        // Breaker BEFORE touching anything (1.23.25):
        // no peek-take, no join, no drain pause behind
        // a manual-strike cooldown. A background-only
        // strike does not block this first manual try.
        val breakerWait = SourceRateGate
            .manualBreakerRemainingSeconds(pending.source)
        if (breakerWait > 0) {
            return ManualPickResult(
                emptyList(), ManualPickState.RATE_LIMITED,
                "Rate-limited — wait about " +
                    "$breakerWait seconds and tap again",
                hosterName
            )
        }
        val pickStartedAtMs = System.currentTimeMillis()
        var taken: Hoster? = null
        var drainWasActive = false
        fun resumeDrain(deferredLeft: Boolean = false) {
            if (pending.isEmpty()) {
                pendingByKey.remove(key, pending)
                publishPendingServers(key)
            } else if (drainWasActive || deferredLeft) {
                fetchRemaining(
                    sourceId, episodeUrl,
                    mediaId = mediaId,
                    manualOpen = pending.drainManualOpen,
                    needsSubtitleDonor =
                        pending.needsSubtitleDonor,
                    autoDelayMs = if (drainWasActive) {
                        0L
                    } else {
                        StreamWalkPolicy.DRAIN_AUTO_DELAY_MS
                    }
                )
            }
        }
        // One extraction per identity (gate P1-5):
        // this exact slot may already be extracting on
        // the walk/drain road. Join that outcome to
        // ITS deadline+1s — never a second extraction,
        // never cancelling the owner, never marking
        // the slot failed because the join ran out.
        val peeked = pending.peekBySlot(hosterName)
            ?: pending.peekByName(hosterName)
            ?: return ManualPickResult(
                emptyList(), ManualPickState.STALE,
                "That server list changed — reopen Quality",
                hosterName
            )
        val slotId = hosterKey(peeked)
        val shared = activeExtraction(
            sourceId, episodeUrl, peeked
        )
        var sharedOutcome: HosterOutcome? = null
        if (shared != null) {
            try {
                val waitMs = shared.deadlineAtMs + 1_000L -
                    System.currentTimeMillis()
                sharedOutcome = if (waitMs <= 0L &&
                    !shared.deferred.isCompleted
                ) {
                    null
                } else {
                    withTimeoutOrNull(
                        waitMs.coerceAtLeast(1L)
                    ) { shared.deferred.await() }
                }
                if (sharedOutcome == null) {
                    // Still running past its own deadline:
                    // deferred, row stays exactly as it
                    // was, owner keeps running.
                    return ManualPickResult(
                        emptyList(),
                        ManualPickState.DEADLINE_DEFERRED,
                        "Still loading that server — " +
                            "tap again in a moment",
                        slotId
                    )
                }
            } catch (e: CancellationException) {
                if (!kotlinx.coroutines
                        .currentCoroutineContext().isActive
                ) {
                    throw e
                }
                // The owning road cancelled it (grace /
                // deadline / same-host 429): fall
                // through to an own extraction, unless
                // the breaker now says plainly to wait.
                val wait = SourceRateGate
                    .manualBreakerRemainingSeconds(
                        pending.source
                    )
                if (wait > 0) {
                    return ManualPickResult(
                        emptyList(),
                        ManualPickState.RATE_LIMITED,
                        "Rate-limited — wait about " +
                            "$wait seconds and tap again",
                        slotId
                    )
                }
                sharedOutcome = null
            }
        }
        val outcome: HosterOutcome = if (
            sharedOutcome != null
        ) {
            taken = peeked
            noteManualPickRecord(
                sourceId, episodeUrl, pending, peeked
            )
            pending.removeHosters(listOf(peeked))
            sharedOutcome
        } else {
            // Drain PAUSES for the hand pick (serial:
            // hand pick first, drain resumes after).
            drainWasActive = pending.draining.get()
            pending.drainJob?.let { job ->
                job.cancel()
                withTimeoutOrNull(
                    StreamWalkPolicy.PENDING_DRAIN_JOIN_MS
                ) { job.join() }
            }
            val ownBudgetMs = StreamWalkPolicy
                .manualPendingOwnBudgetMs(
                    System.currentTimeMillis() -
                        pickStartedAtMs
                )
            if (ownBudgetMs <= 0L) {
                // No honest try left inside this tap's
                // total: deferred, slot untouched.
                resumeDrain()
                return ManualPickResult(
                    emptyList(),
                    ManualPickState.DEADLINE_DEFERRED,
                    "Not tried in time — tap to load",
                    slotId
                )
            }
            val ownOutcome = try {
                SourceRateGate.run(
                    pending.source, manual = true,
                    road = SourceRateGate.Road.STREAM,
                    clearOnSuccess = false,
                    sideEffectGuard = { live() }
                ) {
                    val hoster = pending
                        .removeBySlot(hosterName)
                        ?: pending.removeByName(hosterName)
                        ?: return@run null
                    taken = hoster
                    noteManualPickRecord(
                        sourceId, episodeUrl, pending, hoster
                    )
                    // Register the pick's own extraction
                    // (deadline included) so the walk /
                    // drain / a second pick joins it
                    // instead of duplicating it.
                    val (deferred, owned, joinDeadline) =
                        synchronized(inFlightExtractions) {
                            val racing = activeExtraction(
                                sourceId, episodeUrl, hoster
                            )
                            if (racing != null) {
                                Triple(
                                    racing.deferred, false,
                                    racing.deadlineAtMs
                                )
                            } else {
                                val created =
                                    fillScope.async(
                                        Dispatchers.IO
                                    ) {
                                        fetchHosterGuarded(
                                            pending.source,
                                            hoster,
                                            ownBudgetMs,
                                            expandAuto = true,
                                            manual = true,
                                            resolveAllVariants =
                                                false,
                                            representativeOnly =
                                                true
                                        )
                                    }
                                registerExtraction(
                                    sourceId, episodeUrl,
                                    hoster, created,
                                    System
                                        .currentTimeMillis() +
                                        ownBudgetMs
                                )
                                Triple(created, true, 0L)
                            }
                        }
                    try {
                        if (owned) {
                            deferred.await()
                        } else {
                            val waitMs = joinDeadline +
                                1_000L - System
                                    .currentTimeMillis()
                            withTimeoutOrNull(
                                waitMs.coerceAtLeast(1L)
                            ) { deferred.await() }
                                ?: throw ManualJoinDeferredException()
                        }
                    } catch (e: CancellationException) {
                        if (owned) deferred.cancel()
                        throw e
                    }
                }
            } catch (e: CancellationException) {
                taken?.let { pending.restoreFront(it) }
                throw e
            } catch (e: ManualJoinDeferredException) {
                taken?.let { pending.restoreFront(it) }
                publishPendingServers(key)
                resumeDrain()
                return ManualPickResult(
                    emptyList(),
                    ManualPickState.DEADLINE_DEFERRED,
                    "Still loading that server — " +
                        "tap again in a moment",
                    slotId
                )
            } catch (t: Throwable) {
                taken?.let { pending.restoreFront(it) }
                if (t is SourceRateLimitedException ||
                    SourceRateGate.isRateLimited(t)
                ) {
                    publishPendingServers(key)
                    return ManualPickResult(
                        emptyList(),
                        ManualPickState.RATE_LIMITED,
                        plainReason(t),
                        slotId
                    )
                }
                throw t
            }
            if (ownOutcome == null) {
                resumeDrain()
                return ManualPickResult(
                    emptyList(), ManualPickState.STALE,
                    "That server list changed — " +
                        "reopen Quality",
                    slotId
                )
            }
            ownOutcome
        }
        val hoster = taken!!
        noteWalkEvent(
            pending.source, hoster, "manual-pick",
            budgetMs = StreamWalkPolicy.MANUAL_PENDING_MS,
            outcome = if (outcome.videos.isNotEmpty()) {
                "ok ${outcome.videos.size} videos audio=" +
                    outcome.videos.sumOf {
                        it.audioTracks.size
                    } + " subs=" +
                    outcome.videos.sumOf {
                        it.subtitleTracks.size
                    }
            } else {
                outcome.errors.firstOrNull()
                    ?.let { plainReason(it) }
                    ?: "no videos"
            }
        )
        val state = when {
            outcome.videos.isNotEmpty() ->
                ManualPickState.PLAYABLE
            outcome.errors.any {
                SourceRateGate.isRateLimited(it)
            } -> ManualPickState.RATE_LIMITED
            outcome.deadlineDeferred ->
                ManualPickState.DEADLINE_DEFERRED
            isAbandonRefusalOutcome(outcome.errors) ->
                ManualPickState.NOT_TRIED
            else -> ManualPickState.FAILED
        }
        val reason = when (state) {
            ManualPickState.PLAYABLE -> ""
            ManualPickState.RATE_LIMITED -> {
                val wait = SourceRateGate
                    .manualBreakerRemainingSeconds(
                        pending.source
                    )
                if (wait > 0) {
                    "Rate-limited — wait about " +
                        "$wait seconds and tap again"
                } else {
                    "Rate-limited — wait a bit " +
                        "and tap again"
                }
            }
            ManualPickState.DEADLINE_DEFERRED ->
                "Not tried in time — tap to load"
            ManualPickState.NOT_TRIED ->
                "Not tried yet — tap to load"
            ManualPickState.FAILED ->
                outcome.dropped.firstOrNull()?.reason
                    ?: outcome.errors.firstOrNull()
                        ?.let { plainReason(it) }
                    ?: "That server didn't answer"
            ManualPickState.STALE ->
                "That server list changed — reopen Quality"
        }
        when (state) {
            ManualPickState.PLAYABLE -> {
                hoster.status = Hoster.State.READY
                SourceRateGate.noteStreamSuccess(
                    pending.source
                ) { live() }
            }
            ManualPickState.FAILED -> {
                hoster.status = Hoster.State.ERROR
                pending.markFailed(
                    hoster,
                    outcome.dropped.firstOrNull()?.verdict
                        ?: StreamWalkPolicy
                            .classifyFailedServer(
                                outcome.errors
                                    .firstOrNull()
                                    ?.stackTraceToString()
                                    .orEmpty()
                            )
                )
                SourceRateGate.notePossibleRateLimit(
                    pending.source, outcome.errors,
                    manualOrigin = true
                ) { live() }
                val pickDoor = unlockDoorCandidate(
                    hoster, outcome.errors,
                    outcome.dropped.map { it.detail }
                )
                if (live() && pickDoor != null) {
                    val facts = doorFactsOf(hoster)
                    SourceWebUnlock.noteVideoServerDoor(
                        pending.source,
                        pending.episode.episode_number
                            .toInt(),
                        evidence = null,
                        rateLimited = false,
                        mediaId = mediaId,
                        episodeUrl = pending.episode.url,
                        hosterType = facts.first,
                        hosterLanguage = facts.second,
                        resolution = facts.third,
                        targetUrl = pickDoor.second,
                        hostOverride = pickDoor.first
                    )
                }
            }
            ManualPickState.RATE_LIMITED -> {
                pending.restoreFront(hoster)
                SourceRateGate.notePossibleRateLimit(
                    pending.source, outcome.errors,
                    manualOrigin = true
                ) { live() }
            }
            ManualPickState.DEADLINE_DEFERRED,
            ManualPickState.NOT_TRIED -> {
                // Restore pending, no park, no door:
                // not a dead server.
                pending.restoreFront(hoster)
            }
            ManualPickState.STALE -> Unit
        }
        val rewritten = if (
            state != ManualPickState.PLAYABLE
        ) {
            emptyList()
        } else {
            LocalProxyServers.startAndRewrite(
                createServer = {
                    (pending.source as? AnimeHttpSource)
                        ?.createHttpServer()
                },
                videos = outcome.videos
            )
        }
        // Only FAILED parks dropped (1.23.25); a
        // playable pick parks its videos alone.
        if (live() && (state ==
                ManualPickState.PLAYABLE ||
                state == ManualPickState.FAILED)
        ) {
            parkLate(
                key, pending.source, pending.episode,
                HosterOutcome(
                    outcome.hosterName, rewritten,
                    if (state == ManualPickState.FAILED) {
                        outcome.dropped
                    } else {
                        emptyList()
                    },
                    outcome.errors,
                    displayName = outcome.displayName,
                    identity = outcome.identity,
                    deadlineDeferred =
                        outcome.deadlineDeferred
                )
            )
        }
        rewritten.zip(outcome.videos).forEach {
            (video, original) ->
            registerHosterIdentity(video, outcome.identity)
            masterPinFor(original)?.let {
                registerMasterPin(video, it)
            }
        }
        val deferredLeft = outcome.deferredVariants &&
            state == ManualPickState.PLAYABLE
        if (deferredLeft) {
            pending.deferredOnlyKeys += hosterKey(hoster)
            pending.restoreFront(hoster)
        }
        publishPendingServers(key)
        if (state != ManualPickState.RATE_LIMITED) {
            resumeDrain(deferredLeft)
        } else if (pending.isEmpty()) {
            pendingByKey.remove(key, pending)
            publishPendingServers(key)
        }
        return ManualPickResult(
            rewritten, state, reason, slotId
        )
    }

    /**
     * The player converted a PLAYABLE pick's videos
     * and got ZERO usable links (1.23.25): that exact
     * slot is marked failed with [reason] as its
     * verdict, its parked copy is withdrawn, and a
     * dropped row parks so Quality names it honestly
     * instead of leaving a working-looking row that
     * cannot play. Returns false when the slot is no
     * longer known (stale list) — nothing is guessed.
     */
    fun noteManualPickUnusable(
        sourceId: Long,
        episodeUrl: String,
        slotId: String,
        reason: String
    ): Boolean {
        val key = "$sourceId|$episodeUrl"
        val record = lastManualPicks["$key|$slotId"]
        val live = livePending(key)
        val pending = when {
            live != null -> live
            record != null &&
                System.currentTimeMillis() - record.atMs <=
                PENDING_TTL_MS -> {
                pendingByKey.putIfAbsent(
                    key, record.pending
                )
                livePending(key) ?: record.pending
            }
            else -> return false
        }
        val hoster = pending.peekBySlot(slotId)
            ?: record?.hoster?.takeIf {
                hosterKey(it) == slotId &&
                    (live == null ||
                        live === record?.pending)
            }
            ?: return false
        hoster.status = Hoster.State.ERROR
        pending.deferredOnlyKeys.remove(slotId)
        val plain = reason.ifBlank {
            "That server's link couldn't be used"
        }
        pending.markFailed(
            hoster,
            StreamWalkPolicy.FailedServerVerdict(
                StreamWalkPolicy.ServerFault.OURS,
                plain.take(60),
                retryable = true
            )
        )
        // Withdraw this slot's parked playable copy:
        // conversion already proved it unusable.
        val identityKey = hosterIdentityOf(hoster).key
        lateByKey.computeIfPresent(key) { _, parked ->
            val kept = parked.videos.zip(parked.identities)
                .filter { it.second.key != identityKey }
            Parked(
                kept.map { it.first },
                parked.dropped,
                parked.atMs,
                kept.map { it.second }
            )
        }
        parkLate(
            key, pending.source, pending.episode,
            HosterOutcome(
                hoster.hosterName, emptyList(),
                listOf(
                    DroppedHoster(
                        hosterName = hoster.hosterName,
                        detail = plain,
                        displayName =
                            hosterDisplayName(hoster),
                        plainReason = plain,
                        verdict = StreamWalkPolicy
                            .FailedServerVerdict(
                                StreamWalkPolicy
                                    .ServerFault.OURS,
                                plain.take(60),
                                retryable = true
                            ),
                        slotId = hosterKey(hoster)
                    )
                ),
                listOf(IllegalStateException(plain)),
                displayName = hosterDisplayName(hoster),
                identity = hosterIdentityOf(hoster)
            )
        )
        publishPendingServers(key)
        return true
    }

    /**
     * Extract exactly the NEXT pending server, serially —
     * the self-test's walk past a dead link (one server,
     * one language at a time, short budget, stop at the
     * first playable stream). Returns that server's videos
     * (empty when it failed — the caller may ask for the
     * next), or null when no pending server remains. The
     * answer also parks/publishes like a Quality drain, so
     * a coincidentally playing episode gains it too.
     */
    suspend fun fetchNextPending(
        source: AnimeCatalogueSource,
        episode: SEpisode,
        budgetMs: Long = 12_000L,
        manual: Boolean = false
    ): List<Video>? {
        val key = droppedKey(source, episode)
        val pending = livePending(key) ?: return null
        // The self-test road respects the stream breaker
        // BEFORE popping a server (background lane: the
        // full cooldown binds, the manual first try is
        // never consumed here), and notes a real 429 it
        // meets as a background-origin strike.
        SourceRateGate.breakerRemainingSeconds(source)
            .takeIf { it > 0 }
            ?.let {
                throw SourceRateLimitedException(
                    it, statedBySite = false
                )
            }
        val epoch = resolveEpochs.current(key)
        fun live(): Boolean =
            epoch == 0L || epochLive(key, epoch)
        // Source-stated ERROR: the auto road never
        // extracts it (1.23.25) — mark it failed and
        // let the caller ask for the next server. A
        // hand tap may still retry it.
        pending.snapshot().firstOrNull()
            ?.takeIf { it.status == Hoster.State.ERROR }
            ?.let { errorHoster ->
                pending.pop()
                pending.markFailed(
                    errorHoster,
                    StreamWalkPolicy.FailedServerVerdict(
                        StreamWalkPolicy.ServerFault.SERVER,
                        "Server reported an error",
                        retryable = true
                    )
                )
                publishPendingServers(key)
                return emptyList()
            }
        // Restore-on-cancel (1.22.46 P1-D): pop is
        // not consumption until an outcome exists.
        var taken: Hoster? = null
        val outcome = try {
            // Self-test road: background lane always —
            // never consumes the manual first try.
            SourceRateGate.run(
                source, manual = false,
                road = SourceRateGate.Road.STREAM,
                clearOnSuccess = false,
                sideEffectGuard = { live() }
            ) {
                val hoster = pending.pop()
                    ?: return@run null
                taken = hoster
                // Join-or-create (gate P1-5): never a
                // second extraction of one identity.
                val (deferred, owned) =
                    synchronized(inFlightExtractions) {
                        val joined = activeExtraction(
                            source.id, episode.url, hoster
                        )
                        if (joined != null) {
                            joined.deferred to false
                        } else {
                            val created = fillScope.async(
                                Dispatchers.IO
                            ) {
                                fetchHosterGuarded(
                                    source, hoster, budgetMs,
                                    manual = false
                                )
                            }
                            registerExtraction(
                                source.id, episode.url,
                                hoster, created,
                                System.currentTimeMillis() +
                                    budgetMs
                            )
                            created to true
                        }
                    }
                try {
                    deferred.await()
                } catch (e: CancellationException) {
                    if (owned) deferred.cancel()
                    throw e
                }
            }
        } catch (t: Throwable) {
            taken?.let { pending.restoreFront(it) }
            throw t
        } ?: run {
            // Untried empty != nothing retained:
            // failed-retryable servers stay.
            if (pending.isEmpty()) {
                pendingByKey.remove(key, pending)
                publishPendingServers(key)
            }
            return null
        }
        if (outcome.videos.isEmpty()) {
            if (isAbandonRefusalOutcome(outcome.errors)) {
                taken?.let { pending.restoreFront(it) }
            } else {
                // Self-test road keeps markFailed even
                // for a deadline-deferred outcome: it
                // asked for exactly this server and
                // moves on to the next.
                taken?.let {
                    pending.markFailed(
                        it,
                        outcome.dropped
                            .firstOrNull()?.verdict
                    )
                }
            }
            // Self-test road: background-origin strike,
            // never blocks the first manual Play.
            SourceRateGate.notePossibleRateLimit(
                source, outcome.errors,
                manualOrigin = false
            ) { live() }
        } else {
            // Success beside a 429 video never strikes.
            SourceRateGate.noteStreamSuccess(source) { live() }
        }
        val rewritten = if (outcome.videos.isEmpty()) {
            outcome.videos
        } else {
            LocalProxyServers.startAndRewrite(
                createServer = {
                    (source as? AnimeHttpSource)?.createHttpServer()
                },
                videos = outcome.videos
            )
        }
        if (live()) {
            parkLate(
                key, source, episode,
                HosterOutcome(
                    outcome.hosterName, rewritten,
                    outcome.dropped, outcome.errors,
                    displayName = outcome.displayName,
                    identity = outcome.identity
                )
            )
        }
        rewritten.zip(outcome.videos).forEach {
            (video, original) ->
            registerHosterIdentity(video, outcome.identity)
            masterPinFor(original)?.let { pin ->
                registerMasterPin(video, pin)
            }
        }
        publishPendingServers(key)
        if (pending.isEmpty()) {
            pendingByKey.remove(key, pending)
            publishPendingServers(key)
        }
        return rewritten
    }

    /**
     * Resolve an episode to playable videos — bounded
     * parallel server extraction. Servers launch in
     * stable order under tier caps (manual weak 2 /
     * strong 3 / powerful 4, per-root weak 2 /
     * strong 2 / powerful 3; source-root generic/
     * same-family distinct lanes, external family
     * serial, opaque AnimeX ids unchanged); the
     * first playable answer stops launching and
     * playback starts, in-flight successes collect
     * briefly, and the rest wait pending
     * ([PendingHosters], published live for the
     * Quality/Server tab) until Quality drain
     * ([fetchRemaining] merges them live, rounds
     * until empty) or a hand pick. A failed server
     * stays named + tappable with a plain reason;
     * timeout/abandon-refusal never poison siblings.
     * Only when every tried server failed (or the
     * deadline cut the walk) does this throw
     * [AllHostersFailedException] naming each tried
     * server and its plain reason.
     */
    suspend fun videos(
        source: AnimeCatalogueSource,
        episode: SEpisode,
        manual: Boolean = true,
        // Extended budget without manual gate treatment:
        // the self-test (background, yields) still owes a
        // proven-slow hoster its full floor before judging.
        extendedBudget: Boolean = manual,
        // What the viewer prefers, when the caller knows
        // (Settings sub-type / intent language): that
        // server is tried first in the serial walk.
        preferredType: String? = null,
        preferredLanguage: String? = null,
        // Patch B: the viewer's chosen server for this
        // show (per-show playback intent) leads the
        // extraction walk on an exact whole-name match.
        // The Sub/Dub type gate still wins — a chosen
        // server on the other side is never promoted
        // across it and stays pending for a manual
        // Quality pick, which never consults this.
        preferredServer: String? = null,
        // Self-test probe: a short total budget for the
        // first walk; untried servers stay pending for
        // fetchNextPending's one-at-a-time continuation.
        probeBudgetMs: Long? = null,
        // Auto-failover type gate (1.22.46): when true
        // and every hoster states the other Sub/Dub
        // side, extraction is skipped BEFORE any
        // server is tried (hoster-name evidence, not
        // only extracted video titles). Manual
        // exclusive picks pass false — hand pick
        // always works.
        autoTypeGate: Boolean = false,
        // Unlock-door road (reviewer P1): ONLY the
        // player's own play/switch roads record a
        // video-server door. Downloads (manual=true
        // for the rate gate) and the source self-test
        // pass false — their failure must never surface
        // as a door in whatever episode is playing.
        recordDoor: Boolean = false,
        // Show identity carried into the door so the
        // player adopts only its own show's door.
        doorMediaId: Int? = null
    ): List<Video> {
        // Play-attempt record: a manual resolve is the
        // tap leg when the player did not begin one;
        // background/prefetch never overwrite the
        // viewer's attempt.
        if (manual && probeBudgetMs == null) {
            Diagnostics.beginAttempt()
        }
        // Resolve epoch (1.22.46 P1-E): this resolve
        // supersedes any earlier one for the same
        // source+episode; abandonment supersedes
        // this one. Late side-effects check it.
        val epochKey = droppedKey(source, episode)
        val epoch = resolveEpochs.begin(epochKey)
        fun live(): Boolean = epochLive(epochKey, epoch)
        // Manual by default (the viewer's Play tap goes
        // straight through); prefetch, the self-test and
        // downloads pass manual = false and yield.
        // Lane isolation: the self-test probe road rides
        // the background lane even when viewer-tapped —
        // it never consumes the first manual try and
        // never starves manual foreground headroom.
        return bounded(
            manual && probeBudgetMs == null,
            // Budgets fit: manual walk total 60s <
            // bridge 63s < player attempt 64s; background
            // walk 24s < bridge 27s < player 28s; the
            // self-test probe keeps its own short budget
            // plus merge room on either road.
            manualMs = probeBudgetMs?.plus(3_000L)
                ?: StreamWalkPolicy.BRIDGE_MANUAL_MS,
            backgroundMs = probeBudgetMs?.plus(3_000L)
                ?: StreamWalkPolicy.BRIDGE_BACKGROUND_MS,
            sourceId = source.id,
            onAbandon = { resolveEpochs.invalidate(epochKey) },
            countInCap = false
        ) {
        try {
        // Stage words only when this road is actually
        // blocked: a background strike does not block
        // the first manual Play, so no rate-limited
        // line is shown for it.
        (if (manual && probeBudgetMs == null) {
            SourceRateGate.manualBreakerRemainingSeconds(source)
        } else {
            SourceRateGate.breakerRemainingSeconds(source)
        }).takeIf { it > 0 }
            ?.let {
                setResolveStage(
                    StreamWalkPolicy.stageRateLimited(it),
                    manual
                )
            }
        SourceRateGate.run(
            source, manual && probeBudgetMs == null,
            road = SourceRateGate.Road.STREAM,
            // Breaker clear is explicit below, only
            // on a playable answer from a live epoch
            // (an empty result must not clear it, and
            // a superseded child must not either).
            clearOnSuccess = false,
            sideEffectGuard = { live() }
        ) {
            val result = withContext(Dispatchers.IO) {
                videosOnIo(
                    source, episode, manual, extendedBudget,
                    preferredType, preferredLanguage,
                    probeBudgetMs, epochKey, epoch,
                    autoTypeGate, preferredServer
                )
            }
            val key = epochKey
            // Merge anything an earlier Quality drain parked —
            // only inside its 5-minute life.
            pruneLate()
            val parked = lateByKey.remove(key)
                ?.takeIf {
                    System.currentTimeMillis() - it.atMs <= LATE_TTL_MS
                }
            val late = parked?.videos.orEmpty()
            val lateDropped = parked?.dropped.orEmpty()
            // Identity-aware merge (gate P1-3): walk
            // videos and parked answers carry aligned
            // identities; distinct is by identity key,
            // so JP/EN sharing URL/title/tracks both
            // reach the player. The aligned identity
            // list rides through the preferred sort.
            val mergedPairs = run {
                val seen = mutableSetOf<String>()
                (result.videos.zip(
                    result.identities +
                        List(
                            (result.videos.size -
                                result.identities.size)
                                .coerceAtLeast(0)
                        ) { HosterIdentity() }
                ) + late.zip(
                    parked?.identities.orEmpty() +
                        List(
                            (late.size -
                                (parked?.identities
                                    ?.size ?: 0))
                                .coerceAtLeast(0)
                        ) { HosterIdentity() }
                ))
                    .filter { (video, identity) ->
                        seen.add(
                            videoIdentityKey(video, identity)
                        )
                    }
                    // Source order is the truth (1.22.34
                    // fast restore): only the source's
                    // own preferred flag leads;
                    // resolution must not reorder what
                    // the source handed out. Preferred
                    // type/language is a tie-break among
                    // these EXTRACTED videos in the
                    // player, never a reason to extract
                    // a later server first.
                    .sortedWith(
                        compareByDescending<
                            Pair<Video, HosterIdentity>> {
                            it.first.preferred
                        }
                    )
            }
            val allVideos = mergedPairs.map { it.first }
            val allIdentities =
                mergedPairs.map { it.second }
            val allDropped = (result.dropped + lateDropped)
                .distinctBy { droppedHosterDedupeKey(it) }
            // Second-domain Unlock door: a stream failure
            // whose evidence carries a valid marker host
            // (and is not a 429) records a non-blocking
            // "Unlock video server" door for the player.
            // This is the one choke point every player
            // play/switch road resolves through, so the
            // door survives the domain short-circuit and
            // the failover to the next source that follow
            // — neither is changed by recording it. A
            // dropped server beside a playing one counts
            // too. Player roads only ([recordDoor]:
            // downloads/self-test/prefetch never surface
            // a door), epoch-guarded like every other
            // side effect here. The 429 judgement is
            // computed ONCE over the whole failure and
            // gates BOTH roads in: the dropped-server
            // fallback must not record the door the
            // rate-limited failure just refused
            // (reviewer P1).
            if (recordDoor && live() && !result.typeSkip) {
                val episodeNumber =
                    episode.episode_number.toInt()
                val failure = result.failure
                val failureEvidence = failure?.let {
                    UnlockHostMarker.evidenceOf(it)
                }
                val rateLimited = failure != null &&
                    SourceRateGate.isRateLimited(failure)
                val evidence = UnlockHostMarker.doorEvidence(
                    failureEvidence = failureEvidence,
                    droppedDetails =
                        allDropped.map { it.detail },
                    rateLimited = rateLimited
                )
                if (evidence != null) {
                    // A dropped server beside a playing
                    // one (incl. a parked drain answer)
                    // names its own side in its hoster
                    // name; that stated side wins over
                    // the resolve's facts, so a Dub drain
                    // door is never rewritten as the Sub
                    // default.
                    val dropped = if (
                        evidence == failureEvidence
                    ) {
                        null
                    } else {
                        allDropped.firstOrNull {
                            it.detail == evidence
                        }
                    }
                    val droppedType = dropped?.let {
                        StreamWalkPolicy.statedType(
                            it.hosterName
                        )
                    }.orEmpty()
                    SourceWebUnlock.noteVideoServerDoor(
                        source, episodeNumber, evidence,
                        rateLimited = false,
                        mediaId = doorMediaId,
                        episodeUrl = episode.url,
                        hosterType = droppedType.ifBlank {
                            result.doorHosterType
                        },
                        hosterLanguage = dropped?.let {
                            languageOfText(it.hosterName)
                        } ?: result.doorHosterLanguage,
                        resolution = dropped?.let {
                            Regex(
                                """(\d{3,4})\s*p\b""",
                                RegexOption.IGNORE_CASE
                            ).find(it.hosterName)
                                ?.groupValues?.get(1)
                                ?.toIntOrNull()
                        } ?: result.doorResolution,
                        // Exact failing page when the walk
                        // validated one onto this door's
                        // host (re-validated in the note;
                        // an off-host target is dropped).
                        targetUrl = result.doorTargetUrl
                    )
                } else if (!rateLimited &&
                    result.doorHost != null
                ) {
                    // Host-synthesised door: no marker
                    // was emitted, but a tried hoster
                    // failed on challenge evidence and
                    // its exact embed/file URL names the
                    // video-server page where the check
                    // stands. 429 earns nothing (judged
                    // in the candidate and above).
                    SourceWebUnlock.noteVideoServerDoor(
                        source, episodeNumber,
                        evidence = null,
                        rateLimited = false,
                        mediaId = doorMediaId,
                        episodeUrl = episode.url,
                        hosterType = result.doorHosterType,
                        hosterLanguage =
                            result.doorHosterLanguage,
                        resolution = result.doorResolution,
                        targetUrl = result.doorTargetUrl,
                        hostOverride = result.doorHost
                    )
                } else if (!rateLimited &&
                    UnlockHostMarker.isSessionGateEvidence(
                        listOfNotNull(failureEvidence)
                            .plus(allDropped.map { it.detail })
                            .joinToString("\n")
                    )
                ) {
                    // Watch-session door (1.22.53 Patch
                    // 2, automatic recovery): the
                    // extension says its servers need a
                    // session earned in a WebView on the
                    // site (AniChan shape). That failure
                    // earned no door before — the viewer
                    // hunted Source Settings by hand.
                    // Now the exact door stands in the
                    // player: episode page on the
                    // EFFECTIVE domain (main/mirror/
                    // clone), session earned there,
                    // same episode retried after. 429
                    // earns nothing (judged above and in
                    // the classifier); recording opens
                    // nothing by itself, so no loop.
                    val declared = runCatching {
                        (source as? AnimeHttpSource)
                            ?.getHomeUrl()
                    }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: runCatching {
                            (source as? AnimeHttpSource)
                                ?.baseUrl
                        }.getOrNull()
                    val effective = SourceDomain
                        .effectiveBase(source.id, declared)
                    val sessionTarget = UnlockHostMarker
                        .sessionDoorTarget(
                            effective, episode.url
                        )
                    if (sessionTarget != null) {
                        SourceWebUnlock.noteVideoServerDoor(
                            source, episodeNumber,
                            evidence = null,
                            rateLimited = false,
                            mediaId = doorMediaId,
                            episodeUrl = episode.url,
                            hosterType = result.doorHosterType,
                            hosterLanguage =
                                result.doorHosterLanguage,
                            resolution = result.doorResolution,
                            targetUrl = sessionTarget.second,
                            hostOverride = sessionTarget.first,
                            sessionDoor = true
                        )
                    }
                }
            }
            // Record BEFORE any throw, so the all-failed path's
            // caller can still name every hoster that died.
            // Epoch-guarded (1.22.46): a superseded
            // child's dropped/returned/health writes
            // never overwrite the newer resolve's.
            if (!live()) {
                // fall through to throw/return below
                // with no side-effects applied
            } else if (allDropped.isNotEmpty()) {
                // Cap: callers that never consume (downloads,
                // self-test) must not grow this without bound.
                if (droppedByKey.size > 32) droppedByKey.clear()
                droppedByKey[key] = allDropped
            } else {
                droppedByKey.remove(key)
            }
            if (allVideos.isEmpty()) {
                // Stream health separate from catalog
                // (1.22.44): extraction failing marks the
                // stream road, never the catalog verdict.
                // A type-gate skip is not a stream
                // failure, and a superseded epoch marks
                // nothing (1.22.46).
                if (live() && !result.typeSkip) {
                    SourceHealth.markStreamFailing(
                        source.id,
                        result.failure?.let { plainReason(it) }
                            ?: "no playable videos"
                    )
                }
                result.failure?.let { throw it }
                throw IllegalStateException(
                    "This source gave no playable videos for this episode"
                )
            }
            // Local proxy (HttpServer contract): a source that
            // emitted PLACEHOLDER_URL video/subtitle/audio URLs
            // gets its createHttpServer() started here — the one
            // choke point every road (player, prefetch,
            // downloads, self-test) resolves through — and the
            // placeholder rewritten to the live server URL.
            // No placeholder (every direct-URL source) or no
            // server offered: the list passes through unchanged.
            // The lease lives until the caller releases it by
            // URL (player dispose / source switch / prefetch
            // overwrite; downloads keep theirs — see
            // LocalProxyServers).
            val rewritten = LocalProxyServers.startAndRewrite(
                createServer = {
                    (source as? AnimeHttpSource)?.createHttpServer()
                },
                videos = allVideos
            )
            // Hoster identity registration (1.23.18 +
            // gate P1-3): the aligned identity of each
            // merged video registers on its rewritten
            // instance directly — no dedupe-keyed map
            // in between for JP/EN sharing URL/title/
            // tracks to overwrite each other in.
            rewritten.zip(allIdentities)
                .forEach { (video, identity) ->
                    registerHosterIdentity(video, identity)
                }
            // Master+pin facts ride rewritten copies.
            rewritten.zip(allVideos).forEach {
                (video, original) ->
                masterPinFor(original)?.let { pin ->
                    registerMasterPin(video, pin)
                }
            }
            // What this resolve handed out, by identity
            // key: a hoster landing a breath later must
            // not park/publish a copy of it as if it
            // were new (reviewer P1), while the other
            // language at the same URL still may.
            if (live()) {
                returnedByKey[key] =
                    rewritten.zip(allIdentities)
                        .map { (video, identity) ->
                            videoIdentityKey(video, identity)
                        }
                        .toSet() to
                        System.currentTimeMillis()
                // Playable answer from the live epoch
                // clears the stream breaker (explicit,
                // epoch-guarded).
                SourceRateGate.noteStreamSuccess(source) {
                    live()
                }
                SourceHealth.markStreamReady(source.id)
                // Pending servers drain automatically
                // behind playback (1.22.54), serial and
                // bounded, same-side first — Quality is
                // complete without waiting in the panel.
                // Other episodes' auto drains stop: one
                // drain road at a time.
                if (recordDoor) {
                    for ((otherKey, other) in pendingByKey) {
                        if (otherKey != key) {
                            other.drainJob?.cancel()
                        }
                    }
                    fetchRemaining(
                    source.id, episode.url,
                    preferredType = preferredType,
                    preferredLanguage = preferredLanguage,
                    mediaId = doorMediaId,
                        autoDelayMs = StreamWalkPolicy
                            .DRAIN_AUTO_DELAY_MS
                    )
                }
            }
            rewritten
        }
        } finally {
            // Stage cleared at resolve end (owner only).
            clearResolveStage(manual)
        }
        }
    }

    private class VideosResult(
        val videos: List<Video>,
        val dropped: List<DroppedHoster>,
        val failure: Throwable?,
        // Auto type-gate skip: not a stream failure.
        val typeSkip: Boolean = false,
        // The marker-carrying hoster's stated type /
        // language / resolution (reviewer P1): carried
        // into the Unlock door so the post-unlock retry
        // asks for the same side/quality that failed,
        // never the viewer's Sub default for a Dub door.
        val doorHosterType: String = "",
        val doorHosterLanguage: String = "",
        val doorResolution: Int? = null,
        // Unlock door candidate from the walk itself:
        // marker host, or host-synthesised from the
        // failed hoster's exact embed/file URL on
        // challenge evidence, plus that exact target
        // page when one validated. Null = no door.
        val doorHost: String? = null,
        val doorTargetUrl: String? = null,
        // Hoster identity aligned with [videos] (1.23.18):
        // the flatMap must not drop which server each
        // video came from.
        val identities: List<HosterIdentity> = emptyList()
    )

    private class HosterOutcome(
        val hosterName: String,
        val videos: List<Video>,
        val dropped: List<DroppedHoster>,
        val errors: List<Throwable>,
        // Plain label (language included) of this
        // hoster, threaded to its late arrival so a
        // success removes only its own dropped row.
        val displayName: String = "",
        // Play road resolved the preferred/representative
        // videos only; variants with no usable stated
        // address defer to the Quality drain (1.23.16,
        // row 635), so the walk keeps this hoster
        // pending for that drain.
        val deferredVariants: Boolean = false,
        // Typed hoster identity (1.23.18): threaded to
        // every video this outcome carries.
        val identity: HosterIdentity = HosterIdentity(),
        // Candidate deadline cut the resolve loop
        // (1.23.25): stated links rode, the rest was
        // NOT tried in time. Even with empty videos
        // this is pending/tappable, never failed, and
        // its dropped row is suppressed (the timeout
        // error rides [errors] for Diagnostics only).
        val deadlineDeferred: Boolean = false
    )

    /** Crude type read of a server/video name — ordering
     *  only; the player's own parse stays the display
     *  truth. */
    private fun typeOfText(text: String): String =
        StreamWalkPolicy.statedType(text)

    // Hoster-name type wins; mixed carried titles
    // read unstated (1.22.46, policy statedTypeOf).
    private fun statedTypeOf(hoster: Hoster): String =
        StreamWalkPolicy.statedTypeOf(
            hoster.hosterName,
            hoster.videoList.orEmpty().map { it.videoTitle },
            hoster.internalData,
            hoster.memo.toString()
        )

    /** Stated type / language / resolution of one
     *  hoster, from its name and carried titles — the
     *  facts an Unlock door remembers for its retry.
     *  Unstated stays unstated; nothing is invented. */
    private fun doorFactsOf(
        hoster: Hoster
    ): Triple<String, String, Int?> {
        val titles = hoster.videoList.orEmpty()
            .map { it.videoTitle }
        val hay = hoster.hosterName + " " +
            titles.joinToString(" ")
        val resolution = Regex(
            """(\d{3,4})\s*p\b""", RegexOption.IGNORE_CASE
        ).find(hay)?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 144..4320 }
        return Triple(
            statedTypeOf(hoster),
            languageOfText(hay).orEmpty(),
            resolution
        )
    }

    /** Unlock-video-server door candidate for one failed
     *  hoster: (host, exact target page or null), or null
     *  for no door. Marker road first — a source-emitted
     *  marker names the host, and the hoster's own URL
     *  rides as the exact target when it sits on that
     *  host. Otherwise the door is host-synthesised from
     *  the failed hoster's embed/file URL, on CHALLENGE
     *  evidence only (never a 429, a timeout, or a plain
     *  refusal — [UnlockHostMarker.synthesisedDoor]
     *  judges). A 429 anywhere in this hoster's outcome
     *  earns nothing through either road. */
    private fun unlockDoorCandidate(
        hoster: Hoster,
        errors: List<Throwable>,
        droppedDetails: List<String> = emptyList()
    ): Pair<String, String?>? {
        if (errors.any { SourceRateGate.isRateLimited(it) }) {
            return null
        }
        val evidence = (errors.map {
            UnlockHostMarker.evidenceOf(it)
        } + droppedDetails).joinToString("\n")
        val marker = UnlockHostMarker.doorHost(evidence)
        if (marker != null) {
            return marker to
                UnlockHostMarker.unlockTargetForDoor(
                    marker, hoster.hosterUrl
                )
        }
        val synth = UnlockHostMarker.synthesisedDoor(
            hoster.hosterUrl, evidence
        ) ?: return null
        return synth.host to synth.targetUrl
    }

    private fun domainKeyOf(
        source: AnimeCatalogueSource,
        hoster: Hoster
    ): String = StreamWalkPolicy.domainKey(
        source.id, hoster.hosterName, hoster.hosterUrl,
        hoster.videoList.orEmpty().map { it.videoUrl },
        hoster.videoList.orEmpty().map { it.videoTitle },
        // Generic/unnamed hosters never collapse: their
        // own URL separates them, and instance identity
        // separates blank/placeholder-URL rows. The same
        // hoster object rides walk -> pending -> drain,
        // so its key is stable for the episode.
        uniqueId = hoster.hosterUrl.trim()
            .takeIf {
                it.isNotBlank() &&
                    it != Hoster.NO_HOSTER_LIST
            }
            ?: "instance:" +
                System.identityHashCode(hoster),
        internalData = hoster.internalData,
        memoText = hoster.memo.toString()
    )

    /** Parallel-launch serial key: source-root
     *  hosters (generic/same-family on the source's
     *  own domain) get distinct identity per server
     *  and run parallel under the per-root cap;
     *  external hosters serialise by family lane;
     *  opaque AnimeX-style ids keep their domain key
     *  exactly. See StreamWalkPolicy.hostSerialKey. */
    private fun hostSerialKeyOf(
        source: AnimeCatalogueSource,
        hoster: Hoster
    ): String = StreamWalkPolicy.hostSerialKey(
        domainKeyOf(source, hoster),
        hoster.hosterUrl,
        hoster.videoList.orEmpty().map { it.videoUrl },
        hoster.hosterName,
        hoster.videoList.orEmpty().map { it.videoTitle },
        hoster.internalData,
        sourceBaseUrl = sourceBaseOf(source),
        distinctId = hosterKey(hoster)
    )

    /** This hoster sits on the source's own root
     *  (distinct embed, parallel road + hedge lane). */
    private fun isSourceRootHosterOf(
        source: AnimeCatalogueSource,
        hoster: Hoster
    ): Boolean = StreamWalkPolicy.isSourceRootHoster(
        sourceBaseOf(source),
        hoster.hosterUrl,
        hoster.videoList.orEmpty().map { it.videoUrl }
    )

    private fun errorTriples(
        errors: List<Throwable>
    ): List<Triple<String, String, Int?>> =
        errors.map { t ->
            Triple(
                t::class.simpleName.orEmpty(),
                (t.message.orEmpty() + " " +
                    (t.cause?.message.orEmpty())),
                SourceRateGate.httpCode(t)
            )
        }

    /** Walk-gate kind: timeout-only never skips
     *  distinct siblings (StreamWalkPolicy). */
    private fun failureKindOf(
        errors: List<Throwable>
    ): StreamWalkPolicy.FailureKind =
        StreamWalkPolicy.walkFailureKind(
            errorTriples(errors)
        )

    /** Whole outcome is our abandon-cap refusal:
     *  never tried — stays pending, never failed. */
    private fun isAbandonRefusalOutcome(
        errors: List<Throwable>
    ): Boolean = StreamWalkPolicy
        .isAbandonRefusalOutcome(errorTriples(errors))

    /** Drain retention: challenge/429 siblings only. */
    private fun drainRetainsOf(
        errors: List<Throwable>
    ): Boolean =
        StreamWalkPolicy.drainRetains(errorTriples(errors))

    /** First stated language by position (policy):
     *  bare ja/en codes count, list order never
     *  outranks what the server actually stated. */
    private fun languageOfText(text: String): String? =
        StreamWalkPolicy.firstStatedLanguage(text)
            .ifBlank { null }

    /**
     * Serial order: preferred/first first. A server
     * carrying a preferred video leads; then the viewer's
     * preferred type, then preferred language; non-lazy
     * ahead of lazy (the source's own "expensive" flag);
     * source order breaks every tie, so a source with no
     * stated preference (AnimeX's good flow) is walked in
     * exactly its own order.
     */
    private fun orderHosters(
        hosters: List<Hoster>,
        preferredType: String?,
        preferredLanguage: String?,
        preferredServer: String? = null,
        sourceId: Long = 0L
    ): List<Hoster> {
        // Extraction walks the SOURCE's own order, first
        // server first — the stable shape. Two narrow,
        // viewer-stated exceptions, each applied only
        // when it actually separates the list:
        //  - preferred type: when at least two hosters
        //    state DIFFERENT types, the viewer's
        //    preferred side leads (source order kept
        //    inside each type);
        //  - preferred language: when some hoster states
        //    the viewer's preferred language and some
        //    does not, the stated-language rows lead
        //    inside their type rank — the walk's budget
        //    is spent on the language the viewer asked
        //    for, not on whichever language the source
        //    listed first.
        // With neither separation, exact source order.
        val pref = preferredType?.lowercase()
            ?.takeIf {
                it in setOf("hard", "soft", "sub", "dub")
            }
        val types = hosters.map { statedTypeOf(it) }
        val typeSeparates = pref != null &&
            types.filter { it.isNotEmpty() }
                .distinct().size >= 2
        val langRanks = hosters.map {
            StreamWalkPolicy.languageRank(
                it.hosterName,
                it.videoList.orEmpty().map { v -> v.videoTitle },
                preferredLanguage
            )
        }
        val languageSeparates =
            StreamWalkPolicy.canonicalLanguage(
                preferredLanguage
            ).isNotBlank() &&
                langRanks.any { it == 0 } &&
                langRanks.any { it != 0 }
        // Patch B: the viewer's chosen server leads on
        // an exact whole-name match — but the type gate
        // wins inside chosenServerRank, so a chosen
        // server on the other Sub/Dub side is never
        // promoted across it (manual Quality pick
        // bypasses ordering entirely, never blocked).
        val chosenRanks = hosters.mapIndexed { index, hoster ->
            StreamWalkPolicy.chosenServerRank(
                hoster.hosterName, types[index],
                preferredServer, preferredType
            )
        }
        val chosenSeparates = chosenRanks.any { it == 0 } &&
            chosenRanks.any { it != 0 }
        // Step 2: extension metadata honoured — a carried
        // preferred video leads, lazy hosters go last
        // (chosen server still wins over both).
        val preferredRanks = hosters.map {
            if (it.videoList.orEmpty().any { v -> v.preferred }) 0 else 1
        }
        val lazyRanks = hosters.map { if (it.lazy) 1 else 0 }
        val metadataSeparates =
            preferredRanks.distinct().size > 1 ||
                lazyRanks.distinct().size > 1
        // Health memory (1.23.16, row 634): remembered-
        // working first, known-dead last inside the
        // viewer's type/language separations — the walk
        // stops burning its budget on dead servers first
        // (Anistream long loading). Dead stays pending/
        // tappable; a hand pick never consults this.
        val healthRanks = hosters.map {
            SourceHealth.serverHealthRank(
                sourceId, serverHealthKeyOf(it)
            )
        }
        val healthSeparates =
            healthRanks.distinct().size > 1
        // Source-selected server leads (1.23.25): the
        // extension's own selected flag is its stated
        // default — honoured after the viewer's chosen
        // server, before type/language separations.
        // The Sub/Dub gate still decides auto-try.
        val selectedRanks = hosters.map {
            if (it.selected) 0 else 1
        }
        val selectedSeparates =
            selectedRanks.distinct().size > 1
        if (!typeSeparates && !languageSeparates &&
            !chosenSeparates && !metadataSeparates &&
            !healthSeparates && !selectedSeparates
        ) {
            return hosters
        }
        return hosters.withIndex()
            .sortedWith(
                compareBy<IndexedValue<Hoster>> {
                    chosenRanks[it.index]
                }.thenBy {
                    selectedRanks[it.index]
                }.thenBy {
                    if (typeSeparates) {
                        StreamWalkPolicy.typeRank(
                            types[it.index], pref
                        )
                    } else {
                        0
                    }
                }.thenBy {
                    if (languageSeparates) {
                        langRanks[it.index]
                    } else {
                        0
                    }
                }.thenBy { preferredRanks[it.index] }
                .thenBy { lazyRanks[it.index] }
                // Health LAST (fresh-review P2): it must
                // never outrank the viewer's type /
                // language / chosen server, the
                // extension's preferred flag, or lazy.
                .thenBy { healthRanks[it.index] }
                .thenBy { it.index }
            )
            .map { it.value }
    }

    /**
     * Pending order: round-robin by kind (stated language,
     * else type), so the Quality drain and the self-test
     * reach a DIFFERENT language/type early instead of
     * walking five Hindi servers before the first English
     * one. The first pending server stays first.
     */
    private fun interleaveByKind(hosters: List<Hoster>): List<Hoster> {
        if (hosters.size < 3) return hosters
        val groups = linkedMapOf<String, ArrayDeque<Hoster>>()
        for (hoster in hosters) {
            val hay = hoster.hosterName + " " +
                hoster.videoList.orEmpty()
                    .joinToString(" ") { it.videoTitle }
            val kind = languageOfText(hay)
                ?: statedTypeOf(hoster).ifBlank { "other" }
            groups.getOrPut(kind) { ArrayDeque() } += hoster
        }
        if (groups.size < 2) return hosters
        val out = mutableListOf<Hoster>()
        var progressed = true
        while (progressed) {
            progressed = false
            for (queue in groups.values) {
                if (queue.isNotEmpty()) {
                    out += queue.removeFirst()
                    progressed = true
                }
            }
        }
        return out
    }

    private suspend fun videosOnIo(
        source: AnimeCatalogueSource,
        episode: SEpisode,
        manual: Boolean,
        extendedBudget: Boolean = manual,
        preferredType: String? = null,
        preferredLanguage: String? = null,
        probeBudgetMs: Long? = null,
        epochKey: String = "",
        epoch: Long = 0L,
        autoTypeGate: Boolean = false,
        preferredServer: String? = null
    ): VideosResult {
        fun live(): Boolean =
            epoch == 0L || epochLive(epochKey, epoch)
        val startedAt = System.currentTimeMillis()
        // Serial deadline: the walk stops at the first
        // success, so the deadline only bounds a run of
        // dead/slow servers. Manual Play gets the
        // restored room — list 12s + first 18s + later
        // 15s + later 15s inside a 60s total (48s
        // extraction walk, at least three full tries).
        // Background (prefetch) and the self-test probe
        // keep their short budgets unchanged.
        val deadlineMs = probeBudgetMs
            ?: if (manual) {
                StreamWalkPolicy.WALK_EXTENDED_MS
            } else {
                StreamWalkPolicy.WALK_BACKGROUND_MS
            }
        val clock = StreamEngine.DeadlineClock(deadlineMs, startedAt)
        fun remainingMs(): Long = clock.remainingMs()
        setResolveStage(
            StreamWalkPolicy.stageFetchingServers(source.name),
            manual
        )
        val hosterListStartedAt =
            System.currentTimeMillis()
        val hosters = try {
            abandonable(
                source.id,
                minOf(
                    StreamWalkPolicy.hosterListMs(
                        manual && probeBudgetMs == null
                    ),
                    remainingMs()
                ).coerceAtLeast(1_000L),
                "server list",
                manual = manual && probeBudgetMs == null,
                countInCap = false
            ) {
                withSourceBase(source) {
                    source.getHosterList(episode)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // No fresh server list: a previous resolve's
            // pending set must not drain as if current.
            // Epoch-guarded (1.22.46): a superseded
            // child removes/notes nothing.
            if (live()) {
                pendingByKey.remove(
                    droppedKey(source, episode)
                )
            }
            SourceRateGate.notePossibleRateLimit(
                source, listOf(t),
                // Self-test probe strikes are background
                // origin even on a viewer-tapped check:
                // they never block the first manual Play.
                manualOrigin = manual &&
                    probeBudgetMs == null
            ) { live() }
            // Catalog-leg failure: no hoster was reached,
            // so the door remembers the type this resolve
            // was asked for — the retry asks for that
            // same side, not a default (reviewer P1).
            return VideosResult(
                emptyList(), emptyList(), t,
                doorHosterType = preferredType.orEmpty()
            )
        }
        noteAttemptTiming(
            source.name, "server list",
            System.currentTimeMillis() -
                hosterListStartedAt,
            "${hosters.size} servers"
        )
        if (manual && probeBudgetMs == null) {
            Diagnostics.noteAttemptStage("list")
        }
        if (hosters.isEmpty()) {
            if (live()) {
                pendingByKey.remove(
                    droppedKey(source, episode)
                )
            }
            return VideosResult(
                emptyList(), emptyList(),
                IllegalStateException(
                    "This source gave no servers for this episode"
                )
            )
        }
        // Original indices first (1.23.25): identity
        // slots key on the extension's own list
        // position before any ordering touches it.
        noteHosterIndices(hosters)
        // Extension's own sortHosters first (source fact),
        // then the viewer's narrow separations.
        val sourceOrdered = (source as? AnimeHttpSource)
            ?.let { runCatching { it.sortedHosters(hosters) }.getOrNull() }
            ?.takeIf { it.size == hosters.size }
            ?: hosters
        // Sorted copies (if the extension made any)
        // take their sorted position; originals keep
        // the index registered above.
        noteHosterIndices(sourceOrdered)
        // Hoster objects ride EXACTLY as the extension
        // gave them (opaque-ID guard above): ordering,
        // pending and drain all carry the original
        // address; normalization happens only at fetch
        // doors and for relative-link context.
        val ordered = orderHosters(
            sourceOrdered, preferredType,
            preferredLanguage, preferredServer,
            sourceId = source.id
        )
        // Pending published DURING the walk (1.23.18):
        // Quality opened mid-walk already names every
        // server, tappable with a fresh 18s manual
        // budget, deduped by hoster key. Answered
        // servers leave the set at walk end below.
        // Manual road only — background/prefetch/probe
        // never publish into the player's Quality.
        // Source-stated ERROR servers publish as
        // FAILED rows from the start (1.23.25); the
        // rest publish pending. A hand tap may still
        // retry an ERROR server.
        fun storeOrderedPending() {
            val errorHosters = ordered.filter {
                it.status == Hoster.State.ERROR
            }
            storePending(
                source, episode,
                ordered.filter {
                    it.status != Hoster.State.ERROR
                },
                StreamWalkPolicy.primaryTypeOf(
                    preferredType,
                    ordered.firstOrNull()
                        ?.let { statedTypeOf(it) }
                        .orEmpty()
                ),
                failed = errorHosters,
                preferredLanguage = preferredLanguage,
                failedVerdicts = errorHosters.associate {
                    hosterKey(it) to statusErrorVerdict()
                }
            )
        }
        if (manual && probeBudgetMs == null && live()) {
            storeOrderedPending()
            // Whose servers these are, published with
            // them: the Server tab can name/tap them
            // during loading, before any success
            // teaches the player its serving identity.
            noteManualPendingIdentity(source, episode)
        }
        // Pre-extraction failover type gate (1.22.46
        // P1-C): type known from HOSTER NAMES (not
        // only extracted video titles) — an auto
        // failover source stating only the other
        // Sub/Dub side is skipped before any server
        // is tried, plainly named, servers left
        // pending for a manual pick. Manual
        // exclusive picks never set autoTypeGate.
        if (autoTypeGate &&
            !StreamWalkPolicy.failoverTypeAllowed(
                preferredType,
                ordered.map { statedTypeOf(it) }
            )
        ) {
            if (live()) {
                storeOrderedPending()
            }
            val side = if (
                StreamWalkPolicy.sideOf(
                    preferredType.orEmpty()
                ) == "dub"
            ) "Sub" else "Dub"
            return VideosResult(
                emptyList(), emptyList(),
                IllegalStateException(
                    "${source.name} only has the $side " +
                        "side for this episode — not " +
                        "auto-played; pick that source " +
                        "yourself to watch it"
                ),
                typeSkip = true
            )
        }

        /** Per-server budget in the serial walk, scaled
         *  by what the deadline still holds. Manual:
         *  first 18s, later 15s (three full tries inside
         *  the 48s extraction walk). Background/probe:
         *  first 12.5s, later 11s, unchanged. One
         *  candidate at a time, serially — no fan-out. */
        fun budgetFor(index: Int, hoster: Hoster): Long {
            val foreground = manual && probeBudgetMs == null
            val cap = if (index == 0) {
                StreamWalkPolicy.firstCandidateMs(foreground)
            } else {
                StreamWalkPolicy.laterCandidateMs(foreground)
            }
            return minOf(cap, remainingMs()).coerceAtLeast(1_000L)
        }

        val outcomes = mutableListOf<HosterOutcome>()
        // Domain short-circuit + Sub/Dub non-crossing:
        // only a PROVEN domain failure (timeout/connect/
        // 403/419/429/5xx/challenge, all-proven outcome)
        // skips the rest of its root|family|language|side
        // group; a plain extraction error is an item
        // failure and the sibling server gets its try —
        // the pre-regression shape every source worked
        // under. The auto walk never crosses Sub/Dub
        // silently (manual Quality pick bypasses both
        // gates). Primary side comes from the viewer's
        // preference, not the first hoster's ordering.
        // Skipped hosters stay pending for Quality/manual
        // pick; they are named in the failure line below.
        val gate = StreamWalkPolicy.WalkGate(
            StreamWalkPolicy.primaryTypeOf(
                preferredType,
                ordered.firstOrNull()?.let { statedTypeOf(it) }
                    .orEmpty()
            )
        )
        val skipped = mutableListOf<Pair<Hoster, String>>()
        var untried: List<Hoster> = ordered
        var triedCount = 0
        val triedHosters = mutableListOf<Hoster>()
        // Step 2 guarded hedging (UNPROVEN timing, soak
        // owed): manual play only, at most 2 concurrent,
        // same Sub/Dub side, independent domain groups, no
        // recent 429. The second server starts only if the
        // first has not answered within HEDGE_DELAY_MS.
        // ANY 429 cancels the hedge and stops the walk
        // (breaker noted below, no retry, no Unlock).
        // serialFallback reverts to the old serial walk.
        // Parallel hoster extraction (AniZen behaviour
        // target, own implementation): bounded
        // concurrency on the manual play road, FIXED
        // index slots in stable extension order (results
        // never live-re-sort), same domain serial, any
        // 429 stops launching at once. Background/probe
        // stay serial.
        // Preferred/remembered server gets a brief grace
        // to land before a faster non-preferred success
        // is selected — selected ONCE, then in-flight
        // successes collect briefly and the rest stay
        // pending for Quality (lazy tap-load / drain).
        // Bounded parallel is the safe default now
        // (same-domain serial + 429 stop); the legacy
        // serial-fallback switch reverts HEDGING only.
        // Serial only (owner): one server at a time,
        // remembered/preferred first, stop at first
        // playable. Never open servers in parallel.
        val parallelCap = 1
        val slots = arrayOfNulls<HosterOutcome>(ordered.size)
        val candidateIndices = mutableListOf<Int>()
        for ((index, hoster) in ordered.withIndex()) {
            if (hoster.status == Hoster.State.ERROR) {
                // Source stated this server is in
                // error: auto road skips it, row shows
                // failed, hand tap may retry (1.23.25).
                skipped += hoster to
                    "server reported an error — " +
                    "pick it in Quality to retry"
                continue
            }
            when (gate.decide(
                domainKeyOf(source, hoster),
                statedTypeOf(hoster)
            )) {
                StreamWalkPolicy.Decision.SKIP_DOMAIN ->
                    skipped += hoster to
                        "skipped — its server domain already failed"
                StreamWalkPolicy.Decision.SKIP_OTHER_TYPE ->
                    skipped += hoster to
                        "not auto-tried — different Sub/Dub side, " +
                        "pick it in Quality"
                StreamWalkPolicy.Decision.TRY ->
                    candidateIndices += index
            }
        }
        fun isPreferredIndex(index: Int): Boolean {
            val hoster = ordered[index]
            return StreamWalkPolicy.chosenServerRank(
                hoster.hosterName, statedTypeOf(hoster),
                preferredServer, preferredType
            ) == 0 || hoster.selected ||
                hoster.videoList.orEmpty()
                    .any { it.preferred }
        }
        // Chosen/remembered ONLY (the viewer's own
        // server for this show): this alone earns the
        // full grace. An extension-preferred flag is
        // the source's opinion, not the viewer's hand,
        // and gets the fast grace like any sibling.
        fun isChosenIndex(index: Int): Boolean {
            val hoster = ordered[index]
            return StreamWalkPolicy.chosenServerRank(
                hoster.hosterName, statedTypeOf(hoster),
                preferredServer, preferredType
            ) == 0
        }
        // ---- Stream walk scheduler (code map) ----
        // Policy (pure, StreamWalkPolicy): serial lanes
        // (source-root distinct / external family /
        // opaque domain), caps, hedge, failure kind,
        // budgets, link kind, walk record lines.
        // Bridge (here): launch batch -> collect fixed
        // slots -> first success stops launching ->
        // in-flight collect (preferred grace) ->
        // pending/failed store + live publish.
        // Drain/manual below reuse the same lanes and
        // caps. Deferred split (named, not done here):
        // scheduler, pending store and fetchHoster
        // into own files — behaviour-preserving move
        // for a later hygiene build, not this fix.
        kotlinx.coroutines.coroutineScope {
            val walkScope = this
            val inFlight =
                mutableMapOf<Int, kotlinx.coroutines.Deferred<HosterOutcome>>()
            val startedAt = mutableMapOf<Int, Long>()
            var stopLaunching = false
            var firstSuccessAtMs = 0L
            // Guarded hedge (1.23.18): one extra
            // same-domain candidate after ~7s with no
            // success, strong/powerful manual only,
            // never weak, never after a 429.
            var hedged = false
            var rateLimitedSeen = false
            // Extractions this walk JOINED rather than
            // started (gate P1-5, a hand pick already
            // extracting that server): the walk collects
            // their outcome but never cancels them —
            // grace/deadline/429 stops only its own.
            val sharedIndices = mutableSetOf<Int>()
            suspend fun collectCompleted(): Boolean {
                var anyNew = false
                val done = inFlight.entries
                    .filter { it.value.isCompleted }
                    .map { it.key }
                for (index in done) {
                    val deferred = inFlight.remove(index)
                        ?: continue
                    // Per-server Throwable becomes a NAMED
                    // failed outcome (1.23.18), never a
                    // silent hole; a cancel (429 same-host,
                    // deadline) is not a failure and its
                    // slot stays open/pending.
                    val outcome = try {
                        deferred.await()
                    } catch (e: CancellationException) {
                        continue
                    } catch (t: Throwable) {
                        HosterOutcome(
                            ordered[index].hosterName,
                            emptyList(),
                            listOf(
                                droppedHoster(
                                    ordered[index],
                                    t.stackTraceToString(), t
                                )
                            ),
                            listOf(t),
                            displayName = hosterDisplayName(
                                ordered[index]
                            ),
                            identity = hosterIdentityOf(
                                ordered[index]
                            )
                        )
                    }
                    // Abandon-cap refusal: never tried.
                    // No slot, no failed row, no gate
                    // poison — the server stays pending
                    // and tappable (startedAt keeps the
                    // walk from relaunching it in a loop).
                    if (outcome.videos.isEmpty() &&
                        isAbandonRefusalOutcome(
                            outcome.errors
                        )
                    ) {
                        anyNew = true
                        noteWalkEvent(
                            source, ordered[index],
                            "abandon-refusal",
                            budgetMs = budgetFor(
                                index, ordered[index]
                            ),
                            elapsedMs = System
                                .currentTimeMillis() -
                                (startedAt[index]
                                    ?: System
                                        .currentTimeMillis()),
                            parallelCap = parallelCap,
                            perRootCap = StreamWalkPolicy
                                .perRootCap(
                                    weak = com.xanyme.app
                                        .ui.theme
                                        .DeviceTier.weak,
                                    powerful = com.xanyme
                                        .app.ui.theme
                                        .DeviceTier.powerful
                                ),
                            outcome = "not tried — " +
                                "earlier calls still " +
                                "running; stays pending"
                        )
                        continue
                    }
                    slots[index] = outcome
                    anyNew = true
                    when {
                        outcome.videos.isNotEmpty() ->
                            ordered[index].status =
                                Hoster.State.READY
                        outcome.deadlineDeferred ||
                            isAbandonRefusalOutcome(
                                outcome.errors
                            ) ||
                            outcome.errors.any {
                                SourceRateGate
                                    .isRateLimited(it)
                            } -> Unit
                        else -> ordered[index].status =
                            Hoster.State.ERROR
                    }
                    // First success stops launching AT
                    // ONCE: in-flight work still
                    // collects (preferred grace), but
                    // no new server is asked once a
                    // playable answer exists — the rest
                    // drain behind playback / Quality.
                    if (outcome.videos.isNotEmpty() &&
                        firstSuccessAtMs == 0L
                    ) {
                        firstSuccessAtMs = System
                            .currentTimeMillis()
                        stopLaunching = true
                    }
                    // ANY 429 stops launching at once
                    // (second-review P1) — even beside a
                    // success, even inside a partially
                    // playable outcome. The success
                    // itself is kept and in-flight work
                    // still collects; nothing NEW is
                    // launched behind a rate limit.
                    // (Striking is separate: a success
                    // beside a 429 still never strikes,
                    // below.)
                    if (outcome.errors.any {
                            SourceRateGate
                                .isRateLimited(it)
                        }
                    ) {
                        stopLaunching = true
                        rateLimitedSeen = true
                        // 429 (1.23.18 + gate P1-1):
                        // cancel SAME-HOST work still
                        // RUNNING at once. A sibling that
                        // already completed — a success
                        // landed later in this same done
                        // list — is kept and collects
                        // below, never cancelled away.
                        // Joined (hand-pick-owned)
                        // extractions are not cancelled
                        // either; the walk simply stops
                        // waiting on them.
                        val limitedRoot = StreamWalkPolicy
                            .serialRootOf(
                                hostSerialKeyOf(
                                    source, ordered[index]
                                )
                            )
                        val inFlightRoots = inFlight.keys
                            .associateWith { i ->
                                StreamWalkPolicy.serialRootOf(
                                    hostSerialKeyOf(
                                        source, ordered[i]
                                    )
                                )
                            }
                        val completed = inFlight.entries
                            .filter { it.value.isCompleted }
                            .map { it.key }.toSet()
                        StreamWalkPolicy
                            .rateLimitCancelIndices(
                                inFlightRoots, completed,
                                limitedRoot
                            )
                            .forEach { i ->
                                if (i !in sharedIndices) {
                                    inFlight[i]?.cancel()
                                }
                                inFlight.remove(i)
                            }
                    }
                    if (outcome.videos.isNotEmpty()) {
                        Diagnostics.noteAttemptStage(
                            "extract",
                            serverLabel = hosterDisplayName(
                                ordered[index]
                            )
                        )
                    }
                    noteAttemptTiming(
                        source.name,
                        "server ${ordered[index].hosterName}",
                        System.currentTimeMillis() -
                            (startedAt[index]
                                ?: System.currentTimeMillis()),
                        if (outcome.videos.isNotEmpty()) {
                            "ok ${outcome.videos.size} videos"
                        } else {
                            outcome.errors.firstOrNull()
                                ?.let { plainReason(it) }
                                ?: "no videos"
                        }
                    )
                    noteWalkEvent(
                        source, ordered[index], "outcome",
                        budgetMs = budgetFor(
                            index, ordered[index]
                        ),
                        elapsedMs = System
                            .currentTimeMillis() -
                            (startedAt[index]
                                ?: System
                                    .currentTimeMillis()),
                        parallelCap = parallelCap,
                        perRootCap = StreamWalkPolicy
                            .perRootCap(
                                weak = com.xanyme.app
                                    .ui.theme.DeviceTier.weak,
                                powerful = com.xanyme.app
                                    .ui.theme.DeviceTier
                                    .powerful
                            ),
                        outcome = if (
                            outcome.videos.isNotEmpty()
                        ) {
                            "ok ${outcome.videos.size} " +
                                "videos audio=" +
                                outcome.videos.sumOf {
                                    it.audioTracks.size
                                } + " subs=" +
                                outcome.videos.sumOf {
                                    it.subtitleTracks.size
                                }
                        } else {
                            outcome.errors
                                .firstOrNull()
                                ?.let { plainReason(it) }
                                ?: "no videos"
                        }
                    )
                    // Live pending rows during loading:
                    // answered leaves, failed stays
                    // tappable — publish as it happens.
                    if (manual && probeBudgetMs == null &&
                        live()
                    ) {
                        if (outcome.videos.isEmpty() &&
                            outcome.deadlineDeferred
                        ) {
                            // Not tried in time: back to
                            // PENDING, never failed
                            // (1.23.25).
                            storePending(
                                source, episode,
                                listOf(ordered[index])
                            )
                        } else if (
                            outcome.videos.isEmpty()
                        ) {
                            storePending(
                                source, episode,
                                emptyList(),
                                failed = listOf(
                                    ordered[index]
                                ),
                                failedVerdicts =
                                    outcome.dropped
                                        .firstOrNull()
                                        ?.let {
                                            mapOf(
                                                hosterKey(
                                                    ordered[index]
                                                ) to it.verdict
                                            )
                                        }.orEmpty()
                            )
                        } else {
                            storePending(
                                source, episode,
                                emptyList(),
                                // Dropped variants stay
                                // failed-retryable, never a
                                // dead retry row.
                                failed = if (
                                    outcome.dropped.isNotEmpty()
                                ) {
                                    listOf(ordered[index])
                                } else {
                                    emptyList()
                                },
                                answered = if (
                                    outcome.dropped.isEmpty()
                                ) {
                                    listOf(ordered[index])
                                } else {
                                    emptyList()
                                },
                                deferredOnly = if (
                                    outcome
                                        .deferredVariants
                                ) {
                                    listOf(ordered[index])
                                } else {
                                    emptyList()
                                },
                                failedVerdicts =
                                    outcome.dropped
                                        .firstOrNull()
                                        ?.let {
                                            mapOf(
                                                hosterKey(
                                                    ordered[index]
                                                ) to it.verdict
                                            )
                                        }.orEmpty()
                            )
                            if (outcome.deferredVariants) {
                                storePending(
                                    source, episode,
                                    listOf(ordered[index]),
                                    deferredOnly = listOf(
                                        ordered[index]
                                    )
                                )
                            }
                        }
                    }
                    if (outcome.videos.isEmpty() &&
                        !outcome.deadlineDeferred
                    ) {
                        gate.recordFailure(
                            domainKeyOf(
                                source, ordered[index]
                            ),
                            failureKindOf(outcome.errors)
                        )
                    }
                    if (outcome.videos.isEmpty()) {
                        SourceRateGate.notePossibleRateLimit(
                            source, outcome.errors,
                            manualOrigin = manual &&
                                probeBudgetMs == null
                        ) { live() }
                    }
                }
                return anyNew
            }
            while (true) {
                if (!stopLaunching &&
                    remainingMs() > 1_000L
                ) {
                    // Domain gate re-check before launch:
                    // a proven domain failure skips its
                    // remaining siblings (pending, named).
                    val launchable = candidateIndices
                        .filter { index ->
                            slots[index] == null &&
                                index !in inFlight &&
                                index !in startedAt
                        }
                        .filter { index ->
                            val decision = gate.decide(
                                domainKeyOf(
                                    source, ordered[index]
                                ),
                                statedTypeOf(ordered[index])
                            )
                            if (decision !=
                                StreamWalkPolicy.Decision.TRY
                            ) {
                                if (skipped.none {
                                        it.first ===
                                            ordered[index]
                                    }
                                ) {
                                    skipped += ordered[index] to
                                        "skipped — its server domain already failed"
                                }
                                false
                            } else {
                                true
                            }
                        }
                        .filter { index ->
                            // Lazy means the source marked
                            // this server expensive to ask:
                            // the auto walk does not extract
                            // it while a non-lazy server is
                            // still to answer, and never
                            // once something already plays.
                            // It stays pending and tappable;
                            // a hand pick or the Quality
                            // drain force-loads it. If every
                            // non-lazy server fails (or all
                            // are lazy), it gets its try in
                            // this same walk, so playback is
                            // never stranded on a lazy-only
                            // answer. The viewer's chosen
                            // server is exempt: they asked
                            // for that one by name.
                            val hoster = ordered[index]
                            if (!hoster.lazy) {
                                true
                            } else {
                                val chosen = StreamWalkPolicy
                                    .chosenServerRank(
                                        hoster.hosterName,
                                        statedTypeOf(hoster),
                                        preferredServer,
                                        preferredType
                                    ) == 0
                                val alreadyPlaying = slots.any {
                                    it?.videos
                                        ?.isNotEmpty() == true
                                }
                                val nonLazyWaiting =
                                    candidateIndices.any {
                                        other ->
                                        !ordered[other].lazy &&
                                            slots[other] == null &&
                                            (other in inFlight ||
                                                (other !in
                                                    startedAt &&
                                                    skipped.none {
                                                        it.first ===
                                                            ordered[other]
                                                    }))
                                    }
                                chosen ||
                                    (!alreadyPlaying &&
                                        !nonLazyWaiting)
                            }
                        }
                    val batch =
                        StreamWalkPolicy.parallelBatchTiered(
                        launchable,
                        domainOf = { index ->
                            hostSerialKeyOf(
                                source, ordered[index]
                            )
                        },
                        inFlightDomains = inFlight.keys
                            .map {
                                hostSerialKeyOf(
                                    source, ordered[it]
                                )
                            }.toSet(),
                        cap = parallelCap - inFlight.size,
                        perRootCap = StreamWalkPolicy
                            .perRootCap(
                                weak = com.xanyme.app
                                    .ui.theme.DeviceTier.weak,
                                powerful = com.xanyme.app
                                    .ui.theme.DeviceTier
                                    .powerful
                            )
                    )
                    // Hedge +1 past the parallel cap
                    // (gate P1-6): distinct serial lane,
                    // per-root cap still binds, ~7 s is
                    // the hedged candidate's age (oldest
                    // in-flight start on its root),
                    // strong/powerful manual only.
                    val hedgeIndex = if (batch.isEmpty()) {
                        StreamWalkPolicy
                            .hedgeCandidateIndex(
                                candidateIndices = launchable,
                                serialKeyOf = { index ->
                                    hostSerialKeyOf(
                                        source, ordered[index]
                                    )
                                },
                                inFlightSerialKeys =
                                    inFlight.keys
                                        .associateWith {
                                            hostSerialKeyOf(
                                                source,
                                                ordered[it]
                                            )
                                        },
                                inFlightStartedAtMs =
                                    startedAt,
                                perRootCap = StreamWalkPolicy
                                    .perRootCap(
                                        weak = com.xanyme.app
                                            .ui.theme
                                            .DeviceTier.weak,
                                        powerful =
                                            com.xanyme.app
                                                .ui.theme
                                                .DeviceTier
                                                .powerful
                                    ),
                                nowMs = System
                                    .currentTimeMillis(),
                                manual = false,
                                weak = com.xanyme.app
                                    .ui.theme.DeviceTier.weak,
                                hasSuccess = slots.any {
                                    it?.videos
                                        ?.isNotEmpty() == true
                                },
                                rateLimited =
                                    rateLimitedSeen,
                                alreadyHedged = hedged,
                                sourceRootIndices =
                                    launchable.filter {
                                        isSourceRootHosterOf(
                                            source,
                                            ordered[it]
                                        )
                                    }.toSet()
                            )
                    } else {
                        null
                    }
                    if (hedgeIndex != null) {
                        hedged = true
                        noteWalkEvent(
                            source, ordered[hedgeIndex],
                            "hedge-launch",
                            budgetMs = budgetFor(
                                hedgeIndex,
                                ordered[hedgeIndex]
                            ),
                            parallelCap = parallelCap,
                            perRootCap = StreamWalkPolicy
                                .perRootCap(
                                    weak = com.xanyme.app
                                        .ui.theme
                                        .DeviceTier.weak,
                                    powerful = com.xanyme
                                        .app.ui.theme
                                        .DeviceTier.powerful
                                ),
                            outcome = "one extra after " +
                                "~7s, no success yet"
                        )
                    }
                    for (index in
                        batch + listOfNotNull(hedgeIndex)
                    ) {
                        // A sibling that already answered
                        // 429 while this batch was
                        // launching stops the rest of the
                        // batch too — immediately, not
                        // at the next poll.
                        collectCompleted()
                        if (stopLaunching) break
                        val hoster = ordered[index]
                        setResolveStage(
                            StreamWalkPolicy.stageResolving(
                                hoster.hosterName
                            ),
                            manual
                        )
                        startedAt[index] =
                            System.currentTimeMillis()
                        // One extraction per identity
                        // (gate P1-5): join a hand pick
                        // already extracting this server;
                        // otherwise start + register so
                        // a pick/drain joins this one.
                        val (deferred, owned) =
                            synchronized(
                                inFlightExtractions
                            ) {
                                val joined =
                                    activeExtraction(
                                        source.id,
                                        episode.url, hoster
                                    )
                                if (joined != null) {
                                    joined.deferred to false
                                } else {
                                    val created =
                                        walkScope.async {
                                        fetchHosterGuarded(
                                            source, hoster,
                                            budgetFor(
                                                index, hoster
                                            ),
                                            manual = manual &&
                                                probeBudgetMs ==
                                                null
                                        )
                                    }
                                    registerExtraction(
                                        source.id,
                                        episode.url, hoster,
                                        created,
                                        System
                                            .currentTimeMillis() +
                                            budgetFor(
                                                index, hoster
                                            )
                                    )
                                    created to true
                                }
                            }
                        if (!owned) {
                            sharedIndices += index
                        }
                        noteWalkEvent(
                            source, hoster,
                            if (owned) {
                                "launch"
                            } else {
                                "launch-join"
                            },
                            budgetMs = budgetFor(
                                index, hoster
                            ),
                            parallelCap = parallelCap,
                            perRootCap = StreamWalkPolicy
                                .perRootCap(
                                    weak = com.xanyme.app
                                        .ui.theme
                                        .DeviceTier.weak,
                                    powerful = com.xanyme.app
                                        .ui.theme.DeviceTier
                                        .powerful
                                ),
                            outcome = if (
                                isSourceRootHosterOf(
                                    source, hoster
                                )
                            ) {
                                "source-root distinct lane"
                            } else {
                                "external/opaque lane"
                            }
                        )
                        inFlight[index] = deferred
                    }
                }
                if (inFlight.isEmpty()) break
                // Poll completion (bounded, weak-box calm).
                var waitedMs = 0L
                while (inFlight.values.none {
                        it.isCompleted
                    } && remainingMs() > 0L
                ) {
                    delay(50L)
                    waitedMs += 50L
                    if (firstSuccessAtMs > 0L &&
                        System.currentTimeMillis() -
                        firstSuccessAtMs >
                        StreamWalkPolicy.graceMs(
                            inFlight.keys.any {
                                isChosenIndex(it)
                            }
                        ) + StreamWalkPolicy.collectMs(
                            inFlight.keys.any {
                                isChosenIndex(it)
                            }
                        )
                    ) {
                        break
                    }
                    if (waitedMs > 60_000L) break
                }
                collectCompleted()
                val successes = slots.indices.filter {
                    (slots[it]?.videos?.isNotEmpty() == true)
                }
                val rateLimited = slots.any { outcome ->
                    outcome != null &&
                        outcome.errors.any {
                            SourceRateGate.isRateLimited(it)
                        }
                }
                if (rateLimited) {
                    // 429 hard stop (1.23.18): no new
                    // launches; same-host in-flight were
                    // cancelled in collectCompleted;
                    // successes are kept and other hosts
                    // finish their collect window — plain
                    // rate-limited wait, never Unlock.
                    stopLaunching = true
                    if (successes.isEmpty() &&
                        inFlight.isEmpty()
                    ) {
                        break
                    }
                }
                if (successes.isNotEmpty()) {
                    if (firstSuccessAtMs == 0L) {
                        firstSuccessAtMs =
                            System.currentTimeMillis()
                    }
                    val preferredLanded = successes.any {
                        isPreferredIndex(it)
                    }
                    val preferredInFlight = inFlight.keys
                        .any { isPreferredIndex(it) }
                    // Full grace only while the viewer's
                    // chosen/remembered server is the one
                    // still in flight; otherwise first
                    // success selects within the fast
                    // grace and siblings drain behind
                    // playback.
                    val chosenInFlight = inFlight.keys
                        .any { isChosenIndex(it) }
                    val graceLimit = StreamWalkPolicy
                        .graceMs(chosenInFlight)
                    val elapsedSinceSuccess =
                        System.currentTimeMillis() -
                            firstSuccessAtMs
                    val graceOver = preferredLanded ||
                        !preferredInFlight ||
                        elapsedSinceSuccess >= graceLimit
                    val collectOver = inFlight.isEmpty() ||
                        elapsedSinceSuccess >=
                        StreamWalkPolicy
                            .collectMs(chosenInFlight)
                    if (graceOver && collectOver) {
                        Diagnostics.noteAttemptStage(
                            "grace"
                        )
                        stopLaunching = true
                        // Joined hand-pick extractions
                        // keep running for the viewer;
                        // only the walk's own cancel.
                        inFlight.entries
                            .filter {
                                it.key !in sharedIndices
                            }
                            .forEach { it.value.cancel() }
                        inFlight.clear()
                        break
                    }
                    // Grace/collect window: keep waiting
                    // for in-flight only, launch nothing new
                    // beyond the bounded batch already out.
                    if (elapsedSinceSuccess >= graceLimit) {
                        stopLaunching = true
                    }
                    if (inFlight.isEmpty()) break
                    delay(50L)
                    continue
                }
                if (remainingMs() <= 1_000L) {
                    inFlight.entries
                        .filter { it.key !in sharedIndices }
                        .forEach { it.value.cancel() }
                    inFlight.clear()
                    break
                }
                if (candidateIndices.all {
                        slots[it] != null ||
                            it in startedAt
                    } && inFlight.isEmpty()
                ) {
                    break
                }
            }
        }
        // Fixed slots -> stable extension order, always.
        for ((index, outcome) in slots.withIndex()) {
            if (outcome != null) {
                triedHosters += ordered[index]
                outcomes += outcome
                triedCount++
            }
        }
        untried = ordered.indices
            .filter { slots[it] == null }
            .map { ordered[it] }
        val deferredOnlyHosters = slots.indices
            .filter { slots[it]?.deferredVariants == true }
            .map { ordered[it] }
        if (outcomes.none { it.videos.isNotEmpty() }) {
            // Everything not extracted (domain-skipped,
            // other-type, deadline-cut) stays pending.
            untried = ordered.filter { h ->
                triedHosters.none { it === h }
            }
        }
        // Whatever was not extracted waits pending — after
        // a success for Quality-on-open, after a deadline
        // cut for the self-test's next-server walk. Never
        // extracted upfront, never silently dropped.
        // Epoch-guarded (1.22.46 P1-E): an abandoned
        // child's late pending store must never
        // overwrite a newer resolve's pending set.
        if (live()) {
            // Servers tried and failed stay named +
            // tappable (failed set), untried stay
            // pending — union with any earlier store.
            // Deadline-deferred is pending, never
            // failed (1.23.25) — even when it was tried
            // and came back empty.
            val deadlinePending = triedHosters
                .zip(outcomes)
                .filter {
                    it.second.deadlineDeferred &&
                        it.second.videos.isEmpty()
                }
                .map { it.first }
            val failedTried = triedHosters.zip(outcomes)
                .filter {
                    !it.second.deadlineDeferred &&
                        (it.second.videos.isEmpty() ||
                            it.second.dropped.isNotEmpty())
                }
                .map { it.first }
            val statusErrorUntried = untried.filter {
                it.status == Hoster.State.ERROR
            }
            storePending(
                source, episode,
                untried.filter {
                    it.status != Hoster.State.ERROR
                } + deferredOnlyHosters +
                    deadlinePending,
                gate.primaryType,
                failed = failedTried +
                    statusErrorUntried,
                preferredLanguage = preferredLanguage,
                deferredOnly = deferredOnlyHosters,
                answered = ordered.filterIndexed { i, _ ->
                    slots[i]?.videos?.isNotEmpty() == true &&
                        slots[i]?.dropped.isNullOrEmpty() &&
                        slots[i]?.deadlineDeferred != true
                },
                failedVerdicts = triedHosters
                    .zip(outcomes)
                    .mapNotNull { (hoster, outcome) ->
                        outcome.dropped.firstOrNull()
                            ?.let {
                                hosterKey(hoster) to
                                    it.verdict
                            }
                    }.toMap() +
                    statusErrorUntried.associate {
                        hosterKey(it) to
                            statusErrorVerdict()
                    }
            )
            if (manual && probeBudgetMs == null) {
                // Success or failure alike: this set
                // is the player's Server-tab set until
                // a newer manual resolve replaces it.
                noteManualPendingIdentity(source, episode)
            }
        }

        val videos = outcomes.flatMap { it.videos }
        // Identity aligned with videos (1.23.18): the
        // flatMap no longer drops which server (and
        // stated language) each video came from.
        val identities = outcomes.flatMap { outcome ->
            outcome.videos.map { outcome.identity }
        }
        val dropped = outcomes.flatMap { it.dropped }
        val errors = outcomes.flatMap { it.errors }
        val failure = if (videos.isEmpty()) {
            val named = outcomes.joinToString("; ") { outcome ->
                val why = if (outcome.deadlineDeferred) {
                    "not tried in time"
                } else {
                    outcome.errors.firstOrNull()
                        ?.let { plainReason(it) }
                        ?: "no playable videos"
                }
                "${outcome.hosterName.ifBlank { "(unnamed server)" }}: $why"
            }
            val skippedWords = skipped.joinToString("; ") {
                "${it.first.hosterName.ifBlank { "(unnamed server)" }}: ${it.second}"
            }
            val deadlineCut = untried.filter { h ->
                skipped.none { it.first === h }
            }
            val unasked = listOf(
                skippedWords,
                if (deadlineCut.isEmpty()) {
                    ""
                } else {
                    "${deadlineCut.size} more server" +
                        (if (deadlineCut.size == 1) "" else "s") +
                        " not tried in time"
                }
            ).filter { it.isNotBlank() }.joinToString("; ")
            val all = listOf(named, unasked)
                .filter { it.isNotBlank() }.joinToString("; ")
            if (errors.isEmpty() && all.isBlank()) {
                IllegalStateException(
                    "This source gave no playable videos for this episode"
                )
            } else {
                AllHostersFailedException(
                    "No server answered — $all",
                    errors.ifEmpty {
                        listOf(
                            java.util.concurrent.TimeoutException(
                                "servers timed out"
                            )
                        )
                    }
                )
            }
        } else {
            null
        }
        // Door candidate + facts: the first tried hoster
        // earning a door (marker road, or host-synthesised
        // from its exact embed/file URL on challenge
        // evidence) names the host, the exact target page,
        // and the side / language / quality the retry must
        // ask for. A 429 outcome earns nothing.
        val doorCandidate = triedHosters.zip(outcomes)
            .firstNotNullOfOrNull { (hoster, outcome) ->
                unlockDoorCandidate(
                    hoster, outcome.errors,
                    outcome.dropped.map { it.detail }
                )?.let { candidate ->
                    Triple(hoster, candidate.first, candidate.second)
                }
            }
        val doorFacts = doorCandidate?.let {
            doorFactsOf(it.first)
        }
        return VideosResult(
            videos, dropped, failure,
            doorHosterType = doorFacts?.first
                ?.ifBlank { preferredType.orEmpty() }
                ?: preferredType.orEmpty(),
            doorHosterLanguage = doorFacts?.second.orEmpty(),
            doorResolution = doorFacts?.third,
            doorHost = doorCandidate?.second,
            doorTargetUrl = doorCandidate?.third,
            identities = identities
        )
    }

    /** One hoster: fetch (or use carried) videos, resolve each
     *  under a share of the hoster budget, drop what fails. */
    private suspend fun fetchHoster(
        source: AnimeCatalogueSource,
        hoster: eu.kanade.tachiyomi.animesource.model.Hoster,
        budgetMs: Long,
        // Auto-rendition expansion fetches the master again;
        // it must NEVER sit on the play path (1.22.34).
        // Only the Quality drain (fetchRemaining) asks.
        expandAuto: Boolean = false,
        // Manual road: 8s resolve share. Background/
        // self-test keep the short 5s share.
        manual: Boolean = false,
        // AbandonCap lane: foreground manual work gets
        // its own headroom; the Quality drain (manual
        // panel, automatic extraction) rides the
        // background lane so it can never starve a
        // hand pick.
        abandonManual: Boolean = manual,
        resolveAllVariants: Boolean = false,
        representativeOnly: Boolean = false
    ): HosterOutcome {
        val startedAt = System.currentTimeMillis()
        // ONE candidate bound (1.23.25): extraction,
        // every resolve share and post-processing all
        // draw from this budget alone — never from a
        // wider walk deadline.
        fun remainingMs(): Long =
            budgetMs - (System.currentTimeMillis() - startedAt)
        // Context base only: the hoster handed to
        // getVideoList below is the ORIGINAL object
        // (opaque hosterUrl IDs parse in the extension).
        val hosterBase = hosterFetchBase(source, hoster)
        // A carried list is the extension's answer,
        // even when it is empty: empty means this
        // server has no videos, it is never a reason
        // to fetch. Only no carried list at all
        // (null) asks the extension. The hoster is
        // handed over exactly as given — its address
        // may be an opaque ID only the extension can
        // parse, so no address shape is judged here
        // and no server is dropped before it is asked.
        val carried = hoster.videoList
        val vids = carried ?: try {
            if (hoster.hosterName ==
                eu.kanade.tachiyomi.animesource.model.Hoster.NO_HOSTER_LIST
            ) {
                throw IllegalStateException(
                    "This source gave no servers for this episode"
                )
            }
            // Cancellable extraction (1.22.44): the fetch
            // runs as a child job; the budget timeout
            // cancels it, and cancellation propagates into
            // the source (a source on suspending/cancellable
            // calls actually
            // stops its socket/WebView). Honesty: a source
            // still on a blocking execute() cannot be
            // interrupted by coroutine cancellation; that
            // thread may run on, its late result is
            // discarded, and the domain short-circuit stops
            // the walk stacking more work on that road.
            // Detached supervisor child (abandonable):
            // budget expiry returns at once even when
            // the source blocks; late answers are
            // generation-discarded. Extraction ALWAYS
            // leaves the reserve inside the same
            // candidate budget (1.23.25, both legs):
            // resolve/post-processing room is part of
            // the candidate bound, never borrowed from
            // the walk behind it.
            abandonable(
                source.id,
                StreamWalkPolicy.extractionLegMs(
                    remainingMs(), true
                ),
                "server ${hoster.hosterName}",
                onAbandon = {
                    noteWalkEvent(
                        source, hoster, "abandon-extract",
                        budgetMs = budgetMs,
                        elapsedMs = System
                            .currentTimeMillis() - startedAt,
                        outcome = "extraction abandoned; " +
                            "late answer discarded, " +
                            "siblings unaffected"
                    )
                },
                manual = abandonManual
            ) {
                withSourceBase(source) {
                    source.getVideoList(hoster)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // Extension-internal OkHttp crash (Gemini
            // Rank 1): extension built its own request
            // from a scheme-less/escaped hoster address
            // before host normalization could run. One
            // retry only, only when normalization gives
            // a DIFFERENT valid address and the original
            // looks like an address (opaque IDs such as
            // AnimeX slug|1|sub are never rewritten).
            val msg = (t.message ?: "").lowercase()
            val schemeCrash = t is IllegalArgumentException &&
                ("expected url scheme" in msg ||
                    "no scheme" in msg ||
                    "unusable link" in msg)
            val repaired = if (schemeCrash &&
                (hoster.hosterUrl.contains('.') ||
                    hoster.hosterUrl.contains('/'))
            ) {
                normalizeUrlForHttp(
                    hoster.hosterUrl, sourceBaseOf(source)
                )?.takeIf { it != hoster.hosterUrl }
            } else {
                null
            }
            if (repaired == null) {
                return HosterOutcome(
                    hoster.hosterName, emptyList(),
                    listOf(
                        droppedHoster(
                            hoster, t.stackTraceToString(), t
                        )
                    ),
                    listOf(t),
                    displayName = hosterDisplayName(hoster),
                    identity = hosterIdentityOf(hoster)
                )
            }
            try {
                abandonable(
                    source.id,
                    StreamWalkPolicy.extractionLegMs(
                        remainingMs(), true
                    ),
                    "server ${hoster.hosterName} repaired-link",
                    manual = abandonManual
                ) {
                    withSourceBase(source) {
                        source.getVideoList(
                            hoster.copy(hosterUrl = repaired)
                        )
                    }
                }
            } catch (e2: CancellationException) {
                throw e2
            } catch (t2: Throwable) {
                return HosterOutcome(
                    hoster.hosterName, emptyList(),
                    listOf(
                        droppedHoster(
                            hoster, t2.stackTraceToString(), t2
                        )
                    ),
                    listOf(t2),
                    displayName = hosterDisplayName(hoster),
                    identity = hosterIdentityOf(hoster)
                )
            }
        }
        if (vids.isEmpty()) {
            val err = IllegalStateException(
                "Server ${hoster.hosterName} gave no videos"
            )
            return HosterOutcome(
                hoster.hosterName, emptyList(),
                listOf(
                    droppedHoster(hoster, err.stackTraceToString(), err)
                ),
                listOf(err),
                displayName = hosterDisplayName(hoster),
                identity = hosterIdentityOf(hoster)
            )
        }
        // Extension's own sortVideos honoured before resolve.
        val orderedVids = (source as? AnimeHttpSource)
            ?.let { runCatching { it.sortedVideos(vids) }.getOrNull() }
            ?.takeIf { it.size == vids.size }
            ?: vids
        // Returned URLs normalized vs hoster/base
        // (1.23.16, row 628): video, subtitle and audio
        // addresses alike; an unusable track address is
        // dropped, never invented, and an unusable video
        // address drops that video with its shape named.
        fun normalizedVideo(video: Video): Video? {
            // Universal sanitizing, no shape dead end:
            // scheme-less / blob-wrapped / escaped /
            // relative / protocol-relative addresses
            // normalize against the hoster base, then
            // the source base. Only a truly address-
            // less shape (blob:uuid, placeholder)
            // returns null and earns a plain reason.
            val url = normalizeUrlForPlayback(
                video.videoUrl, hosterBase
            ) ?: normalizeUrlForPlayback(
                video.videoUrl, sourceBaseOf(source)
            ) ?: return null
            fun tracks(
                list: List<eu.kanade.tachiyomi
                    .animesource.model.Track>
            ) = list.mapNotNull { track ->
                // Separate audio/subtitle tracks are
                // unconditional: no hard/soft/dub label
                // and no address shape drops one. Every
                // stated track is sanitized against the
                // video, then the hoster, then the
                // source base; one no door can rewrite
                // rides verbatim for the player to try,
                // exactly as the extension stated it.
                // Only a blank placeholder address (no
                // track there at all) is left out, so
                // the first track is a real one. Source
                // order is kept exactly — the first
                // track is the source's own default for
                // sound and subtitles, never re-sorted
                // toward any language here.
                if (StreamWalkPolicy
                        .isBlankPlaceholderUrl(track.url)
                ) {
                    null
                } else {
                    val cleaned =
                        normalizeUrlForPlayback(
                            track.url, url
                        ) ?: normalizeUrlForPlayback(
                            track.url, hosterBase
                        ) ?: normalizeUrlForPlayback(
                            track.url,
                            sourceBaseOf(source)
                        ) ?: track.url
                    track.copy(url = cleaned)
                }
            }.distinctBy {
                it.lang.trim().lowercase() + "|" + it.url
            }
            // Headers: the video's own, exactly as
            // stated. Only when it states none do the
            // source's headers ride along — the same
            // Referer/Origin/cookies the extension
            // itself sends — so a referer-strict
            // server is not asked bare. Stated video
            // headers are never merged over or
            // replaced.
            val headers = video.headers
                ?.takeIf { it.size > 0 }
                ?: runCatching {
                    (source as? AnimeHttpSource)?.headers
                }.getOrNull()?.takeIf { it.size > 0 }
                    ?.let { fallback ->
                        // Cross-host fallback: cookies/auth
                        // for the source host must not leak
                        // to a CDN (403 cause); Referer/UA
                        // stay. Same host: verbatim.
                        val videoHost = runCatching {
                            java.net.URI(url).host
                        }.getOrNull()?.lowercase()
                        val sourceHost = runCatching {
                            java.net.URI(
                                sourceBaseOf(source) ?: ""
                            ).host
                        }.getOrNull()?.lowercase()
                        if (videoHost.isNullOrBlank() ||
                            sourceHost.isNullOrBlank() ||
                            videoHost == sourceHost ||
                            videoHost.endsWith(".$sourceHost") ||
                            sourceHost.endsWith(".$videoHost")
                        ) {
                            fallback
                        } else {
                            fallback.newBuilder()
                                .removeAll("Cookie")
                                .removeAll("Authorization")
                                .removeAll("Proxy-Authorization")
                                .build()
                                .takeIf { it.size > 0 }
                        }
                    }
            return VideoAbiCompat.carryVideoState(video, video.copy(
                videoUrl = url,
                headers = headers,
                subtitleTracks = tracks(video.subtitleTracks),
                audioTracks = tracks(video.audioTracks)
            ))
        }
        val out = mutableListOf<Video>()
        val resolveFailures = mutableListOf<String>()
        // Stated-ERROR videos: named only when nothing
        // playable landed — an error variant beside a
        // playing link never marks the server failed.
        val statusErrorFailures = mutableListOf<String>()
        val errors = mutableListOf<Throwable>()
        // Resolve preferred only, defer variants
        // (1.23.16, row 635): play road resolves the
        // preferred/representative per type+language
        // group; other variants arrive resolved through
        // the bounded Quality drain (hoster stays
        // pending). The drain resolves everything; a
        // hand pick resolves representative-only and
        // expands the representative's master instead.
        // If every representative fails, deferred
        // variants get their try in a second pass — a
        // playable variant is never stranded by its
        // representative's failure.
        val deferVariants = (representativeOnly ||
            !expandAuto && !resolveAllVariants) &&
            source is AnimeHttpSource
        val resolveNow = StreamWalkPolicy.resolveNowIndices(
            orderedVids.map { video ->
                StreamWalkPolicy.ResolveCandidate(
                    preferred = video.preferred,
                    groupKey = statedTypeOf(
                        Hoster(
                            hosterName = hoster.hosterName,
                            videoList = listOf(video),
                            internalData =
                                hoster.internalData,
                            memo = hoster.memo
                        )
                    ) + "|" + StreamWalkPolicy
                        .videoLanguageSignature(
                            video.videoTitle,
                            video.subtitleTracks.map { it.lang },
                            video.audioTracks.map { it.lang },
                            video.internalData
                        ),
                    // Representative = nearest the
                    // viewer's Preferred quality, not a
                    // hardcoded 1080 (second-review P2).
                    score = -kotlin.math.abs(
                        (video.resolution ?: 720) -
                            PlaybackSettings
                                .cachedPreferredQuality
                    )
                )
            },
            deferVariants = deferVariants
        )
        var deferredVariants = false
        var deadlineDeferred = false
        val passIndices = orderedVids.indices.filter {
            it in resolveNow
        } + orderedVids.indices.filter { it !in resolveNow }
        // Deadline sweep (1.23.25): once the sweep is
        // due, every remaining link with a usable
        // stated address rides as stated; the rest is
        // deadlineDeferred — pending/tappable, never
        // failed, dropped row suppressed, one timeout
        // error kept for Diagnostics. Exact duplicates
        // of a link already riding defer nothing.
        fun sweepRemaining(fromPos: Int) {
            var deferredAny = false
            for (idx in passIndices.drop(fromPos)) {
                if (orderedVids[idx].status ==
                    Video.State.ERROR
                ) {
                    // Source stated this video is in
                    // error: it never rides and never
                    // defers (1.23.25).
                    val err = IllegalStateException(
                        "Server ${hoster.hosterName} " +
                            "reported an error for " +
                            orderedVids[idx].videoTitle
                                .ifBlank { "a video" }
                    )
                    errors += err
                    statusErrorFailures +=
                        "${orderedVids[idx].videoTitle.ifBlank { "(untitled video)" }}: " +
                        "server reported an error"
                    continue
                }
                val stated =
                    normalizedVideo(orderedVids[idx])
                when {
                    stated == null -> deferredAny = true
                    out.none {
                        videoDedupeKey(it) ==
                            videoDedupeKey(stated)
                    } -> out += stated
                    else -> Unit
                }
            }
            if (deferredAny) {
                deadlineDeferred = true
                errors += java.util.concurrent
                    .TimeoutException(
                        "not tried in time — candidate " +
                            "deadline reached before " +
                            "resolving every link"
                    )
            }
        }
        for ((passPos, passIndex) in
            passIndices.withIndex()
        ) {
            val v = orderedVids[passIndex]
            if (v.status == Video.State.ERROR) {
                // Video.status gate (1.23.25): a video
                // the source stated ERROR is never
                // resolved and never rides as playable;
                // siblings keep their try.
                val err = IllegalStateException(
                    "Server ${hoster.hosterName} " +
                        "reported an error for " +
                        v.videoTitle.ifBlank { "a video" }
                )
                errors += err
                statusErrorFailures +=
                    "${v.videoTitle.ifBlank { "(untitled video)" }}: " +
                    "server reported an error"
                continue
            }
            if (StreamWalkPolicy.resolveSweepDue(
                    playRoad = deferVariants,
                    playable = out.isNotEmpty(),
                    candidateRemainingMs = remainingMs()
                )
            ) {
                sweepRemaining(passPos)
                break
            }
            if (passIndex !in resolveNow) {
                if (out.isNotEmpty()) {
                    // Deferred variant rides the failover
                    // ladder + Quality NOW with its stated
                    // address (no resolve share burned);
                    // only a variant with no usable stated
                    // address stays deferred to the drain.
                    // It never sits pending beside its own
                    // working server row.
                    val stated = normalizedVideo(v)
                    if (stated != null &&
                        out.none { it.videoUrl == stated.videoUrl }
                    ) {
                        out += stated
                    } else {
                        // Same-URL variant may differ in
                        // language/audio/subtitles: keep
                        // it deferred, never silently drop.
                        deferredVariants = true
                    }
                    continue
                }
                // Second pass: representatives all failed.
            }
            kotlinx.coroutines.currentCoroutineContext()
                .let {
                    if (!it.isActive) {
                        throw CancellationException(
                            "extraction cancelled"
                        )
                    }
                }
            if (source !is AnimeHttpSource ||
                v.initialized
            ) {
                // Already initialized means the extension
                // already finished this video: its link,
                // headers and tracks are final and it is
                // never resolved again. Asking again is
                // the extra round trip that lost working
                // links (and time) on ready servers.
                if (!StreamWalkPolicy
                        .isBlankPlaceholderUrl(v.videoUrl)
                ) {
                    normalizedVideo(v)?.let { out += it }
                        ?: run {
                            val err = UnusableUrlException(
                                urlShapeClass(v.videoUrl)
                            )
                            errors += err
                            resolveFailures +=
                                "${v.videoTitle.ifBlank { "(untitled video)" }}: " +
                                err.message
                        }
                }
                continue
            }
            // Resolve share from CANDIDATE-remaining
            // only (1.23.25): at most 8s per video on
            // the manual road (5s background), bounded
            // by what this candidate's own budget still
            // holds. No share left = sweep: stated
            // links ride, the rest defers, never a
            // timeout failure dressed as a dead server.
            val share = StreamWalkPolicy
                .candidateResolveShareMs(
                    manual, remainingMs()
                )
            if (share <= 0L) {
                sweepRemaining(passPos)
                break
            }
            val resolveStartedAt =
                System.currentTimeMillis()
            var resolveError: Throwable? = null
            val resolved: Video? = try {
                abandonable(
                    source.id, share,
                    "resolving ${v.videoTitle}",
                    onAbandon = {
                        noteWalkEvent(
                            source, hoster,
                            "abandon-resolve",
                            budgetMs = share,
                            elapsedMs = System
                                .currentTimeMillis() -
                                resolveStartedAt,
                            outcome = "resolve abandoned; " +
                                "original link kept if usable"
                        )
                    },
                    manual = abandonManual,
                    countInCap = false
                ) {
                    withSourceBase(source) {
                        source.resolveVideo(v)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                resolveError = t
                null
            }
            // A usable original address (a local-proxy
            // placeholder URL counts — the rewrite makes
            // it playable; blank/about:blank/null does
            // not) is kept when resolve fails, and that
            // resolve error is then EXCLUDED from the
            // outcome: a kept link beside a resolve 429/
            // timeout must not poison the group, strike
            // the breaker, or name the hoster dropped.
            val originalNormalized = normalizedVideo(v)
            val resolvedNormalized = resolved
                ?.let { normalizedVideo(it) }
                ?.let { resolvedVideo ->
                    // Tracks/headers unconditional across
                    // resolve: a bare resolved link must
                    // not erase the separate audio /
                    // subtitle files or the exact headers
                    // extraction carried. Resolved facts
                    // win where stated; original facts
                    // fill every silence. No hard/soft/
                    // dub classification gates a track.
                    val original = originalNormalized
                    if (original == null) {
                        resolvedVideo
                    } else {
                        fun mergeTracks(
                            resolvedTracks: List<
                                eu.kanade.tachiyomi
                                    .animesource.model.Track>,
                            originalTracks: List<
                                eu.kanade.tachiyomi
                                    .animesource.model.Track>
                        ): List<eu.kanade.tachiyomi
                            .animesource.model.Track> {
                            // Extraction order first: the
                            // first audio/subtitle track is
                            // the source's own default, and
                            // resolve must not move it.
                            // Tracks only the resolved
                            // video states are appended
                            // after, in their own order —
                            // every stated sound and
                            // subtitle survives the merge.
                            val pairs = StreamWalkPolicy
                                .mergeTrackPairs(
                                    originalTracks.map {
                                        it.lang to it.url
                                    },
                                    resolvedTracks.map {
                                        it.lang to it.url
                                    }
                                )
                            val byPair = (
                                resolvedTracks +
                                    originalTracks
                                ).associateBy {
                                    it.lang.trim()
                                        .lowercase() to it.url
                                }
                            return pairs.mapNotNull {
                                byPair[
                                    it.first.trim()
                                        .lowercase() to
                                        it.second
                                ]
                            }
                        }
                        val headers = run {
                            // Headers exact, never merged.
                            // Judged on what each side
                            // actually stated, before the
                            // source-headers fallback:
                            // when the resolved video
                            // states headers they ride
                            // exactly as stated (the
                            // reference road uses the
                            // resolved video as-is) —
                            // even when the original also
                            // stated some, the two sets
                            // are never merged, because a
                            // merged Referer/Cookie/UA
                            // set is a set neither side
                            // sent and signed CDNs refuse
                            // it. Only a resolved video
                            // stating none keeps the
                            // original's exact set; when
                            // neither stated any, the
                            // source-headers fallback
                            // already on both rides.
                            val resolvedStated =
                                resolved?.headers?.size?.let {
                                    it > 0
                                } == true
                            if (resolvedStated) {
                                resolvedVideo.headers
                            } else {
                                original.headers
                                    ?: resolvedVideo.headers
                            }
                        }
                        VideoAbiCompat.carryVideoState(resolvedVideo, resolvedVideo.copy(
                            videoTitle = resolvedVideo
                                .videoTitle.ifBlank {
                                    original.videoTitle
                                },
                            resolution = resolvedVideo
                                .resolution
                                ?: original.resolution,
                            headers = headers,
                            preferred = resolvedVideo
                                .preferred ||
                                original.preferred,
                            subtitleTracks = mergeTracks(
                                resolvedVideo
                                    .subtitleTracks,
                                original.subtitleTracks
                            ),
                            audioTracks = mergeTracks(
                                resolvedVideo.audioTracks,
                                original.audioTracks
                            ),
                            timestamps = resolvedVideo
                                .timestamps.ifEmpty {
                                    original.timestamps
                                },
                            // Memo: resolved stated
                            // wins, original fills a
                            // silent resolved memo.
                            memo = resolvedVideo.memo
                                .takeIf { it.isNotEmpty() }
                                ?: original.memo
                        )).also { merged ->
                            // Type/mime: same fill-
                            // silence rule (carry above
                            // brought the resolved
                            // values; unstated ones
                            // inherit the original's).
                            if (merged.type ==
                                eu.kanade.tachiyomi
                                    .animesource.model
                                    .VideoType.VIDEO
                            ) {
                                merged.type = original.type
                            }
                            if (merged.mimeType.isNullOrBlank()) {
                                merged.mimeType =
                                    original.mimeType
                            }
                        }
                    }
                }
            noteWalkEvent(
                source, hoster, "resolve",
                budgetMs = share,
                elapsedMs = System.currentTimeMillis() -
                    resolveStartedAt,
                outcome = when {
                    resolvedNormalized != null ->
                        "resolved; audio=" +
                            resolvedNormalized
                                .audioTracks.size +
                            " subs=" +
                            resolvedNormalized
                                .subtitleTracks.size
                    originalNormalized != null ->
                        "original link kept; audio=" +
                            originalNormalized
                                .audioTracks.size +
                            " subs=" +
                            originalNormalized
                                .subtitleTracks.size
                    else -> resolveError?.let {
                        plainReason(it)
                    } ?: "no usable link"
                }
            )
            val originalUsable = originalNormalized != null
            val resolvedUsable = resolvedNormalized != null
            when {
                resolved != null &&
                    resolved.status == Video.State.ERROR -> {
                    val err = IllegalStateException(
                        "Server ${hoster.hosterName} " +
                            "reported an error for " +
                            v.videoTitle
                                .ifBlank { "a video" }
                    )
                    errors += err
                    statusErrorFailures +=
                        "${v.videoTitle.ifBlank { "(untitled video)" }}: " +
                        "server reported an error"
                }
                resolved == null && resolveError == null &&
                    originalUsable ->
                    // Resolve answered nothing, but the
                    // link extraction already gave is
                    // usable: keep it. Nothing-back means
                    // no better link, not a dead one —
                    // discarding it lost working servers.
                    out += originalNormalized!!
                resolved == null && resolveError == null -> {
                    // Resolve answered nothing and there
                    // is no usable original link either.
                    val err = IllegalStateException(
                        "Server ${hoster.hosterName} could not resolve ${v.videoTitle}"
                    )
                    errors += err
                    resolveFailures +=
                        "${v.videoTitle.ifBlank { "(untitled video)" }}: resolveVideo returned nothing"
                }
                !resolvedUsable && originalUsable ->
                    out += originalNormalized!!
                resolved != null && !resolvedUsable -> {
                    val err = IllegalStateException(
                        "Server ${hoster.hosterName} resolved ${v.videoTitle} to no address"
                    )
                    errors += err
                    resolveFailures +=
                        "${v.videoTitle.ifBlank { "(untitled video)" }}: " +
                        "unusable link shape (" +
                        urlShapeClass(resolved.videoUrl) + ")"
                }
                resolved != null ->
                    out += resolvedNormalized!!
                else -> {
                    // Resolve threw and no usable original
                    // link exists: the error is the outcome.
                    val t = resolveError!!
                    errors += t
                    resolveFailures +=
                        "${v.videoTitle.ifBlank { "(untitled video)" }}: ${t.stackTraceToString()}"
                }
            }
        }
        // Deadline-deferred suppresses the dropped
        // row (1.23.25): not tried in time is not a
        // dead server. Errors stay for Diagnostics.
        val namedFailures = resolveFailures +
            if (out.isEmpty()) {
                statusErrorFailures
            } else {
                emptyList()
            }
        val dropped = if (deadlineDeferred ||
            namedFailures.isEmpty()
        ) {
            emptyList()
        } else {
            listOf(
                droppedHoster(
                    hoster,
                    namedFailures.joinToString("\n\n"),
                    errors.firstOrNull()
                )
            )
        }
        // Post-processing inside the candidate budget
        // (Patch B): ONE shared 3.5s total for expansion
        // + track recovery + audio strip together —
        // never 3.5s each serially — bounded outside by
        // the candidate deadline, skipped when spent.
        // The shared playlist cache below means the
        // three legs never fetch the same master twice
        // inside that window either.
        val postDeadline = StreamWalkPolicy
            .postProcessDeadlineMs(
                System.currentTimeMillis(),
                startedAt + budgetMs
            )
        Diagnostics.noteAttemptStage(
            "resolve",
            serverLabel = hosterDisplayName(hoster)
        )
        // Post-processing playlist fetches leave the
        // play road where first playback loses nothing
        // it needs (representative already subtitled,
        // or hard/dub, and no separate-audio playlist
        // to strip-verify): the hoster stays pending
        // deferred-only and the drain — which expands
        // masters anyway — does the fetch behind
        // playback and parks the enriched rows. A
        // soft/unstated representative with no
        // subtitles keeps recovery here; subtitles
        // are that server's whole point.
        val representative = out.firstOrNull {
            it.preferred
        } ?: out.firstOrNull()
        val deferPostProcess = !expandAuto &&
            out.isNotEmpty() &&
            // Only when post-processing would actually
            // fetch: a complete row defers nothing and
            // must not earn a drain re-extraction.
            out.any {
                it.audioTracks.isEmpty() ||
                    it.subtitleTracks.isEmpty()
            } &&
            StreamWalkPolicy.postProcessDeferrable(
                statedType = statedTypeOf(hoster),
                representativeHasSubtitles =
                    representative?.subtitleTracks
                        ?.isNotEmpty() == true,
                hasSeparateAudioPlaylist = out.any {
                    video ->
                    video.audioTracks.any { track ->
                        StreamWalkPolicy
                            .isPlaylistLike(track.url)
                    }
                },
                drainRoad = false
            )
        val expansion = if (expandAuto) {
            expandAutoRenditions(
                hoster.hosterName, out, postDeadline
            )
        } else {
            ExpansionOutcome(out, rateLimited = false)
        }
        val processed = if (deferPostProcess) {
            expansion.videos
        } else {
            stripVerifiedInStreamAudio(
                recoverMissingTracks(
                    expansion.videos, postDeadline
                ),
                postDeadline
            )
        }
        Diagnostics.noteAttemptStage("post")
        // A 429 met while parsing a master is a real
        // rate limit on this outcome: the drain stops
        // launching, no Unlock door is earned, and
        // nothing retries behind it.
        val allErrors = if (expansion.rateLimited) {
            errors + HttpException(429)
        } else {
            errors
        }
        return HosterOutcome(
            hoster.hosterName,
            processed,
            dropped, allErrors,
            displayName = hosterDisplayName(hoster),
            deferredVariants = (deferredVariants ||
                deferPostProcess ||
                deadlineDeferred) && out.isNotEmpty(),
            identity = hosterIdentityOf(hoster),
            deadlineDeferred = deadlineDeferred
        )
    }

    // Universal track recovery (1.22.37): app-level and
    // shape-based for every source/title (TrackRecovery).
    // A video missing an audio or subtitle leg (embedded-
    // only included; hard-sub rows only ever gain audio)
    // gets its master candidates tried serially, bounded
    // (<=4 candidates, <=3 needy server groups per hoster,
    // one shared time budget), and only a VERIFIED master
    // (stream URI resolves to the handed variant) donates
    // its renditions. Positive results cache; an empty /
    // unverified result is NEVER cached, so a later retry
    // (unlock, next episode, another server) can succeed.
    // Siblings on the same host inherit the missing leg.
    // Any failure returns videos as-is: recovery never
    // blocks or breaks playback.
    private val masterTrackCache =
        ConcurrentHashMap<String, TrackRecovery.Recovered>()

    /** Negative recovery cache (10 min): an embedded-only
     *  source must not pay the recovery tax every episode
     *  (protected fast playback). */
    private val recoveryNegativeCache =
        ConcurrentHashMap<String, Long>()

    /** Recovery result words per link shape, drained into
     *  Diagnostics by the player's link-list record. No
     *  signed URLs or secrets: host + redacted path shape. */
    val trackRecoveryNotes =
        java.util.Collections.synchronizedList(mutableListOf<String>())

    fun drainTrackRecoveryNotes(): List<String> =
        synchronized(trackRecoveryNotes) {
            val out = trackRecoveryNotes.toList()
            trackRecoveryNotes.clear()
            out
        }

    /** Shared playlist cache (Patch B): full playlist
     *  identity -> (fetched-at, text). Track recovery,
     *  the audio strip and auto-rendition expansion all
     *  read the same master — one fetch serves all
     *  three, never a duplicate master fetch inside
     *  (or near) one post-processing window. Short
     *  life (2 min): signed variant URIs inside a
     *  master rotate, so this dedupes nearby resolves,
     *  it is not a long-lived copy. Only successful
     *  fetches cache; a failure may retry on the next
     *  road.
     *
     *  Identity is the FULL url (query included) plus
     *  the exact request headers (fresh-review P1):
     *  the old host+path key served one query's /
     *  one Referer's playlist to a different query /
     *  Referer on the same path — a different signed
     *  playlist, or another language's master. The
     *  playlist-derived caches below (verified
     *  in-stream audio, recovered master tracks, the
     *  recovery negative cache) key by the same
     *  identity, so the flaw cannot re-enter through
     *  them. */
    private val playlistTextCache =
        ConcurrentHashMap<String, Pair<Long, String>>()

    /** UA a playlist fetch sends when the video states
     *  none — one value for the fetch and its cache
     *  identity, so the two can never drift. */
    private const val PLAYLIST_DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 10; K) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/135.0.0.0 Mobile Safari/537.36"

    /** The header identity a playlist fetch for [video]
     *  actually sends: the video's own headers EXACTLY
     *  as stated; the default User-Agent is added only
     *  when the video states no headers at all — a
     *  stated set without a UA is never completed with
     *  ours (headers exact). */
    private fun playlistHeaderIdentity(
        video: Video
    ): List<Pair<String, String>> {
        val headers = video.headers?.toList().orEmpty()
        return if (headers.isEmpty()) {
            listOf("User-Agent" to PLAYLIST_DEFAULT_UA)
        } else {
            headers
        }
    }

    private fun playlistIdentity(
        fullUrl: String,
        video: Video
    ): String = StreamWalkPolicy.playlistCacheKey(
        fullUrl, playlistHeaderIdentity(video)
    )

    /** One playlist fetch as data: the text (null on
     *  any failure) and the HTTP status when the
     *  server answered one. The status matters: a 429
     *  met here must stop launching and never earn
     *  Unlock — swallowing it as a plain null let the
     *  drain keep asking behind a rate limit. */
    private data class PlaylistFetch(
        val text: String?,
        val httpStatus: Int? = null
    )

    private fun fetchPlaylistText(
        url: okhttp3.HttpUrl,
        video: Video,
        timeoutMs: Long
    ): String? = fetchPlaylistOutcome(
        url, video, timeoutMs
    ).text

    private fun fetchPlaylistOutcome(
        url: okhttp3.HttpUrl,
        video: Video,
        timeoutMs: Long
    ): PlaylistFetch {
        val cacheKey = playlistIdentity(url.toString(), video)
        playlistTextCache[cacheKey]?.let { (atMs, text) ->
            if (System.currentTimeMillis() - atMs <
                120_000L
            ) {
                return PlaylistFetch(text, 200)
            }
            playlistTextCache.remove(cacheKey)
        }
        val fetched = fetchPlaylistTextUncached(
            url, video, timeoutMs
        )
        if (fetched.text != null) {
            if (playlistTextCache.size > 64) {
                playlistTextCache.clear()
            }
            playlistTextCache[cacheKey] =
                System.currentTimeMillis() to fetched.text
        }
        return fetched
    }

    private fun fetchPlaylistTextUncached(
        url: okhttp3.HttpUrl,
        video: Video,
        timeoutMs: Long
    ): PlaylistFetch = try {
        val client = eu.kanade.tachiyomi.network.NetworkHelper.get()
            .client.newBuilder()
            .callTimeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            .connectTimeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        val request = Request.Builder().url(url).apply {
            // Headers exact (see playlistHeaderIdentity).
            val stated = video.headers
            if (stated == null || stated.size == 0) {
                header("User-Agent", PLAYLIST_DEFAULT_UA)
            } else {
                stated.forEach { (n, v) -> header(n, v) }
            }
        }.build()
        client.newCall(request).execute().use { res ->
            if (!res.isSuccessful) {
                return@use PlaylistFetch(null, res.code)
            }
            val stream = res.body?.byteStream()
                ?: return@use PlaylistFetch(null, res.code)
            val buf = ByteArray(262_144); var read = 0
            while (read < buf.size) {
                val n = stream.read(buf, read, buf.size - read)
                if (n < 0) break; read += n
            }
            PlaylistFetch(
                String(buf, 0, read, Charsets.UTF_8)
                    .takeIf { it.isNotBlank() },
                res.code
            )
        }
    } catch (t: Throwable) {
        PlaylistFetch(null)
    }

    /** Verified in-stream audio cache: handed master
     *  full identity (url+headers, P1) -> (checked-at,
     *  rendition host+paths).
     *  Only a successful fetch is cached (10 min); a
     *  failed check keeps the separate track and may
     *  retry next load. */
    private val inStreamAudioCache =
        ConcurrentHashMap<String, Pair<Long, Set<String>>>()

    /**
     * Drop separate-audio entries that are VERIFIED
     * EXT-X-MEDIA renditions of the handed-over master
     * itself (AniHub/KickAssAnime master-only shape):
     * they already play in-stream and the player's
     * embedded-track selection owns them, so prepare()
     * must never merge master + own rendition. The
     * check is a bounded fetch of the handed URL
     * (<=3 distinct masters per hoster, one shared
     * 3.5 s budget, cached) and an exact rendition
     * host+path match — never a directory guess
     * (reviewer P0, 1.22.40: same-directory killed a
     * genuine separate dub; another directory bypassed
     * it). Unverified (fetch failed, variant handed
     * over, rendition not listed) keeps the track:
     * separate dub merges exactly as before.
     */
    private fun stripVerifiedInStreamAudio(
        videos: List<Video>,
        deadlineMs: Long = Long.MAX_VALUE
    ): List<Video> {
        fun playlistish(url: String): Boolean {
            val path = url.trim().toHttpUrlOrNull()
                ?.encodedPath?.lowercase() ?: return false
            return StreamWalkPolicy.isPlaylistLike(url) ||
                !path.substringAfterLast('/').contains('.')
        }
        val candidates = videos.filter { v ->
            v.videoUrl.startsWith("http", true) &&
                v.audioTracks.any { playlistish(it.url) }
        }
        if (candidates.isEmpty()) return videos
        val groups = candidates.groupBy { v ->
            playlistIdentity(v.videoUrl.trim(), v)
        }.values.take(3)
        // Patch B: the caller's shared post-processing
        // deadline IS the budget — no fresh 3.5s here.
        val deadline = deadlineMs
        var result = videos
        for (group in groups) {
            try {
                val probe = group.first()
                val key = playlistIdentity(
                    probe.videoUrl.trim(), probe
                )
                val cached = inStreamAudioCache[key]
                val hostPaths = if (cached != null &&
                    System.currentTimeMillis() - cached.first <
                    600_000L
                ) {
                    cached.second
                } else {
                    val left = deadline -
                        System.currentTimeMillis()
                    if (left <= 400) break
                    val url = probe.videoUrl.trim()
                        .toHttpUrlOrNull() ?: continue
                    val text = fetchPlaylistText(
                        url, probe, minOf(2_500L, left)
                    ) ?: continue
                    val found = TrackRecovery
                        .inStreamAudioHostPaths(
                            text, probe.videoUrl
                        )
                    if (inStreamAudioCache.size > 64) {
                        inStreamAudioCache.clear()
                    }
                    inStreamAudioCache[key] =
                        System.currentTimeMillis() to found
                    found
                }
                if (hostPaths.isEmpty()) continue
                var stripped = 0
                result = result.map { video ->
                    if (playlistIdentity(
                            video.videoUrl.trim(), video
                        ) != key
                    ) {
                        video
                    } else {
                        val kept = video.audioTracks
                            .filterNot { track ->
                                TrackRecovery.isInStreamAudio(
                                    track.url,
                                    video.videoUrl,
                                    hostPaths
                                )
                            }
                        stripped +=
                            video.audioTracks.size - kept.size
                        if (kept.size == video.audioTracks.size) {
                            video
                        } else {
                            VideoAbiCompat.carryVideoState(video, video.copy(audioTracks = kept))
                        }
                    }
                }
                if (stripped > 0) {
                    synchronized(trackRecoveryNotes) {
                        trackRecoveryNotes +=
                            TrackRecovery.redactedShape(
                                probe.videoUrl
                            ) + " verified master as handed " +
                            "over — $stripped audio " +
                            "rendition(s) stay in-stream, " +
                            "separate merge skipped"
                        while (trackRecoveryNotes.size > 24) {
                            trackRecoveryNotes.removeAt(0)
                        }
                    }
                }
            } catch (t: Throwable) {
                // Best-effort only: unverified keeps the
                // separate track, playback never blocks.
            }
        }
        return result
    }

    private fun recoverMissingTracks(
        videos: List<Video>,
        deadlineMs: Long = Long.MAX_VALUE
    ): List<Video> {
        // No classification gate drops a track: a
        // hard-labelled server whose master declares
        // separate subtitle/audio renditions keeps
        // them selectable (viewer can turn them off);
        // hard/soft/dub labels still describe the
        // server, they never erase source facts.
        val needy = videos.filter { v ->
            val path = v.videoUrl.trim().toHttpUrlOrNull()
                ?.encodedPath?.lowercase().orEmpty()
            // Universal (1.22.38): extension-less and
            // query-typed stream URLs count too — only
            // plain media files are exempt. Gating on
            // .m3u8 meant some sources never recovered
            // and left no diagnostics evidence at all.
            !(path.endsWith(".mp4") || path.endsWith(".mkv") ||
                path.endsWith(".webm") || path.endsWith(".ts") ||
                path.endsWith(".avi") || path.endsWith(".mov") ||
                path.endsWith(".flv") || path.endsWith(".wmv") ||
                path.endsWith(".3gp") || path.endsWith(".m4v")) &&
                v.videoUrl.startsWith("http", true) &&
                (v.audioTracks.isEmpty() ||
                    v.subtitleTracks.isEmpty())
        }
        if (needy.isEmpty()) return videos
        // Up to 3 needy server groups (host + directory):
        // other servers in the same hoster still get their
        // own chance instead of one server eating the budget.
        val groups = needy.groupBy { v ->
            val u = v.videoUrl.trim().toHttpUrlOrNull()
            (u?.host ?: "") + "|" +
                (u?.pathSegments?.dropLast(1)?.joinToString("/") ?: "")
        }.values.take(3)
        // Patch B: the caller's shared post-processing
        // deadline IS the budget — no fresh 3.5s here.
        val deadline = deadlineMs
        var result = videos
        for (group in groups) {
          try {
            val probe = group.first()
            val negKey = playlistIdentity(
                probe.videoUrl.trim(), probe
            )
            val negAt = recoveryNegativeCache[negKey]
            if (negAt != null &&
                System.currentTimeMillis() - negAt < 600_000L
            ) {
                continue
            }
            val shape = TrackRecovery.redactedShape(probe.videoUrl)
            var found: TrackRecovery.Recovered? = null
            var note = "no verified master found"
            val isDash = probe.videoUrl.trim().toHttpUrlOrNull()
                ?.encodedPath?.endsWith(".mpd", true) == true
            if (isDash) {
                val dashKey = playlistIdentity(
                    probe.videoUrl.trim(), probe
                )
                val cached = masterTrackCache[dashKey]
                if (cached != null) {
                    found = cached; note = cached.result + " (cached)"
                } else {
                    val left = deadline - System.currentTimeMillis()
                    val text = if (left > 400) {
                        probe.videoUrl.trim().toHttpUrlOrNull()?.let {
                            fetchPlaylistText(it, probe, minOf(3_000L, left))
                        }
                    } else {
                        null
                    }
                    val parsed = text?.let {
                        TrackRecovery.parseDashTracks(it, probe.videoUrl)
                    }
                    if (parsed != null &&
                        (parsed.audio.isNotEmpty() || parsed.subs.isNotEmpty())
                    ) {
                        found = parsed; note = parsed.result
                        if (masterTrackCache.size > 64) masterTrackCache.clear()
                        masterTrackCache[dashKey] = parsed
                    } else if (parsed != null) {
                        note = parsed.result
                    }
                }
            } else {
                for (candidate in TrackRecovery.masterCandidates(probe.videoUrl)) {
                    val candidateKey = playlistIdentity(
                        candidate, probe
                    )
                    val cached = masterTrackCache[candidateKey]
                    if (cached != null) {
                        // Cached positive still must verify
                        // against THIS variant before donating.
                        val variantHp = probe.videoUrl.trim()
                            .toHttpUrlOrNull()
                            ?.let { it.host + it.encodedPath } ?: ""
                        if (variantHp in cached.streamHostPaths &&
                            !TrackRecovery.sameHostPath(
                                candidate, probe.videoUrl
                            )
                        ) {
                            found = cached
                            note = cached.result + " (cached)"
                            break
                        }
                        // Re-verify failed: fall through and
                        // fetch this candidate fresh.
                    }
                    val left = deadline - System.currentTimeMillis()
                    if (left <= 400) {
                        note = "recovery time budget spent"
                        break
                    }
                    val candUrl = candidate.toHttpUrlOrNull() ?: continue
                    val text = fetchPlaylistText(
                        candUrl, probe, minOf(2_500L, left)
                    ) ?: continue
                    val parsed = TrackRecovery.parseVerifiedMaster(
                        text, candidate, probe.videoUrl
                    ) ?: continue
                    if (TrackRecovery.sameHostPath(
                            candidate, probe.videoUrl
                        )
                    ) {
                        // The handed URL IS the master
                        // (AniHub/KickAssAnime master-only
                        // shape, 1.22.34): its EXT-X-MEDIA
                        // renditions already play in-stream.
                        // Donating them back as separate
                        // audio/subtitle files made prepare()
                        // merge master + its own rendition
                        // playlist — the split-merge that
                        // broke AniHub ("link format wasn't
                        // recognised", 1.22.39). Recovery is
                        // only for a DERIVED master whose
                        // renditions the extension dropped.
                        note = "master as handed over — " +
                            "renditions stay in-stream"
                        break
                    }
                    note = parsed.result
                    if (parsed.audio.isNotEmpty() ||
                        parsed.subs.isNotEmpty()
                    ) {
                        found = parsed
                        if (masterTrackCache.size > 64) {
                            masterTrackCache.clear()
                        }
                        masterTrackCache[candidateKey] = parsed
                        break
                    }
                    // Verified but empty: keep looking at
                    // remaining candidates.
                    continue
                }
            }
            synchronized(trackRecoveryNotes) {
                trackRecoveryNotes +=
                    "$shape audio=${probe.audioTracks.size} " +
                    "subs=${probe.subtitleTracks.size} -> $note"
                while (trackRecoveryNotes.size > 24) {
                    trackRecoveryNotes.removeAt(0)
                }
            }
            if (found == null && negKey.isNotBlank()) {
                if (recoveryNegativeCache.size > 128) {
                    recoveryNegativeCache.clear()
                }
                recoveryNegativeCache[negKey] =
                    System.currentTimeMillis()
            }
            val tracks = found ?: continue
            fun hostDir(u: String): String =
                u.trim().toHttpUrlOrNull()?.let {
                    it.host + it.encodedPath.substringBeforeLast('/')
                } ?: ""
            val probeDir = hostDir(probe.videoUrl)
            result = result.map { video ->
                if (hostDir(video.videoUrl) != probeDir) {
                    video
                } else {
                    // Union, never replace: stated tracks
                    // keep their order (first = source
                    // default), recovered sounds and
                    // subtitles the extension dropped are
                    // appended — a video that stated one
                    // sound still gains the master's
                    // other languages. Silent: recovery
                    // failure above already returned the
                    // videos exactly as stated.
                    fun union(
                        stated: List<eu.kanade.tachiyomi
                            .animesource.model.Track>,
                        recovered: List<eu.kanade.tachiyomi
                            .animesource.model.Track>
                    ) = (stated + recovered).distinctBy {
                        it.lang.trim().lowercase() +
                            "|" + it.url
                    }
                    VideoAbiCompat.carryVideoState(video, video.copy(
                        audioTracks = union(
                            video.audioTracks, tracks.audio
                        ),
                        subtitleTracks = union(
                            video.subtitleTracks, tracks.subs
                        )
                    ))
                }
            }
          } catch (t: Throwable) {
            // Recovery is best-effort only.
          }
        }
        return result
    }

    /**
     * One master+pin quality choice as data for the
     * player/UI: play [masterUrl] (never a bare variant
     * URL) with the video track pinned to [height];
     * [height] null is Auto (adaptive, no pin). The
     * Video row itself also carries the master URL and
     * its height as `resolution`, so a row plays
     * correctly even before the pin is applied — the
     * pin only stops ABR drifting off the chosen
     * height. [bandwidth] is the master's declared
     * rate for that height (0 = unstated/Auto).
     */
    data class MasterPin(
        val masterUrl: String,
        val height: Int?,
        val bandwidth: Long = 0L
    ) {
        val isAuto: Boolean get() = height == null
    }

    /** Expansion result: the rows (expanded where a
     *  master declared real heights, the stated row
     *  untouched everywhere else) and whether a 429
     *  stopped the pass — the caller stops launching,
     *  never retries, never offers Unlock for it. */
    data class ExpansionOutcome(
        val videos: List<Video>,
        val rateLimited: Boolean = false
    )

    // Master+pin registry, beside the identity registry
    // and for the same reason: the extension Video shape
    // must not gain fields, and internalData is the
    // extension's opaque data — never overwritten with
    // ours. Exact instance answers first; the dedupe key
    // (height included) is the fallback for rewritten
    // copies, answering only when every live entry
    // agrees. Bounded + TTL-pruned like identity.
    private val masterPinByInstance =
        java.util.Collections.synchronizedMap(
            java.util.IdentityHashMap<
                Video, Pair<MasterPin, Long>>()
        )
    private val masterPinsByKey =
        ConcurrentHashMap<
            String, List<Pair<MasterPin, Long>>>()

    internal fun registerMasterPin(
        video: Video, pin: MasterPin
    ) {
        val now = System.currentTimeMillis()
        synchronized(masterPinByInstance) {
            if (masterPinByInstance.size > 512) {
                masterPinByInstance.entries
                    .sortedBy { it.value.second }
                    .take(
                        masterPinByInstance.size - 512
                    )
                    .map { it.key }
                    .forEach {
                        masterPinByInstance.remove(it)
                    }
            }
            masterPinByInstance[video] = pin to now
        }
        masterPinsByKey.compute(
            videoDedupeKey(video)
        ) { _, old ->
            val live = old.orEmpty().filter {
                now - it.second <= 30 * 60_000L &&
                    it.first != pin
            }
            live + (pin to now)
        }
        if (masterPinsByKey.size > 512) {
            masterPinsByKey.entries
                .filter { entry ->
                    entry.value.all {
                        now - it.second > 30 * 60_000L
                    }
                }
                .forEach {
                    masterPinsByKey.remove(it.key)
                }
        }
    }

    /** The master+pin choice this row is, or null when
     *  it is a plain stated row (separate-Video quality
     *  or an unexpanded master). The player pins
     *  [MasterPin.height] on the master stream; Auto
     *  (height null) clears any pin. */
    fun masterPinFor(video: Video): MasterPin? {
        val now = System.currentTimeMillis()
        synchronized(masterPinByInstance) {
            masterPinByInstance[video]
                ?.takeIf { now - it.second <= 30 * 60_000L }
                ?.let { return it.first }
        }
        val live = masterPinsByKey[videoDedupeKey(video)]
            .orEmpty()
            .filter { now - it.second <= 30 * 60_000L }
        val distinct = live.map { it.first }.distinct()
        return if (distinct.size == 1) {
            distinct.first()
        } else {
            null
        }
    }

    // Parsed-master cache: playlist identity (full URL
    // + exact headers) -> (at, renditions). Same 2-min
    // life as the playlist text cache — signed variant
    // URIs rotate, this dedupes nearby opens, it is not
    // a long-lived copy. A 429 is remembered for 60s
    // per identity so reopening the tab cannot hammer
    // a rate-limited master; other failures are not
    // cached (a later explicit open may succeed).
    private val masterRenditionCache =
        ConcurrentHashMap<
            String,
            Pair<Long, List<
                StreamWalkPolicy.MasterRendition>>>()
    private val masterRateLimitedAt =
        ConcurrentHashMap<String, Long>()

    /**
     * Expand known links' masters into every declared
     * height — the playing server and hand-known rows
     * included, not only drain-pending ones. The
     * Server tab calls this on open with the rows it
     * already holds (playing first), off the main
     * thread; parsing is SERIAL, one master at a time,
     * inside [budgetMs] total, and any 429 stops the
     * pass at once (rows already expanded stand, the
     * rest return stated, [ExpansionOutcome.rateLimited]
     * tells the caller to stop launching and offer no
     * Unlock/retry for it). Headers ride exactly as
     * stated; opaque IDs are never touched — only
     * playlist-like http(s) links are even fetched, and
     * only a verified master (EXT-X-STREAM-INF with
     * heights) makes rows. Every expanded row plays
     * the MASTER with its height pinned
     * ([masterPinFor]); no bare variant URL is ever
     * handed out, so separate audio/subtitle
     * renditions stay in-stream.
     */
    fun expandKnownMasters(
        hosterName: String,
        videos: List<Video>,
        budgetMs: Long = 6_000L
    ): ExpansionOutcome = expandAutoRenditions(
        hosterName, videos,
        System.currentTimeMillis() + budgetMs
    )

    /**
     * All qualities of every master in [videos]: a
     * stated resolution or a "1080p" title no longer
     * refuses expansion (the AniSnatch shape — one
     * 1080p-labelled master hiding 720/360). The label
     * is not evidence about the playlist; the playlist
     * is. A link that is not a master, declares fewer
     * than two heights, or fails to fetch returns its
     * stated row untouched — never a dead row, never
     * an invented height. AnimeX's road is protected
     * by shape, not label: separate-Video qualities
     * that are variant playlists parse to no heights
     * and pass through exactly as stated.
     */
    private fun expandAutoRenditions(
        hosterName: String,
        videos: List<Video>,
        deadlineMs: Long = Long.MAX_VALUE
    ): ExpansionOutcome {
        if (videos.isEmpty()) {
            return ExpansionOutcome(videos)
        }
        val out = mutableListOf<Video>()
        var rateLimited = false
        // Serial, in the caller's order (playing first
        // on the tab-open road): one master parse at a
        // time, never a fan-out against one host.
        for (video in videos) {
            if (rateLimited ||
                System.currentTimeMillis() >
                deadlineMs - 400L
            ) {
                out += video
                continue
            }
            val expanded = try {
                expandAutoMaster(
                    hosterName, video, deadlineMs
                )
            } catch (t: Throwable) {
                null
            }
            if (expanded == null) {
                out += video
            } else {
                out += expanded.videos
                if (expanded.rateLimited) {
                    // ANY 429 stops launching: later
                    // masters in this pass are not
                    // asked, nothing retries, and the
                    // outcome carries the stop upward.
                    rateLimited = true
                }
            }
        }
        return ExpansionOutcome(out, rateLimited)
    }

    private fun expandAutoMaster(
        hosterName: String,
        video: Video,
        deadlineMs: Long = Long.MAX_VALUE
    ): ExpansionOutcome? {
        val masterUrl = video.videoUrl.trim()
            .toHttpUrlOrNull() ?: return null
        // Only playlist-like links are fetched at all;
        // an opaque ID or a plain media file is never
        // asked to be a playlist. Disguised masters
        // (.txt playlist, extension-less) still expand:
        // the fetch verifies EXT-X-STREAM-INF heights
        // before any row is made.
        if (!StreamWalkPolicy.isPlaylistLike(video.videoUrl)) {
            return null
        }
        val identity = playlistIdentity(
            masterUrl.toString(), video
        )
        val now = System.currentTimeMillis()
        masterRateLimitedAt[identity]?.let { atMs ->
            if (now - atMs < 60_000L) {
                return ExpansionOutcome(
                    listOf(video), rateLimited = true
                )
            }
            masterRateLimitedAt.remove(identity)
        }
        val cached = masterRenditionCache[identity]
            ?.takeIf { now - it.first < 120_000L }
            ?.second
        val renditions = cached ?: run {
            val timeoutMs = (
                deadlineMs - System.currentTimeMillis()
                ).coerceAtLeast(400L)
            // Headers exact inside the fetch; the shared
            // playlist cache means recovery/strip/expand
            // never fetch one master twice nearby.
            val fetched = fetchPlaylistOutcome(
                masterUrl, video, timeoutMs
            )
            if (fetched.httpStatus == 429) {
                if (masterRateLimitedAt.size > 64) {
                    masterRateLimitedAt.clear()
                }
                masterRateLimitedAt[identity] =
                    System.currentTimeMillis()
                return ExpansionOutcome(
                    listOf(video), rateLimited = true
                )
            }
            val text = fetched.text ?: return null
            val parsed = StreamWalkPolicy
                .parseMasterRenditions(text)
            if (parsed.isNotEmpty()) {
                if (masterRenditionCache.size > 64) {
                    masterRenditionCache.clear()
                }
                masterRenditionCache[identity] =
                    System.currentTimeMillis() to parsed
            }
            parsed
        }
        val qualityRows = StreamWalkPolicy
            .masterQualityRows(renditions)
        if (qualityRows.isEmpty()) return null
        // Row naming: server + height, stated type /
        // language words kept, the old height/Auto word
        // replaced by this row's own. The stated title
        // is never trusted as the height list.
        val cleanTitle = video.videoTitle.trim()
            .replace(
                Regex(
                    """\b\d{3,4}\s?p\b""",
                    RegexOption.IGNORE_CASE
                ), " "
            )
            .replace(
                Regex("""\bauto\b""", RegexOption.IGNORE_CASE),
                " "
            )
            .replace(Regex("""\s+"""), " ").trim()
        val hosterPart = hosterName.trim()
            .takeIf {
                it.isNotBlank() &&
                    it != Hoster.NO_HOSTER_LIST
            }.orEmpty()
        val baseName = listOf(hosterPart, cleanTitle)
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .joinToString(" ")
            .ifBlank { "Server" }
        val best = renditions.first().height
        val rows = qualityRows.map { row ->
            val label = when {
                row.isAuto -> "Auto"
                // Bandwidth-only variant (no RESOLUTION
                // stated): height carries negative kbps
                // identity; the visible label is the
                // bitrate, never a negative height.
                (row.height ?: 0) < 0 -> {
                    val mbps = -(row.height ?: 0) / 1000.0
                    (if (mbps == mbps.toInt().toDouble()) {
                        mbps.toInt().toString()
                    } else {
                        "%.1f".format(mbps)
                    }) + " Mbps"
                }
                else -> "${row.height}p"
            }
            // Master URL verbatim, height pinned beside
            // it — never the bare variant. Headers,
            // tracks, internalData and every other
            // stated fact ride exactly as given.
            val expanded = VideoAbiCompat.carryVideoState(
                video, video.copy(
                    videoTitle = listOf(baseName, label)
                        .filter { it.isNotBlank() }
                        .joinToString(" "),
                    resolution = row.height,
                    bitrate = row.bandwidth
                        .takeIf { it > 0 }?.toInt()
                        ?: video.bitrate,
                    preferred = !row.isAuto &&
                        row.height == best &&
                        video.preferred
                )
            )
            registerMasterPin(
                expanded,
                MasterPin(
                    masterUrl = video.videoUrl,
                    height = row.height,
                    bandwidth = row.bandwidth
                )
            )
            expanded
        }
        Diagnostics.noteWalkRecord(
            "master-expand server=" +
                hosterPart.ifBlank { "-" } +
                " shape=" +
                Diagnostics.linkShapeClass(video.videoUrl) +
                " heights=" +
                renditions.joinToString(",") {
                    it.height.toString()
                } +
                " decision=master+pin"
        )
        return ExpansionOutcome(rows)
    }

}
