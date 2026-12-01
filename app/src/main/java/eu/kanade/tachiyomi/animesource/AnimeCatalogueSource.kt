package eu.kanade.tachiyomi.animesource

import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.SAnime
import keiyoushi.annotation.AnikkuOnly

/** Host-side copy of the extension API's catalogue source interface. */
interface AnimeCatalogueSource : AnimeSource {

    /** An ISO 639-1 compliant language code (two letters in lower case). */
    val lang: String

    /** Whether the source has support for latest updates. */
    val supportsLatest: Boolean

    suspend fun getPopularAnime(page: Int): AnimesPage

    suspend fun getSearchAnime(page: Int, query: String, filters: AnimeFilterList): AnimesPage

    suspend fun getLatestUpdates(page: Int): AnimesPage

    fun getFilterList(): AnimeFilterList

    @AnikkuOnly
    val supportsRelatedAnimes: Boolean get() = false

    @AnikkuOnly
    val disableRelatedAnimesBySearch: Boolean get() = false

    @AnikkuOnly
    val disableRelatedAnimes: Boolean get() = false

    @AnikkuOnly
    suspend fun fetchRelatedAnimeList(anime: SAnime): List<SAnime> = throw UnsupportedOperationException("Unsupported!")
}
