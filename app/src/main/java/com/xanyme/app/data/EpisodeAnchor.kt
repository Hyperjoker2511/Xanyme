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
fun anchorEpisodes(
    anilistCount: Int?,
    streamEps: Map<Int, StreamingEpisode>,
    sourceEps: List<SEpisode>
): List<AnchoredEpisode> {
    if (anilistCount == null || anilistCount <= 0) {
        return sourceEps.map { ep ->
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
    // on AniList's list, so they ride as extras.
    val whole = sourceEps.filter { it.episode_number % 1f == 0f }
    val byNumber = whole.associateBy { it.episode_number.toInt() }
    val main = (1..anilistCount).map { n ->
        AnchoredEpisode(
            number = n,
            anilistTitle = streamEps[n]?.title,
            thumbnail = streamEps[n]?.thumbnail ?: byNumber[n]?.preview_url,
            sourceEpisode = byNumber[n],
            isExtra = false
        )
    }
    val extras = sourceEps
        .filter { ep ->
            val n = ep.episode_number
            n % 1f != 0f || n.toInt() !in 1..anilistCount
        }
        .sortedBy { it.episode_number }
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
