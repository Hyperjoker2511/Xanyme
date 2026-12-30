package com.xanyme.app.data

import android.content.Context
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject

/**
 * MyAnimeList API + sync (Round 1). AniList stays the default
 * primary tracker; MAL is an optional second login. When both
 * are connected, progress/status push to BOTH. Merge is
 * three-way against the persisted MAL baseline (status +
 * progress + updated_at + total), shared with AniListSync:
 * a deliberate local decrease wins while MAL is unchanged, a
 * MAL change lands while local is unchanged, both-changed
 * goes to the newer stamp — never higher-progress-wins,
 * which resurrected every untick (owner bug 1.22.21).
 *
 * Identity bridge: the library keys by AniList id, MAL keys by
 * MAL id, AniList's `idMal` field maps between them (see
 * AniListApi.malIdsByAniListIds / mediaByMalIds). A show AniList
 * does not cross-list simply cannot sync to MAL; it stays local
 * (and on AniList) untouched.
 *
 * Safety shape, deliberately simpler than the AniList engine:
 *  - Absence after a COMPLETE pull: when MAL is the primary
 *    tracker, a baselined show removed on MAL clears locally
 *    too (tracker-first, generation-guarded against a
 *    snapshot taken before the network, empty-list guarded,
 *    and completeness-sanity gated — a large share of
 *    baselined shows suddenly absent is a suspect answer,
 *    never a mass deletion). As the secondary tracker, a
 *    removal only clears MAL's baseline — the row stays, and
 *    is re-added to MAL only if the viewer changes it here
 *    afterwards. A partial or malformed pull (any page
 *    failed or unreadable) reconciles nothing. Baselines are
 *    bound to the account that built them; an account change
 *    clears them, never the library.
 *  - Local writes from a pull go through LibraryStore's
 *    remote-apply road: AniList dirty is set only when the
 *    applied state differs from the AniList baseline, so a
 *    MAL pull never bounces back as a fresh local change.
 *  - A persisted snapshot baseline (last MAL state seen:
 *    status, progress, updated_at, total) drives the
 *    three-way merge and keeps push-flushes to real
 *    changes only. A push-flush whose pending changes are
 *    all deliberate decreases pushes WITHOUT pulling first.
 *  - COMPLETED is never pushed against an unknown /
 *    unverified total (MAL inflates watched to its total);
 *    the total refreshes from num_episodes on every pull.
 *  - MAL deletes are unverified, so a local delete is
 *    never faked here: the tombstone blocks re-import and
 *    the pending delete is reported, not hidden.
 *  - Tokens never reach logs or Diagnostics (status/detail
 *    strings only), mirroring AniListAuth's discipline.
 */

const val MAL_EXPIRED_LINE =
    "Your MyAnimeList sign-in has expired — sign in again to keep syncing"
const val MAL_BROKEN_TOKEN_LINE =
    "Your saved MyAnimeList sign-in can't be read on this device — sign in again to keep syncing"
const val MAL_NO_CONNECTION_LINE =
    "Couldn't reach MyAnimeList — your changes are saved here and will sync later"
const val MAL_PARTIAL_PUSH_LINE =
    "Some shows couldn't be updated on MyAnimeList — they're saved here and will be tried again"
const val MAL_RATE_LIMIT_LINE =
    "MyAnimeList asked the app to slow down — sync paused and will try again later"
const val MAL_INCOMPLETE_LINE =
    "MyAnimeList sent an incomplete list — sync paused and will try again later"

/** Local status → MAL `my_list_status` status. */
fun mapLocalStatusToMal(local: String): String? = when (local) {
    "WATCHING" -> "watching"
    "PLANNING" -> "plan_to_watch"
    "COMPLETED" -> "completed"
    "ON_HOLD" -> "on_hold"
    "REPEATING" -> "watching"
    "DROPPED" -> "dropped"
    else -> null
}

/**
 * MAL list status → local status. MAL carries rewatching
 * as a flag beside `watching` (`is_rewatching`), not as a
 * status word: watching + is_rewatching is REPEATING.
 */
fun mapMalStatusToLocal(mal: String, isRewatching: Boolean = false): String? =
    if (mal == "watching" && isRewatching) "REPEATING" else when (mal) {
    "watching" -> "WATCHING"
    "plan_to_watch" -> "PLANNING"
    "completed" -> "COMPLETED"
    "on_hold" -> "ON_HOLD"
    "dropped" -> "DROPPED"
    else -> null
}

object MalApi {

    private const val API_BASE = "https://api.myanimelist.net/v2"
    private const val TOKEN_URL = "https://myanimelist.net/v1/oauth2/token"
    internal const val MAL_PAGE_LIMIT = 1000
    private const val MAL_MAX_PAGES = 50

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    data class Tokens(
        val accessToken: String,
        val refreshToken: String?,
        val expiresInSeconds: Long
    )

    /** Sign-in outcome. [Failed.detail] is safe for Diagnostics:
     *  a status or transport reason, never token material. */
    sealed interface SignInResult {
        data class Ok(val userId: Int, val username: String) : SignInResult
        data class Failed(val plainLine: String, val detail: String) : SignInResult
    }

    /**
     * Exchange an authorization code for tokens and prove them
     * with `GET /users/@me` before anything is stored — the
     * MAL twin of the AniList panel's Viewer proof. PKCE plain:
     * [verifier] is the exact string sent as code_challenge.
     * No client secret exists (android-type registration).
     */
    /** Exchange + prove WITHOUT saving (1.22.10 QR: the TV
     *  confirms the username before storing its own tokens). */
    data class Exchanged(
        val tokens: Tokens,
        val userId: Int,
        val username: String
    )

    suspend fun exchangeCode(
        code: String,
        verifier: String
    ): Pair<Exchanged?, SignInResult.Failed?> {
        val context: Context? = null
        return exchangeCodeInternal(context, code, verifier, save = false)
    }

    suspend fun exchangeCodeAndSignIn(
        context: Context,
        code: String,
        verifier: String
    ): SignInResult {
        val (exchanged, failed) =
            exchangeCodeInternal(context, code, verifier, save = true)
        return if (exchanged != null) {
            SignInResult.Ok(exchanged.userId, exchanged.username)
        } else {
            failed ?: SignInResult.Failed(
                "MyAnimeList didn't accept that sign-in — try again",
                "exchange returned neither tokens nor failure"
            )
        }
    }

    private suspend fun exchangeCodeInternal(
        context: Context?,
        code: String,
        verifier: String,
        save: Boolean
    ): Pair<Exchanged?, SignInResult.Failed?> = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("client_id", MalAuth.CLIENT_ID)
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("code_verifier", verifier)
            .add("redirect_uri", MalAuth.REDIRECT_URI)
            .build()
        val tokens = when (val result = postToken(form)) {
            is TokenResult.Ok -> result.tokens
            is TokenResult.Failed -> return@withContext null to SignInResult.Failed(
                plainLine = when (result.errorCategory) {
                    "invalid_grant" ->
                        "That MyAnimeList sign-in code had already " +
                            "expired or been used — tap Sign in and " +
                            "approve again"
                    "invalid_client", "unauthorized_client" ->
                        "MyAnimeList refused this app's sign-in " +
                            "registration — this is an app problem, " +
                            "not your account; please report it"
                    "invalid_request" ->
                        "MyAnimeList refused the sign-in request " +
                            "itself — tap Sign in and try once more; " +
                            "if it repeats, please report it"
                    null ->
                        "Couldn't reach MyAnimeList to finish " +
                            "signing in — check your connection " +
                            "and try again"
                    else ->
                        "MyAnimeList didn't accept that sign-in — " +
                            "try signing in again"
                },
                detail = result.detail
            )
        }
        val me = getWithToken("$API_BASE/users/@me", tokens.accessToken)
        val meJson = me.bodyText?.let { runCatching { JSONObject(it) }.getOrNull() }
        val userId = meJson?.optInt("id", 0) ?: 0
        val username = meJson?.optString("name").orEmpty()
        if (me.httpStatus !in 200..299 || userId <= 0 || username.isBlank()) {
            return@withContext null to SignInResult.Failed(
                plainLine = "MyAnimeList didn't confirm the sign-in — try again",
                detail = "GET /users/@me answered HTTP ${me.httpStatus ?: "none"}"
            )
        }
        if (save && context != null) {
            MalAuth.saveSession(
                context = context,
                accessToken = tokens.accessToken,
                refreshToken = tokens.refreshToken,
                expiresInSeconds = tokens.expiresInSeconds,
                userId = userId,
                username = username
            )
        }
        Exchanged(tokens, userId, username) to null
    }

    private sealed interface TokenResult {
        data class Ok(val tokens: Tokens) : TokenResult

        /** [errorCategory] is MAL's OAuth error word
         *  (invalid_grant, invalid_client, ...) or null when
         *  MAL never answered (transport failure). [detail]
         *  carries HTTP status + category only — never the
         *  code, verifier, or any token. */
        data class Failed(
            val detail: String,
            val errorCategory: String? = null
        ) : TokenResult
    }

    private suspend fun postToken(form: FormBody): TokenResult =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder().url(TOKEN_URL).post(form).build()
                client.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        // MAL's error body is
                        // {"error":"invalid_grant",...} — keep
                        // ONLY the category word (sanitised to
                        // the OAuth alphabet), never the rest.
                        val category = runCatching {
                            JSONObject(text).optString("error")
                        }.getOrNull()
                            ?.takeIf {
                                it.isNotBlank() && it.length <= 40 &&
                                    it.all { c ->
                                        c.isLetterOrDigit() || c == '_'
                                    }
                            }
                        return@withContext TokenResult.Failed(
                            "Token endpoint answered HTTP ${response.code}" +
                                (category?.let { " ($it)" } ?: ""),
                            errorCategory = category ?: "http_${response.code}"
                        )
                    }
                    val json = JSONObject(text)
                    val access = json.optString("access_token")
                    if (access.isBlank()) {
                        return@withContext TokenResult.Failed(
                            "Token endpoint returned no access token",
                            errorCategory = "no_token"
                        )
                    }
                    TokenResult.Ok(
                        Tokens(
                            accessToken = access,
                            refreshToken = json.optString("refresh_token")
                                .takeIf { it.isNotBlank() },
                            expiresInSeconds = json.optLong("expires_in", 0L)
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                TokenResult.Failed(plainReason(t))
            }
        }

    /**
     * A usable access token, refreshing silently first when the
     * stored one is due (access tokens live ~31 days). Null
     * means signed out, or renewal was rejected — in which case
     * the store is flipped to the expired state the Settings
     * door renders. [forceRefresh] is the 401 backstop.
     */
    suspend fun freshAccessToken(
        context: Context,
        forceRefresh: Boolean = false
    ): String? {
        val current = MalAuth.accessToken(context) ?: return null
        if (!forceRefresh && !MalAuth.refreshDue(context)) return current
        val refresh = MalAuth.refreshToken(context)
        if (refresh.isNullOrBlank()) {
            if (forceRefresh) MalAuth.markExpired(context)
            return if (forceRefresh) null else current
        }
        val form = FormBody.Builder()
            .add("client_id", MalAuth.CLIENT_ID)
            .add("grant_type", "refresh_token")
            .add("refresh_token", refresh)
            .build()
        return when (val result = postToken(form)) {
            is TokenResult.Ok -> {
                MalAuth.saveRefreshedTokens(
                    context,
                    result.tokens.accessToken,
                    result.tokens.refreshToken,
                    result.tokens.expiresInSeconds
                )
                result.tokens.accessToken
            }
            is TokenResult.Failed -> {
                // A transport failure is not an expired sign-in:
                // only a token-endpoint rejection flips the door.
                // postToken folds both into detail text, so treat
                // an HTTP answer as rejection and anything else
                // as "try the current token / try again later".
                val authRejected = result.errorCategory in setOf(
                    "invalid_grant", "invalid_client", "unauthorized_client", "invalid_request"
                ) || result.detail.startsWith("Token endpoint answered HTTP 401")
                if (authRejected) {
                    MalAuth.markExpired(context)
                    null
                } else if (forceRefresh) {
                    null
                } else {
                    current
                }
            }
        }
    }

    private data class HttpResult(val httpStatus: Int?, val bodyText: String?)

    private suspend fun getWithToken(url: String, token: String): HttpResult =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    HttpResult(response.code, response.body?.string())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                HttpResult(null, null)
            }
        }

    /** One MAL catalogue search hit (1.22.13): MAL is the
     *  search primary when the viewer picked it as primary
     *  tracker, so Search queries MAL itself — not sources —
     *  and maps hits to AniList ids for Details (the library's
     *  identity bridge, same as sync). */
    data class MalSearchHit(
        val malId: Int,
        val title: String,
        val englishTitle: String? = null,
        val pictureUrl: String? = null,
        val synopsis: String? = null,
        val meanScore: Double? = null,
        val genres: List<String> = emptyList(),
        val episodes: Int? = null,
        val status: String? = null,
        val mediaType: String? = null,
        val seasonYear: Int? = null
    )

    /**
     * Search MAL's catalogue (`GET /anime?q=`). Null = the
     * search FAILED (unreachable / refused / unreadable);
     * empty = MAL answered with no matches — the Search
     * screen says which. Signed in, the viewer's token rides;
     * signed out, MAL's public client-id header does (the
     * catalogue search needs no account). Adult titles
     * follow the Hide adult row (Patch F2; excluded by
     * default, matching AniList search).
     */
    suspend fun searchAnime(
        context: Context,
        query: String,
        limit: Int = 24
    ): List<MalSearchHit>? {
        val url = "$API_BASE/anime".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("limit", limit.coerceIn(1, 100).toString())
            // Hide adult titles (Patch F2, on by
            // default — the shipped rule).
            .addQueryParameter(
                "nsfw",
                if (com.xanyme.app.ui.theme.AppearanceStore
                        .hideAdult
                ) {
                    "false"
                } else {
                    "true"
                }
            )
            .addQueryParameter(
                "fields",
                "alternative_titles,main_picture,synopsis,mean," +
                    "genres,num_episodes,status,media_type,start_season"
            )
            .build()
            .toString()
        var token = freshAccessToken(context)
        var retriedAfterRefresh = false
        while (true) {
            val result = withContext(Dispatchers.IO) {
                try {
                    val builder = Request.Builder().url(url).get()
                    if (token != null) {
                        builder.header("Authorization", "Bearer $token")
                    } else {
                        builder.header("X-MAL-CLIENT-ID", MalAuth.CLIENT_ID)
                    }
                    client.newCall(builder.build()).execute().use { response ->
                        HttpResult(response.code, response.body?.string())
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    HttpResult(null, null)
                }
            }
            if (result.httpStatus == 401 && token != null &&
                !retriedAfterRefresh
            ) {
                retriedAfterRefresh = true
                token = freshAccessToken(context, forceRefresh = true)
                if (token != null) continue
                // Renewal refused: fall through to the public
                // client-id read rather than failing search.
                continue
            }
            if (result.httpStatus !in 200..299 || result.bodyText == null) {
                return null
            }
            return parseMalSearchHits(result.bodyText)
        }
    }

    /** One MAL list entry, already mapped to local status words. */
    data class MalListEntry(
        val malId: Int,
        val localStatus: String?,
        val progress: Int,
        /** MAL's list_status.updated_at, epoch ms; 0 when MAL
         *  did not send a parseable stamp. Orders Continue
         *  Watching by when it was actually watched. */
        val updatedAtMs: Long = 0L,
        /** MAL's num_episodes for the show; null when MAL
         *  does not know a total (0 on the wire). Refreshes
         *  the local total so COMPLETED can be verified. */
        val totalEpisodes: Int? = null
    )

    sealed interface ListResult {
        data class Ok(val entries: Map<Int, MalListEntry>) : ListResult
        data class Failed(val plainLine: String, val detail: String) : ListResult
    }

    /** The viewer's whole MAL anime list (paged, 1,000 at a
     *  time). All pages or failure — reconciling against a
     *  partial list would misread absence. A malformed page
     *  (missing data, an unreadable row, a broken paging
     *  link, a full page with no continuation, a paging
     *  loop, a duplicate id) fails the WHOLE pull for the
     *  same reason: a row we cannot read must never read as
     *  a row the viewer removed. */
    suspend fun fetchMyList(context: Context): ListResult {
        var token = freshAccessToken(context)
            ?: return ListResult.Failed(MAL_EXPIRED_LINE, "No usable MAL token")
        var url: String? =
            "$API_BASE/users/@me/animelist?fields=list_status,num_episodes&limit=$MAL_PAGE_LIMIT&nsfw=true"
        val entries = LinkedHashMap<Int, MalListEntry>()
        val seenUrls = HashSet<String>()
        var retriedAfterRefresh = false
        var page = 0
        while (url != null) {
            val pageUrl = url
            if (!seenUrls.add(pageUrl) || page >= MAL_MAX_PAGES) {
                return ListResult.Failed(
                    MAL_INCOMPLETE_LINE,
                    "GET animelist paging did not terminate (page ${page + 1})"
                )
            }
            page++
            val result = getWithToken(pageUrl, token)
            if (result.httpStatus == 401 && !retriedAfterRefresh) {
                retriedAfterRefresh = true
                token = freshAccessToken(context, forceRefresh = true)
                    ?: return ListResult.Failed(MAL_EXPIRED_LINE, "MAL answered HTTP 401")
                seenUrls.remove(pageUrl)
                page--
                continue
            }
            if (result.httpStatus !in 200..299 || result.bodyText == null) {
                return ListResult.Failed(
                    plainLine = when (result.httpStatus) {
                        401 -> MAL_EXPIRED_LINE
                        429 -> MAL_RATE_LIMIT_LINE
                        else -> MAL_NO_CONNECTION_LINE
                    },
                    detail = "GET animelist answered HTTP ${result.httpStatus ?: "none"}"
                )
            }
            val parsed = parseMalListPage(result.bodyText, MAL_PAGE_LIMIT)
                ?: return ListResult.Failed(
                    MAL_INCOMPLETE_LINE,
                    "GET animelist page $page was malformed or incomplete"
                )
            for ((malId, entry) in parsed.entries) {
                if (entries.put(malId, entry) != null) {
                    return ListResult.Failed(
                        MAL_INCOMPLETE_LINE,
                        "GET animelist repeated id $malId across pages"
                    )
                }
            }
            url = parsed.nextUrl
        }
        return ListResult.Ok(entries)
    }

    /** One push's outcome. [RateLimited] is separate so the
     *  sync loop stops pushing the rest of the library into
     *  a 429 instead of hammering MAL show after show.
     *  [Ok] carries what MAL says it now holds (parsed from
     *  the PUT response's list_status): the baseline records
     *  THAT truth — if MAL adjusted the progress anyway, the
     *  next merge sees local-vs-inflated-baseline as a
     *  deliberate decrease and pushes the honest count back,
     *  instead of the snapshot claiming an agreement MAL
     *  never made. Null fields = MAL did not say; callers
     *  fall back to what was sent, stamp 0 (unknown). */
    sealed interface PushResult {
        data class Ok(
            val localStatus: String? = null,
            val progress: Int? = null,
            val updatedAtMs: Long = 0L
        ) : PushResult
        object Failed : PushResult
        object RateLimited : PushResult
    }

    /**
     * Push one show's status + progress to MAL
     * (`PUT /anime/{id}/my_list_status`, which also adds the
     * show to the list when absent).
     */
    suspend fun pushStatus(
        context: Context,
        malId: Int,
        localStatus: String,
        progress: Int
    ): PushResult {
        val malStatus = mapLocalStatusToMal(localStatus) ?: return PushResult.Failed
        var token = freshAccessToken(context) ?: return PushResult.Failed
        var retriedAfterRefresh = false
        while (true) {
            val response = withContext(Dispatchers.IO) {
                try {
                    val form = FormBody.Builder()
                        .add("status", malStatus)
                        .add("num_watched_episodes", progress.coerceAtLeast(0).toString())
                        // Rewatching rides MAL's own flag
                        // (1.22.5): REPEATING pushes watching +
                        // is_rewatching=true; every other
                        // status clears it, so a later pull
                        // can tell the two apart instead of
                        // flattening REPEATING to WATCHING.
                        .add(
                            "is_rewatching",
                            if (localStatus == "REPEATING") "true" else "false"
                        )
                        .build()
                    val request = Request.Builder()
                        .url("$API_BASE/anime/$malId/my_list_status")
                        .header("Authorization", "Bearer $token")
                        .put(form)
                        .build()
                    client.newCall(request).execute().use {
                        it.code to it.body?.string()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    null
                }
            }
            val status = response?.first
            if (status == 401 && !retriedAfterRefresh) {
                retriedAfterRefresh = true
                token = freshAccessToken(context, forceRefresh = true)
                    ?: return PushResult.Failed
                continue
            }
            return when {
                status == 429 -> PushResult.RateLimited
                status != null && status in 200..299 -> {
                    val listStatus = response.second?.let { body ->
                        runCatching { JSONObject(body) }.getOrNull()
                    }
                    PushResult.Ok(
                        localStatus = listStatus
                            ?.optString("status")?.takeIf { it.isNotBlank() }
                            ?.let { raw ->
                                mapMalStatusToLocal(
                                    raw,
                                    listStatus.optBoolean("is_rewatching", false)
                                )
                            },
                        progress = (listStatus
                            ?.opt("num_episodes_watched") as? Number)
                            ?.toInt()?.takeIf { it >= 0 },
                        updatedAtMs = parseMalUpdatedAt(
                            listStatus?.optString("updated_at")
                                ?.takeIf { it.isNotBlank() }
                        )
                    )
                }
                else -> PushResult.Failed
            }
        }
    }
}

/** MAL's ISO-8601 list_status.updated_at -> epoch ms; 0 when
 *  absent/unparseable (never a crash, never a guessed stamp). */
internal fun parseMalUpdatedAt(raw: String?): Long {
    if (raw.isNullOrBlank()) return 0L
    return runCatching {
        java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli()
    }.getOrDefault(0L)
}

/** One strictly-parsed MAL list page. */
internal data class MalListPage(
    val entries: Map<Int, MalApi.MalListEntry>,
    val nextUrl: String?
)

/**
 * Parse one MAL animelist page STRICTLY: null (the whole
 * pull fails, nothing reconciles) when the body is not the
 * shape MAL promises — no `data` array, a row without a
 * usable node id / list_status / known status / progress,
 * a duplicate id, a paging block or `next` link that is
 * not a well-formed api.myanimelist.net URL (the bearer
 * token rides that URL, so it is never followed off-host),
 * or a full page with no continuation (a partial list
 * wearing a complete one's clothes). Pure, so tests pin it.
 */
internal fun parseMalListPage(body: String, pageLimit: Int): MalListPage? {
    val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
    val data = root.optJSONArray("data") ?: return null
    if (data.length() > pageLimit) return null
    val entries = LinkedHashMap<Int, MalApi.MalListEntry>()
    for (i in 0 until data.length()) {
        val item = data.optJSONObject(i) ?: return null
        val node = item.optJSONObject("node") ?: return null
        val malId = (node.opt("id") as? Number)?.toInt() ?: return null
        if (malId <= 0 || malId in entries) return null
        val listStatus = item.optJSONObject("list_status") ?: return null
        val status = listStatus.opt("status") as? String ?: return null
        val isRewatching = when (val flag = listStatus.opt("is_rewatching")) {
            null -> false
            is Boolean -> flag
            else -> return null
        }
        val localStatus = mapMalStatusToLocal(status, isRewatching) ?: return null
        val progress = (listStatus.opt("num_episodes_watched") as? Number)
            ?.toInt() ?: return null
        if (progress < 0) return null
        val updatedAt = when (val stamp = listStatus.opt("updated_at")) {
            null -> null
            is String -> stamp
            else -> return null
        }
        val totalEpisodes = when (val total = node.opt("num_episodes")) {
            null -> null
            is Number -> total.toInt().takeIf { it > 0 }
            else -> return null
        }
        entries[malId] = MalApi.MalListEntry(
            malId = malId,
            localStatus = localStatus,
            progress = progress,
            updatedAtMs = parseMalUpdatedAt(updatedAt),
            totalEpisodes = totalEpisodes
        )
    }
    var nextUrl: String? = null
    if (root.has("paging") && !root.isNull("paging")) {
        val paging = root.optJSONObject("paging") ?: return null
        if (paging.has("next") && !paging.isNull("next")) {
            val next = paging.opt("next") as? String ?: return null
            if (next.isBlank()) return null
            val parsed = runCatching { next.toHttpUrl() }.getOrNull()
                ?: return null
            if (parsed.scheme != "https" ||
                parsed.host != "api.myanimelist.net"
            ) {
                return null
            }
            nextUrl = next
        }
    }
    // A full page must continue; without a next link the
    // list is partial and absence would be misread.
    if (data.length() == pageLimit && nextUrl == null) return null
    return MalListPage(entries, nextUrl)
}

/**
 * Parse a MAL catalogue-search body into hits, in MAL's own
 * relevance order. Null when the body is unreadable or carries
 * no `data` array (a failure, not "no matches"); rows without
 * a usable id/title are skipped. Pure, so tests pin it.
 */
internal fun parseMalSearchHits(body: String): List<MalApi.MalSearchHit>? {
    val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
    val data = root.optJSONArray("data") ?: return null
    val out = mutableListOf<MalApi.MalSearchHit>()
    for (i in 0 until data.length()) {
        val node = data.optJSONObject(i)?.optJSONObject("node") ?: continue
        val malId = node.optInt("id", 0)
        val title = node.optString("title").trim()
        if (malId <= 0 || title.isBlank()) continue
        val genres = mutableListOf<String>()
        node.optJSONArray("genres")?.let { arr ->
            for (j in 0 until arr.length()) {
                arr.optJSONObject(j)?.optString("name")
                    ?.trim()?.takeIf { it.isNotBlank() }
                    ?.let { genres += it }
            }
        }
        out += MalApi.MalSearchHit(
            malId = malId,
            title = title,
            englishTitle = node.optJSONObject("alternative_titles")
                ?.optString("en")?.trim()?.takeIf { it.isNotBlank() },
            pictureUrl = node.optJSONObject("main_picture")
                ?.let { pic ->
                    pic.optString("large").takeIf { it.isNotBlank() }
                        ?: pic.optString("medium").takeIf { it.isNotBlank() }
                },
            synopsis = node.optString("synopsis").trim()
                .takeIf { it.isNotBlank() },
            meanScore = node.optDouble("mean")
                .takeIf { !it.isNaN() && it > 0.0 },
            genres = genres,
            episodes = node.optInt("num_episodes", 0).takeIf { it > 0 },
            status = node.optString("status").trim()
                .takeIf { it.isNotBlank() },
            mediaType = node.optString("media_type").trim()
                .takeIf { it.isNotBlank() },
            seasonYear = node.optJSONObject("start_season")
                ?.optInt("year", 0)?.takeIf { it > 0 }
        )
    }
    return out.distinctBy { it.malId }
}

/**
 * The status a MAL pull may write locally (1.22.5
 * doubt-review): MAL `watching` without the rewatching
 * flag must NEVER flatten a local REPEATING to WATCHING —
 * older pushes (and MAL-side edits that drop the flag)
 * would erase the viewer's Rewatching on every sync.
 * Every other remote status is taken as-is.
 */
internal fun malPullStatus(localStatus: String, remoteStatus: String?): String =
    if (localStatus == "REPEATING" && remoteStatus == "WATCHING") {
        "REPEATING"
    } else {
        remoteStatus ?: localStatus
    }

/**
 * The MAL baseline: last MAL state seen for one show, the
 * third side of the three-way merge. Persisted in the
 * snapshot JSON as `STATUS:progress:stampMs:total`
 * (total 0 = unknown, stamp 0 = MAL sent no usable
 * updated_at — unknown, never invented). The legacy
 * two-part `STATUS:progress` form still parses, with
 * stamp/total unknown, so an upgrade keeps its baselines
 * instead of re-merging the whole library blind.
 */
internal data class MalBaseline(
    val status: String,
    val progress: Int,
    val stampMs: Long = 0L,
    val totalEpisodes: Int? = null
) {
    fun format(): String =
        "$status:$progress:$stampMs:${totalEpisodes ?: 0}"

    companion object {
        fun parse(raw: String?): MalBaseline? {
            val parts = raw?.split(":") ?: return null
            if (parts.size < 2) return null
            val status = parts[0].takeIf { it.isNotBlank() } ?: return null
            val progress = parts[1].toIntOrNull()?.takeIf { it >= 0 }
                ?: return null
            val stamp = parts.getOrNull(2)?.toLongOrNull()
                ?.takeIf { it >= 0L } ?: 0L
            val total = parts.getOrNull(3)?.toIntOrNull()
                ?.takeIf { it > 0 }
            return MalBaseline(status, progress, stamp, total)
        }
    }
}

/**
 * Whether a local delete is still pending on MAL for
 * [mediaId]: MAL carries a baseline for the show, so it
 * was on the MAL list and MAL deletes are unverified /
 * never faked. The AniList tombstone must survive its
 * own confirmed delete while this is true, or the next
 * MAL pull re-imports the show the viewer just removed
 * (and the both-push re-creates it on AniList). Once the
 * viewer removes it on MAL itself, the MAL housekeeping
 * drops the baseline and this reads false again.
 */
internal fun malDeletePending(context: Context, mediaId: Int): Boolean {
    val json = MalAuth.pushedSnapshotJson(context) ?: return false
    return runCatching { JSONObject(json).has(mediaId.toString()) }
        .getOrDefault(false)
}

/**
 * Honest MAL pending count (second-review P2), pure:
 *  - a library row counts only when it can actually
 *    push: known no-MAL-id (cached 0) never counts
 *    even against a baseline, and an unmappable
 *    local status never counts forever;
 *  - a delete tombstone with a MAL baseline counts
 *    (Settings said "0 waiting" while the MAL
 *    delete was still unverified) — unless the row
 *    is back in the library, where the row itself
 *    is the pending fact, never double-counted.
 * [includeDeletePending] false = pushable-only, for
 * sync triggers: a delete-only pending must not
 * fetch the whole MAL list on every library write.
 */
internal fun malPendingCount(
    rows: List<LibraryEntry>,
    snapshot: Map<Int, MalBaseline>,
    idMap: Map<Int, Int>,
    deletedLocallyIds: Set<Int>,
    includeDeletePending: Boolean = true
): Int {
    val libraryIds = rows.map { it.mediaId }.toSet()
    val pushable = rows.count { row ->
        row.mediaId > 0 &&
            idMap[row.mediaId] != 0 &&
            mapLocalStatusToMal(row.status) != null &&
            run {
                val baseline = snapshot[row.mediaId]
                baseline == null ||
                    baseline.progress != row.watchedEpisode ||
                    (baseline.status != row.status &&
                        baseline.status != pushableStatus(
                            row.status,
                            row.watchedEpisode,
                            row.totalEpisodes
                        ))
            }
    }
    val deletes = if (includeDeletePending) {
        deletedLocallyIds.count { mediaId ->
            mediaId > 0 && mediaId !in libraryIds &&
                snapshot.containsKey(mediaId)
        }
    } else {
        0
    }
    return pushable + deletes
}

/**
 * The MAL sync facade, shaped like AniListSync's: [uiState] for
 * the Settings door, [syncNow] returning a plain-words summary
 * (full = pull + import + reconcile + push; push-flush = the
 * same reconcile against MAL's current list, minus importing
 * MAL-only shows), [onAppOpen] as the app-open trigger with a
 * debounced library watcher for the process's life — that
 * watcher is how ordinary progress/status writes (which all
 * land in the library table through LibraryStore) reach MAL
 * without every screen knowing MAL exists.
 */
object MalSync {

    private val _uiState = MutableStateFlow<SyncUiState>(SyncUiState.Idle)
    val uiState: StateFlow<SyncUiState> = _uiState

    /** Total-episodes refresh for an unverified COMPLETED
     *  push when MAL's own num_episodes was unknown (test
     *  seam; production asks AniList's media record). */
    internal var totalRefresherOverride: (suspend (Int) -> Int?)? = null

    private suspend fun refreshTotal(mediaId: Int): Int? =
        totalRefresherOverride?.invoke(mediaId)
            ?: AniListApi.mediaById(mediaId)?.episodes?.takeIf { it > 0 }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runMutex = Mutex()
    private val watcherStarted = AtomicBoolean(false)
    private val libraryWatcherStarted = AtomicBoolean(false)

    @Volatile private var followUpFull: Boolean? = null
    // Burst guard for frequent-pull triggers (foreground +
    // Home together), AniListSync's twin.
    @Volatile private var lastPullTriggerMs = 0L
    // A manual Sync now queued behind a running auto sync
    // keeps its manual flag in the follow-up (re-check fix
    // 1.21.0): the follow-up must bypass backoff exactly
    // as the tap would have, not be dropped by it.
    @Volatile private var followUpManual = false
    @Volatile private var pushJob: kotlinx.coroutines.Job? = null
    // Deferred auto retry (re-check fix 1.21.0): a trigger
    // that arrives during backoff is no longer discarded —
    // ONE coalesced timer waits out the backoff and runs
    // once. New triggers merge into it (full wins); a run
    // that fails again does not re-arm it by itself (no
    // infinite loop — the next write/open re-arms it).
    private val retryLock = Any()
    private var retryJob: kotlinx.coroutines.Job? = null
    private var pendingRetryFull: Boolean? = null

    // Auto-sync backoff (1.20.1): a failed auto run waits
    // 30 s, doubling to a 15 min cap, instead of retrying on
    // every library write / app open. A manual Sync now (and
    // the sign-in first sync) always runs at once. Success
    // resets the ladder. 429s start at 60 s.
    @Volatile private var nextAutoAttemptMs = 0L
    @Volatile private var consecutiveFailures = 0

    // Frequent pull, same freshness window as AniListSync:
    // foreground / Home / Library / Details pull when the
    // last complete pull is older than this.
    private const val PULL_FRESH_MS = SYNC_PULL_FRESH_MS
    private const val PERIODIC_PULL_MS = 2L * 60L * 1000L
    private const val WATCH_DEBOUNCE_MS = 4_000L
    private const val PUSH_DEBOUNCE_MS = 3_000L
    private const val PUSH_GAP_MS = 250L
    private const val BACKOFF_BASE_MS = 30_000L
    private const val BACKOFF_CAP_MS = 15L * 60L * 1000L

    private fun noteFailure(rateLimited: Boolean = false) {
        consecutiveFailures++
        val shift = (consecutiveFailures - 1).coerceAtMost(5)
        var wait = BACKOFF_BASE_MS shl shift
        if (rateLimited) wait = maxOf(wait, 60_000L)
        nextAutoAttemptMs = System.currentTimeMillis() +
            wait.coerceAtMost(BACKOFF_CAP_MS)
    }

    private fun noteSuccess() {
        consecutiveFailures = 0
        nextAutoAttemptMs = 0L
    }

    private fun autoAllowed(): Boolean =
        System.currentTimeMillis() >= nextAutoAttemptMs

    /** Queue ONE auto run for when the backoff expires.
     *  Coalesced: while a timer is pending, further
     *  triggers only widen it (a full pull absorbs a
     *  push-flush). The timer re-reads the deadline, so a
     *  backoff extended meanwhile is waited out too. */
    private fun scheduleDeferredRetry(context: Context, full: Boolean) {
        val appContext = context.applicationContext
        synchronized(retryLock) {
            pendingRetryFull = (pendingRetryFull == true) || full
            if (retryJob?.isActive == true) return
            retryJob = appScope.launch {
                while (true) {
                    val waitMs = nextAutoAttemptMs -
                        System.currentTimeMillis()
                    if (waitMs <= 0L) break
                    delay(waitMs)
                }
                val runFull = synchronized(retryLock) {
                    val pending = pendingRetryFull
                    pendingRetryFull = null
                    retryJob = null
                    pending
                }
                if (runFull != null &&
                    MalAuth.isSignedIn(appContext) &&
                    !MalAuth.isExpired(appContext)
                ) {
                    runCatching { syncNow(appContext, runFull) }
                }
            }
        }
    }

    /** App start: watcher for the process's life + one sync
     *  (full pull if the last complete pull is stale, else a
     *  push-flush). Works MAL-only; no-ops signed out. */
    fun onAppOpen(context: Context) {
        val appContext = context.applicationContext
        if (!MalAuth.isSignedIn(appContext) || MalAuth.isExpired(appContext)) return
        startWatcher(appContext)
        val since = System.currentTimeMillis() - MalAuth.lastPullAt(appContext)
        val full = since >= PULL_FRESH_MS
        if (!autoAllowed()) {
            scheduleDeferredRetry(appContext, full)
            return
        }
        appScope.launch {
            runCatching { syncNow(appContext, full = full) }
        }
    }

    /** Sign-in just completed in this process: start the
     *  watcher now (the caller runs the first full sync
     *  itself, so no second initial sync is launched here). */
    fun onSignedIn(context: Context) {
        val appContext = context.applicationContext
        if (!MalAuth.isSignedIn(appContext) || MalAuth.isExpired(appContext)) return
        noteSuccess()
        startWatcher(appContext)
    }

    /** Library opened: frequent pull (see [onScreenOpen]). */
    fun onLibraryOpen(context: Context) = onScreenOpen(context)

    /** Home / Details / foreground: frequent pull. */
    fun onHomeOpen(context: Context) = onScreenOpen(context)
    fun onDetailsOpen(context: Context) = onScreenOpen(context)
    fun onForeground(context: Context) = onScreenOpen(context)

    /** Frequent-pull trigger: full pull when the last
     *  COMPLETE pull is over [PULL_FRESH_MS] old. Backoff-
     *  gated (a deferred retry is queued, not dropped);
     *  focus-safe: no UI, IO scope only. */
    fun onScreenOpen(context: Context) {
        val appContext = context.applicationContext
        if (!MalAuth.isSignedIn(appContext) || MalAuth.isExpired(appContext)) return
        startWatcher(appContext)
        if (_uiState.value is SyncUiState.Running) return
        val since = System.currentTimeMillis() - MalAuth.lastPullAt(appContext)
        if (since < PULL_FRESH_MS) return
        if (System.currentTimeMillis() - lastPullTriggerMs < 20_000L) return
        lastPullTriggerMs = System.currentTimeMillis()
        if (!autoAllowed()) {
            scheduleDeferredRetry(appContext, full = true)
            return
        }
        appScope.launch {
            runCatching { syncNow(appContext, full = true) }
        }
    }

    /** Debounced push-flush, for callers that just wrote
     *  progress (the AniList push phase). Bursts coalesce:
     *  each call restarts the 5 s timer, so a run of episode
     *  marks becomes ONE push after the last of them. */
    fun requestPush(context: Context) {
        val appContext = context.applicationContext
        if (!MalAuth.isSignedIn(appContext) || MalAuth.isExpired(appContext)) return
        startWatcher(appContext)
        pushJob?.cancel()
        pushJob = appScope.launch {
            delay(PUSH_DEBOUNCE_MS)
            if (autoAllowed()) {
                runCatching { syncNow(appContext, full = false) }
            } else {
                scheduleDeferredRetry(appContext, full = false)
            }
        }
    }

    /** Changes waiting to send (Settings line):
     *  pushable library rows differing from the MAL
     *  baseline, plus unverified MAL deletes.
     *  [includeDeletePending] false for sync
     *  triggers (see malPendingCount). */
    suspend fun pendingCount(
        context: Context,
        includeDeletePending: Boolean = true
    ): Int {
        val appContext = context.applicationContext
        return runCatching {
            val db = AppDatabase.get(appContext)
            val rows = db.library().all().first()
            val deletedIds = if (includeDeletePending) {
                db.anilistSync().all()
                    .filter { it.deletedLocally }
                    .map { it.mediaId }.toSet()
            } else {
                emptySet()
            }
            malPendingCount(
                rows,
                loadSnapshot(appContext),
                loadIdMap(appContext),
                deletedIds,
                includeDeletePending
            )
        }.getOrDefault(0)
    }

    /** Immediate flush (player ON_STOP, 1.23.16): sync
     *  scope, so leaving the player cannot cancel it;
     *  backoff queues deferred via syncNow itself. */
    fun flushPush(context: Context) {
        val appContext = context.applicationContext
        if (!MalAuth.isSignedIn(appContext) ||
            MalAuth.isExpired(appContext)
        ) {
            return
        }
        pushJob?.cancel()
        appScope.launch {
            if (pendingCount(
                    appContext,
                    includeDeletePending = false
                ) > 0
            ) {
                runCatching {
                    syncNow(appContext, full = false)
                }
            }
        }
    }

    private fun startWatcher(context: Context) {
        // Separate guards per job: one dying watcher
        // never duplicates its surviving twin.
        val appContext = context.applicationContext
        if (watcherStarted.compareAndSet(false, true)) {
        appScope.launch {
          try {
            while (true) {
                delay(30_000L)
                if (!MalAuth.isSignedIn(appContext) || MalAuth.isExpired(appContext)) continue
                if (!autoAllowed()) continue
                if (_uiState.value is SyncUiState.Running) continue
                if (System.currentTimeMillis() - MalAuth.lastPullAt(appContext) >= PERIODIC_PULL_MS) {
                    runCatching { syncNow(appContext, full = true) }
                }
            }
          } catch (e: CancellationException) {
              throw e
          } catch (t: Throwable) {
              watcherStarted.set(false)
          }
        }
        }
        if (libraryWatcherStarted.compareAndSet(false, true)) {
        appScope.launch {
          try {
            // Every library write emits here; collectLatest +
            // delay is the debounce (a burst of writes becomes
            // one push-flush 10 s after the last of them, the
            // AniList watcher's own interval). Our own pull
            // writes emit too, but the snapshot already agrees
            // with MAL by then, so that run pushes nothing.
            // This is the after-watching / mark-watched auto
            // push: those writes all land in this table.
            AppDatabase.get(appContext).library().all().collectLatest { rows ->
                delay(WATCH_DEBOUNCE_MS)
                // No bounce: a remote-apply write whose
                // state already agrees with the MAL baseline
                // has nothing to push — do not fetch the
                // whole MAL list just to rediscover that.
                // Any row without a baseline, or differing
                // from it (pushable status / progress), is a
                // real pending change and runs as before.
                val pending = malPendingCount(
                    rows,
                    loadSnapshot(appContext),
                    loadIdMap(appContext),
                    deletedLocallyIds = emptySet(),
                    includeDeletePending = false
                ) > 0
                if (pending &&
                    MalAuth.isSignedIn(appContext) &&
                    !MalAuth.isExpired(appContext)
                ) {
                    if (autoAllowed()) {
                        runCatching { syncNow(appContext, full = false) }
                    } else {
                        // The write still reaches MAL: one
                        // deferred run after the backoff,
                        // instead of waiting for a future
                        // write that may never come.
                        scheduleDeferredRetry(appContext, full = false)
                    }
                }
            }
          } catch (e: CancellationException) {
              throw e
          } catch (t: Throwable) {
              libraryWatcherStarted.set(false)
          }
        }
        }
    }

    /** [manual] = the viewer tapped Sync now (or just signed
     *  in): bypasses the auto backoff. Auto callers leave it
     *  false; during backoff their trigger is queued as one
     *  deferred retry instead of being discarded, and the
     *  recorded summary is left untouched, so the door
     *  keeps showing the real last result. */
    suspend fun syncNow(
        context: Context,
        full: Boolean,
        manual: Boolean = false
    ): String {
        val appContext = context.applicationContext
        if (!MalAuth.isSignedIn(appContext)) {
            return if (MalAuth.hasBrokenToken(appContext)) {
                MAL_BROKEN_TOKEN_LINE
            } else {
                "Not signed in to MyAnimeList"
            }
        }
        if (MalAuth.isExpired(appContext)) return MAL_EXPIRED_LINE
        if (!manual && !autoAllowed()) {
            // Not discarded: one coalesced run is queued
            // for the moment the backoff expires. The
            // recorded summary is left untouched, so the
            // door keeps showing the real last result.
            scheduleDeferredRetry(appContext, full)
            return MalAuth.lastSyncSummary(appContext) ?: MAL_RATE_LIMIT_LINE
        }
        if (!runMutex.tryLock()) {
            val prev = followUpFull
            followUpFull = (prev == true) || full
            followUpManual = followUpManual || manual
            return (_uiState.value as? SyncUiState.Running)?.text
                ?: "Sync already running"
        }
        try {
            return runSync(appContext, full)
        } catch (e: CancellationException) {
            _uiState.value = SyncUiState.Idle
            throw e
        } catch (t: Throwable) {
            // Never leave the door (and every auto trigger
            // gated on Running) wedged by an unexpected
            // failure: record it as a failed run instead.
            noteFailure()
            MalAuth.recordSync(
                appContext, MAL_NO_CONNECTION_LINE,
                MalAuth.lastSyncAt(appContext)
            )
            _uiState.value = SyncUiState.Done(MAL_NO_CONNECTION_LINE)
            return MAL_NO_CONNECTION_LINE
        } finally {
            runMutex.unlock()
            val follow = followUpFull
            val followManual = followUpManual
            followUpFull = null
            followUpManual = false
            if (follow != null) {
                // A queued manual follow-up never
                // hammers straight after a fresh 429:
                // backoff defers it like any auto run.
                if (autoAllowed()) {
                    appScope.launch {
                        runCatching {
                            syncNow(appContext, follow, manual = followManual)
                        }
                    }
                } else {
                    scheduleDeferredRetry(appContext, follow)
                }
            } else if (!autoAllowed()) {
                // Offline/429 delayed retry: pending
                // changes retry once backoff expires,
                // coalesced — never an immediate loop.
                appScope.launch {
                    if (pendingCount(
                            appContext,
                            includeDeletePending = false
                        ) > 0
                    ) {
                        scheduleDeferredRetry(
                            appContext, full = false
                        )
                    }
                }
            }
        }
    }

    private suspend fun runSync(context: Context, full: Boolean): String {
        val db = AppDatabase.get(context)
        _uiState.value = SyncUiState.Running(
            if (full) "Syncing with MyAnimeList…"
            else "Sending your changes to MyAnimeList…"
        )

        // Account + local generations BEFORE any network: a
        // row the viewer changes while the list is being
        // fetched must be spared by reconcile and by
        // absence-deletion, and a different account signing
        // in mid-run aborts the run instead of inheriting
        // this run's snapshot.
        val runAccountUserId = MalAuth.userId(context)
        val allLocal = db.library().all().first()
        val localEntries = allLocal.filter { it.mediaId > 0 }
        val idMap = loadIdMap(context).toMutableMap()
        val snapshot = loadSnapshot(context).toMutableMap()

        // Baseline account binding: saveSession/signOut clear
        // the snapshot on a recorded account change, so a
        // snapshot whose recorded owner is a DIFFERENT
        // account arrived by some other road and is never
        // trusted — its absent shows are neither deleted nor
        // re-created this run, and the snapshot is rebuilt
        // from shows actually seen. An unrecorded owner is
        // the legacy pre-binding snapshot of this same
        // account; it is trusted (absence still passes the
        // sanity threshold) and bound at save time below.
        val snapshotOwnerMismatch = snapshot.isNotEmpty() &&
            MalAuth.baselineOwnerHash(context) != null &&
            (runAccountUserId == null ||
                !MalAuth.baselinesBelongTo(context, runAccountUserId))
        val untrustedSnapshotIds = if (snapshotOwnerMismatch) {
            snapshot.keys.toSet()
        } else {
            emptySet()
        }
        if (snapshotOwnerMismatch) snapshot.clear()

        var updated = 0
        var added = 0
        var pushed = 0
        var failed = 0
        var alreadyAgree = 0
        var conflicts = 0
        var decreasesKept = 0
        var deletePending = 0
        var rateLimited = false
        var accountChangedMidRun = false

        // One push, honouring the rate-limit stop: after a
        // 429 nothing else is pushed this run. Returns the
        // baseline MAL now holds (from its response), or
        // null when the push did not land.
        suspend fun tryPush(
            malId: Int,
            row: LibraryEntry
        ): MalBaseline? {
            if (runAccountUserId != null &&
                MalAuth.userId(context) != runAccountUserId
            ) {
                accountChangedMidRun = true
                failed++
                return null
            }
            if (rateLimited) {
                failed++
                return null
            }
            return when (val result = pushOne(context, malId, row)) {
                is MalApi.PushResult.Ok -> {
                    pushed++
                    MalBaseline(
                        status = result.localStatus
                            ?: pushableStatus(
                                row.status, row.watchedEpisode,
                                row.totalEpisodes
                            ),
                        progress = result.progress ?: row.watchedEpisode,
                        stampMs = result.updatedAtMs,
                        totalEpisodes = row.totalEpisodes
                    )
                }
                MalApi.PushResult.RateLimited -> {
                    rateLimited = true
                    failed++
                    null
                }
                MalApi.PushResult.Failed -> {
                    failed++
                    null
                }
            }
        }

        // Prepare a row for pushing: refresh the total when
        // COMPLETED is unverified, heal the local row to the
        // pushable status (never push completed against an
        // unknown/unverified total — MAL inflates watched
        // to its total), and return the row as stored.
        suspend fun preparePushRow(row: LibraryEntry): LibraryEntry {
            var prepared = row
            if (prepared.status == "COMPLETED" &&
                pushableStatus(
                    prepared.status, prepared.watchedEpisode,
                    prepared.totalEpisodes
                ) != "COMPLETED"
            ) {
                val refreshed = refreshTotal(prepared.mediaId)
                if (refreshed != null &&
                    refreshed != prepared.totalEpisodes
                ) {
                    prepared = prepared.copy(totalEpisodes = refreshed)
                }
            }
            val pushable = pushableStatus(
                prepared.status, prepared.watchedEpisode,
                prepared.totalEpisodes
            )
            if (pushable != prepared.status ||
                prepared.totalEpisodes != row.totalEpisodes
            ) {
                prepared = prepared.copy(
                    status = pushable,
                    updatedAt = System.currentTimeMillis()
                )
                LibraryStore(db).upsertRemote(prepared)
                prepared = db.library().get(prepared.mediaId) ?: prepared
            }
            return prepared
        }

        val unmatchedLocal = allLocal.count { it.mediaId < 0 }
        val libraryIds = localEntries.map { it.mediaId }.toMutableSet()
        val historyOnly = runCatching {
            db.history().all().first()
                .map { it.mediaId }
                .filter { it > 0 && it !in libraryIds }
                .distinct().size
        }.getOrDefault(0)

        // Deliberate-decrease exemption: a push-flush whose
        // pending changes are ALL decreases against their
        // baselines pushes WITHOUT pulling first — the pull
        // is exactly what used to resurrect unticked
        // episodes before the decrease could be sent. Mixed
        // or baseline-less changes take the normal road,
        // where the three-way merge protects the decrease.
        if (!full && !snapshotOwnerMismatch) {
            val pending = localEntries.filter { local ->
                val baseline = snapshot[local.mediaId]
                baseline == null ||
                    baseline.progress != local.watchedEpisode ||
                    (baseline.status != local.status &&
                        baseline.status != pushableStatus(
                            local.status, local.watchedEpisode,
                            local.totalEpisodes
                        ))
            }
            val decreaseOnly = pending.isNotEmpty() &&
                pending.all { local ->
                    isDeliberateDecrease(
                        snapshot[local.mediaId]?.progress,
                        local.watchedEpisode
                    ) && snapshot[local.mediaId]?.status ==
                        pushableStatus(
                            local.status, local.watchedEpisode,
                            local.totalEpisodes
                        ) && (idMap[local.mediaId] ?: 0) > 0
                }
            if (decreaseOnly) {
                for (local in pending) {
                    val live = db.library().get(local.mediaId)
                    if (live == null ||
                        live.updatedAt != local.updatedAt
                    ) {
                        continue
                    }
                    val row = preparePushRow(live)
                    val baseline = tryPush(idMap.getValue(local.mediaId), row)
                    if (baseline != null) {
                        snapshot[local.mediaId] = baseline
                        decreasesKept++
                    }
                }
                saveIdMap(context, idMap)
                saveSnapshot(context, snapshot)
                if (runAccountUserId != null) {
                    MalAuth.recordBaselineAccount(context, runAccountUserId)
                }
                val summary = malSyncSummary(
                    updated = 0, added = 0, pushed = pushed,
                    alreadyAgree = localEntries.size - pending.size,
                    libraryShows = localEntries.size,
                    noMalId = 0, unchecked = 0,
                    unmatchedLocal = unmatchedLocal,
                    historyOnly = historyOnly,
                    malOnlyUnmatched = 0,
                    importLookupFailed = false,
                    failed = failed, rateLimited = rateLimited
                )
                Diagnostics.record(
                    db, "MyAnimeList", "mal", "Sync", summary,
                    "decreaseOnlyPush=true pushed=$pushed failed=$failed " +
                        "decreasesKept=$decreasesKept"
                )
                if (failed == 0) {
                    MalAuth.recordPush(context, System.currentTimeMillis())
                    noteSuccess()
                    MalAuth.recordSync(
                        context, summary, System.currentTimeMillis()
                    )
                } else {
                    noteFailure(rateLimited = rateLimited)
                    MalAuth.recordSync(
                        context, summary, MalAuth.lastSyncAt(context)
                    )
                }
                _uiState.value = SyncUiState.Done(summary)
                return summary
            }
        }

        val malList = when (val result = MalApi.fetchMyList(context)) {
            is MalApi.ListResult.Ok -> result.entries
            is MalApi.ListResult.Failed -> {
                noteFailure(rateLimited = result.plainLine == MAL_RATE_LIMIT_LINE)
                Diagnostics.record(
                    db, "MyAnimeList", "mal", "Sync", result.plainLine, result.detail
                )
                // Failure line for the door; the pull throttle
                // keys off the last SUCCESS, so preserve it.
                MalAuth.recordSync(context, result.plainLine, MalAuth.lastSyncAt(context))
                _uiState.value = SyncUiState.Done(result.plainLine)
                return result.plainLine
            }
        }

        if (runAccountUserId != null &&
            MalAuth.userId(context) != runAccountUserId
        ) {
            val line =
                "The MyAnimeList account changed during sync — nothing was changed here"
            Diagnostics.record(
                db, "MyAnimeList", "mal", "Sync", line,
                "Account changed while the list was being pulled; reconcile aborted"
            )
            MalAuth.recordSync(context, line, MalAuth.lastSyncAt(context))
            _uiState.value = SyncUiState.Done(line)
            return line
        }

        // fetchMyList is all-pages-or-failure, so reaching
        // here means the pull is COMPLETE: stamp it before
        // reconciling, whatever the push side then does. A
        // partial pull reconciles nothing and deletes
        // nothing — it never reaches this point.
        MalAuth.recordPull(context, System.currentTimeMillis())

        val lookupFailed = resolveIdMap(
            context, localEntries.map { it.mediaId }, idMap, full
        )
        val primaryIsMal = MalAuth.primaryTracker(context) == MalAuth.TRACKER_MAL
        val aniListConnected = AniListAuth.isSignedIn(context) &&
            !AniListAuth.isExpired(context)

        var noMalId = 0
        var unchecked = 0
        var removedOnMal = 0
        val localMalIds = mutableSetOf<Int>()

        // Completeness sanity for absence-deletion (shared
        // threshold with AniList): a large share of baselined
        // shows suddenly absent is a suspect answer, never a
        // mass deletion.
        val baselinedLocal = localEntries.filter {
            snapshot.containsKey(it.mediaId) &&
                (idMap[it.mediaId] ?: 0) > 0
        }
        val baselinedAbsentCount = baselinedLocal.count {
            malList[idMap[it.mediaId]] == null
        }
        val absenceSane = absenceDeletionSane(
            baselinedLocal.size, baselinedAbsentCount
        )
        if (primaryIsMal && baselinedAbsentCount > 0 && !absenceSane) {
            Diagnostics.record(
                db, "MyAnimeList", "mal", "Sync",
                "MyAnimeList's list looked incomplete — nothing was removed here",
                "$baselinedAbsentCount of ${baselinedLocal.size} baselined shows were absent from the pulled list; absence was not applied"
            )
        }

        for (local in localEntries) {
            // Generation race: the row changed (or was
            // deleted) after the pre-network snapshot —
            // during the fetch. Leave it entirely to the
            // next pull: never push its stale state, never
            // overwrite it, never absence-delete it.
            val liveRow = db.library().get(local.mediaId)
            if (liveRow == null || liveRow.updatedAt != local.updatedAt) {
                continue
            }
            val malId = idMap[local.mediaId]?.takeIf { it > 0 }
            if (malId == null) {
                // Distinguish "AniList says no MAL listing"
                // (cached 0) from "couldn't ask this run"
                // (absent) — different plain words, and the
                // second must never read as a clean success.
                if (idMap[local.mediaId] == 0) noMalId++ else unchecked++
                continue
            }
            localMalIds += malId
            val remote = malList[malId]
            if (remote == null) {
                // Not on the MAL list after a complete pull.
                // A baseline means it WAS on MAL and was
                // removed there:
                //  - MAL primary: tracker-first — clear the
                //    local row too (LibraryStore leaves the
                //    AniList tombstone, so the removal
                //    converges to both), unless the row
                //    changed during this pull, the list came
                //    back empty, the absence sanity gate
                //    tripped, or identity lookup failed (a
                //    partial identity pull deletes nothing).
                //  - MAL secondary: respect the removal,
                //    keep the row, re-add only after a local
                //    change against the baseline.
                // No baseline: auto-create on MAL — the pull
                // above already proved it absent, so creation
                // cannot overwrite another device's entry.
                if (local.mediaId in untrustedSnapshotIds) {
                    removedOnMal++
                    continue
                }
                val baseline = snapshot[local.mediaId]
                if (baseline != null && primaryIsMal) {
                    val current = db.library().get(local.mediaId)
                    if (malList.isNotEmpty() && absenceSane &&
                        !lookupFailed &&
                        current != null &&
                        current.updatedAt == local.updatedAt
                    ) {
                        LibraryStore(db).delete(local.mediaId)
                        snapshot.remove(local.mediaId)
                    }
                    removedOnMal++
                    continue
                }
                val localChanged = baseline == null ||
                    baseline.progress != local.watchedEpisode ||
                    (baseline.status != local.status &&
                        baseline.status != pushableStatus(
                            local.status, local.watchedEpisode,
                            local.totalEpisodes
                        ))
                if (!localChanged) {
                    removedOnMal++
                    continue
                }
                val row = preparePushRow(local)
                val pushedBaseline = tryPush(malId, row)
                if (pushedBaseline != null) {
                    snapshot[local.mediaId] = pushedBaseline
                }
                continue
            }

            // ----- Three-way merge against the baseline -----
            val rawRemoteStatus = remote.localStatus
            if (rawRemoteStatus == null) {
                unchecked++
                continue
            }
            val baseline = snapshot[local.mediaId]
            // Total refresh rides every pull (MAL
            // num_episodes), falling back to the baseline's
            // and then the local total.
            val total = remote.totalEpisodes
                ?: baseline?.totalEpisodes
                ?: local.totalEpisodes
            val remoteStatusForMerge = malPullStatus(
                local.status,
                effectiveWatchStatus(
                    rawRemoteStatus, remote.progress, total
                )
            )
            val localDirtyHint =
                db.anilistSync().get(local.mediaId)?.dirty == true ||
                    (baseline != null &&
                        (baseline.progress != local.watchedEpisode ||
                            baseline.status != local.status))
            // Status is the primary tracker's call: AniList
            // primary + connected keeps the local (AniList-
            // aligned) status and pushes it to MAL for
            // convergence; otherwise status merges three-way
            // like progress. Baseline status is judged in
            // the same healed/guarded form as the remote.
            val statusMerge =
                if (!primaryIsMal && aniListConnected) {
                    FieldMerge(
                        effectiveWatchStatus(
                            local.status, local.watchedEpisode, total
                        ),
                        conflict = false, localWon = true
                    )
                } else {
                    mergeField(
                        baseline = baseline?.let {
                            malPullStatus(
                                local.status,
                                effectiveWatchStatus(
                                    it.status, it.progress, total
                                )
                            )
                        },
                        local = local.status,
                        remote = remoteStatusForMerge,
                        localStampMs = local.updatedAt,
                        remoteStampMs = remote.updatedAtMs,
                        localDirty = localDirtyHint
                    )
                }
            val progressMerge = mergeField(
                baseline = baseline?.progress,
                local = local.watchedEpisode,
                remote = remote.progress,
                localStampMs = local.updatedAt,
                remoteStampMs = remote.updatedAtMs,
                localDirty = localDirtyHint
            )
            if (statusMerge.conflict || progressMerge.conflict) {
                conflicts++
            }
            if (isDeliberateDecrease(
                    baseline?.progress, local.watchedEpisode
                ) && progressMerge.value == local.watchedEpisode &&
                remote.progress != local.watchedEpisode
            ) {
                decreasesKept++
            }
            val resultProgress = progressMerge.value
            val resultStatus = effectiveWatchStatus(
                statusMerge.value, resultProgress, total
            )
            // Differs from what MAL HOLDS (raw status /
            // progress): a healed partial COMPLETED differs
            // and re-pushes; agreement with MAL's own
            // COMPLETED at unknown total is clean and is
            // never downgraded on a guess.
            val differsFromRemote = resultStatus != rawRemoteStatus ||
                resultProgress != remote.progress
            val differsFromLocal = resultStatus != local.status ||
                resultProgress != local.watchedEpisode
            val seenBaseline = MalBaseline(
                status = rawRemoteStatus,
                progress = remote.progress,
                stampMs = remote.updatedAtMs,
                totalEpisodes = total
            )
            val merged = local.copy(
                status = resultStatus,
                watchedEpisode = resultProgress,
                totalEpisodes = total ?: local.totalEpisodes,
                // CW ordering: agreement with MAL raises
                // lastWatched to MAL's stamp (watched on the
                // other device surfaces in real order); a
                // local winner keeps its own stamp.
                lastWatched = if (!differsFromRemote) {
                    maxOf(local.lastWatched, remote.updatedAtMs)
                } else {
                    local.lastWatched
                },
                updatedAt = if (differsFromLocal) {
                    maxOf(local.updatedAt, remote.updatedAtMs)
                } else {
                    local.updatedAt
                }
            )
            if (merged != local) {
                // Remote-apply road: AniList dirty only on a
                // real difference from its baseline — no
                // bounce back into the other tracker.
                LibraryStore(db).upsertRemote(merged)
                if (differsFromLocal) updated++
            }
            if (!differsFromRemote) {
                snapshot[local.mediaId] = seenBaseline
                if (!differsFromLocal) alreadyAgree++
                continue
            }
            // Result differs from MAL: push it. preparePushRow
            // heals an unverified COMPLETED to WATCHING
            // first; when that healed form already agrees
            // with MAL, no push is owed at all.
            val stored = db.library().get(local.mediaId) ?: merged
            val row = preparePushRow(stored)
            if (pushableStatus(
                    row.status, row.watchedEpisode, row.totalEpisodes
                ) == rawRemoteStatus &&
                row.watchedEpisode == remote.progress
            ) {
                snapshot[local.mediaId] = seenBaseline
                continue
            }
            val pushedBaseline = tryPush(malId, row)
            // Baseline advances to the remote just seen even
            // when the push failed: next run merges local-
            // changed / remote-unchanged and retries the
            // same winner instead of re-litigating it.
            snapshot[local.mediaId] = pushedBaseline ?: seenBaseline
        }

        var malOnlyUnmatched = 0
        var importLookupFailed = false
        if (accountChangedMidRun ||
            (runAccountUserId != null &&
                MalAuth.userId(context) != runAccountUserId)
        ) {
            // The account changed under this run: do not
            // import the old account's list, and do not save
            // this run's id map / snapshot into the new
            // account's store.
            val line =
                "The MyAnimeList account changed during sync — sending stopped"
            Diagnostics.record(
                db, "MyAnimeList", "mal", "Sync", line,
                "Account changed during reconcile; import and snapshot save aborted"
            )
            MalAuth.recordSync(context, line, MalAuth.lastSyncAt(context))
            _uiState.value = SyncUiState.Done(line)
            return line
        }
        if (full) {
            // Import shows that are only on MAL (never the
            // reverse-delete: absence here deletes nothing).
            val malOnlyIds = malList.keys.filter { it !in localMalIds }
            if (malOnlyIds.isNotEmpty()) {
                val lookup = AniListApi.mediaByMalIds(malOnlyIds)
                importLookupFailed = lookup.lookupFailed
                val seenMalIds = mutableSetOf<Int>()
                val importedIds = mutableSetOf<Int>()
                for (media in lookup.media) {
                    val malId = media.idMal?.takeIf { it > 0 } ?: continue
                    val remote = malList[malId] ?: continue
                    if (media.id <= 0) continue
                    // Record the match BEFORE the already-local
                    // skip (re-check fix 1.21.0): a MAL-only id
                    // AniList resolves to a show already in the
                    // library is MATCHED, not unmatched — and
                    // the id map heals, so the next run
                    // reconciles that show instead of skipping
                    // it as unchecked forever.
                    seenMalIds += malId
                    idMap[media.id] = malId
                    if (media.id in libraryIds || media.id in importedIds) continue
                    importedIds += media.id
                    val total = media.episodes ?: remote.totalEpisodes
                    // Local delete pending: MAL delete is
                    // unverified and is never faked, so the
                    // tombstone blocks re-import until the
                    // show is removed on MAL itself. The
                    // baseline is recorded so the pending
                    // delete is counted, not hidden.
                    if (db.anilistSync().get(media.id)?.deletedLocally == true) {
                        snapshot[media.id] = MalBaseline(
                            status = remote.localStatus ?: "PLANNING",
                            progress = remote.progress,
                            stampMs = remote.updatedAtMs,
                            totalEpisodes = total
                        )
                        continue
                    }
                    val entry = LibraryEntry(
                        mediaId = media.id,
                        title = media.titleText(),
                        coverUrl = media.coverUrl(),
                        status = remote.localStatus?.let {
                            effectiveWatchStatus(
                                it, remote.progress, total
                            )
                        } ?: "PLANNING",
                        watchedEpisode = remote.progress,
                        totalEpisodes = total,
                        score = null,
                        // lastWatched is the Continue Watching /
                        // library-ordering key. A watching /
                        // repeating / planning-partial show
                        // earns MAL's own stamp even at
                        // progress 0 (started on the other
                        // device: recent earns the CW card,
                        // old does not flood it); "now" only
                        // when MAL sent no stamp AND progress
                        // proves it was actually watched.
                        lastWatched = if (
                            remote.localStatus == "WATCHING" ||
                            remote.localStatus == "REPEATING" ||
                            (remote.localStatus == "PLANNING" &&
                                remote.progress > 0)
                        ) {
                            remote.updatedAtMs.takeIf { it > 0L }
                                ?: if (remote.progress > 0) {
                                    System.currentTimeMillis()
                                } else {
                                    0L
                                }
                        } else {
                            0L
                        },
                        updatedAt = remote.updatedAtMs.takeIf { it > 0L }
                            ?: System.currentTimeMillis()
                    )
                    // Generation race: a row created locally
                    // during the lookup is the viewer's, not
                    // an import target — never overwrite it.
                    if (db.library().get(media.id) != null) continue
                    LibraryStore(db).upsertRemote(entry)
                    libraryIds += media.id
                    // Baseline = raw MAL state even when the
                    // import healed a partial COMPLETED: the
                    // next merge sees local-healed vs
                    // baseline-completed, remote unchanged,
                    // and pushes the heal.
                    snapshot[media.id] = MalBaseline(
                        status = remote.localStatus ?: entry.status,
                        progress = remote.progress,
                        stampMs = remote.updatedAtMs,
                        totalEpisodes = total
                    )
                    added++
                }
                // MAL shows AniList could not cross-list (or
                // the lookup failed): counted, never silent.
                malOnlyUnmatched = malOnlyIds.count { it !in seenMalIds }
            }
        }

        // Snapshot housekeeping: a baselined show no longer
        // in the library and no longer on MAL is done —
        // drop its baseline. Still on MAL with a local
        // tombstone = a delete MAL cannot be asked to do
        // (unverified): counted as pending, never faked.
        for (mediaId in snapshot.keys.toList()) {
            if (mediaId in libraryIds) continue
            val malId = idMap[mediaId]?.takeIf { it > 0 } ?: continue
            if (malList[malId] == null) {
                snapshot.remove(mediaId)
            } else if (
                db.anilistSync().get(mediaId)?.deletedLocally == true
            ) {
                deletePending++
            }
        }

        saveIdMap(context, idMap)
        saveSnapshot(context, snapshot)
        // The snapshot now on disk was built under this
        // account; bind it so a later account change is
        // recognised even if it bypasses saveSession.
        if (runAccountUserId != null) {
            MalAuth.recordBaselineAccount(context, runAccountUserId)
        }

        // lookupFailed too (final re-check fix 1.21.0):
        // GraphQL errors with partial data can resolve every
        // show (unchecked == 0) yet the run is not clean —
        // stamping a fresh success would throttle the next
        // pull for 6 h on an incomplete answer.
        val incomplete = failed > 0 || unchecked > 0 ||
            lookupFailed || importLookupFailed
        val summary = malSyncSummary(
            updated = updated,
            added = added,
            pushed = pushed,
            alreadyAgree = alreadyAgree,
            libraryShows = localEntries.size,
            noMalId = noMalId,
            unchecked = unchecked,
            unmatchedLocal = unmatchedLocal,
            historyOnly = historyOnly,
            malOnlyUnmatched = malOnlyUnmatched,
            importLookupFailed = importLookupFailed,
            failed = failed,
            rateLimited = rateLimited,
            removedOnMal = removedOnMal,
            lookupFailed = lookupFailed,
            conflicts = conflicts,
            deletePending = deletePending
        )
        Diagnostics.record(
            db, "MyAnimeList", "mal", "Sync", summary,
            "full=$full library=${localEntries.size} synthetic=$unmatchedLocal " +
                "historyOnly=$historyOnly malList=${malList.size} " +
                "updated=$updated added=$added pushed=$pushed agree=$alreadyAgree " +
                "noMalId=$noMalId unchecked=$unchecked removedOnMal=$removedOnMal " +
                "malOnlyUnmatched=$malOnlyUnmatched failed=$failed " +
                "rateLimited=$rateLimited lookupFailed=$lookupFailed " +
                "importLookupFailed=$importLookupFailed primaryIsMal=$primaryIsMal " +
                "conflicts=$conflicts decreasesKept=$decreasesKept " +
                "deletePending=$deletePending"
        )
        if (failed == 0) {
            MalAuth.recordPush(context, System.currentTimeMillis())
        }
        if (incomplete) {
            // Not a clean success: keep the last-success
            // stamp so the next app-open / library-open pull
            // retries, and back auto runs off.
            noteFailure(rateLimited = rateLimited)
            MalAuth.recordSync(context, summary, MalAuth.lastSyncAt(context))
        } else {
            noteSuccess()
            MalAuth.recordSync(context, summary, System.currentTimeMillis())
        }
        _uiState.value = SyncUiState.Done(summary)
        return summary
    }

    /** One push, paced so a large first sync stays polite to
     *  MAL's rate limits. Never pushes completed against an
     *  unknown/unverified total (MAL inflates watched to
     *  the total) — the caller heals/refreshes first, this
     *  is the last-line guard. */
    private suspend fun pushOne(
        context: Context,
        malId: Int,
        local: LibraryEntry
    ): MalApi.PushResult {
        val result = MalApi.pushStatus(
            context, malId,
            pushableStatus(
                local.status, local.watchedEpisode,
                local.totalEpisodes
            ),
            local.watchedEpisode
        )
        delay(PUSH_GAP_MS)
        return result
    }

    // ---- Id map + snapshot persistence (JSON in MalAuth) ----

    private fun loadIdMap(context: Context): Map<Int, Int> {
        val json = MalAuth.idMapJson(context) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            val out = mutableMapOf<Int, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                key.toIntOrNull()?.let { out[it] = obj.optInt(key, 0) }
            }
            out
        }.getOrDefault(emptyMap())
    }

    private fun saveIdMap(context: Context, map: Map<Int, Int>) {
        val obj = JSONObject()
        for ((aniListId, malId) in map) obj.put(aniListId.toString(), malId)
        MalAuth.saveIdMapJson(context, obj.toString())
    }

    /** Fill [idMap] for [aniListIds] from AniList's idMal.
     *  Cached positives are trusted; cached zeros ("AniList
     *  lists no MAL id") are rechecked on full syncs only, and
     *  an AniList failure caches nothing. Returns true when
     *  the lookup itself failed (some shows stay unchecked). */
    private suspend fun resolveIdMap(
        context: Context,
        aniListIds: List<Int>,
        idMap: MutableMap<Int, Int>,
        full: Boolean
    ): Boolean {
        val missing = aniListIds.distinct().filter { id ->
            val cached = idMap[id]
            cached == null || (full && cached == 0)
        }
        if (missing.isEmpty()) return false
        val lookup = AniListApi.malIdsByAniListIds(missing)
        for ((aniListId, malId) in lookup.ids) {
            idMap[aniListId] = malId ?: 0
        }
        return lookup.lookupFailed
    }

    private fun loadSnapshot(context: Context): Map<Int, MalBaseline> {
        val json = MalAuth.pushedSnapshotJson(context) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            val out = mutableMapOf<Int, MalBaseline>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val mediaId = key.toIntOrNull() ?: continue
                MalBaseline.parse(obj.optString(key))
                    ?.let { out[mediaId] = it }
            }
            out
        }.getOrDefault(emptyMap())
    }

    private fun saveSnapshot(
        context: Context,
        snapshot: Map<Int, MalBaseline>
    ) {
        val obj = JSONObject()
        for ((aniListId, baseline) in snapshot) {
            obj.put(aniListId.toString(), baseline.format())
        }
        MalAuth.savePushedSnapshotJson(context, obj.toString())
    }
}

/**
 * The MAL sync summary in plain words (1.20.1). Every skip
 * reason is counted out loud: a run that changed nothing
 * says WHY (already matching / empty library / unmatched /
 * couldn't check), never a bare silent zero. Pure, so unit
 * tests pin the wording.
 */
fun malSyncSummary(
    updated: Int,
    added: Int,
    pushed: Int,
    alreadyAgree: Int,
    libraryShows: Int,
    noMalId: Int,
    unchecked: Int,
    unmatchedLocal: Int,
    historyOnly: Int,
    malOnlyUnmatched: Int,
    importLookupFailed: Boolean,
    failed: Int,
    rateLimited: Boolean,
    removedOnMal: Int = 0,
    lookupFailed: Boolean = false,
    conflicts: Int = 0,
    deletePending: Int = 0
): String {
    fun shows(n: Int): String = if (n == 1) "1 show" else "$n shows"
    val parts = mutableListOf<String>()
    if (updated == 0 && added == 0 && pushed == 0) {
        when {
            libraryShows == 0 && malOnlyUnmatched == 0 ->
                parts += "your library is empty, so there was nothing to send"
            alreadyAgree > 0 ->
                parts += "everything already matches MyAnimeList " +
                    "(${shows(alreadyAgree)} checked)"
            else ->
                parts += "nothing changed"
        }
    } else {
        parts += "$updated updated here, $added added from " +
            "MyAnimeList, $pushed sent to MyAnimeList"
    }
    if (noMalId > 0) {
        parts += "${shows(noMalId)} couldn't be matched to " +
            "MyAnimeList, so ${if (noMalId == 1) "it was" else "they were"} skipped"
    }
    if (unchecked > 0) {
        parts += "${shows(unchecked)} couldn't be checked " +
            "just now — will try again"
    }
    if (unmatchedLocal > 0) {
        parts += "${shows(unmatchedLocal)} in your library " +
            "${if (unmatchedLocal == 1) "isn't" else "aren't"} matched " +
            "to AniList yet, so ${if (unmatchedLocal == 1) "it" else "they"} " +
            "can't sync to MyAnimeList"
    }
    if (historyOnly > 0) {
        parts += "${shows(historyOnly)} you've watched " +
            "${if (historyOnly == 1) "isn't" else "aren't"} in your " +
            "library, so ${if (historyOnly == 1) "it wasn't" else "they weren't"} sent"
    }
    if (malOnlyUnmatched > 0) {
        parts += if (importLookupFailed) {
            "${shows(malOnlyUnmatched)} on MyAnimeList couldn't " +
                "be checked just now — will try again"
        } else {
            "${shows(malOnlyUnmatched)} on MyAnimeList couldn't " +
                "be matched here, so ${if (malOnlyUnmatched == 1) "it was" else "they were"} skipped"
        }
    }
    // Errors arrived but everything still matched (final
    // re-check fix 1.21.0), either direction: resolve
    // errors with no unchecked shows, or import errors
    // with no unmatched MAL shows. The counted clauses
    // above already cover the counted cases; this one
    // keeps "everything already matches" honest.
    if ((lookupFailed && unchecked == 0) ||
        (importLookupFailed && malOnlyUnmatched == 0)
    ) {
        parts += "couldn't check everything just now — will try again"
    }
    if (removedOnMal > 0) {
        parts += "${shows(removedOnMal)} you removed on " +
            "MyAnimeList ${if (removedOnMal == 1) "was" else "were"} " +
            "left as ${if (removedOnMal == 1) "it is" else "they are"} here"
    }
    if (conflicts > 0) {
        parts += "${shows(conflicts)} changed on MyAnimeList and here — " +
            "the newer change was kept"
    }
    if (deletePending > 0) {
        parts += "${shows(deletePending)} you removed here " +
            "${if (deletePending == 1) "is" else "are"} still on " +
            "MyAnimeList — remove ${if (deletePending == 1) "it" else "them"} " +
            "there too"
    }
    if (failed > 0) {
        parts += if (rateLimited) {
            "MyAnimeList asked the app to slow down — " +
                "${shows(failed)} saved here and will be sent later"
        } else {
            "${shows(failed)} couldn't be sent — saved here " +
                "and will be tried again"
        }
    }
    return "Last synced with MyAnimeList — " + parts.joinToString("; ")
}
