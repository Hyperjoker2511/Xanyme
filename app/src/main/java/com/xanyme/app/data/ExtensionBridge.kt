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

/** One unresolved variant kept beside its slot
 *  (tap-to-load): the representative played / the
 *  candidate deadline cut the sweep, and this exact
 *  video was NOT resolved and NOT hidden. Its row
 *  stays visible; a tap resolves exactly it through
 *  [ExtensionBridge.resolveVariantManual]. */
data class PendingVariant(
    val slotId: String,
    val video: Video,
    val label: String = ""
)

/** Header names playback must never send as stated
 *  (1.23.33): Host/Range/Content-Length/Connection
 *  are owned by the HTTP stack per request (a stated
 *  Range also breaks HLS segment reads), and a stated
 *  Accept-Encoding defeats OkHttp's transparent gzip
 *  / range handling. Extensions copying browser or
 *  embed headers hand these over regularly. */
private val STRIPPED_STREAM_HEADERS = setOf(
    "host", "range", "content-length",
    "connection", "accept-encoding"
)

/** Sanitise extension-stated stream headers at
 *  prepare (1.23.33). Pure. Strips the stack-owned
 *  names above, drops invalid entries (blank or
 *  non-token name, blank value, CR/LF/control bytes
 *  in the value — OkHttp would throw on those and
 *  kill the whole prepare), merges repeated Cookie
 *  entries (case variants included) into one
 *  "; "-joined header with exact-duplicate cookie
 *  pairs dropped, and folds other case-variant
 *  duplicates to the last value under the first
 *  casing seen. Order of first appearance is kept;
 *  every other header rides byte-exact. */
internal fun sanitiseStreamHeaders(
    headers: Map<String, String>
): Map<String, String> {
    val tokenChars =
        "!#$%&'*+-.^_`|~" +
            "abcdefghijklmnopqrstuvwxyz" +
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    val out = LinkedHashMap<String, String>()
    val keyByLower = HashMap<String, String>()
    for ((rawName, rawValue) in headers) {
        val name = rawName.trim()
        val value = rawValue.trim()
        if (name.isEmpty() ||
            name.any { it !in tokenChars }
        ) {
            continue
        }
        if (value.isEmpty() || value.any {
                (it.code < 0x20 && it != '\t') ||
                    it.code == 0x7f
            }
        ) {
            continue
        }
        val lower = name.lowercase()
        if (lower in STRIPPED_STREAM_HEADERS) continue
        val existingKey = keyByLower[lower]
        if (existingKey == null) {
            keyByLower[lower] = name
            out[name] = value
        } else if (lower == "cookie") {
            val pairs = (out.getValue(existingKey)
                .split(';') + value.split(';'))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            out[existingKey] = pairs.joinToString("; ")
        } else {
            out[existingKey] = value
        }
    }
    return out
}

/** Health-memory write gate (1.23.33). Pure. A
 *  playable answer is remembered-working from any
 *  road; a FAILURE strike lands only from a
 *  manual/tap road — details listing, prefetch and
 *  the self-test probe (manual=false) must not
 *  brand a server dead for a listing-time miss.
 *  429 / never-tried / timeout-only /
 *  deadline-deferred never record either way. */
internal fun healthOutcomeRecordable(
    playable: Boolean,
    manual: Boolean,
    detailsOnly: Boolean,
    rateLimited: Boolean,
    neverTried: Boolean,
    timedOut: Boolean,
    deadlineDeferred: Boolean,
    placeholderOnly: Boolean = false,
    // Creator origin of the outcome (1.23.37
    // review): when stated it outranks the
    // manual/details flags — a raced details or
    // load-all outcome a tap joined never
    // strikes as a tap, and a manual load-all
    // (origin LOAD_ALL) never strikes either.
    // Null keeps the legacy flag reading exactly.
    origin: StreamWalkPolicy.RoadOrigin? = null
): Boolean {
    if (rateLimited || neverTried || timedOut ||
        deadlineDeferred || placeholderOnly
    ) {
        return false
    }
    if (playable) return true
    if (origin != null) {
        return StreamWalkPolicy.strikeAllowed(
            origin, timedOut, rateLimited
        ) && !detailsOnly
    }
    return manual && !detailsOnly
}

/** Listing-time FAILED gate (1.23.33). Pure. A
 *  timeout-only answer and a source-stated ERROR
 *  at listing time are NOT proven dead: their rows
 *  stay tappable pending (deferred-only, so the
 *  automatic details fill does not re-ask behind
 *  the viewer's back; a tap / manual Load all
 *  re-asks fresh) instead of FAILED-sticky, which
 *  the automatic fill never re-asked. Only a real
 *  failure answer parks FAILED from the walk. */
internal fun listingParksFailed(
    videosEmpty: Boolean,
    deadlineDeferred: Boolean,
    rateLimited: Boolean,
    timedOutOnly: Boolean,
    statedError: Boolean
): Boolean =
    videosEmpty && !deadlineDeferred &&
        !rateLimited && !timedOutOnly && !statedError

/** Normalized track identity for recovery/merge
 *  dedupe (1.23.37). Pure. Language is trimmed /
 *  lower-cased and the address is canonicalised
 *  for COMPARISON only (scheme/host case, default
 *  port and relative-vs-absolute forms of one
 *  rendition collapse); the kept track's own URL
 *  is never rewritten by this key, and a signed
 *  query still differs byte for byte. */
internal fun normalizedTrackDedupeKey(
    lang: String,
    url: String,
    baseUrl: String? = null
): String {
    val raw = url.trim()
    val absolute = normalizeUrlForPlayback(raw, baseUrl)
        ?: raw
    val canonical = absolute.toHttpUrlOrNull()
        ?.toString() ?: absolute
    return lang.trim().lowercase() + "|" + canonical
}

/** Quality-tap fresh-resolve decision (1.23.37).
 *  Pure. An initialized variant with a usable,
 *  unsigned address is final and plays as stated.
 *  An initialized PLACEHOLDER (no usable address)
 *  must still resolve — initialized never dresses
 *  a placeholder as unusable — and an initialized
 *  SIGNED address resolves fresh on the tap (the
 *  kept copy may have aged), with the signed
 *  original kept only as the fallback when the
 *  fresh resolve gives nothing usable. An
 *  uninitialized variant always resolves. */
internal fun variantNeedsFreshResolve(
    initialized: Boolean,
    originalUrl: String?
): Boolean = when {
    originalUrl.isNullOrBlank() -> true
    StreamWalkPolicy.looksSignedUrl(originalUrl) -> true
    else -> !initialized
}

/** Placeholder-only outcome (1.23.37 review):
 *  stated variants kept for their tap, nothing
 *  playable yet, and NO dropped/failure verdict
 *  was earned. Such an answer is pending /
 *  deferred on EVERY road (details, manual,
 *  donor, self-test) — never FAILED, never a
 *  health strike, never a parked dropped row.
 *  A real resolve failure carries a dropped row
 *  and still fails exactly as before. Pure. */
internal fun isPlaceholderOnlyOutcome(
    videosEmpty: Boolean,
    pendingVariantsEmpty: Boolean,
    droppedEmpty: Boolean
): Boolean =
    videosEmpty && !pendingVariantsEmpty && droppedEmpty

/** Representative-choice initialized fact
 *  (1.23.37 review): only an initialized variant
 *  with a usable UNSIGNED address counts as
 *  ready-to-play for the tie-break. An
 *  initialized placeholder (no usable address)
 *  or signed address (may have aged, resolves
 *  fresh on tap) passes false, so it never wins
 *  the representative slot over a variant that
 *  can actually play as stated. Pure. */
internal fun representativeInitialized(
    initialized: Boolean,
    normalizedUrl: String?
): Boolean =
    initialized && !normalizedUrl.isNullOrBlank() &&
        !StreamWalkPolicy.looksSignedUrl(normalizedUrl)

/** Deadline for the legs BEFORE the verified
 *  in-stream-audio strip (1.23.37 review): the
 *  strip is correctness (a master plus its own
 *  rendition breaks playback), so expansion /
 *  recovery may not eat the whole shared
 *  deadline and leave it nothing — they stop
 *  [reserveMs] early and the strip keeps that
 *  slice. Only when the remaining window is
 *  comfortably larger than the reserve plus the
 *  strip's own 400ms floor; a tiny window is
 *  left whole (the strip then runs cache-only,
 *  exactly as before). Pure. */
internal fun preStripDeadlineMs(
    nowMs: Long,
    deadlineMs: Long,
    reserveMs: Long = 900L
): Long =
    if (deadlineMs - nowMs > reserveMs + 400L) {
        deadlineMs - reserveMs
    } else {
        deadlineMs
    }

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
        // Name + carried titles only: internalData
        // is opaque extension state, never parsed.
        StreamWalkPolicy.hosterDisplayLabel(
            hoster.hosterName,
            hoster.videoList.orEmpty().map { it.videoTitle }
        )

    /** Typed identity of one hoster (1.23.18), derived
     *  ONE way for outcome, late arrival and VideoLink. */
    private fun hosterIdentityOf(hoster: Hoster): HosterIdentity =
        // Name + carried titles only: internalData /
        // memo are opaque, never parsed for type or
        // language (1.23.27).
        StreamWalkPolicy.hosterIdentity(
            hoster.hosterName,
            hoster.videoList.orEmpty().map { it.videoTitle }
        ).copy(slotId = hosterKey(hoster))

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

    /** Master+pin identity segment: master address
     *  + pinned height (or Auto) + bandwidth, or
     *  blank for a plain stated row. */
    internal fun masterPinKey(pin: MasterPin?): String =
        pin?.let {
            it.masterUrl + ":" +
                (it.height?.toString() ?: "auto") +
                ":" + it.bandwidth + ":" +
                it.identity + ":" + it.codecs +
                ":" + it.audioGroup + ":" +
                it.subtitlesGroup
        }.orEmpty()

    /** Identity-aware key of one video (gate P1-3):
     *  full dedupe facts + hoster identity (slot
     *  and display included) + master pin, so
     *  twins and Auto/pinned rows never collapse. */
    internal fun videoIdentityKey(
        video: Video, identity: HosterIdentity
    ): String = StreamWalkPolicy.videoIdentityKey(
        videoDedupeKey(video), identity.key,
        masterPinKey(masterPinFor(video))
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
            // Slot twins stay distinct entries; a
            // re-register of the SAME slot replaces
            // its older copy (display may have been
            // refined), never a twin's. Slotless
            // identities replace by full key only.
            val live = old.orEmpty().filter {
                now - it.second <= 30 * 60_000L &&
                    it.first.key != identity.key &&
                    (identity.slotId.isBlank() ||
                        it.first.slotId != identity.slotId)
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
                video.audioTracks.map { it.lang }
            )
        // Height rides in the key: master+pin quality
        // rows share ONE master URL and differ only by
        // pinned height — without it every height (and
        // Auto) collapsed into one row.
        // Full stated facts ride too (1.23.37
        // review): bitrate, exact headers (name
        // case is not identity, values are), stated
        // type/MIME and initialized — two rows
        // differing in any of them are different
        // choices (a Cookie twin, an uninitialized
        // placeholder beside its finished copy, a
        // bandwidth twin at one height) and dedupe
        // must never collapse one away. Slot and
        // pin ride in videoIdentityKey beside this.
        val headers = video.headers?.let { stated ->
            stated.names().flatMap { name ->
                stated.values(name).map { value ->
                    name.trim().lowercase() + "=" +
                        value.trim()
                }
            }.sorted().joinToString(",")
        }.orEmpty()
        return video.videoUrl + "|" + video.videoTitle +
            "|h:" + (video.resolution?.toString() ?: "auto") +
            "|br:" + (video.bitrate?.toString() ?: "") +
            "|lang:" + languages +
            "|sub:" + tracks(video.subtitleTracks) +
            "|aud:" + tracks(video.audioTracks) +
            "|hdr:" + headers +
            "|type:" + video.type.name +
            "/" + video.mimeType.orEmpty()
                .trim().lowercase() +
            "|init:" + video.initialized +
            // Full identity (1.23.38): codec/action
            // facts often ride only in internalData
            // or memo; status/preferred/page differ
            // = different choice, never collapsed.
            "|data:" + video.internalData +
            "|memo:" + video.memo.toString() +
            "|status:" + video.status.name +
            "|pref:" + video.preferred +
            "|page:" + video.videoPageUrl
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
            // Unstated-identity fallback, pin segment
            // included exactly as the returned key
            // carried it.
            val unstatedKey = videoIdentityKey(
                video, HosterIdentity()
            )
            return unstatedKey in returned
        }
        // Creator-origin park gate (1.23.37
        // review): a details/load-all outcome parks
        // no dropped row, whoever joined it; the
        // server stays tappable pending. Playable
        // videos park from every origin.
        val parkDropped = if (
            StreamWalkPolicy.parkDroppedAllowed(
                outcome.origin
            )
        ) {
            outcome.dropped
        } else {
            emptyList()
        }
        val candidates = outcome.videos
            .filter { !alreadyReturned(it) }
        val rewritten = if (candidates.isEmpty()) {
            candidates
        } else {
            LocalProxyServers.startAndRewrite(
                createServer = {
                    (source as? AnimeHttpSource)
                        ?.createHttpServer()
                },
                videos = candidates
            )
        }
        // Identity + pin ride the rewritten copies
        // BEFORE the second already-returned check,
        // so a pinful returned key matches its
        // rewritten twin instead of parking a copy.
        rewritten.zip(candidates).forEach {
            (video, original) ->
            registerHosterIdentity(
                video, outcome.identity
            )
            masterPinFor(original)?.let { pin ->
                registerMasterPin(video, pin)
            }
        }
        val fresh = rewritten
            .filter { !alreadyReturned(it) }
        // Raw signed playable links are NEVER parked
        // (1.23.37): a signed copy merged minutes
        // later on retry / switch-back is an aged or
        // single-use link dressed as fresh. It still
        // publishes live below — Quality merges it
        // NOW, while it is fresh, and its tap
        // prepares / fresh-resolves it — but no
        // stored copy survives this moment. A
        // local-proxy rewrite is not signed and
        // parks exactly as before. Signed AUDIO /
        // SUBTITLE track addresses age the same way
        // (review): the parked copy keeps the
        // unsigned video but drops its signed
        // tracks; the live publish below keeps
        // every track exactly as stated, fresh.
        fun parkCopy(video: Video): Video? {
            if (StreamWalkPolicy
                    .looksSignedUrl(video.videoUrl)
            ) {
                return null
            }
            val subs = video.subtitleTracks.filter {
                !StreamWalkPolicy.looksSignedUrl(it.url)
            }
            val audios = video.audioTracks.filter {
                !StreamWalkPolicy.looksSignedUrl(it.url)
            }
            return if (subs.size ==
                video.subtitleTracks.size &&
                audios.size == video.audioTracks.size
            ) {
                video
            } else {
                VideoAbiCompat.carryVideoState(
                    video,
                    video.copy(
                        subtitleTracks = subs,
                        audioTracks = audios
                    )
                ).also { copy ->
                    // Pin identity rides the parked
                    // copy, so merge dedupe tells
                    // Auto from a pinned height.
                    masterPinFor(video)?.let { pin ->
                        registerMasterPin(copy, pin)
                    }
                }
            }
        }
        val parkable = fresh.mapNotNull { parkCopy(it) }
        if (parkable.isNotEmpty() ||
            parkDropped.isNotEmpty()
        ) {
            lateByKey.merge(
                key,
                Parked(
                    parkable, parkDropped, now,
                    parkable.map { outcome.identity }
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
                    .mapNotNull { (video, identity) ->
                        parkCopy(video)?.let {
                            it to identity
                        }
                    }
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
        if (fresh.isNotEmpty() || parkDropped.isNotEmpty()) {
            _lateArrivals.tryEmit(
                LateArrival(
                    seq = lateSeq.incrementAndGet(),
                    sourceId = source.id,
                    sourceName = source.name,
                    episodeUrl = episode.url,
                    hosterName = outcome.hosterName,
                    videos = fresh,
                    dropped = parkDropped,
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

    /** Stated height from a title: 1080p, 1280x720,
     *  or a bare known height token (720). One parser
     *  for stated variants so dimension/bare titles
     *  never lose 720p (1.23.31). */
    internal fun statedHeightFromTitle(
        title: String
    ): Int? {
        // Any stated height counts (420p/540p too);
        // bare tokens keep a known set incl. 420/540
        // to avoid year/number false positives.
        Regex("""\b(\d{3,4})\s?p\b""", RegexOption.IGNORE_CASE)
            .find(title)?.groupValues?.get(1)
            ?.toIntOrNull()?.takeIf { it in 144..4320 }
            ?.let { return it }
        Regex("""\b\d{3,4}\s*[xX×]\s*(\d{3,4})\b""")
            .find(title)?.groupValues?.get(1)
            ?.toIntOrNull()?.takeIf { it in 144..4320 }
            ?.let { return it }
        return Regex("""\b(2160|1440|1080|720|576|540|480|420|360|320|270|240|144)\b""")
            .find(title)?.groupValues?.get(1)
            ?.toIntOrNull()
    }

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
        // Details fill pause (1.23.30): playback
        // buffering pauses NEW details launches;
        // in-flight slots finish. Set by the player.
        @Volatile var detailsPaused: Boolean = false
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

        // Slot state BESIDE the extension object
        // (1.23.27): listed / not-tried / failed /
        // ready / playing lives in this ledger,
        // never written onto hoster.status — our
        // failure must not poison the extension's
        // object for its next reuse.
        val ledger = StreamWalkPolicy.SlotLedger()

        init {
            hosters.forEach {
                ledger.register(hosterKey(it))
            }
        }

        fun accounting():
            StreamWalkPolicy.SlotAccounting =
            ledger.accounting()

        fun markSlot(
            hoster: Hoster,
            state: StreamWalkPolicy.SlotState
        ) {
            ledger.mark(hosterKey(hoster), state)
        }

        /** THE playing slot: demotes every other
         *  playing slot to ready (playing <= 1).
         *  First-frame only (1.23.29) — extraction
         *  success marks ready + candidate below. */
        fun markPlaying(hoster: Hoster) {
            ledger.markPlaying(hosterKey(hoster))
        }

        @Volatile var candidatePlayingSlotId: String = ""

        /** Extraction landed: ready, and the candidate
         *  noteFirstFrame will promote to playing. */
        fun markReadyCandidate(hoster: Hoster) {
            candidatePlayingSlotId = hosterKey(hoster)
            ledger.mark(
                hosterKey(hoster),
                StreamWalkPolicy.SlotState.READY
            )
        }

        // Unresolved variants kept beside their slot,
        // never hidden and never auto-resolved: a tap
        // on the variant row resolves exactly it.
        val pendingVariantsBySlot =
            ConcurrentHashMap<String, MutableList<PendingVariant>>()

        fun addPendingVariants(
            hoster: Hoster,
            videos: List<Video>
        ) {
            if (videos.isEmpty()) return
            val slot = hosterKey(hoster)
            val list = pendingVariantsBySlot
                .computeIfAbsent(slot) {
                    java.util.Collections
                        .synchronizedList(mutableListOf())
                }
            synchronized(list) {
                for (video in videos) {
                    val variant = PendingVariant(
                        slot, video,
                        video.videoTitle.ifBlank {
                            hosterDisplayName(hoster)
                        }
                    )
                    // Full-fact dedupe (1.23.37
                    // review): URL+title alone
                    // collapsed variants differing
                    // in audio/subtitle tracks,
                    // bitrate, headers, type or
                    // initialized — each is a
                    // different tappable choice.
                    // Identity key carries all of
                    // it plus this slot and pin.
                    val identity =
                        hosterIdentityOf(hoster)
                    if (list.none {
                            it.video === video ||
                                videoIdentityKey(
                                    it.video, identity
                                ) == videoIdentityKey(
                                    video, identity
                                )
                        }
                    ) {
                        list += variant
                    }
                }
            }
        }

        fun pendingVariants(
            slotId: String
        ): List<PendingVariant> =
            pendingVariantsBySlot[slotId]?.let {
                synchronized(it) { it.toList() }
            }.orEmpty()

        /** Every slot's stated variants as Quality
         *  details (1.23.30): resolution field first,
         *  else the height the title itself states;
         *  bitrate and track languages verbatim.
         *  Nothing is resolved or fetched here. */
        fun statedVariantsBySlot():
            Map<String, List<StatedVariant>> =
            pendingVariantsBySlot.entries
                .associate { (slotId, list) ->
                    slotId to synchronized(list) {
                        list.map { variant ->
                            val video = variant.video
                            StatedVariant(
                                slotId = slotId,
                                height = video.resolution
                                    ?.takeIf { it > 0 }
                                    ?: statedHeightFromTitle(
                                        video.videoTitle
                                    ),
                                bitrate = video.bitrate
                                    ?.takeIf { it > 0 },
                                title = video.videoTitle,
                                audioLanguages =
                                    video.audioTracks
                                        .map { it.lang }
                                        .filter {
                                            it.isNotBlank()
                                        }
                                        .distinct(),
                                subtitleLanguages =
                                    video.subtitleTracks
                                        .map { it.lang }
                                        .filter {
                                            it.isNotBlank()
                                        }
                                        .distinct()
                            )
                        }
                    }
                }.filterValues { it.isNotEmpty() }

        fun removePendingVariant(
            slotId: String,
            video: Video
        ) {
            val list = pendingVariantsBySlot[slotId]
                ?: return
            synchronized(list) {
                list.removeAll { it.video === video }
                if (list.isEmpty()) {
                    pendingVariantsBySlot.remove(slotId, list)
                }
            }
        }

        fun hasPendingVariants(): Boolean =
            pendingVariantsBySlot.values.any { it.isNotEmpty() }

        // A 429 this exact slot / host actually met
        // (1.23.27): only this may plain-wait a
        // manual tap of that server. A source-wide
        // breaker from elsewhere never refuses an
        // untouched server.
        private val rateLimitedUntilBySlot =
            ConcurrentHashMap<String, Long>()
        private val rateLimitedUntilByHost =
            ConcurrentHashMap<String, Long>()

        fun noteRateLimited(
            hoster: Hoster, waitSeconds: Long
        ) {
            val until = System.currentTimeMillis() +
                waitSeconds.coerceAtLeast(1L) * 1_000L
            rateLimitedUntilBySlot[hosterKey(hoster)] =
                until
            val host = StreamWalkPolicy
                .urlHost(hoster.hosterUrl)
            if (host.isNotBlank()) {
                rateLimitedUntilByHost[host] = until
            }
        }

        /** Plain wait for a hand tap of THIS server:
         *  its own / its host's real 429 only. */
        fun manualTapWaitSeconds(hoster: Hoster): Long {
            val now = System.currentTimeMillis()
            fun left(until: Long?): Long =
                if (until == null || until <= now) {
                    0L
                } else {
                    (until - now + 999L) / 1_000L
                }
            return StreamWalkPolicy.manualTapWaitSeconds(
                left(rateLimitedUntilBySlot[hosterKey(hoster)]),
                left(
                    rateLimitedUntilByHost[
                        StreamWalkPolicy.urlHost(
                            hoster.hosterUrl
                        )
                    ]
                )
            )
        }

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
            // Deferred-variant hosters stay VISIBLE:
            // their unresolved variants are tappable
            // rows, never hidden behind the working
            // representative. Failed hosters show from
            // the failed queue below.
            val pending = queue.snapshot()
            val failed = failedQueue.snapshot()
            val all = (pending + failed)
                .distinctBy { hosterKey(it) }
            val labels = StreamWalkPolicy.uniqueHosterLabels(
                identities = all.map { hosterKey(it) },
                labels = all.map {
                    StreamWalkPolicy.hosterDisplayLabel(
                        it.hosterName,
                        it.videoList.orEmpty()
                            .map { v -> v.videoTitle }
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
            // State beside the object, never on it.
            deferredOnlyKeys.remove(key)
            ledger.mark(
                key, StreamWalkPolicy.SlotState.FAILED
            )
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
            hosters.forEach { hoster ->
                val key = hosterKey(hoster)
                val current = ledger.stateOf(key)
                if (current == null) {
                    ledger.register(key)
                } else if (
                    current ==
                    StreamWalkPolicy.SlotState.FAILED
                ) {
                    // Explicitly pending again: pending
                    // word wins over the older failure.
                    // Ready/playing is never downgraded
                    // by a deferred-variant re-add.
                    ledger.mark(
                        key,
                        StreamWalkPolicy.SlotState
                            .NOT_TRIED
                    )
                }
            }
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
            ledger.restore(
                key,
                deferredOnly = key in deferredOnlyKeys
            )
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
                // Answered: ready beside the object.
                // A later exact outcome (playing /
                // failed / restored) overwrites this.
                ledger.mark(
                    it, StreamWalkPolicy.SlotState.READY
                )
            }
        }

        fun isEmpty(): Boolean =
            queue.isEmpty() && failedQueue.isEmpty() &&
                !hasPendingVariants()
    }

    // Stable slot identity (1.23.27): the slot is
    // pinned to the hoster OBJECT when its list
    // lands — original index + unparsed opaque
    // fingerprint (policy hosterPendingKey) — and
    // never recomputed from mutable facts after.
    // Twins identical in every stated fact keep
    // distinct slots by index; extraction filling
    // videoList, a status flip, or a re-sort cannot
    // rename, merge or half-show a slot. Weak keys:
    // a superseded episode's hosters fall out alone.
    private val hosterIndexByInstance =
        java.util.Collections.synchronizedMap(
            java.util.WeakHashMap<Hoster, Int>()
        )
    private val slotByInstance =
        java.util.Collections.synchronizedMap(
            java.util.WeakHashMap<Hoster, String>()
        )
    private val unregisteredSlotSeq =
        java.util.concurrent.atomic.AtomicLong(0L)

    private fun noteHosterIndices(hosters: List<Hoster>) {
        // Lock order slot -> index, as in hosterKey.
        synchronized(slotByInstance) {
        synchronized(hosterIndexByInstance) {
            hosters.forEachIndexed { index, hoster ->
                // First registration wins for this
                // object: a sorted copy is a new
                // object and registers at its sorted
                // position; the same object re-listed
                // keeps the slot its rows already use.
                if (hoster !in hosterIndexByInstance) {
                    hosterIndexByInstance[hoster] = index
                }
                if (hoster !in slotByInstance) {
                    slotByInstance[hoster] =
                        StreamWalkPolicy.hosterPendingKey(
                            hoster.hosterName,
                            hoster.hosterUrl,
                            hoster.internalData,
                            emptyList(),
                            hosterIndex =
                                hosterIndexByInstance[hoster]
                                    ?: index,
                            memoText = hoster.memo.toString()
                        )
                }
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
     *  may still retry it. The state lives in the
     *  pending ledger beside the object. */
    private fun statusErrorVerdict() =
        StreamWalkPolicy.FailedServerVerdict(
            StreamWalkPolicy.ServerFault.SERVER,
            "Server reported an error",
            retryable = true
        )

    private fun hosterKey(hoster: Hoster): String =
        synchronized(slotByInstance) {
            slotByInstance.getOrPut(hoster) {
                val index = hosterIndexOf(hoster)
                if (index >= 0) {
                    StreamWalkPolicy.hosterPendingKey(
                        hoster.hosterName,
                        hoster.hosterUrl,
                        hoster.internalData,
                        emptyList(),
                        hosterIndex = index,
                        memoText = hoster.memo.toString()
                    )
                } else {
                    // Never list-registered: a unique
                    // slot for this object alone, so an
                    // identical twin can never merge
                    // into it.
                    "slot:obj:" +
                        unregisteredSlotSeq
                            .incrementAndGet() + "|" +
                        StreamWalkPolicy.hosterPendingKey(
                            hoster.hosterName,
                            hoster.hosterUrl,
                            hoster.internalData,
                            emptyList(),
                            hosterIndex = -1,
                            memoText = hoster.memo.toString()
                        )
                }
            }
        }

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
        // from hosterName / carried titles only —
        // internalData / memo are opaque, never mined.
        // A generic Sub is "sub", never dressed as soft.
        val type: String = "",
        // Status words the source stated for this
        // server (hosterName / hoster status), or ""
        // when it stated none.
        val statusText: String = "",
        // Slot state beside the object, as data:
        // "not_tried" / "loading" / "failed" /
        // "ready" / "playing". A loading row is being
        // asked right now; tapping it joins that
        // extraction, never starts a second one.
        val slotState: String = "",
        val loading: Boolean = false,
        // Unresolved variants kept for this slot:
        // visible, tappable, resolved one by one on
        // tap — never hidden, never auto-loaded.
        val deferredVariantCount: Int = 0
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

    // Last slot accounting per source+episode
    // (1.23.27), kept after the pending set itself
    // empties so Diagnostics / UI can always assert
    // listed = ready + notTried + failed + playing.
    private val accountingByKey = ConcurrentHashMap<
        String, StreamWalkPolicy.SlotAccounting>()

    /** Slot accounting for this episode's server
     *  list, or null when no list was ever stored. */
    fun serverSlotAccounting(
        sourceId: Long, episodeUrl: String
    ): StreamWalkPolicy.SlotAccounting? {
        val key = "$sourceId|$episodeUrl"
        return livePending(key)?.accounting()
            ?: accountingByKey[key]
    }

    private fun noteAccounting(key: String) {
        val pending = pendingByKey[key] ?: return
        val accounting = pending.accounting()
        if (accountingByKey.size > 32) {
            accountingByKey.keys
                .filter { it != key }
                .take(accountingByKey.size - 32)
                .forEach { accountingByKey.remove(it) }
        }
        accountingByKey[key] = accounting
    }

    /** Accounting line into Diagnostics notes. */
    private fun noteAccountingLine(
        key: String, sourceName: String
    ) {
        noteAccounting(key)
        accountingByKey[key]?.let { accounting ->
            noteAttemptTiming(
                sourceName, "server slots", 0L,
                accounting.line()
            )
        }
    }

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
        noteAccounting(key)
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
        val deadlineAtMs: Long,
        // Creator origin, stamped at registration
        // so a joining road knows whose outcome
        // it is about to read before it lands.
        val origin: StreamWalkPolicy.RoadOrigin =
            StreamWalkPolicy.RoadOrigin.SELF_TEST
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
        deadlineAtMs: Long,
        origin: StreamWalkPolicy.RoadOrigin =
            StreamWalkPolicy.RoadOrigin.SELF_TEST
    ) {
        val key = extractionKey(sourceId, episodeUrl, hoster)
        val entry = InFlightExtraction(
            deferred, deadlineAtMs, origin
        )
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
        // (hand pick / walk owning it) stays LISTED as
        // Loading: never dropped from the rows, never
        // dressed failed/ready before its answer, and
        // never extracted a second time — a tap joins
        // the running extraction. Its own road marks
        // the outcome when it lands.
        val loadingHosters = (remaining + failed + answered)
            .distinctBy { hosterKey(it) }
            .filter {
                activeExtraction(source.id, episode.url, it) !=
                    null
            }
        val loadingKeys = loadingHosters
            .map { hosterKey(it) }.toSet()
        val remainingStored = remaining
        val failedStored = failed.filter {
            hosterKey(it) !in loadingKeys
        }
        val answeredStored = answered.filter {
            hosterKey(it) !in loadingKeys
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
        val answeredKeys = answeredStored.map { hosterKey(it) }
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
        if (mergedPending.isEmpty() &&
            mergedFailed.isEmpty() &&
            loadingHosters.isEmpty()
        ) {
            if (existing == null) {
                pendingByKey.remove(key)
                if (answeredStored.isNotEmpty()) {
                    // Accounting without leaving an
                    // empty pending set behind for
                    // identity guessing to pick up.
                    val ready = answeredStored
                        .map { hosterKey(it) }
                        .distinct().size
                    accountingByKey[key] =
                        StreamWalkPolicy.SlotAccounting(
                            listed = ready, ready = ready
                        )
                }
            } else if (answeredStored.isNotEmpty()) {
                existing.removeHosters(answeredStored)
                noteAccounting(key)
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
            if (answeredStored.isNotEmpty()) {
                existing.removeHosters(answeredStored)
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
            answeredStored.forEach { hoster ->
                val slot = hosterKey(hoster)
                if (slot !in remainingKeys) {
                    existing.markSlot(
                        hoster,
                        StreamWalkPolicy.SlotState.READY
                    )
                } else if (
                    slot in existing.deferredOnlyKeys &&
                    existing.ledger.stateOf(slot) !=
                    StreamWalkPolicy.SlotState.PLAYING
                ) {
                    // Answered with deferred variants
                    // still pending: counts once, ready.
                    existing.markSlot(
                        hoster,
                        StreamWalkPolicy.SlotState.READY
                    )
                }
            }
            loadingHosters.forEach { hoster ->
                if (existing.ledger.stateOf(
                        hosterKey(hoster)
                    ) != StreamWalkPolicy.SlotState.PLAYING
                ) {
                    existing.markSlot(
                        hoster,
                        StreamWalkPolicy.SlotState.LOADING
                    )
                }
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
        answeredStored.forEach { hoster ->
            val slot = hosterKey(hoster)
            if (slot !in remainingKeys) {
                stored.markSlot(
                    hoster,
                    StreamWalkPolicy.SlotState.READY
                )
            } else if (
                slot in stored.deferredOnlyKeys &&
                stored.ledger.stateOf(slot) !=
                StreamWalkPolicy.SlotState.PLAYING
            ) {
                stored.markSlot(
                    hoster,
                    StreamWalkPolicy.SlotState.READY
                )
            }
        }
        loadingHosters.forEach { hoster ->
            if (stored.ledger.stateOf(hosterKey(hoster)) !=
                StreamWalkPolicy.SlotState.PLAYING
            ) {
                stored.markSlot(
                    hoster,
                    StreamWalkPolicy.SlotState.LOADING
                )
            }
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
        representativeOnly: Boolean = false,
        // Details-only fill (1.23.30): representative
        // resolves, stated variants kept, and NO
        // post-processing / master-expansion HTTP
        // beyond the extension resolve.
        detailsOnly: Boolean = false,
        // Creator origin stamp (see HosterOutcome):
        // callers name their road; the default
        // derives from the manual/details flags so
        // an unnamed caller keeps its old reading.
        origin: StreamWalkPolicy.RoadOrigin = when {
            detailsOnly ->
                StreamWalkPolicy.RoadOrigin.DETAILS
            manual -> StreamWalkPolicy.RoadOrigin.TAP
            else -> StreamWalkPolicy.RoadOrigin.SELF_TEST
        }
    ): HosterOutcome = try {
        val outcome = fetchHoster(
            source, hoster, budgetMs, expandAuto, manual,
            abandonManual, resolveAllVariants,
            representativeOnly, detailsOnly
        ).also { it.origin = origin }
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
        // Health strike only from a manual/tap
        // road (1.23.33): details listing (1.23.32),
        // prefetch and the self-test probe carry
        // manual=false and must not brand a server
        // dead; a playable answer still records
        // remembered-working from any road.
        if (healthOutcomeRecordable(
                playable = outcome.videos.isNotEmpty(),
                manual = manual,
                detailsOnly = detailsOnly,
                rateLimited = rateLimited,
                neverTried = neverTried,
                timedOut = timedOut,
                deadlineDeferred =
                    outcome.deadlineDeferred,
                // Placeholder-only is pending, not
                // a dead server: no health strike.
                placeholderOnly = isPlaceholderOnlyOutcome(
                    outcome.videos.isEmpty(),
                    outcome.pendingVariants.isEmpty(),
                    outcome.dropped.isEmpty()
                ),
                origin = origin
            )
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
            identity = hosterIdentityOf(hoster),
            origin = origin
        )
    }

    /**
     * NO-OP by design: the automatic details fill
     * (1.23.30) is started by the PLAYER after the
     * first frame through [loadAllServers], never
     * from here, so opening Quality or starting
     * playback extracts nothing by itself and the
     * fill can never slow the first frame.
     * Signature kept so existing callers compile
     * unchanged; every parameter is ignored.
     */
    fun fetchRemaining(
        sourceId: Long, episodeUrl: String,
        preferredType: String? = null,
        preferredLanguage: String? = null,
        mediaId: Int? = null,
        manualOpen: Boolean = false,
        needsSubtitleDonor: Boolean = false,
        autoDelayMs: Long = 0L
    ) {
        // Deliberately empty. See above.
    }

    /** How a details-fill start answered. The
     *  caller must tell "nothing to check" (settle,
     *  auto identity spent) from "a fill is still
     *  unwinding/running" (wait/retry the CAS,
     *  never burn the auto identity — gate P1-4). */
    enum class LoadAllStart {
        STARTED, NOTHING_PENDING, ALREADY_RUNNING
    }

    /** One Load-all progress note for the UI. */
    data class LoadAllProgress(
        val done: Int,
        val total: Int,
        val ready: Int,
        val failed: Int,
        val rateLimited: Boolean = false,
        val stopped: Boolean = false,
        val slotId: String = "",
        val label: String = ""
    )

    /**
     * Details fill / Load all (1.23.30, owner rule
     * superseding tap-only): like other apps, all
     * listed servers show from the start and their
     * DETAILS — quality/type/audio/subtitle facts —
     * fill in the background, then stop. This is
     * NOT a full stream load: each slot extracts
     * once, its representative resolves through the
     * extension, stated variants stay listed and
     * resolve only on their quality tap, and no
     * stream segment or master-expansion HTTP is
     * fetched beyond the extension resolve. Only
     * the watched server plays fully. Bounded
     * concurrency ([StreamWalkPolicy
     * .detailsConcurrency]: weak 1 / normal 2 /
     * powerful 3 max, per-host 1 via
     * [StreamWalkPolicy.DetailsScheduler]);
     * playback buffering pauses new launches
     * ([setDetailsPaused]); a 429 stops ALL further
     * launches at once. The player auto-starts this
     * after the first frame; the Load all / Stop
     * row is the same road as manual retry/stop.
     * [cancelDrain] stops it (leave / episode /
     * source / server switch), restoring in-flight
     * slots to not-tried; closing the panel does
     * NOT stop it. Answers park + publish live
     * through [lateArrivals] like a hand pick.
     * [includeFailedServers] is the manual Load
     * all retry: failed slots are asked again.
     * The AUTOMATIC fill passes false — an
     * already-failed server is never re-asked
     * behind the viewer's back (gate P1-3); it
     * stays named/tappable and manual Load all
     * is its retry. Every exit of a started fill
     * sends a final progress note (gate P1-2).
     * [manual] names the CALLER's origin: the
     * automatic after-first-frame fill passes
     * false, the viewer's Load all tap passes
     * true (manual resolve share; the abandon
     * lane stays background so a hand pick never
     * waits behind it). Origin stays LOAD_ALL
     * either way — a listing road never strikes
     * health, manual or not. Default false keeps
     * existing callers on the automatic reading.
     */
    fun loadAllServers(
        sourceId: Long,
        episodeUrl: String,
        onProgress: (LoadAllProgress) -> Unit = {},
        mediaId: Int? = null,
        includeFailedServers: Boolean = true,
        manual: Boolean = false
    ): LoadAllStart {
        val key = "$sourceId|$episodeUrl"
        val pending = livePending(key)
            ?: return LoadAllStart.NOTHING_PENDING
        // Snapshot the plan up front: exactly these
        // slots, in row order, each once. Slots a
        // hand pick takes meanwhile are skipped by
        // the take below, never double-extracted.
        // labelledPickable is untried + failed; the
        // auto plan drops the failed half here.
        val failedKeys = if (includeFailedServers) {
            emptySet()
        } else {
            pending.failedSnapshot()
                .map { hosterKey(it) }.toSet()
        }
        val planned = pending.labelledPickable()
            .map { it.first }
            .filter {
                val slot = hosterKey(it)
                (includeFailedServers ||
                    slot !in pending.deferredOnlyKeys) &&
                    slot !in failedKeys &&
                    pending.ledger.stateOf(slot) !in
                        setOf(
                            StreamWalkPolicy.SlotState.READY,
                            StreamWalkPolicy.SlotState.PLAYING
                        ) &&
                    (includeFailedServers ||
                        pending.ledger.stateOf(slot) !=
                        StreamWalkPolicy.SlotState.FAILED)
            }
        if (planned.isEmpty()) {
            return LoadAllStart.NOTHING_PENDING
        }
        if (!pending.draining.compareAndSet(false, true)) {
            return LoadAllStart.ALREADY_RUNNING
        }
        // Host lane per slot: the stated hoster
        // host, else the source host (an opaque id
        // shares the source lane, never guessed
        // into a lane of its own) — per-host 1.
        val sourceHost = StreamWalkPolicy.urlHost(
            (pending.source as? AnimeHttpSource)
                ?.baseUrl.orEmpty()
        ).ifBlank { "source:$sourceId" }
        val detailsCap =
            StreamWalkPolicy.detailsConcurrency(
                weak = com.xanyme.app.ui.theme
                    .DeviceTier.weak,
                powerful = com.xanyme.app.ui.theme
                    .DeviceTier.powerful
            )
        val scheduler =
            StreamWalkPolicy.DetailsScheduler(
                planned.map { hoster ->
                    hosterKey(hoster) to
                        StreamWalkPolicy.urlHost(
                            hoster.hosterUrl
                        ).ifBlank { sourceHost }
                },
                detailsCap
            )
        val planTotal = scheduler.total
        val bySlot = planned.associateBy { hosterKey(it) }
        // Outcome-apply is serialised: extraction
        // runs bounded-parallel, but parking /
        // publishing / progress never race.
        val applyLock = Any()
        val epoch = resolveEpochs.current(key)
        fun live(): Boolean =
            epoch == 0L || epochLive(key, epoch)
        pending.drainJob = fillScope.launch {
            val readyCount =
                java.util.concurrent.atomic.AtomicInteger(0)
            val failedCount =
                java.util.concurrent.atomic.AtomicInteger(0)
            val doneCount =
                java.util.concurrent.atomic.AtomicInteger(0)
            // Guaranteed final note (gate P1-2):
            // EVERY exit — normal, epoch superseded,
            // worker throw, cancel, last slot taken
            // by a hand pick — settles the UI's
            // loadAllRunning exactly once from the
            // finally below. Without it the row spun
            // "checking" forever on those exits.
            val abnormalStop =
                java.util.concurrent.atomic
                    .AtomicBoolean(false)
            val finalNoted =
                java.util.concurrent.atomic
                    .AtomicBoolean(false)
            fun noteFinalProgress() {
                if (!finalNoted.compareAndSet(
                        false, true
                    )
                ) {
                    return
                }
                runCatching {
                    synchronized(applyLock) {
                        onProgress(
                            LoadAllProgress(
                                doneCount.get(),
                                planTotal,
                                readyCount.get(),
                                failedCount.get(),
                                rateLimited =
                                    scheduler.rateLimited,
                                stopped =
                                    abnormalStop.get() ||
                                    scheduler.stopped ||
                                    doneCount.get() <
                                    planTotal
                            )
                        )
                    }
                }
            }
            try {
                onProgress(
                    LoadAllProgress(
                        0, planTotal, 0, 0
                    )
                )
                // One slot's details extraction +
                // outcome-apply. Returns true when a
                // 429 was met: the scheduler then
                // stops every further launch.
                suspend fun processSlot(
                    slotId: String
                ): Boolean {
                    val plannedHoster = bySlot[slotId]
                    if (plannedHoster == null) {
                        // Never strand the count: this
                        // slot is settled, note it.
                        doneCount.incrementAndGet()
                        synchronized(applyLock) {
                            onProgress(
                                LoadAllProgress(
                                    doneCount.get(),
                                    planTotal,
                                    readyCount.get(),
                                    failedCount.get(),
                                    slotId = slotId
                                )
                            )
                        }
                        return false
                    }
                    if (pending.manualTapWaitSeconds(
                            plannedHoster
                        ) > 0L
                    ) {
                        // This slot/host really met a
                        // 429: plain wait, ask nothing
                        // behind it — all details
                        // loading stops.
                        doneCount.incrementAndGet()
                        synchronized(applyLock) {
                            onProgress(
                                LoadAllProgress(
                                    doneCount.get(), planTotal, readyCount.get(),
                                    failedCount.get(),
                                    rateLimited = true,
                                    stopped = true,
                                    slotId = slotId,
                                    label = hosterDisplayName(
                                        plannedHoster
                                    )
                                )
                            )
                        }
                        return true
                    }
                    // Join an extraction already running
                    // for this exact slot (hand pick /
                    // walk) instead of extracting twice;
                    // otherwise take the slot out of the
                    // queues so no other road takes it.
                    val shared = activeExtraction(
                        sourceId, episodeUrl, plannedHoster
                    )
                    val hoster: Hoster
                    val outcome: HosterOutcome
                    if (shared != null) {
                        hoster = plannedHoster
                        pending.removeHosters(
                            listOf(plannedHoster)
                        )
                        outcome = try {
                            shared.deferred.await()
                        } catch (e: CancellationException) {
                            if (!kotlinx.coroutines
                                    .currentCoroutineContext()
                                    .isActive
                            ) {
                                pending.restoreFront(hoster)
                                throw e
                            }
                            // Owner cancelled it: not
                            // tried by us, restore and
                            // move on serially.
                            pending.restoreFront(hoster)
                            doneCount.incrementAndGet()
                            synchronized(applyLock) {
                                onProgress(
                                    LoadAllProgress(
                                        doneCount.get(), planTotal,
                                        readyCount.get(), failedCount.get(),
                                        slotId = slotId,
                                        label =
                                            hosterDisplayName(
                                                hoster
                                            )
                                    )
                                )
                                publishPendingServers(key)
                            }
                            return false
                        }
                    } else {
                        val taken = pending
                            .removeBySlot(slotId)
                        if (taken == null) {
                            // A hand pick took it first:
                            // exactly once still holds.
                            // Note it (gate P1-2): as
                            // the last slot this was the
                            // exit that never settled
                            // loadAllRunning.
                            doneCount.incrementAndGet()
                            synchronized(applyLock) {
                                onProgress(
                                    LoadAllProgress(
                                        doneCount.get(),
                                        planTotal,
                                        readyCount.get(),
                                        failedCount.get(),
                                        slotId = slotId,
                                        label =
                                            hosterDisplayName(
                                                plannedHoster
                                            )
                                    )
                                )
                                publishPendingServers(key)
                            }
                            return false
                        }
                        hoster = taken
                        outcome = try {
                            val (deferred, owned) =
                                synchronized(
                                    inFlightExtractions
                                ) {
                                    val racing =
                                        activeExtraction(
                                            sourceId,
                                            episodeUrl,
                                            hoster
                                        )
                                    if (racing != null) {
                                        racing.deferred to
                                            false
                                    } else {
                                        val created =
                                            fillScope.async(
                                                Dispatchers.IO
                                            ) {
                                                fetchHosterGuarded(
                                                    pending.source,
                                                    hoster,
                                                    REMAINING_HOSTER_BUDGET_MS,
                                                    // Details
                                                    // only
                                                    // (1.23.30):
                                                    // representative
                                                    // resolves,
                                                    // stated
                                                    // variants
                                                    // kept for
                                                    // their tap,
                                                    // no master
                                                    // expansion,
                                                    // no post
                                                    // process,
                                                    // background
                                                    // lane so
                                                    // playback /
                                                    // hand picks
                                                    // never wait
                                                    // behind it.
                                                    expandAuto = false,
                                                    manual = manual,
                                                    abandonManual = false,
                                                    resolveAllVariants = false,
                                                    representativeOnly = true,
                                                    detailsOnly = true,
                                                    origin = StreamWalkPolicy
                                                        .RoadOrigin
                                                        .LOAD_ALL
                                                )
                                            }
                                        registerExtraction(
                                            sourceId,
                                            episodeUrl,
                                            hoster,
                                            created,
                                            System
                                                .currentTimeMillis() +
                                                REMAINING_HOSTER_BUDGET_MS,
                                            origin = StreamWalkPolicy
                                                .RoadOrigin
                                                .LOAD_ALL
                                        )
                                        created to true
                                    }
                                }
                            try {
                                deferred.await()
                            } catch (
                                e: CancellationException
                            ) {
                                if (owned) {
                                    deferred.cancel()
                                }
                                throw e
                            }
                        } catch (e: CancellationException) {
                            // cancelDrain / superseded:
                            // the in-flight slot goes
                            // back not-tried, nothing
                            // behind it is asked.
                            pending.restoreFront(hoster)
                            scheduler.cancel()
                            throw e
                        }
                    }
                    // Outcome-apply serialised (see
                    // applyLock): counters, ledger,
                    // parking and progress never race
                    // between details workers.
                    synchronized(applyLock) {
                    doneCount.incrementAndGet()
                    noteOutcomeVariants(key, hoster, outcome)
                    val rateLimited = outcome.errors.any {
                        SourceRateGate.isRateLimited(it)
                    }
                    when {
                        // READY only with a playable
                        // video in hand (1.23.37): a
                        // placeholder-only answer
                        // (stated variants, nothing
                        // usable yet) is pending
                        // below, never ready.
                        outcome.videos.isNotEmpty() -> {
                            readyCount.incrementAndGet()
                            if (outcome
                                    .pendingVariants
                                    .isEmpty()
                            ) {
                                pending.removeHosters(
                                    listOf(hoster)
                                )
                            } else {
                                // Variants stay visible
                                // beside the ready slot.
                                pending.restoreFront(hoster)
                            }
                            pending.markSlot(
                                hoster,
                                StreamWalkPolicy
                                    .SlotState.READY
                            )
                            SourceRateGate
                                .noteStreamSuccess(
                                    pending.source
                                ) { live() }
                        }
                        rateLimited -> {
                            // Plain wait on this slot /
                            // host only; back to
                            // not-tried, plan stops.
                            pending.restoreFront(hoster)
                            noteRateLimitScoped(
                                pending.source, hoster,
                                outcome.errors,
                                manualOrigin =
                                    StreamWalkPolicy
                                        .originManual(
                                            outcome.origin
                                        )
                            ) { live() }
                            pending.noteRateLimited(
                                hoster,
                                SourceRateGate
                                    .breakerRemainingSeconds(
                                        pending.source
                                    ).coerceAtLeast(60L)
                            )
                        }
                        outcome.pendingVariants
                            .isNotEmpty() -> {
                            // Placeholder-only
                            // (1.23.37): stated
                            // variants kept for their
                            // tap, nothing playable
                            // yet. Pending
                            // deferredOnly — the auto
                            // fill does not re-ask it,
                            // a tap / manual Load all
                            // does — never READY,
                            // never failed, and no
                            // stream success is noted
                            // for a link nobody has.
                            pending.deferredOnlyKeys +=
                                hosterKey(hoster)
                            pending.restoreFront(hoster)
                            if (pending.ledger.stateOf(
                                    hosterKey(hoster)
                                ) != StreamWalkPolicy
                                    .SlotState.PLAYING
                            ) {
                                pending.markSlot(
                                    hoster,
                                    StreamWalkPolicy
                                        .SlotState
                                        .NOT_TRIED
                                )
                            }
                        }
                        outcome.deadlineDeferred ||
                            isAbandonRefusalOutcome(
                                outcome.errors
                            ) -> {
                            // Not tried in time: never
                            // dressed as failed.
                            pending.restoreFront(hoster)
                        }
                        else -> {
                            // 1.23.32: a DETAILS failure
                            // is not a dead server. The
                            // extension's getVideoList
                            // is full extraction for
                            // AnimeX-shaped sources;
                            // marking failed made the
                            // same 8 stick forever and
                            // auto fill never re-asked.
                            // Leave it tappable pending
                            // (deferredOnly stops auto
                            // re-ask hammering; manual
                            // Load all / tap re-asks
                            // fresh). Not counted failed.
                            // Raced outcome: only a
                            // LOAD_ALL-created failure
                            // takes this details
                            // reading; a tap/play
                            // creator applies its own
                            // verdict, and restoring
                            // here would undo it.
                            if (outcome.origin ==
                                StreamWalkPolicy
                                    .RoadOrigin.LOAD_ALL
                            ) {
                                pending.restoreFront(
                                    hoster
                                )
                                pending.deferredOnlyKeys +=
                                    hosterKey(hoster)
                            }
                            noteRateLimitScoped(
                                pending.source, hoster,
                                outcome.errors,
                                manualOrigin =
                                    StreamWalkPolicy
                                        .originManual(
                                            outcome.origin
                                        )
                            ) { live() }
                            val door = unlockDoorCandidate(
                                hoster, outcome.errors,
                                outcome.dropped
                                    .map { it.detail }
                            )
                            if (live() && door != null) {
                                val facts =
                                    doorFactsOf(hoster)
                                SourceWebUnlock
                                    .noteVideoServerDoor(
                                        pending.source,
                                        pending.episode
                                            .episode_number
                                            .toInt(),
                                        evidence = null,
                                        rateLimited = false,
                                        mediaId = mediaId,
                                        episodeUrl =
                                            pending.episode
                                                .url,
                                        hosterType =
                                            facts.first,
                                        hosterLanguage =
                                            facts.second,
                                        resolution =
                                            facts.third,
                                        targetUrl =
                                            door.second,
                                        hostOverride =
                                            door.first
                                    )
                            }
                        }
                    }
                    // 1.23.32: details failure parks no
                    // dropped row — server stays a
                    // tappable pending row, not failed.
                    if (live() &&
                        outcome.videos.isNotEmpty()
                    ) {
                        // Park playable videos alone; a
                        // dropped row only when nothing
                        // playable landed, so one slot
                        // never shows ready AND failed.
                        val rewritten =
                            if (outcome.videos.isEmpty()) {
                                outcome.videos
                            } else {
                                LocalProxyServers
                                    .startAndRewrite(
                                        createServer = {
                                            (pending.source
                                                as? AnimeHttpSource)
                                                ?.createHttpServer()
                                        },
                                        videos =
                                            outcome.videos
                                    )
                            }
                        parkLate(
                            key, pending.source,
                            pending.episode,
                            HosterOutcome(
                                outcome.hosterName,
                                rewritten,
                                if (outcome.videos
                                        .isEmpty()
                                ) {
                                    outcome.dropped
                                } else {
                                    emptyList()
                                },
                                outcome.errors,
                                displayName =
                                    outcome.displayName,
                                identity =
                                    outcome.identity,
                                origin = outcome.origin
                            )
                        )
                        rewritten.zip(outcome.videos)
                            .forEach { (video, original) ->
                                registerHosterIdentity(
                                    video, outcome.identity
                                )
                                masterPinFor(original)
                                    ?.let { pin ->
                                        registerMasterPin(
                                            video, pin
                                        )
                                    }
                            }
                    }
                    publishPendingServers(key)
                    onProgress(
                        LoadAllProgress(
                            doneCount.get(), planTotal,
                            readyCount.get(),
                            failedCount.get(),
                            rateLimited = rateLimited,
                            stopped = scheduler.stopped ||
                                rateLimited,
                            slotId = slotId,
                            label = hosterDisplayName(
                                hoster
                            )
                        )
                    )
                    return rateLimited
                    }
                }
                // Bounded details workers (1.23.30):
                // at most detailsCap slots extract at
                // once, one per host lane; buffering
                // pauses new launches; a 429 or a
                // cancel stops every further launch.
                val workers = (1..detailsCap).map {
                    async {
                        while (true) {
                            if (!live()) {
                                // Epoch superseded:
                                // remaining slots are
                                // never asked; the
                                // finally's final note
                                // settles the UI with
                                // stopped=true (P1-2).
                                abnormalStop.set(true)
                                scheduler.cancel()
                                break
                            }
                            scheduler.paused =
                                pending.detailsPaused
                            val slotId =
                                scheduler.tryAcquire()
                            if (slotId == null) {
                                if (scheduler.isDone() ||
                                    (scheduler.stopped &&
                                        scheduler
                                            .runningCount() ==
                                        0)
                                ) {
                                    break
                                }
                                delay(120L)
                                continue
                            }
                            var rateLimited = false
                            try {
                                rateLimited =
                                    processSlot(slotId)
                            } finally {
                                scheduler.release(
                                    slotId, rateLimited
                                )
                            }
                        }
                    }
                }
                // Await EVERY worker even when one
                // throws: siblings finish their
                // in-flight slot (scheduler cancelled
                // so nothing new launches) instead of
                // extracting on beside the final
                // note (gate P1-2).
                var workerFailure: Throwable? = null
                workers.forEach { worker ->
                    try {
                        worker.await()
                    } catch (
                        e: CancellationException
                    ) {
                        throw e
                    } catch (t: Throwable) {
                        if (workerFailure == null) {
                            workerFailure = t
                        }
                        abnormalStop.set(true)
                        scheduler.cancel()
                    }
                }
                workerFailure?.let { throw it }
            } catch (e: CancellationException) {
                abnormalStop.set(true)
                scheduler.cancel()
                throw e
            } catch (t: Throwable) {
                // A worker throw (parking/publishing/
                // a shared extraction) must not kill
                // the fill scope or strand the UI
                // running: stop launching, settle in
                // the finally's final note (P1-2).
                abnormalStop.set(true)
                scheduler.cancel()
            } finally {
                // Settle on JOB completion, not body
                // exit (gate P1-2/P1-4): cancelled
                // workers may still be restoring
                // their slots after this finally, and
                // releasing the CAS / noting final
                // before that let a restart plan
                // beside the unwind and miss the
                // restored slot. The CAS stays held
                // through the unwind — the caller's
                // bounded retry waits it out — then
                // publish, release, and the guaranteed
                // final note land together.
                val selfJob = kotlinx.coroutines
                    .currentCoroutineContext()[
                    kotlinx.coroutines.Job
                ]
                fun settleFill() {
                    runCatching {
                        publishPendingServers(key)
                    }
                    runCatching {
                        noteAccountingLine(
                            key, pending.source.name
                        )
                    }
                    pending.draining.set(false)
                    // Only clear our own job: a
                    // fresh Load-all may already
                    // have replaced drainJob, and
                    // clearing it would make that
                    // running drain invisible to a
                    // tap's cancel-and-join.
                    if (pending.drainJob === selfJob) {
                        pending.drainJob = null
                    }
                    if (pending.isEmpty()) {
                        pendingByKey.remove(
                            key, pending
                        )
                    }
                    noteFinalProgress()
                }
                if (selfJob == null) {
                    settleFill()
                } else {
                    selfJob.invokeOnCompletion {
                        settleFill()
                    }
                }
            }
        }
        return LoadAllStart.STARTED
    }

    /** Stop the details fill for this episode
     *  (leave / episode / source / server switch,
     *  Stop row, a hand pick): cancels the actual
     *  job — in-flight extractions are cancelled
     *  and their slots restored not-tried, servers
     *  behind them are never asked. Closing the
     *  panel does NOT call this: details keep
     *  filling while playing. A manual pending
     *  pick is not the fill and is not stopped by
     *  this. Pending rows stay listed. */
    fun cancelDrain(sourceId: Long, episodeUrl: String) {
        pendingByKey["$sourceId|$episodeUrl"]
            ?.drainJob?.cancel()
    }

    /** Pause/resume NEW details launches while
     *  playback buffers (1.23.30): in-flight slots
     *  finish, nothing new starts until playback
     *  is ready again, so details never compete
     *  with a rebuffer. */
    fun setDetailsPaused(
        sourceId: Long, episodeUrl: String,
        paused: Boolean
    ) {
        pendingByKey["$sourceId|$episodeUrl"]
            ?.detailsPaused = paused
    }

    /** One stated variant's details for Quality
     *  (1.23.30): height/bitrate/track languages
     *  exactly as the extension stated them,
     *  before any resolve of that variant. */
    data class StatedVariant(
        val slotId: String,
        val height: Int?,
        val bitrate: Int?,
        val title: String,
        val audioLanguages: List<String>,
        val subtitleLanguages: List<String>
    )

    /** Stated variants kept per slot for this
     *  episode (details fill + hand picks): the
     *  full stated quality list per server, shown
     *  without resolving each variant; a quality
     *  tap resolves exactly that variant through
     *  [resolvePendingVariantForQuality]. */
    fun statedVariantsBySlot(
        sourceId: Long, episodeUrl: String
    ): Map<String, List<StatedVariant>> {
        val pending = livePending(
            "$sourceId|$episodeUrl"
        ) ?: return emptyMap()
        return pending.statedVariantsBySlot()
    }

    /**
     * Cancel Load-all AND join it before a donor /
     * manual tap extracts (gate blocker): cancel
     * alone only asks the drain to stop — its
     * in-flight extraction can keep unwinding while
     * the tap starts its own, two server extractions
     * at once. Joining (bounded, so a drain stuck in
     * a non-cancellable extension call cannot hang
     * the tap forever) makes the tap strictly serial
     * behind it. Returns true only when no drain is
     * running any more; false means it is still
     * unwinding past the bound and the caller must
     * NOT extract yet — it defers honestly instead
     * of extracting in parallel. A fresh Load-all
     * started while joining is superseded the same
     * way (capped, so repeated Load-all taps cannot
     * loop the tap forever). Caller cancellation
     * still propagates.
     */
    private suspend fun cancelAndJoinDrain(
        pending: PendingHosters
    ): Boolean {
        // ONE total 5s join (1.23.29): a replacement
        // Load-all shares the same deadline, never a
        // fresh 5s per round (was up to 15s).
        val joinDeadlineMs = System.currentTimeMillis() +
            StreamWalkPolicy.PENDING_DRAIN_JOIN_MS
        repeat(3) {
            val job = pending.drainJob ?: return true
            if (job.isCompleted) return true
            if (job ===
                kotlinx.coroutines
                    .currentCoroutineContext()[
                    kotlinx.coroutines.Job
                ]
            ) {
                // Never join ourselves.
                return false
            }
            job.cancel()
            // The policy's drain-join bound (5s),
            // already contained in the manual tap's
            // total budget — no leg invents its own.
            val joinLeftMs = joinDeadlineMs -
                System.currentTimeMillis()
            if (joinLeftMs <= 0L) return false
            val joined = withTimeoutOrNull(joinLeftMs) {
                job.join()
                true
            } ?: return false
            if (joined &&
                pending.drainJob?.isCompleted != false
            ) {
                return true
            }
            // A new Load-all replaced the cancelled
            // one while joining: supersede it too.
        }
        return pending.drainJob?.isCompleted != false
    }

    /**
     * The player reached its first frame for this
     * source+episode: marks the playing slot and
     * records Diagnostics. The player then starts
     * the details fill (1.23.30) — after the first
     * frame, so it never slows playback start.
     * [serverLabel] / [height] name what actually
     * played in Diagnostics — labels only, never a
     * URL.
     */
    /** Advance proof: position moved >=4s past
     *  first frame — only now health records. */
    fun noteAdvanceProof(sourceId: Long) {
        if (sourceId != 0L) SourceHealth.markStreamReady(sourceId)
    }
    fun noteStallStrike(sourceId: Long) {
        if (sourceId != 0L) SourceHealth.markStreamFailing(
            sourceId, "stopped loading")
    }
    fun noteFirstFrame(
        sourceId: Long,
        episodeUrl: String,
        bufferedAheadMs: Long,
        serverLabel: String = "",
        height: Int? = null,
        fromDrain: Boolean = false,
        slotId: String = ""
    ) {
        livePending("$sourceId|$episodeUrl")?.let {
            // markPlaying FIRST FRAME only (1.23.29):
            // extraction success alone never counts a
            // server as playing (black stream proof).
            val playSlot = slotId.trim()
                .ifBlank { it.candidatePlayingSlotId }
            if (playSlot.isNotBlank()) {
                it.ledger.markPlaying(playSlot)
                publishPendingServers(
                    "$sourceId|$episodeUrl"
                )
            }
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

    /** Details fill yields to the viewer's tap
     *  (1.23.30): a Resume/Play tap (or any manual
     *  resolve — source/server switch, failover)
     *  cancels every running fill outright.
     *  In-flight slots restore to not-tried; the
     *  fill restarts only after the next first
     *  frame or a fresh Load-all tap. */
    fun yieldDrainsToManualTap() {
        pendingByKey.values.forEach {
            it.drainJob?.cancel()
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
        // Failed state lives beside the object in
        // the pending ledger/queue (1.23.27), never
        // read back off a status we wrote onto the
        // extension's hoster. A source-stated ERROR
        // hoster was stored failed at list time.
        val failedKeys = pending.failedSnapshot()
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
                    } else if (hoster.status ==
                        Hoster.State.ERROR
                    ) {
                        // Stated ERROR, not FAILED
                        // (1.23.33): the row stays
                        // tappable pending and still
                        // names why it was skipped.
                        statusErrorVerdict()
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
                            statusName = hoster.status.name
                        ),
                    slotState = pending.ledger
                        .stateOf(hosterKey(hoster))
                        ?.name?.lowercase().orEmpty(),
                    loading = pending.ledger
                        .stateOf(hosterKey(hoster)) ==
                        StreamWalkPolicy.SlotState.LOADING,
                    deferredVariantCount = pending
                        .pendingVariants(hosterKey(hoster))
                        .size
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
     * No source-wide breaker refuses this tap
     * (1.23.27): only a 429 this exact slot or its
     * host actually met plain-waits it; an untouched
     * server gets a fresh manual budget and is asked
     * exactly once. An already-running extraction of
     * this exact slot is joined to ITS deadline+1s,
     * never cancelled and never marked failed by the
     * join. Only a FAILED answer parks a dropped row
     * and marks the slot failed (beside the object,
     * never on it); NOT_TRIED / DEADLINE_DEFERRED /
     * RATE_LIMITED restore it pending and tappable.
     * Load-all yields to the pick and never resumes
     * behind it; closing the panel stops Load-all,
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
        var taken: Hoster? = null
        fun finishPending() {
            // No fill resumes behind a hand pick
            // here: it restarts after the pick's
            // first frame (1.23.30).
            noteAccounting(key)
            if (pending.isEmpty()) {
                pendingByKey.remove(key, pending)
            }
            publishPendingServers(key)
            noteAccountingLine(key, pending.source.name)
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
        // Only this slot's / host's own real 429 may
        // plain-wait the tap (1.23.27). Any other
        // breaker state is another server's story and
        // never refuses this untouched server.
        val tapWait = pending.manualTapWaitSeconds(peeked)
        if (tapWait > 0L) {
            return ManualPickResult(
                emptyList(), ManualPickState.RATE_LIMITED,
                "Rate-limited — wait about " +
                    "$tapWait seconds and tap again",
                slotId
            )
        }
        // Fresh manual budget from the tap itself:
        // no earlier breaker/drain time is charged
        // against this server's try.
        val pickStartedAtMs = System.currentTimeMillis()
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
                // this slot/host now plainly waits.
                val wait = pending
                    .manualTapWaitSeconds(peeked)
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
            // The hand pick supersedes Load-all: no
            // further unselected server is asked
            // behind the viewer's own choice. Cancel
            // AND join (bounded) so Load-all is fully
            // stopped, not merely asked to stop,
            // before this pick is handed back. This
            // outcome was already extracted serially
            // by the shared road, so a join timeout
            // starts no second extraction — the
            // cancelled drain is still unwinding and
            // its slot restores not-tried.
            cancelAndJoinDrain(pending)
            sharedOutcome
        } else {
            // Load-all stops for the hand pick
            // (serial, and it never resumes behind
            // the viewer's own choice). Cancel AND
            // join (bounded) BEFORE this pick extracts:
            // cancel alone left the drain's in-flight
            // extraction unwinding beside the pick's
            // own — two extractions at once. If the
            // drain is still unwinding past the bound,
            // defer honestly (slot untouched, still
            // tappable) instead of extracting in
            // parallel.
            val joinStartedAtMs =
                System.currentTimeMillis()
            if (!cancelAndJoinDrain(pending)) {
                finishPending()
                return ManualPickResult(
                    emptyList(),
                    ManualPickState.DEADLINE_DEFERRED,
                    "Still loading that server — " +
                        "tap again in a moment",
                    slotId
                )
            }
            // The drain may have met this slot's /
            // host's own real 429 just before it
            // stopped: re-check the scoped wait so
            // the pick never asks behind it. Other
            // servers' breakers still never refuse
            // this tap.
            val drainWait =
                pending.manualTapWaitSeconds(peeked)
            if (drainWait > 0L) {
                finishPending()
                return ManualPickResult(
                    emptyList(),
                    ManualPickState.RATE_LIMITED,
                    "Rate-limited — wait about " +
                        "$drainWait seconds and tap again",
                    slotId
                )
            }
            val ownBudgetMs = StreamWalkPolicy
                .manualPendingOwnBudgetMs(
                    System.currentTimeMillis() -
                        pickStartedAtMs,
                    loadAllJoinMs =
                        System.currentTimeMillis() -
                            joinStartedAtMs
                )
            if (ownBudgetMs <= 0L) {
                // No honest try left inside this tap's
                // total: deferred, slot untouched.
                finishPending()
                return ManualPickResult(
                    emptyList(),
                    ManualPickState.DEADLINE_DEFERRED,
                    "Not tried in time — tap to load",
                    slotId
                )
            }
            val ownOutcome = try {
                // No SourceRateGate.run here: its
                // source-wide stream breaker refused
                // untouched servers for another
                // server's 429 (1.23.27). This tap
                // already passed the slot/host 429
                // check above; a real 429 it meets is
                // noted below, once, with no retry.
                run {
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
                                            // The tap resolves
                                            // EVERY variant of
                                            // this one server,
                                            // serially; no Auto
                                            // master expansion
                                            // rides the tap.
                                            expandAuto = false,
                                            manual = true,
                                            // Representative-
                                            // first (1.23.29):
                                            // only the tapped
                                            // server's
                                            // representative
                                            // resolves now;
                                            // remaining stated
                                            // variants stay
                                            // listed and
                                            // resolve only on
                                            // their quality tap.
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
                                        ownBudgetMs,
                                    origin = StreamWalkPolicy
                                        .RoadOrigin.TAP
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
                finishPending()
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
                finishPending()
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
        // Placeholder-only (review): stated
        // variants kept for their quality tap,
        // nothing playable yet, no failure verdict
        // earned — pending/deferred, never FAILED
        // (the details road already answered so;
        // a joined details outcome must not turn
        // failed just because a hand tap read it).
        val placeholderOnly = isPlaceholderOnlyOutcome(
            outcome.videos.isEmpty(),
            outcome.pendingVariants.isEmpty(),
            outcome.dropped.isEmpty()
        )
        val state = when {
            outcome.videos.isNotEmpty() ->
                ManualPickState.PLAYABLE
            outcome.errors.any {
                SourceRateGate.isRateLimited(it)
            } -> ManualPickState.RATE_LIMITED
            placeholderOnly -> ManualPickState.NOT_TRIED
            outcome.deadlineDeferred ->
                ManualPickState.DEADLINE_DEFERRED
            isAbandonRefusalOutcome(outcome.errors) ->
                ManualPickState.NOT_TRIED
            else -> ManualPickState.FAILED
        }
        val reason = when (state) {
            ManualPickState.PLAYABLE -> ""
            ManualPickState.RATE_LIMITED -> {
                // Slot/host wait only: a source-wide
                // breaker from another server never
                // names this tap's wait.
                val wait = pending
                    .manualTapWaitSeconds(hoster)
                    .takeIf { it > 0L } ?: 60L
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
        noteOutcomeVariants(key, hoster, outcome)
        when (state) {
            ManualPickState.PLAYABLE -> {
                if (outcome.pendingVariants.isEmpty()) {
                    pending.removeHosters(listOf(hoster))
                }
                // Ready candidate only: playing is
                // marked on first frame (1.23.29).
                pending.markReadyCandidate(hoster)
                SourceRateGate.noteStreamSuccess(
                    pending.source
                ) { live() }
            }
            ManualPickState.FAILED -> {
                // Creator origin gates the FAILED
                // mark (1.23.38): a joined details/
                // load-all outcome restores pending.
                if (StreamWalkPolicy.originManual(
                        outcome.origin
                    )
                ) {
                    pending.markFailed(
                        hoster,
                        outcome.dropped.firstOrNull()
                            ?.verdict
                            ?: StreamWalkPolicy
                                .classifyFailedServer(
                                    outcome.errors
                                        .firstOrNull()
                                        ?.stackTraceToString()
                                        .orEmpty()
                                )
                    )
                } else {
                    pending.restoreFront(hoster)
                }
                noteRateLimitScoped(
                    pending.source, hoster,
                    outcome.errors,
                    manualOrigin = StreamWalkPolicy
                        .originManual(outcome.origin)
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
                noteRateLimitScoped(
                    pending.source, hoster,
                    outcome.errors,
                    manualOrigin = StreamWalkPolicy
                        .originManual(outcome.origin)
                ) { live() }
                pending.noteRateLimited(
                    hoster,
                    SourceRateGate
                        .breakerRemainingSeconds(
                            pending.source
                        ).coerceAtLeast(60L)
                )
            }
            ManualPickState.DEADLINE_DEFERRED,
            ManualPickState.NOT_TRIED -> {
                // Restore pending, no park, no door:
                // not a dead server. Placeholder-
                // only also goes deferredOnly (the
                // auto fill does not re-ask it; the
                // kept variants stay tappable) and
                // back to NOT_TRIED in the ledger,
                // exactly as the details road left
                // it — never demoting a playing slot.
                if (placeholderOnly) {
                    pending.deferredOnlyKeys +=
                        hosterKey(hoster)
                }
                pending.restoreFront(hoster)
                if (placeholderOnly &&
                    pending.ledger.stateOf(
                        hosterKey(hoster)
                    ) != StreamWalkPolicy
                        .SlotState.PLAYING
                ) {
                    pending.markSlot(
                        hoster,
                        StreamWalkPolicy.SlotState.NOT_TRIED
                    )
                }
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
                        outcome.deadlineDeferred,
                    origin = outcome.origin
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
        val deferredLeft = outcome.pendingVariants
            .isNotEmpty() &&
            state == ManualPickState.PLAYABLE
        if (deferredLeft) {
            // Unresolved variants stay VISIBLE beside
            // the playing slot (pendingVariants map +
            // row), resolved one by one on tap through
            // resolveVariantManual — never hidden in
            // deferredOnly, never auto-loaded.
            pending.restoreFront(hoster)
            pending.markReadyCandidate(hoster)
        }
        finishPending()
        return ManualPickResult(
            rewritten, state, reason, slotId
        )
    }

    // One donor extraction at a time, one variant
    // resolve at a time: explicit taps are serial,
    // never a fan-out beside playback.
    private val donorMutex = Mutex()
    private val variantMutex = Mutex()

    /** Unresolved variants kept for one slot. */
    fun pendingVariants(
        sourceId: Long,
        episodeUrl: String,
        slotId: String
    ): List<PendingVariant> =
        livePending("$sourceId|$episodeUrl")
            ?.pendingVariants(slotId).orEmpty()

    /** Quality-tap resolve (1.23.29): resolve exactly
     *  the kept variant the viewer tapped (slot +
     *  height/title/bitrate), serially, inside ONE
     *  20s tap deadline (1.23.37,
     *  [StreamWalkPolicy.MANUAL_PENDING_TOTAL_MS]):
     *  the drain cancel-and-join, the variant-mutex
     *  wait, the fresh resolve and the legacy leg
     *  all draw from that one deadlineAt, never a
     *  fresh budget stacked behind each leg. Null =
     *  no kept variant matches or none states a
     *  usable address. An initialized variant with
     *  a usable unsigned address plays as stated;
     *  an initialized placeholder must resolve, and
     *  an initialized signed address resolves fresh
     *  with the signed original as fallback only
     *  ([variantNeedsFreshResolve]). A 429
     *  propagates — including this slot's / host's
     *  own scoped wait the drain just met. */
    suspend fun resolvePendingVariantForQuality(
        sourceId: Long,
        episodeUrl: String,
        slotId: String,
        height: Int?,
        titleHint: String = "",
        bitrate: Int = 0
    ): Video? {
        // One 20s deadline from the tap itself,
        // fixed BEFORE any leg below spends it.
        val deadlineAtMs = System.currentTimeMillis() +
            StreamWalkPolicy.MANUAL_PENDING_TOTAL_MS
        val pending = livePending("$sourceId|$episodeUrl")
            ?: return null
        val kept = pending.pendingVariants(slotId)
        if (kept.isEmpty()) return null
        // Scored AND-match (1.23.36): title+height+
        // bitrate > height+bitrate > height+title >
        // height-only-if-unique. Ambiguous = null,
        // never first-guess wrong variant.
        fun score(variant: PendingVariant): Int {
            val v = variant.video
            val h = height != null && height > 0 &&
                (v.resolution == height ||
                    statedHeightFromTitle(
                        v.videoTitle
                    ) == height)
            val t = titleHint.isNotBlank() &&
                v.videoTitle.equals(
                    titleHint, ignoreCase = true
                )
            val b = bitrate > 0 && v.bitrate == bitrate
            return when {
                h && t && b -> 4
                h && b -> 3
                h && t -> 2
                t && b -> 2
                h -> 1
                b && (height == null || height <= 0) -> 1
                t && (height == null || height <= 0) &&
                    bitrate <= 0 -> 1
                else -> 0
            }
        }
        val scored = kept.map { it to score(it) }
            .filter { it.second > 0 }
        val best = scored.maxOfOrNull { it.second }
            ?: return null
        val winners = scored.filter { it.second == best }
        if (winners.size > 1 &&
            winners.map { it.first.video.videoUrl }
                .distinct().size > 1) return null
        val match = winners.first().first
        // Load-all yields to the tap (1.23.37):
        // cancel AND join the drain, charged to the
        // one deadline, BEFORE this variant resolves
        // — never a resolve beside the drain's own
        // extraction. If the drain is still
        // unwinding past its bound, nothing new is
        // asked: an initialized usable original is
        // the fallback, anything else defers as
        // null with its row still tappable.
        if (!cancelAndJoinDrain(pending)) {
            val keptVideo = match.video
            if (!keptVideo.initialized) return null
            val url = normalizeUrlForPlayback(
                keptVideo.videoUrl,
                sourceBaseOf(pending.source)
            ) ?: return null
            return VideoAbiCompat.carryVideoState(
                keptVideo,
                keptVideo.copy(videoUrl = url)
            )
        }
        // The drain may have met this slot's / host's
        // own real 429 just before it stopped: never
        // resolve behind it. The 429 propagates so
        // the caller plain-waits; other servers'
        // breakers never refuse this tap.
        val slotHoster = pending.peekBySlot(slotId)
        if (slotHoster != null &&
            pending.manualTapWaitSeconds(slotHoster) > 0L
        ) {
            throw HttpException(429)
        }
        return resolveVariantManual(
            pending.source, match.video,
            StreamWalkPolicy.MANUAL_PENDING_MS,
            deadlineAtMs = deadlineAtMs
        )
    }

    /**
     * Resolve exactly ONE kept variant on the
     * viewer's tap, serially, inside the ONE
     * [deadlineAtMs] the tap fixed (default: now +
     * [budget], computed before the mutex so the
     * mutex wait is charged to it, 1.23.37). The
     * fresh resolve and the legacy leg each get
     * only what remains of that deadline — legacy
     * never stacks a fresh half-budget behind a
     * spent resolve. An initialized placeholder
     * must resolve; an initialized signed address
     * resolves fresh and falls back to the signed
     * original only when the fresh answer is
     * unusable; an initialized unsigned address
     * plays as stated. Separate subtitle/audio
     * tracks from either side survive the merge
     * (normalized dedupe), and verified in-stream
     * audio is stripped on this road too, inside
     * the same deadline. Returns null only when
     * neither side states a usable address. A 429
     * propagates as-is (hard stop: the caller
     * plain-waits, nothing retries, and the signed
     * fallback never dresses a 429 as success).
     */
    suspend fun resolveVariantManual(
        source: AnimeCatalogueSource,
        video: Video,
        budget: Long,
        deadlineAtMs: Long =
            System.currentTimeMillis() +
                budget.coerceAtLeast(1L)
    ): Video? {
        fun remainingMs(): Long =
            deadlineAtMs - System.currentTimeMillis()
        fun normalized(candidate: Video): Video? {
            val url = normalizeUrlForPlayback(
                candidate.videoUrl, sourceBaseOf(source)
            ) ?: return null
            return VideoAbiCompat.carryVideoState(
                candidate,
                candidate.copy(videoUrl = url)
            )
        }
        // Strip verified in-stream audio on this
        // road too (every road, 1.23.37), off the
        // caller's thread and inside the tap
        // deadline; a signed master is never
        // fetched for it (fetchPlaylistOutcome
        // guard), so this stays cheap there.
        suspend fun stripped(candidate: Video?): Video? =
            if (candidate == null) {
                null
            } else {
                withContext(Dispatchers.IO) {
                    stripVerifiedInStreamAudio(
                        listOf(candidate), deadlineAtMs
                    ).firstOrNull() ?: candidate
                }
            }
        val original = normalized(video)
        if (source !is AnimeHttpSource ||
            !variantNeedsFreshResolve(
                video.initialized, original?.videoUrl
            )
        ) {
            return stripped(original)
        }
        // The mutex wait itself is charged to the
        // tap deadline (review): a queued tap never
        // waits past its deadline for the lock and
        // then starts legs with invented time.
        // Deadline spent queueing (or inside the
        // legs) answers the usable original —
        // signed fallback included — or null for a
        // placeholder, its row still tappable.
        val lockWaitMs = remainingMs()
        if (lockWaitMs <= 0L) {
            return stripped(original)
        }
        // Only the lock WAIT is timed out, never
        // the legs: cancelling a finished resolve
        // at the deadline would throw its answer
        // away for the fallback.
        withTimeoutOrNull(lockWaitMs) {
            variantMutex.lock()
        } ?: return stripped(original)
        return try {
        val resolveLeftMs = remainingMs()
        if (resolveLeftMs <= 0L) {
            // Deadline spent in the mutex / drain
            // join: the usable original (signed
            // fallback included) or nothing — no
            // leg invents time past the deadline.
            return stripped(original)
        }
        val resolved = try {
            abandonable(
                source.id,
                resolveLeftMs,
                "resolving variant ${video.videoTitle}",
                manual = true,
                countInCap = false
            ) {
                withSourceBase(source) {
                    source.resolveVideo(video)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (SourceRateGate.isRateLimited(t)) throw t
            null
        }
        var resolvedNormalized = resolved
            ?.takeIf { it.status != Video.State.ERROR }
            ?.let { normalized(it) }
        // Legacy shape (1.23.31): videoUrl "null"/
        // blank with getVideoUrl implemented — ask
        // it once on the tap, like other apps,
        // instead of "unusable link shape". Only
        // the deadline's remainder (1.23.37): a
        // resolve that spent the tap leaves the
        // legacy leg nothing, never a fresh budget.
        val legacyLeftMs = remainingMs()
        if (resolvedNormalized == null &&
            original == null &&
            legacyLeftMs > 0L
        ) {
            val legacyUrl = try {
                abandonable(
                    source.id,
                    legacyLeftMs,
                    "legacy video url ${video.videoTitle}",
                    manual = true, countInCap = false
                ) {
                    withSourceBase(source) {
                        @Suppress("DEPRECATION")
                        source.getVideoUrl(video)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (SourceRateGate.isRateLimited(t)) {
                    throw t
                }
                null
            }
            if (!legacyUrl.isNullOrBlank()) {
                resolvedNormalized = normalized(
                    VideoAbiCompat.carryVideoState(
                        video,
                        video.copy(videoUrl = legacyUrl)
                    )
                )
            }
        }
        val merged = when {
            // Fresh answer unusable: the original
            // stands — for a signed initialized
            // variant this is the signed fallback,
            // never a null dressed as unusable.
            resolvedNormalized == null -> original
            original == null -> resolvedNormalized
            else -> VideoAbiCompat.carryVideoState(
                resolvedNormalized,
                resolvedNormalized.copy(
                    videoTitle = resolvedNormalized
                        .videoTitle.ifBlank {
                            original.videoTitle
                        },
                    resolution = resolvedNormalized
                        .resolution ?: original.resolution,
                    headers = resolvedNormalized.headers
                        ?: original.headers,
                    subtitleTracks = (
                        resolvedNormalized.subtitleTracks +
                            original.subtitleTracks
                        ).distinctBy {
                            normalizedTrackDedupeKey(
                                it.lang, it.url,
                                resolvedNormalized.videoUrl
                            )
                        },
                    audioTracks = (
                        resolvedNormalized.audioTracks +
                            original.audioTracks
                        ).distinctBy {
                            normalizedTrackDedupeKey(
                                it.lang, it.url,
                                resolvedNormalized.videoUrl
                            )
                        }
                )
            )
        }
        stripped(merged)
        } finally {
            variantMutex.unlock()
        }
    }

    /**
     * Explicit subtitle-donor tap: extract exactly
     * ONE named slot, serially, so its soft subtitle
     * tracks can lend to the playing link. The donor
     * lands READY, never PLAYING — the active stream
     * (Dub included) is untouched: no playing slot
     * is demoted, no Load-all resumes, and nothing
     * else is asked. A 429 plain-waits this slot/host
     * only and stops; an embed 429 never strikes the
     * source-wide breaker.
     */
    suspend fun fetchSubtitleDonorManual(
        sourceId: Long,
        episodeUrl: String,
        slotId: String,
        mediaId: Int? = null
    ): ManualPickResult = donorMutex.withLock {
        val key = "$sourceId|$episodeUrl"
        val pending = livePending(key)
            ?: return@withLock ManualPickResult(
                emptyList(), ManualPickState.STALE,
                "That server list changed — reopen Quality",
                slotId
            )
        val hoster = pending.peekBySlot(slotId)
            ?: pending.peekByName(slotId)
            ?: return@withLock ManualPickResult(
                emptyList(), ManualPickState.STALE,
                "That server list changed — reopen Quality",
                slotId
            )
        val exactSlot = hosterKey(hoster)
        val tapWait = pending.manualTapWaitSeconds(hoster)
        if (tapWait > 0L) {
            return@withLock ManualPickResult(
                emptyList(), ManualPickState.RATE_LIMITED,
                "Rate-limited — wait about " +
                    "$tapWait seconds and tap again",
                exactSlot
            )
        }
        val epoch = resolveEpochs.current(key)
        fun live(): Boolean =
            epoch == 0L || epochLive(key, epoch)
        // Load-all yields to the tap: cancel AND join
        // (bounded) BEFORE the donor extracts. Cancel
        // alone left the drain's in-flight extraction
        // unwinding beside the donor's own — two
        // extractions at once. If the drain is still
        // unwinding past the bound, defer honestly
        // (slot untouched, still tappable, donor
        // never PLAYING) instead of extracting in
        // parallel. A donor slot the drain itself was
        // extracting is restored not-tried by the
        // cancel path and re-extracted serially below.
        if (!cancelAndJoinDrain(pending)) {
            return@withLock ManualPickResult(
                emptyList(),
                ManualPickState.DEADLINE_DEFERRED,
                "Still loading that server — " +
                    "tap again in a moment",
                exactSlot
            )
        }
        // The drain may have met this slot's / host's
        // own real 429 just before it stopped:
        // re-check the scoped wait so the donor never
        // asks behind it. Other servers' breakers
        // still never refuse this tap.
        val drainWait =
            pending.manualTapWaitSeconds(hoster)
        if (drainWait > 0L) {
            return@withLock ManualPickResult(
                emptyList(),
                ManualPickState.RATE_LIMITED,
                "Rate-limited — wait about " +
                    "$drainWait seconds and tap again",
                exactSlot
            )
        }
        // Join this exact slot if it is already
        // extracting on another road; never a second
        // extraction. (A drain-owned extraction of it
        // was cancelled and joined above, so it no
        // longer reads active here.)
        val shared = activeExtraction(
            sourceId, episodeUrl, hoster
        )
        val outcome: HosterOutcome = if (shared != null) {
            try {
                val waitMs = shared.deadlineAtMs + 1_000L -
                    System.currentTimeMillis()
                withTimeoutOrNull(waitMs.coerceAtLeast(1L)) {
                    shared.deferred.await()
                } ?: return@withLock ManualPickResult(
                    emptyList(),
                    ManualPickState.DEADLINE_DEFERRED,
                    "Still loading that server — " +
                        "tap again in a moment",
                    exactSlot
                )
            } catch (e: CancellationException) {
                if (!kotlinx.coroutines
                        .currentCoroutineContext().isActive
                ) {
                    throw e
                }
                return@withLock ManualPickResult(
                    emptyList(),
                    ManualPickState.DEADLINE_DEFERRED,
                    "Still loading that server — " +
                        "tap again in a moment",
                    exactSlot
                )
            }
        } else {
            val taken = pending.removeBySlot(exactSlot)
                ?: pending.removeByName(slotId)
                ?: return@withLock ManualPickResult(
                    emptyList(), ManualPickState.STALE,
                    "That server list changed — " +
                        "reopen Quality",
                    exactSlot
                )
            try {
                val (deferred, owned) =
                    synchronized(inFlightExtractions) {
                        val racing = activeExtraction(
                            sourceId, episodeUrl, taken
                        )
                        if (racing != null) {
                            racing.deferred to false
                        } else {
                            val created = fillScope.async(
                                Dispatchers.IO
                            ) {
                                fetchHosterGuarded(
                                    pending.source, taken,
                                    StreamWalkPolicy
                                        .MANUAL_PENDING_MS,
                                    expandAuto = false,
                                    manual = true,
                                    abandonManual = true,
                                    resolveAllVariants = true,
                                    representativeOnly = false
                                )
                            }
                            registerExtraction(
                                sourceId, episodeUrl, taken,
                                created,
                                System.currentTimeMillis() +
                                    StreamWalkPolicy
                                        .MANUAL_PENDING_MS,
                                origin = StreamWalkPolicy
                                    .RoadOrigin.TAP
                            )
                            created to true
                        }
                    }
                try {
                    deferred.await()
                } catch (e: CancellationException) {
                    if (owned) deferred.cancel()
                    pending.restoreFront(taken)
                    throw e
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
        noteOutcomeVariants(key, hoster, outcome)
        // Placeholder-only donor answer (review):
        // variants kept for their tap, nothing
        // playable, no failure verdict — pending/
        // deferred, never FAILED, never READY.
        val placeholderOnly = isPlaceholderOnlyOutcome(
            outcome.videos.isEmpty(),
            outcome.pendingVariants.isEmpty(),
            outcome.dropped.isEmpty()
        )
        val state = when {
            outcome.videos.isNotEmpty() ->
                ManualPickState.PLAYABLE
            outcome.errors.any {
                SourceRateGate.isRateLimited(it)
            } -> ManualPickState.RATE_LIMITED
            placeholderOnly -> ManualPickState.NOT_TRIED
            outcome.deadlineDeferred ->
                ManualPickState.DEADLINE_DEFERRED
            isAbandonRefusalOutcome(outcome.errors) ->
                ManualPickState.NOT_TRIED
            else -> ManualPickState.FAILED
        }
        when (state) {
            ManualPickState.PLAYABLE -> {
                // READY, never PLAYING: the active
                // stream keeps its slot exactly. (If
                // this slot somehow IS the playing
                // one, it stays playing — untouched.)
                if (pending.ledger.stateOf(exactSlot) !=
                    StreamWalkPolicy.SlotState.PLAYING
                ) {
                    pending.markSlot(
                        hoster,
                        StreamWalkPolicy.SlotState.READY
                    )
                }
                if (outcome.pendingVariants.isEmpty() &&
                    pending.ledger.stateOf(exactSlot) !=
                    StreamWalkPolicy.SlotState.PLAYING
                ) {
                    pending.removeHosters(listOf(hoster))
                    pending.markSlot(
                        hoster,
                        StreamWalkPolicy.SlotState.READY
                    )
                } else if (
                    outcome.pendingVariants.isNotEmpty()
                ) {
                    pending.restoreFront(hoster)
                    if (pending.ledger.stateOf(exactSlot) !=
                        StreamWalkPolicy.SlotState.PLAYING
                    ) {
                        pending.markSlot(
                            hoster,
                            StreamWalkPolicy.SlotState.READY
                        )
                    }
                }
            }
            ManualPickState.RATE_LIMITED -> {
                pending.restoreFront(hoster)
                val struckSource = noteRateLimitScoped(
                    pending.source, hoster,
                    outcome.errors,
                    manualOrigin = StreamWalkPolicy
                        .originManual(outcome.origin)
                ) { live() }
                pending.noteRateLimited(
                    hoster,
                    if (struckSource) {
                        SourceRateGate
                            .breakerRemainingSeconds(
                                pending.source
                            ).coerceAtLeast(60L)
                    } else {
                        60L
                    }
                )
            }
            ManualPickState.FAILED -> {
                if (StreamWalkPolicy.originManual(
                        outcome.origin
                    )
                ) {
                    pending.markFailed(
                        hoster,
                        outcome.dropped.firstOrNull()
                            ?.verdict
                    )
                } else {
                    pending.restoreFront(hoster)
                }
                noteRateLimitScoped(
                    pending.source, hoster,
                    outcome.errors,
                    manualOrigin = StreamWalkPolicy
                        .originManual(outcome.origin)
                ) { live() }
                val door = unlockDoorCandidate(
                    hoster, outcome.errors,
                    outcome.dropped.map { it.detail }
                )
                if (live() && door != null) {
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
                        targetUrl = door.second,
                        hostOverride = door.first
                    )
                }
            }
            ManualPickState.DEADLINE_DEFERRED,
            ManualPickState.NOT_TRIED -> {
                // Placeholder-only: deferredOnly +
                // NOT_TRIED ledger (never demoting
                // the playing slot), variants stay
                // tappable, no park, no door.
                if (placeholderOnly) {
                    pending.deferredOnlyKeys +=
                        hosterKey(hoster)
                }
                pending.restoreFront(hoster)
                if (placeholderOnly &&
                    pending.ledger.stateOf(exactSlot) !=
                    StreamWalkPolicy.SlotState.PLAYING
                ) {
                    pending.markSlot(
                        hoster,
                        StreamWalkPolicy.SlotState.NOT_TRIED
                    )
                }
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
        if (live() && state == ManualPickState.PLAYABLE) {
            parkLate(
                key, pending.source, pending.episode,
                HosterOutcome(
                    outcome.hosterName, rewritten,
                    emptyList(), outcome.errors,
                    displayName = outcome.displayName,
                    identity = outcome.identity,
                    origin = outcome.origin
                )
            )
            rewritten.zip(outcome.videos).forEach {
                (video, original) ->
                registerHosterIdentity(
                    video, outcome.identity
                )
                masterPinFor(original)?.let { pin ->
                    registerMasterPin(video, pin)
                }
            }
        }
        noteAccounting(key)
        publishPendingServers(key)
        ManualPickResult(
            rewritten, state,
            when (state) {
                ManualPickState.PLAYABLE -> ""
                ManualPickState.RATE_LIMITED ->
                    "Rate-limited — wait a bit " +
                        "and tap again"
                ManualPickState.DEADLINE_DEFERRED ->
                    "Not tried in time — tap to load"
                ManualPickState.NOT_TRIED ->
                    "Not tried yet — tap to load"
                ManualPickState.FAILED ->
                    outcome.dropped.firstOrNull()?.reason
                        ?: "That server didn't answer"
                ManualPickState.STALE ->
                    "That server list changed — " +
                        "reopen Quality"
            },
            exactSlot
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
        // Failed in the ledger beside the object;
        // the extension object is never written.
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
                identity = hosterIdentityOf(hoster),
                origin = StreamWalkPolicy.RoadOrigin.TAP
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
        // Caller origin (1.23.37 review): manual=true
        // is the viewer's own test tap — manual lane,
        // manual breaker reading, TAP origin strike.
        // Default false is the background self-test:
        // the full cooldown binds, the manual first
        // try is never consumed here, and a real 429
        // notes as a background-origin strike.
        // Self-test continuation is never a Play/
        // Tap strike (1.23.38), manual lane or not.
        val origin = StreamWalkPolicy.RoadOrigin.SELF_TEST
        (if (manual) {
            SourceRateGate
                .manualBreakerRemainingSeconds(source)
        } else {
            SourceRateGate.breakerRemainingSeconds(source)
        })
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
                // Stated error on self-test road:
                // rotate pending, never FAILED mark
                // (1.23.38); hand tap may retry.
                pending.addPending(listOf(errorHoster))
                publishPendingServers(key)
                return emptyList()
            }
        // Restore-on-cancel (1.22.46 P1-D): pop is
        // not consumption until an outcome exists.
        var taken: Hoster? = null
        val outcome = try {
            // Lane follows the caller: background
            // self-test never consumes the manual
            // first try; a manual tap rides manual.
            SourceRateGate.run(
                source, manual = manual,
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
                                    manual = manual,
                                    origin = origin
                                )
                            }
                            registerExtraction(
                                source.id, episode.url,
                                hoster, created,
                                System.currentTimeMillis() +
                                    budgetMs,
                                origin = origin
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
        // Placeholder-only (review): variants kept
        // for their tap, nothing playable, no
        // failure verdict — pending/deferred on
        // the self-test road too, never FAILED.
        val placeholderOnly = isPlaceholderOnlyOutcome(
            outcome.videos.isEmpty(),
            outcome.pendingVariants.isEmpty(),
            outcome.dropped.isEmpty()
        )
        if (outcome.videos.isEmpty()) {
            taken?.let {
                noteOutcomeVariants(key, it, outcome)
            }
            if (placeholderOnly) {
                taken?.let {
                    pending.deferredOnlyKeys +=
                        hosterKey(it)
                    pending.restoreFront(it)
                    if (pending.ledger.stateOf(
                            hosterKey(it)
                        ) != StreamWalkPolicy
                            .SlotState.PLAYING
                    ) {
                        pending.markSlot(
                            it,
                            StreamWalkPolicy
                                .SlotState.NOT_TRIED
                        )
                    }
                    // Rotate behind the untried
                    // servers: the self-test walk
                    // asks the NEXT server next,
                    // never this placeholder again
                    // in a loop, and it stays
                    // pending/tappable throughout.
                    pending.remove(it)
                    pending.addPending(listOf(it))
                }
            } else if (
                isAbandonRefusalOutcome(outcome.errors)
            ) {
                taken?.let { pending.restoreFront(it) }
            } else {
                // Self-test failure rotates pending
                // (1.23.38): untapped server never
                // marked FAILED by a probe.
                taken?.let {
                    pending.remove(it)
                    pending.addPending(listOf(it))
                }
            }
            // Strike reads the CREATOR stamp: a
            // background self-test outcome never
            // blocks the first manual Play, a manual
            // tap outcome strikes as a tap, and a
            // raced outcome joined here keeps its
            // creator's reading either way. A real
            // 429 is also recorded on this exact
            // slot/host for its manual-tap wait.
            taken?.let {
                noteRateLimitScoped(
                    source, it, outcome.errors,
                    manualOrigin = StreamWalkPolicy
                        .originManual(outcome.origin)
                ) { live() }
            }
            if (outcome.errors.any {
                    SourceRateGate.isRateLimited(it)
                }
            ) {
                taken?.let {
                    pending.noteRateLimited(
                        it,
                        SourceRateGate
                            .breakerRemainingSeconds(source)
                            .coerceAtLeast(60L)
                    )
                }
            }
        } else {
            // Success beside a 429 video never strikes.
            taken?.let {
                noteOutcomeVariants(key, it, outcome)
                if (outcome.pendingVariants.isNotEmpty()) {
                    pending.restoreFront(it)
                }
                pending.markSlot(
                    it, StreamWalkPolicy.SlotState.READY
                )
            }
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
                    // No dropped row beside a success
                    // or a placeholder-only pending
                    // answer: one slot, one state.
                    if (outcome.videos.isEmpty() &&
                        !placeholderOnly
                    ) {
                        outcome.dropped
                    } else {
                        emptyList()
                    },
                    outcome.errors,
                    displayName = outcome.displayName,
                    identity = outcome.identity,
                    origin = outcome.origin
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
     * Resolve an episode to playable videos — SERIAL
     * server extraction, one at a time under one
     * resolve deadline, in stable (preference-aware)
     * order. The first playable answer exits at
     * once; the rest wait pending, tap-to-load
     * ([PendingHosters], published live for the
     * Quality/Server tab) until their own tap or an
     * explicit serial Load-all — never parallel,
     * never background, no auto drain
     * ([fetchRemaining] is a no-op). Only a 429 /
     * bot-challenge stops siblings; every other
     * failure (403/5xx/TLS/DNS/connect/timeout)
     * moves serially to the next server. A failed
     * server stays named + tappable with a plain
     * reason. Only when every tried server failed
     * (or the deadline cut the walk) does this throw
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
        doorMediaId: Int? = null,
        // Actual creator origin (1.23.38): download
        // resolves ride manual=true for the rate
        // gate but must never strike/park as Play.
        origin: StreamWalkPolicy.RoadOrigin? = null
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
        if (manual && probeBudgetMs == null) {
            // A fresh Play tap supersedes any explicit
            // Load-all still running for this episode:
            // cancel the job, never let it ask another
            // unselected server behind the new walk.
            pendingByKey[epochKey]?.drainJob?.cancel()
        }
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
                    autoTypeGate, preferredServer, origin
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
            val actualPlayRoad = origin?.let {
                StreamWalkPolicy.originManual(it)
            } ?: (manual && probeBudgetMs == null)
            if (!live() || !actualPlayRoad) {
                // Background/download/self-test roads
                // park no dropped rows (1.23.38).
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
                if (live() && !result.typeSkip &&
                    actualPlayRoad
                ) {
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
                // Health only after advance proof (1.23.35), not extraction.
                // A previous episode's details fill
                // is cancelled outright (1.23.30);
                // this episode's fill starts only
                // after its first frame.
                if (recordDoor) {
                    for ((otherKey, other) in pendingByKey) {
                        if (otherKey != key) {
                            other.drainJob?.cancel()
                        }
                    }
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
        val deadlineDeferred: Boolean = false,
        // Unresolved variants kept for a tap: never
        // hidden, never auto-resolved behind playback.
        val pendingVariants: List<Video> = emptyList(),
        // Creator road origin (1.23.37 review),
        // stamped by fetchHosterGuarded — the road
        // that CREATED this extraction, never a
        // road that merely joined it raced. Strike
        // and dropped-park decisions read this
        // stamp, not the joiner's own origin.
        // Default SELF_TEST (never strikes) keeps
        // every older construction safe.
        var origin: StreamWalkPolicy.RoadOrigin =
            StreamWalkPolicy.RoadOrigin.SELF_TEST
    )

    /** Crude type read of a server/video name — ordering
     *  only; the player's own parse stays the display
     *  truth. */
    private fun typeOfText(text: String): String =
        StreamWalkPolicy.statedType(text)

    // Hoster-name type wins; mixed carried titles
    // read unstated (1.22.46, policy statedTypeOf).
    private fun statedTypeOf(hoster: Hoster): String =
        // Whole-word evidence only: hoster name,
        // stated status text, carried video titles,
        // carried subtitle/audio track labels, and
        // strict whole-segment hoster-URL tokens.
        // internalData / memo are opaque extension
        // state and are NEVER mined for a type.
        StreamWalkPolicy.statedTypeOf(
            hosterName = hoster.hosterName,
            videoTitles = hoster.videoList.orEmpty()
                .map { it.videoTitle },
            statusText = StreamWalkPolicy.hosterStatusText(
                hoster.hosterName,
                statusName = hoster.status.name
            ),
            hosterUrl = hoster.hosterUrl,
            subtitleTrackLabels = hoster.videoList
                .orEmpty()
                .flatMap { it.subtitleTracks }
                .map { it.lang },
            audioTrackLabels = hoster.videoList
                .orEmpty()
                .flatMap { it.audioTracks }
                .map { it.lang },
            hasSubtitleTracks = hoster.videoList
                .orEmpty()
                .any { it.subtitleTracks.isNotEmpty() }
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
                System.identityHashCode(hoster)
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

    /**
     * 429 breaker scoping: an EMBED host's 429 strikes
     * only that slot/host (the pending ledger's
     * noteRateLimited), NEVER the source-wide breaker
     * — one embed rate-limiting must not block the
     * whole source, its catalog, or untouched servers.
     * Only a 429 on the source's own root (or with no
     * host stated, where the extension's road is the
     * source site itself) strikes the source breaker.
     * Returns true when the source breaker was noted.
     */
    private fun noteRateLimitScoped(
        source: AnimeCatalogueSource,
        hoster: Hoster,
        errors: List<Throwable>,
        manualOrigin: Boolean,
        live: () -> Boolean
    ): Boolean {
        if (errors.none {
                SourceRateGate.isRateLimited(it)
            }
        ) {
            return false
        }
        val host = StreamWalkPolicy.urlHost(hoster.hosterUrl)
            .ifBlank {
                hoster.videoList.orEmpty()
                    .firstNotNullOfOrNull {
                        StreamWalkPolicy.urlHost(it.videoUrl)
                            .takeIf { h -> h.isNotBlank() }
                    }.orEmpty()
            }
        val sourceRoot = StreamWalkPolicy.hostRoot(
            StreamWalkPolicy.urlHost(sourceBaseOf(source).orEmpty())
        )
        val embedHost = host.isNotBlank() &&
            sourceRoot.isNotBlank() &&
            StreamWalkPolicy.hostRoot(host) != sourceRoot
        if (embedHost) return false
        SourceRateGate.notePossibleRateLimit(
            source, errors,
            manualOrigin = manualOrigin,
            guard = live
        )
        return true
    }

    /** Keep an outcome's unresolved variants beside
     *  their slot in the live pending set. */
    private fun noteOutcomeVariants(
        key: String,
        hoster: Hoster,
        outcome: HosterOutcome
    ) {
        if (outcome.pendingVariants.isEmpty()) return
        livePending(key)?.addPendingVariants(
            hoster, outcome.pendingVariants
        )
    }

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
        preferredServer: String? = null,
        origin: StreamWalkPolicy.RoadOrigin? = null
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
        // tappable pending rows, deferred-only so
        // the automatic fill never re-asks them
        // (1.23.33; FAILED-sticky from listing made
        // the fill skip them forever). The auto
        // walk still skips them; a hand tap retries.
        fun storeOrderedPending() {
            val errorHosters = ordered.filter {
                it.status == Hoster.State.ERROR
            }
            storePending(
                source, episode,
                ordered,
                StreamWalkPolicy.primaryTypeOf(
                    preferredType,
                    ordered.firstOrNull()
                        ?.let { statedTypeOf(it) }
                        .orEmpty()
                ),
                preferredLanguage = preferredLanguage,
                deferredOnly = errorHosters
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
        // Sibling gate + Sub/Dub non-crossing: ONLY a
        // 429 / bot-challenge stops siblings of its
        // group; 403/419/5xx/TLS/DNS/connect/timeout
        // are item failures and the next server keeps
        // its serial try. The auto walk never crosses
        // Sub/Dub silently (a dual multi server is
        // neutral and may always try; manual Quality
        // pick bypasses both gates). Skipped hosters
        // stay pending for a tap, named below.
        // Serial only: one server at a time,
        // remembered/preferred first (ordering above),
        // first playable exits at once. Unselected
        // servers are never opened in parallel or
        // background — only their own tap or an
        // explicit serial Load-all asks them.
        val gate = StreamWalkPolicy.WalkGate(
            StreamWalkPolicy.primaryTypeOf(
                preferredType,
                ordered.firstOrNull()?.let { statedTypeOf(it) }
                    .orEmpty()
            )
        )
        val skipped = mutableListOf<Pair<Hoster, String>>()
        var triedCount = 0
        val triedHosters = mutableListOf<Hoster>()
        var untried: List<Hoster> = ordered
        // Bounded race like other apps (1.23.31):
        // weak 1 / normal 2 / powerful 3 candidates,
        // first playable exits, 429 stops launching.
        // Serial candidate-by-candidate made one slow
        // dead server hold AniSnatch for its full cap.
        // Serial first candidate (1.23.35): parallel
        // race starved AniSnatch and competed with
        // itself; first proved plays, rest pending.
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
        // ---- Stream walk scheduler (code map) ----
        // Sequential candidate loop under ONE resolve
        // deadline: ask one server, collect it, first
        // playable exits; a 429/challenge hard-stops
        // launching; every other failure moves to the
        // next candidate serially. No parallel, no
        // hedge, no background drain.
        kotlinx.coroutines.coroutineScope {
            val walkScope = this
            val inFlight =
                mutableMapOf<Int, kotlinx.coroutines.Deferred<HosterOutcome>>()
            val startedAt = mutableMapOf<Int, Long>()
            var stopLaunching = false
            var firstSuccessAtMs = 0L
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
                    // Slot state lives beside the object
                    // in the pending ledger (storePending
                    // below); the extension's hoster is
                    // never written — our ERROR on it
                    // poisoned its next reuse.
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
                            (outcome.deadlineDeferred ||
                                outcome.errors.any {
                                    SourceRateGate
                                        .isRateLimited(it)
                                })
                        ) {
                            // Not tried in time / rate-
                            // limited: back to PENDING
                            // with its plain wait, never
                            // failed.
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
                                // One slot, one state: a
                                // playable answer is ready
                                // even when a variant
                                // dropped — never ready AND
                                // failed (Quality clutter).
                                failed = emptyList(),
                                answered = listOf(
                                    ordered[index]
                                ),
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
                    noteOutcomeVariants(
                        droppedKey(source, episode),
                        ordered[index], outcome
                    )
                    if (outcome.videos.isEmpty()) {
                        // Embed 429: slot/host only,
                        // never the source breaker.
                        noteRateLimitScoped(
                            source, ordered[index],
                            outcome.errors,
                            manualOrigin =
                                StreamWalkPolicy
                                    .originManual(
                                        outcome.origin
                                    )
                        ) { live() }
                        if (outcome.errors.any {
                                SourceRateGate
                                    .isRateLimited(it)
                            }
                        ) {
                            livePending(
                                droppedKey(source, episode)
                            )?.noteRateLimited(
                                ordered[index],
                                SourceRateGate
                                    .breakerRemainingSeconds(
                                        source
                                    ).coerceAtLeast(60L)
                            )
                        }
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
                    // Bounded race: fill free lanes
                    // with the next candidates in
                    // extension/preference order.
                    val inFlightRoots = inFlight.keys
                        .map {
                            domainKeyOf(source, ordered[it])
                        }.toSet()
                    val batchRoots = mutableSetOf<String>()
                    val batch = launchable.filter { index ->
                        val root = domainKeyOf(
                            source, ordered[index]
                        )
                        root !in inFlightRoots &&
                            batchRoots.add(root)
                    }.take(
                        (parallelCap - inFlight.size)
                            .coerceAtLeast(0)
                    )
                    for (index in batch) {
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
                                                null,
                                            origin = origin
                                                ?: if (
                                                    manual &&
                                                    probeBudgetMs ==
                                                    null
                                                ) {
                                                    StreamWalkPolicy
                                                        .RoadOrigin
                                                        .PLAY
                                                } else {
                                                    StreamWalkPolicy
                                                        .RoadOrigin
                                                        .SELF_TEST
                                                }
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
                                            ),
                                        origin = origin
                                            ?: if (
                                                manual &&
                                                probeBudgetMs ==
                                                null
                                            ) {
                                                StreamWalkPolicy
                                                    .RoadOrigin
                                                    .PLAY
                                            } else {
                                                StreamWalkPolicy
                                                    .RoadOrigin
                                                    .SELF_TEST
                                            }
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
                    if (waitedMs > 60_000L) break
                    if (firstSuccessAtMs > 0L) break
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
                    // 429 hard stop: no new launches,
                    // no retry, no Unlock. A success
                    // already landed is kept; the
                    // walk's own in-flight cancels,
                    // a joined hand pick keeps running
                    // for the viewer.
                    stopLaunching = true
                    inFlight.entries
                        .filter {
                            it.key !in sharedIndices
                        }
                        .forEach { it.value.cancel() }
                    inFlight.clear()
                    break
                }
                // Preference grace: a fast lower
                // server does not beat an earlier
                // preferred server still extracting
                // for up to 3s.
                val graceWaiting = false // grace 0: first proved exits at once
                if (successes.isNotEmpty() && !graceWaiting) {
                    // First playable exits AT ONCE:
                    // no grace/collect wait, no sibling
                    // opened behind it. The rest stay
                    // tap-to-load pending.
                    stopLaunching = true
                    inFlight.entries
                        .filter {
                            it.key !in sharedIndices
                        }
                        .forEach { it.value.cancel() }
                    inFlight.clear()
                    break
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
            // Timeout-only and stated-ERROR are
            // not proven dead (1.23.33): pending
            // deferred-only (tap / manual Load all
            // re-asks; the automatic fill does not
            // hammer), never FAILED-sticky.
            fun timedOutOnly(
                outcome: HosterOutcome
            ): Boolean =
                outcome.videos.isEmpty() &&
                    outcome.errors.isNotEmpty() &&
                    outcome.errors.all {
                        StreamWalkPolicy
                            .isTimeoutFailure(it)
                    }
            val deadlinePending = triedHosters
                .zip(outcomes)
                .filter {
                    it.second.videos.isEmpty() &&
                        (it.second.deadlineDeferred ||
                            timedOutOnly(it.second) ||
                            it.second.errors.any { e ->
                                SourceRateGate
                                    .isRateLimited(e)
                            })
                }
                .map { it.first }
            val failedTried = triedHosters.zip(outcomes)
                .filter { (hoster, outcome) ->
                    // Only actual Play/Tap creator
                    // origin parks FAILED (1.23.38).
                    StreamWalkPolicy.originManual(
                        outcome.origin
                    ) &&
                    listingParksFailed(
                        videosEmpty =
                            outcome.videos.isEmpty(),
                        deadlineDeferred =
                            outcome.deadlineDeferred,
                        rateLimited =
                            outcome.errors.any { e ->
                                SourceRateGate
                                    .isRateLimited(e)
                            },
                        timedOutOnly =
                            timedOutOnly(outcome),
                        statedError = hoster.status ==
                            Hoster.State.ERROR
                    )
                }
                .map { it.first }
            val statusErrorUntried = untried.filter {
                it.status == Hoster.State.ERROR
            }
            val timeoutTried = triedHosters
                .zip(outcomes)
                .filter { timedOutOnly(it.second) }
                .map { it.first }
            storePending(
                source, episode,
                untried + deferredOnlyHosters +
                    deadlinePending,
                gate.primaryType,
                failed = failedTried,
                preferredLanguage = preferredLanguage,
                deferredOnly = deferredOnlyHosters +
                    statusErrorUntried + timeoutTried,
                answered = ordered.filterIndexed { i, _ ->
                    slots[i]?.videos?.isNotEmpty() == true
                },
                failedVerdicts = triedHosters
                    .zip(outcomes)
                    .mapNotNull { (hoster, outcome) ->
                        outcome.dropped.firstOrNull()
                            ?.let {
                                hosterKey(hoster) to
                                    it.verdict
                            }
                    }.toMap()
            )
            // Variants noted during collect may have
            // found no live pending set yet (this store
            // just created it): register them now so
            // no unresolved variant is lost/hidden.
            slots.forEachIndexed { index, outcome ->
                if (outcome != null) {
                    noteOutcomeVariants(
                        droppedKey(source, episode),
                        ordered[index], outcome
                    )
                }
            }
            if (manual && probeBudgetMs == null) {
                // Success or failure alike: this set
                // is the player's Server-tab set until
                // a newer manual resolve replaces it.
                noteManualPendingIdentity(source, episode)
            }
            // First playable slot counts as playing;
            // every other listed slot keeps its one
            // ledger bucket. Accounting into
            // Diagnostics: listed = ready + notTried
            // + failed + playing, assertable as data
            // via serverSlotAccounting.
            val playingHoster = triedHosters
                .zip(outcomes)
                .firstOrNull {
                    it.second.videos.isNotEmpty()
                }?.first
            if (playingHoster != null) {
                val pendingNow = livePending(
                    droppedKey(source, episode)
                )
                if (pendingNow != null) {
                    // Ready candidate; first frame
                    // promotes to playing (1.23.29).
                    pendingNow.markReadyCandidate(playingHoster)
                    publishPendingServers(
                        droppedKey(source, episode)
                    )
                }
                // No pending set: accounting stays
                // ready until first frame promotes it;
                // extraction alone is never playing.
            }
            noteAccountingLine(
                droppedKey(source, episode), source.name
            )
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
        // it must NEVER sit on the play path (1.22.34)
        // and never rides the details fill (1.23.30).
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
        representativeOnly: Boolean = false,
        detailsOnly: Boolean = false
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
            // generation-discarded. Extraction is
            // bounded BEFORE it starts to leave the
            // resolve reserve inside the candidate
            // (1.23.27, both legs): a slow extractor
            // cannot eat the whole candidate and leave
            // resolve ~1.5s to hard-fail in.
            abandonable(
                source.id,
                StreamWalkPolicy.extractionLegMs(
                    remainingMs(),
                    postProcessWillRun = !detailsOnly &&
                        (expandAuto || resolveAllVariants),
                    manual = manual,
                    resolveWillRun = !detailsOnly &&
                        source is AnimeHttpSource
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
            // 1.23.32: half the shown servers can't
            // run is core failure, not an honest-fail
            // list. One fresh retry for every
            // extraction failure except 429 (never
            // hammer a rate limit): refused/500/
            // link-shape/no-answer under parallel
            // details load often answers serially
            // on the retry, like a tap in other
            // apps. Repaired address when scheme
            // crash gave one, else original hoster
            // exactly as stated.
            // No timeout retry (1.23.35); a real
            // failure answer / repaired scheme retries
            // once, no delay.
            if (StreamWalkPolicy.isTimeoutFailure(t) ||
                SourceRateGate.isRateLimited(t) ||
                remainingMs() < 3_000L
            ) {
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
                        remainingMs(),
                        postProcessWillRun = !detailsOnly &&
                            (expandAuto ||
                                resolveAllVariants),
                        manual = manual,
                        resolveWillRun = !detailsOnly &&
                            source is AnimeHttpSource
                    ),
                    "server ${hoster.hosterName} repaired-link",
                    manual = abandonManual
                ) {
                    withSourceBase(source) {
                        source.getVideoList(
                            if (repaired != null) {
                                hoster.copy(
                                    hosterUrl = repaired
                                )
                            } else {
                                hoster
                            }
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
        // Details-only = list like other apps
        // (1.23.31): getVideoList already answered;
        // every stated Video is a quality row, NO
        // representative resolveVideo (that extra
        // resolve marked 8/9 AnimeX servers failed
        // before a tap). Usable stated links ride;
        // master playlists expand details-only
        // (playlist fetch, no segments) so 720p
        // inside a master shows; placeholder links
        // stay pending variants for their tap.
        if (detailsOnly) {
            // 1.23.32: initialized filter removed —
            // AnimeX stated variants are uninitialized
            // placeholders-or-links; filtering them
            // left usable empty, expansion ran on
            // nothing, and 720 never showed. A usable
            // stated address is a details row; a
            // placeholder normalizes to null and
            // stays a pending variant for its tap.
            val usable = orderedVids
                .filter {
                    it.status != Video.State.ERROR
                }
                .mapNotNull { normalizedVideo(it) }
                .distinctBy { videoDedupeKey(it) }
            // Expand only a single-master shape:
            // separate stated qualities already are
            // rows, fetching each variant playlist
            // is fan-out for no new height.
            // 1.23.32: NO stated-count gate. Zoro
            // states 1080+480, so the old <=1 gate
            // returned it untouched and never
            // checked whether the 1080 link is a
            // master containing 720. Expand the
            // highest stated playlist regardless of
            // count, merge the rest back.
            val expansion = expandHighestPlaylist(
                hoster.hosterName, usable,
                // Strip reserve (review): expansion
                // stops short of the candidate
                // deadline so the strip below keeps
                // its slice of it.
                minOf(
                    System.currentTimeMillis() +
                        minOf(6_000L, remainingMs()
                            .coerceAtLeast(0L)),
                    preStripDeadlineMs(
                        System.currentTimeMillis(),
                        startedAt + budgetMs
                    )
                )
            )
            return HosterOutcome(
                hoster.hosterName,
                // Verified in-stream audio stripped
                // on the details road too (every
                // road, 1.23.37): a stated master +
                // its own rendition must never reach
                // Quality as a split merge. Bounded
                // by this candidate's own deadline,
                // playlist cache shared with the
                // expansion above, signed masters
                // never fetched. Track RECOVERY
                // stays deferred off this road.
                stripVerifiedInStreamAudio(
                    expansion.videos,
                    startedAt + budgetMs
                ),
                emptyList(),
                if (expansion.rateLimited) {
                    listOf(HttpException(429))
                } else {
                    emptyList()
                },
                displayName = hosterDisplayName(hoster),
                deferredVariants = true,
                identity = hosterIdentityOf(hoster),
                // Every stated variant rides pending
                // too (1.23.32): Quality shows its
                // height and its tap resolves exactly
                // it, even beside a usable stated link.
                pendingVariants = orderedVids.filter {
                    it.status != Video.State.ERROR
                }
            )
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
                    // Name + title/track facts only:
                    // opaque internalData/memo are
                    // never parsed for type/language.
                    groupKey = StreamWalkPolicy
                        .statedTypeOf(
                            hoster.hosterName,
                            listOf(video.videoTitle)
                        ) + "|" + StreamWalkPolicy
                        .videoLanguageSignature(
                            video.videoTitle,
                            video.subtitleTracks.map { it.lang },
                            video.audioTracks.map { it.lang }
                        ),
                    // Representative = nearest the
                    // viewer's Preferred quality, not a
                    // hardcoded 1080 (second-review P2).
                    score = -kotlin.math.abs(
                        (video.resolution ?: 720) -
                            PlaybackSettings
                                .cachedPreferredQuality
                    ),
                    // Representative choice sees
                    // initialized ONLY for a usable
                    // unsigned address (review): an
                    // initialized placeholder or
                    // signed address passes false —
                    // it cannot play as stated, so
                    // it never wins the tie-break
                    // over a ready variant.
                    initialized = representativeInitialized(
                        video.initialized,
                        normalizeUrlForPlayback(
                            video.videoUrl, hosterBase
                        ) ?: normalizeUrlForPlayback(
                            video.videoUrl,
                            sourceBaseOf(source)
                        )
                    )
                )
            },
            deferVariants = deferVariants
        )
        var deferredVariants = false
        var deadlineDeferred = false
        // Unresolved variants kept for a tap, exactly
        // as the extension stated them: never hidden,
        // never auto-resolved behind playback.
        val pendingVariants = mutableListOf<Video>()
        // Bounded draw past this candidate, spent
        // across every resolve of this hoster in
        // total (1.23.27, policy cap).
        var resolveOverdrawUsedMs = 0L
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
                    stated == null -> {
                        deferredAny = true
                        pendingVariants += orderedVids[idx]
                    }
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
                    candidateRemainingMs = remainingMs(),
                    manual = manual,
                    overdrawUsedMs = resolveOverdrawUsedMs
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
                    // Kept listed AND kept resolvable
                    // (1.23.29): every deferred variant
                    // rides pendingVariants so its
                    // quality tap can resolve exactly
                    // it — stated address or not.
                    deferredVariants = true
                    pendingVariants += v
                    if (stated != null &&
                        out.none {
                            videoDedupeKey(it) ==
                                videoDedupeKey(stated)
                        }
                    ) {
                        out += stated
                    }
                    // Same-URL variant may differ in
                    // language/audio/subtitles: kept
                    // above as a tappable pending
                    // variant, never silently dropped.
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
                (v.initialized &&
                    normalizedVideo(v) != null)
            ) {
                // Already initialized WITH a usable
                // address means the extension already
                // finished this video: its link,
                // headers and tracks are final and it
                // is never resolved again. Asking
                // again is the extra round trip that
                // lost working links (and time) on
                // ready servers. An initialized
                // PLACEHOLDER (no usable address)
                // falls through and must resolve
                // (1.23.37) — initialized never
                // strands a representative.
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
            // Resolve share (1.23.27): at most 8s
            // per video manual (5s background), drawn
            // from candidate-remaining plus the
            // bounded overdraw still unused — a slow
            // extraction leaving 1.5s still gets a
            // real resolve try, serially, and the
            // total past-the-bound draw is capped.
            // No share left = sweep: stated links
            // ride, the rest defers, never a timeout
            // failure dressed as a dead server.
            val remainingAtResolveStart = remainingMs()
            val share = StreamWalkPolicy
                .candidateResolveShareMs(
                    manual, remainingAtResolveStart,
                    resolveOverdrawUsedMs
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
            resolveOverdrawUsedMs += StreamWalkPolicy
                .resolveOverdrawConsumedMs(
                    remainingAtResolveStart,
                    System.currentTimeMillis() -
                        resolveStartedAt
                )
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
            // One decision door (1.23.27): a usable
            // original is never hard-failed away —
            // not on resolve throw, nothing-back,
            // unusable address, or resolved ERROR.
            when (
                StreamWalkPolicy.resolveChoice(
                    resolvedError = resolved != null &&
                        resolved.status ==
                        Video.State.ERROR,
                    resolvedUsable = resolvedUsable,
                    originalUsable = originalUsable
                )
            ) {
                StreamWalkPolicy.ResolveChoice.RESOLVED ->
                    out += resolvedNormalized!!
                StreamWalkPolicy.ResolveChoice.ORIGINAL ->
                    out += originalNormalized!!
                StreamWalkPolicy.ResolveChoice.FAILED -> {
                    when {
                        resolved != null &&
                            resolved.status ==
                            Video.State.ERROR -> {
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
                        resolved == null &&
                            resolveError == null -> {
                            val err = IllegalStateException(
                                "Server ${hoster.hosterName} could not resolve ${v.videoTitle}"
                            )
                            errors += err
                            resolveFailures +=
                                "${v.videoTitle.ifBlank { "(untitled video)" }}: resolveVideo returned nothing"
                        }
                        resolved != null -> {
                            val err = IllegalStateException(
                                "Server ${hoster.hosterName} resolved ${v.videoTitle} to no address"
                            )
                            errors += err
                            resolveFailures +=
                                "${v.videoTitle.ifBlank { "(untitled video)" }}: " +
                                "unusable link shape (" +
                                urlShapeClass(
                                    resolved.videoUrl
                                ) + ")"
                        }
                        else -> {
                            val t = resolveError!!
                            errors += t
                            resolveFailures +=
                                "${v.videoTitle.ifBlank { "(untitled video)" }}: ${t.stackTraceToString()}"
                        }
                    }
                }
            }
        }
        // Every stated variant is listed (1.23.32):
        // a variant the resolve loop never reached
        // (sweep/deadline/representative-only) must
        // still show its height in Quality and
        // resolve on its tap — never vanish.
        pendingVariants += orderedVids.filter {
            it.status != Video.State.ERROR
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
                // Candidate bound plus only the
                // bounded resolve overdraw actually
                // spent — post-processing never opens
                // a fresh unbounded road.
                startedAt + budgetMs +
                    resolveOverdrawUsedMs
            )
        Diagnostics.noteAttemptStage(
            "resolve",
            serverLabel = hosterDisplayName(hoster)
        )
        // Split post-processing (1.23.37): track
        // RECOVERY is speculative playlist
        // archaeology and stays deferred off the
        // Play hot path — it runs only on an
        // explicit road (a hand tap resolving all
        // variants, Load-all, or Auto expansion)
        // inside the shared post deadline, and a
        // playing link missing subtitles earns them
        // through the explicit single-slot donor tap
        // (fetchSubtitleDonorManual), never a
        // background drain. The verified in-stream
        // -audio STRIP is not speculative: handing
        // the player a master plus its own rendition
        // is the split merge that breaks playback,
        // so it runs on EVERY road below, inside
        // the same shared deadline, signed masters
        // never fetched.
        val deferRecovery = detailsOnly ||
            (!expandAuto && !resolveAllVariants)
        // 1.23.32 ROOT FIX: expandAuto was never
        // true at any caller, so master expansion
        // was dead code and Zoro showed only the
        // stated 1080/480, never the master's 720.
        // Expansion now EXECUTES on every road
        // with a playable link: first playlist-like
        // video only, bounded 1.5s on the play road
        // (full post deadline on explicit roads),
        // playlist fetch only, no segments. A
        // variant playlist parses to no renditions
        // and rides unchanged.
        // Expansion OFF the play road (1.23.35):
        // details fill / panel / explicit roads only,
        // never before first frame.
        // Strip reserve (review): expansion and
        // recovery stop short of the shared post
        // deadline; the strip below keeps the
        // reserved slice and always gets its try.
        val preStripDeadline = preStripDeadlineMs(
            System.currentTimeMillis(), postDeadline
        )
        val expansion = if (out.isNotEmpty() &&
            (expandAuto || resolveAllVariants)
        ) {
            expandHighestPlaylist(
                hoster.hosterName, out, preStripDeadline
            )
        } else {
            ExpansionOutcome(out, rateLimited = false)
        }
        val recovered = if (deferRecovery) {
            expansion.videos
        } else {
            recoverMissingTracks(
                expansion.videos, preStripDeadline
            )
        }
        val processed = stripVerifiedInStreamAudio(
            recovered, postDeadline
        )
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
                deadlineDeferred) && out.isNotEmpty(),
            identity = hosterIdentityOf(hoster),
            deadlineDeferred = deadlineDeferred,
            // Full identity dedupe (1.23.38): URL+
            // title collapsed header/codec/audio
            // twins before addPendingVariants.
            pendingVariants = pendingVariants
                .distinctBy {
                    videoIdentityKey(
                        it, hosterIdentityOf(hoster)
                    )
                }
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
        // Signed guard (1.23.37): a signed playlist
        // is NEVER fetched by expansion / recovery /
        // strip — probing it can burn a single-use
        // link before the viewer's tap prepares it
        // directly. No HTTP, no cache read or write;
        // every caller keeps its stated row/track
        // exactly as given.
        if (StreamWalkPolicy.looksSignedUrl(
                url.toString()
            )
        ) {
            return PlaylistFetch(null)
        }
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
                        // Normalized dedupe (1.23.37):
                        // one rendition stated relative
                        // / host-cased / default-port
                        // and recovered absolute is ONE
                        // track, never two rows; the
                        // stated copy (first) wins and
                        // its URL rides byte-exact.
                        normalizedTrackDedupeKey(
                            it.lang, it.url,
                            video.videoUrl
                        )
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
        val bandwidth: Long = 0L,
        val identity: String = "",
        val codecs: String = "",
        val audioGroup: String = "",
        val subtitlesGroup: String = ""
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
    ): ExpansionOutcome {
        val deadlineMs =
            System.currentTimeMillis() + budgetMs
        // Strip reserve (review): expansion stops
        // short of the budget; the strip below
        // keeps its slice of the same deadline.
        val expanded = expandAutoRenditions(
            hosterName, videos,
            preStripDeadlineMs(
                System.currentTimeMillis(), deadlineMs
            )
        )
        // Verified in-stream audio stripped on
        // this road too (every road, 1.23.37),
        // inside the same budget; the playlist
        // cache is shared with expansion and a
        // signed master is never fetched.
        return ExpansionOutcome(
            stripVerifiedInStreamAudio(
                expanded.videos, deadlineMs
            ),
            rateLimited = expanded.rateLimited
        )
    }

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
    /** Expand highest playlist-like link, falling
     *  back through stated qualities (gate: highest
     *  stated may be a plain file while a lower
     *  stated link is the master). Serial, bounded
     *  by deadline, 429 stops. Merge rest back. */
    private fun expandHighestPlaylist(
        hosterName: String,
        videos: List<Video>,
        deadlineMs: Long
    ): ExpansionOutcome {
        if (videos.isEmpty()) return ExpansionOutcome(videos)
        // Every playlist-like candidate expands
        // serially (1.23.35): highest-only left a
        // second master (JP/EN) unexpanded forever.
        // Known-dead/429 stops launching; union of
        // all expanded + untouched rest.
        val out = mutableListOf<Video>()
        var rateLimited = false
        for (candidate in videos) {
            if (rateLimited ||
                StreamWalkPolicy.looksSignedUrl(candidate.videoUrl) ||
                !StreamWalkPolicy.isPlaylistLike(candidate.videoUrl) ||
                System.currentTimeMillis() > deadlineMs - 400L
            ) { out += candidate; continue }
            val exp = expandAutoRenditions(
                hosterName, listOf(candidate), deadlineMs)
            out += exp.videos
            if (exp.rateLimited) rateLimited = true
        }
        return ExpansionOutcome(out, rateLimited)
    }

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
        // is never trusted as the height list. Bare
        // heights ("420"), dimensions ("1280x720")
        // and bitrate words clean too — a bare 420
        // left in the base named every expanded row
        // "… 420 1080p" (1.23.37 review).
        val cleanTitle = video.videoTitle.trim()
            .replace(
                Regex(
                    """\b\d{3,4}\s*[xX×]\s*\d{3,4}\b"""
                ), " "
            )
            .replace(
                Regex(
                    """\b\d{3,4}\s?p\b""",
                    RegexOption.IGNORE_CASE
                ), " "
            )
            .replace(
                Regex(
                    """\b(2160|1440|1080|720|576|540|""" +
                        """480|420|360|320|270|240|144)\b"""
                ), " "
            )
            .replace(
                Regex(
                    """\b\d+(?:\.\d+)?\s*""" +
                        """(?:mbps|kbps)\b""",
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
        val best = renditions
            .map { it.height }
            .filter { it > 0 }
            .maxOrNull()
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
                // Factless rows no longer reach
                // here (masterQualityRows), and a
                // height of 0 must never read "0p"
                // if one ever does.
                (row.height ?: 0) > 0 ->
                    "${row.height}p"
                else -> "Quality not stated"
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
                        .takeIf { it > 0 }
                        ?.coerceAtMost(
                            Int.MAX_VALUE.toLong()
                        )?.toInt()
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
                    bandwidth = row.bandwidth,
                    identity = row.identity,
                    codecs = row.codecs,
                    audioGroup = row.audioGroup,
                    subtitlesGroup =
                        row.subtitlesGroup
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
        // Expansion replaces the stated row only
        // when a pinned row represents its stated
        // height. A stated 420 the master does not
        // declare (rows 1080/720/Auto) is a choice
        // the source offered — keep the original
        // row beside the expanded rows instead of
        // silently replacing it away. A factless /
        // bare original is represented by Auto.
        val statedHeight = video.resolution
            ?.takeIf { it > 0 }
            ?: statedHeightFromTitle(video.videoTitle)
        // Represented means height AND stated
        // bitrate (1.23.38): a stated 720 at its
        // own bitrate beside a pinned 720 at
        // another is a different choice — keep
        // both, never replace the stated row.
        // Always keep the stated original beside
        // expanded rows (1.23.38): represented
        // height/bitrate is not identity — codec,
        // audio group and stated facts may differ.
        // Exact-identity dedupe downstream is the
        // only collapse allowed.
        return ExpansionOutcome(listOf(video) + rows)
    }

}
