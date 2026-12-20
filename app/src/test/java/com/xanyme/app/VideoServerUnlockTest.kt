package com.xanyme.app

import com.xanyme.app.data.UnlockHostMarker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Universal second-domain Unlock door contract: a
 * source's stream-failure marker names the video-server
 * host, the app validates it strictly (untrusted input
 * aiming a WebView), a 429 never earns a door, and a
 * finished unlock retries the same source exactly once.
 * Hosts here are examples only — the app hardcodes none.
 */
class VideoServerUnlockTest {

    @Test
    fun validMarkerHostParsesFromPlainText() {
        assertEquals(
            "stream.example.com",
            UnlockHostMarker.parseHost(
                "The video server needs verification. " +
                    "Tap Unlock video server, pass it once, " +
                    "then retry. " +
                    "XANYME_UNLOCK_HOST=stream.example.com"
            )
        )
        assertEquals(
            "embed.example.co.uk",
            UnlockHostMarker.parseHost(
                "XANYME_UNLOCK_HOST=embed.example.co.uk; " +
                    "check failed"
            )
        )
        assertEquals(
            "video-server.example.net",
            UnlockHostMarker.validHost(
                "video-server.example.net"
            )
        )
    }

    @Test
    fun nonCanonicalHostsAreRefusedWhole() {
        // A URL, path, port, userinfo or token glued to
        // the host invalidates the marker — it is never
        // trimmed into shape.
        for (bad in listOf(
            "XANYME_UNLOCK_HOST=https://stream.example.com/",
            "XANYME_UNLOCK_HOST=stream.example.com/embed/abc",
            "XANYME_UNLOCK_HOST=stream.example.com:8443",
            "XANYME_UNLOCK_HOST=user@stream.example.com",
            "XANYME_UNLOCK_HOST=stream.example.com?token=abc",
            "XANYME_UNLOCK_HOST=stream.example.com.",
            "XANYME_UNLOCK_HOST=",
            "no marker in this failure at all"
        )) {
            assertNull(bad, UnlockHostMarker.parseHost(bad))
        }
        assertNull(UnlockHostMarker.parseHost(null))
        assertNull(UnlockHostMarker.parseHost(""))
    }

    @Test
    fun ipLocalhostPrivateUppercaseAndWwwAreRefused() {
        for (bad in listOf(
            "192.168.1.10",
            "10.0.0.5",
            "localhost",
            "player.localhost",
            "nas.local",
            "box.lan",
            "router.home",
            "STREAM.EXAMPLE.COM",
            "Stream.example.com",
            "www.stream.example.com",
            "stream_example.com",
            "stream",
            "-stream.example.com",
            "stream-.example.com",
            "stream..example.com",
            "stream.example.c"
        )) {
            assertNull(bad, UnlockHostMarker.validHost(bad))
            assertNull(
                bad,
                UnlockHostMarker.parseHost(
                    "failed XANYME_UNLOCK_HOST=$bad"
                )
            )
        }
    }

    @Test
    fun markerEarnsDoorBut429NeverDoes() {
        val marker = "check failed " +
            "XANYME_UNLOCK_HOST=stream.example.com"
        assertEquals(
            "stream.example.com",
            UnlockHostMarker.doorHost(marker)
        )
        // No marker, no door.
        assertNull(
            UnlockHostMarker.doorHost("plain HTTP 403 refusal")
        )
        assertNull(UnlockHostMarker.doorHost(null))
        // A real 429 in the same evidence suppresses the
        // door: stop wording stands, no Unlock tap into a
        // rate limit.
        assertNull(
            UnlockHostMarker.doorHost(
                "HTTP 429 too many requests $marker"
            )
        )
        assertNull(
            UnlockHostMarker.doorHost(
                "SourceRateLimitedException: wait $marker"
            )
        )
        // The caller's typed rate-limit evidence too.
        assertNull(
            UnlockHostMarker.doorHost(marker, rateLimited = true)
        )
        // The words alone are not a 429 (standing rule):
        // a check page mentioning limits still earns it.
        assertEquals(
            "stream.example.com",
            UnlockHostMarker.doorHost(
                "rate limit page shown $marker"
            )
        )
    }

    @Test
    fun evidenceWalksCausesAndSuppressed() {
        val inner = RuntimeException(
            "check failed " +
                "XANYME_UNLOCK_HOST=stream.example.com"
        )
        val outer = RuntimeException(
            "No server answered", inner
        ).apply {
            addSuppressed(
                RuntimeException("sibling timed out")
            )
        }
        val evidence = UnlockHostMarker.evidenceOf(outer)
        assertTrue(evidence.contains("No server answered"))
        assertTrue(evidence.contains("sibling timed out"))
        assertEquals(
            "stream.example.com",
            UnlockHostMarker.doorHost(evidence)
        )
    }

    @Test
    fun markerNeverReachesViewerWords() {
        assertEquals(
            "The video server needs verification. " +
                "Tap Unlock video server, then retry.",
            UnlockHostMarker.stripMarker(
                "The video server needs verification. " +
                    "Tap Unlock video server, then retry. " +
                    "XANYME_UNLOCK_HOST=stream.example.com"
            )
        )
        assertEquals(
            "plain failure",
            UnlockHostMarker.stripMarker("plain failure")
        )
    }

    @Test
    fun doorLabelNamesTheMarkerHost() {
        assertEquals(
            "Unlock video server (stream.example.com)",
            UnlockHostMarker.doorLabel("stream.example.com")
        )
    }

    @Test
    fun retrySameSourceOnlyForTheOfferedDoorOnce() {
        // The offered door's unlock finished: retry.
        assertTrue(
            UnlockHostMarker.shouldRetrySameSource(
                doorSourceId = 7L,
                doorHost = "stream.example.com",
                doneSourceId = 7L,
                doneVideoServerHost = "stream.example.com",
                doneNonce = 10L,
                handledNonce = 9L
            )
        )
        // Same completion replayed: no second retry.
        assertFalse(
            UnlockHostMarker.shouldRetrySameSource(
                7L, "stream.example.com",
                7L, "stream.example.com",
                doneNonce = 10L, handledNonce = 10L
            )
        )
        // Catalog Unlock site finish (no video-server
        // host) never retries playback.
        assertFalse(
            UnlockHostMarker.shouldRetrySameSource(
                7L, "stream.example.com",
                7L, null,
                doneNonce = 10L, handledNonce = 9L
            )
        )
        // Another source's unlock, or another host's.
        assertFalse(
            UnlockHostMarker.shouldRetrySameSource(
                7L, "stream.example.com",
                8L, "stream.example.com",
                doneNonce = 10L, handledNonce = 9L
            )
        )
        assertFalse(
            UnlockHostMarker.shouldRetrySameSource(
                7L, "stream.example.com",
                7L, "other.example.com",
                doneNonce = 10L, handledNonce = 9L
            )
        )
    }
}
