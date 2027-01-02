package com.xanyme.app.data

import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap

/**
 * Title matching (1.1.9, owner rulings): "Some have different name
 * in different sources" — and "we can't decide if they don't
 * have". Three rules live here:
 *
 * 1. A stored PAIRING wins. If the viewer paired this AniList
 *    title with an entry on this source ("Find it on X"), that
 *    entry is the match by construction; no searching happens.
 * 2. Otherwise the source is searched with AniList's FULL name
 *    set — english, romaji, native, then synonyms — in that order.
 *    A result whose title equals ANY name in the set is the match;
 *    failing that, the first result of the first name that returns
 *    anything is the working candidate (the behaviour the app
 *    always had, widened from two names to the whole set).
 * 3. Finding nothing is reported as NOT FOUND — "Couldn't find it
 *    on X" — never as proof the source lacks the show. The caller
 *    words it that way and offers pairing.
 */
object TitleMatcher {

    /**
     * Match-result cache (1.18.4): re-entering Details (or a
     * pairing tick) used to re-search every source from zero —
     * part of the burst that rate-limited a fresh source.
     * Found/NotFound answers hold for ten minutes; failures
     * are never cached, and a stored pairing (checked first,
     * below) always wins over the cache.
     */
    internal const val CACHE_TTL_MS = 10 * 60_000L

    /** Total-age cap for a Found answer (fresh review
     *  P1-1): the TTL refresh below kept a used Found
     *  alive FOREVER, so its episode list never refetched
     *  and a newly aired episode never appeared. A Found
     *  older than this from its FIRST store refetches
     *  however often it was touched since. */
    internal const val FOUND_TOTAL_AGE_CAP_MS = 60 * 60_000L

    private class CacheEntry(
        val firstAtMs: Long,
        var touchedAtMs: Long,
        val outcome: Outcome
    )

    private val cache =
        ConcurrentHashMap<String, CacheEntry>()

    /** Pure cache-usability decision: inside the touch
     *  TTL, inside the Found total-age cap, and never
     *  from the future (clock skew: a stamp ahead of now
     *  is stale, not fresh-forever). */
    internal fun cacheUsable(
        firstAtMs: Long,
        touchedAtMs: Long,
        nowMs: Long,
        isFound: Boolean
    ): Boolean =
        firstAtMs > 0L && touchedAtMs > 0L &&
            nowMs - touchedAtMs in 0..CACHE_TTL_MS &&
            (!isFound ||
                nowMs - firstAtMs in 0..FOUND_TOTAL_AGE_CAP_MS)

    private fun cached(key: String): Outcome? {
        val hit = cache[key] ?: return null
        val now = System.currentTimeMillis()
        if (!cacheUsable(
                hit.firstAtMs, hit.touchedAtMs, now,
                hit.outcome is Outcome.Found
            )
        ) {
            cache.remove(key)
            return null
        }
        // TTL refresh (Patch A): a Found answer that is
        // still being USED stays fresh — watching for
        // longer than ten minutes and backing out used to
        // find the cache expired and re-derive everything.
        // The refresh moves only the touch stamp; the
        // first-store stamp stands, so the total-age cap
        // above still forces an episode refetch (new
        // episodes appear). NotFound does not refresh: a
        // miss must still age out (and a manual try
        // already bypasses it).
        if (hit.outcome is Outcome.Found) {
            hit.touchedAtMs = now
        }
        return hit.outcome
    }

    /** Test/seed seam: is a Found answer cached for this
     *  pair right now (refreshing it, as [cached] does)? */
    internal fun hasCachedFound(mediaId: Int, sourceId: Long): Boolean =
        cached("$mediaId:$sourceId") is Outcome.Found

    private fun store(key: String, outcome: Outcome): Outcome {
        if (outcome !is Outcome.Errored) {
            val now = System.currentTimeMillis()
            cache[key] = CacheEntry(now, now, outcome)
        }
        return outcome
    }

    /** AniList's full name set for [media], in try order:
     *  english, romaji, native, synonyms. Deduped (case-insensitive),
     *  blanks dropped. */
    fun nameVariants(media: Media): List<String> {
        val raw = listOfNotNull(
            media.title?.english,
            media.title?.romaji,
            media.title?.native
        ) + media.synonyms.orEmpty()
        val seen = mutableSetOf<String>()
        return raw.map { it.trim() }
            .filter { it.isNotBlank() }
            .filter { seen.add(it.lowercase()) }
    }

    sealed interface Outcome {
        /** The source has the show: [anime] is the source's own
         *  entry (its title is the SOURCE's name for the show),
         *  [matchedVariant] the AniList name that found it (null
         *  for a pairing), [paired] true when a stored pairing
         *  produced the match. */
        data class Found(
            val anime: SAnime,
            val episodes: List<SEpisode>,
            val matchedVariant: String?,
            val paired: Boolean
        ) : Outcome

        /** The search found nothing usable. NOT proof of absence. */
        data object NotFound : Outcome

        /** The check itself failed (the source errored). */
        data class Errored(val error: Throwable) : Outcome
    }


    // ---- Title acceptance (1.23.34 wrong-anime fix) ----
    // A search result is NEVER accepted on rank alone:
    // Naruto returned first for Apothecary played as
    // Apothecary. Acceptance needs distinctive-token
    // identity with an AniList name variant.
    private val stopTokens = setOf(
        "the","a","an","no","wa","ga","ni","to","of",
        "season","part","cour","tv","anime","dub","sub"
    )
    internal fun titleTokens(title: String): List<String> =
        title.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .split(" ").map { it.trim() }
            .filter { it.isNotBlank() && it !in stopTokens }
    private fun seasonOf(title: String): Int? =
        Regex("""(?:season|s)\s*(\d+)""")
            .find(title.lowercase())?.groupValues?.get(1)
            ?.toIntOrNull()
            ?: Regex("""(\d+)(?:st|nd|rd|th)\s+season""")
                .find(title.lowercase())?.groupValues?.get(1)
                ?.toIntOrNull()
    /** 0..1 identity score of a source title against
     *  the AniList name set. 0 = no distinctive token
     *  in common (different anime, reject). */
    internal fun titleScore(
        candidate: String, variants: List<String>
    ): Double {
        val ct = titleTokens(candidate).toSet()
        if (ct.isEmpty()) return 0.0
        var best = 0.0
        for (v in variants) {
            val vt = titleTokens(v).toSet()
            if (vt.isEmpty()) continue
            // Season stated on both sides must agree.
            val cs = seasonOf(candidate); val vs = seasonOf(v)
            if (cs != null && vs != null && cs != vs) continue
            if (cs != null && vs == null && cs > 1) continue
            // Part / year / spinoff vetoes (1.23.35):
            // stated on both sides must agree; a
            // spinoff/movie/OVA marker only on the
            // candidate is a different work.
            fun partOf(s: String) = Regex("""part\s*(\d+)""")
                .find(s.lowercase())?.groupValues?.get(1)?.toIntOrNull()
            val cp = partOf(candidate); val vp = partOf(v)
            if (cp != null && vp != null && cp != vp) continue
            if (cp != null && vp == null && cp > 1) continue
            fun yearOf(s: String) = Regex("""\b(19|20)\d{2}\b""")
                .find(s)?.value?.toIntOrNull()
            val cy = yearOf(candidate); val vy = yearOf(v)
            if (cy != null && vy != null && cy != vy) continue
            val markers = setOf("spinoff","gaiden","movie","ova","specials")
            if ((ct intersect markers).isNotEmpty() &&
                (vt intersect markers).isEmpty()) continue
            val inter = ct.intersect(vt).size.toDouble()
            if (inter == 0.0) continue
            val jaccard = inter / ct.union(vt).size
            val containment = inter / minOf(ct.size, vt.size)
            // Single distinctive token titles (Naruto,
            // Bleach) need exact token identity.
            val score = if (minOf(ct.size, vt.size) == 1) {
                if (ct == vt) 1.0 else 0.0
            } else {
                maxOf(jaccard, containment * 0.9)
            }
            if (score > best) best = score
        }
        return best
    }
    internal fun titleAccepted(
        candidate: String, variants: List<String>
    ): Boolean = titleScore(candidate, variants) >= 0.5

    /** Exact whole episode among duplicates: a name
     *  stating a different season never wins; first
     *  exact otherwise. -1 = none. Pure. */
    internal fun exactEpisodePick(
        numbers: List<Float>, names: List<String>,
        wanted: Int, season: Int? = null
    ): Int {
        val exact = numbers.indices.filter {
            numbers[it] % 1f == 0f &&
                numbers[it].toInt() == wanted
        }
        if (exact.isEmpty()) return -1
        if (season != null) {
            exact.firstOrNull {
                seasonOf(names.getOrElse(it) { "" }) == season
            }?.let { return it }
            val unstated = exact.filter {
                seasonOf(names.getOrElse(it) { "" }) == null
            }
            if (unstated.isNotEmpty()) return unstated.first()
            return -1
        }
        // Duplicate exact episodes stating different
        // seasons with no wanted season known:
        // ambiguous, fail honestly never first-guess.
        val statedSeasons = exact.mapNotNull {
            seasonOf(names.getOrElse(it) { "" })
        }.distinct()
        if (statedSeasons.size > 1) return -1
        return exact.first()
    }

    /** Hoster/video compare (1.23.36): an explicit
     *  episode token in video title/URL stating a
     *  different episode rejects that video (Ep1
     *  embed under Ep19). Unstated agrees. Pure. */
    internal fun videoEpisodeAgrees(
        title: String, url: String, wanted: Int
    ): Boolean {
        val titleText = title.lowercase()
        val urlText = url.lowercase()
        val checks = listOf(
            Regex("""(?<![a-z])(?:episode|ep)[\s._-]*(\d{1,4})(?!\d)""") to titleText,
            Regex("""\bs\d{1,2}e(\d{1,4})(?!\d)""") to titleText,
            Regex("""[?&]ep=(\d{1,4})(?!\d)""") to urlText,
            Regex("""(?<![a-z])ep[-_/](\d{1,4})(?!\d)""") to urlText
        )
        for ((rx, text) in checks) {
            val found = rx.findAll(text)
                .mapNotNull { it.groupValues[1].toIntOrNull() }
                .toList()
            if (found.isNotEmpty() && wanted !in found) {
                return false
            }
        }
        return true
    }

    suspend fun match(
        source: AnimeCatalogueSource,
        media: Media,
        db: AppDatabase?,
        manual: Boolean = false,
        // Patch A: what actually played last for this show.
        // On ITS source it is a known entry exactly like a
        // pairing (the source's own show URL — no title
        // search), but it is NOT a pairing: [paired] stays
        // false and no pairing record is written. A stored
        // pairing still wins over it.
        lastPlayed: LastPlayedIdentity? = null
    ): Outcome {
        val cacheKey = "v2:${media.id}:${source.id}"
        // 1. A stored pairing wins outright; failing that,
        // the last-played entry on its own source.
        // (animeUrl, animeTitle, paired)
        val known: Triple<String, String, Boolean>? = run {
            val ref = if (db != null) {
                try {
                    db.sourceShow().ref(media.id, source.id)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    null
                }
            } else {
                null
            }
            when {
                ref != null && ref.sourceId == source.id &&
                    ref.mediaId == media.id &&
                    ref.animeUrl.isNotBlank() ->
                    Triple(ref.animeUrl, ref.animeTitle, true)
                lastPlayed != null && lastPlayed.usable &&
                    lastPlayed.sourceId == source.id &&
                    lastPlayed.mediaId == media.id &&
                    // Unpoison: a last-played title that
                    // shares no identity with this show
                    // (Naruto under Apothecary) is refused
                    // and fresh matching runs instead.
                    (lastPlayed.animeTitle.isNotBlank() &&
                        titleAccepted(
                            lastPlayed.animeTitle,
                            nameVariants(media)
                        )) ->
                    Triple(
                        lastPlayed.animeUrl,
                        lastPlayed.animeTitle, false
                    )
                else -> null
            }
        }
        if (known != null) {
            val paired = known.third
            // Paired/known cache (Patch A): this road used
            // to bypass the cache and refetch episodes on
            // EVERY Details entry. A cached Found for the
            // SAME show URL serves (and refreshes); a
            // re-pair to a different URL misses by URL and
            // fetches fresh.
            (cached(cacheKey) as? Outcome.Found)?.let { hit ->
                if (hit.anime.url == known.first &&
                    hit.episodes.isNotEmpty()
                ) {
                    return hit.copy(paired = paired)
                }
            }
            val anime = SAnime.create().apply {
                url = known.first
                title = known.second
            }
            return try {
                val eps = ExtensionBridge.episodes(source, anime, manual)
                    .sortedBy { it.episode_number }
                if (eps.isEmpty()) {
                    Outcome.NotFound
                } else {
                    store(
                        cacheKey,
                        Outcome.Found(
                            anime, eps,
                            matchedVariant = null, paired = paired
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Outcome.Errored(t)
            }
        }

        // 2. Cached answer (see cache note above).
        // 1.22.18: a MANUAL try (viewer picked the card)
        // bypasses a cached NotFound — "Select to try this
        // source" must actually search again, not replay the
        // ten-minute-old miss. Found cache still serves.
        cached(cacheKey)?.let {
            if (it is Outcome.Found && !it.paired &&
                !titleAccepted(
                    it.anime.title, nameVariants(media)
                )
            ) {
                cache.remove(cacheKey)
            } else if (!(manual && it is Outcome.NotFound)) {
                return it
            }
        }

        // 3. Search the name set — but stop early (1.18.4):
        // searching english+romaji+native+every synonym on
        // every Details entry is what burst a strict source
        // into 429. Once a weak candidate exists, one more
        // variant gets its exact-match chance, then we stop;
        // synonyms are only reached while nothing has been
        // found, and five searches is the hard cap.
        val variants = nameVariants(media)
        var weak: SAnime? = null
        var weakVariant: String? = null
        var weakScore = 0.0
        try {
            for ((index, variant) in variants.withIndex()) {
                if (index >= 5) break
                if (weak != null && index >= 3) break
                // Seanime providers match on the AniList
                // media object itself (Patch 3): deposit
                // it for the search road to consume.
                if (source is SeanimeSource) {
                    SeanimeMediaHint.put(source.id, media)
                }
                val results = ExtensionBridge.search(source, variant, manual)
                if (results.isEmpty()) continue
                val exact = results.firstOrNull { r ->
                    variants.any { it.equals(r.title.trim(), ignoreCase = true) }
                }
                if (exact != null) {
                    val eps = ExtensionBridge.episodes(source, exact, manual)
                        .sortedBy { it.episode_number }
                    if (eps.isNotEmpty()) {
                        return store(cacheKey, Outcome.Found(exact, eps, matchedVariant = variant, paired = false))
                    }
                    // An exact-name page with no episodes is not a
                    // usable match; keep looking.
                    continue
                }
                // Best-scoring ACCEPTED result only;
                // rank alone never accepts (Naruto
                // first for Apothecary = NotFound).
                for (r in results) {
                    val sc = titleScore(r.title, variants)
                    if (sc >= 0.5 && sc > weakScore) {
                        weak = r; weakVariant = variant
                        weakScore = sc
                    }
                }
            }
            val candidate = weak ?: return store(cacheKey, Outcome.NotFound)
            val eps = ExtensionBridge.episodes(source, candidate, manual)
                .sortedBy { it.episode_number }
            // Weak (similarity) Found is never cached:
            // a bad match must self-heal next entry.
            return if (eps.isEmpty()) {
                store(cacheKey, Outcome.NotFound)
            } else {
                Outcome.Found(candidate, eps, matchedVariant = weakVariant, paired = false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return Outcome.Errored(t)
        }
    }
}
