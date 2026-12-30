package com.xanyme.app.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.preference.PreferenceManager
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * MyAnimeList sign-in store (Round 1, owner ruling 2026-12-13).
 *
 * MAL is an OPTIONAL second tracker: AniList stays the default
 * primary (see [primaryTracker]); signing in to MAL never
 * changes that by itself.
 *
 * Flow: OAuth authorization-code with PKCE `plain` ONLY — MAL
 * does not support S256, so `code_challenge` must equal
 * `code_verifier` exactly (the known trap: a standard OAuth
 * library's S256 default fails MAL's token exchange). The app
 * is registered as type "android" (owner, 2026-12-13): there is
 * NO client secret, only the public [CLIENT_ID] below, and the
 * registered redirect is `xanyme://oauth`. The registration is
 * load-bearing for every user — never delete it.
 *
 * Storage discipline mirrors AniListAuth (§3.4):
 *  - A dedicated store named [STORE_NAME], used for nothing
 *    else, never the default preferences store (the backup
 *    export round-trips allowlisted keys from that store; MAL
 *    tokens must never ride a backup).
 *  - Access AND refresh tokens are encrypted AES-256-GCM under
 *    a non-exportable Android Keystore key (its own alias,
 *    separate from AniList's); only Base64(IV + ciphertext) is
 *    persisted. Access tokens live ~31 days; the refresh token
 *    is stored so renewal is silent (see MalApi).
 *  - The non-secret compartment holds ONLY: username, user id,
 *    token expiry, last-sync summary/time, the pending PKCE
 *    verifier/state of an in-flight sign-in, the AniList→MAL
 *    id map and the last-pushed snapshot MalSync diffs against.
 *  - Tokens and the verifier are never written to logs or
 *    Diagnostics detail.
 *
 * NOTE for the coordinator: [STORE_NAME] should also be excluded
 * from Android auto-backup in res/xml (backup_rules /
 * data_extraction_rules), exactly like anilist_auth.xml — that
 * folder is outside this builder's file list.
 */
object MalAuth {

    const val STORE_NAME = "mal_auth"

    /** The registered MAL client id — public, not a secret (it
     *  appears in the authorize URL). No secret exists. */
    const val CLIENT_ID = "39c371736b67ce8de48de93f3643011c"

    const val REDIRECT_URI = "xanyme://oauth"

    /** Primary-tracker choice, in the DEFAULT preferences (it is
     *  a viewer setting, backup-restorable like the toggles —
     *  unlike the tokens above). AniList is the default. */
    const val KEY_PRIMARY_TRACKER = "primary_tracker"
    const val TRACKER_ANILIST = "anilist"
    const val TRACKER_MAL = "mal"

    private const val KEY_ACCESS_CIPHER = "access_token_cipher"
    private const val KEY_REFRESH_CIPHER = "refresh_token_cipher"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_USERNAME = "username"
    private const val KEY_EXPIRES_AT = "token_expires_at"
    private const val KEY_SIGN_IN_EXPIRED = "sign_in_expired"
    private const val KEY_LAST_SYNC_AT = "last_sync_at"
    private const val KEY_LAST_PULL_AT = "last_pull_at"
    private const val KEY_LAST_PUSH_AT = "last_push_at"
    private const val KEY_LAST_SYNC_SUMMARY = "last_sync_summary"
    private const val KEY_PENDING_VERIFIER = "pending_verifier"
    private const val KEY_PENDING_STATE = "pending_state"
    private const val KEY_ID_MAP = "anilist_to_mal_ids"
    private const val KEY_PUSHED_SNAPSHOT = "pushed_snapshot"
    // Hash of the account the pushed snapshot belongs to
    // (baselineOwnerHash). Survives signOut like AniList's:
    // a snapshot that somehow outlives a session must never
    // be read as the next account's baseline.
    private const val KEY_BASELINE_OWNER = "baseline_owner_hash"

    private const val KEY_ALIAS = "xanyme_mal_auth_key"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(STORE_NAME, Context.MODE_PRIVATE)

    // ---- Primary tracker (default prefs; AniList by default) ----

    fun primaryTracker(context: Context): String {
        val stored = PreferenceManager.getDefaultSharedPreferences(context)
            .getString(KEY_PRIMARY_TRACKER, null)
        return if (stored == TRACKER_MAL) TRACKER_MAL else TRACKER_ANILIST
    }

    fun setPrimaryTracker(context: Context, tracker: String) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString(
                KEY_PRIMARY_TRACKER,
                if (tracker == TRACKER_MAL) TRACKER_MAL else TRACKER_ANILIST
            )
            .apply()
    }

    // ---- PKCE pending sign-in ----

    /** One in-flight sign-in attempt: the verifier the token
     *  exchange must present, and the state the redirect must
     *  echo back. Held in the dedicated store (not just panel
     *  memory) so the manual-code road survives the panel — or
     *  the whole app on a 2 GB TV — being recreated between
     *  generating the link and pasting the code. */
    data class PendingAuth(val verifier: String, val state: String)

    /** Start a fresh attempt: new verifier + state, replacing
     *  any older pending attempt (its codes stop working here,
     *  which is the point — one live attempt at a time). */
    fun beginPendingAuth(context: Context): PendingAuth {
        val pending = PendingAuth(
            verifier = randomToken(64),
            state = randomToken(32)
        )
        // commit(), never apply(): the browser round-trip can
        // get this process killed, and an unflushed apply()
        // would lose (or resurrect an older) verifier — the
        // token exchange would then fail on a good code.
        prefs(context).edit()
            .putString(KEY_PENDING_VERIFIER, pending.verifier)
            .putString(KEY_PENDING_STATE, pending.state)
            .commit()
        return pending
    }

    /** Fresh attempt WITHOUT persisting it (QR pairing):
     *  the TV's QR session holds its verifier in memory
     *  only, so opening/regenerating a QR never clobbers a
     *  normal MAL sign-in attempt already in flight on
     *  this device (fresh-review hole). */
    fun newPendingAuth(): PendingAuth = PendingAuth(
        verifier = randomToken(64),
        state = randomToken(32)
    )

    fun pendingAuth(context: Context): PendingAuth? {
        val prefs = prefs(context)
        val verifier = prefs.getString(KEY_PENDING_VERIFIER, null)
        val state = prefs.getString(KEY_PENDING_STATE, null)
        return if (!verifier.isNullOrBlank() && !state.isNullOrBlank()) {
            PendingAuth(verifier, state)
        } else {
            null
        }
    }

    fun clearPendingAuth(context: Context) {
        prefs(context).edit()
            .remove(KEY_PENDING_VERIFIER)
            .remove(KEY_PENDING_STATE)
            .commit()
    }

    /** The authorize URL for [pending]. PKCE `plain` ONLY:
     *  challenge == verifier, method spelled out.
     *
     *  redirect_uri is sent HERE and again, identical, in the
     *  token exchange (MalApi). MAL's docs: the token
     *  request's redirect_uri must be identical to the one in
     *  the authorization request, and may be omitted only when
     *  the authorize request omitted it too. 1.19.0 omitted it
     *  here but sent it in the exchange — MAL refused every
     *  good code after Allow (owner proof 2026-12-15). Both
     *  legs now carry it, URL-encoded. */
    fun authorizeUrl(pending: PendingAuth): String =
        "https://myanimelist.net/v1/oauth2/authorize" +
            "?response_type=code" +
            "&client_id=$CLIENT_ID" +
            "&redirect_uri=" +
                java.net.URLEncoder.encode(REDIRECT_URI, "UTF-8") +
            "&code_challenge=" +
                java.net.URLEncoder.encode(pending.verifier, "UTF-8") +
            "&code_challenge_method=plain" +
            "&state=" +
                java.net.URLEncoder.encode(pending.state, "UTF-8")

    private fun randomToken(length: Int): String {
        // RFC 7636 unreserved set; MAL's plain challenge must be
        // 43–128 of these characters.
        val alphabet =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
        val random = SecureRandom()
        return buildString(length) {
            repeat(length) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
    }

    // ---- Session ----

    /** Store a proven session from a FRESH sign-in. A DIFFERENT
     *  MAL account signing in discards the previous account's
     *  sync bookkeeping (id map + pushed snapshot — identity
     *  binding, like the AniList panel); library rows are never
     *  touched. The refresh token is replaced unconditionally:
     *  a fresh sign-in whose response carries none must not
     *  leave the PREVIOUS account's refresh token behind, or
     *  silent renewal would swap the session back to that
     *  account. (Renewal is the other road —
     *  [saveRefreshedTokens] keeps the stored token when its
     *  response carries none, same session.) */
    fun saveSession(
        context: Context,
        accessToken: String,
        refreshToken: String?,
        expiresInSeconds: Long,
        userId: Int,
        username: String
    ) {
        // Account identity is the user id, never the username.
        val previousUserId = userId(context)
        val previousUsername = username(context)
        val accountChanged = (previousUserId != null && previousUserId != userId) ||
            (previousUserId == null && previousUsername != null &&
                previousUsername != username)
        val edit = prefs(context).edit()
            .putString(KEY_ACCESS_CIPHER, encrypt(accessToken))
            .putInt(KEY_USER_ID, userId)
            .putString(KEY_USERNAME, username)
            .putLong(
                KEY_EXPIRES_AT,
                if (expiresInSeconds > 0L) {
                    System.currentTimeMillis() + expiresInSeconds * 1000L
                } else {
                    0L
                }
            )
            .putBoolean(KEY_SIGN_IN_EXPIRED, false)
            .remove(KEY_PENDING_VERIFIER)
            .remove(KEY_PENDING_STATE)
        if (!refreshToken.isNullOrBlank()) {
            edit.putString(KEY_REFRESH_CIPHER, encrypt(refreshToken))
        } else {
            // Fresh sign-in, no refresh token issued: clear any
            // previous account's, never inherit it.
            edit.remove(KEY_REFRESH_CIPHER)
        }
        if (accountChanged) {
            // Baselines cleared, library never touched. The
            // baseline-owner hash stays naming the old
            // account until the engine rebuilds a snapshot
            // under the new one, so a snapshot that survives
            // by any other road is still recognised as
            // another account's.
            edit.remove(KEY_ID_MAP)
                .remove(KEY_PUSHED_SNAPSHOT)
                .remove(KEY_LAST_SYNC_AT)
                .remove(KEY_LAST_PULL_AT)
                .remove(KEY_LAST_PUSH_AT)
                .remove(KEY_LAST_SYNC_SUMMARY)
        }
        // commit(): a process death right after sign-in must
        // not resurrect the signed-out state.
        edit.commit()
    }

    /** Silent renewal landed: swap the token pair in place.
     *  MAL may rotate the refresh token; a response without one
     *  keeps the stored refresh token. */
    fun saveRefreshedTokens(
        context: Context,
        accessToken: String,
        refreshToken: String?,
        expiresInSeconds: Long
    ) {
        val edit = prefs(context).edit()
            .putString(KEY_ACCESS_CIPHER, encrypt(accessToken))
            .putLong(
                KEY_EXPIRES_AT,
                if (expiresInSeconds > 0L) {
                    System.currentTimeMillis() + expiresInSeconds * 1000L
                } else {
                    0L
                }
            )
            .putBoolean(KEY_SIGN_IN_EXPIRED, false)
        if (!refreshToken.isNullOrBlank()) {
            edit.putString(KEY_REFRESH_CIPHER, encrypt(refreshToken))
        }
        edit.apply()
    }

    fun accessToken(context: Context): String? =
        prefs(context).getString(KEY_ACCESS_CIPHER, null)
            ?.let { runCatching { decrypt(it) }.getOrNull() }

    fun refreshToken(context: Context): String? =
        prefs(context).getString(KEY_REFRESH_CIPHER, null)
            ?.let { runCatching { decrypt(it) }.getOrNull() }

    fun userId(context: Context): Int? {
        val prefs = prefs(context)
        return if (prefs.contains(KEY_USER_ID)) prefs.getInt(KEY_USER_ID, 0) else null
    }

    fun username(context: Context): String? =
        prefs(context).getString(KEY_USERNAME, null)

    /** Access-token expiry, epoch ms; 0 = unknown. */
    fun expiresAt(context: Context): Long =
        prefs(context).getLong(KEY_EXPIRES_AT, 0L)

    fun isSignedIn(context: Context): Boolean = accessToken(context) != null

    /** Saved sign-in present but unreadable (1.23.16,
     *  row 641): sign in AGAIN, distinct from signed
     *  out / expired. */
    fun hasBrokenToken(context: Context): Boolean =
        !prefs(context).getString(KEY_ACCESS_CIPHER, null)
            .isNullOrBlank() && accessToken(context) == null

    /** The access token is past (or near) its expiry and should
     *  be refreshed before use. Unknown expiry (0) is NOT due —
     *  the 401 path in MalApi is the backstop. */
    fun refreshDue(context: Context, withinMs: Long = 5L * 60L * 1000L): Boolean {
        val exp = expiresAt(context)
        return exp > 0L && exp <= System.currentTimeMillis() + withinMs
    }

    /** Signed in, but renewal failed / MAL rejected the token:
     *  the Settings door renders "sign in again" for this state
     *  (mirrors AniListAuth.isExpired's door contract). */
    fun isExpired(context: Context): Boolean =
        isSignedIn(context) &&
            prefs(context).getBoolean(KEY_SIGN_IN_EXPIRED, false)

    fun markExpired(context: Context) {
        if (!isSignedIn(context)) return
        prefs(context).edit().putBoolean(KEY_SIGN_IN_EXPIRED, true).apply()
    }

    /** Wipe the session: tokens, identity, pending attempt
     *  and sync bookkeeping all go. The local library and the
     *  primary-tracker choice are not this store. The one
     *  survivor is the baseline-owner hash (a hash, not an
     *  identity), so a snapshot surviving by any other road
     *  stays bound to the account that built it. */
    fun signOut(context: Context) {
        val owner = baselineOwnerHash(context)
        val edit = prefs(context).edit().clear()
        if (owner != null) edit.putString(KEY_BASELINE_OWNER, owner)
        edit.apply()
    }

    // ---- Baseline account binding (AniListAuth's twin) ----

    fun baselineOwnerHash(context: Context): String? =
        prefs(context).getString(KEY_BASELINE_OWNER, null)

    /** True only when the stored snapshot is proven to belong
     *  to [userId]. */
    fun baselinesBelongTo(context: Context, userId: Int): Boolean =
        userId > 0 && baselineOwnerHash(context) ==
            baselineOwnerHash("mal", userId)

    fun recordBaselineAccount(context: Context, userId: Int) {
        if (userId <= 0) return
        prefs(context).edit()
            .putString(KEY_BASELINE_OWNER, baselineOwnerHash("mal", userId))
            .apply()
    }

    // ---- Last-sync compartment (non-secret) ----

    fun recordSync(context: Context, summary: String, atMs: Long) {
        prefs(context).edit()
            .putString(KEY_LAST_SYNC_SUMMARY, summary)
            .putLong(KEY_LAST_SYNC_AT, atMs)
            .apply()
    }

    fun lastSyncSummary(context: Context): String? =
        prefs(context).getString(KEY_LAST_SYNC_SUMMARY, null)

    fun lastSyncAt(context: Context): Long =
        prefs(context).getLong(KEY_LAST_SYNC_AT, 0L)

    /** Last COMPLETE pull (every page/chunk landed and was
     *  reconciled), epoch ms; 0 = never. Separate from
     *  [lastSyncAt] so a push-flush success can never make a
     *  stale pull look fresh — the frequent-pull throttle
     *  keys off this alone. */
    fun lastPullAt(context: Context): Long =
        prefs(context).getLong(KEY_LAST_PULL_AT, 0L)

    fun recordPull(context: Context, atMs: Long) {
        prefs(context).edit().putLong(KEY_LAST_PULL_AT, atMs).apply()
    }

    /** Last push phase that completed with nothing failed,
     *  epoch ms; 0 = never. */
    fun lastPushAt(context: Context): Long =
        prefs(context).getLong(KEY_LAST_PUSH_AT, 0L)

    fun recordPush(context: Context, atMs: Long) {
        prefs(context).edit().putLong(KEY_LAST_PUSH_AT, atMs).apply()
    }

    // ---- Sync bookkeeping (non-secret; MalSync owns the shape) ----

    /** AniList id → MAL id map as JSON (0 = AniList lists no
     *  MAL id for that show). */
    fun idMapJson(context: Context): String? =
        prefs(context).getString(KEY_ID_MAP, null)

    fun saveIdMapJson(context: Context, json: String) {
        prefs(context).edit().putString(KEY_ID_MAP, json).apply()
    }

    /** Last state known to agree with MAL, per AniList id, as
     *  JSON — the diff base that keeps push-flushes from
     *  re-sending the whole library. */
    fun pushedSnapshotJson(context: Context): String? =
        prefs(context).getString(KEY_PUSHED_SNAPSHOT, null)

    fun savePushedSnapshotJson(context: Context, json: String) {
        prefs(context).edit().putString(KEY_PUSHED_SNAPSHOT, json).apply()
    }

    // ---- Crypto (AniListAuth's shape, MAL's own key) ----

    /** Existing key only — decrypt never creates
     *  (1.23.16, row 641). */
    private fun existingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        return (keyStore.getEntry(KEY_ALIAS, null)
            as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun key(): SecretKey {
        existingKey()?.let { return it }
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + body, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val all = Base64.decode(stored, Base64.NO_WRAP)
        require(all.size > GCM_IV_BYTES) { "stored token too short" }
        val iv = all.copyOfRange(0, GCM_IV_BYTES)
        val body = all.copyOfRange(GCM_IV_BYTES, all.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            existingKey()
                ?: throw IllegalStateException(
                    "saved sign-in key is missing"
                ),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        return String(cipher.doFinal(body), Charsets.UTF_8)
    }
}

/**
 * Parse a MAL redirect (`xanyme://oauth?code=...&state=...`)
 * out of whatever the viewer pasted or the WebView tried to
 * navigate to: the full redirect text, a bare `code=...`
 * fragment, or just the raw code. Returns (code, state?) or
 * null when no code can be found. Pure string work — the
 * caller verifies [state] against the pending attempt.
 */
private fun urlDecode(value: String): String =
    runCatching { java.net.URLDecoder.decode(value, "UTF-8") }
        .getOrDefault(value)

fun parseMalRedirect(text: String): Pair<String, String?>? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.contains("code=")) {
        var code: String? = null
        var state: String? = null
        val query = trimmed.substringAfter('?', trimmed)
            .substringBefore('#')
        for (part in query.split('&')) {
            when {
                part.startsWith("code=") ->
                    code = urlDecode(part.removePrefix("code=").trim())
                part.startsWith("state=") ->
                    state = urlDecode(part.removePrefix("state=").trim())
            }
        }
        val found = code?.takeIf { it.isNotBlank() } ?: return null
        return found to state?.takeIf { it.isNotBlank() }
    }
    // A bare code: one token, no spaces, no URL punctuation
    // beyond the code alphabet MAL uses.
    if (!trimmed.contains(' ') && !trimmed.contains('\n') &&
        trimmed.all { it.isLetterOrDigit() || it in "-._~" }
    ) {
        return trimmed to null
    }
    return null
}

/**
 * Live delivery of a xanyme://oauth redirect (1.19.0): the
 * phone sign-in now opens MAL in the phone browser, and the
 * redirect deep-links back into the running app. MainActivity
 * publishes it here; the sign-in panel collects it and
 * completes automatically — no code to copy or paste.
 */
object MalRedirectBus {

    /** One delivered redirect and when it landed. Codes are
     *  short-lived and single-use: a redirect older than
     *  [FRESH_MS] is stale and must never be exchanged (it
     *  would only earn a confusing expired-code failure). */
    data class Redirect(
        val code: String?,
        val state: String?,
        val atMs: Long,
        /** MAL refused/cancelled (error=access_denied etc.):
         *  no code, but the panel must say so in plain words
         *  instead of leaving the viewer on a stale
         *  "finish in your browser" line. */
        val denied: Boolean = false
    ) {
        fun isFresh(nowMs: Long = System.currentTimeMillis()): Boolean =
            nowMs - atMs in 0..FRESH_MS
    }

    const val FRESH_MS = 10L * 60L * 1000L

    private val _redirects =
        kotlinx.coroutines.flow.MutableStateFlow<Redirect?>(null)
    val redirects: kotlinx.coroutines.flow.StateFlow<Redirect?> =
        _redirects

    fun publish(url: String) {
        if (!url.startsWith(MalAuth.REDIRECT_URI)) return
        val parsed = parseMalRedirect(url)
        _redirects.value = if (parsed != null) {
            Redirect(parsed.first, parsed.second, System.currentTimeMillis())
        } else {
            Redirect(
                code = null,
                state = null,
                atMs = System.currentTimeMillis(),
                denied = url.contains("error=")
            )
        }
    }

    fun consume() {
        _redirects.value = null
    }
}
