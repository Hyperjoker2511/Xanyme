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
import okhttp3.Request
import org.json.JSONObject

/**
 * MyAnimeList API + sync (Round 1). AniList stays the default
 * primary tracker; MAL is an optional second login. When both
 * are connected, progress/status push to BOTH, and on conflict
 * the HIGHER episode progress wins (owner ruling 2026-12-11).
 *
 * Identity bridge: the library keys by AniList id, MAL keys by
 * MAL id, AniList's `idMal` field maps between them (see
 * AniListApi.malIdsByAniListIds / mediaByMalIds). A show AniList
 * does not cross-list simply cannot sync to MAL; it stays local
 * (and on AniList) untouched.
 *
 * Safety shape, deliberately simpler than the AniList engine:
 *  - Pull NEVER deletes local data. A show removed on MAL stays
 *    in the local library; it is only re-added to MAL if the
 *    viewer changes it here afterwards.
 *  - Local writes from a pull go through LibraryStore, the one
 *    choke point, so a higher MAL progress also marks the entry
 *    dirty for AniList — both trackers converge on the higher
 *    number instead of fighting.
 *  - A persisted snapshot of the last state known to agree with
 *    MAL keeps push-flushes to real changes only.
 *  - Tokens never reach logs or Diagnostics (status/detail
 *    strings only), mirroring AniListAuth's discipline.
 */

const val MAL_EXPIRED_LINE =
    "Your MyAnimeList sign-in has expired — sign in again to keep syncing"
const val MAL_NO_CONNECTION_LINE =
    "Couldn't reach MyAnimeList — your changes are saved here and will sync later"
const val MAL_PARTIAL_PUSH_LINE =
    "Some shows couldn't be updated on MyAnimeList — they're saved here and will be tried again"

/** Local status → MAL `my_list_status` status. */
fun mapLocalStatusToMal(local: String): String? = when (local) {
    "WATCHING" -> "watching"
    "PLANNING" -> "plan_to_watch"
    "COMPLETED" -> "completed"
    "ON_HOLD" -> "on_hold"
    "DROPPED" -> "dropped"
    else -> null
}

/** MAL list status → local status. */
fun mapMalStatusToLocal(mal: String): String? = when (mal) {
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
    suspend fun exchangeCodeAndSignIn(
        context: Context,
        code: String,
        verifier: String
    ): SignInResult = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("client_id", MalAuth.CLIENT_ID)
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("code_verifier", verifier)
            .add("redirect_uri", MalAuth.REDIRECT_URI)
            .build()
        val tokens = when (val result = postToken(form)) {
            is TokenResult.Ok -> result.tokens
            is TokenResult.Failed -> return@withContext SignInResult.Failed(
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
            return@withContext SignInResult.Failed(
                plainLine = "MyAnimeList didn't confirm the sign-in — try again",
                detail = "GET /users/@me answered HTTP ${me.httpStatus ?: "none"}"
            )
        }
        MalAuth.saveSession(
            context = context,
            accessToken = tokens.accessToken,
            refreshToken = tokens.refreshToken,
            expiresInSeconds = tokens.expiresInSeconds,
            userId = userId,
            username = username
        )
        SignInResult.Ok(userId, username)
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
                if (result.detail.startsWith("Token endpoint answered HTTP 4")) {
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

    /** One MAL list entry, already mapped to local status words. */
    data class MalListEntry(
        val malId: Int,
        val localStatus: String?,
        val progress: Int
    )

    sealed interface ListResult {
        data class Ok(val entries: Map<Int, MalListEntry>) : ListResult
        data class Failed(val plainLine: String, val detail: String) : ListResult
    }

    /** The viewer's whole MAL anime list (paged, 1,000 at a
     *  time). All pages or failure — reconciling against a
     *  partial list would misread absence. */
    suspend fun fetchMyList(context: Context): ListResult {
        var token = freshAccessToken(context)
            ?: return ListResult.Failed(MAL_EXPIRED_LINE, "No usable MAL token")
        var url: String? =
            "$API_BASE/users/@me/animelist?fields=list_status&limit=1000&nsfw=true"
        val entries = LinkedHashMap<Int, MalListEntry>()
        var retriedAfterRefresh = false
        while (url != null) {
            val result = getWithToken(url, token)
            if (result.httpStatus == 401 && !retriedAfterRefresh) {
                retriedAfterRefresh = true
                token = freshAccessToken(context, forceRefresh = true)
                    ?: return ListResult.Failed(MAL_EXPIRED_LINE, "MAL answered HTTP 401")
                continue
            }
            if (result.httpStatus !in 200..299 || result.bodyText == null) {
                return ListResult.Failed(
                    plainLine = if (result.httpStatus == 401) {
                        MAL_EXPIRED_LINE
                    } else {
                        MAL_NO_CONNECTION_LINE
                    },
                    detail = "GET animelist answered HTTP ${result.httpStatus ?: "none"}"
                )
            }
            val root = runCatching { JSONObject(result.bodyText) }.getOrNull()
                ?: return ListResult.Failed(
                    MAL_NO_CONNECTION_LINE,
                    "GET animelist returned unreadable JSON"
                )
            val data = root.optJSONArray("data")
            if (data != null) {
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val malId = item.optJSONObject("node")?.optInt("id", 0) ?: 0
                    if (malId <= 0) continue
                    val listStatus = item.optJSONObject("list_status")
                    entries[malId] = MalListEntry(
                        malId = malId,
                        localStatus = listStatus?.optString("status")
                            ?.let { mapMalStatusToLocal(it) },
                        progress = listStatus?.optInt("num_episodes_watched", 0) ?: 0
                    )
                }
            }
            url = root.optJSONObject("paging")?.optString("next")
                ?.takeIf { it.isNotBlank() }
        }
        return ListResult.Ok(entries)
    }

    /**
     * Push one show's status + progress to MAL
     * (`PUT /anime/{id}/my_list_status`, which also adds the
     * show to the list when absent). True on success.
     */
    suspend fun pushStatus(
        context: Context,
        malId: Int,
        localStatus: String,
        progress: Int
    ): Boolean {
        val malStatus = mapLocalStatusToMal(localStatus) ?: return false
        var token = freshAccessToken(context) ?: return false
        var retriedAfterRefresh = false
        while (true) {
            val status = withContext(Dispatchers.IO) {
                try {
                    val form = FormBody.Builder()
                        .add("status", malStatus)
                        .add("num_watched_episodes", progress.coerceAtLeast(0).toString())
                        .build()
                    val request = Request.Builder()
                        .url("$API_BASE/anime/$malId/my_list_status")
                        .header("Authorization", "Bearer $token")
                        .put(form)
                        .build()
                    client.newCall(request).execute().use { it.code }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    null
                }
            }
            if (status == 401 && !retriedAfterRefresh) {
                retriedAfterRefresh = true
                token = freshAccessToken(context, forceRefresh = true) ?: return false
                continue
            }
            return status != null && status in 200..299
        }
    }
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

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runMutex = Mutex()
    private val watcherStarted = AtomicBoolean(false)

    @Volatile private var followUpFull: Boolean? = null

    private const val FULL_PULL_THROTTLE_MS = 6L * 60L * 60L * 1000L
    private const val WATCH_DEBOUNCE_MS = 10_000L
    private const val PUSH_GAP_MS = 250L

    fun onAppOpen(context: Context) {
        val appContext = context.applicationContext
        if (!MalAuth.isSignedIn(appContext) || MalAuth.isExpired(appContext)) return
        startWatcher(appContext)
        appScope.launch {
            val since = System.currentTimeMillis() - MalAuth.lastSyncAt(appContext)
            runCatching {
                syncNow(appContext, full = since >= FULL_PULL_THROTTLE_MS)
            }
        }
    }

    /** Debounced push-flush, for callers that just wrote
     *  progress (the AniList push phase). Coalesces freely —
     *  the snapshot diff makes an extra run a no-op. */
    fun requestPush(context: Context) {
        val appContext = context.applicationContext
        if (!MalAuth.isSignedIn(appContext) || MalAuth.isExpired(appContext)) return
        startWatcher(appContext)
        appScope.launch {
            delay(3_000L)
            runCatching { syncNow(appContext, full = false) }
        }
    }

    private fun startWatcher(context: Context) {
        if (!watcherStarted.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        appScope.launch {
            // Every library write emits here; collectLatest +
            // delay is the debounce (a burst of writes becomes
            // one push-flush 10 s after the last of them, the
            // AniList watcher's own interval). Our own pull
            // writes emit too, but the snapshot already agrees
            // with MAL by then, so that run pushes nothing.
            AppDatabase.get(appContext).library().all().collectLatest {
                delay(WATCH_DEBOUNCE_MS)
                if (MalAuth.isSignedIn(appContext) && !MalAuth.isExpired(appContext)) {
                    runCatching { syncNow(appContext, full = false) }
                }
            }
        }
    }

    suspend fun syncNow(context: Context, full: Boolean): String {
        val appContext = context.applicationContext
        if (!MalAuth.isSignedIn(appContext)) return "Not signed in to MyAnimeList"
        if (MalAuth.isExpired(appContext)) return MAL_EXPIRED_LINE
        if (!runMutex.tryLock()) {
            val prev = followUpFull
            followUpFull = (prev == true) || full
            return (_uiState.value as? SyncUiState.Running)?.text
                ?: "Sync already running"
        }
        try {
            return runSync(appContext, full)
        } finally {
            runMutex.unlock()
            val follow = followUpFull
            followUpFull = null
            if (follow != null) {
                appScope.launch { runCatching { syncNow(appContext, follow) } }
            }
        }
    }

    private suspend fun runSync(context: Context, full: Boolean): String {
        val db = AppDatabase.get(context)
        _uiState.value = SyncUiState.Running(
            if (full) "Syncing with MyAnimeList…"
            else "Sending your changes to MyAnimeList…"
        )

        val malList = when (val result = MalApi.fetchMyList(context)) {
            is MalApi.ListResult.Ok -> result.entries
            is MalApi.ListResult.Failed -> {
                Diagnostics.record(
                    db, "MyAnimeList", "mal", "Sync", result.plainLine, result.detail
                )
                // Failure line for the door; the 6 h throttle
                // keys off the last SUCCESS, so preserve it.
                MalAuth.recordSync(context, result.plainLine, MalAuth.lastSyncAt(context))
                _uiState.value = SyncUiState.Done(result.plainLine)
                return result.plainLine
            }
        }

        val localEntries = db.library().all().first().filter { it.mediaId > 0 }
        val idMap = loadIdMap(context).toMutableMap()
        resolveIdMap(context, localEntries.map { it.mediaId }, idMap, full)
        val snapshot = loadSnapshot(context).toMutableMap()
        val primaryIsMal = MalAuth.primaryTracker(context) == MalAuth.TRACKER_MAL

        var updated = 0
        var added = 0
        var pushed = 0
        var failed = 0
        val localMalIds = mutableSetOf<Int>()

        for (local in localEntries) {
            val malId = idMap[local.mediaId]?.takeIf { it > 0 } ?: continue
            localMalIds += malId
            val remote = malList[malId]
            val localState = stateOf(local.status, local.watchedEpisode)
            when {
                remote == null -> {
                    // Not on the MAL list. Add it — unless the
                    // snapshot says MAL once agreed with exactly
                    // this state, meaning it was removed on MAL
                    // since: respect that, keep the local row,
                    // and only re-add after a local change.
                    if (snapshot[local.mediaId] == localState) continue
                    if (pushOne(context, malId, local)) {
                        snapshot[local.mediaId] = localState
                        pushed++
                    } else {
                        failed++
                    }
                }
                remote.progress > local.watchedEpisode -> {
                    // Higher progress wins: MAL's number (and
                    // status) land locally through the choke
                    // point, which also marks AniList dirty.
                    val merged = local.copy(
                        status = remote.localStatus ?: local.status,
                        watchedEpisode = remote.progress
                    )
                    LibraryStore(db).upsert(merged)
                    snapshot[local.mediaId] = stateOf(merged.status, merged.watchedEpisode)
                    updated++
                }
                local.watchedEpisode > remote.progress -> {
                    if (pushOne(context, malId, local)) {
                        snapshot[local.mediaId] = localState
                        pushed++
                    } else {
                        failed++
                    }
                }
                else -> {
                    // Same progress. A status difference is the
                    // primary tracker's call; agreement just
                    // refreshes the snapshot.
                    val remoteStatus = remote.localStatus
                    when {
                        remoteStatus == null || remoteStatus == local.status ->
                            snapshot[local.mediaId] = localState
                        primaryIsMal -> {
                            val merged = local.copy(status = remoteStatus)
                            LibraryStore(db).upsert(merged)
                            snapshot[local.mediaId] =
                                stateOf(merged.status, merged.watchedEpisode)
                            updated++
                        }
                        else -> {
                            if (pushOne(context, malId, local)) {
                                snapshot[local.mediaId] = localState
                                pushed++
                            } else {
                                failed++
                            }
                        }
                    }
                }
            }
        }

        if (full) {
            // Import shows that are only on MAL (never the
            // reverse-delete: absence here deletes nothing).
            val localAniListIds = localEntries.map { it.mediaId }.toSet()
            val malOnlyIds = malList.keys.filter { it !in localMalIds }
            if (malOnlyIds.isNotEmpty()) {
                for (media in AniListApi.mediaByMalIds(malOnlyIds)) {
                    val malId = media.idMal?.takeIf { it > 0 } ?: continue
                    val remote = malList[malId] ?: continue
                    if (media.id <= 0 || media.id in localAniListIds) continue
                    idMap[media.id] = malId
                    val entry = LibraryEntry(
                        mediaId = media.id,
                        title = media.titleText(),
                        coverUrl = media.coverUrl(),
                        status = remote.localStatus ?: "PLANNING",
                        watchedEpisode = remote.progress,
                        totalEpisodes = media.episodes,
                        score = null,
                        // lastWatched is the Continue Watching /
                        // library-ordering key (0 = never watched
                        // here): only a show actually being
                        // watched, with progress, earns a stamp.
                        // Stamping every import "now" flooded
                        // Continue Watching with PLANNING /
                        // ON_HOLD / COMPLETED shows never opened.
                        lastWatched = if (
                            remote.localStatus == "WATCHING" &&
                            remote.progress > 0
                        ) {
                            System.currentTimeMillis()
                        } else {
                            0L
                        }
                    )
                    LibraryStore(db).upsert(entry)
                    snapshot[media.id] = stateOf(entry.status, entry.watchedEpisode)
                    added++
                }
            }
        }

        saveIdMap(context, idMap)
        saveSnapshot(context, snapshot)

        val summary = if (failed > 0) {
            Diagnostics.record(
                db, "MyAnimeList", "mal", "Sync push", MAL_PARTIAL_PUSH_LINE,
                "$failed entr${if (failed == 1) "y" else "ies"} failed to push to MAL"
            )
            MalAuth.recordSync(context, MAL_PARTIAL_PUSH_LINE, MalAuth.lastSyncAt(context))
            MAL_PARTIAL_PUSH_LINE
        } else {
            val text = buildString {
                append("Last synced with MyAnimeList — ")
                append(updated).append(" shows updated, ")
                append(added).append(" added, ")
                append(pushed).append(" sent to MyAnimeList")
            }
            MalAuth.recordSync(context, text, System.currentTimeMillis())
            text
        }
        _uiState.value = SyncUiState.Done(summary)
        return summary
    }

    /** One push, paced so a large first sync stays polite to
     *  MAL's rate limits. */
    private suspend fun pushOne(
        context: Context,
        malId: Int,
        local: LibraryEntry
    ): Boolean {
        val ok = MalApi.pushStatus(context, malId, local.status, local.watchedEpisode)
        delay(PUSH_GAP_MS)
        return ok
    }

    private fun stateOf(status: String, progress: Int): String = "$status:$progress"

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
     *  an AniList failure caches nothing. */
    private suspend fun resolveIdMap(
        context: Context,
        aniListIds: List<Int>,
        idMap: MutableMap<Int, Int>,
        full: Boolean
    ) {
        val missing = aniListIds.distinct().filter { id ->
            val cached = idMap[id]
            cached == null || (full && cached == 0)
        }
        if (missing.isEmpty()) return
        for ((aniListId, malId) in AniListApi.malIdsByAniListIds(missing)) {
            idMap[aniListId] = malId ?: 0
        }
    }

    private fun loadSnapshot(context: Context): Map<Int, String> {
        val json = MalAuth.pushedSnapshotJson(context) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            val out = mutableMapOf<Int, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                key.toIntOrNull()?.let { out[it] = obj.optString(key) }
            }
            out
        }.getOrDefault(emptyMap())
    }

    private fun saveSnapshot(context: Context, snapshot: Map<Int, String>) {
        val obj = JSONObject()
        for ((aniListId, state) in snapshot) obj.put(aniListId.toString(), state)
        MalAuth.savePushedSnapshotJson(context, obj.toString())
    }
}
