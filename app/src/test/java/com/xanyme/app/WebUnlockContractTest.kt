package com.xanyme.app

import com.xanyme.app.data.SourceWebUnlock
import com.xanyme.app.data.UnlockGate
import eu.kanade.tachiyomi.network.AndroidCookieJar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WebView unlock (Cloudflare / gateway solver) guards:
 * the unlock page can only ever be a real http(s) site,
 * clearance detection is name-exact (a cookie merely
 * containing the word never finishes the solve), the
 * check page itself never counts as solved, and cookie
 * capture/storage is generic-host — a check solved on
 * www unlocks the bare host and subdomains, for any site.
 */
class WebUnlockContractTest {

    @Test
    fun unlockUrlNormalizesSchemelessHost() {
        assertEquals(
            "https://example.com/",
            SourceWebUnlock.normalizeUnlockUrl("example.com")
        )
        assertEquals(
            "https://www.example.com/anime",
            SourceWebUnlock.normalizeUnlockUrl(
                "https://www.example.com/anime"
            )
        )
    }

    @Test
    fun unlockUrlRefusesNonWebSchemes() {
        assertNull(SourceWebUnlock.normalizeUnlockUrl("file:///etc/passwd"))
        assertNull(
            SourceWebUnlock.normalizeUnlockUrl("javascript:alert(1)")
        )
        assertNull(SourceWebUnlock.normalizeUnlockUrl("intent://scan"))
        assertNull(SourceWebUnlock.normalizeUnlockUrl(""))
        assertNull(SourceWebUnlock.normalizeUnlockUrl(null))
        assertNull(SourceWebUnlock.normalizeUnlockUrl("localhost"))
    }

    @Test
    fun clearanceNeedsTheRealCookieWithAValue() {
        assertTrue(SourceWebUnlock.hasClearance("cf_clearance=abc123"))
        assertTrue(
            SourceWebUnlock.hasClearance("session=x; cf_clearance=abc")
        )
        assertTrue(SourceWebUnlock.hasClearance("__ddg1_=abc"))
        assertFalse(SourceWebUnlock.hasClearance("cf_clearance="))
        assertFalse(SourceWebUnlock.hasClearance("xcf_clearance=abc"))
        assertFalse(SourceWebUnlock.hasClearance("clearance=abc"))
        assertFalse(SourceWebUnlock.hasClearance(null))
        assertFalse(SourceWebUnlock.hasClearance(""))
    }

    @Test
    fun challengePageIsNotSolvedYet() {
        assertTrue(
            SourceWebUnlock.isChallengePage(
                "https://example.com/", "Just a moment..."
            )
        )
        assertTrue(
            SourceWebUnlock.isChallengePage(
                "https://example.com/cdn-cgi/challenge-platform/x",
                "example.com"
            )
        )
        assertFalse(
            SourceWebUnlock.isChallengePage(
                "https://example.com/", "Example Anime"
            )
        )
    }

    @Test
    fun hostVariantsCoverWwwAndBare() {
        val fromWww = SourceWebUnlock.hostVariants(
            "https://www.example.com/anime"
        )
        assertTrue(fromWww.any { it.contains("://www.example.com") })
        assertTrue(fromWww.any { it.contains("://example.com") })
        val fromBare = SourceWebUnlock.hostVariants(
            "https://example.com/"
        )
        assertEquals(fromWww.toSet(), fromBare.toSet())
    }

    @Test
    fun cookieHeaderParseKeepsEqualsInValues() {
        val pairs = AndroidCookieJar.parseCookieHeader(
            "cf_clearance=abc==; session=xyz; broken; =noname"
        )
        assertEquals(
            listOf("cf_clearance" to "abc==", "session" to "xyz"),
            pairs
        )
        assertTrue(AndroidCookieJar.parseCookieHeader(null).isEmpty())
        assertTrue(AndroidCookieJar.parseCookieHeader("").isEmpty())
    }

    @Test
    fun domainKeysWalkParentsOnly() {
        assertEquals(
            listOf("www.api.example.com", "api.example.com", "example.com"),
            AndroidCookieJar.domainKeysFor("www.api.example.com")
        )
        assertEquals(
            listOf("example.com"),
            AndroidCookieJar.domainKeysFor("example.com")
        )
    }

    // ---- Row 304: Unlock must wait for true success ----

    @Test
    fun staleClearanceNeverPasses() {
        // The 1.22.46 bug: clearance already sitting there
        // (seeded/leftover) on a loaded site page closed
        // the panel on the first poll. It must never pass,
        // however long it sits.
        val gate = UnlockGate(staleFingerprints = setOf(111))
        for (t in 0L..60_000L step 900L) {
            assertEquals(
                UnlockGate.Phase.VERIFYING,
                gate.observe(t, 111, challengePage = false, pageLoaded = true)
            )
        }
    }

    @Test
    fun freshClearancePassesOnlyAfterStableWindow() {
        val gate = UnlockGate(staleFingerprints = setOf(111))
        // Fresh value appears at 10 s on the loaded site.
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(10_000, 222, challengePage = false, pageLoaded = true)
        )
        assertTrue(gate.confirming)
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(14_999, 222, challengePage = false, pageLoaded = true)
        )
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(15_000, 222, challengePage = false, pageLoaded = true)
        )
    }

    @Test
    fun verificationLoopRestartsStability() {
        // Owner's browser evidence: success, then verifying
        // again. The check page returning must restart the
        // whole stability window, not pass on the first
        // apparent success.
        val gate = UnlockGate()
        gate.observe(20_000, 222, challengePage = false, pageLoaded = true)
        gate.observe(24_000, 222, challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(24_900, 222, challengePage = true, pageLoaded = true)
        )
        // Back on the site at 40 s: a full new window.
        gate.observe(40_000, 222, challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(44_999, 222, challengePage = false, pageLoaded = true)
        )
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(45_000, 222, challengePage = false, pageLoaded = true)
        )
    }

    @Test
    fun clearanceRotationOrLossRestartsStability() {
        val gate = UnlockGate()
        gate.observe(0, 222, challengePage = false, pageLoaded = true)
        // Value rotates mid-window: capture must wait for
        // the final value to settle.
        gate.observe(4_000, 333, challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(8_999, 333, challengePage = false, pageLoaded = true)
        )
        // Clearance vanishes: no pass, not confirming.
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(9_500, null, challengePage = false, pageLoaded = true)
        )
        assertFalse(gate.confirming)
        gate.observe(10_000, 333, challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(15_000, 333, challengePage = false, pageLoaded = true)
        )
    }

    @Test
    fun loadingOrChallengePageNeverPasses() {
        val gate = UnlockGate()
        for (t in 0L..30_000L step 900L) {
            assertEquals(
                UnlockGate.Phase.VERIFYING,
                gate.observe(t, 222, challengePage = false, pageLoaded = false)
            )
            assertEquals(
                UnlockGate.Phase.VERIFYING,
                gate.observe(t, 222, challengePage = true, pageLoaded = true)
            )
        }
    }

    @Test
    fun noClearanceTimesOutHonestlyAndLatePassStillWins() {
        val gate = UnlockGate()
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(89_999, null, challengePage = false, pageLoaded = true)
        )
        assertEquals(
            UnlockGate.Phase.TIMED_OUT,
            gate.observe(90_000, null, challengePage = false, pageLoaded = true)
        )
        // Timed out is a message, not a close: a clearance
        // earned after it still passes normally.
        gate.observe(95_000, 222, challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(100_000, 222, challengePage = false, pageLoaded = true)
        )
    }

    @Test
    fun doneBeforePassWarnsThenFinishesAnyway() {
        val gate = UnlockGate()
        gate.observe(1_000, null, challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.DoneDecision.WARN, gate.doneDecision()
        )
        assertEquals(
            UnlockGate.DoneDecision.FINISH_ANYWAY, gate.doneDecision()
        )
    }

    @Test
    fun doneAfterPassFinishesAtOnce() {
        val gate = UnlockGate()
        gate.observe(0, 222, challengePage = false, pageLoaded = true)
        gate.observe(5_000, 222, challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.DoneDecision.FINISH, gate.doneDecision()
        )
    }

    @Test
    fun clearanceFingerprintTracksValueNotOrder() {
        val a = SourceWebUnlock.clearanceFingerprint(
            "session=x; cf_clearance=abc"
        )
        val b = SourceWebUnlock.clearanceFingerprint(
            "cf_clearance=abc; session=y"
        )
        val rotated = SourceWebUnlock.clearanceFingerprint(
            "cf_clearance=def"
        )
        assertEquals(a, b)
        assertTrue(a != rotated)
        assertNull(SourceWebUnlock.clearanceFingerprint("session=x"))
        assertNull(SourceWebUnlock.clearanceFingerprint("cf_clearance="))
        assertNull(SourceWebUnlock.clearanceFingerprint(null))
    }

    @Test
    fun removalKeysSweepWwwAndBare() {
        val fromBare = AndroidCookieJar.removalKeysFor("example.com")
        assertTrue("example.com" in fromBare)
        assertTrue("www.example.com" in fromBare)
        val fromWww = AndroidCookieJar.removalKeysFor("www.example.com")
        assertEquals(fromBare.toSet(), fromWww.toSet())
        // A real subdomain sweeps itself + parents + twin,
        // never a sibling.
        val sub = AndroidCookieJar.removalKeysFor("api.example.com")
        assertTrue("api.example.com" in sub)
        assertTrue("example.com" in sub)
        assertFalse("other.example.com" in sub)
    }

    @Test
    fun importDomainFoldsWwwOnly() {
        assertEquals(
            "example.com",
            AndroidCookieJar.importDomainFor("www.example.com")
        )
        assertEquals(
            "example.com",
            AndroidCookieJar.importDomainFor("example.com")
        )
        // A real subdomain is not widened to the parent.
        assertEquals(
            "api.example.com",
            AndroidCookieJar.importDomainFor("api.example.com")
        )
    }
}
