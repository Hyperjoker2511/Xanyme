package com.xanyme.app.data

/**
 * Details instant shell (1.22.73 diagnosis fix): the tapped
 * card already carries the hero — poster, banner, title,
 * score, genres, episodes, synopsis — but the route is
 * ID-only (process-death safe), so that [Media] used to be
 * thrown away and Details painted a black spinner until
 * one heavy AniList request returned. Tap sites now stash
 * the tapped [Media] here BEFORE navigating; Details
 * paints it at frame 0 in the exact shipped geometry and
 * the full DETAILS payload refreshes in place behind it.
 *
 * Rules that keep the shell honest:
 *  - A partial seed NEVER runs source matching (synonyms
 *    are missing, so matching could conclude a false
 *    NoMatch) and never overwrites a full payload.
 *  - A poorer stub (a Library row's title/cover) never
 *    downgrades a richer partial already stashed.
 *  - Bounded LRU (~24 shows): a browsing session's recent
 *    taps stay warm, memory stays flat on a 2 GB box.
 */

/** How long Details waits for the full payload before the
 *  shell stays up with a plain Retry banner instead of a
 *  spinner (diagnosis: ~12–15 s UI timeout). */
const val DETAILS_SHELL_TIMEOUT_MS = 14_000L

/** True when [media] carries the DETAILS payload (relations
 *  / synonyms / recommendations / tags / streaming
 *  episodes — fields only the details query asks for). A
 *  list/card [Media] has all of them null. */
fun isFullDetailsMedia(media: Media): Boolean =
    media.relations != null || media.synonyms != null ||
        media.recommendations != null || media.tags != null ||
        media.streamingEpisodes != null

/** How much paintable detail a [Media] carries. Only used
 *  to stop a poorer stub downgrading a richer seed. */
internal fun detailsMediaRichness(media: Media): Int {
    var score = 0
    if (isFullDetailsMedia(media)) score += 100
    if (!media.description.isNullOrBlank()) score += 4
    if (!media.bannerImage.isNullOrBlank()) score += 2
    if (!media.genres.isNullOrEmpty()) score += 2
    if (media.coverUrl() != null) score += 2
    if (media.title != null) score += 1
    if (media.averageScore != null) score += 1
    if (media.episodes != null) score += 1
    if (media.status != null) score += 1
    if (media.format != null) score += 1
    if (media.seasonYear != null) score += 1
    if (media.duration != null) score += 1
    if (media.nextAiringEpisode != null) score += 1
    return score
}

object DetailsPartialSeedCache {
    const val MAX_ENTRIES = 24

    // Access-ordered LinkedHashMap = the LRU. Every access
    // is synchronized on the map itself: tap sites write on
    // the main thread, Details reads on composition, and a
    // full-payload landing writes from a coroutine.
    private val entries =
        object : LinkedHashMap<Int, Media>(32, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<Int, Media>?
            ): Boolean = size > MAX_ENTRIES
        }

    /** Stash the tapped (or freshly fetched full) [media].
     *  A partial never overwrites a full payload, and a
     *  poorer stub never downgrades a richer seed; an
     *  equally rich or richer copy replaces (fresher). */
    fun put(media: Media) {
        if (media.id <= 0) return
        synchronized(entries) {
            val existing = entries[media.id]
            if (existing != null &&
                detailsMediaRichness(existing) >
                detailsMediaRichness(media)
            ) {
                // Keep the richer copy; the get above has
                // already refreshed its LRU place.
                return
            }
            entries[media.id] = media
        }
    }

    fun get(mediaId: Int): Media? =
        synchronized(entries) { entries[mediaId] }

    /** Test-only reset (the cache is process state). */
    internal fun clear() {
        synchronized(entries) { entries.clear() }
    }

    internal fun size(): Int =
        synchronized(entries) { entries.size }
}

/** Why the full payload did not land, in the words the
 *  inline Retry banner speaks. Plain, never a spinner,
 *  never a raw exception. */
enum class DetailsLoadFailure {
    TIMEOUT,
    RATE_LIMITED,
    FAILED
}

fun detailsShellBannerText(failure: DetailsLoadFailure): String =
    when (failure) {
        DetailsLoadFailure.TIMEOUT ->
            "Full details are taking too long. " +
                "You can keep looking — or try again."
        DetailsLoadFailure.RATE_LIMITED ->
            "AniList is busy right now (too many requests). " +
                "Wait a little, then try again."
        DetailsLoadFailure.FAILED ->
            "Couldn't load the full details yet. " +
                "Check the connection and try again."
    }

/**
 * One season/sequel chip for the Overview tab (KuroX
 * pattern): a PREQUEL / SEQUEL relation the viewer can
 * tap straight into that season's Details, without
 * hunting through the Related tab.
 */
data class DetailsSeasonChip(
    val media: Media,
    val relationType: String,
    val label: String
)

/**
 * Season chips from the relations graph: ANIME prequels
 * and sequels only (side stories / spin-offs stay in
 * Related), de-duplicated, prequels first then sequels,
 * each in year order. The label names the relation and
 * the season's own title — AniList gives no reliable
 * season NUMBER, so none is invented.
 */
fun detailsSeasonChips(media: Media): List<DetailsSeasonChip> {
    val seen = HashSet<Int>()
    val seasons = media.relations?.edges.orEmpty().mapNotNull { edge ->
        val node = edge.node ?: return@mapNotNull null
        val type = edge.relationType?.uppercase()
        if (type != "PREQUEL" && type != "SEQUEL") {
            return@mapNotNull null
        }
        if (node.id <= 0 || node.id == media.id ||
            node.type != "ANIME" || !seen.add(node.id)
        ) {
            return@mapNotNull null
        }
        type to node
    }
    fun yearKey(node: Media): Int =
        node.startDate?.year ?: node.seasonYear ?: Int.MAX_VALUE
    val ordered =
        seasons.filter { it.first == "PREQUEL" }
            .sortedWith(compareBy({ yearKey(it.second) }, { it.second.id })) +
            seasons.filter { it.first == "SEQUEL" }
                .sortedWith(compareBy({ yearKey(it.second) }, { it.second.id }))
    return ordered.map { (type, node) ->
        val relation = if (type == "PREQUEL") "Prequel" else "Sequel"
        val year = node.startDate?.year ?: node.seasonYear
        DetailsSeasonChip(
            media = node,
            relationType = type,
            label = if (year != null) {
                "$relation · ${node.titleText()} ($year)"
            } else {
                "$relation · ${node.titleText()}"
            }
        )
    }
}

/** Phone Episodes header (1.23.4): episodes paint from
 *  the AniList/cache spine at once; while source
 *  matching is still running in the background the
 *  header says so plainly — it must never claim "no
 *  installed source has this anime" before every
 *  source has answered (the owner's video showed that
 *  claim seconds before the episodes became playable). */
fun phoneDetailsEpisodesHeader(
    selectedCoverage: String?,
    anchoredCount: Int,
    noSourcesInstalled: Boolean,
    fullLoaded: Boolean,
    anyChecking: Boolean
): String = when {
    selectedCoverage != null ->
        "Episodes  \u2022  $selectedCoverage"
    noSourcesInstalled ->
        "Episodes  \u2022  $anchoredCount from AniList " +
            "\u2014 install a source to watch"
    !fullLoaded || anyChecking ->
        "Episodes  \u2022  $anchoredCount \u2014 checking sources\u2026"
    else ->
        "Episodes  \u2022  $anchoredCount from AniList " +
            "\u2014 no installed source has this anime"
}

/** True while Details must not claim no source has the
 *  show: full payload still landing, or any source
 *  still checking. */
fun detailsSourcesStillChecking(
    fullLoaded: Boolean,
    anyChecking: Boolean
): Boolean = !fullLoaded || anyChecking

/** Phone unavailable-row line (1.23.4): while matching
 *  runs the row is waiting, not missing. */
fun phoneEpisodeUnavailableLabel(
    sourceName: String?,
    stillChecking: Boolean
): String = when {
    stillChecking -> "Checking sources\u2026"
    sourceName != null -> "Not on $sourceName"
    else -> "Not on any installed source"
}
