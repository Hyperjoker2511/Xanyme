package com.xanyme.app

import com.xanyme.app.data.UnlockGate
import com.xanyme.app.data.UnlockReplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Patch 4 contracts (1.22.55 proof, Phase B):
 * true-pass by replaying the exact failing request
 * (pass only on a non-challenge response; page-
 * finished / challenge-text-gone is not a pass),
 * session-key as additional signal never sole pass,
 * 429 never passes and stops replaying, bounded
 * replay budget, UA-lockstep host key, cookie merge
 * for the replay header. Pure JVM; the full-screen
 * surface, Media3 release, focus restore and device
 * replay are phone/TV proof still owed.
 */
class Patch4UnlockContractTest {

    private val exact =
        "https://video.example.com/embed/abc123"
    private val home = "https://video.example.com/"

    // ---- Replay judge ----

    @Test
    fun exactPageCleanResponsePasses() {
        assertEquals(
            UnlockReplay.Verdict.PASSED,
            UnlockReplay.judge(
                exact, exact, 200, null,
                "<html><title>Watch</title></html>"
            )
        )
        // www/bare twin final hop is the same site.
        assertEquals(
            UnlockReplay.Verdict.PASSED,
            UnlockReplay.judge(
                exact,
                "https://www.video.example.com/embed/abc123",
                200, null, "<html>ok</html>"
            )
        )
    }

    @Test
    fun challengeSignalsNeverPass() {
        // cf-mitigated header, whatever the status.
        assertEquals(
            UnlockReplay.Verdict.CHALLENGE,
            UnlockReplay.judge(
                exact, exact, 200, "challenge", "<html>"
            )
        )
        // Challenge text in the body.
        assertEquals(
            UnlockReplay.Verdict.CHALLENGE,
            UnlockReplay.judge(
                exact, exact, 200, null,
                "<title>Just a moment...</title>"
            )
        )
        assertEquals(
            UnlockReplay.Verdict.CHALLENGE,
            UnlockReplay.judge(
                exact, exact, 403, null, "<html>no</html>"
            )
        )
        assertEquals(
            UnlockReplay.Verdict.CHALLENGE,
            UnlockReplay.judge(
                exact, exact, 401, null, null
            )
        )
    }

    @Test
    fun rateLimitIsItsOwnVerdict() {
        // 429 never Unlock, never a pass — and the
        // caller stops replaying on this verdict.
        assertEquals(
            UnlockReplay.Verdict.RATE_LIMITED,
            UnlockReplay.judge(
                exact, exact, 429, null, "slow down"
            )
        )
        assertFalse(
            UnlockReplay.mayReplay(
                attempts = 1, lastAttemptMs = 0L,
                nowMs = 999_999L, rateLimited = true
            )
        )
    }

    @Test
    fun homepageBounceAndOffHostNeverPass() {
        // Exact page bounced to the homepage: soft
        // refusal, not a pass.
        assertEquals(
            UnlockReplay.Verdict.FAILED,
            UnlockReplay.judge(
                exact, home, 200, null, "<html>home</html>"
            )
        )
        // Bounced to another host (login gateway).
        assertEquals(
            UnlockReplay.Verdict.FAILED,
            UnlockReplay.judge(
                exact, "https://login.other.example.com/",
                200, null, "<html>login</html>"
            )
        )
        // Error/gone pages are not unlocked pages.
        assertEquals(
            UnlockReplay.Verdict.FAILED,
            UnlockReplay.judge(
                exact, exact, 404, null, null
            )
        )
        assertEquals(
            UnlockReplay.Verdict.FAILED,
            UnlockReplay.judge(
                exact, exact, 503, null, null
            )
        )
        assertEquals(
            UnlockReplay.Verdict.FAILED,
            UnlockReplay.judge(
                exact, null, null, null, null
            )
        )
    }

    // ---- Replay plan ----

    @Test
    fun planPrefersExactPageNeverHomepage() {
        val plan = UnlockReplay.plan(
            exactTargetUrl = exact,
            openedUrl = home,
            sessionDoor = false,
            looksSigned = { false }
        )
        assertEquals(exact, plan.url)
        assertTrue(plan.exact)
        assertTrue(plan.required)
    }

    @Test
    fun planHomepageRoadIsNotExact() {
        val plan = UnlockReplay.plan(
            exactTargetUrl = null,
            openedUrl = home,
            sessionDoor = false,
            looksSigned = { false }
        )
        assertEquals(home, plan.url)
        assertFalse(plan.exact)
        assertTrue(plan.required)
    }

    @Test
    fun planSessionEpisodePageIsExact() {
        val episode = "https://site.example.com/watch/ep-1"
        val plan = UnlockReplay.plan(
            exactTargetUrl = null,
            openedUrl = episode,
            sessionDoor = true,
            looksSigned = { false }
        )
        assertEquals(episode, plan.url)
        assertTrue(plan.exact)
        // Session door on the site root (Open new
        // site): homepage road, never exact.
        val root = UnlockReplay.plan(
            exactTargetUrl = null,
            openedUrl = "https://site.example.com/",
            sessionDoor = true,
            looksSigned = { false }
        )
        assertFalse(root.exact)
    }

    @Test
    fun planSignedLinkIsNeverReplayed() {
        // Replaying could burn a single-use link: the
        // gate falls back to the older signals.
        val plan = UnlockReplay.plan(
            exactTargetUrl = exact + "?token=one-time",
            openedUrl = home,
            sessionDoor = false,
            looksSigned = { "token=" in it }
        )
        assertFalse(plan.required)
        assertTrue(plan.exact)
    }

    @Test
    fun replayBudgetIsBounded() {
        assertTrue(
            UnlockReplay.mayReplay(0, 0L, 0L, false)
        )
        // Cooldown between attempts.
        assertFalse(
            UnlockReplay.mayReplay(
                1, 1_000L,
                1_000L + UnlockReplay.COOLDOWN_MS - 1,
                false
            )
        )
        assertTrue(
            UnlockReplay.mayReplay(
                1, 1_000L,
                1_000L + UnlockReplay.COOLDOWN_MS,
                false
            )
        )
        // Attempt cap.
        assertFalse(
            UnlockReplay.mayReplay(
                UnlockReplay.MAX_ATTEMPTS, 0L,
                999_999L, false
            )
        )
    }

    // ---- Gate matrix ----

    private fun cf(value: Int) =
        mapOf("cf_clearance" to setOf(value))

    @Test
    fun freshClearanceAloneNoLongerPasses() {
        // The Patch 4 change: page-finished + fresh
        // clearance, replay still answering challenge
        // (or not yet proved) = no auto-pass, however
        // long it sits. Done/Use anyway stays honest.
        val gate = UnlockGate()
        for (t in 0L..60_000L step 5_000L) {
            assertEquals(
                UnlockGate.Phase.VERIFYING,
                gate.observe(
                    elapsedMs = t,
                    clearanceFingerprints = cf(222),
                    challengePage = false,
                    pageLoaded = true,
                    replayPassed = false,
                    replayRequired = true,
                    replayExact = true
                )
            )
        }
        assertFalse(gate.confirming)
        assertTrue(gate.clearanceEligibleNow)
    }

    @Test
    fun replayPassHeldStablePasses() {
        val gate = UnlockGate()
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(
                elapsedMs = 10_000,
                clearanceFingerprints = cf(222),
                challengePage = false,
                pageLoaded = true,
                replayPassed = true,
                replayRequired = true,
                replayExact = true
            )
        )
        assertTrue(gate.confirming)
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(
                elapsedMs = 10_000 + UnlockGate.STABLE_MS,
                clearanceFingerprints = cf(222),
                challengePage = false,
                pageLoaded = true,
                replayPassed = true,
                replayRequired = true,
                replayExact = true
            )
        )
    }

    @Test
    fun exactReplayPassNeedsNoClearanceCookie() {
        // IP-bound gate, no known cookie: the exact
        // request answering clean is itself the proof.
        val gate = UnlockGate()
        gate.observe(
            elapsedMs = 0,
            clearanceFingerprints = emptyMap(),
            challengePage = false,
            pageLoaded = true,
            replayPassed = true,
            replayRequired = true,
            replayExact = true
        )
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(
                elapsedMs = UnlockGate.STABLE_MS,
                clearanceFingerprints = emptyMap(),
                challengePage = false,
                pageLoaded = true,
                replayPassed = true,
                replayRequired = true,
                replayExact = true
            )
        )
    }

    @Test
    fun homepageReplayAloneProvesNothing() {
        val gate = UnlockGate()
        for (t in 0L..30_000L step 5_000L) {
            assertEquals(
                UnlockGate.Phase.VERIFYING,
                gate.observe(
                    elapsedMs = t,
                    clearanceFingerprints = emptyMap(),
                    challengePage = false,
                    pageLoaded = true,
                    replayPassed = true,
                    replayRequired = true,
                    replayExact = false
                )
            )
        }
        // Fresh clearance beside the clean homepage
        // replay passes through stability.
        gate.observe(
            elapsedMs = 40_000,
            clearanceFingerprints = cf(222),
            challengePage = false,
            pageLoaded = true,
            replayPassed = true,
            replayRequired = true,
            replayExact = false
        )
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(
                elapsedMs = 40_000 + UnlockGate.STABLE_MS,
                clearanceFingerprints = cf(222),
                challengePage = false,
                pageLoaded = true,
                replayPassed = true,
                replayRequired = true,
                replayExact = false
            )
        )
    }

    @Test
    fun sessionAloneNeverPasses() {
        // Session-key probe: additional signal only.
        // Replay required road: session without a
        // proved replay never passes.
        val gate = UnlockGate()
        for (t in 0L..30_000L step 5_000L) {
            assertEquals(
                UnlockGate.Phase.VERIFYING,
                gate.observe(
                    elapsedMs = t,
                    clearanceFingerprints = emptyMap(),
                    challengePage = false,
                    pageLoaded = true,
                    sessionEarned = true,
                    replayPassed = false,
                    replayRequired = true,
                    replayExact = true,
                    sessionRequired = true
                )
            )
        }
        // Signed-road fallback: session alone still
        // never passes; clearance must stand beside it.
        val fallback = UnlockGate()
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            fallback.observe(
                elapsedMs = 30_000,
                clearanceFingerprints = emptyMap(),
                challengePage = false,
                pageLoaded = true,
                sessionEarned = true,
                replayRequired = false,
                sessionRequired = true
            )
        )
    }

    @Test
    fun sessionPlusReplayPasses() {
        val gate = UnlockGate()
        // Replay proved, session not yet earned: the
        // app retry would still fail the session gate.
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(
                elapsedMs = 10_000,
                clearanceFingerprints = emptyMap(),
                challengePage = false,
                pageLoaded = true,
                sessionEarned = false,
                replayPassed = true,
                replayRequired = true,
                replayExact = true,
                sessionRequired = true
            )
        )
        gate.observe(
            elapsedMs = 20_000,
            clearanceFingerprints = emptyMap(),
            challengePage = false,
            pageLoaded = true,
            sessionEarned = true,
            replayPassed = true,
            replayRequired = true,
            replayExact = true,
            sessionRequired = true
        )
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(
                elapsedMs = 20_000 + UnlockGate.STABLE_MS,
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
    fun challengePageVoidsConfirmingReplay() {
        val gate = UnlockGate()
        gate.observe(
            elapsedMs = 0,
            clearanceFingerprints = cf(222),
            challengePage = false,
            pageLoaded = true,
            replayPassed = true,
            replayRequired = true,
            replayExact = true
        )
        assertTrue(gate.confirming)
        // Verification loop: check page back, panel
        // voids the replay pass, gate resets.
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(
                elapsedMs = 4_000,
                clearanceFingerprints = cf(222),
                challengePage = true,
                pageLoaded = true,
                replayPassed = false,
                replayRequired = true,
                replayExact = true
            )
        )
        assertFalse(gate.confirming)
    }

    // ---- Cookie merge + UA lockstep key ----

    @Test
    fun capturedCookiesWinOverJarCopies() {
        val merged = UnlockReplay.mergeCookieHeaders(
            listOf(
                "cf_clearance=stale; session=old",
                "session=fresh; cf_clearance=earned"
            )
        )
        assertEquals(
            "cf_clearance=earned; session=fresh",
            merged
        )
        assertNull(
            UnlockReplay.mergeCookieHeaders(
                listOf(null, "", "broken")
            )
        )
    }

    @Test
    fun userAgentLockstepKeyFoldsWwwOnly() {
        assertEquals(
            "example.com",
            UnlockReplay.userAgentHostKey(
                "www.example.com"
            )
        )
        assertEquals(
            "example.com",
            UnlockReplay.userAgentHostKey("EXAMPLE.com")
        )
        // A real subdomain keeps its own entry.
        assertEquals(
            "api.example.com",
            UnlockReplay.userAgentHostKey(
                "api.example.com"
            )
        )
        assertNull(UnlockReplay.userAgentHostKey("localhost"))
        assertNull(UnlockReplay.userAgentHostKey("127.0.0.1"))
        assertNull(UnlockReplay.userAgentHostKey(null))
        assertNull(UnlockReplay.userAgentHostKey(""))
    }
}
