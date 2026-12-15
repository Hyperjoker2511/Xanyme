package com.xanyme.app

import android.content.Context
import com.xanyme.app.data.AniListAuth
import com.xanyme.app.data.SoftwareAniListKeyProvider
import com.xanyme.app.data.decodeJwtExpiresAtMs
import com.xanyme.app.data.extractTokenFromPinPageText
import com.xanyme.app.data.tokenFromRedirectUrl
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Package B contracts (1.10.0): the AniList token store, the
 * JWT expiry decode, and the pure capture helpers.
 *
 * The store runs against the REAL dedicated `anilist_auth`
 * SharedPreferences file under Robolectric, with the software
 * key provider injected (the injectable-provider seam exists
 * for exactly this: Robolectric's AndroidKeyStore is not the
 * real keystore). Encryption itself is the production
 * AES-256-GCM path — only the key's origin differs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AniListAuthTest {

    private lateinit var context: Context

    /** A realistic JWT fixture: three Base64url segments, the
     *  payload carrying the given `exp` (epoch seconds) plus
     *  enough claims that the whole token is well over the
     *  100-character capture floor, like a real AniList token. */
    private fun fixtureJwt(expSeconds: Long): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        fun seg(json: String): String =
            encoder.encodeToString(json.toByteArray(Charsets.UTF_8))
        val header = seg("{\"alg\":\"HS256\",\"typ\":\"JWT\"}")
        val payload = seg(
            "{\"sub\":\"424242\",\"exp\":$expSeconds,\"iat\":1700000000," +
                "\"iss\":\"https://anilist.co\",\"aud\":\"58835\"," +
                "\"name\":\"FixtureUser\",\"scope\":\"anilist-list-read-write\"}"
        )
        val signature = encoder.encodeToString(ByteArray(48) { (it * 7 + 3).toByte() })
        return "$header.$payload.$signature"
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        AniListAuth.keyProvider = SoftwareAniListKeyProvider()
        AniListAuth.signOut(context)
    }

    // ---- Token store round-trip ----

    @Test
    fun saveSession_tokenRoundTrips_andIdentityIsStored() {
        val token = fixtureJwt(2_000_000_000L)
        AniListAuth.saveSession(context, token, userId = 424242, username = "FixtureUser")
        assertEquals(token, AniListAuth.token(context))
        assertTrue(AniListAuth.isSignedIn(context))
        assertEquals(424242, AniListAuth.userId(context))
        assertEquals("FixtureUser", AniListAuth.username(context))
        assertEquals(2_000_000_000_000L, AniListAuth.expiresAt(context))
        assertFalse(AniListAuth.isExpired(context))
    }

    @Test
    fun signOut_wipesTheWholeStore() {
        AniListAuth.saveSession(context, fixtureJwt(2_000_000_000L), 1, "Someone")
        AniListAuth.recordSync(context, "Last synced just now", 1234L)
        AniListAuth.signOut(context)
        assertNull(AniListAuth.token(context))
        assertFalse(AniListAuth.isSignedIn(context))
        assertNull(AniListAuth.userId(context))
        assertNull(AniListAuth.username(context))
        assertEquals(0L, AniListAuth.expiresAt(context))
        assertNull(AniListAuth.lastSyncSummary(context))
        assertEquals(0L, AniListAuth.lastSyncAt(context))
    }

    @Test
    fun isExpired_flipsWithAPastExpFixtureToken() {
        AniListAuth.saveSession(context, fixtureJwt(1_000_000_000L), 1, "Someone")
        assertTrue(AniListAuth.isSignedIn(context))
        assertTrue(AniListAuth.isExpired(context))
    }

    @Test
    fun recordSync_storesSummaryAndStamp() {
        AniListAuth.saveSession(context, fixtureJwt(2_000_000_000L), 1, "Someone")
        AniListAuth.recordSync(context, "Last synced today — 3 shows updated", 987654L)
        assertEquals("Last synced today — 3 shows updated", AniListAuth.lastSyncSummary(context))
        assertEquals(987654L, AniListAuth.lastSyncAt(context))
    }

    @Test
    fun authorizeUrl_isTheCodeGrantPinUrlWithThePublicClientId() {
        // Exact string, character-level (1.22.0): AniList
        // removed the implicit grant (unsupported_grant_type
        // for response_type=token); code grant + PIN redirect.
        assertEquals(
            "https://anilist.co/api/v2/oauth/authorize?client_id=58835" +
                "&redirect_uri=https%3A%2F%2Fanilist.co%2Fapi%2Fv2%2Foauth%2Fpin" +
                "&response_type=code",
            AniListAuth.AUTHORIZE_URL
        )
        assertEquals(58835, AniListAuth.CLIENT_ID)
    }

    // ---- JWT exp decode ----

    @Test
    fun decodeJwtExpiresAtMs_readsTheExpClaim() {
        assertEquals(2_000_000_000_000L, decodeJwtExpiresAtMs(fixtureJwt(2_000_000_000L)))
        assertEquals(1_234_567_890_000L, decodeJwtExpiresAtMs(fixtureJwt(1_234_567_890L)))
    }

    @Test
    fun decodeJwtExpiresAtMs_failureIsZeroNeverACrash() {
        assertEquals(0L, decodeJwtExpiresAtMs("not-a-jwt"))
        assertEquals(0L, decodeJwtExpiresAtMs(""))
        assertEquals(0L, decodeJwtExpiresAtMs("aaa.!!!.ccc"))
        assertEquals(0L, decodeJwtExpiresAtMs("only.two"))
    }

    // ---- Capture: PIN page text ----

    @Test
    fun extractTokenFromPinPageText_findsTheTokenExactly() {
        val token = fixtureJwt(2_000_000_000L)
        val pageText = "AniList\nYour access token\n$token\n" +
            "Copy this token into the app that asked for it. " +
            "Keep it private — it gives access to your AniList account."
        assertEquals(token, extractTokenFromPinPageText(pageText))
    }

    @Test
    fun extractTokenFromPinPageText_noTokenReturnsNull() {
        assertNull(extractTokenFromPinPageText("AniList — sign in to continue"))
        assertNull(extractTokenFromPinPageText(""))
        // Short dotted strings are not tokens (under the floor).
        assertNull(extractTokenFromPinPageText("version 1.10.0 is ready"))
    }

    // ---- Capture: redirect fragment ----

    @Test
    fun tokenFromRedirectUrl_readsTheAccessTokenFragment() {
        val token = fixtureJwt(2_000_000_000L)
        assertEquals(
            token,
            tokenFromRedirectUrl(
                "https://anilist.co/api/v2/oauth/pin#access_token=$token&token_type=Bearer&expires_in=31536000"
            )
        )
    }

    @Test
    fun tokenFromRedirectUrl_plainUrlReturnsNull() {
        assertNull(tokenFromRedirectUrl("https://anilist.co/api/v2/oauth/pin"))
        assertNull(tokenFromRedirectUrl("https://anilist.co/"))
        assertNull(tokenFromRedirectUrl("https://anilist.co/callback#token_type=Bearer"))
    }
}
