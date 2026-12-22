package com.xanyme.app.data

import eu.kanade.tachiyomi.animesource.model.SEpisode

/**
 * One row of the AniList-anchored episode list (owner ruling,
 * 1.1.9): the list is ANILIST's — its count, numbered 1..N, with
 * AniList's titles/thumbnails — and the selected source's episodes
 * are matched onto it BY NUMBER. An episode the source lacks stays
 * visible ([sourceEpisode] = null, shown as "Not on {source}");
 * episodes a source has beyond AniList's count (or fractional
 * specials like 7.5) appear at the end as that source's extras.
 */
data class AnchoredEpisode(
    val number: Int,
    val anilistTitle: String?,
    val thumbnail: String?,
    val sourceEpisode: SEpisode?,
    val isExtra: Boolean
)

/**
 * Episode search (1.3.0, owner addition for 1000+-episode
 * shows): a numeric query matches the episode NUMBER exactly;
 * any other query matches a case-insensitive substring of the
 * episode's title — AniList's anchored title first, else the
 * source's own episode name. Matches come back in list order;
 * the caller jumps to the first (through the same range-switch
 * + pendingJumpEp path as go-to-episode) and says in plain
 * words how many matched.
 */
fun episodeSearchMatches(query: String, episodes: List<AnchoredEpisode>): List<AnchoredEpisode> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    q.toIntOrNull()?.let { n ->
        return episodes.filter { it.number == n }
    }
    val needle = q.lowercase()
    return episodes.filter { ep ->
        val title = ep.anilistTitle ?: ep.sourceEpisode?.name
        title != null && title.lowercase().contains(needle)
    }
}

/**
 * Build the episode-number → [StreamingEpisode] map from
 * AniList's raw `streamingEpisodes` list (1.8.0 — extracted from
 * DetailsScreen so the mapping itself is gate-testable, and
 * hardened against the shapes that silently emptied it on the
 * owner's box: One Piece showed plain "Episode N" titles and
 * empty thumbnail boxes on episodes AniList does carry).
 *
 * AniList's list is what the streaming sites published, and one
 * episode can appear MORE THAN ONCE in it (the same episode
 * offered by several sites), in airing order, occasionally with
 * a gap. The pre-1.8.0 builder kept the FIRST entry per number
 * outright: when that first entry carried no thumbnail (or no
 * usable title) and a later duplicate carried both, the row
 * lost both — first-wins poisoned the number. This builder
 * MERGES duplicates instead: a later entry fills any field the
 * kept entry lacks, and never overwrites a field already set.
 *
 * Number derivation, in order:
 *  1. the number written in the title ("Episode 57 - The
 *     Immortal Legion" → 57; ":" and dash variants, and a bare
 *     "Episode 57" with no title after it, all parse);
 *  2. the entry's position in the list (idx + 1) — only for an
 *     entry that carries a real title or thumbnail; an entry
 *     carrying NEITHER is skipped outright, because it has
 *     nothing to give the row it would claim, and claiming a
 *     positional number for it could only block a real entry.
 *
 * The title stored is the CLEAN title (the "Episode N - "
 * prefix stripped), or null when the entry had no title beyond
 * the prefix — the rows then fall back to the source's own
 * episode name, exactly as before.
 */
fun buildStreamEpisodeMap(
    streamingEpisodes: List<StreamingEpisode>?
): Map<Int, StreamingEpisode> {
    val out = mutableMapOf<Int, StreamingEpisode>()
    val numRe = Regex("""^Episode\s+(\d+)\s*(?:[-:–—]\s*)?(.*)$""", RegexOption.IGNORE_CASE)
    streamingEpisodes.orEmpty().forEachIndexed { idx, se ->
        val raw = se.title?.trim().orEmpty()
        val hasThumbnail = !se.thumbnail.isNullOrBlank()
        if (raw.isBlank() && !hasThumbnail) return@forEachIndexed
        val match = numRe.matchEntire(raw)
        val num = match?.groupValues?.get(1)?.toIntOrNull() ?: (idx + 1)
        val clean = match?.groupValues?.get(2)?.trim()?.takeIf { it.isNotBlank() }
            ?: raw.takeIf { it.isNotBlank() && !it.equals("Episode $num", ignoreCase = true) }
        val kept = out[num]
        out[num] = if (kept == null) {
            StreamingEpisode(title = clean, thumbnail = se.thumbnail)
        } else {
            // Duplicate entry for a number already mapped (the
            // multi-site shape): fill only what is missing.
            StreamingEpisode(
                title = kept.title ?: clean,
                thumbnail = kept.thumbnail?.takeIf { it.isNotBlank() } ?: se.thumbnail
            )
        }
    }
    return out
}

/**
 * Merge [sourceEps] onto AniList's list. When AniList reports no
 * episode count for the title ([anilistCount] null or <= 0), the
 * selected source's own list is used exactly as it stands — the
 * anchor only exists when AniList has one to give.
 */
/**
 * Season a source episode states, or null when it states
 * none: "S2E3" / "Season 2 Episode 3" / "2x03" in the name,
 * else the same shapes in the URL. Multi-season sources
 * number each season from 1 again, so the number alone is
 * NOT an episode's identity there.
 */
internal fun episodeSeasonOf(ep: SEpisode): Int? {
    val patterns = listOf(
        Regex("""\bs(\d{1,2})\s*e\d{1,4}\b""", RegexOption.IGNORE_CASE),
        Regex("""\bseason\s*(\d{1,2})\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(\d{1,2})x\d{1,3}\b""")
    )
    for (text in listOf(ep.name, ep.url)) {
        for (pattern in patterns) {
            pattern.find(text)?.groupValues?.get(1)?.toIntOrNull()
                ?.takeIf { it in 1..99 }?.let { return it }
        }
    }
    return null
}

/** Title with its season/episode numbering stripped, for
 *  telling same-number episodes of different seasons apart
 *  when neither states a season. */
private fun episodeTitleKey(ep: SEpisode): String = ep.name.lowercase()
    .replace(Regex("""\bs\d{1,2}\s*e\d{1,4}\b"""), " ")
    .replace(Regex("""\bseason\s*\d{1,2}\b"""), " ")
    .replace(Regex("""\b(episode|ep)\s*\d+(\.\d+)?\b"""), " ")
    .replace(Regex("[^a-z0-9]+"), " ")
    .trim()

/**
 * Stated language/type variant of an episode row
 * ("hindi|dub", "english|soft", "" when unstated), read
 * from the name and URL. Part of the dedupe identity: a
 * Hindi-dub row and an English-sub row of the same
 * season+episode are different doors, not duplicates —
 * collapsing them would make one language unreachable.
 */
private fun episodeVariantKey(ep: SEpisode): String {
    val hay = (ep.name + " " + ep.url).lowercase()
    val tokens = hay.split(Regex("[^a-z]+")).toSet()
    val language = listOf(
        "hindi", "english", "telugu", "tamil", "malayalam",
        "kannada", "bengali", "marathi", "punjabi", "urdu",
        "gujarati", "japanese", "korean", "chinese"
    ).firstOrNull { it in tokens } ?: ""
    val type = when {
        Regex("""\bdub(bed)?\b""").containsMatchIn(hay) -> "dub"
        Regex("""\b(h-?sub|hard\s?-?sub)\b""")
            .containsMatchIn(hay) -> "hard"
        Regex("""\b(soft\s?-?sub|sub(bed|s)?)\b""")
            .containsMatchIn(hay) -> "soft"
        else -> ""
    }
    return "$language|$type"
}

/**
 * One row per EPISODE, season-aware (reviewer P1): sources
 * routinely list the same episode twice (multi-server rows,
 * a re-upload beside the original — AnimeNest's duplicate
 * rows) and those duplicates collapse — but a multi-season
 * source numbering every season from 1 must not lose
 * seasons 2+ to a number-only dedupe, and stated
 * language/type variants of one episode are kept apart
 * ([episodeVariantKey]). Identity is number + season when
 * a season is stated; with no season stated, number +
 * stripped title (same title = the duplicate rows,
 * different titles at one number = different seasons'
 * episodes, both kept); a blank title falls back to the
 * URL so unnamed rows at one number collapse only when
 * they are the same link. First appearance wins the
 * position; a later copy only replaces it when it carries
 * a preview thumbnail the kept row lacks (the same
 * fill-missing rule as [buildStreamEpisodeMap]).
 *
 * Applied at the ExtensionBridge.episodes choke point, so
 * every consumer (Details anchor, the source's own episode
 * page, player next/prev, downloads, self-test) sees the
 * deduped list; anchorEpisodes re-applying it is a no-op.
 */
internal fun dedupeEpisodes(sourceEps: List<SEpisode>): List<SEpisode> {
    val byIdentity = linkedMapOf<String, SEpisode>()
    for (ep in sourceEps) {
        val season = episodeSeasonOf(ep)
        val titleKey = episodeTitleKey(ep)
        val variant = episodeVariantKey(ep)
        val key = when {
            season != null ->
                "s$season#${ep.episode_number}#$variant"
            titleKey.isNotBlank() ->
                "t$titleKey#${ep.episode_number}#$variant"
            else -> "u${ep.url}#${ep.episode_number}#$variant"
        }
        val kept = byIdentity[key]
        if (kept == null ||
            (kept.preview_url.isNullOrBlank() &&
                !ep.preview_url.isNullOrBlank())
        ) {
            byIdentity[key] = ep
        }
    }
    return byIdentity.values.toList()
}

fun anchorEpisodes(
    anilistCount: Int?,
    streamEps: Map<Int, StreamingEpisode>,
    sourceEps: List<SEpisode>
): List<AnchoredEpisode> {
    val deduped = dedupeEpisodes(sourceEps)
    if (anilistCount == null || anilistCount <= 0) {
        return deduped.map { ep ->
            val n = ep.episode_number.toInt()
            AnchoredEpisode(
                number = n,
                anilistTitle = streamEps[n]?.title,
                thumbnail = streamEps[n]?.thumbnail ?: ep.preview_url,
                sourceEpisode = ep,
                isExtra = false
            )
        }
    }
    // Whole-number source episodes match AniList's numbering;
    // fractional ones (7.5-style specials) can never be "episode N"
    // on AniList's list, so they ride as extras. When several
    // seasons carry the same number, the main row takes the
    // unstated/first season (AniList's own numbering is the
    // first season's for a per-season source) and every other
    // season's copy rides as an extra — visible, never vanished.
    val whole = deduped.filter { it.episode_number % 1f == 0f }
    val byNumber = whole.groupBy { it.episode_number.toInt() }
    val mainPick = byNumber.mapValues { (_, eps) ->
        eps.minWithOrNull(
            compareBy<SEpisode> { episodeSeasonOf(it) ?: 1 }
                .thenBy { deduped.indexOf(it) }
        )
    }
    val main = (1..anilistCount).map { n ->
        AnchoredEpisode(
            number = n,
            anilistTitle = streamEps[n]?.title,
            thumbnail = streamEps[n]?.thumbnail ?: mainPick[n]?.preview_url,
            sourceEpisode = mainPick[n],
            isExtra = false
        )
    }
    // Only in-range picks are chosen: an out-of-range
    // whole episode (13 when AniList says 12) must
    // ride as an extra, never vanish.
    val chosen = mainPick.entries
        .filter { it.key in 1..anilistCount }
        .mapNotNull { it.value }.toSet()
    val extras = deduped
        .filter { ep -> ep !in chosen }
        .sortedWith(
            compareBy<SEpisode> { episodeSeasonOf(it) ?: 1 }
                .thenBy { it.episode_number }
        )
        .map { ep ->
            AnchoredEpisode(
                number = ep.episode_number.toInt(),
                anilistTitle = null,
                thumbnail = ep.preview_url,
                sourceEpisode = ep,
                isExtra = true
            )
        }
    return main + extras
}

/** Coverage in words for a matched source: "9 of 12 episodes" when
 *  AniList's count anchors the list, else the source's own count. */
fun coverageText(matchedCount: Int, anilistCount: Int?): String =
    if (anilistCount != null && anilistCount > 0) {
        "$matchedCount of $anilistCount episodes"
    } else {
        "$matchedCount episodes"
    }
