package com.xanyme.app.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * AniZip episode enrichment (1.17.8) — real episode titles,
 * synopses and air dates, merged onto the AniList spine.
 *
 * Why this exists: AniList's per-episode data
 * (`streamingEpisodes`) carries only a title and a
 * thumbnail, and for many shows the title is the bare
 * "Episode 174" — the owner's box report on 1.17.7 was
 * exactly that: correct AniList list, bare titles, no
 * synopsis anywhere. AniZip (api.ani.zip, keyless) is the
 * mapping service the AniList ecosystem pairs with it:
 * keyed by AniList id, it returns per-episode data merged
 * from TVDB/AniDB. It is ENRICHMENT ONLY — AniList's
 * absolute numbering stays the spine, the rows fall back
 * to exactly today's rendering when AniZip has nothing,
 * and a failed or absent fetch changes nothing else on
 * the page. No error is ever shown for AniZip data.
 *
 * The response shape below was verified live against the
 * API on 2026-12-10 (anilist_id=1), not guessed:
 *
 *   GET https://api.ani.zip/mappings?anilist_id=<id>
 *   { "titles": {...},
 *     "episodes": { "1": { "title": {"en": "...", ...},
 *                          "overview": "...",
 *                          "summary": "...\nSource: crunchyroll",
 *                          "airDate": "1998-04-03", ... },
 *                   ... } }
 *
 * The `episodes` object is keyed by the episode number
 * itself (AniDB-aligned, which for the shows checked
 * matches AniList's absolute numbering — Cowboy Bebop's
 * keys 1..5 carry exactly AniList's first five titles, in
 * order). The per-entry `episodeNumber` /
 * `absoluteEpisodeNumber` fields are TVDB-internal and
 * are NOT used: they disagree with the key on real shows.
 *
 * Field choices: title = `title.en` (fallback `x-jat`);
 * synopsis = `overview` (fallback `summary` with its
 * trailing "Source: …" credit line stripped); air date =
 * `airDate` (fallback `airdate`). The TVDB `image` still
 * is deliberately NOT taken — episode art stays AniList's.
 *
 * Caching: in-memory. Non-empty results are kept for the
 * process; empty/failed results get only a short negative
 * TTL (10 min, M3) — never the process lifetime (1.22.0:
 * one bad moment killed synopses until restart), but an
 * unknown show must not refetch on every Details open. The
 * fetch rides the app's shared network stack (the
 * DoH-capable client behind [NetworkHelper], as
 * [FillerGuide] does) on Dispatchers.IO.
 */

/** One episode's AniZip enrichment. Every field is
 *  nullable — AniZip's coverage is partial, and a missing
 *  field simply leaves the row as it renders today. */
data class AniZipEpisode(
    val title: String?,
    val synopsis: String?,
    /** ISO `yyyy-MM-dd`, exactly as AniZip states it;
     *  format for display with [aniZipAirDateText]. */
    val airDate: String?
)

/** Sanity cap, in [FillerGuide]'s spirit: no real show
 *  needs more, and a response claiming more is not the
 *  shape this parser was verified against. */
private const val MAX_ZIP_EPISODES = 5000

/**
 * Parse one AniZip mappings body into episode number →
 * enrichment. Pure. Anything malformed — unparseable
 * JSON, no `episodes` object, non-numeric keys (AniZip
 * keys specials non-numerically on some shows; the spine
 * has no absolute number for those) — contributes
 * nothing; an unparseable body yields an empty map.
 */
internal fun parseAniZipMappings(body: String): Map<Int, AniZipEpisode> {
    val root = runCatching { JsonParser.parseString(body) }.getOrNull()
        as? JsonObject ?: return emptyMap()
    val episodes = root.getAsJsonObject("episodes") ?: return emptyMap()
    val out = LinkedHashMap<Int, AniZipEpisode>()
    for ((key, value) in episodes.entrySet()) {
        if (out.size >= MAX_ZIP_EPISODES) break
        val number = key.toIntOrNull() ?: continue
        if (number < 1) continue
        val ep = value as? JsonObject ?: continue
        out[number] = AniZipEpisode(
            title = zipTitle(ep),
            synopsis = zipSynopsis(ep),
            airDate = zipString(ep, "airDate") ?: zipString(ep, "airdate")
        )
    }
    return out
}

private fun zipString(ep: JsonObject, field: String): String? =
    (ep.get(field) as? com.google.gson.JsonPrimitive)
        ?.takeIf { it.isString }?.asString?.trim()?.ifBlank { null }

private fun zipTitle(ep: JsonObject): String? {
    val titles = ep.getAsJsonObject("title") ?: return null
    return zipString(titles, "en") ?: zipString(titles, "x-jat")
}

private fun zipSynopsis(ep: JsonObject): String? {
    zipString(ep, "overview")?.let { return it }
    val summary = zipString(ep, "summary") ?: return null
    // AniZip summaries can carry a trailing credit line
    // ("\nSource: crunchyroll") — not part of the text.
    return summary.substringBefore("\nSource:").trim().ifBlank { null }
}

private val ZIP_DATE_OUT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/** "1998-04-03" → "3 Apr 1998". Null on anything that is
 *  not a plain ISO date — the row then simply shows no
 *  air date. */
internal fun aniZipAirDateText(iso: String?): String? {
    val raw = iso?.trim()?.ifBlank { null } ?: return null
    return runCatching { LocalDate.parse(raw).format(ZIP_DATE_OUT) }.getOrNull()
}

object AniZip {

    /** AniList id → enrichment (non-empty only). */
    private val cache = ConcurrentHashMap<Int, Map<Int, AniZipEpisode>>()

    /** AniList id → empty-result expiry (elapsed ms). */
    private val negativeCache = ConcurrentHashMap<Int, Long>()
    private const val NEGATIVE_TTL_MS = 10 * 60 * 1000L

    /**
     * The enrichment for one show, or an empty map when
     * AniZip has nothing for it. Answers from the
     * in-memory cache after the first fetch; never throws.
     */
    suspend fun load(anilistId: Int): Map<Int, AniZipEpisode> =
        withContext(Dispatchers.IO) {
            if (anilistId <= 0) return@withContext emptyMap()
            cache[anilistId]?.let { return@withContext it }
            val now = android.os.SystemClock.elapsedRealtime()
            if ((negativeCache[anilistId] ?: 0L) > now) {
                return@withContext emptyMap()
            }
            val fetched = fetch(anilistId)
            // 1.22.0 (owner bug): NEVER cache an empty/failed
            // result. Caching failure for the process lifetime
            // meant one bad moment (e.g. the sync burst right
            // after switching Primary tracker) killed episode
            // synopses until the app was restarted, looking
            // exactly like a tracker coupling. Synopsis data
            // is tracker/sign-in independent: keyless AniZip
            // by AniList id, retried on the next open.
            if (fetched.isNotEmpty()) {
                cache[anilistId] = fetched
                negativeCache.remove(anilistId)
            } else {
                negativeCache[anilistId] = now + NEGATIVE_TTL_MS
            }
            fetched
        }

    private fun fetch(anilistId: Int): Map<Int, AniZipEpisode> {
        val client = try {
            NetworkHelper.get().client.newBuilder()
                .callTimeout(15, TimeUnit.SECONDS)
                .build()
        } catch (t: Throwable) {
            return emptyMap()
        }
        val url = "https://api.ani.zip/mappings?anilist_id=$anilistId"
        return try {
            client.newCall(Request.Builder().url(url).build()).execute().use { res ->
                if (!res.isSuccessful) return emptyMap()
                parseAniZipMappings(res.body?.string().orEmpty())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            emptyMap()
        }
    }
}
