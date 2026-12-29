package com.xanyme.app

import com.xanyme.app.data.UnlockHostMarker
import com.xanyme.app.data.plainReason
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
    fun rateLimitedFailureEarnsNoDoorThroughDroppedFallback() {
        val marker = "check failed " +
            "XANYME_UNLOCK_HOST=stream.example.com"
        // The dropped server beside a rate-limited
        // failure must not record the door the 429
        // refused (reviewer P1).
        assertNull(
            UnlockHostMarker.doorEvidence(
                failureEvidence = "HTTP 429 $marker",
                droppedDetails = listOf(marker),
                rateLimited = true
            )
        )
        // Drain shape: a 429 anywhere in the outcome
        // suppresses every error's marker.
        assertNull(
            UnlockHostMarker.doorEvidence(
                failureEvidence = null,
                droppedDetails = listOf(marker, "HTTP 429"),
                rateLimited = true
            )
        )
        // Not rate-limited: failure evidence first,
        // dropped detail as the fallback.
        assertEquals(
            marker,
            UnlockHostMarker.doorEvidence(
                marker, listOf("other $marker"), false
            )
        )
        assertEquals(
            marker,
            UnlockHostMarker.doorEvidence(
                "plain refusal", listOf(marker), false
            )
        )
        // A dropped detail carrying its own real 429
        // earns nothing either.
        assertNull(
            UnlockHostMarker.doorEvidence(
                null, listOf("HTTP 429 $marker"), false
            )
        )
    }

    @Test
    fun doorAdoptionMatchesShowIdentityNotEpisodeAlone() {
        // Same show, same episode: adopted (failover
        // playback of another source included — media
        // identity is the match, not the serving URL).
        assertTrue(
            UnlockHostMarker.doorBelongs(
                doorMediaId = 42,
                doorEpisodeUrl = "https://a.example/ep5",
                doorEpisodeNumber = 5,
                mediaId = 42,
                episodeNumber = 5,
                knownEpisodeUrls = setOf(
                    "https://b.example/ep5"
                )
            )
        )
        // Another show, same episode number: refused.
        assertFalse(
            UnlockHostMarker.doorBelongs(
                42, "https://a.example/ep5", 5,
                mediaId = 99, episodeNumber = 5,
                knownEpisodeUrls = emptySet()
            )
        )
        // A media door never lands in a player that
        // cannot name the same show.
        assertFalse(
            UnlockHostMarker.doorBelongs(
                42, "https://a.example/ep5", 5,
                mediaId = null, episodeNumber = 5,
                knownEpisodeUrls = emptySet()
            )
        )
        // Source-only door: episode URL must be one
        // this player knows is its own.
        assertTrue(
            UnlockHostMarker.doorBelongs(
                null, "https://a.example/ep5", 5,
                mediaId = null, episodeNumber = 5,
                knownEpisodeUrls = setOf(
                    "https://a.example/ep5"
                )
            )
        )
        assertFalse(
            UnlockHostMarker.doorBelongs(
                null, "https://a.example/ep5", 5,
                mediaId = null, episodeNumber = 5,
                knownEpisodeUrls = setOf(
                    "https://other.example/ep5"
                )
            )
        )
        // Wrong episode never belongs.
        assertFalse(
            UnlockHostMarker.doorBelongs(
                42, "https://a.example/ep5", 5,
                mediaId = 42, episodeNumber = 6,
                knownEpisodeUrls = emptySet()
            )
        )
    }

    @Test
    fun reopeningSameDoorNeverReclearsUnfailedClearance() {
        // First tap on a door clears the stale
        // clearance; reopening the same door after a
        // cancel does not clear again.
        assertTrue(
            UnlockHostMarker.shouldClearStaleClearance(
                doorNonce = 7L,
                clearedDoorNonces = emptySet()
            )
        )
        assertFalse(
            UnlockHostMarker.shouldClearStaleClearance(
                doorNonce = 7L,
                clearedDoorNonces = setOf(7L)
            )
        )
        // A fresh failure records a fresh door nonce:
        // that door clears again.
        assertTrue(
            UnlockHostMarker.shouldClearStaleClearance(
                doorNonce = 8L,
                clearedDoorNonces = setOf(7L)
            )
        )
        // Catalog Unlock site road (nonce 0) keeps its
        // clear-every-session shape.
        assertTrue(
            UnlockHostMarker.shouldClearStaleClearance(
                doorNonce = 0L,
                clearedDoorNonces = setOf(7L)
            )
        )
    }

    @Test
    fun evidenceBracketNeverReachesViewerWords() {
        val unlockWords = "The video server needs " +
            "verification. Tap Unlock video server, " +
            "then retry."
        // The bracket is stripped with the marker; the
        // viewer sees the Unlock words, not telemetry
        // and not a bare refusal.
        assertEquals(
            unlockWords,
            plainReason(
                RuntimeException(
                    "$unlockWords " +
                        "[stage=embed code=403] " +
                        "XANYME_UNLOCK_HOST=" +
                        "stream.example.com"
                )
            )
        )
        // code=429 in the bracket must not mislabel a
        // clearance failure as a rate limit.
        assertEquals(
            unlockWords,
            plainReason(
                RuntimeException(
                    "$unlockWords " +
                        "[stage=embed code=429] " +
                        "XANYME_UNLOCK_HOST=" +
                        "stream.example.com"
                )
            )
        )
        assertEquals(
            unlockWords,
            UnlockHostMarker.stripMarker(
                "$unlockWords [stage=embed code=403]"
            )
        )
        // A real HTTP status still reads as one.
        assertEquals(
            "The site is rate-limiting the app " +
                "(HTTP 429)",
            plainReason(RuntimeException("HTTP 429"))
        )
    }

    @Test
    fun videoServerRoadBlocksPrivateAndDowngradeHops() {
        val marker = "stream.example.com"
        assertTrue(
            UnlockHostMarker.videoServerNavigationAllowed(
                marker, "https", "stream.example.com"
            )
        )
        assertTrue(
            UnlockHostMarker.videoServerNavigationAllowed(
                marker, "https", "gateway.example.net"
            )
        )
        // Private / loopback redirects refused.
        for (host in listOf(
            "127.0.0.1", "192.168.1.10", "10.0.0.5",
            "172.16.0.9", "localhost", "nas.local",
            "[::1]"
        )) {
            assertFalse(
                host,
                UnlockHostMarker
                    .videoServerNavigationAllowed(
                        marker, "https", host
                    )
            )
        }
        // Http downgrade off the marker host refused;
        // on the marker host/twin it may stay.
        assertFalse(
            UnlockHostMarker.videoServerNavigationAllowed(
                marker, "http", "gateway.example.net"
            )
        )
        assertTrue(
            UnlockHostMarker.videoServerNavigationAllowed(
                marker, "http", "www.stream.example.com"
            )
        )
        // Capture identity: marker host + www twin only.
        assertTrue(
            UnlockHostMarker.isMarkerHostOrTwin(
                marker, "www.stream.example.com"
            )
        )
        assertFalse(
            UnlockHostMarker.isMarkerHostOrTwin(
                marker, "gateway.example.net"
            )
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

    @Test
    fun synthesisedDoorOpensExactFailingPageOnChallengeOnly() {
        val door = UnlockHostMarker.synthesisedDoor(
            "https://www.stream.example.com/embed/abc?token=x",
            "SourceCloudflareChallengeException: " +
                "cf-mitigated challenge"
        )
        assertEquals("stream.example.com", door?.host)
        assertEquals(
            "https://stream.example.com/embed/abc?token=x",
            door?.targetUrl
        )
        // The token never rides in a printed door.
        assertFalse(door.toString().contains("token"))
        // Plain refusal / plain extraction error / timeout
        // / 429 earn no synthesised door.
        for (evidence in listOf(
            "HTTP 403 refusal",
            "could not extract stream from Server 1",
            "SocketTimeoutException: timed out, challenge",
            "HTTP 429 challenge"
        )) {
            assertNull(
                evidence,
                UnlockHostMarker.synthesisedDoor(
                    "https://stream.example.com/embed/abc",
                    evidence
                )
            )
        }
        assertNull(
            UnlockHostMarker.synthesisedDoor(
                "https://stream.example.com/embed/abc",
                "challenge", rateLimited = true
            )
        )
        // Private / non-URL hoster addresses never aim
        // the WebView.
        assertNull(
            UnlockHostMarker.synthesisedDoor(
                "https://192.168.1.5/embed/abc", "challenge"
            )
        )
        assertNull(
            UnlockHostMarker.synthesisedDoor(
                "slug|12|sub|provider", "challenge"
            )
        )
    }

    @Test
    fun exactTargetProbePassesOnlyOnTheExactCleanPage() {
        val target =
            "https://stream.example.com/embed/abc?token=x"
        assertTrue(
            UnlockHostMarker.exactTargetProbePassed(
                target, target,
                challengePage = false,
                mainFrameHttpStatus = null
            )
        )
        // Bounce to the homepage is not the exact page.
        assertFalse(
            UnlockHostMarker.exactTargetProbePassed(
                target, "https://stream.example.com/",
                challengePage = false,
                mainFrameHttpStatus = null
            )
        )
        // Check page still up, or a refusal status: no pass.
        for (status in listOf(401, 403, 429, 503)) {
            assertFalse(
                UnlockHostMarker.exactTargetProbePassed(
                    target, target,
                    challengePage = false,
                    mainFrameHttpStatus = status
                )
            )
        }
        assertFalse(
            UnlockHostMarker.exactTargetProbePassed(
                target, target,
                challengePage = true,
                mainFrameHttpStatus = null
            )
        )
        // A homepage target can never probe-pass.
        assertFalse(
            UnlockHostMarker.exactTargetProbePassed(
                "https://stream.example.com/",
                "https://stream.example.com/",
                challengePage = false,
                mainFrameHttpStatus = null
            )
        )
        assertTrue(UnlockHostMarker.truePass(false, true))
        assertTrue(UnlockHostMarker.truePass(true, false))
        assertFalse(UnlockHostMarker.truePass(false, false))
    }

    @Test
    fun catalogTargetKeepsExactPageOnlyInHomeFamily() {
        assertEquals(
            "https://api.example.com/anime?page=2",
            UnlockHostMarker.catalogTarget(
                "https://api.example.com/anime?page=2",
                "https://example.com/"
            )
        )
        // Cross-family https exact page (source's own
        // API host): exact page opens, never homepage.
        assertEquals(
            "https://other.example.net/anime",
            UnlockHostMarker.catalogTarget(
                "https://other.example.net/anime",
                "https://example.com/"
            )
        )
        assertEquals(
            "https://example.com/",
            UnlockHostMarker.catalogTarget(
                "http://other.example.net/anime",
                "https://example.com/"
            )
        )
        // Marker-door target must sit on the door host.
        assertEquals(
            "https://stream.example.com/embed/abc",
            UnlockHostMarker.unlockTargetForDoor(
                "stream.example.com",
                "https://www.stream.example.com/embed/abc"
            )
        )
        assertNull(
            UnlockHostMarker.unlockTargetForDoor(
                "stream.example.com",
                "https://other.example.net/embed/abc"
            )
        )
    }
}
