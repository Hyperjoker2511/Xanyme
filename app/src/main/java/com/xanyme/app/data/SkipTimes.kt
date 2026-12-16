package com.xanyme.app.data

import com.google.gson.Gson
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Skip Intro / Ending / Recap (1.3.0, Part B) — community skip
 * times from AniSkip (api.aniskip.com), consumed read-only.
 *
 * The facts that shape this file, all verified live against the
 * API at plan time AND re-verified at build time (2026-12-02):
 *
 *  - The API keys by **MAL id, not AniList id**. Frieren ep 1
 *    under its AniList id (154587) answers 404 {"found":false};
 *    under its MAL id (52991) it answers real timestamps. Shows
 *    with no MAL id — and source-only shows, which have no
 *    AniList entry at all — get no fetch and no button.
 *  - No data is a normal answer: 404 with an empty results list.
 *  - Timestamps are crowd-submitted **per release variant**: one
 *    episode can carry several intervals of the same type, each
 *    tagged with a different `episodeLength` (different rips of
 *    the same episode). A timestamp from a different cut can land
 *    mid-scene, so [match] gates every type on the closest
 *    episodeLength and treats a match off by more than the
 *    tolerance in [SkipTimes.match] as NO DATA (1.22.13: the
 *    old ~2% gate — ~28 s on a 23-minute episode — let a
 *    different cut's timestamps through unshifted, and Skip
 *    landed in the middle of the song; the gate is now
 *    max(6 s, 0.75%)). No match → no button, ever.
 *    There is no fallback guess ("skip the first 90 seconds" is
 *    exactly the fake button the owner ruled out).
 *  - The fetch rides the app's shared (DoH-capable) client, runs
 *    once per episode off the playback critical path, and every
 *    failure is silent absence: playback never waits on it and
 *    no error is shown. One line per episode lands in
 *    Diagnostics so coverage is reportable in plain words.
 */

/** One raw AniSkip result, normalised off the wire shape. */
data class RawSkip(
    val startSec: Double,
    val endSec: Double,
    val type: String,
    val episodeLengthSec: Double
)

/** A length-matched interval the player may act on. */
data class SkipInterval(
    val startSec: Double,
    val endSec: Double,
    val type: String
) {
    val label: String
        get() = when (type) {
            "op", "mixed-op" -> "Skip Intro"
            "ed", "mixed-ed" -> "Skip Ending"
            "recap" -> "Skip Recap"
            else -> "Skip"
        }
}

// ---- AniSkip wire types (v2) ----
private data class AniSkipIntervalWire(val startTime: Double = 0.0, val endTime: Double = 0.0)
private data class AniSkipResultWire(
    val interval: AniSkipIntervalWire? = null,
    val skipType: String? = null,
    val episodeLength: Double = 0.0
)
private data class AniSkipResponseWire(
    val found: Boolean = false,
    val results: List<AniSkipResultWire> = emptyList()
)

/** Parse one AniSkip v2 response body into raw intervals. A body
 *  that doesn't parse is no data — never a thrown error. */
internal fun parseAniSkipJson(body: String): List<RawSkip> = runCatching {
    val res = Gson().fromJson(body, AniSkipResponseWire::class.java)
    if (res == null || !res.found) {
        emptyList()
    } else {
        res.results.mapNotNull { r ->
            val iv = r.interval ?: return@mapNotNull null
            val type = r.skipType ?: return@mapNotNull null
            if (iv.endTime <= iv.startTime) return@mapNotNull null
            RawSkip(iv.startTime, iv.endTime, type, r.episodeLength)
        }
    }
}.getOrDefault(emptyList())

/**
 * The AniSkip request URL (pure, contract-tested — 1.5.0).
 *
 * `episodeLength` is ALWAYS part of the request: the API picks
 * the release variant server-side from the length it is sent,
 * and a request WITHOUT it (the pre-1.5.0 player sent the fetch
 * before the duration existed, so the parameter was never
 * appended) is rejected — verified live at audit time: the
 * app's exact old URL shape answers HTTP 400 ("episodeLength:
 * NaN") while the same episode with a real length answers 200
 * with its intervals. The caller must therefore pass the
 * stream's REAL duration; this builder never silently drops
 * the parameter.
 */
internal fun buildSkipTimesUrl(malId: Int, episode: Int, durationSec: Double): String =
    buildString {
        append("https://api.aniskip.com/v2/skip-times/")
        append(malId).append('/').append(episode)
        append("?types[]=op&types[]=ed&types[]=mixed-op&types[]=mixed-ed&types[]=recap")
        append("&episodeLength=").append(durationSec.toInt())
    }

object SkipTimes {

    /** The outcome of one episode's fetch, in the plain shapes
     *  the Diagnostics line is written from. */
    sealed interface Fetch {
        data class Found(val raw: List<RawSkip>) : Fetch
        data object None : Fetch
        data object Unreachable : Fetch
    }

    // Session cache: one fetch per episode per app run is far
    // 1.22.13: the key carries a 5-second duration bucket —
    // AniSkip picks the release variant from the length sent,
    // so the same episode on a different cut (source/quality
    // switch, hard-sub with preview vs soft without) must not
    // silently reuse the first cut's timestamps.
    // inside AniSkip's polite-use expectations (third-party
    // clients cache 24 h; we cache for the session, in memory).
    // Unreachable is deliberately NOT cached — a later episode
    // open deserves a fresh try.
    private val cache = mutableMapOf<String, List<RawSkip>>()

    /**
     * The trust gate (pure, contract-tested): per skip type, the
     * interval whose tagged episodeLength is CLOSEST to the
     * stream's real duration wins; if that closest match is off
     * by more than max(6 s, 0.75% of the duration), the type is
     * treated as no data. Unknown duration (<= 0) matches
     * nothing — an unverifiable timestamp is never acted on.
     *
     * 1.22.13 (owner: Skip lands in the middle of the song,
     * must land after it): three accuracy rules on top of the
     * old ~2% gate, which accepted a cut up to ~28 s different
     * and applied its timestamps UNSHIFTED — a recap/preview
     * difference of that size puts the OP end mid-song.
     *  1. The tolerance above (~10 s on a normal episode):
     *     a more-different cut is no data, not a wrong jump.
     *  2. Plausibility: a plain op/ed interval far shorter
     *     than a song (a bad crowd submission, e.g. half the
     *     OP) or absurdly long is discarded BEFORE the closest
     *     pick, so a sane candidate can still win; if every
     *     candidate is implausible the type is no data.
     *  3. Family merge: op + mixed-op (likewise ed + mixed-ed)
     *     that overlap or nearly touch merge into ONE interval
     *     ending at the LATER end — pressing Skip while either
     *     description covers the playhead must clear the whole
     *     song, not stop at the earlier description's end.
     */
    fun match(raw: List<RawSkip>, durationSec: Double): List<SkipInterval> {
        if (raw.isEmpty() || durationSec <= 0) return emptyList()
        val tolerance = maxOf(6.0, durationSec * 0.0075)
        val byType = raw.groupBy { it.type }
        val out = mutableListOf<SkipInterval>()
        for ((type, candidates) in byType) {
            val plausible = candidates.filter { isPlausible(it, durationSec) }
            val best = plausible.minByOrNull {
                kotlin.math.abs(it.episodeLengthSec - durationSec)
            } ?: continue
            if (kotlin.math.abs(best.episodeLengthSec - durationSec) > tolerance) continue
            val end = minOf(best.endSec, durationSec)
            if (end <= best.startSec) continue
            out += SkipInterval(best.startSec.coerceAtLeast(0.0), end, type)
        }
        return mergeFamilies(out).sortedBy { it.startSec }
    }

    /** Song-length sanity (1.22.13): plain op/ed are songs
     *  (~60–120 s; short-form episodes scale the floor down),
     *  mixed variants may run shorter/longer, recaps vary.
     *  Outside the band the submission is not trusted. */
    private fun isPlausible(raw: RawSkip, durationSec: Double): Boolean {
        val len = raw.endSec - raw.startSec
        if (len <= 0) return false
        val cap = maxOf(180.0, durationSec * 0.25)
        return when (raw.type) {
            "op", "ed" -> len >= minOf(55.0, durationSec * 0.05) && len <= cap
            "mixed-op", "mixed-ed" -> len >= 15.0 && len <= cap
            "recap" -> len >= 5.0 && len <= cap
            else -> false
        }
    }

    /** Merge overlapping / near-touching (<= 3 s gap) intervals
     *  of one song family into a single interval spanning the
     *  union, typed as the plain family member. Recap never
     *  merges into a song (its pill rule is its own). */
    private fun mergeFamilies(intervals: List<SkipInterval>): List<SkipInterval> {
        fun family(type: String): String = when (type) {
            "op", "mixed-op" -> "op"
            "ed", "mixed-ed" -> "ed"
            else -> type
        }
        val out = mutableListOf<SkipInterval>()
        for ((fam, group) in intervals.groupBy { family(it.type) }) {
            var cur: SkipInterval? = null
            for (iv in group.sortedBy { it.startSec }) {
                val c = cur
                if (c != null && iv.startSec <= c.endSec + 3.0) {
                    cur = SkipInterval(
                        minOf(c.startSec, iv.startSec),
                        maxOf(c.endSec, iv.endSec),
                        fam
                    )
                } else {
                    if (c != null) out += c
                    cur = SkipInterval(iv.startSec, iv.endSec, fam)
                }
            }
            cur?.let { out += it }
        }
        return out
    }

    /**
     * The covering interval (1.22.13): when several cover the
     * playhead (a recap overlapping the OP, a song family that
     * did not merge), the song outranks the recap and the
     * LATEST end wins — the jump must clear everything the
     * viewer asked to skip, never stop inside it.
     */
    fun activeAt(intervals: List<SkipInterval>, positionSec: Double): SkipInterval? =
        intervals
            .filter { positionSec >= it.startSec && positionSec < it.endSec }
            .sortedWith(
                compareBy<SkipInterval> { it.type == "recap" }
                    .thenByDescending { it.endSec }
            )
            .firstOrNull()

    /**
     * Where a Skip press lands (1.22.13): the interval end plus
     * a small pad, clamped to the stream. Crowd end-times are
     * commonly marked at the song's fade-out start, so landing
     * exactly on endSec can still leave a tail of song; 750 ms
     * clears it at a cost of well under a second of scene.
     * Every Skip seek (pill both faces, auto-skip) goes through
     * here so the landing can never drift between surfaces.
     *
     * An ED landing clamps to duration - 1 s, never the exact
     * end (reviewer hole): an ED commonly runs to the stream's
     * last frame, and seeking onto duration itself ends the
     * episode on the spot (STATE_ENDED / Up Next) instead of
     * landing after the song; the final second still plays
     * and the normal end-of-episode flow takes it from there.
     */
    fun landingMs(interval: SkipInterval, durationMs: Long): Long {
        val target = (interval.endSec * 1000).toLong() + 750L
        if (durationMs <= 0) return target
        val cap = if (interval.type == "ed" || interval.type == "mixed-ed") {
            (durationMs - 1_000L).coerceAtLeast(0L)
        } else {
            durationMs
        }
        return minOf(target, cap)
    }

    suspend fun fetch(malId: Int, episode: Int, durationSec: Double): Fetch =
        withContext(Dispatchers.IO) {
            val key = "$malId:$episode:${(durationSec / 5.0).toInt()}"
            synchronized(cache) { cache[key] }?.let {
                return@withContext if (it.isEmpty()) Fetch.None else Fetch.Found(it)
            }
            val url = buildSkipTimesUrl(malId, episode, durationSec)
            val client = NetworkHelper.get().client.newBuilder()
                .callTimeout(5, TimeUnit.SECONDS)
                .build()
            try {
                client.newCall(Request.Builder().url(url).build()).execute().use { res ->
                    when {
                        res.code == 404 -> {
                            synchronized(cache) { cache[key] = emptyList() }
                            Fetch.None
                        }
                        !res.isSuccessful -> Fetch.Unreachable
                        else -> {
                            val raw = parseAniSkipJson(res.body?.string().orEmpty())
                            synchronized(cache) { cache[key] = raw }
                            if (raw.isEmpty()) Fetch.None else Fetch.Found(raw)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Fetch.Unreachable
            }
        }
}
