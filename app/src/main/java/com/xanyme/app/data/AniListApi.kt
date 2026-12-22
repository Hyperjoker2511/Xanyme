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

// ---- Airing schedule wire types (1.7.0) ----
// The Page of an airing query carries `airingSchedules`, not
// `media`, so it needs its own wrapper pair; PageInfo is shared.
data class AiringPageWrapper(val Page: AiringPageData? = null)
data class AiringPageData(
    val airingSchedules: List<AiringScheduleEntry>? = null,
    val pageInfo: PageInfo? = null
)

/**
 * One scheduled airing: when (epoch seconds), which episode, and
 * the show it belongs to. The media is the app's ordinary [Media],
 * so a schedule entry opens the ordinary Details screen.
 */
data class AiringScheduleEntry(
    val airingAt: Long? = null,
    val episode: Int? = null,
    val media: Media? = null
)

// ---- Recommendation wire types (1.17.0) ----
// The Page of a recommendations query carries `recommendations`,
// not `media`, so it needs its own wrapper pair; PageInfo is shared.
data class RecommendationEntry(
    val mediaRecommendation: Media? = null
)
data class RecommendationPageData(
    val recommendations: List<RecommendationEntry>? = null,
    val pageInfo: PageInfo? = null
)
data class RecommendationPageWrapper(val Page: RecommendationPageData? = null)

interface AniListService {
    @POST("/")
    suspend fun query(@Body body: GraphQlRequest): GraphQlResponse<PageWrapper<Media>>

    @POST("/")
    suspend fun media(@Body body: GraphQlRequest): GraphQlResponse<MediaWrapper>

    @POST("/")
    suspend fun airing(@Body body: GraphQlRequest): GraphQlResponse<AiringPageWrapper>

    @POST("/")
    suspend fun recommendations(@Body body: GraphQlRequest): GraphQlResponse<RecommendationPageWrapper>

    @POST("/")
    suspend fun raw(@Body body: GraphQlRequest):
        GraphQlResponse<com.google.gson.JsonObject>
}

private const val MEDIA_FIELDS = """
    id idMal title { romaji english native } description
    coverImage { large extraLarge color } bannerImage
    averageScore genres episodes duration status format season seasonYear isAdult
    nextAiringEpisode { airingAt episode }
    trailer { id site }
"""

// Details fetches more than the lists: the relations graph for the
// Related tab (1.1.5). Relation nodes carry `type` so manga sources
// can be filtered out of an anime Details screen.
// 1.17.7 adds: the tags row, the info set (aired dates, source
// material, rankings) and this anime's own recommendations. The
// recommendations connection is queried with `nodes` — the
// `edges { node }` shape is rejected by AniList for this
// connection (verified against live-probed clients); `sort` is
// the scalar RATING_DESC, as on the Page-level query below.
private const val DETAILS_FIELDS = """
    $MEDIA_FIELDS
    relations { edges { relationType node { type $MEDIA_FIELDS } } }
    streamingEpisodes { title thumbnail }
    synonyms
    tags { name rank isGeneralSpoiler isMediaSpoiler }
    startDate { year month day } endDate { year month day }
    source
    rankings { rank type season year allTime }
    recommendations(perPage: 25, sort: RATING_DESC) { nodes { rating mediaRecommendation { $MEDIA_FIELDS } } }
"""

object AniListApi {
    /**
     * Hide adult titles (Patch F2, on by default — the
     * shipped rule): the GraphQL argument that excludes
     * adult media, or nothing when the owner turned the
     * row off. Applies to AniList lists/search here;
     * recommendations filter client-side in Details;
     * installed sources are the viewer's own and are
     * never filtered by this row.
     */
    internal fun adultArgument(): String =
        if (com.xanyme.app.ui.theme.AppearanceStore.hideAdult) {
            "isAdult: false, "
        } else {
            ""
        }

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
                media(type: ANIME, ${adultArgument()}sort: $sort $extra) { $MEDIA_FIELDS }
            }
        }"""

    /** Outcome-honest page: null = FAILED (network, HTTP,
     *  GraphQL errors, missing data); empty = AniList
     *  answered with no rows. Home rows use this so an
     *  empty row is never reported as a failure and a
     *  failure is never hidden as empty (fresh review). */
    private suspend fun pageDetailed(
        sort: String, extra: String = "", page: Int = 1, perPage: Int = 12
    ): List<Media>? = runCatching {
        AniListRateGate.shared.acquire()
        val res = service.query(
            GraphQlRequest(
                pageQuery(sort, extra),
                mapOf("page" to page, "perPage" to perPage)
            )
        )
        if (!res.errors.isNullOrEmpty()) null
        else res.data?.Page?.media
    }.onFailure { notePublicFailure(it) }.getOrNull()

    suspend fun trendingDetailed(page: Int = 1, perPage: Int = 12): List<Media>? =
        pageDetailed("TRENDING_DESC", page = page, perPage = perPage)

    suspend fun trending(page: Int = 1, perPage: Int = 12): List<Media> =
        trendingDetailed(page, perPage).orEmpty()

    suspend fun topAiringDetailed(page: Int = 1, perPage: Int = 12): List<Media>? =
        pageDetailed("SCORE_DESC", "status: RELEASING", page, perPage)

    suspend fun topAiring(page: Int = 1, perPage: Int = 12): List<Media> =
        topAiringDetailed(page, perPage).orEmpty()

    suspend fun topRated(page: Int = 1, perPage: Int = 12): List<Media> =
        runCatching {
            AniListRateGate.shared.acquire()
            service.query(GraphQlRequest(pageQuery("SCORE_DESC"), mapOf("page" to page, "perPage" to perPage)))
                .data?.Page?.media.orEmpty()
        }.getOrDefault(emptyList())

    suspend fun popularThisSeasonDetailed(page: Int = 1, perPage: Int = 12): List<Media>? {
        val (season, year) = currentSeason()
        return pageDetailed(
            "POPULARITY_DESC", "season: $season, seasonYear: $year", page, perPage
        )
    }

    suspend fun popularThisSeason(page: Int = 1, perPage: Int = 12): List<Media> =
        popularThisSeasonDetailed(page, perPage).orEmpty()

    suspend fun upcomingDetailed(page: Int = 1, perPage: Int = 12): List<Media>? {
        val (season, year) = currentSeason()
        val (nextSeason, nextYear) = when (season) {
            "WINTER" -> "SPRING" to year
            "SPRING" -> "SUMMER" to year
            "SUMMER" -> "FALL" to year
            else -> "WINTER" to year + 1
        }
        return pageDetailed(
            "POPULARITY_DESC",
            "season: $nextSeason, seasonYear: $nextYear, status: NOT_YET_RELEASED",
            page, perPage
        )
    }

    suspend fun upcoming(page: Int = 1, perPage: Int = 12): List<Media> =
        upcomingDetailed(page, perPage).orEmpty()

    suspend fun byGenreDetailed(genre: String, page: Int = 1, perPage: Int = 12): List<Media>? =
        pageDetailed(
            "POPULARITY_DESC", "genre: \"$genre\"", page, perPage
        )

    suspend fun byGenre(genre: String, page: Int = 1, perPage: Int = 12): List<Media> =
        byGenreDetailed(genre, page, perPage).orEmpty()

    suspend fun recommendationsDetailed(perPage: Int = 12): List<Media>? {
        val q = """query(${'$'}page: Int, ${'$'}perPage: Int) {
            Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo { total currentPage hasNextPage }
                recommendations(sort: RATING_DESC) { mediaRecommendation { $MEDIA_FIELDS } }
            }
        }"""
        return runCatching {
            AniListRateGate.shared.acquire()
            val res = service.recommendations(
                GraphQlRequest(q, mapOf("page" to 1, "perPage" to perPage))
            )
            if (!res.errors.isNullOrEmpty()) null
            else res.data?.Page?.recommendations
                ?.mapNotNull { it.mediaRecommendation }
                ?.distinctBy { it.id }
                ?.take(perPage)
        }.onFailure { notePublicFailure(it) }.getOrNull()
    }

    suspend fun recommendations(perPage: Int = 12): List<Media> =
        recommendationsDetailed(perPage).orEmpty()

    /**
     * ALL Home rows in ONE GraphQL request (1.22.10 speed):
     * aliases run server-side in parallel and cost ONE
     * rate-gate token, replacing 11 spaced requests
     * (2.1 s apart = 23 s before the last row could even
     * start — the owner's "trending last, next never
     * loads"). Fields carry description/duration/trailer
     * (fresh review: omitting them killed the hero
     * Trailer button and meta). Per-row honest: a failed
     * alias lands in [HomeRowsResult.failed] only, other
     * rows still publish; an EMPTY alias is empty, not a
     * failure. Null = whole request failed; caller falls
     * back to the bounded staged load.
     * Keys: trending/airing/season/upcoming/recommend/
     * genre:<name>.
     */
    data class HomeRowsResult(
        val rows: Map<String, List<Media>>,
        val failed: Set<String>
    )

    suspend fun homeRows(
        genres: List<String>,
        // Row keys the viewer left visible (hero needs
        // trending+airing). Null = every row, as before.
        // Hidden rows are not queried at all.
        wanted: Set<String>? = null,
        // Patch B split load: the deferred rows (upcoming /
        // recommend / genres) paint poster cards only — no
        // hero description, banner, trailer or duration.
        // Lean fields shrink that second answer so the
        // primaries (hero) paint first and alone.
        leanFields: Boolean = false
    ): HomeRowsResult? {
        fun want(key: String) = wanted == null || key in wanted
        if (wanted != null && wanted.isEmpty()) {
            return HomeRowsResult(emptyMap(), emptySet())
        }
        val (season, year) = currentSeason()
        val (nextSeason, nextYear) = when (season) {
            "WINTER" -> "SPRING" to year
            "SPRING" -> "SUMMER" to year
            "SUMMER" -> "FALL" to year
            else -> "WINTER" to year + 1
        }
        val fields = if (leanFields) {
            """
            id idMal title { romaji english native }
            coverImage { large extraLarge color }
            averageScore genres episodes status format
            season seasonYear isAdult
            """
        } else {
            """
            id idMal title { romaji english native } description
            coverImage { large extraLarge color } bannerImage
            averageScore genres episodes duration status format
            season seasonYear isAdult
            nextAiringEpisode { airingAt episode }
            trailer { id site }
            """
        }
        fun page(alias: String, args: String) =
            "$alias: Page(page: 1, perPage: 12) { media(type: ANIME, ${adultArgument()}$args) { $fields } }"
        val genrePages = genres.mapIndexedNotNull { i, g ->
            if (want("genre:$g")) {
                page("g$i", "genre: \"$g\", sort: POPULARITY_DESC")
            } else null
        }.joinToString("\n")
        val recommendPage = if (want("recommend")) {
            """recommend: Page(page: 1, perPage: 12) {
                    recommendations(sort: RATING_DESC) {
                        mediaRecommendation { $fields }
                    }
                }"""
        } else ""
        val q = """
            query {
                ${if (want("trending")) page("trending", "sort: TRENDING_DESC") else ""}
                ${if (want("airing")) page("airing", "status: RELEASING, sort: SCORE_DESC") else ""}
                ${if (want("season")) page("season", "season: $season, seasonYear: $year, sort: POPULARITY_DESC") else ""}
                ${if (want("upcoming")) page("upcoming", "season: $nextSeason, seasonYear: $nextYear, status: NOT_YET_RELEASED, sort: POPULARITY_DESC") else ""}
                $recommendPage
                $genrePages
            }
        """
        return runCatching {
            AniListRateGate.shared.acquire()
            val response = service.raw(GraphQlRequest(q))
            val data = response.data ?: return@runCatching null
            // Aliases named by GraphQL error paths failed;
            // aliases absent from data failed too. Present
            // aliases publish even when others failed.
            val errorAliases = response.errors.orEmpty().mapNotNull { err ->
                (err["path"] as? List<*>)?.firstOrNull()?.toString()
            }.toSet()
            val aliasToKey = mutableMapOf<String, String>()
            listOf("trending", "airing", "season", "upcoming", "recommend")
                .filter { want(it) }
                .forEach { aliasToKey[it] = it }
            genres.forEachIndexed { i, g ->
                if (want("genre:$g")) aliasToKey["g$i"] = "genre:$g"
            }
            val rows = mutableMapOf<String, List<Media>>()
            val failed = mutableSetOf<String>()
            for ((alias, key) in aliasToKey) {
                val node = data.get(alias)
                val listField = if (alias == "recommend") {
                    "recommendations"
                } else {
                    "media"
                }
                val arr = if (node != null && node.isJsonObject) {
                    node.asJsonObject.getAsJsonArray(listField)
                } else {
                    null
                }
                if (alias in errorAliases || arr == null) {
                    failed += key
                    rows[key] = emptyList()
                } else if (alias == "recommend") {
                    rows[key] = arr.mapNotNull { el ->
                        runCatching {
                            gson.fromJson(
                                el.asJsonObject.get("mediaRecommendation"),
                                Media::class.java
                            )
                        }.getOrNull()
                    }.distinctBy { it.id }.take(12)
                } else {
                    rows[key] = arr.mapNotNull {
                        runCatching {
                            gson.fromJson(it, Media::class.java)
                        }.getOrNull()
                    }
                }
            }
            // Every alias failed = whole-request failure;
            // caller runs the bounded staged fallback.
            if (failed.size == aliasToKey.size) null
            else HomeRowsResult(rows, failed)
        }.onFailure { notePublicFailure(it) }.getOrNull()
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
            AniListRateGate.shared.acquire()
            val res = service.query(
                GraphQlRequest(pageQuery(sort, extra, perPage), mapOf("page" to page, "perPage" to perPage))
            )
            val data = res.data?.Page
            (data?.media.orEmpty()) to (data?.pageInfo?.hasNextPage == true)
        }.getOrDefault(emptyList<Media>() to false)
    }

    /**
     * The outcome-honest search (1.17.11, audit D6): null
     * means the search FAILED (AniList unreachable) - the
     * plain [search] below folds that into an empty list,
     * which the Search screen then rendered as "No results -
     * check your spelling" for what was really a connection
     * failure. Callers that render an empty state use this
     * variant and say which of the two it was.
     */
    suspend fun searchDetailed(query: String, page: Int = 1, perPage: Int = 24): Pair<List<Media>, Boolean>? {
        val q = """query(${'$'}page: Int, ${'$'}perPage: Int, ${'$'}search: String) {
            Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo { total currentPage hasNextPage }
                media(type: ANIME, ${adultArgument()}search: ${'$'}search, sort: SEARCH_MATCH) { $MEDIA_FIELDS }
            }
        }"""
        return runCatching {
            AniListRateGate.shared.acquire()
            val res = service.query(
                GraphQlRequest(q, mapOf("page" to page, "perPage" to perPage, "search" to query))
            )
            val data = res.data?.Page
            (data?.media.orEmpty()) to (data?.pageInfo?.hasNextPage == true)
        }.getOrNull()
    }

    suspend fun search(query: String, page: Int = 1, perPage: Int = 24): Pair<List<Media>, Boolean> =
        searchDetailed(query, page, perPage) ?: (emptyList<Media>() to false)

    /**
     * Title-batched poster lookup: ONE aliased
     * GraphQL request for up to 25 titles, through
     * the shared rate gate — a 200-result provider
     * search enriches in a handful of requests,
     * never one per row. Each alias is a
     * `Page(perPage: 5)` search (see
     * [seanimePosterBatchQuery]): a title AniList
     * has no hit for answers an empty list, NEVER
     * the HTTP 404 a bare Media alias returned —
     * one obscure title used to throw away the
     * whole chunk and every card stayed
     * blank. Result aligns with [titles]: each
     * entry is that title's candidate list (up to
     * ten, each a name set to cover URL; empty =
     * AniList answered, no candidates), or null
     * when that alias was NOT answered (GraphQL
     * error on it / missing from the reply) —
     * unknown, never cached as "no poster". Null
     * overall = the request itself failed, or was
     * deferred by [maxGateWaitMs]. Exact-name
     * acceptance is the caller's check.
     *
     * [maxGateWaitMs]: when the rate gate's wait
     * alone exceeds this, return null WITHOUT
     * joining the queue — the first-screen poster
     * chunk must not silently spend its whole
     * search budget waiting inside the gate and
     * then time out; the caller defers the chunk
     * to background and search returns at once.
     */
    suspend fun postersByTitles(
        titles: List<String>,
        maxGateWaitMs: Long? = null,
        // Retry search words aligned with [titles]
        // (Patch 3): base title without season/
        // format facts, so the exact entry can
        // surface. Acceptance stays the caller's
        // exact check against the full title.
        searchWords: List<String>? = null
    ): List<List<Pair<List<String>, String>>?>? {
        val wanted = titles.take(25)
        if (wanted.isEmpty()) return emptyList()
        if (maxGateWaitMs != null &&
            AniListRateGate.shared.peekWaitMs() >
            maxGateWaitMs
        ) {
            return null
        }
        // Cancellation must propagate (reviewer): the
        // caller's first-screenful timeout relies on
        // it; runCatching would swallow it and the
        // chunk would never join the background walk.
        return try {
            AniListRateGate.shared.acquire()
            val variables = wanted.mapIndexed { i, t ->
                "s$i" to seanimePosterSearchTitle(
                    searchWords?.getOrNull(i) ?: t
                ) as Any?
            }.toMap()
            val response = service.raw(
                GraphQlRequest(
                    seanimePosterBatchQuery(wanted.size),
                    variables
                )
            )
            posterCandidatesOf(wanted.size, response)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            notePublicFailure(t)
            // Partial data riding an HTTP error (the
            // old Media-alias 404 shape) still answers
            // the aliases AniList did resolve: salvage
            // them instead of losing the whole chunk.
            // Aliases named in the errors stay
            // unanswered (null), never cached.
            val salvaged = (t as? retrofit2.HttpException)
                ?.let { http ->
                    runCatching {
                        val body = http.response()
                            ?.errorBody()?.string()
                            ?: return@runCatching null
                        val type = object :
                            com.google.gson.reflect.TypeToken<
                                GraphQlResponse<
                                    com.google.gson.JsonObject
                                >
                            >() {}.type
                        val parsed: GraphQlResponse<
                            com.google.gson.JsonObject
                        > = gson.fromJson(body, type)
                        posterCandidatesOf(wanted.size, parsed)
                    }.getOrNull()
                }
            salvaged
        }
    }

    /** Per-alias candidate lists from a poster-batch
     *  reply, aligned by alias index. An alias in
     *  the GraphQL errors, absent from data, or
     *  without a media list is UNANSWERED (null);
     *  a present empty list is an answered "no
     *  candidates". Null overall when the reply
     *  carries no data at all. */
    private fun posterCandidatesOf(
        count: Int,
        response: GraphQlResponse<com.google.gson.JsonObject>
    ): List<List<Pair<List<String>, String>>?>? {
        val data = response.data ?: return null
        val errorAliases = response.errors.orEmpty()
            .mapNotNull { err ->
                (err["path"] as? List<*>)
                    ?.firstOrNull()?.toString()
            }.toSet()
        return (0 until count).map { i ->
            val alias = "a$i"
            if (alias in errorAliases) {
                return@map null
            }
            val node = data.get(alias)
            val arr = if (node != null &&
                node.isJsonObject
            ) {
                node.asJsonObject
                    .getAsJsonArray("media")
            } else {
                null
            } ?: return@map null
            arr.take(5).mapNotNull { el ->
                val media = runCatching {
                    gson.fromJson(el, Media::class.java)
                }.getOrNull()
                val cover = media?.coverUrl()
                if (media == null ||
                    cover.isNullOrBlank()
                ) {
                    null
                } else {
                    (listOfNotNull(
                        media.title?.english,
                        media.title?.romaji,
                        media.title?.native
                    ) + media.synonyms.orEmpty()) to cover
                }
            }
        }
    }

    /**
     * Latest AIRED episode count per show, for the Library's
     * "NEW" badge (1.3.0, C2). One batched query per chunk of 50
     * ids — no per-show fetch storm. A show missing from the map
     * is UNKNOWN (AniList unreachable, or its airing data
     * incomplete): absence of a badge must never claim "no new
     * episodes" as fact, so unknown shows are simply absent.
     */
    suspend fun latestAiredByIds(ids: List<Int>): Map<Int, Int> {
        val wanted = ids.filter { it > 0 }.distinct()
        if (wanted.isEmpty()) return emptyMap()
        val out = mutableMapOf<Int, Int>()
        for (chunk in wanted.chunked(50)) {
            val q = """query(${'$'}page: Int, ${'$'}perPage: Int, ${'$'}ids: [Int]) {
                Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                    media(id_in: ${'$'}ids, type: ANIME) {
                        id status episodes nextAiringEpisode { episode }
                    }
                }
            }"""
            val res = runCatching {
                AniListRateGate.shared.acquire()
                service.query(
                    GraphQlRequest(q, mapOf("page" to 1, "perPage" to 50, "ids" to chunk))
                )
            }.getOrNull()
            for (m in res?.data?.Page?.media.orEmpty()) {
                latestAiredCount(m.status, m.episodes, m.nextAiringEpisode?.episode)
                    ?.let { out[m.id] = it }
            }
        }
        return out
    }

    // The schedule page needs only the identity/art slice of a
    // show, not the full list payload — a week of airings is
    // hundreds of entries and the box's link is shared with the
    // video itself.
    private const val AIRING_MEDIA_FIELDS = """
        id idMal title { romaji english native }
        coverImage { large extraLarge color } bannerImage
        episodes status
        nextAiringEpisode { airingAt episode }
    """

    private const val AIRING_QUERY = """
        query(${'$'}page: Int, ${'$'}perPage: Int, ${'$'}start: Int, ${'$'}end: Int) {
            Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo { total currentPage hasNextPage }
                airingSchedules(
                    airingAt_greater: ${'$'}start,
                    airingAt_lesser: ${'$'}end,
                    sort: TIME
                ) { airingAt episode media { $AIRING_MEDIA_FIELDS } }
            }
        }
    """

    /** Hard stop on schedule pagination: 20 pages × 50 = 1,000
     *  airings is far past any real week; beyond it something is
     *  wrong upstream and the page is better served by an error
     *  than by an endless fetch. */
    private const val AIRING_MAX_PAGES = 20

    /**
     * Every airing in [startEpochSec, endEpochSec), oldest first,
     * for the Airing Schedule page (1.7.0). Follows pagination to
     * the cap above.
     *
     * Returns null when the schedule could not be loaded at all —
     * the page shows its plain-words error and a retry — versus an
     * empty list, which is a true "nothing airing" answer. The
     * distinction is the same one [latestAiredByIds] draws for the
     * NEW badge: unknown must never read as "none".
     */
    suspend fun airingSchedule(startEpochSec: Long, endEpochSec: Long): List<AiringScheduleEntry>? {
        val out = mutableListOf<AiringScheduleEntry>()
        var page = 1
        while (page <= AIRING_MAX_PAGES) {
            val res = runCatching {
                AniListRateGate.shared.acquire()
                service.airing(
                    GraphQlRequest(
                        AIRING_QUERY,
                        mapOf(
                            "page" to page,
                            "perPage" to 50,
                            "start" to startEpochSec.toInt(),
                            "end" to endEpochSec.toInt()
                        )
                    )
                )
            }.getOrNull() ?: return null
            val data = res.data?.Page ?: return null
            out += data.airingSchedules.orEmpty()
            if (data.pageInfo?.hasNextPage != true) return out
            page++
        }
        return out
    }

    /**
     * AniList id → MyAnimeList id for the MAL sync (Round 1):
     * MAL's API keys everything by MAL id, the library keys by
     * AniList id, and AniList's own `idMal` field is the bridge
     * (already in [MEDIA_FIELDS]). One batched query per chunk
     * of 50, like [latestAiredByIds]. A show AniList does not
     * cross-list maps to null — it simply cannot sync to MAL —
     * while a show missing from the result entirely is UNKNOWN
     * (AniList unreachable) and absent from the map, so callers
     * never cache a failure as "no MAL id".
     */
    /** [ids] holds only shows AniList actually answered for
     *  (null value = answered, no MAL cross-listing).
     *  [lookupFailed] is true when any chunk never got a
     *  usable answer (offline, 429, GraphQL errors): those
     *  shows are UNKNOWN, and the caller must not report the
     *  run as a clean success — 1.20.0 folded this into a
     *  silent "0 updated, 0 added, 0 sent". */
    data class MalIdLookup(
        val ids: Map<Int, Int?>,
        val lookupFailed: Boolean
    )

    suspend fun malIdsByAniListIds(ids: List<Int>): MalIdLookup {
        val wanted = ids.filter { it > 0 }.distinct()
        if (wanted.isEmpty()) return MalIdLookup(emptyMap(), false)
        val out = mutableMapOf<Int, Int?>()
        var failed = false
        for (chunk in wanted.chunked(50)) {
            val q = """query(${'$'}page: Int, ${'$'}perPage: Int, ${'$'}ids: [Int]) {
                Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                    media(id_in: ${'$'}ids, type: ANIME) { id idMal }
                }
            }"""
            val res = runCatching {
                AniListRateGate.shared.acquire()
                service.query(
                    GraphQlRequest(q, mapOf("page" to 1, "perPage" to 50, "ids" to chunk))
                )
            }.onFailure { notePublicFailure(it) }.getOrNull()
            // HTTP 200 can still carry GraphQL errors with
            // empty/absent data (re-check fix 1.21.0): that
            // is "couldn't ask", never a clean empty answer.
            if (!res?.errors.isNullOrEmpty()) failed = true
            val media = res?.data?.Page?.media
            if (media == null) {
                failed = true
                continue
            }
            for (m in media) {
                out[m.id] = m.idMal?.takeIf { it > 0 }
            }
        }
        return MalIdLookup(out, failed)
    }

    /** A 429 on the public road still feeds the shared gate's
     *  backoff, exactly like the authenticated road does. */
    private fun notePublicFailure(t: Throwable) {
        if (t is retrofit2.HttpException && t.code() == 429) {
            AniListRateGate.shared.noteRateLimited(null, null)
        }
    }

    /**
     * The reverse bridge for the MAL pull (Round 1): full
     * [Media] for MAL ids, via AniList's `idMal_in` filter, so
     * a show that is only on the viewer's MAL list can join the
     * local library with its real title/cover. Shows AniList
     * does not cross-list are simply absent.
     */
    /** [lookupFailed] mirrors [MalIdLookup.lookupFailed]:
     *  an empty [media] with it set means "couldn't ask",
     *  never "AniList has none of these". */
    data class MalMediaLookup(
        val media: List<Media>,
        val lookupFailed: Boolean
    )

    suspend fun mediaByMalIds(malIds: List<Int>): MalMediaLookup {
        val wanted = malIds.filter { it > 0 }.distinct()
        if (wanted.isEmpty()) return MalMediaLookup(emptyList(), false)
        val out = mutableListOf<Media>()
        var failed = false
        for (chunk in wanted.chunked(50)) {
            val q = """query(${'$'}page: Int, ${'$'}perPage: Int, ${'$'}ids: [Int]) {
                Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                    media(idMal_in: ${'$'}ids, type: ANIME) { $MEDIA_FIELDS }
                }
            }"""
            val res = runCatching {
                AniListRateGate.shared.acquire()
                service.query(
                    GraphQlRequest(q, mapOf("page" to 1, "perPage" to 50, "ids" to chunk))
                )
            }.onFailure { notePublicFailure(it) }.getOrNull()
            // HTTP 200 + GraphQL errors + empty media was
            // recorded as a clean success (re-check fix
            // 1.21.0), stamping a fresh last-sync time and
            // throttling the retry. Errors mean the lookup
            // is incomplete: any media that did arrive is
            // still used, but the run must not read clean.
            if (!res?.errors.isNullOrEmpty()) failed = true
            val media = res?.data?.Page?.media
            if (media == null) {
                failed = true
                continue
            }
            out += media
        }
        return MalMediaLookup(out, failed)
    }

    // Details-payload cache (Patch A): mediaById was
    // uncached, so backing out of the player (or opening
    // the player, which asks twice) re-queued behind the
    // 2.1s rate gate for a payload fetched minutes ago.
    // A hit inside the window serves at once and refreshes
    // the window (a show being watched stays warm); a
    // failure is never cached, and an explicit retry
    // passes forceRefresh. Bounded to the last few shows.
    private const val MEDIA_CACHE_TTL_MS = 30 * 60_000L
    private val mediaCache =
        java.util.concurrent.ConcurrentHashMap<Int, Pair<Long, Media>>()

    /** Outcome of a details fetch: the media, or WHY it
     *  did not land (rate-limited vs plain failure) so
     *  Details can say it in plain words over its shell
     *  instead of spinning. */
    data class MediaByIdOutcome(
        val media: Media?,
        val failure: DetailsLoadFailure?
    )

    suspend fun mediaById(
        id: Int,
        forceRefresh: Boolean = false,
        priority: Boolean = false
    ): Media? = mediaByIdOutcome(id, forceRefresh, priority).media

    /**
     * The full DETAILS payload for one show. [priority] is
     * the user-tap lane (opening Details): it jumps queued
     * background AniList work at the rate gate, never the
     * 2.1 s spacing or a 429 pause. A 429 here now feeds
     * the gate's backoff like every other public road
     * (it silently did not before).
     */
    suspend fun mediaByIdOutcome(
        id: Int,
        forceRefresh: Boolean = false,
        priority: Boolean = false
    ): MediaByIdOutcome {
        if (!forceRefresh && id > 0) {
            mediaCache[id]?.let { (atMs, media) ->
                val now = System.currentTimeMillis()
                if (now - atMs in 0..MEDIA_CACHE_TTL_MS) {
                    mediaCache[id] = now to media
                    return MediaByIdOutcome(media, null)
                }
                mediaCache.remove(id)
            }
        }
        val q = """query(${'$'}id: Int) {
            Media(id: ${'$'}id, type: ANIME) { $DETAILS_FIELDS }
        }"""
        var failure: DetailsLoadFailure? = null
        val fetched = try {
            AniListRateGate.shared.acquire(priority = priority)
            val res = service.media(
                GraphQlRequest(q, mapOf("id" to id))
            )
            if (!res.errors.isNullOrEmpty()) {
                failure = DetailsLoadFailure.FAILED
                null
            } else {
                res.data?.Media.also {
                    if (it == null) {
                        failure = DetailsLoadFailure.FAILED
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: retrofit2.HttpException) {
            if (e.code() == 429) {
                val headers = e.response()?.headers()
                AniListRateGate.shared.noteRateLimited(
                    headers?.get("Retry-After")?.toLongOrNull(),
                    headers?.get("X-RateLimit-Reset")?.toLongOrNull()
                )
                failure = DetailsLoadFailure.RATE_LIMITED
            } else {
                failure = DetailsLoadFailure.FAILED
            }
            null
        } catch (e: Exception) {
            failure = DetailsLoadFailure.FAILED
            null
        }
        if (fetched != null && id > 0) {
            if (mediaCache.size > 8) {
                mediaCache.entries
                    .sortedBy { it.value.first }
                    .take(mediaCache.size - 8)
                    .forEach { mediaCache.remove(it.key) }
            }
            mediaCache[id] =
                System.currentTimeMillis() to fetched
        }
        return MediaByIdOutcome(fetched, failure)
    }

    /**
     * Batched card media for many ids in ONE query per chunk
     * of 50 (row 184, CW slow): Continue Watching used to call
     * [mediaById] — the full DETAILS payload — once per card,
     * sequentially, before publishing anything, so ten cards
     * on a slow link held the row (and its skeleton) for tens
     * of seconds. Cards need only [MEDIA_FIELDS]. A failed
     * chunk is simply absent from the map: the caller keeps
     * its local title/cover card, never drops it.
     */
    suspend fun mediaByIds(ids: List<Int>): Map<Int, Media> {
        val wanted = ids.filter { it > 0 }.distinct()
        if (wanted.isEmpty()) return emptyMap()
        val out = mutableMapOf<Int, Media>()
        for (chunk in wanted.chunked(50)) {
            val q = """query(${'$'}page: Int, ${'$'}perPage: Int, ${'$'}ids: [Int]) {
                Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                    media(id_in: ${'$'}ids, type: ANIME) { $MEDIA_FIELDS }
                }
            }"""
            val res = runCatching {
                AniListRateGate.shared.acquire()
                service.query(
                    GraphQlRequest(
                        q,
                        mapOf("page" to 1, "perPage" to 50, "ids" to chunk)
                    )
                )
            }.onFailure { notePublicFailure(it) }.getOrNull()
            for (m in res?.data?.Page?.media.orEmpty()) {
                out[m.id] = m
            }
        }
        return out
    }

    // The most neighbours one chain walk will fetch (1.17.11).
    // Season chains are short; the cap only bites on pathological
    // graphs, and a capped walk still returns everything it found.
    // Lowered 24 -> 12 (Details instant shell): the walk
    // is background gate traffic behind the viewer's tap;
    // real season chains are far shorter than 12.
    private const val SEASON_CHAIN_MAX = 12

    /**
     * The full season chain of a franchise (1.17.11, audit B2):
     * a breadth-first walk over SEQUEL / PREQUEL relation edges
     * starting at [media], fetching each neighbour's own relations
     * through [mediaById] — so season 1's page reaches season 3
     * and season 3's page reaches season 1, which the direct-edges
     * Related list never could. Returns every season found (never
     * [media] itself), ordered by air date — startDate first,
     * seasonYear as fallback, undated entries last, id the final
     * tie-break. A failed fetch just ends that branch: the result
     * is never worse than the direct neighbours [media] carries.
     */
    suspend fun franchiseSeasonChain(media: Media): List<Media> {
        val visited = mutableSetOf(media.id)
        val found = LinkedHashMap<Int, Media>()
        var frontier = seasonNeighbours(media)
        var fetches = 0
        while (frontier.isNotEmpty()) {
            val next = mutableListOf<Media>()
            for (node in frontier) {
                if (!visited.add(node.id)) continue
                found[node.id] = node
                if (fetches >= SEASON_CHAIN_MAX) continue
                fetches++
                val full = mediaById(node.id) ?: continue
                // The fetched node replaces its stub: it carries
                // the startDate the ordering sorts by.
                found[node.id] = full
                next += seasonNeighbours(full)
            }
            frontier = next
        }
        return found.values.sortedWith(
            compareBy<Media> { airDateKey(it) }.thenBy { it.id }
        )
    }

    private fun seasonNeighbours(media: Media): List<Media> =
        media.relations?.edges.orEmpty().mapNotNull { e ->
            val n = e.node
            if (n == null || n.id == 0 || n.type != "ANIME") null
            else if (e.relationType == "SEQUEL" || e.relationType == "PREQUEL") n
            else null
        }

    /** Air-date sort key (see [franchiseSeasonChain]);
     *  Long.MAX_VALUE when the title carries no date at all. */
    fun airDateKey(media: Media): Long {
        val y = media.startDate?.year ?: media.seasonYear
            ?: return Long.MAX_VALUE
        val mo = media.startDate?.month ?: 1
        val d = media.startDate?.day ?: 1
        return y * 10_000L + mo * 100L + d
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

/**
 * How many episodes of a show have AIRED, from AniList's fields
 * (1.3.0, C2) — the number the Library's NEW badge compares the
 * viewer's watched count against. For a RELEASING show the next
 * airing episode minus one is the aired count; AniList's
 * `episodes` total on a releasing show is the PLANNED count and
 * would over-claim, so without next-episode data a releasing
 * show is unknown (null). For a finished show the total IS the
 * aired count. Unknown stays null — the badge never guesses.
 */
internal fun latestAiredCount(status: String?, totalEpisodes: Int?, nextEpisode: Int?): Int? =
    when {
        status == "RELEASING" -> nextEpisode?.let { (it - 1).coerceAtLeast(0) }
        totalEpisodes != null -> totalEpisodes
        else -> null
    }
