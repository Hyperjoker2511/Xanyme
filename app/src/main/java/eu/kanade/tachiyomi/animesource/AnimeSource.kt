package eu.kanade.tachiyomi.animesource

import eu.kanade.tachiyomi.animesource.model.AnimeRelation
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SAnimeEpisodeUpdate
import eu.kanade.tachiyomi.animesource.model.SAnimeSeasonUpdate
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import keiyoushi.annotation.AnikkuOnly
import keiyoushi.annotation.AnimiruOnly

/** Host-side copy of the extension API's base source interface. */
interface AnimeSource {

    /** ID for the source. Must be unique. */
    val id: Long

    /** Name of the source. */
    val name: String

    suspend fun getAnimeDetails(anime: SAnime): SAnime

    suspend fun getEpisodeList(anime: SAnime): List<SEpisode>

    suspend fun getSeasonList(anime: SAnime): List<SAnime>

    suspend fun getHosterList(episode: SEpisode): List<Hoster>

    suspend fun getVideoList(hoster: Hoster): List<Video>

    @AnimiruOnly
    suspend fun getAnimeEpisodeUpdate(
        anime: SAnime,
        episodes: List<SEpisode>,
        fetchDetails: Boolean,
        fetchEpisodes: Boolean,
    ): SAnimeEpisodeUpdate = throw UnsupportedOperationException()

    @AnimiruOnly
    suspend fun getAnimeSeasonUpdate(
        anime: SAnime,
        seasons: List<SAnime>,
        fetchDetails: Boolean,
        fetchSeasons: Boolean,
    ): SAnimeSeasonUpdate = throw UnsupportedOperationException()

    @AnimiruOnly
    val supportsRelatedAnime: Boolean get() = false

    @AnimiruOnly
    suspend fun getRelatedAnimeList(anime: SAnime): List<AnimeRelation> = emptyList()

    @AnikkuOnly
    suspend fun getRelatedAnimeList(
        anime: SAnime,
        exceptionHandler: (Throwable) -> Unit,
        pushResults: suspend (relatedAnime: Pair<String, List<SAnime>>, completed: Boolean) -> Unit,
    ) {
        throw UnsupportedOperationException()
    }
}
