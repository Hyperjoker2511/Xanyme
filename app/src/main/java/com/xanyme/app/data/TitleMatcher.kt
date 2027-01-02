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

    /** The one cache key shape (v2): media + source
     *  only, never a title — a title in the key would
     *  let a poisoned entry hide beside the good one
     *  instead of being revalidated/evicted in place. */
    private fun cacheKey(mediaId: Int, sourceId: Long): String =
        "v2:$mediaId:$sourceId"

    /** Test/seed seam: is a Found answer cached for this
     *  pair right now (refreshing it, as [cached] does)? */
    internal fun hasCachedFound(mediaId: Int, sourceId: Long): Boolean =
        cached(cacheKey(mediaId, sourceId)) is Outcome.Found

    private fun store(key: String, outcome: Outcome): Outcome {
        // An empty-episode Found is never stored: it
        // would serve as a match with nothing to play
        // and block the fresh search that could heal.
        if (outcome !is Outcome.Errored &&
            !(outcome is Outcome.Found &&
                outcome.episodes.isEmpty())
        ) {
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
    /** Raw ordered tokens (stop words kept): the
     *  discriminator reads below need adjacency
     *  ("spin off", "season 2") that [titleTokens]
     *  deliberately drops. */
    private fun rawTokens(title: String): List<String> =
        title.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .split(" ").map { it.trim() }
            .filter { it.isNotBlank() }

    /** Roman-numeral discriminators (II = season 2,
     *  III, IV …). Bare "i" is read only as a final
     *  token ("Show I"), never the pronoun opening a
     *  title. Bare "x" is NOT here: it is a letter in
     *  proper titles far more often than a 10th entry
     *  ("Spy x Family", "Hunter x Hunter" — the × of
     *  the AniList spelling tokenises away entirely,
     *  so reading the source's "x" as 10 vetoed the
     *  right show). "x" reads as roman 10 only in
     *  explicit season/part/cour context ("Season X",
     *  "X Season") — see [tokenNumber]. */
    private val romanValues = mapOf(
        "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5,
        "vi" to 6, "vii" to 7, "viii" to 8, "ix" to 9,
        "xi" to 11, "xii" to 12
    )

    /** Number-word discriminators ("Seven Deadly
     *  Sins" = "7 Deadly Sins"). "one" is omitted:
     *  1 is the implicit base entry (below). */
    private val numberWords = mapOf(
        "zero" to 0, "two" to 2, "three" to 3,
        "four" to 4, "five" to 5, "six" to 6,
        "seven" to 7, "eight" to 8, "nine" to 9,
        "ten" to 10, "eleven" to 11, "twelve" to 12
    )

    /** The numeric value one raw token states, or
     *  null: a plain integer, an ordinal ("2nd"), a
     *  glued season/part ("s2", "part2"), a roman
     *  numeral, or a number word. Years are NOT
     *  numeric discriminators — they are their own
     *  set ([yearSet]), so "Show 2024" can never
     *  read as a 2024th season. */
    private fun tokenNumber(
        token: String, isLast: Boolean,
        romanXAllowed: Boolean = false
    ): Int? {
        if (token == "x") {
            return if (romanXAllowed) 10 else null
        }
        if (Regex("""(19|20)\d{2}""").matches(token)) {
            return null
        }
        token.toIntOrNull()?.let { return it }
        Regex("""(\d+)(?:st|nd|rd|th)""")
            .matchEntire(token)?.groupValues?.get(1)
            ?.toIntOrNull()?.let { return it }
        Regex("""(?:s|season|part|cour)(\d+)""")
            .matchEntire(token)?.groupValues?.get(1)
            ?.toIntOrNull()?.let { return it }
        if (token == "i" && isLast) return 1
        return romanValues[token] ?: numberWords[token]
    }

    /** Every numeric discriminator a title states,
     *  dimension-tagged: ("season", 2), ("part", 2),
     *  ("cour", 2), or ("bare", 86) for a number
     *  with no dimension word. Compared in BOTH
     *  directions ([discriminatorsMatch]): "Show"
     *  vs "Show 2" and "Show 2" vs "Show" are the
     *  same mismatch, and "Show II" vs "Show 3"
     *  likewise. A bare number may stand for a
     *  dimensioned one ("Show 2" = "Show Season 2"
     *  = "Show II"), but dimensions never cross:
     *  "Show Part 2" is not "Show Season 2", and an
     *  extra stated discriminator ("Show 2 Part 2"
     *  vs "Show 2") vetoes. 1 is dropped — the first
     *  entry is the implicit base, so "Show Season
     *  1" is still "Show", while any stated 2+ (or
     *  0) must be accounted for on both sides. */
    private fun discriminatorItems(
        title: String
    ): List<Pair<String, Int>> {
        val tokens = rawTokens(title)
        val out = mutableListOf<Pair<String, Int>>()
        var index = 0
        while (index < tokens.size) {
            val token = tokens[index]
            val next = tokens.getOrNull(index + 1)
            val glued = Regex(
                """(s|season|part|cour)(\d+)"""
            ).matchEntire(token)
            when {
                token in setOf("season", "part", "cour") &&
                    next != null &&
                    tokenNumber(
                        next, index + 1 == tokens.lastIndex,
                        romanXAllowed = true
                    ) != null -> {
                    out += token to tokenNumber(
                        next, index + 1 == tokens.lastIndex,
                        romanXAllowed = true
                    )!!
                    index += 2
                }
                next in setOf("season", "part", "cour") &&
                    tokenNumber(
                        token, false, romanXAllowed = true
                    ) != null -> {
                    out += next!! to tokenNumber(
                        token, false, romanXAllowed = true
                    )!!
                    index += 2
                }
                glued != null -> {
                    val tag = if (glued.groupValues[1] == "s") {
                        "season"
                    } else {
                        glued.groupValues[1]
                    }
                    glued.groupValues[2].toIntOrNull()
                        ?.let { out += tag to it }
                    index++
                }
                else -> {
                    tokenNumber(
                        token, index == tokens.lastIndex
                    )?.let { out += "bare" to it }
                    index++
                }
            }
        }
        return out.filter { it.second != 1 }
    }

    /** Two discriminator lists state the same work:
     *  same count, and a one-to-one matching where
     *  values are equal and tags agree or either
     *  side is bare. Pure. */
    private fun discriminatorsMatch(
        a: List<Pair<String, Int>>,
        b: List<Pair<String, Int>>
    ): Boolean {
        if (a.size != b.size) return false
        fun matches(
            x: Pair<String, Int>, y: Pair<String, Int>
        ): Boolean = x.second == y.second &&
            (x.first == y.first ||
                x.first == "bare" || y.first == "bare")
        fun assign(
            from: List<Pair<String, Int>>,
            to: List<Pair<String, Int>>
        ): Boolean {
            if (from.isEmpty()) return true
            val head = from.first()
            return to.indices.any { i ->
                matches(head, to[i]) && assign(
                    from.drop(1),
                    to.filterIndexed { j, _ -> j != i }
                )
            }
        }
        return assign(a, b)
    }

    /** Every year a title states, as a set compared
     *  in both directions: a remake year stated on
     *  only one side is a different work, exactly as
     *  two different stated years are. */
    private fun yearSet(title: String): Set<Int> =
        rawTokens(title)
            .filter { Regex("""(19|20)\d{2}""").matches(it) }
            .mapNotNull { it.toIntOrNull() }.toSet()

    /** Format markers a title states, canonicalised
     *  (film = movie, gaiden = spinoff, "spin off"
     *  = spinoff, specials = special), as a set
     *  compared in BOTH directions: a plain TV
     *  result for a Movie/OVA/spinoff AniList entry
     *  is the wrong work just as a Movie result for
     *  a plain entry is, and Movie vs OVA differ.
     *
     *  "special" is the exception: it is a proper-
     *  title word as often as a format ("Special A",
     *  "My Special Show"), and counting every
     *  occurrence vetoed the right show whenever one
     *  side spelled the name without it. It counts
     *  as a format marker only in trailing/format
     *  context: last token ("Show Special",
     *  "Show: Specials"), before episode(s)
     *  ("Show Special Episode"), after "tv"
     *  ("TV Special …"), or before a closing number
     *  ("Show Special 1"). */
    private fun markerSet(title: String): Set<String> {
        val tokens = rawTokens(title)
        val out = mutableSetOf<String>()
        for ((index, token) in tokens.withIndex()) {
            when (token) {
                "movie", "film" -> out += "movie"
                "ova", "ovas" -> out += "ova"
                "spinoff", "gaiden" -> out += "spinoff"
                "special", "specials" -> {
                    val next = tokens.getOrNull(index + 1)
                    val formatContext =
                        index == tokens.lastIndex ||
                            next in setOf(
                                "episode", "episodes"
                            ) ||
                            tokens.getOrNull(index - 1) ==
                                "tv" ||
                            (next != null &&
                                index + 1 ==
                                    tokens.lastIndex &&
                                next.all { it.isDigit() })
                    if (formatContext) out += "special"
                }
                "spin" -> if (
                    tokens.getOrNull(index + 1) == "off"
                ) {
                    out += "spinoff"
                }
            }
        }
        return out
    }

    /** Scoring tokens with discriminators
     *  canonicalised, so equal discriminators in
     *  different spellings still score as identity
     *  ("Show II" = "Show 2nd Season", "Show Film"
     *  = "Show Movie", "Seven …" = "7 …"). The
     *  implicit base 1 drops out ("Naruto Season 1"
     *  scores as "Naruto"); a year keeps its own
     *  shape ("#y2024", never "#2024"). */
    private fun scoringTokens(title: String): Set<String> {
        // Raw tokens, stop words skipped in place:
        // adjacency decides whether "x" is roman 10
        // ("Season X" / "X Season") or a proper-title
        // letter ("Spy x Family" scores the letter,
        // so it still identities against the "×"
        // spelling, whose x tokenises away).
        val tokens = rawTokens(title)
        val lastScoringIndex = tokens.indices
            .lastOrNull { tokens[it] !in stopTokens }
        val out = mutableSetOf<String>()
        for ((index, token) in tokens.withIndex()) {
            if (token in stopTokens) continue
            val isLast = index == lastScoringIndex
            when {
                token == "spin" &&
                    tokens.getOrNull(index + 1) == "off" ->
                    out += "spinoff"
                token == "off" &&
                    tokens.getOrNull(index - 1) == "spin" ->
                    Unit
                Regex("""(19|20)\d{2}""").matches(token) ->
                    out += "#y$token"
                else -> {
                    val seasonContext =
                        tokens.getOrNull(index - 1) in
                            setOf("season", "part", "cour") ||
                            tokens.getOrNull(index + 1) in
                                setOf(
                                    "season", "part", "cour"
                                )
                    val number = tokenNumber(
                        token, isLast,
                        romanXAllowed = seasonContext
                    )
                    when {
                        number == 1 -> Unit
                        number != null -> out += "#$number"
                        // Bare x is a proper-title
                        // letter; the × spelling
                        // tokenises it away, so it
                        // must not score either side.
                        token == "x" -> Unit
                        token == "film" -> out += "movie"
                        token == "gaiden" ->
                            out += "spinoff"
                        token == "ovas" -> out += "ova"
                        token == "specials" ->
                            out += "special"
                        else -> out += token
                    }
                }
            }
        }
        return out
    }

    /** A stated season/part number: "season 2",
     *  "season II", "2nd season", "s2", "part 2".
     *  Word-bounded — the old unbounded "s\s*(\d+)"
     *  read the trailing s of any word before a
     *  number ("Diaries 2") as a season. */
    private fun statedNumberAfter(
        title: String, word: String
    ): Int? {
        val tokens = rawTokens(title)
        for ((index, token) in tokens.withIndex()) {
            if (token == word) {
                tokens.getOrNull(index + 1)?.let { next ->
                    tokenNumber(
                        next, index + 1 == tokens.lastIndex,
                        romanXAllowed = true
                    )?.let { return it }
                }
            }
            Regex("""$word(\d+)""").matchEntire(token)
                ?.groupValues?.get(1)?.toIntOrNull()
                ?.let { return it }
            // "2nd season" / "II season": the number
            // stands BEFORE the word.
            if (tokens.getOrNull(index + 1) == word) {
                tokenNumber(
                    token, false, romanXAllowed = true
                )?.let { return it }
            }
        }
        return null
    }

    private fun seasonOf(title: String): Int? =
        statedNumberAfter(title, "season")
            ?: rawTokens(title).firstNotNullOfOrNull {
                Regex("""s(\d+)""").matchEntire(it)
                    ?.groupValues?.get(1)?.toIntOrNull()
            }

    /** 0..1 identity score of a source title against
     *  the AniList name set. 0 = no distinctive token
     *  in common (different anime, reject). Every
     *  discriminator — movie/OVA/spinoff markers,
     *  numeric/roman values, years, season, part —
     *  is a set/value equality in BOTH directions:
     *  a discriminator stated on only one side, or
     *  stated differently, vetoes that variant. */
    internal fun titleScore(
        candidate: String, variants: List<String>
    ): Double {
        val ct = scoringTokens(candidate)
        if (ct.isEmpty()) return 0.0
        val candidateMarkers = markerSet(candidate)
        val candidateNumbers =
            discriminatorItems(candidate)
        val candidateYears = yearSet(candidate)
        var best = 0.0
        for (v in variants) {
            val vt = scoringTokens(v)
            if (vt.isEmpty()) continue
            if (candidateMarkers != markerSet(v)) continue
            if (!discriminatorsMatch(
                    candidateNumbers,
                    discriminatorItems(v)
                )
            ) {
                continue
            }
            if (candidateYears != yearSet(v)) continue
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

    /** A cached Found may serve the SEARCH road
     *  only revalidated: episodes present and its
     *  title still identities with this show. The
     *  paired flag is no exemption here — this road
     *  runs only when no live pairing/last-played
     *  entry claimed the match, so a paired-flagged
     *  entry is a leftover from a removed pairing
     *  and its title must prove itself like any
     *  search result (Naruto cached under
     *  Apothecary never serves). Pure. */
    internal fun cachedSearchFoundUsable(
        found: Outcome.Found, variants: List<String>
    ): Boolean =
        found.episodes.isNotEmpty() &&
            titleAccepted(found.anime.title, variants)

    /** A cached Found may serve the KNOWN
     *  (pairing/last-played) road only for the same
     *  show URL, with episodes, and with the title
     *  the pairing actually stored — token-equal,
     *  so case/punctuation drift serves but a
     *  different entry's title cached under this
     *  URL (poisoned or re-paired) is evicted and
     *  refetched under the stored title. A pairing
     *  deliberately names a differently-titled
     *  source entry, so this compares against the
     *  STORED title, never the AniList variants; a
     *  blank stored title states nothing to check.
     *  Pure. */
    internal fun cachedKnownFoundUsable(
        found: Outcome.Found,
        knownUrl: String, knownTitle: String
    ): Boolean =
        found.episodes.isNotEmpty() &&
            found.anime.url == knownUrl &&
            (knownTitle.isBlank() ||
                rawTokens(found.anime.title) ==
                    rawTokens(knownTitle))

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
        val cacheKey = cacheKey(media.id, source.id)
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
            // fetches fresh. Anything else cached here is
            // STALE for this pairing — a Found for the old
            // URL, an empty-episode Found, a NotFound from
            // the search road — and is evicted BEFORE the
            // fetch, so a failed/empty fetch can never
            // leave the stale answer behind to serve the
            // next entry (or a later un-paired road).
            val hit = cached(cacheKey)
            if (hit is Outcome.Found &&
                cachedKnownFoundUsable(
                    hit, known.first, known.second
                )
            ) {
                return hit.copy(paired = paired)
            }
            if (hit != null) cache.remove(cacheKey)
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
            if (it is Outcome.Found &&
                !cachedSearchFoundUsable(
                    it, nameVariants(media)
                )
            ) {
                // Wrong-title (paired-flagged or not)
                // or empty-episode Found: evict and
                // search fresh instead of serving it.
                cache.remove(cacheKey)
            } else if (!(manual && it is Outcome.NotFound)) {
                // A surviving paired-flagged entry
                // reached this road with no live
                // pairing behind it; it serves as the
                // search match it revalidated as.
                return if (it is Outcome.Found) {
                    it.copy(paired = false)
                } else {
                    it
                }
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
