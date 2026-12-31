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
// Source rate gate and plain failure types
// Owns: 429 breaker, Cloudflare challenge type, abandon-cap refusal
// Must never break: 429 never becomes Unlock, background limits never block manual Play
// Split out of the original big file in the 1.22.55 code-cleaning
// update. Behaviour-preserving move only — same package, same
// names, no logic change. See CODEMAP.md at the repo root.
// ============================================================


/** Plain-words rate-limit failure: the message IS the sentence
 *  the viewer reads (plainUserReason passes it through). A
 *  countdown is shown ONLY when the server itself stated a
 *  wait ([waitSeconds] parsed from its own answer); when it
 *  did not, no number is invented. */
class SourceRateLimitedException(
    waitSeconds: Long? = null,
    // 1.22.45: only a wait the SITE stated is named as
    // the site's; our breaker cooldown is named as ours.
    statedBySite: Boolean = false,
    // 1.22.4 diagnostic: WHO said no. A real server 429 and
    // our own background quiet must never read the same —
    // the owner could not tell them apart.
    fromOurGate: Boolean = false
) : Exception(
    when {
        fromOurGate ->
            // Truthful gate wording: this binds BACKGROUND
            // checks only; a server-stated remaining wait is
            // named when we have one, never invented.
            "Background checks for this source are paused by " +
                "the app after it rate-limited us" +
                (if (waitSeconds != null && waitSeconds > 0) {
                    " — the site asked to wait about " +
                        "$waitSeconds seconds"
                } else {
                    ""
                }) +
                "; opening the source yourself still goes through"
        else -> StreamWalkPolicy.rateLimitedWords(
            waitSeconds, statedBySite
        )
    }
)

/** 1.22.4: the site answered with a Cloudflare check, not a
 *  rate limit. Named plainly, with the door that passes it:
 *  the WebView unlock (SourceWebUnlock) — solve once on the
 *  site's own page, cookies reused by extension HTTP. */
class SourceCloudflareChallengeException(code: Int) : Exception(
    "The site put up a Cloudflare check (HTTP $code) — " +
        "tap Unlock site on this source to pass it once"
)

/** Our own admission refusal: earlier abandoned blocking
 *  calls inside this source are still lingering, so no
 *  new call was started. This is NOT site evidence — it
 *  never classifies as a domain failure and never
 *  poisons a server group (StreamWalkPolicy
 *  .isAbandonRefusal); siblings and hand picks may
 *  still be asked. */
class AbandonCapRefusalException(what: String) : Exception(
    "$what not started (earlier calls inside this " +
        "source are still running; not starting another)"
)

/**
 * Per-source request gate — Aniyomi-shaped (owner order:
 * source handling SAME AS ANIYOMI; a source browse was
 * answering "rate-limited 60s" on his own tap).
 *
 * What Aniyomi actually does (researched, behaviour only):
 * the app has NO per-source gate and NO cooldown. Tapping a
 * source calls fetchPopularAnime, searching calls
 * fetchSearchAnime, scrolling paginates — the request goes
 * straight to the extension. Rate limiting, where it exists,
 * lives INSIDE the extension as an OkHttp interceptor the
 * extension opted into (sliding-window permits/period that
 * delays, never fail-fast): one such client carries
 * none, only its search client limits to 2 requests/second.
 * Our host already provides that interceptor API
 * (eu.kanade...RateLimitInterceptor), so an extension that
 * wants pacing paces itself exactly as in Aniyomi.
 *
 * What Xanyme adds on top is only what Aniyomi does not
 * have: background work the viewer never asked for — the
 * install/startup self-test, the Details title matcher,
 * next-episode prefetch, download re-resolve. That work
 * must never eat the limit the viewer's own tap needs, so
 * ONLY background calls are gated:
 *
 *  - MANUAL calls (browse/search the viewer typed or
 *    tapped, opening a show, Play) bypass the gate
 *    entirely: no queue behind background work, no spacing,
 *    no cooldown check. They register
 *    as active so background yields, then go straight to
 *    the extension, Aniyomi-style. If the server still
 *    answers 429, that real answer is shown plainly.
 *  - BACKGROUND calls serialise per source with a minimum
 *    spacing, wait while any manual call to that source is
 *    active, never retry a 429 (a retry spends the limit
 *    again), and go quiet for a minute after a real 429
 *    instead of hammering. The quiet binds background only.
 *  - A countdown reaches the viewer only when the server
 *    stated the wait itself (Retry-After / "try again in
 *    N seconds" in its answer). The old gate invented
 *    "wait about 60 seconds" after its own retry — that
 *    number was ours, not the server's, and it blocked the
 *    viewer's next tap. Both are gone.
 */
object SourceRateGate {
    private const val BG_MIN_SPACING_MS = 1_000L
    private const val BG_QUIET_AFTER_429_MS = 60_000L
    private const val YIELD_POLL_MS = 150L

    private class Gate {
        /** Serialises BACKGROUND calls only. Manual calls
         *  never take it, so they never queue. */
        val bgMutex = Mutex()
        var manualActive = 0
        var lastStartAt = 0L
        /** Background-only quiet after a real 429. */
        var bgQuietUntil = 0L
        /** When the server itself stated a wait, background
         *  also fails fast until then (with its countdown);
         *  manual still tries — the gate never blocks it. */
        var serverWaitUntil = 0L
        /** 1.22.45 road-separated 429 breakers: catalog
         *  and stream roads strike/clear independently —
         *  a catalog 429 never locks Play, catalog
         *  success never clears a stream breaker. The
         *  stream breaker blocks manual Play too (no
         *  hammering); the catalog breaker binds
         *  background only, manual catalog bypasses
         *  (Aniyomi shape restored). */
        var catalogUntil = 0L
        var catalogStrikes = 0
        var catalogLastStrikeAt = 0L
        var streamUntil = 0L
        var streamStrikes = 0
        var streamLastStrikeAt = 0L
        // Strike origin (universal resolver repair): a
        // background-only strike does not block the first
        // manual Play; a manual strike does. Persisted
        // honestly with the breaker line.
        var catalogManualStrike = false
        var catalogManualTryUsed = false
        var streamManualStrike = false
        var streamManualTryUsed = false
        // 1.22.46 dedupe by throwable IDENTITY (object
        // reference), never an identity hash code two
        // different failures could collide on.
        var lastStrikeThrowable: Throwable? = null
        var lastStrikeAt = 0L
        var lastStrikeRoad: Road? = null
    }

    enum class Road { CATALOG, STREAM }

    private var appContext: Context? = null

    /** Load persisted breaker cooldowns/strikes
     *  (1.22.45: a restart no longer clears them).
     *  Called once from MainActivity. */
    fun init(context: Context) {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences(
            "source_rate_gate", Context.MODE_PRIVATE
        )
        val now = System.currentTimeMillis()
        for (line in prefs.getStringSet("breakers", emptySet())
            .orEmpty()) {
            // Patch 3: a parked twin's breakers ride as
            // "idn\t<identity>\t<breaker line>".
            val parkedIdentity = if (
                line.startsWith("idn\t")
            ) {
                line.split('\t').getOrNull(1)
            } else {
                null
            }
            val breakerLine = if (parkedIdentity != null) {
                line.split('\t', limit = 3)
                    .getOrNull(2) ?: continue
            } else {
                line
            }
            val decoded = StreamWalkPolicy.decodeBreaker(
                breakerLine, now
            ) ?: continue
            val gate = if (parkedIdentity != null) {
                parkedGates.computeIfAbsent(
                    parkedIdentity
                ) { Gate() }
            } else {
                gates.computeIfAbsent(
                    decoded[0] as Long
                ) { Gate() }
            }
            synchronized(gate) {
                // Strikes decay across restart too
                // (1.22.46): a day-old strike count no
                // longer escalates today's cooldown.
                val lastMs = decoded[4] as Long
                val strikes = StreamWalkPolicy.decayedStrikes(
                    decoded[3] as Int, lastMs, now
                )
                if (decoded[1] == "stream") {
                    gate.streamUntil = decoded[2] as Long
                    gate.streamStrikes = strikes
                    gate.streamLastStrikeAt = lastMs
                    gate.streamManualStrike =
                        decoded.getOrNull(5) as? Boolean ?: false
                    gate.streamManualTryUsed =
                        decoded.getOrNull(6) as? Boolean ?: false
                } else {
                    gate.catalogUntil = decoded[2] as Long
                    gate.catalogStrikes = strikes
                    gate.catalogLastStrikeAt = lastMs
                    gate.catalogManualStrike =
                        decoded.getOrNull(5) as? Boolean ?: false
                    gate.catalogManualTryUsed =
                        decoded.getOrNull(6) as? Boolean ?: false
                }
            }
        }
    }

    private fun persist() {
        val context = appContext ?: return
        val lines = mutableSetOf<String>()
        for ((id, gate) in gates) {
            synchronized(gate) {
                if (gate.streamStrikes > 0) {
                    lines += StreamWalkPolicy.encodeBreaker(
                        id, "stream", gate.streamUntil,
                        gate.streamStrikes,
                        gate.streamLastStrikeAt,
                        gate.streamManualStrike,
                        gate.streamManualTryUsed
                    )
                }
                if (gate.catalogStrikes > 0) {
                    lines += StreamWalkPolicy.encodeBreaker(
                        id, "catalog", gate.catalogUntil,
                        gate.catalogStrikes,
                        gate.catalogLastStrikeAt,
                        gate.catalogManualStrike,
                        gate.catalogManualTryUsed
                    )
                }
            }
        }
        for ((identity, gate) in parkedGates) {
            synchronized(gate) {
                if (gate.streamStrikes > 0) {
                    lines += "idn\t" + identity + "\t" +
                        StreamWalkPolicy.encodeBreaker(
                            0L, "stream", gate.streamUntil,
                            gate.streamStrikes,
                            gate.streamLastStrikeAt,
                            gate.streamManualStrike,
                            gate.streamManualTryUsed
                        )
                }
                if (gate.catalogStrikes > 0) {
                    lines += "idn\t" + identity + "\t" +
                        StreamWalkPolicy.encodeBreaker(
                            0L, "catalog", gate.catalogUntil,
                            gate.catalogStrikes,
                            gate.catalogLastStrikeAt,
                            gate.catalogManualStrike,
                            gate.catalogManualTryUsed
                        )
                }
            }
        }
        context.getSharedPreferences(
            "source_rate_gate", Context.MODE_PRIVATE
        // commit(), not apply() (1.22.46): a strike
        // or clear must survive process death right
        // after it — apply()'s async write could be
        // lost and a restart would silently forgive
        // the cooldown. Infrequent, tiny write.
        ).edit().putStringSet("breakers", lines).commit()
    }

    private val gates = ConcurrentHashMap<Long, Gate>()

    // Patch 3 twins: breakers of the INACTIVE copy,
    // parked by identity. The live gate (keyed by id)
    // always belongs to the active copy; a switch
    // swaps breaker state, never shares it.
    private val parkedGates =
        ConcurrentHashMap<String, Gate>()

    private fun copyBreakers(from: Gate, to: Gate) {
        to.bgQuietUntil = from.bgQuietUntil
        to.serverWaitUntil = from.serverWaitUntil
        to.catalogUntil = from.catalogUntil
        to.catalogStrikes = from.catalogStrikes
        to.catalogLastStrikeAt = from.catalogLastStrikeAt
        to.catalogManualStrike = from.catalogManualStrike
        to.catalogManualTryUsed = from.catalogManualTryUsed
        to.streamUntil = from.streamUntil
        to.streamStrikes = from.streamStrikes
        to.streamLastStrikeAt = from.streamLastStrikeAt
        to.streamManualStrike = from.streamManualStrike
        to.streamManualTryUsed = from.streamManualTryUsed
        to.lastStrikeThrowable = null
        to.lastStrikeAt = 0L
        to.lastStrikeRoad = null
    }

    /** Twin switch: park the outgoing copy's breakers
     *  under its identity, restore the incoming
     *  copy's (clean when it never earned any). */
    fun swapGate(
        sourceId: Long,
        outgoingIdentity: String,
        incomingIdentity: String,
        parkOutgoing: Boolean = true
    ) {
        val live = gates.computeIfAbsent(sourceId) { Gate() }
        synchronized(live) {
            if (parkOutgoing) {
                val parked = Gate()
                copyBreakers(live, parked)
                parkedGates[outgoingIdentity] = parked
            }
            val incoming = parkedGates.remove(
                incomingIdentity
            )
            if (incoming == null) {
                copyBreakers(Gate(), live)
            } else {
                synchronized(incoming) {
                    copyBreakers(incoming, live)
                }
            }
        }
        persist()
    }

    /** Uninstall of one copy: its parked breakers go. */
    fun forgetGateIdentity(identity: String) {
        if (parkedGates.remove(identity) != null) {
            persist()
        }
    }

    /** Domain/mirror change or reset (Patch 2): forget
     *  this source's 429 breakers and background quiet —
     *  they were earned against the old domain and must
     *  not block the mirror. Persisted state follows. */
    fun clearBreakers(sourceId: Long) {
        val gate = gates[sourceId] ?: return
        synchronized(gate) {
            gate.bgQuietUntil = 0L
            gate.serverWaitUntil = 0L
            gate.catalogUntil = 0L
            gate.catalogStrikes = 0
            gate.catalogLastStrikeAt = 0L
            gate.catalogManualStrike = false
            gate.catalogManualTryUsed = false
            gate.streamUntil = 0L
            gate.streamStrikes = 0
            gate.streamLastStrikeAt = 0L
            gate.streamManualStrike = false
            gate.streamManualTryUsed = false
            gate.lastStrikeThrowable = null
            gate.lastStrikeAt = 0L
            gate.lastStrikeRoad = null
        }
        persist()
    }

    /** The HTTP status in the chain, if any — from the typed
     *  host exception first, else an explicit "HTTP nnn" /
     *  "error nnn" shape. A bare "429" inside some other
     *  number/text is NOT a rate limit (1.22.4: the old
     *  substring match mislabelled other failures). */
    internal fun httpCode(t: Throwable): Int? {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is HttpException) return cur.code
            httpCodeInMessage(cur.message.orEmpty())?.let { return it }
            cur = cur.cause
        }
        return null
    }

    /** Bounded HTTP-code read: the code must stand alone
     *  (word-boundary HTTP/response-code shape, exactly three
     *  digits, real status range) — "HTTP 4290", "xHTTP 429"
     *  and a bare 429 inside other text are NOT a status. */
    internal fun httpCodeInMessage(msg: String): Int? {
        val m = Regex(
            """\b(?:HTTP(?:\s+error)?|response\s+code)\s*[:=]?\s*(\d{3})(?!\d)""",
            RegexOption.IGNORE_CASE
        ).find(msg) ?: return null
        return m.groupValues[1].toIntOrNull()?.takeIf { it in 100..599 }
    }

    /** Cloudflare check? ONLY the cf-mitigated: challenge
     *  signal (typed header, or that exact header text in a
     *  message). Server: cloudflare alone is just the CDN
     *  answering — a plain 403/503 refusal, named as such.
     *  Checked BEFORE rate-limit so a CF answer is never
     *  reported as 429. No code is invented: a message with
     *  the signal but no status yields null here and the
     *  plain-words line omits the code. */
    internal fun cloudflareCode(t: Throwable): Int? {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is HttpException &&
                cur.cfMitigated?.contains("challenge", ignoreCase = true) == true
            ) return cur.code
            if (isCloudflareChallengeSignal(cur.message.orEmpty())) {
                return httpCode(t)
            }
            cur = cur.cause
        }
        return null
    }

    internal fun isCloudflareChallengeSignal(msg: String): Boolean =
        Regex("""cf-mitigated\s*:\s*challenge""", RegexOption.IGNORE_CASE)
            .containsMatchIn(msg)

    /** Rate-limited only on evidence: a real HTTP 429, or a
     *  known typed rate-limit exception. "rate limit" /
     *  "too many requests" TEXT alone (a page title, a 403
     *  body) never re-labels another failure as 429. */
    internal fun isRateLimited(t: Throwable): Boolean {
        if (httpCode(t) == 429) return true
        var cur: Throwable? = t
        while (cur != null) {
            val name = cur::class.simpleName.orEmpty()
            if (name.contains("TooManyRequests") ||
                name.contains("RateLimit")
            ) return true
            cur = cur.cause
        }
        return false
    }

    /** Map a failure to its named plain cause, or null to
     *  rethrow as-is (other HTTP codes keep their own plain
     *  line via PlainWords — 403 refused, 404 gone, 5xx). */
    private fun classify(
        gate: Gate, t: Throwable,
        sourceId: Long, road: Road,
        // 1.22.46 epoch guard: a superseded/abandoned
        // child's late 429 must not strike the breaker.
        strikeAllowed: Boolean = true,
        // Strike origin: manual Play vs background work.
        manualOrigin: Boolean = false
    ): Throwable? {
        cloudflareCode(t)?.let { return SourceCloudflareChallengeException(it) }
        // cf-mitigated signal with no status anywhere: still a
        // Cloudflare check; PlainWords names it without a code
        // rather than inventing 403 (rethrown as-is here).
        if (isRateLimited(t)) {
            return onRateLimited(
                gate, t, sourceId, road, strikeAllowed,
                manualOrigin
            )
        }
        return null
    }

    /** The wait the SERVER stated, in seconds, or null when
     *  it stated none. Only explicit shapes count — a bare
     *  429 carries no number we may show. */
    private fun serverWaitSeconds(t: Throwable): Long? {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is HttpException) {
                parseRetryAfterSeconds(cur.retryAfter)
                    ?.let { return it }
            }
            val msg = cur.message.orEmpty()
            for (pattern in WAIT_PATTERNS) {
                val m = pattern.find(msg) ?: continue
                val amount = m.groupValues[1].toLongOrNull() ?: continue
                val seconds = if (m.groupValues[2].startsWith("min", ignoreCase = true)) {
                    amount * 60
                } else {
                    amount
                }
                if (seconds in 1..3600) return seconds
            }
            cur = cur.cause
        }
        return null
    }

    /** Retry-After in both its forms: delta-seconds, or an
     *  HTTP-date (IMF-fixdate / RFC 1123) read against now.
     *  Bounded 1..3600 s; anything else states no wait. */
    internal fun parseRetryAfterSeconds(
        raw: String?,
        nowMs: Long = System.currentTimeMillis()
    ): Long? {
        val v = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        v.toLongOrNull()?.let {
            return it.takeIf { s -> s in 1..3600 }
        }
        val instant = runCatching {
            java.time.ZonedDateTime.parse(
                v, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
            ).toInstant().toEpochMilli()
        }.getOrNull() ?: return null
        val seconds = (instant - nowMs + 999) / 1000
        return seconds.takeIf { it in 1..3600 }
    }

    /** Manual 429 retry delay (CATALOG road only, gate
     *  P1-9): retry ONCE after the server's stated wait
     *  when it is sane (<= 60 s); no stated wait retries
     *  after 3 s; a longer stated wait is NOT waited out
     *  in-line — null, and the plain countdown line is
     *  shown instead (named honestly, no silent hang).
     *  The STREAM road never retries here: its block is
     *  the whole walk, and re-running it behind a 429
     *  is hammering — it stops with a plain wait. */
    internal fun manualRetryDelayMs(serverWaitSeconds: Long?): Long? = when {
        serverWaitSeconds == null -> 3_000L
        serverWaitSeconds in 1..60 -> serverWaitSeconds * 1000L
        else -> null
    }

    private val WAIT_PATTERNS = listOf(
        Regex(
            """retry[- ]after[:\s]+(\d+)\s*(seconds?|secs?|s|minutes?|mins?)?""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """(?:try again|wait|retry)\s+(?:in|after)\s+(\d+)\s*(seconds?|secs?|minutes?|mins?)""",
            RegexOption.IGNORE_CASE
        ),
        // "Wait about N seconds" (that wording
        // class) states a wait too (1.22.46).
        Regex(
            """wait\s+about\s+(\d+)\s*(seconds?|secs?|minutes?|mins?)""",
            RegexOption.IGNORE_CASE
        )
    )

    /** Record a real 429: background goes quiet, and a
     *  server-stated wait is remembered for background
     *  fail-fast. Returns the plain exception to throw. */
    /** The actual 429 throwable in a chain (identity
     *  for single-strike dedupe: the walk's note and
     *  the gate's classify see the SAME failure twice
     *  and must strike once, not twice). */
    private fun rateLimitRoot(t: Throwable): Throwable {
        var cur: Throwable? = t
        while (cur != null) {
            if (httpCode(cur) == 429 ||
                cur::class.simpleName.orEmpty()
                    .contains("TooManyRequests") ||
                cur::class.simpleName.orEmpty()
                    .contains("RateLimit")
            ) return cur
            cur = cur.cause
        }
        return t
    }

    private fun onRateLimited(
        gate: Gate, t: Throwable,
        sourceId: Long, road: Road,
        strikeAllowed: Boolean = true,
        manualOrigin: Boolean = false
    ): SourceRateLimitedException {
        val stated = serverWaitSeconds(t)
        val now = System.currentTimeMillis()
        if (!strikeAllowed) {
            // Superseded epoch (1.22.46): shape the
            // plain error, change NO breaker state.
            val strikes = synchronized(gate) {
                if (road == Road.STREAM) {
                    gate.streamStrikes
                } else {
                    gate.catalogStrikes
                }
            }
            return SourceRateLimitedException(
                StreamWalkPolicy.breakerCooldownSeconds(
                    stated, strikes + 1
                ),
                statedBySite = stated != null
            )
        }
        val root = rateLimitRoot(t)
        var duplicateRemaining: Long? = null
        val cooldown = synchronized(gate) {
            val duplicate = StreamWalkPolicy
                .isDuplicateStrike(
                    sameThrowable =
                        gate.lastStrikeThrowable === root,
                    sameRoad = gate.lastStrikeRoad == road,
                    elapsedMs = now - gate.lastStrikeAt
                )
            if (duplicate) {
                // One real 429 seen twice: no second
                // strike, no cooldown extension.
                val until = if (road == Road.STREAM) {
                    gate.streamUntil
                } else {
                    gate.catalogUntil
                }
                duplicateRemaining =
                    ((until - now) / 1000).coerceAtLeast(1L)
                duplicateRemaining!!
            } else {
                gate.lastStrikeThrowable = root
                gate.lastStrikeAt = now
                gate.lastStrikeRoad = road
                val strikes = if (road == Road.STREAM) {
                    gate.streamStrikes = StreamWalkPolicy
                        .decayedStrikes(
                            gate.streamStrikes,
                            gate.streamLastStrikeAt, now
                        ) + 1
                    gate.streamLastStrikeAt = now
                    gate.streamStrikes
                } else {
                    gate.catalogStrikes = StreamWalkPolicy
                        .decayedStrikes(
                            gate.catalogStrikes,
                            gate.catalogLastStrikeAt, now
                        ) + 1
                    gate.catalogLastStrikeAt = now
                    gate.catalogStrikes
                }
                val cd = StreamWalkPolicy
                    .breakerCooldownSeconds(stated, strikes)
                if (road == Road.STREAM) {
                    gate.streamUntil = maxOf(
                        gate.streamUntil, now + cd * 1000
                    )
                    // Origin of the LATEST strike decides
                    // manual blocking; a fresh strike also
                    // re-arms the first-manual-try question
                    // for a background strike.
                    gate.streamManualStrike = manualOrigin
                    gate.streamManualTryUsed = false
                } else {
                    gate.catalogUntil = maxOf(
                        gate.catalogUntil, now + cd * 1000
                    )
                    gate.catalogManualStrike = manualOrigin
                    gate.catalogManualTryUsed = false
                }
                gate.bgQuietUntil = maxOf(
                    gate.bgQuietUntil,
                    now + BG_QUIET_AFTER_429_MS
                )
                if (stated != null) {
                    gate.serverWaitUntil = maxOf(
                        gate.serverWaitUntil,
                        now + stated * 1000
                    )
                }
                cd
            }
        }
        if (duplicateRemaining == null) persist()
        return SourceRateLimitedException(
            cooldown, statedBySite = stated != null &&
                duplicateRemaining == null
        )
    }

    /** Seconds left on this source's breaker for
     *  [road] (stream by default), or 0. */
    fun breakerRemainingSeconds(
        source: AnimeCatalogueSource,
        road: Road = Road.STREAM
    ): Long {
        val gate = gates[source.id] ?: return 0L
        val until = synchronized(gate) {
            if (road == Road.STREAM) gate.streamUntil
            else gate.catalogUntil
        }
        val left = until - System.currentTimeMillis()
        return if (left <= 0) 0L else (left + 999) / 1000
    }

    /** Seconds left on a breaker that actually BLOCKS a
     *  manual attempt (stream road): a background-only
     *  strike with its first manual try unused reads 0
     *  here, so manual surfaces do not refuse the
     *  viewer's hand for background work's 429. The
     *  try itself is consumed in [throwIfBreakerOpen]
     *  when the manual call actually starts. */
    fun manualBreakerRemainingSeconds(
        source: AnimeCatalogueSource
    ): Long {
        val gate = gates[source.id] ?: return 0L
        val now = System.currentTimeMillis()
        val blocked = synchronized(gate) {
            StreamWalkPolicy.breakerBlocksManual(
                gate.streamUntil, now,
                gate.streamManualStrike,
                gate.streamManualTryUsed
            )
        }
        if (!blocked) return 0L
        return breakerRemainingSeconds(source)
    }

    /** A stream-road failure the walk caught itself:
     *  if it is a real 429, strike the STREAM breaker
     *  once (dedupe in onRateLimited). Callers pass
     *  only failures with NO playable success beside
     *  them — a success beside a 429 video never
     *  strikes. [manualOrigin] records whose road met
     *  the 429, so a background strike cannot block the
     *  first manual Play. */
    fun notePossibleRateLimit(
        source: AnimeCatalogueSource,
        errors: List<Throwable>,
        manualOrigin: Boolean = false,
        // Epoch guard (1.22.46): superseded children
        // never strike.
        guard: () -> Boolean = { true }
    ): Long? {
        if (!guard()) return null
        val hit = errors.firstOrNull { isRateLimited(it) }
            ?: return null
        val gate = gates.computeIfAbsent(source.id) { Gate() }
        onRateLimited(
            gate, hit, source.id, Road.STREAM,
            manualOrigin = manualOrigin
        )
        return breakerRemainingSeconds(source)
    }

    /** Stream success clears only the stream breaker;
     *  catalog success only the catalog one. */
    fun noteStreamSuccess(
        source: AnimeCatalogueSource,
        guard: () -> Boolean = { true }
    ) {
        // Epoch guard (1.22.46): a superseded child's
        // late success never clears the breaker a
        // newer resolve is living under.
        if (!guard()) return
        val gate = gates[source.id] ?: return
        clearBreaker(gate, Road.STREAM)
    }

    private fun throwIfBreakerOpen(
        gate: Gate, road: Road, manual: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        var consumedFirstTry = false
        val until = synchronized(gate) {
            val u = if (road == Road.STREAM) {
                gate.streamUntil
            } else {
                gate.catalogUntil
            }
            if (manual && u > now) {
                // Background-only strike: the first manual
                // attempt goes through and consumes the
                // allowance (persisted below, so a restart
                // does not grant it again). A manual
                // strike, or a spent allowance, blocks.
                val manualStrike = if (road == Road.STREAM) {
                    gate.streamManualStrike
                } else {
                    gate.catalogManualStrike
                }
                val tryUsed = if (road == Road.STREAM) {
                    gate.streamManualTryUsed
                } else {
                    gate.catalogManualTryUsed
                }
                if (!StreamWalkPolicy.breakerBlocksManual(
                        u, now, manualStrike, tryUsed
                    )
                ) {
                    if (road == Road.STREAM) {
                        gate.streamManualTryUsed = true
                    } else {
                        gate.catalogManualTryUsed = true
                    }
                    consumedFirstTry = true
                    return@synchronized 0L
                }
            }
            u
        }
        if (consumedFirstTry) persist()
        val left = until - now
        if (left > 0) {
            throw SourceRateLimitedException(
                ((left + 999) / 1000).coerceAtLeast(1),
                statedBySite = false
            )
        }
    }

    private fun clearBreaker(gate: Gate, road: Road) {
        synchronized(gate) {
            if (road == Road.STREAM) {
                gate.streamUntil = 0L
                gate.streamStrikes = 0
                gate.streamLastStrikeAt = 0L
                gate.streamManualStrike = false
                gate.streamManualTryUsed = false
            } else {
                gate.catalogUntil = 0L
                gate.catalogStrikes = 0
                gate.catalogLastStrikeAt = 0L
                gate.catalogManualStrike = false
                gate.catalogManualTryUsed = false
                gate.bgQuietUntil = 0L
                gate.serverWaitUntil = 0L
            }
        }
        persist()
    }

    suspend fun <T> run(
        source: AnimeCatalogueSource,
        manual: Boolean = false,
        road: Road = Road.CATALOG,
        // Swallowed-outcome roads (drain / self-test
        // next-server) must NOT clear the breaker just
        // because no exception escaped — they clear
        // explicitly on a real playable answer.
        clearOnSuccess: Boolean = true,
        // Epoch guard (1.22.46): breaker clear/strike
        // side-effects apply only while live.
        sideEffectGuard: () -> Boolean = { true },
        // Quality-open drain (1.22.54): the viewer's
        // hand opened the panel, so a BACKGROUND-origin
        // breaker does not block the drain (the first
        // manual try is consumed); a manual-strike
        // breaker still refuses — no hammering.
        breakerManualTry: Boolean = false,
        // Bounded parallel batch member (Quality
        // drain, second-review P2): admission —
        // breaker, quiet, manual yield, spacing — is
        // still serialised under the background mutex,
        // but the extraction itself runs OUTSIDE it.
        // Holding the mutex through the block made
        // the drain's parallel batch serial in fact,
        // each member burning the batch budget
        // waiting for its sibling. Batch size and
        // same-host serial are the caller's caps.
        parallelBatch: Boolean = false,
        block: suspend () -> T
    ): T {
        val gate = gates.computeIfAbsent(source.id) { Gate() }
        if (manual) {
            // Stream breaker blocks manual Play (plain
            // wait, no hammering). Catalog breaker never
            // blocks a manual catalog tap (Aniyomi).
            if (road == Road.STREAM) {
                throwIfBreakerOpen(gate, road, manual = true)
            }
            synchronized(gate) {
                gate.manualActive++
                gate.lastStartAt = System.currentTimeMillis()
            }
            try {
                // Manual 429 retry ONCE after the stated
                // wait — CATALOG only (gate P1-9). On the
                // stream road the block is the whole
                // walk (server list + every extraction);
                // retrying it behind a 429 re-asks
                // everything the limit just refused. The
                // stream road stops: classify strikes the
                // breaker and the plain wait is shown.
                var attempt = 0
                while (true) {
                    try {
                        val result = block()
                        if (clearOnSuccess &&
                            sideEffectGuard()
                        ) {
                            clearBreaker(gate, road)
                        }
                        return result
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        val retryMs = if (attempt == 0 &&
                            StreamWalkPolicy
                                .manualRateLimitRetryAllowed(
                                    streamRoad =
                                        road == Road.STREAM
                                ) &&
                            isRateLimited(t) &&
                            cloudflareCode(t) == null
                        ) {
                            manualRetryDelayMs(
                                serverWaitSeconds(t)
                            )
                        } else {
                            null
                        }
                        if (retryMs == null) {
                            classify(
                                gate, t, source.id, road,
                                strikeAllowed =
                                    sideEffectGuard(),
                                manualOrigin = true
                            )?.let { throw it }
                            throw t
                        }
                        attempt++
                        delay(retryMs)
                    }
                }
            } finally {
                synchronized(gate) { gate.manualActive-- }
            }
        }
        // Background: serialised admission, spaced,
        // yields to manual, quiet after a real 429,
        // never retries. Both road breakers bind
        // background work. Ordinary background work
        // also holds the mutex through its block
        // (fully serial); a parallel-batch member
        // releases it after admission.
        suspend fun admit() {
            if (breakerManualTry &&
                road == Road.STREAM
            ) {
                // Once, before the wait loop: throws
                // only when the breaker truly blocks a
                // manual attempt; consumes the
                // background strike's first try.
                throwIfBreakerOpen(
                    gate, road, manual = true
                )
            }
            while (true) {
                val now = System.currentTimeMillis()
                val waitMs = synchronized(gate) {
                    val until = if (road == Road.STREAM) {
                        gate.streamUntil
                    } else {
                        gate.catalogUntil
                    }
                    when {
                        now < until && !breakerManualTry ->
                            throw SourceRateLimitedException(
                            ((until - now) / 1000)
                                .coerceAtLeast(1),
                            statedBySite = false,
                            fromOurGate = true
                        )
                        now < gate.serverWaitUntil &&
                            !breakerManualTry -> throw SourceRateLimitedException(
                            ((gate.serverWaitUntil - now) / 1000).coerceAtLeast(1),
                            fromOurGate = true
                        )
                        now < gate.bgQuietUntil &&
                            !breakerManualTry -> throw SourceRateLimitedException(
                            fromOurGate = true
                        )
                        gate.manualActive > 0 -> YIELD_POLL_MS
                        else -> gate.lastStartAt + BG_MIN_SPACING_MS - now
                    }
                }
                if (waitMs <= 0) break
                delay(minOf(waitMs, YIELD_POLL_MS))
            }
            synchronized(gate) { gate.lastStartAt = System.currentTimeMillis() }
        }
        suspend fun runBlock(): T {
            try {
                val result = block()
                if (clearOnSuccess && sideEffectGuard()) {
                    clearBreaker(gate, road)
                }
                return result
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                classify(
                    gate, t, source.id, road,
                    strikeAllowed = sideEffectGuard(),
                    manualOrigin = false
                )?.let { throw it }
                throw t
            }
        }
        return if (parallelBatch) {
            gate.bgMutex.withLock { admit() }
            runBlock()
        } else {
            gate.bgMutex.withLock {
                admit()
                runBlock()
            }
        }
    }

}
