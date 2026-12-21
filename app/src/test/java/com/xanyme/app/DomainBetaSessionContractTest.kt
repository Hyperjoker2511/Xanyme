package com.xanyme.app

import com.xanyme.app.data.UnlockGate
import com.xanyme.app.data.UnlockHostMarker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.22.53 Patch 2 (Beta domain + watch session +
 * automatic recovery), Patch 4 amended: session
 * earned in page storage is an additional signal
 * beside the true-pass replay, never the sole pass;
 * a homepage
 * with neither never passes; session-gate evidence
 * earns the exact door, 429 never does; the door
 * target is the episode page on the effective domain.
 */
class DomainBetaSessionContractTest {

    @Test
    fun sessionEarnedPlusReplayPassesAfterStability() {
        val gate = UnlockGate()
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(
                elapsedMs = 1_000,
                clearanceFingerprints = emptyMap(),
                challengePage = false,
                pageLoaded = true,
                sessionEarned = true,
                replayPassed = true,
                replayRequired = true,
                replayExact = true,
                sessionRequired = true
            )
        )
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(
                elapsedMs = 1_000 + UnlockGate.STABLE_MS,
                clearanceFingerprints = emptyMap(),
                challengePage = false,
                pageLoaded = true,
                sessionEarned = true,
                replayPassed = true,
                replayRequired = true,
                replayExact = true,
                sessionRequired = true
            )
        )
    }

    @Test
    fun noSessionNoClearanceNeverPasses() {
        val gate = UnlockGate()
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(
                elapsedMs = 30_000,
                clearanceFingerprints = emptyMap(),
                challengePage = false,
                pageLoaded = true,
                sessionEarned = false
            )
        )
        assertEquals(
            UnlockGate.Phase.TIMED_OUT,
            gate.observe(
                elapsedMs = UnlockGate.TIMEOUT_MS,
                clearanceFingerprints = emptyMap(),
                challengePage = false,
                pageLoaded = true,
                sessionEarned = false
            )
        )
    }

    @Test
    fun sessionOnChallengePageDoesNotPass() {
        val gate = UnlockGate()
        gate.observe(
            elapsedMs = 1_000,
            clearanceFingerprints = emptyMap(),
            challengePage = false,
            pageLoaded = true,
            sessionEarned = true
        )
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(
                elapsedMs = 1_000 + UnlockGate.STABLE_MS,
                clearanceFingerprints = emptyMap(),
                challengePage = true,
                pageLoaded = true,
                sessionEarned = true
            )
        )
    }

    @Test
    fun sessionGateEvidenceShapes() {
        assertTrue(
            UnlockHostMarker.isSessionGateEvidence(
                "SessionException: Open AniChan in " +
                    "WebView and play an episode there " +
                    "to pass its check, then retry"
            )
        )
        assertTrue(
            UnlockHostMarker.isSessionGateEvidence(
                "watch session missing"
            )
        )
        assertFalse(
            UnlockHostMarker.isSessionGateEvidence(
                "HTTP 429 too many requests session"
            )
        )
        assertFalse(
            UnlockHostMarker.isSessionGateEvidence(
                "session expired, login again"
            )
        )
        assertFalse(
            UnlockHostMarker.isSessionGateEvidence(null)
        )
    }

    @Test
    fun sessionDoorTargetOnEffectiveDomain() {
        assertEquals(
            "anichan.to" to
                "https://anichan.to/anime/101922/x/9",
            UnlockHostMarker.sessionDoorTarget(
                "https://anichan.to",
                "https://anichan.net/anime/101922/x/9"
            )
        )
        assertEquals(
            "anichan.to" to
                "https://anichan.to/anime/101922/x/9?ep=9",
            UnlockHostMarker.sessionDoorTarget(
                "https://www.anichan.to/",
                "/anime/101922/x/9?ep=9"
            )
        )
        assertEquals(
            "anichan.to" to "https://anichan.to/",
            UnlockHostMarker.sessionDoorTarget(
                "https://anichan.to", ""
            )
        )
        assertNull(
            UnlockHostMarker.sessionDoorTarget(
                "https://127.0.0.1", "/anime/1"
            )
        )
        assertNull(
            UnlockHostMarker.sessionDoorTarget(null, "/x")
        )
    }
}
