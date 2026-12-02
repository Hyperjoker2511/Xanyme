package com.xanyme.app.data

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

// ---- GraphQL wire types ----
data class GraphQlRequest(val query: String, val variables: Map<String, Any?> = emptyMap())
data class GraphQlResponse<T>(val data: T?, val errors: List<Map<String, Any>>? = null)

data class PageWrapper<T>(val Page: PageData<T>? = null)
data class PageData<T>(
    val media: List<T>? = null,
    val pageInfo: PageInfo? = null
)
data class PageInfo(
    val total: Int? = null,
    val currentPage: Int? = null,
    val hasNextPage: Boolean? = null
)

data class MediaWrapper(val Media: Media? = null)

interface AniListService {
    @POST("/")
    suspend fun query(@Body body: GraphQlRequest): GraphQlResponse<PageWrapper<Media>>

    @POST("/")
    suspend fun media(@Body body: GraphQlRequest): GraphQlResponse<MediaWrapper>
}

private const val MEDIA_FIELDS = """
    id title { romaji english native } description
    coverImage { large extraLarge } bannerImage
    averageScore genres episodes duration status format season seasonYear isAdult
    nextAiringEpisode { airingAt episode }
"""

// Details fetches more than the lists: the relations graph for the
// Related tab (1.1.5). Relation nodes carry `type` so manga sources
// can be filtered out of an anime Details screen.
private const val DETAILS_FIELDS = """
    $MEDIA_FIELDS
    relations { edges { relationType node { type $MEDIA_FIELDS } } }
    streamingEpisodes { title thumbnail }
    synonyms
"""

object AniListApi {
    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .apply {
            // DNS-over-HTTPS (1.1.4): AniList lookups resolve through
            // the same swappable resolver as everything else.
            runCatching { eu.kanade.tachiyomi.network.NetworkHelper.get().dns }
                .getOrNull()?.let { dns(it) }
        }
        .build()

    private val service: AniListService = Retrofit.Builder()
        .baseUrl("https://graphql.anilist.co/")
        .client(client)
        .addConverterFactory(GsonConverterFactory.create(gson))
        .build()
        .create(AniListService::class.java)

    private fun pageQuery(sort: String, extra: String = "", perPage: Int = 12): String =
        """query(${'$'}page: Int, ${'$'}perPage: Int) {
            Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo { total currentPage hasNextPage }
                media(type: ANIME, isAdult: false, sort: $sort $extra) { $MEDIA_FIELDS }
            }
        }"""

    suspend fun trending(page: Int = 1, perPage: Int = 12): List<Media> =
        runCatching {
            service.query(GraphQlRequest(pageQuery("TRENDING_DESC"), mapOf("page" to page, "perPage" to perPage)))
                .data?.Page?.media.orEmpty()
        }.getOrDefault(emptyList())

    suspend fun topAiring(page: Int = 1, perPage: Int = 12): List<Media> =
        runCatching {
            service.query(GraphQlRequest(pageQuery("SCORE_DESC", "status: RELEASING"), mapOf("page" to page, "perPage" to perPage)))
                .data?.Page?.media.orEmpty()
        }.getOrDefault(emptyList())

    suspend fun topRated(page: Int = 1, perPage: Int = 12): List<Media> =
        runCatching {
            service.query(GraphQlRequest(pageQuery("SCORE_DESC"), mapOf("page" to page, "perPage" to perPage)))
                .data?.Page?.media.orEmpty()
        }.getOrDefault(emptyList())

    suspend fun popularThisSeason(page: Int = 1, perPage: Int = 12): List<Media> {
        val (season, year) = currentSeason()
        return runCatching {
            service.query(
                GraphQlRequest(
                    pageQuery("POPULARITY_DESC", "season: $season, seasonYear: $year"),
                    mapOf("page" to page, "perPage" to perPage)
                )
            ).data?.Page?.media.orEmpty()
        }.getOrDefault(emptyList())
    }

    suspend fun browse(
        page: Int = 1,
        perPage: Int = 24,
        genre: String? = null,
        format: String? = null,
        status: String? = null,
        season: String? = null,
        seasonYear: Int? = null,
        sort: String = "TRENDING_DESC"
    ): Pair<List<Media>, Boolean> {
        val extra = buildString {
            if (genre != null) append("genre: \"$genre\", ")
            if (format != null) append("format: $format, ")
            if (status != null) append("status: $status, ")
            if (season != null) append("season: $season, ")
            if (seasonYear != null) append("seasonYear: $seasonYear, ")
        }
        return runCatching {
            val res = service.query(
                GraphQlRequest(pageQuery(sort, extra, perPage), mapOf("page" to page, "perPage" to perPage))
            )
            val data = res.data?.Page
            (data?.media.orEmpty()) to (data?.pageInfo?.hasNextPage == true)
        }.getOrDefault(emptyList<Media>() to false)
    }

    suspend fun search(query: String, page: Int = 1, perPage: Int = 24): Pair<List<Media>, Boolean> {
        val q = """query(${'$'}page: Int, ${'$'}perPage: Int, ${'$'}search: String) {
            Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo { total currentPage hasNextPage }
                media(type: ANIME, isAdult: false, search: ${'$'}search, sort: SEARCH_MATCH) { $MEDIA_FIELDS }
            }
        }"""
        return runCatching {
            val res = service.query(
                GraphQlRequest(q, mapOf("page" to page, "perPage" to perPage, "search" to query))
            )
            val data = res.data?.Page
            (data?.media.orEmpty()) to (data?.pageInfo?.hasNextPage == true)
        }.getOrDefault(emptyList<Media>() to false)
    }

    suspend fun mediaById(id: Int): Media? {
        val q = """query(${'$'}id: Int) {
            Media(id: ${'$'}id, type: ANIME) { $DETAILS_FIELDS }
        }"""
        return runCatching {
            service.media(GraphQlRequest(q, mapOf("id" to id))).data?.Media
        }.getOrNull()
    }

    /** Current anime season + year, from the calendar. */
    fun currentSeason(): Pair<String, Int> {
        val cal = java.util.Calendar.getInstance()
        val month = cal.get(java.util.Calendar.MONTH) // 0-based
        val year = cal.get(java.util.Calendar.YEAR)
        val season = when (month) {
            0, 1, 2 -> "WINTER"
            3, 4, 5 -> "SPRING"
            6, 7, 8 -> "SUMMER"
            else -> "FALL"
        }
        return season to year
    }
}
