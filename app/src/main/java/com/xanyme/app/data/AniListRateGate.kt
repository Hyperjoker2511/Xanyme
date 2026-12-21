package com.xanyme.app.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The ONE shared AniList rate gate (1.10.0 Package C, spec 190
 * §6): every request to graphql.anilist.co — catalogue reads
 * through AniListApi AND authenticated sync traffic through
 * AniListAuthApi — acquires this gate first.
 *
 * Discipline (spec §6 as amended, B6):
 *  - HARD CAP 30 requests/minute REGARDLESS of headers: a
 *    request may start only >= [MIN_SPACING_MS] after the
 *    previous start, with a single initial token (the first
 *    acquire is immediate). Headers may only ever LOWER the
 *    pace, never raise it above the cap.
 *  - Implemented as a suspending acquire (delay-based) in
 *    front of each call, NOT a sleeping interceptor holding
 *    OkHttp dispatcher threads.
 *  - [noteResponse]: if X-RateLimit-Remaining falls to within
 *    5 of the number of requests this gate itself issued in
 *    the current minute window, pause until X-RateLimit-Reset.
 *  - [noteRateLimited]: a 429 sets a not-before instant from
 *    Retry-After (fallback: the reset time; fallback: 60 s).
 *
 * Clock and delay are injectable (internal constructor params
 * with real defaults) so unit tests can drive a fake clock.
 */
class AniListRateGate internal constructor(
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val delayMs: suspend (Long) -> Unit = { delay(it) }
) {
    constructor() : this({ System.currentTimeMillis() }, { delay(it) })

    private val mutex = Mutex()
    @Volatile
    private var lastStartMs: Long? = null
    @Volatile
    private var notBeforeMs: Long = 0L
    private val windowStartsMs = ArrayDeque<Long>()

    /** When the acquire currently waiting inside the
     *  gate expects to start (0 = nobody waiting).
     *  Read by [peekWaitMs] so a caller with a short
     *  budget can see the queue ahead of it, not
     *  just the spacing clock. */
    @Volatile
    private var waitingUntilMs: Long = 0L

    /** How long a new acquire would wait before its
     *  request may start, WITHOUT joining the queue:
     *  spacing, a 429/header pause, and a waiter
     *  already inside the gate all count. A caller
     *  whose budget the wait alone would eat (the
     *  Seanime first-screen poster chunk) defers to
     *  background instead of queueing, timing out
     *  inside the gate, and silently spending its
     *  whole budget on waiting. Pure read; the real
     *  acquire still enforces every rule. */
    fun peekWaitMs(): Long {
        val now = nowMs()
        val spacingReady =
            lastStartMs?.let { it + MIN_SPACING_MS } ?: now
        val queueReady = if (waitingUntilMs > now) {
            waitingUntilMs + MIN_SPACING_MS
        } else {
            now
        }
        val ready = maxOf(spacingReady, notBeforeMs, queueReady)
        return (ready - now).coerceAtLeast(0L)
    }

    suspend fun acquire() {
        mutex.withLock {
            while (true) {
                val now = nowMs()
                pruneWindow(now)
                val spacingReady = lastStartMs?.let { it + MIN_SPACING_MS } ?: now
                val ready = maxOf(spacingReady, notBeforeMs)
                if (ready <= now) {
                    waitingUntilMs = 0L
                    lastStartMs = now
                    windowStartsMs.addLast(now)
                    return
                }
                waitingUntilMs = ready
                try {
                    delayMs(ready - now)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    // A cancelled waiter must not leave a
                    // phantom queue behind for peekWaitMs.
                    waitingUntilMs = 0L
                    throw e
                }
            }
        }
    }

    /** Header discipline: headers may only LOWER pace. When
     *  [remaining] falls to within 5 of the requests this gate
     *  issued in the current minute window, pause until
     *  [resetEpochSec]. A generous [remaining] changes nothing:
     *  the 2.1 s spacing stands. */
    fun noteResponse(remaining: Int?, resetEpochSec: Long?) {
        if (remaining == null || resetEpochSec == null) return
        val now = nowMs()
        pruneWindow(now)
        val issued = windowStartsMs.size
        if (remaining <= issued + 5) {
            // 1.17.6 (full-app audit): the reset instant is
            // server-supplied and was trusted without a
            // bound — a bogus or far-future value (or a
            // device clock running behind the server's)
            // would park EVERY AniList call behind it,
            // because acquire() waits inside the gate's
            // mutex: an app-wide AniList hang from one bad
            // header. The cap below can only shorten a pause
            // the headers asked for, never lengthen one.
            val capped = minOf(resetEpochSec * 1000L, now + MAX_PAUSE_MS)
            if (capped > notBeforeMs) notBeforeMs = capped
        }
    }

    /** A 429 was seen: no request starts before now +
     *  Retry-After (fallback: the reset instant; fallback:
     *  60 s). */
    fun noteRateLimited(retryAfterSec: Long?, resetEpochSec: Long?) {
        val now = nowMs()
        val until = when {
            retryAfterSec != null && retryAfterSec > 0 -> now + retryAfterSec * 1000L
            resetEpochSec != null -> resetEpochSec * 1000L
            else -> now + 60_000L
        }
        // 1.17.6: the same cap as noteResponse — Retry-After
        // is server-supplied too, and an absurd value must
        // not park the gate (and with it, every AniList
        // call in the app) for its full span.
        val capped = minOf(until, now + MAX_PAUSE_MS)
        if (capped > notBeforeMs) notBeforeMs = capped
    }

    private fun pruneWindow(now: Long) {
        while (windowStartsMs.isNotEmpty() && windowStartsMs.first() <= now - WINDOW_MS) {
            windowStartsMs.removeFirst()
        }
    }

    companion object {
        const val MIN_SPACING_MS = 2_100L
        private const val WINDOW_MS = 60_000L

        /** The longest pause a single server note may impose
         *  (1.17.6): beyond this, the note is treated as
         *  bogus and the gate resumes on the cap instead. */
        private const val MAX_PAUSE_MS = 120_000L

        /** The single shared instance both clients use. */
        val shared: AniListRateGate = AniListRateGate()
    }
}
