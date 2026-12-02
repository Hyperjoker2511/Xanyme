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
 *    episodeLength and treats a match off by more than ~2% of
 *    the real duration as NO DATA. No match → no button, ever.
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
    // inside AniSkip's polite-use expectations (third-party
    // clients cache 24 h; we cache for the session, in memory).
    // Unreachable is deliberately NOT cached — a later episode
    // open deserves a fresh try.
    private val cache = mutableMapOf<String, List<RawSkip>>()

    /**
     * The trust gate (pure, contract-tested): per skip type, the
     * interval whose tagged episodeLength is CLOSEST to the
     * stream's real duration wins; if that closest match is off
     * by more than ~2% of the duration, the type is treated as
     * no data. Unknown duration (<= 0) matches nothing — an
     * unverifiable timestamp is never acted on.
     */
    fun match(raw: List<RawSkip>, durationSec: Double): List<SkipInterval> {
        if (raw.isEmpty() || durationSec <= 0) return emptyList()
        val tolerance = durationSec * 0.02
        val byType = raw.groupBy { it.type }
        val out = mutableListOf<SkipInterval>()
        for ((type, candidates) in byType) {
            val best = candidates.minByOrNull {
                kotlin.math.abs(it.episodeLengthSec - durationSec)
            } ?: continue
            if (kotlin.math.abs(best.episodeLengthSec - durationSec) > tolerance) continue
            val end = minOf(best.endSec, durationSec)
            if (end <= best.startSec) continue
            out += SkipInterval(best.startSec.coerceAtLeast(0.0), end, type)
        }
        return out.sortedBy { it.startSec }
    }

    /** The matched interval covering [positionSec], if any. */
    fun activeAt(intervals: List<SkipInterval>, positionSec: Double): SkipInterval? =
        intervals.firstOrNull { positionSec >= it.startSec && positionSec < it.endSec }

    suspend fun fetch(malId: Int, episode: Int, durationSec: Double): Fetch =
        withContext(Dispatchers.IO) {
            val key = "$malId:$episode"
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
