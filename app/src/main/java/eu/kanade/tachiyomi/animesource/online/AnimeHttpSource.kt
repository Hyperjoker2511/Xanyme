package eu.kanade.tachiyomi.animesource.online

import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.HttpServer
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.ThumbnailInfo
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import keiyoushi.annotation.AnikkuOnly
import keiyoushi.annotation.AnimiruOnly
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.security.MessageDigest

/**
 * Host-side REAL implementation of the extension API's HTTP source base.
 * Extensions compiled against the stub API link against this class at
 * runtime (parent-first classloading). It provides the network client,
 * headers, source id, and the default request/parse flows, the same way
 * Aniyomi's own AnimeHttpSource does.
 */
@Suppress("unused", "unused_parameter")
abstract class AnimeHttpSource : AnimeCatalogueSource {

    protected val network: NetworkHelper = NetworkHelper.get()

    abstract val baseUrl: String

    @AnimiruOnly
    open fun getHomeUrl(): String = baseUrl

    open val versionId: Int = 1

    override val id: Long by lazy { generateId(name, lang, versionId) }

    val headers: Headers by lazy { headersBuilder().build() }

    open val client: OkHttpClient by lazy { network.client }

    protected fun generateId(name: String, lang: String, versionId: Int): Long {
        val key = "${name.lowercase()}/$lang/$versionId"
        val md5 = MessageDigest.getInstance("MD5").digest(key.toByteArray())
        // First 8 bytes (64 bits) of the MD5, sign bit cleared.
        var id = 0L
        for (i in 0 until 8) {
            id = (id shl 8) or (md5[i].toLong() and 0xFF)
        }
        return id and Long.MAX_VALUE
    }

    protected open fun headersBuilder(): Headers.Builder = Headers.Builder()
        .add("User-Agent", network.defaultUserAgentProvider())

    override fun toString(): String = name

    // ---- Catalogue (request/parse pairs; extensions override these) ----

    override suspend fun getPopularAnime(page: Int): AnimesPage {
        return client.newCall(popularAnimeRequest(page)).awaitSuccess().use { popularAnimeParse(it) }
    }

    protected abstract fun popularAnimeRequest(page: Int): Request

    protected abstract fun popularAnimeParse(response: Response): AnimesPage

    override suspend fun getSearchAnime(page: Int, query: String, filters: AnimeFilterList): AnimesPage {
        return client.newCall(searchAnimeRequest(page, query, filters)).awaitSuccess().use { searchAnimeParse(it) }
    }

    protected abstract fun searchAnimeRequest(page: Int, query: String, filters: AnimeFilterList): Request

    protected abstract fun searchAnimeParse(response: Response): AnimesPage

    override suspend fun getLatestUpdates(page: Int): AnimesPage {
        return client.newCall(latestUpdatesRequest(page)).awaitSuccess().use { latestUpdatesParse(it) }
    }

    protected abstract fun latestUpdatesRequest(page: Int): Request

    protected abstract fun latestUpdatesParse(response: Response): AnimesPage

    // ---- Details ----

    override suspend fun getAnimeDetails(anime: SAnime): SAnime {
        return client.newCall(animeDetailsRequest(anime)).awaitSuccess().use { animeDetailsParse(it) }
    }

    open fun animeDetailsRequest(anime: SAnime): Request {
        return Request.Builder().url(getAnimeUrl(anime)).headers(headers).build()
    }

    protected abstract fun animeDetailsParse(response: Response): SAnime

    @AnikkuOnly
    override val supportsRelatedAnimes: Boolean get() = true

    @AnikkuOnly
    override suspend fun fetchRelatedAnimeList(anime: SAnime): List<SAnime> = emptyList()

    @AnikkuOnly
    protected open fun relatedAnimeListRequest(anime: SAnime): Request {
        return Request.Builder().url(getAnimeUrl(anime)).headers(headers).build()
    }

    @AnikkuOnly
    protected open fun relatedAnimeListParse(response: Response): List<SAnime> = emptyList()

    // ---- Episodes ----

    override suspend fun getEpisodeList(anime: SAnime): List<SEpisode> {
        return client.newCall(episodeListRequest(anime)).awaitSuccess().use { episodeListParse(it) }
    }

    protected open fun episodeListRequest(anime: SAnime): Request {
        return Request.Builder().url(getAnimeUrl(anime)).headers(headers).build()
    }

    protected abstract fun episodeListParse(response: Response): List<SEpisode>

    // ---- Seasons ----

    override suspend fun getSeasonList(anime: SAnime): List<SAnime> {
        return client.newCall(seasonListRequest(anime)).awaitSuccess().use { seasonListParse(it) }
    }

    protected open fun seasonListRequest(anime: SAnime): Request {
        return Request.Builder().url(getAnimeUrl(anime)).headers(headers).build()
    }

    protected abstract fun seasonListParse(response: Response): List<SAnime>

    // ---- Hosters / Videos ----

    override suspend fun getHosterList(episode: SEpisode): List<Hoster> {
        return client.newCall(hosterListRequest(episode)).awaitSuccess().use { hosterListParse(it) }
    }

    protected open fun hosterListRequest(episode: SEpisode): Request {
        return Request.Builder().url(getEpisodeUrl(episode)).headers(headers).build()
    }

    protected abstract fun hosterListParse(response: Response): List<Hoster>

    override suspend fun getVideoList(hoster: Hoster): List<Video> {
        return client.newCall(videoListRequest(hoster)).awaitSuccess().use { videoListParse(it, hoster) }
    }

    protected open fun videoListRequest(hoster: Hoster): Request {
        return Request.Builder().url(hoster.hosterUrl).headers(headers).build()
    }

    protected open fun videoListParse(response: Response, hoster: Hoster): List<Video> = emptyList()

    /**
     * The single-response video list parse from the upstream API
     * (used by [ParsedAnimeHttpSource] and by sources compiled
     * against it). It was missing here — the host carried only the
     * hoster-based form above — so a Parsed source's override had
     * nothing to override.
     */
    protected open fun videoListParse(response: Response): List<Video> = emptyList()

    open suspend fun resolveVideo(video: Video): Video? = video

    @AnimiruOnly
    open suspend fun getVideoThumbnails(video: Video): ThumbnailInfo? = null

    @AnimiruOnly
    open suspend fun getImageTile(url: String): android.graphics.Bitmap? = null

    @AnimiruOnly
    open fun createHttpServer(): HttpServer? = null

    open fun List<Hoster>.sortHosters(): List<Hoster> = this

    protected open fun List<Video>.sortVideos(): List<Video> = this

    @Deprecated("Use resolveVideo instead")
    open suspend fun getVideoUrl(video: Video): String = video.videoUrl

    @Deprecated("Use resolveVideo instead")
    protected open fun videoUrlRequest(video: Video): Request {
        return Request.Builder().url(video.videoUrl).headers(headers).build()
    }

    @Deprecated("Use resolveVideo instead")
    protected open fun videoUrlParse(response: Response): String = ""

    // ---- URL helpers ----

    fun SEpisode.setUrlWithoutDomain(url: String) {
        this.url = getUrlWithoutDomain(url)
    }

    fun SAnime.setUrlWithoutDomain(url: String) {
        this.url = getUrlWithoutDomain(url)
    }

    private fun getUrlWithoutDomain(orig: String): String {
        return try {
            val uri = java.net.URI(orig)
            val path = uri.rawPath ?: orig
            val query = uri.rawQuery?.let { "?$it" } ?: ""
            val frag = uri.rawFragment?.let { "#$it" } ?: ""
            path + query + frag
        } catch (_: Exception) {
            orig
        }
    }

    open fun getAnimeUrl(anime: SAnime): String {
        return if (anime.url.startsWith("http")) anime.url else baseUrl + anime.url
    }

    open fun getEpisodeUrl(episode: SEpisode): String {
        return if (episode.url.startsWith("http")) episode.url else baseUrl + episode.url
    }

    open fun prepareNewEpisode(episode: SEpisode, anime: SAnime) {}

    override fun getFilterList(): AnimeFilterList = AnimeFilterList(emptyList())
}
