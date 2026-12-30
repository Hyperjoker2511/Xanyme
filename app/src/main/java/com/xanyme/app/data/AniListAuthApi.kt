package com.xanyme.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

// ---- Authenticated wire DTOs (spec 190 §7, S5) ----
// All fields nullable; deliberately NO score field anywhere
// (score sync is out of scope for v1, §5.2).

data class ViewerWrapper(val Viewer: ViewerDto? = null)
data class ViewerDto(
    val id: Int? = null,
    val name: String? = null,
    // 1.15.0 (spec correction C-B10): the rail's avatar block
    // reads the AniList avatar through the Viewer query's
    // `avatar { large }` extension.
    val avatar: ViewerAvatarDto? = null
)
data class ViewerAvatarDto(val large: String? = null)

/**
 * The signed-in viewer's display identity (name + avatar URL),
 * held IN MEMORY ONLY (1.15.0, C-B10): [AniListAuthClient.viewer]
 * publishes every successful Viewer result here, and the TV
 * shell's avatar block reads it. Nothing is persisted — the
 * auth store's non-secret compartment deliberately holds only
 * userId / username / expiry / last-sync (see AniListAuth), so
 * the avatar is re-fetched by the shell's Viewer call instead
 * of stored. Compose snapshot state, like HomeBackdropState.
 */
object AniListViewerState {
    var viewerName: String? by mutableStateOf<String?>(null)
        private set
    var avatarUrl: String? by mutableStateOf<String?>(null)
        private set

    fun update(viewer: ViewerDto) {
        viewer.name?.let { viewerName = it }
        avatarUrl = viewer.avatar?.large
    }

    fun clear() {
        viewerName = null
        avatarUrl = null
    }
}

data class CollectionWrapper(val MediaListCollection: CollectionDto? = null)
data class CollectionDto(
    val hasNextChunk: Boolean? = null,
    val lists: List<ListGroupDto>? = null
)
data class ListGroupDto(
    val name: String? = null,
    val isCustomList: Boolean? = null,
    val status: String? = null,
    val entries: List<ListEntryDto>? = null
)
data class ListEntryDto(
    val id: Int? = null,
    val mediaId: Int? = null,
    val status: String? = null,
    val progress: Int? = null,
    val repeat: Int? = null,
    val updatedAt: Long? = null,
    val media: EntryMediaDto? = null
)
/** Reuses the tree's existing title/cover DTO shapes
 *  ([MediaTitle] / [CoverImage] from Models.kt). */
data class EntryMediaDto(
    val id: Int? = null,
    val episodes: Int? = null,
    val title: MediaTitle? = null,
    val coverImage: CoverImage? = null
)

data class SaveWrapper(val SaveMediaListEntry: SavedEntryDto? = null)
data class SavedEntryDto(
    val id: Int? = null,
    val mediaId: Int? = null,
    val status: String? = null,
    val progress: Int? = null,
    val updatedAt: Long? = null
)

data class DeleteWrapper(val DeleteMediaListEntry: DeletedDto? = null)
data class DeletedDto(val deleted: Boolean? = null)

interface AniListAuthService {
    @POST("/")
    suspend fun viewer(@Body body: GraphQlRequest): Response<GraphQlResponse<ViewerWrapper>>

    @POST("/")
    suspend fun collection(@Body body: GraphQlRequest): Response<GraphQlResponse<CollectionWrapper>>

    @POST("/")
    suspend fun saveEntry(@Body body: GraphQlRequest): Response<GraphQlResponse<SaveWrapper>>

    @POST("/")
    suspend fun deleteEntry(@Body body: GraphQlRequest): Response<GraphQlResponse<DeleteWrapper>>
}

/** The outcome of one authenticated call: HTTP status, parsed
 *  body, GraphQL errors, and the response Date header (epoch
 *  ms) for the sync engine's skew guard. Never carries token
 *  material. */
data class AuthCallResult<T>(
    val httpStatus: Int?,
    val body: GraphQlResponse<T>?,
    val dateMs: Long?,
    val transportError: String? = null
) {
    val errors: List<Map<String, Any>>? get() = body?.errors
    val isSuccess: Boolean
        get() = httpStatus != null && httpStatus in 200..299 &&
            (body?.errors.isNullOrEmpty()) && body?.data != null
}

/**
 * The authenticated AniList client (spec §5.1 / §7): a
 * SEPARATE OkHttp/Retrofit from AniListApi's public one, so the
 * token is attached only here and can never leak into
 * catalogue traffic. Every call acquires the shared
 * [AniListRateGate] first and reports response rate headers
 * back to it. The token is read from the provider at call
 * time.
 *
 * Test seam: [baseClient] / [baseUrl] are constructor params
 * with production defaults exact.
 */
class AniListAuthClient internal constructor(
    private val tokenProvider: () -> String?,
    private val gate: AniListRateGate = AniListRateGate.shared,
    baseUrl: String = "https://graphql.anilist.co/",
    baseClient: OkHttpClient? = null
) {
    constructor(
        tokenProvider: () -> String?,
        gate: AniListRateGate = AniListRateGate.shared
    ) : this(tokenProvider, gate, "https://graphql.anilist.co/", null)

    private val service: AniListAuthService

    init {
        val authInterceptor = okhttp3.Interceptor { chain ->
            val token = tokenProvider()
            val request = if (token.isNullOrBlank()) {
                chain.request()
            } else {
                chain.request().newBuilder()
                    .header("Authorization", "Bearer $token")
                    .build()
            }
            chain.proceed(request)
        }
        val base = baseClient ?: OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .apply {
                runCatching { eu.kanade.tachiyomi.network.NetworkHelper.get().dns }
                    .getOrNull()?.let { dns(it) }
            }
            .build()
        val client = base.newBuilder().addInterceptor(authInterceptor).build()
        service = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(Gson()))
            .build()
            .create(AniListAuthService::class.java)
    }

    private fun noteHeaders(response: Response<*>) {
        val remaining = response.headers()["X-RateLimit-Remaining"]?.toIntOrNull()
        val reset = response.headers()["X-RateLimit-Reset"]?.toLongOrNull()
        gate.noteResponse(remaining, reset)
        if (response.code() == 429) {
            val retryAfter = response.headers()["Retry-After"]?.toLongOrNull()
            gate.noteRateLimited(retryAfter, reset)
        }
    }

    private suspend fun <T> call(
        block: suspend () -> Response<GraphQlResponse<T>>
    ): AuthCallResult<T> {
        gate.acquire()
        return try {
            val response = block()
            noteHeaders(response)
            val parsedBody = response.body() ?: if (!response.isSuccessful) {
                runCatching {
                    val errText = response.errorBody()?.string()
                    if (!errText.isNullOrBlank()) {
                        @Suppress("UNCHECKED_CAST")
                        Gson().fromJson(
                            errText,
                            GraphQlResponse::class.java
                        ) as? GraphQlResponse<T>
                    } else {
                        null
                    }
                }.getOrNull()
            } else {
                null
            }
            AuthCallResult(
                httpStatus = response.code(),
                body = parsedBody,
                dateMs = response.headers().getDate("Date")?.time
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            AuthCallResult(null, null, null, transportError = t.message ?: t::class.simpleName)
        }
    }

    suspend fun viewer(): AuthCallResult<ViewerWrapper> {
        val result = call {
            service.viewer(GraphQlRequest(VIEWER_QUERY))
        }
        // Publish the display identity for the TV shell's
        // avatar block (1.15.0, C-B10) — in-memory only.
        if (result.isSuccess) {
            result.body?.data?.Viewer?.let { AniListViewerState.update(it) }
        }
        return result
    }

    suspend fun collection(userId: Int, chunk: Int): AuthCallResult<CollectionWrapper> = call {
        service.collection(
            GraphQlRequest(
                COLLECTION_QUERY,
                mapOf("userId" to userId, "type" to "ANIME", "chunk" to chunk)
            )
        )
    }

    /** Save one entry. [status] null means the REPEATING
     *  preservation rule applies: the SAVE_PROGRESS_ONLY
     *  document is used and no status variable is emitted at
     *  all (§7.3, S5). */
    suspend fun saveEntry(
        entryId: Int?,
        mediaId: Int,
        status: String?,
        progress: Int
    ): AuthCallResult<SaveWrapper> {
        val variables = mutableMapOf<String, Any?>(
            "mediaId" to mediaId,
            "progress" to progress
        )
        if (entryId != null) variables["id"] = entryId
        val query: String
        if (status != null) {
            variables["status"] = status
            query = SAVE_WITH_STATUS
        } else {
            query = SAVE_PROGRESS_ONLY
        }
        return call { service.saveEntry(GraphQlRequest(query, variables)) }
    }

    suspend fun deleteEntry(entryId: Int): AuthCallResult<DeleteWrapper> = call {
        service.deleteEntry(
            GraphQlRequest(DELETE_ENTRY, mapOf("id" to entryId))
        )
    }

    companion object {
        /** The Viewer query (1.15.0): extended with
         *  `avatar { large }` for the rail's avatar block
         *  (spec correction C-B10). */
        const val VIEWER_QUERY = "query { Viewer { id name avatar { large } } }"

        const val COLLECTION_QUERY = """
query (${'$'}userId: Int, ${'$'}type: MediaType, ${'$'}chunk: Int) {
  MediaListCollection(userId: ${'$'}userId, type: ${'$'}type, chunk: ${'$'}chunk) {
    hasNextChunk
    lists {
      name
      isCustomList
      status
      entries {
        id
        mediaId
        status
        progress
        repeat
        updatedAt
        media {
          id
          episodes
          title { romaji english native }
          coverImage { large extraLarge color }
        }
      }
    }
  }
}
"""

        const val DELETE_ENTRY = """
mutation (${'$'}id: Int) {
  DeleteMediaListEntry(id: ${'$'}id) { deleted }
}
"""
    }
}
