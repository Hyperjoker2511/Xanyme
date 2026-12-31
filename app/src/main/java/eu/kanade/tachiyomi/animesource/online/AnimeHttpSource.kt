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
import eu.kanade.tachiyomi.network.normalizeUrlForHttp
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

    // Row 333: source-scoped client so this source's
    // domain profile (and only its) rewrites requests.
    open val client: OkHttpClient by lazy {
        network.scopedSourceClient(id)
    }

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
        val parsed = client.newCall(animeDetailsRequest(anime)).awaitSuccess().use { animeDetailsParse(it) }
        // A details parse builds a FRESH SAnime and fills the
        // descriptive fields; many sources (123Anime among them)
        // never set its url. The parsed show IS the show the caller
        // asked about, so a blank url inherits the request's.
        // Without this, the next call in the chain builds its
        // request from an empty url: 123Anime's episode request
        // became ".../ajax/film/sv?id=" and the site answered a
        // real HTTP 500 — the only road that broke was the one
        // that fetches episodes from the DETAILS result (the
        // source-opened title page; traced 2026-12-02 from the
        // published extension + a live replay of both requests).
        if (parsed.url.isBlank()) parsed.url = anime.url
        return parsed
    }

    open fun animeDetailsRequest(anime: SAnime): Request {
        return Request.Builder().url(httpUrlOrRaw(getAnimeUrl(anime))).headers(headers).build()
    }

    protected abstract fun animeDetailsParse(response: Response): SAnime

    @AnikkuOnly
    override val supportsRelatedAnimes: Boolean get() = true

    @AnikkuOnly
    override suspend fun fetchRelatedAnimeList(anime: SAnime): List<SAnime> = emptyList()

    @AnikkuOnly
    protected open fun relatedAnimeListRequest(anime: SAnime): Request {
        return Request.Builder().url(httpUrlOrRaw(getAnimeUrl(anime))).headers(headers).build()
    }

    @AnikkuOnly
    protected open fun relatedAnimeListParse(response: Response): List<SAnime> = emptyList()

    // ---- Episodes ----

    override suspend fun getEpisodeList(anime: SAnime): List<SEpisode> {
        return client.newCall(episodeListRequest(anime)).awaitSuccess().use { episodeListParse(it) }
    }

    protected open fun episodeListRequest(anime: SAnime): Request {
        return Request.Builder().url(httpUrlOrRaw(getAnimeUrl(anime))).headers(headers).build()
    }

    protected abstract fun episodeListParse(response: Response): List<SEpisode>

    // ---- Seasons ----

    override suspend fun getSeasonList(anime: SAnime): List<SAnime> {
        return client.newCall(seasonListRequest(anime)).awaitSuccess().use { seasonListParse(it) }
    }

    protected open fun seasonListRequest(anime: SAnime): Request {
        return Request.Builder().url(httpUrlOrRaw(getAnimeUrl(anime))).headers(headers).build()
    }

    protected abstract fun seasonListParse(response: Response): List<SAnime>

    // ---- Hosters / Videos ----

    override suspend fun getHosterList(episode: SEpisode): List<Hoster> {
        return client.newCall(hosterListRequest(episode)).awaitSuccess().use { hosterListParse(it) }
    }

    protected open fun hosterListRequest(episode: SEpisode): Request {
        return Request.Builder().url(httpUrlOrRaw(getEpisodeUrl(episode))).headers(headers).build()
    }

    protected abstract fun hosterListParse(response: Response): List<Hoster>

    override suspend fun getVideoList(hoster: Hoster): List<Video> {
        // A hoster that already CARRIES its videos is the answer,
        // not a fetch. Old-style sources (the ParsedAnimeHttpSource
        // shape) hand the host exactly one such hoster, built by
        // Hoster.toHosterList: hosterUrl EMPTY by design, the videos
        // riding in the object. This method used to ignore the
        // carried list and build a request from the empty URL —
        // OkHttp throws "Expected URL scheme 'http' or 'https' but
        // no scheme was found for " and the whole episode dies.
        // That is the 123Anime failure the owner photographed on
        // 1.1.6 and again on 1.1.7 (traced 2026-12-01 from the
        // published extension's own bytecode: its getHosterList
        // shim wraps its episode-style video fetch into
        // toHosterList, and the fetch this method then attempted
        // was the throw — the 1.1.7 sanitizer never saw the path
        // because no host String helper is involved).
        hoster.videoList?.let { return it }
        return client.newCall(videoListRequest(hoster)).awaitSuccess().use { videoListParse(it, hoster) }
    }

    protected open fun videoListRequest(hoster: Hoster): Request {
        return Request.Builder().url(httpUrlOrRaw(hoster.hosterUrl)).headers(headers).build()
    }

    protected open fun videoListParse(response: Response, hoster: Hoster): List<Video> =
        // Parsed dispatch (row 184): a ParsedAnimeHttpSource
        // overrides the SINGLE-response form below, never
        // this hoster form. Defaulting this to emptyList()
        // meant such a source fetched the hoster page, threw
        // the response away, and returned no videos — every
        // episode "No playable videos came back". Delegating
        // here is the upstream shape: sources overriding
        // this form still win, Parsed sources now parse.
        videoListParse(response)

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

    // Step 2 host doors: the extension's own ordering is
    // honoured (it was defined but never called). Adding
    // host methods does not change the extension binary
    // shape extensions link against.
    fun sortedHosters(hosters: List<Hoster>): List<Hoster> =
        with(this) { hosters.sortHosters() }

    fun sortedVideos(videos: List<Video>): List<Video> =
        with(this) { videos.sortVideos() }

    @Deprecated("Use resolveVideo instead")
    open suspend fun getVideoUrl(video: Video): String {
        if (video.videoUrl.isNotBlank()) return video.videoUrl
        // Same Parsed dispatch: a source that leaves
        // videoUrl blank and implements videoUrlParse
        // expects the fetch+parse road, not "" back.
        return client.newCall(videoUrlRequest(video))
            .awaitSuccess().use { videoUrlParse(it) }
    }

    @Deprecated("Use resolveVideo instead")
    protected open fun videoUrlRequest(video: Video): Request {
        return Request.Builder().url(httpUrlOrRaw(video.videoUrl)).headers(headers).build()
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

    /**
     * The URL a host request builder uses for a source-supplied
     * string: normalized against this source's [baseUrl] with the
     * shared sanitizer (1.1.7). Absolute URLs pass through
     * byte-identical, so well-formed sources feel nothing. Every
     * raw Request.Builder().url(...) default in this class routes
     * through here since 1.1.8: the builders the sanitizer missed
     * in 1.1.7 were exactly the ones that kept 123Anime broken.
     *
     * Never throws, for any stable shape: an opaque hoster id
     * (slug|ep|type|provider) resolves as an encoded relative
     * path under the base, and a shape with no address at all
     * (blank / placeholder / blob:uuid / other scheme) falls
     * back to the source base itself — the default fetch then
     * answers with the home page and parses to no videos,
     * naming that hoster empty instead of killing the walk
     * with a throw. Extensions overriding the fetch with
     * their own opaque-id handling never reach this door.
     */
    protected fun httpUrlOrRaw(raw: String): String =
        normalizeUrlForHttp(raw, baseUrl)
            ?: normalizeUrlForHttp(baseUrl)
            ?: "https://localhost/"

    open fun getAnimeUrl(anime: SAnime): String =
        // Normalized vs base (1.23.16): bare-host /
        // protocol-relative / relative shapes all land
        // correctly; concatenation mangled them.
        normalizeUrlForHttp(anime.url, baseUrl) ?: anime.url

    open fun getEpisodeUrl(episode: SEpisode): String =
        normalizeUrlForHttp(episode.url, baseUrl)
            ?: episode.url

    open fun prepareNewEpisode(episode: SEpisode, anime: SAnime) {}

    override fun getFilterList(): AnimeFilterList = AnimeFilterList(emptyList())
}
