package keiyoushi.source.model

import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode

/** Result of a source's fetchAnimeUpdate: the updated anime + its episodes. */
data class SAnimeUpdate(
    val anime: SAnime,
    val episodes: List<SEpisode> = emptyList(),
)

data class SAnimeSeasonUpdate(
    val anime: SAnime,
    val seasons: List<SAnime> = emptyList(),
)

data class Related(
    val name: String,
    val animes: List<SAnime>,
)

data class VideoThumbnails(
    val tiles: List<VideoThumbnailTile> = emptyList(),
    val imageUrls: List<String> = emptyList(),
    val headers: okhttp3.Headers? = null,
)

data class VideoThumbnailTile(
    val imageIndex: Int,
    val timeMs: Long,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)
