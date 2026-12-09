package com.xanyme.app.data

import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import java.util.UUID

/**
 * A fully-resolved playback request: the chosen source, its own show
 * object, and its episode list (in the order the UI presented them,
 * ascending by episode number). Play uses this directly — the player
 * never re-searches from scratch (plan Step 1).
 */
data class PlaybackRequest(
    val source: AnimeCatalogueSource,
    val anime: SAnime,
    val episodes: List<SEpisode>,
    /** AniList/library id when known (real AniList id, or a synthetic
     *  negative id for source-only shows added to the library). */
    val mediaId: Int? = null,
    val title: String = "",
    val coverUrl: String? = null,
)

/** Token-keyed in-memory hand-off for [PlaybackRequest]s (they hold
 *  live source objects, so they cannot ride in navigation routes). */
object PlaybackStore {
    private val map = LinkedHashMap<String, PlaybackRequest>()

    @Synchronized
    fun put(req: PlaybackRequest): String {
        val token = UUID.randomUUID().toString()
        map[token] = req
        while (map.size > 8) map.remove(map.keys.first())
        return token
    }

    @Synchronized
    fun get(token: String): PlaybackRequest? = map[token]
}

/**
 * One downloaded episode on this device (1.16.0, Downloads): the
 * local file to play and any subtitle files saved beside it.
 */
data class LocalEpisode(
    val number: Int,
    val title: String,
    val path: String,
    val subtitlePaths: List<String> = emptyList()
)

/**
 * A fully-local playback request (1.16.0, Downloads): play these
 * downloaded episodes from disk — no source, no resolution. The
 * AniList [mediaId] is always present (downloads only exist for
 * AniList-keyed shows), so progress / watched marking in the
 * player works exactly as it does for a streamed episode.
 */
data class LocalPlaybackRequest(
    val mediaId: Int,
    val title: String,
    val coverUrl: String?,
    val episodes: List<LocalEpisode>,
    val startIndex: Int
)

/** Token-keyed in-memory hand-off for [LocalPlaybackRequest]s,
 *  same shape as [PlaybackStore]: the Downloads screen puts a
 *  request, the player route ("playerlocal/{token}") takes it. */
object LocalPlaybackStore {
    private val map = LinkedHashMap<String, LocalPlaybackRequest>()

    @Synchronized
    fun put(req: LocalPlaybackRequest): String {
        val token = UUID.randomUUID().toString()
        map[token] = req
        while (map.size > 8) map.remove(map.keys.first())
        return token
    }

    @Synchronized
    fun get(token: String): LocalPlaybackRequest? = map[token]
}

/** A show opened on the source road (plan Step 1c): the source plus
 *  its own SAnime, handed to the source-details screen by token. */
data class SourceShowEntry(
    val source: AnimeCatalogueSource,
    val anime: SAnime,
)

object SourceShowStore {
    private val map = LinkedHashMap<String, SourceShowEntry>()

    @Synchronized
    fun put(source: AnimeCatalogueSource, anime: SAnime): String {
        val token = UUID.randomUUID().toString()
        map[token] = SourceShowEntry(source, anime)
        while (map.size > 16) map.remove(map.keys.first())
        return token
    }

    @Synchronized
    fun get(token: String): SourceShowEntry? = map[token]
}
