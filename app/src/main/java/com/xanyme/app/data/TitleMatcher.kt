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
    private const val CACHE_TTL_MS = 10 * 60_000L
    private val cache = ConcurrentHashMap<String, Pair<Long, Outcome>>()

    private fun cached(key: String): Outcome? {
        val hit = cache[key] ?: return null
        if (System.currentTimeMillis() - hit.first > CACHE_TTL_MS) {
            cache.remove(key)
            return null
        }
        return hit.second
    }

    private fun store(key: String, outcome: Outcome): Outcome {
        if (outcome !is Outcome.Errored) {
            cache[key] = System.currentTimeMillis() to outcome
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

    suspend fun match(
        source: AnimeCatalogueSource,
        media: Media,
        db: AppDatabase?,
        manual: Boolean = false
    ): Outcome {
        // 1. A stored pairing wins outright.
        if (db != null) {
            val ref = try {
                db.sourceShow().ref(media.id, source.id)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            }
            if (ref != null && ref.sourceId == source.id && ref.mediaId > 0) {
                val anime = SAnime.create().apply {
                    url = ref.animeUrl
                    title = ref.animeTitle
                }
                return try {
                    val eps = ExtensionBridge.episodes(source, anime, manual)
                        .sortedBy { it.episode_number }
                    if (eps.isEmpty()) {
                        Outcome.NotFound
                    } else {
                        Outcome.Found(anime, eps, matchedVariant = null, paired = true)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Outcome.Errored(t)
                }
            }
        }

        // 2. Cached answer (see cache note above).
        val cacheKey = "${media.id}:${source.id}"
        // 1.22.18: a MANUAL try (viewer picked the card)
        // bypasses a cached NotFound — "Select to try this
        // source" must actually search again, not replay the
        // ten-minute-old miss. Found cache still serves.
        cached(cacheKey)?.let {
            if (!(manual && it is Outcome.NotFound)) return it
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
        try {
            for ((index, variant) in variants.withIndex()) {
                if (index >= 3) break
                if (weak != null && index >= 2) break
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
                if (weak == null) {
                    weak = results.first()
                    weakVariant = variant
                }
            }
            val candidate = weak ?: return store(cacheKey, Outcome.NotFound)
            val eps = ExtensionBridge.episodes(source, candidate, manual)
                .sortedBy { it.episode_number }
            return store(
                cacheKey,
                if (eps.isEmpty()) {
                    Outcome.NotFound
                } else {
                    Outcome.Found(candidate, eps, matchedVariant = weakVariant, paired = false)
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return Outcome.Errored(t)
        }
    }
}
