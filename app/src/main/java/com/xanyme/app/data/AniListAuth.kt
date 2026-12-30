package com.xanyme.app.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/**
 * AniList sign-in token store (1.10.0, Package B — spec 190
 * §3.4 as amended by the owner's implicit-flow ruling).
 *
 * Flow: AUTHORIZATION CODE (1.22.0 — AniList removed the
 * implicit grant server-side; `response_type=token` answers
 * unsupported_grant_type). The authorize URL carries
 * `response_type=code` and the PIN redirect; the panel captures
 * the code and exchanges it at /oauth/token (needs the bundled
 * client secret — owner decision pending, CLIENT_SECRET empty
 * until then, sign-in stops plainly after Approve). A pasted
 * JWT still proves directly. Tokens live ~1 year and there
 * is NO refresh: expiry is decoded from the JWT's own `exp`
 * claim, and the 401 path in the sync engine is the backstop.
 *
 * Storage discipline (§3.4):
 *  - A dedicated store named [STORE_NAME], used for nothing
 *    else. It is NEVER the default preferences store (the
 *    backup export round-trips that store wholesale), and it
 *    is excluded from Android auto-backup by the rule files in
 *    res/xml (backup_rules / data_extraction_rules).
 *  - The token is encrypted AES-256-GCM; the key is generated
 *    inside the Android Keystore, non-exportable; only
 *    Base64(IV + ciphertext) is persisted.
 *  - The non-secret compartment in the same store holds ONLY:
 *    AniList userId, username, tokenExpiresAt (ms), lastSyncAt
 *    (ms), lastSyncSummary. Nothing else.
 *  - The token is never written to logs or Diagnostics detail.
 */

/** Supplies the AES key the token is encrypted under. Behind an
 *  interface so tests can inject a software key when the
 *  Robolectric Keystore misbehaves; production uses the real
 *  AndroidKeyStore provider below. */
interface AniListKeyProvider {
    fun getOrCreateKey(): SecretKey
    /** Existing key only, never creates (1.23.16,
     *  row 641): decrypt must not mint a fresh key
     *  over a lost one and call the token broken
     *  under a key that never encrypted it. */
    fun existingKey(): SecretKey? = getOrCreateKey()
}

/** The production provider: the key is generated inside the
 *  Android Keystore (non-exportable, never leaves the device's
 *  key hardware where present). */
object AndroidKeyStoreKeyProvider : AniListKeyProvider {
    private const val ALIAS = "xanyme_anilist_auth_key"

    override fun existingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        return (keyStore.getEntry(ALIAS, null)
            as? KeyStore.SecretKeyEntry)?.secretKey
    }

    override fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)
            ?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}

/** A plain software AES-256 key, for tests only. */
class SoftwareAniListKeyProvider(
    private val key: SecretKey = KeyGenerator.getInstance("AES")
        .apply { init(256) }.generateKey()
) : AniListKeyProvider {
    override fun getOrCreateKey(): SecretKey = key
    override fun existingKey(): SecretKey = key
}

object AniListAuth {

    const val STORE_NAME = "anilist_auth"

    /** The registered AniList client id — public, not a secret
     *  (it appears in the authorize URL). */
    const val CLIENT_ID = 58835

    /** The authorization-code authorize URL (1.22.0).
     *  DIAGNOSIS: AniList REMOVED the implicit grant — its
     *  authorize endpoint answers `unsupported_grant_type`
     *  for `response_type=token` (verified live by TMSync
     *  2026-06; the owner hit the same error on 1.20.0 and
     *  1.21.0, encoded and unencoded alike — encoding was
     *  never the cause). AniList's docs still describe the
     *  implicit grant, but the live endpoint rejects it.
     *  The code grant is the surviving road (AnymeX uses it
     *  too, with a custom-scheme redirect): Approve loads,
     *  AniList redirects to the registered PIN page with a
     *  one-time `code`, and the app exchanges it at
     *  /oauth/token. That exchange needs the app's client
     *  secret — see [CLIENT_SECRET]. */
    const val AUTHORIZE_URL =
        "https://anilist.co/api/v2/oauth/authorize?client_id=58835" +
            "&redirect_uri=https%3A%2F%2Fanilist.co%2Fapi%2Fv2%2Foauth%2Fpin" +
            "&response_type=code"

    /** OWNER DECISION PENDING (1.22.0): the code exchange
     *  requires this app's AniList client secret, which only
     *  the registration owner can see (anilist.co/settings/
     *  developer). Bundling it in the APK makes it
     *  extractable by anyone who unpacks the app — AnymeX
     *  and TMSync both bundle theirs; the secret only
     *  identifies the app, it grants no account access by
     *  itself. Until the owner supplies it and approves
     *  bundling, this stays empty and sign-in stops after
     *  Approve with a plain-words line — never a fake
     *  success. Do NOT fill from any other app's secret. */
    /** Decoded at runtime from the CI-injected, XOR-obfuscated
     *  BuildConfig value (1.22.1). Empty on local builds. */
    fun clientSecret(): String {
        val raw = com.xanyme.app.BuildConfig.ANILIST_SECRET_XOR
        if (raw.isBlank()) return ""
        val key = com.xanyme.app.BuildConfig.ANILIST_SECRET_KEY
        val bytes = raw.split(",").mapIndexed { i, n ->
            (n.toInt() xor key[i % key.length].code).toByte()
        }.toByteArray()
        return String(bytes, Charsets.UTF_8)
    }

    const val PIN_PAGE_URL = "https://anilist.co/api/v2/oauth/pin"

    private const val KEY_TOKEN_CIPHER = "token_cipher"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_USERNAME = "username"
    private const val KEY_EXPIRES_AT = "token_expires_at"
    private const val KEY_LAST_SYNC_AT = "last_sync_at"
    private const val KEY_LAST_PULL_AT = "last_pull_at"
    private const val KEY_LAST_PUSH_AT = "last_push_at"
    private const val KEY_LAST_SYNC_SUMMARY = "last_sync_summary"
    // Hash of the account the DB sync baselines belong to
    // (see baselineOwnerHash). Deliberately survives signOut:
    // the baselines themselves survive sign-out in the
    // database, so their owner binding must too, or a
    // different account signing in next would inherit them
    // and absence-deletion would clear the library against
    // the wrong account's list.
    private const val KEY_BASELINE_OWNER = "baseline_owner_hash"

    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    /** The key provider in use. Tests may swap in
     *  [SoftwareAniListKeyProvider]; production never does. */
    var keyProvider: AniListKeyProvider = AndroidKeyStoreKeyProvider

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(STORE_NAME, Context.MODE_PRIVATE)

    // ---- Session ----

    /** Store a proven token and its identity. The expiry is
     *  decoded from the JWT itself (see [decodeJwtExpiresAtMs]);
     *  a token whose payload cannot be decoded stores expiry 0
     *  (unknown — the 401 backstop governs), never a crash. */
    fun saveSession(context: Context, token: String, userId: Int, username: String) {
        val cipherText = encrypt(token)
        // Account identity is the user id, never the username
        // (a rename is the same account; the id cannot move).
        val previousUserId = userId(context)
        val previousUsername = username(context)
        val accountChanged = (previousUserId != null && previousUserId != userId) ||
            (previousUserId == null && previousUsername != null &&
                previousUsername != username)
        val edit = prefs(context).edit()
            .putString(KEY_TOKEN_CIPHER, cipherText)
            .putInt(KEY_USER_ID, userId)
            .putString(KEY_USERNAME, username)
            .putLong(KEY_EXPIRES_AT, decodeJwtExpiresAtMs(token))
        if (accountChanged) {
            // A different account must not inherit the old
            // account's pull/push clocks (its list was never
            // pulled here) — the first sync pulls in full.
            // The baseline-owner hash is NOT touched here: it
            // still names the old account, so the sync engine
            // sees the mismatch and strips the old baselines
            // (entry ids / remote status) before they can be
            // used against the new account. Library rows are
            // never cleared on an account change.
            edit.remove(KEY_LAST_PULL_AT)
                .remove(KEY_LAST_PUSH_AT)
                .remove(KEY_LAST_SYNC_AT)
                .remove(KEY_LAST_SYNC_SUMMARY)
        }
        // commit(): sign-in must survive an immediate
        // process death, not resurrect signed-out.
        edit.commit()
    }

    /** The decrypted token, or null when absent or
     *  undecryptable (a key change / corrupted store reads as
     *  signed out, never as a crash). */
    fun token(context: Context): String? {
        val stored = prefs(context).getString(KEY_TOKEN_CIPHER, null) ?: return null
        return runCatching { decrypt(stored) }.getOrNull()
    }

    fun userId(context: Context): Int? {
        val prefs = prefs(context)
        return if (prefs.contains(KEY_USER_ID)) prefs.getInt(KEY_USER_ID, 0) else null
    }

    fun username(context: Context): String? =
        prefs(context).getString(KEY_USERNAME, null)

    /** Token expiry, epoch ms; 0 = unknown. */
    fun expiresAt(context: Context): Long =
        prefs(context).getLong(KEY_EXPIRES_AT, 0L)

    fun isSignedIn(context: Context): Boolean = token(context) != null

    /** A saved sign-in exists but cannot be read
     *  (1.23.16, row 641): distinct from signed-out and
     *  from expired — the door says sign in AGAIN with
     *  the plain reason, never a bare Sign in. */
    fun hasBrokenToken(context: Context): Boolean =
        !prefs(context).getString(KEY_TOKEN_CIPHER, null)
            .isNullOrBlank() && token(context) == null

    /** Signed in, but the decoded expiry has passed. An unknown
     *  expiry (0) is NOT expired — the 401 backstop governs it. */
    fun isExpired(context: Context): Boolean {
        if (!isSignedIn(context)) return false
        val exp = expiresAt(context)
        return exp > 0L && exp <= System.currentTimeMillis()
    }

    /** The 401 backstop (Package C): AniList rejected a token
     *  the JWT-exp check still thought live. Flip the store to
     *  the expired state the Settings door renders — signed in
     *  AND [isExpired] — by forcing the stored expiry into the
     *  past, WITHOUT deleting the session: the door's expired
     *  state (account row "Sign-in expired", "Sign in again",
     *  Sign out still offered) is exactly `isSignedIn &&
     *  isExpired`, so no door change is needed. The dead token
     *  stays encrypted in place until the owner signs in again
     *  (overwrites it) or signs out (wipes it); the sync engine
     *  treats an expired store as unusable and never sends it. */
    fun markExpired(context: Context) {
        if (!isSignedIn(context)) return
        prefs(context).edit().putLong(KEY_EXPIRES_AT, 1L).apply()
    }

    /** Wipe the session: token ciphertext, identity, expiry
     *  and the last-sync compartment all go. The local library
     *  is not this store and is never touched here. The one
     *  survivor is the baseline-owner hash: the DB baselines
     *  outlive sign-out, and their account binding must too
     *  (it is a hash, not an identity). */
    fun signOut(context: Context) {
        val owner = baselineOwnerHash(context)
        val edit = prefs(context).edit().clear()
        if (owner != null) edit.putString(KEY_BASELINE_OWNER, owner)
        edit.apply()
    }

    // ---- Baseline account binding ----

    /** Hash of the account the stored sync baselines were
     *  built against, or null when never recorded (legacy
     *  baselines of unproven ownership). */
    fun baselineOwnerHash(context: Context): String? =
        prefs(context).getString(KEY_BASELINE_OWNER, null)

    /** True only when the stored baselines are proven to
     *  belong to [userId]. Absence-deletion and baseline
     *  entry-id use require this. */
    fun baselinesBelongTo(context: Context, userId: Int): Boolean =
        userId > 0 && baselineOwnerHash(context) ==
            baselineOwnerHash("anilist", userId)

    /** Record that baselines from now on belong to [userId]
     *  (the engine calls this after stripping unproven /
     *  other-account baselines, or when none exist). */
    fun recordBaselineAccount(context: Context, userId: Int) {
        if (userId <= 0) return
        prefs(context).edit()
            .putString(KEY_BASELINE_OWNER, baselineOwnerHash("anilist", userId))
            .apply()
    }

    /** Forget the binding (tests simulating legacy baselines
     *  whose owner was never recorded). */
    internal fun clearBaselineOwner(context: Context) {
        prefs(context).edit().remove(KEY_BASELINE_OWNER).apply()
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

    // ---- Crypto ----

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider.getOrCreateKey())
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
            keyProvider.existingKey()
                ?: throw IllegalStateException(
                    "saved sign-in key is missing"
                ),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        return String(cipher.doFinal(body), Charsets.UTF_8)
    }
}

/**
 * Account binding for sync baselines: a salted hash of the
 * tracker account id the baselines were built against. A
 * hash, not the id itself, because the binding deliberately
 * survives sign-out (the baselines in the database do too)
 * and sign-out must not leave an identity behind. Pure.
 */
internal fun baselineOwnerHash(tracker: String, userId: Int): String =
    MessageDigest.getInstance("SHA-256")
        .digest("xanyme-baseline:$tracker:$userId".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

/**
 * Decode the expiry of a JWT from its own `exp` claim (epoch
 * seconds → ms). Any failure — wrong shape, undecodable
 * payload, missing claim — yields 0 (unknown), never a throw:
 * the caller stores 0 and the 401 backstop governs.
 */
fun decodeJwtExpiresAtMs(token: String): Long {
    return try {
        val parts = token.split(".")
        if (parts.size != 3) return 0L
        var payload = parts[1].replace('-', '+').replace('_', '/')
        while (payload.length % 4 != 0) payload += "="
        val json = String(Base64.decode(payload, Base64.NO_WRAP), Charsets.UTF_8)
        val expSeconds = JSONObject(json).optLong("exp", 0L)
        if (expSeconds > 0L) expSeconds * 1000L else 0L
    } catch (t: Throwable) {
        0L
    }
}

/** True when [token] has the JWT shape: three non-empty
 *  Base64url segments joined by dots. Shape only — AniList's
 *  Viewer call is the proof. */
fun looksLikeJwt(token: String): Boolean {
    val parts = token.trim().split(".")
    if (parts.size != 3) return false
    val alphabet = Regex("^[A-Za-z0-9_-]+$")
    return parts.all { it.isNotEmpty() && alphabet.matches(it) }
}

private val JWT_SHAPE = Regex("""[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""")

/**
 * Find a JWT-shaped token in the PIN page's visible text
 * (Package B capture path): three Base64url segments joined by
 * dots, total length over 100 (a real AniList token is several
 * hundred characters; the length floor keeps short dotted
 * strings on the page from matching). Null when absent.
 */
fun extractTokenFromPinPageText(text: String): String? =
    JWT_SHAPE.findAll(text).map { it.value }.firstOrNull { it.length > 100 }

/**
 * The standard implicit-flow return: an access token carried in
 * a redirect URL's fragment (`#access_token=...`). Returns the
 * token, or null when the URL carries none.
 */
fun tokenFromRedirectUrl(url: String): String? {
    val hash = url.indexOf('#')
    if (hash < 0) return null
    val fragment = url.substring(hash + 1)
    for (part in fragment.split('&')) {
        if (part.startsWith("access_token=")) {
            val value = part.removePrefix("access_token=").trim()
            return value.ifEmpty { null }
        }
    }
    return null
}

/** The one-time authorization code from a redirect URL's
 *  query (`?code=...`), or null. Code-grant return shape. */
fun codeFromRedirectUrl(url: String): String? {
    val q = url.indexOf('?')
    if (q < 0) return null
    val query = url.substring(q + 1).substringBefore('#')
    for (part in query.split('&')) {
        if (part.startsWith("code=")) {
            val value = part.removePrefix("code=")
                .let { runCatching {
                    java.net.URLDecoder.decode(it, "UTF-8")
                }.getOrDefault(it) }
            return value.ifEmpty { null }
        }
    }
    return null
}

private val CODE_SHAPE = Regex("""[A-Za-z0-9_-]{32,}""")

/** Find an authorization code in PIN-page/clipboard text:
 *  a `code=` parameter first, else the longest standalone
 *  code-shaped run that is not a JWT (a pasted JWT is a
 *  token, handled by the token path). Null when absent. */
fun extractCodeFromPinPageText(text: String): String? {
    codeFromRedirectUrl(text)?.let { return it }
    Regex("""code=([A-Za-z0-9_-]{16,})""").find(text)
        ?.let { return it.groupValues[1] }
    return CODE_SHAPE.findAll(text).map { it.value }
        .filter { !looksLikeJwt(it) }
        .maxByOrNull { it.length }
}
