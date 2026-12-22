package com.xanyme.app

import com.xanyme.app.data.AniListAuth
import com.xanyme.app.data.MalAuth
import com.xanyme.app.data.QrCrypto
import com.xanyme.app.data.isValidPairUri
import com.xanyme.app.ui.screens.skipPillVisible
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 1.22.10 guards (pure seams): skip auto-window rule,
 * QR payload encryption round-trip, auth URLs audited
 * character by character. Device behaviour is owner
 * phone+box proof; NOT run in the slim [skip-tests] gate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class Regression12210ContractTest {

    @Test
    fun skipAutoWindowThenControls() {
        // Fullscreen auto window: shows even controls off.
        assertTrue(
            skipPillVisible(
                chromeWanted = false, hasActiveSkip = true,
                autoSkip = false, overlayOpen = false,
                inAutoWindow = true
            )
        )
        // After window, controls off: gone.
        assertFalse(
            skipPillVisible(
                chromeWanted = false, hasActiveSkip = true,
                autoSkip = false, overlayOpen = false,
                inAutoWindow = false
            )
        )
        // After window, controls on: Skip with controls.
        assertTrue(
            skipPillVisible(
                chromeWanted = true, hasActiveSkip = true,
                autoSkip = false, overlayOpen = false
            )
        )
        // Lock/PiP/loading outrank the auto window.
        assertFalse(
            skipPillVisible(
                chromeWanted = false, hasActiveSkip = true,
                autoSkip = false, overlayOpen = false,
                inAutoWindow = true, baseBlocked = true
            )
        )
        // Auto-skip never shows a pill.
        assertFalse(
            skipPillVisible(
                chromeWanted = true, hasActiveSkip = true,
                autoSkip = true, overlayOpen = false,
                inAutoWindow = true
            )
        )
    }

    @Test
    fun qrPayloadEncryptsToTvKeyOnly() {
        val tv = QrCrypto.generateKeyPair()
        val nonce = QrCrypto.randomNonce()
        val plain = """{"nonce":"$nonce","kind":"anilist","code":"one-time"}"""
        val encrypted = QrCrypto.encrypt(
            QrCrypto.b64(tv.public.encoded), nonce, plain
        )
        assertFalse(encrypted.contains("one-time"))
        assertEquals(plain, QrCrypto.decrypt(tv.private, nonce, encrypted))
        // Wrong nonce / wrong key cannot read it.
        assertEquals(null, QrCrypto.decrypt(tv.private, "other", encrypted))
        val stranger = QrCrypto.generateKeyPair()
        assertEquals(null, QrCrypto.decrypt(stranger.private, nonce, encrypted))
    }

    @Test
    fun authUrlsExact() {
        assertEquals(
            "https://anilist.co/api/v2/oauth/authorize?client_id=58835" +
                "&redirect_uri=https%3A%2F%2Fanilist.co%2Fapi%2Fv2%2Foauth%2Fpin" +
                "&response_type=code",
            AniListAuth.AUTHORIZE_URL
        )
        assertEquals("https://anilist.co/api/v2/oauth/pin", AniListAuth.PIN_PAGE_URL)
        assertEquals("xanyme://oauth", MalAuth.REDIRECT_URI)
        val url = MalAuth.authorizeUrl(
            MalAuth.PendingAuth(verifier = "verifier-123", state = "state-456")
        )
        assertEquals(
            "https://myanimelist.net/v1/oauth2/authorize" +
                "?response_type=code" +
                "&client_id=${MalAuth.CLIENT_ID}" +
                "&redirect_uri=xanyme%3A%2F%2Foauth" +
                "&code_challenge=verifier-123" +
                "&code_challenge_method=plain" +
                "&state=state-456",
            url
        )
    }

    @Test
    fun pairDeepLinkValidation() {
        val tv = QrCrypto.generateKeyPair()
        val pub = QrCrypto.b64(tv.public.encoded)
        val now = 1_700_000_000_000L
        fun uri(host: String, exp: Long = now + 240_000L) =
            "xanyme://pair?host=$host&port=54321" +
                "&nonce=abcdefghijklmnopqrstuv&match=1234&exp=$exp" +
                "&pub=$pub&mc=${"a".repeat(64)}&ms=${"b".repeat(32)}"
        assertTrue(isValidPairUri(uri("192.168.1.20"), now))
        assertTrue(isValidPairUri(uri("10.0.0.5"), now))
        // Public / loopback hosts and stale links refused.
        assertFalse(isValidPairUri(uri("8.8.8.8"), now))
        assertFalse(isValidPairUri(uri("127.0.0.1"), now))
        assertFalse(isValidPairUri(uri("192.168.1.20", now - 3_600_000L), now))
        assertFalse(isValidPairUri("xanyme://pair?host=192.168.1.20", now))
        assertFalse(isValidPairUri("xanyme://oauth?code=x", now))
    }
}
