package com.xanyme.app

import androidx.test.core.app.ApplicationProvider
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.plainUserReason
import com.xanyme.app.data.userReason
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Replay proof for the source-opened title page failure (owner's
 * photo of 1.2.0: a show opened FROM 123Anime's own page showed
 * its synopsis, then "HttpException: HTTP error 500" where the
 * episodes belong — while the same source played fine from Home).
 *
 * Traced 2026-12-02 from the CURRENT published 123Anime extension
 * (aniyomi-en.onetwothreeanime-v14.5.apk, decompiled) plus a live
 * replay of its requests:
 *  - the extension's animeDetailsParse builds a FRESH SAnime and
 *    sets title / thumbnail / genre / status / description — it
 *    never sets url, and SAnimeImpl's url defaults to "";
 *  - its episodeListRequest is
 *    GET baseUrl + "/ajax/film/sv?id=" + anime.url.removePrefix("/anime/");
 *  - the host's getAnimeDetails returned the parse result
 *    verbatim, so SourceDetailsScreen — the ONLY details→episodes
 *    chain in the app — fetched episodes for url "" and the
 *    request became ".../ajax/film/sv?id=";
 *  - replayed live from the sandbox: id= → HTTP 500 (0 bytes);
 *    id=mato-seihei-no-slave → HTTP 200 with the episodes markup.
 *    awaitSuccess() turns the site's real 500 into the host's
 *    HttpException(500);
 *  - the screen rendered it through Throwable.userReason(), whose
 *    old body was "$className: $message" — the photographed text
 *    is that function's character-exact output.
 *
 * These tests pin the fixed contracts:
 *  1. details→episodes keeps the show's url, so the episode
 *     request carries the real id and the chain completes;
 *  2. an HttpException renders as plain words — never its class
 *     name — through BOTH reason helpers;
 *  3. no failure renders its exception class name, known or not.
 *
 * On the pre-fix tree, test 1 throws HttpException(500) (the
 * owner's exact failure) and tests 2–3 fail on the class name.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class SourceDetailsContractTest {

    /**
     * A minimal source in the published 123Anime shape: details
     * parse returns a fresh, url-less SAnime; the episode request
     * derives its id from the anime's url. The HTTP layer is an
     * interceptor replaying the site's real answers (recorded
     * 2026-12-02): an empty id earns a 500; the real slug earns
     * the episodes payload.
     */
    private class Fake123AnimeSource : AnimeHttpSource() {
        override val name: String = "123Anime"
        override val lang: String = "en"
        override val supportsLatest: Boolean = true
        override val baseUrl: String = "https://123animehub.cc"

        val requestedUrls = mutableListOf<String>()

        override val client: OkHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val url = request.url
                requestedUrls += url.toString()
                val isAjax = url.encodedPath.startsWith("/ajax/film/sv")
                val id = url.queryParameter("id").orEmpty()
                val code: Int
                val body: String
                val mediaType: String
                when {
                    isAjax && id.isBlank() -> {
                        // The site's genuine answer to the
                        // malformed request (live replay: HTTP
                        // 500, zero bytes).
                        code = 500
                        body = ""
                        mediaType = "text/html"
                    }
                    isAjax -> {
                        code = 200
                        body = EPISODES_JSON
                        mediaType = "application/json"
                    }
                    else -> {
                        code = 200
                        body = "<html><body>anime page</body></html>"
                        mediaType = "text/html"
                    }
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 200) "OK" else "Server Error")
                    .body(body.toResponseBody(mediaType.toMediaType()))
                    .build()
            }
            .build()

        override fun animeDetailsRequest(anime: SAnime): Request =
            Request.Builder().url(baseUrl + anime.url).headers(headers).build()

        // The extension's parse shape: a FRESH SAnime, descriptive
        // fields only — url is never set.
        override fun animeDetailsParse(response: Response): SAnime =
            SAnime.create().apply {
                title = "Mato Seihei no Slave"
                genre = "Action, Fantasy"
                description = "As his school days draw to an end..."
            }

        override fun episodeListRequest(anime: SAnime): Request =
            Request.Builder()
                .url(baseUrl + "/ajax/film/sv?id=" + anime.url.removePrefix("/anime/"))
                .headers(headers)
                .build()

        override fun episodeListParse(response: Response): List<SEpisode> {
            val text = response.body?.string().orEmpty()
            // The real extension parses the JSON envelope first and
            // works on the DECODED html — regexing the raw body
            // would meet backslash-escaped quotes (data-id=\")
            // and match nothing.
            val html = runCatching { org.json.JSONObject(text).optString("html") }
                .getOrDefault("")
                .ifBlank { text }
            return Regex("""data-id="([^"]+)"""").findAll(html).map { m ->
                val dataId = m.groupValues[1]
                SEpisode.create().apply {
                    url = dataId
                    name = "Episode " + dataId.substringAfterLast('/')
                    episode_number = dataId.substringAfterLast('/').toFloatOrNull() ?: 0f
                }
            }.toList()
        }

        override fun popularAnimeRequest(page: Int): Request = error("not used")
        override fun popularAnimeParse(response: Response): AnimesPage = error("not used")
        override fun searchAnimeRequest(page: Int, query: String, filters: AnimeFilterList): Request =
            error("not used")
        override fun searchAnimeParse(response: Response): AnimesPage = error("not used")
        override fun latestUpdatesRequest(page: Int): Request = error("not used")
        override fun latestUpdatesParse(response: Response): AnimesPage = error("not used")
        override fun seasonListParse(response: Response): List<SAnime> = error("not used")
        override fun hosterListParse(response: Response): List<Hoster> = error("not used")

        companion object {
            // The site's real payload shape (live capture,
            // 2026-12-02, trimmed to three episode entries): a
            // JSON object whose "html" carries
            // ul.episodes.range li a[data-id="<slug>/<n>"].
            private val EPISODES_JSON =
                """{"html":"<ul class=\"episodes range\" data-range-id=\"0\">""" +
                    """<li> <a data-id=\"mato-seihei-no-slave/1\" href=\"/anime/mato-seihei-no-slave/episode/1\">1</a> </li>""" +
                    """<li> <a data-id=\"mato-seihei-no-slave/2\" href=\"/anime/mato-seihei-no-slave/episode/2\">2</a> </li>""" +
                    """<li> <a data-id=\"mato-seihei-no-slave/3\" href=\"/anime/mato-seihei-no-slave/episode/3\">3</a> </li>""" +
                    """</ul>"}"""
        }
    }

    @Before
    fun setUp() {
        NetworkHelper.init(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun detailsThenEpisodes_keepsTheShowsUrl() = runBlocking {
        val source = Fake123AnimeSource()
        // The listing-shaped show, as SourceBrowse hands it over.
        val listing = SAnime.create().apply {
            url = "/anime/mato-seihei-no-slave"
            title = "Mato Seihei no Slave"
        }
        val detailed = ExtensionBridge.details(source, listing)
        assertEquals("Mato Seihei no Slave", detailed.title)
        assertEquals("/anime/mato-seihei-no-slave", detailed.url)

        val episodes = ExtensionBridge.episodes(source, detailed)
        assertEquals(3, episodes.size)
        assertTrue(
            source.requestedUrls.any { it.endsWith("/ajax/film/sv?id=mato-seihei-no-slave") }
        )
    }

    @Test
    fun httpException_rendersPlainWords_neverTheClassName() {
        val t = HttpException(500)
        assertEquals("The site itself had a problem (HTTP 500)", t.plainUserReason())
        assertEquals("The site itself had a problem (HTTP 500)", t.userReason())
        assertFalse(t.userReason().contains("HttpException"))
    }

    @Test
    fun wrappedHttpException_rendersPlainWords() {
        val t = RuntimeException("episodes failed", HttpException(404))
        assertEquals("The site said this is gone (HTTP 404)", t.userReason())
    }

    @Test
    fun unknownFailures_neverRenderClassNames() {
        val withMessage = IllegalStateException("totally unexpected state")
        assertEquals("totally unexpected state", withMessage.userReason())
        assertFalse(withMessage.userReason().contains("IllegalStateException"))

        val noMessage = Exception()
        assertEquals("Something went wrong while loading this", noMessage.userReason())
        assertFalse(noMessage.userReason().contains("Exception"))
    }
}
