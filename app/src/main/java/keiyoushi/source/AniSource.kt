@file:Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")

package keiyoushi.source

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimeRelation
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.FetchType
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SAnimeEpisodeUpdate
import eu.kanade.tachiyomi.animesource.model.SAnimeSeasonUpdate
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.ThumbnailInfo
import eu.kanade.tachiyomi.animesource.model.Video
import keiyoushi.annotation.AnikkuOnly
import keiyoushi.annotation.AnimiruOnly
import keiyoushi.network.get
import keiyoushi.source.model.Related
import keiyoushi.source.model.SAnimeSeasonUpdate as KeiSeasonUpdate
import keiyoushi.source.model.SAnimeUpdate
import keiyoushi.source.model.VideoThumbnails
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Host-side lib-16 source base. New extensions extend this class and
 * implement the `fetch*` methods; the request/parse helpers are final.
 * The Animiru local stream proxy is supported through
 * [createHttpServer] (inherited open from [AniSourceBase]):
 * placeholder URLs are rewritten to the started server at
 * video resolution; plain HTTP video URLs pass through.
 */
abstract class AniSource : AniSourceBase() {

    final override val client: OkHttpClient by lazy { network.scopedSourceClient(id) }

    internal override fun servesStreams(): Boolean = false

    abstract override suspend fun getPopularAnime(page: Int): AnimesPage

    override suspend fun getLatestUpdates(page: Int): AnimesPage = throw UnsupportedOperationException()

    abstract override suspend fun getSearchAnime(page: Int, query: String, filters: AnimeFilterList): AnimesPage

    /** Only fetch what is requested: Xanyme asks for details and episodes separately. */
    protected abstract suspend fun fetchAnimeUpdate(
        anime: SAnime,
        episodes: List<SEpisode>,
        fetchDetails: Boolean,
        fetchEpisodes: Boolean,
    ): SAnimeUpdate

    /** [fetchAnimeUpdate] for anime with [FetchType.Seasons]. */
    protected open suspend fun fetchAnimeSeasonUpdate(
        anime: SAnime,
        seasons: List<SAnime>,
        fetchDetails: Boolean,
        fetchSeasons: Boolean,
    ): KeiSeasonUpdate = throw UnsupportedOperationException()

    final override suspend fun getAnimeDetails(anime: SAnime): SAnime {
        val updated = if (anime.fetch_type == FetchType.Seasons) {
            fetchAnimeSeasonUpdate(anime, emptyList(), fetchDetails = true, fetchSeasons = false).anime
        } else {
            fetchAnimeUpdate(anime, emptyList(), fetchDetails = true, fetchEpisodes = false).anime
        }
        if (updated.url.isBlank()) updated.url = anime.url
        return updated.apply { initialized = true }
    }

    final override suspend fun getEpisodeList(anime: SAnime): List<SEpisode> =
        fetchAnimeUpdate(anime, emptyList(), fetchDetails = false, fetchEpisodes = true).episodes

    final override suspend fun getSeasonList(anime: SAnime): List<SAnime> =
        fetchAnimeSeasonUpdate(anime, emptyList(), fetchDetails = false, fetchSeasons = true).seasons

    final override suspend fun getAnimeEpisodeUpdate(
        anime: SAnime,
        episodes: List<SEpisode>,
        fetchDetails: Boolean,
        fetchEpisodes: Boolean,
    ): SAnimeEpisodeUpdate {
        val update = fetchAnimeUpdate(anime, episodes, fetchDetails, fetchEpisodes)
        if (fetchDetails) update.anime.initialized = true
        return SAnimeEpisodeUpdate(update.anime, update.episodes)
    }

    final override suspend fun getAnimeSeasonUpdate(
        anime: SAnime,
        seasons: List<SAnime>,
        fetchDetails: Boolean,
        fetchSeasons: Boolean,
    ): SAnimeSeasonUpdate {
        val update = fetchAnimeSeasonUpdate(anime, seasons, fetchDetails, fetchSeasons)
        if (fetchDetails) update.anime.initialized = true
        return SAnimeSeasonUpdate(update.anime, update.seasons)
    }

    override fun getAnimeUrl(anime: SAnime): String = absolute(anime.url)

    override fun getEpisodeUrl(episode: SEpisode): String = absolute(episode.url)

    private fun absolute(url: String) =
        if (url.startsWith("http://") || url.startsWith("https://")) url else baseUrl + url

    protected open val hasRelatedAnime: Boolean = false

    protected open val relatedAnimeBySearch: Boolean = false

    protected open suspend fun fetchRelatedAnime(anime: SAnime): List<Related> = emptyList()

    final override val supportsRelatedAnime: Boolean get() = hasRelatedAnime

    final override suspend fun getRelatedAnimeList(anime: SAnime): List<AnimeRelation> =
        fetchRelatedAnime(anime).map { AnimeRelation(it.name, it.animes) }

    final override val supportsRelatedAnimes: Boolean get() = hasRelatedAnime

    final override val disableRelatedAnimesBySearch: Boolean get() = !relatedAnimeBySearch

    final override val disableRelatedAnimes: Boolean get() = false

    final override suspend fun fetchRelatedAnimeList(anime: SAnime): List<SAnime> =
        fetchRelatedAnime(anime).flatMap { it.animes }

    protected abstract suspend fun fetchHosterList(episode: SEpisode): List<Hoster>

    protected open suspend fun fetchVideoList(hoster: Hoster): List<Video> = throw UnsupportedOperationException()

    protected open suspend fun fetchResolvedVideo(video: Video): Video? = video

    final override suspend fun getHosterList(episode: SEpisode): List<Hoster> = fetchHosterList(episode)

    final override suspend fun getVideoList(hoster: Hoster): List<Video> =
        hoster.videoList ?: fetchVideoList(hoster)

    final override suspend fun resolveVideo(video: Video): Video? = fetchResolvedVideo(video)

    protected open suspend fun fetchVideoThumbnails(video: Video): VideoThumbnails? = null

    final override suspend fun getVideoThumbnails(video: Video): ThumbnailInfo? {
        val thumbnails = fetchVideoThumbnails(video) ?: return null
        return ThumbnailInfo(
            tileInfo = thumbnails.tiles.map {
                eu.kanade.tachiyomi.animesource.model.TileInfo(
                    it.imageIndex, it.timeMs, it.x, it.y, it.width, it.height,
                )
            },
            imageTileUrls = thumbnails.imageUrls,
        )
    }

    final override suspend fun getImageTile(url: String): Bitmap? {
        return client.get(url, headers).use { res ->
            val stream = res.body?.byteStream() ?: return@use null
            BitmapFactory.decodeStream(stream)
        }
    }

    protected open val homePageUrl: String get() = baseUrl

    final override fun getHomeUrl(): String = homePageUrl

    final override fun popularAnimeRequest(page: Int): Request = throw UnsupportedOperationException()
    final override fun popularAnimeParse(response: Response): AnimesPage = throw UnsupportedOperationException()
    final override fun latestUpdatesRequest(page: Int): Request = throw UnsupportedOperationException()
    final override fun latestUpdatesParse(response: Response): AnimesPage = throw UnsupportedOperationException()
    final override fun searchAnimeRequest(page: Int, query: String, filters: AnimeFilterList): Request = throw UnsupportedOperationException()
    final override fun searchAnimeParse(response: Response): AnimesPage = throw UnsupportedOperationException()
    final override fun animeDetailsRequest(anime: SAnime): Request = throw UnsupportedOperationException()
    final override fun animeDetailsParse(response: Response): SAnime = throw UnsupportedOperationException()
    final override fun relatedAnimeListRequest(anime: SAnime): Request = throw UnsupportedOperationException()
    final override fun relatedAnimeListParse(response: Response): List<SAnime> = throw UnsupportedOperationException()
    final override fun episodeListRequest(anime: SAnime): Request = throw UnsupportedOperationException()
    final override fun episodeListParse(response: Response): List<SEpisode> = throw UnsupportedOperationException()
    final override fun seasonListRequest(anime: SAnime): Request = throw UnsupportedOperationException()
    final override fun seasonListParse(response: Response): List<SAnime> = throw UnsupportedOperationException()
    final override fun hosterListRequest(episode: SEpisode): Request = throw UnsupportedOperationException()
    final override fun hosterListParse(response: Response): List<Hoster> = throw UnsupportedOperationException()
    final override fun videoListRequest(hoster: Hoster): Request = throw UnsupportedOperationException()
    final override fun videoListParse(response: Response, hoster: Hoster): List<Video> = throw UnsupportedOperationException()
    final override suspend fun getVideoUrl(video: Video): String = throw UnsupportedOperationException()
    final override fun videoUrlRequest(video: Video): Request = throw UnsupportedOperationException()
    final override fun videoUrlParse(response: Response): String = throw UnsupportedOperationException()
}
