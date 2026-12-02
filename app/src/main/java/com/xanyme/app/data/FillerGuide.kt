package com.xanyme.app.data

import android.content.Context
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.text.Normalizer
import java.util.concurrent.TimeUnit

/**
 * Filler episode labels (1.7.0) — which episodes of a show are
 * filler, from AnimeFillerList (animefillerlist.com).
 *
 * Why this file is shaped the way it is — a wrong label is worse
 * than none, so every step is exact-or-nothing:
 *
 *  - There is NO API. Each show has one server-rendered page,
 *    `https://www.animefillerlist.com/shows/<slug>`, and the data
 *    is read out of its HTML. The site's robots.txt allows
 *    /shows/ but asks for a 10-second crawl delay, so this file
 *    fetches at most once per show per cache window (see the
 *    TTLs below) and never refetches on recomposition — the
 *    screens call [FillerGuide.load] once per show open and it
 *    answers from the cache whenever the cache is fresh.
 *  - The page states the filler set TWICE, in two independent
 *    shapes: a "Quick List" line of plain ranges
 *    ("Filler Episodes: 54-60, 98-99, 102, ...") and the full
 *    episode table whose Type column comes from a closed
 *    vocabulary {Manga Canon, Mixed Canon/Filler, Anime Canon,
 *    Filler}. A page is believed ONLY when both shapes agree
 *    exactly, and — when the page also states a total ("With a
 *    total of N reported filler episodes") — when that total
 *    agrees too. Any disagreement, any unparseable token, any
 *    missing piece → NO labels for that show, and the negative
 *    result is cached briefly so a broken page is not hammered.
 *  - ONLY rows typed exactly "Filler" are labelled. "Mixed
 *    Canon/Filler" episodes are partly canon and are NEVER
 *    labelled; "Anime Canon" is canon by definition. (Proven
 *    against Naruto: episodes 141–142 and 220 are Mixed, and
 *    they are not in its filler set.)
 *  - Slugs are derived from the show's ENGLISH title plus its
 *    AniList synonyms — never from the romaji title, which
 *    slugifies to a different (wrong) page ("Naruto:
 *    Shippuuden" is not the English show's slug). No English
 *    title → no fetch at all.
 *  - Every labelled number is gated against the AniList
 *    entry's own episode count when AniList reports one:
 *    numbers above it are dropped (AnimeFillerList's Black
 *    Clover page now runs past the AniList entry's 170 episodes
 *    into Season 2 — those numbers belong to a different entry
 *    and must not leak onto this one). When AniList reports NO
 *    count (null — common for releasing shows), labels are
 *    still allowed, but ONLY from the cross-validated parse
 *    above: two independent statements of the same set on the
 *    page agreeing exactly is the evidence, and without that
 *    agreement there is nothing to show anyway. There is no
 *    weaker path to a label.
 *
 * The fetch rides the app's shared network stack (the
 * DoH-capable client behind [NetworkHelper], the same one
 * [SkipTimes] uses), runs on Dispatchers.IO, and every failure
 * is silent absence: no error is ever shown for filler data.
 */

// ---- Slugs ----

/**
 * One title → its AnimeFillerList slug: lowercased, accents
 * folded away, spaces become hyphens, and every other
 * punctuation mark is dropped ("JoJo's Bizarre Adventure" →
 * "jojos-bizarre-adventure"). Existing hyphens are kept (they
 * are already slug separators, e.g. "Kaguya-sama"). Null when
 * nothing slug-shaped remains.
 */
internal fun fillerSlug(title: String): String? {
    val folded = Normalizer.normalize(title, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase()
    val slug = folded
        .replace(Regex("[^a-z0-9\\s-]"), "")
        .replace(Regex("[\\s-]+"), "-")
        .trim('-')
    return slug.ifBlank { null }
}

/**
 * The slug candidates for a show, in try order: the ENGLISH
 * title first, then each AniList synonym. The romaji title is
 * deliberately never a candidate (see the file header). Empty
 * when the show has no English title — the caller must not
 * fetch in that case.
 */
internal fun fillerSlugCandidates(media: Media): List<String> {
    val english = media.title?.english?.takeIf { it.isNotBlank() } ?: return emptyList()
    val titles = listOf(english) + media.synonyms.orEmpty()
    return titles.mapNotNull { fillerSlug(it) }.distinct()
}

// ---- Parsing (pure — contract-tested) ----

/** The closed Type vocabulary of the episode table. */
private val FILLER_TYPES = setOf("Manga Canon", "Mixed Canon/Filler", "Anime Canon", "Filler")

/** Sanity caps: no real show needs more, and a page that
 *  claims more is not the page shape this parser was proven
 *  against — treat it as unparseable rather than expand it. */
private const val MAX_FILLER_EPISODES = 5000
private const val MAX_RANGE_SPAN = 2000

/**
 * Expand one range list ("54-60, 98-99, 102") into its episode
 * set. Returns null when ANY token is not a plain number or
 * range — exact-or-nothing starts here.
 */
internal fun parseFillerRanges(listText: String): Set<Int>? {
    val trimmed = listText.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.equals("None", ignoreCase = true)) return emptySet()
    val out = mutableSetOf<Int>()
    for (token in trimmed.split(',')) {
        val t = token.trim()
        if (t.isEmpty()) return null
        val range = Regex("""^(\d+)\s*[-–—]\s*(\d+)$""").matchEntire(t)
        if (range != null) {
            val from = range.groupValues[1].toInt()
            val to = range.groupValues[2].toInt()
            if (from < 1 || to < from || to - from > MAX_RANGE_SPAN) return null
            for (n in from..to) out += n
        } else {
            val single = t.toIntOrNull() ?: return null
            if (single < 1) return null
            out += single
        }
        if (out.size > MAX_FILLER_EPISODES) return null
    }
    return out
}

/** HTML → plain text, keeping line breaks where the markup
 *  breaks lines (the Quick List is a set of lines; the
 *  "Filler Episodes:" line must be findable at a line start,
 *  because "Mixed Canon/Filler Episodes:" contains the same
 *  words mid-line and must never be mistaken for it). */
private fun fillerHtmlToText(html: String): String {
    var text = html
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</(p|li|tr|div|h[1-6])>"), "\n")
    text = text.replace(Regex("<[^>]+>"), " ")
    return text
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace(Regex("[ \\t]+"), " ")
        .lines().joinToString("\n") { it.trim() }
}

/** The result of reading one page: [fillers] is believed ONLY
 *  when [valid] is true (the two page shapes agreed). */
internal data class FillerParse(val valid: Boolean, val fillers: Set<Int>)

/**
 * Parse one AnimeFillerList show page and cross-validate its
 * two statements of the filler set (see the file header):
 * the Quick List "Filler Episodes:" ranges must equal the set
 * of table rows typed exactly "Filler", and the page's stated
 * filler total, when present in its usual wording, must equal
 * that set's size. Anything else → invalid, no labels.
 */
internal fun parseFillerPage(html: String): FillerParse {
    val invalid = FillerParse(false, emptySet())
    if (html.isBlank()) return invalid
    val text = fillerHtmlToText(html)

    // Shape 1: the Quick List line. Anchored at a line start so
    // the "Mixed Canon/Filler Episodes:" line can never match.
    val quickLine = Regex("""(?m)^Filler Episodes:\s*(.+)$""")
        .find(text)?.groupValues?.get(1) ?: return invalid
    val quickSet = parseFillerRanges(quickLine) ?: return invalid

    // Shape 2: the episode table — rows whose Type cell is one
    // of the closed vocabulary; exactly-"Filler" rows collect.
    val tableFillers = mutableSetOf<Int>()
    var tableRows = 0
    val rowRe = Regex("""(?is)<tr[^>]*>(.*?)</tr>""")
    val cellRe = Regex("""(?is)<t[dh][^>]*>(.*?)</t[dh]>""")
    for (row in rowRe.findAll(html)) {
        val cells = cellRe.findAll(row.groupValues[1])
            .map { fillerHtmlToText(it.groupValues[1]).trim() }
            .toList()
        if (cells.size < 3) continue
        val number = cells[0].toIntOrNull() ?: continue
        val type = cells[2]
        if (type !in FILLER_TYPES) continue
        tableRows++
        if (type == "Filler") tableFillers += number
    }
    if (tableRows == 0) return invalid
    if (tableFillers.size > MAX_FILLER_EPISODES) return invalid
    if (quickSet != tableFillers) return invalid

    // The stated total, when the page carries it in its usual
    // wording ("With a total of 90 reported filler episodes").
    // A differently-worded page simply skips this third check —
    // the two-shape agreement above still has to hold.
    val statedTotal = Regex("""total of\s+(\d+)\s+reported filler episodes""")
        .find(text)?.groupValues?.get(1)?.toIntOrNull()
    if (statedTotal != null && statedTotal != quickSet.size) return invalid

    return FillerParse(true, quickSet)
}

// ---- The AniList-count gate ----

/**
 * Drop every filler number above the AniList entry's episode
 * count, when that count is known (the Black Clover Season 2
 * leak — see the file header). When the count is unknown the
 * set passes through whole: it only ever comes from the
 * cross-validated parse, which is the evidence in that case.
 */
internal fun gateFillers(fillers: Set<Int>, episodeCount: Int?): Set<Int> =
    if (episodeCount != null && episodeCount > 0) {
        fillers.filter { it in 1..episodeCount }.toSet()
    } else {
        fillers.filter { it >= 1 }.toSet()
    }

// ---- Cache windows ----

internal const val FILLER_TTL_FINISHED_MS = 30L * 24 * 60 * 60 * 1000
internal const val FILLER_TTL_ONGOING_MS = 7L * 24 * 60 * 60 * 1000
internal const val FILLER_TTL_FAILURE_MS = 24L * 60 * 60 * 1000

/** Is a cached entry still inside its window? A finished show
 *  cannot gain episodes, so its verified set is trusted for a
 *  month; an ongoing show's page changes as episodes air, so
 *  it refreshes after about a week; a failure is retried after
 *  about a day and stays silent meanwhile. */
internal fun fillerCacheFresh(
    fetchedAt: Long,
    now: Long,
    success: Boolean,
    finished: Boolean
): Boolean {
    if (fetchedAt <= 0L) return false
    val ttl = when {
        !success -> FILLER_TTL_FAILURE_MS
        finished -> FILLER_TTL_FINISHED_MS
        else -> FILLER_TTL_ONGOING_MS
    }
    return now - fetchedAt in 0 until ttl
}

object FillerGuide {

    // A dedicated small SharedPreferences file (the lighter of
    // the app's two persistence shapes for a per-show key/value
    // cache like this — a Room table would mean a schema
    // migration for three fields). One entry per AniList id:
    // the verified filler numbers as a comma list, when they
    // were fetched, and whether that fetch succeeded.
    private const val PREFS = "filler_guide_cache"

    private fun keyEps(id: Int) = "eps_$id"
    private fun keyAt(id: Int) = "at_$id"
    private fun keyOk(id: Int) = "ok_$id"

    /**
     * The verified filler episodes for [media], gated to its
     * AniList episode count — or an empty set when there is
     * nothing verified to show. Answers from the cache while it
     * is fresh; otherwise fetches (once), cross-validates, and
     * caches the outcome either way. Never throws.
     */
    suspend fun load(context: Context, media: Media): Set<Int> =
        withContext(Dispatchers.IO) {
            if (media.id <= 0) return@withContext emptySet()
            val candidates = fillerSlugCandidates(media)
            if (candidates.isEmpty()) return@withContext emptySet()

            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val finished = media.status == "FINISHED" || media.status == "CANCELLED"
            val cachedOk = prefs.getBoolean(keyOk(media.id), false)
            val cachedAt = prefs.getLong(keyAt(media.id), 0L)
            val cachedSet = prefs.getString(keyEps(media.id), null)
                ?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.toSet()
                ?: emptySet()
            if (fillerCacheFresh(cachedAt, now, cachedOk, finished)) {
                return@withContext if (cachedOk) {
                    gateFillers(cachedSet, media.episodes)
                } else {
                    emptySet()
                }
            }

            val fetched = fetchVerified(candidates)
            if (fetched != null) {
                prefs.edit()
                    .putString(keyEps(media.id), fetched.sorted().joinToString(","))
                    .putLong(keyAt(media.id), System.currentTimeMillis())
                    .putBoolean(keyOk(media.id), true)
                    .apply()
                gateFillers(fetched, media.episodes)
            } else {
                // Failure: cache the negative briefly (a prior
                // verified set is kept and its clock restarted,
                // so a passing outage neither erases good data
                // nor invites a refetch on every open).
                prefs.edit()
                    .putLong(keyAt(media.id), System.currentTimeMillis())
                    .putBoolean(keyOk(media.id), cachedOk && cachedSet.isNotEmpty())
                    .apply()
                if (cachedOk) gateFillers(cachedSet, media.episodes) else emptySet()
            }
        }

    /**
     * Try the slug candidates in order and return the first
     * page's cross-validated filler set. A 404 just means that
     * candidate's slug is not the show's page, so the next
     * candidate is tried; a page that DOES load but fails
     * cross-validation ends the attempt (hunting further would
     * risk labelling from a different show's page). Null on any
     * failure — the caller caches the negative.
     */
    private fun fetchVerified(candidates: List<String>): Set<Int>? {
        val client = try {
            NetworkHelper.get().client.newBuilder()
                .callTimeout(15, TimeUnit.SECONDS)
                .build()
        } catch (t: Throwable) {
            return null
        }
        for (slug in candidates) {
            val url = "https://www.animefillerlist.com/shows/$slug"
            try {
                client.newCall(Request.Builder().url(url).build()).execute().use { res ->
                    if (res.code == 404) return@use // try the next candidate
                    if (!res.isSuccessful) return null
                    val body = res.body?.string().orEmpty()
                    val parsed = parseFillerPage(body)
                    // A loaded page that disagrees with itself
                    // is a hard no (see above) — not a reason to
                    // try another slug.
                    return if (parsed.valid) parsed.fillers else null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                return null
            }
        }
        return null
    }
}
