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
