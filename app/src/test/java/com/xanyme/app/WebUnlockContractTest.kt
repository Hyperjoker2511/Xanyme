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

    private fun cf(vararg values: Int): Map<String, Set<Int>> =
        mapOf("cf_clearance" to values.toSet())

    @Test
    fun staleClearanceNeverPasses() {
        // The 1.22.46 bug: clearance already sitting there
        // (seeded/leftover) on a loaded site page closed
        // the panel on the first poll. It must never pass,
        // however long it sits.
        val gate = UnlockGate(staleFingerprints = cf(111))
        for (t in 0L..60_000L step 900L) {
            assertEquals(
                UnlockGate.Phase.VERIFYING,
                gate.observe(t, cf(111), challengePage = false, pageLoaded = true)
            )
        }
    }

    @Test
    fun staleSubsetNeverReadsAsFresh() {
        // Patch5 reviewer P1: the jar held cf+ddg before
        // the session; clearing removed the ddg but the
        // stale cf survived. The old combined hash changed
        // (subset != whole) and read as fresh. Per name,
        // the surviving cf is still the stale value.
        val stale = mapOf(
            "cf_clearance" to setOf(111),
            "__ddg1_" to setOf(222)
        )
        val gate = UnlockGate(staleFingerprints = stale)
        for (t in 0L..30_000L step 900L) {
            assertEquals(
                UnlockGate.Phase.VERIFYING,
                gate.observe(t, cf(111), challengePage = false, pageLoaded = true)
            )
        }
        assertFalse(gate.confirming)
        // A genuinely new cf value is fresh (patch6:
        // on a Cloudflare gate only cf counts).
        gate.observe(40_000, cf(999), challengePage = false, pageLoaded = true)
        assertTrue(gate.confirming)
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(45_000, cf(999), challengePage = false, pageLoaded = true)
        )
    }

    @Test
    fun freshTwinIsNotMaskedByStaleVariant() {
        // Patch5 reviewer P1: www still shows the stale
        // copy while the bare host earned a fresh one.
        // Merged per name, the fresh value is seen beside
        // the stale one — never masked by probe order.
        val merged = SourceWebUnlock.mergeFingerprints(
            listOf(
                SourceWebUnlock.clearanceFingerprints(
                    "cf_clearance=stale"
                ),
                SourceWebUnlock.clearanceFingerprints(
                    "session=x; cf_clearance=fresh"
                )
            )
        )
        val stale = SourceWebUnlock.clearanceFingerprints(
            "cf_clearance=stale"
        )
        val gate = UnlockGate(staleFingerprints = stale)
        gate.observe(0, merged, challengePage = false, pageLoaded = true)
        assertTrue(gate.confirming)
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(5_000, merged, challengePage = false, pageLoaded = true)
        )
    }

    @Test
    fun freshClearancePassesOnlyAfterStableWindow() {
        val gate = UnlockGate(staleFingerprints = cf(111))
        // Fresh value appears at 10 s on the loaded site.
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(10_000, cf(222), challengePage = false, pageLoaded = true)
        )
        assertTrue(gate.confirming)
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(14_999, cf(222), challengePage = false, pageLoaded = true)
        )
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(15_000, cf(222), challengePage = false, pageLoaded = true)
        )
    }

    @Test
    fun verificationLoopRestartsStability() {
        // Owner's browser evidence: success, then verifying
        // again. The check page returning must restart the
        // whole stability window, not pass on the first
        // apparent success.
        val gate = UnlockGate()
        gate.observe(20_000, cf(222), challengePage = false, pageLoaded = true)
        gate.observe(24_000, cf(222), challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(24_900, cf(222), challengePage = true, pageLoaded = true)
        )
        // Back on the site at 40 s: a full new window.
        gate.observe(40_000, cf(222), challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(44_999, cf(222), challengePage = false, pageLoaded = true)
        )
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(45_000, cf(222), challengePage = false, pageLoaded = true)
        )
    }

    @Test
    fun clearanceRotationRestartsClockCapStillPasses() {
        // Patch6 reviewer P2: a rotated value has not
        // HELD yet — rotation restarts the stability
        // clock (the old keep-the-window rule passed on
        // a value seen for an instant). Continuous
        // confirming still passes at the cap, so a site
        // that keeps rotating cannot deny the pass.
        val gate = UnlockGate()
        gate.observe(0, cf(222), challengePage = false, pageLoaded = true)
        gate.observe(4_000, cf(333), challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(5_000, cf(333), challengePage = false, pageLoaded = true)
        )
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(9_000, cf(333), challengePage = false, pageLoaded = true)
        )

        val rotating = UnlockGate()
        var value = 100
        for (t in 0L..16_000L step 4_000L) {
            assertEquals(
                UnlockGate.Phase.VERIFYING,
                rotating.observe(t, cf(value++), challengePage = false, pageLoaded = true)
            )
        }
        assertEquals(
            UnlockGate.Phase.PASSED,
            rotating.observe(20_000, cf(value), challengePage = false, pageLoaded = true)
        )

        val lost = UnlockGate()
        lost.observe(0, cf(222), challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            lost.observe(4_500, emptyMap(), challengePage = false, pageLoaded = true)
        )
        assertFalse(lost.confirming)
        lost.observe(10_000, cf(222), challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.Phase.PASSED,
            lost.observe(15_000, cf(222), challengePage = false, pageLoaded = true)
        )
    }

    @Test
    fun cloudflareGateRequiresFreshCfClearance() {
        // Patch6 reviewer P2: cf_clearance was there
        // before the session, so this is a Cloudflare
        // gate — a fresh DDoS-Guard cookie beside the
        // still-stale (or absent) cf must never pass.
        val stale = mapOf(
            "cf_clearance" to setOf(111),
            "__ddg1_" to setOf(222)
        )
        val gate = UnlockGate(staleFingerprints = stale)
        val ddgFreshCfStale = mapOf(
            "cf_clearance" to setOf(111),
            "__ddg1_" to setOf(999)
        )
        for (t in 0L..30_000L step 5_000L) {
            assertEquals(
                UnlockGate.Phase.VERIFYING,
                gate.observe(t, ddgFreshCfStale, challengePage = false, pageLoaded = true)
            )
        }
        assertFalse(gate.confirming)
        // cf absent now but stale before: still required.
        val absent = UnlockGate(staleFingerprints = stale)
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            absent.observe(
                10_000, mapOf("__ddg1_" to setOf(999)),
                challengePage = false, pageLoaded = true
            )
        )
        assertFalse(absent.confirming)
        // Fresh cf beside the fresh ddg passes normally.
        gate.observe(
            40_000,
            mapOf(
                "cf_clearance" to setOf(777),
                "__ddg1_" to setOf(999)
            ),
            challengePage = false, pageLoaded = true
        )
        assertTrue(gate.confirming)
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(
                45_000,
                mapOf(
                    "cf_clearance" to setOf(777),
                    "__ddg1_" to setOf(999)
                ),
                challengePage = false, pageLoaded = true
            )
        )
    }

    @Test
    fun pureDdgGatePassesOnAnyFreshName() {
        // No cf_clearance ever seen: any fresh clearance
        // name is the gate's own pass cookie.
        val gate = UnlockGate(
            staleFingerprints = mapOf("__ddg1_" to setOf(222))
        )
        gate.observe(
            0, mapOf("__ddg1_" to setOf(999)),
            challengePage = false, pageLoaded = true
        )
        assertTrue(gate.confirming)
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(
                5_000, mapOf("__ddg1_" to setOf(999)),
                challengePage = false, pageLoaded = true
            )
        )
    }

    @Test
    fun cookieCaptureCountDedupesAcrossSpellings() {
        // Patch6 reviewer P2: the same Domain cookie
        // answers on www and bare probes — counted and
        // imported once; a changed value re-imports
        // without inflating the count; a different
        // domain is a different cookie.
        val seen = mutableMapOf<String, String>()
        val (first, firstNew) = SourceWebUnlock
            .freshCookiePairs(
                "example.com",
                "cf_clearance=abc; session=x",
                seen
            )
        assertEquals(2, first.size)
        assertEquals(2, firstNew)
        val (twin, twinNew) = SourceWebUnlock
            .freshCookiePairs(
                "example.com",
                "session=x; cf_clearance=abc",
                seen
            )
        assertTrue(twin.isEmpty())
        assertEquals(0, twinNew)
        val (rotated, rotatedNew) = SourceWebUnlock
            .freshCookiePairs(
                "example.com", "cf_clearance=def", seen
            )
        assertEquals(
            listOf("cf_clearance" to "def"), rotated
        )
        assertEquals(0, rotatedNew)
        val (other, otherNew) = SourceWebUnlock
            .freshCookiePairs(
                "api.example.com", "session=x", seen
            )
        assertEquals(1, other.size)
        assertEquals(1, otherNew)
    }

    @Test
    fun loadingOrChallengePageNeverPasses() {
        val gate = UnlockGate()
        for (t in 0L..30_000L step 900L) {
            assertEquals(
                UnlockGate.Phase.VERIFYING,
                gate.observe(t, cf(222), challengePage = false, pageLoaded = false)
            )
            assertEquals(
                UnlockGate.Phase.VERIFYING,
                gate.observe(t, cf(222), challengePage = true, pageLoaded = true)
            )
        }
    }

    @Test
    fun noClearanceTimesOutHonestlyAndLatePassStillWins() {
        val gate = UnlockGate()
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(89_999, emptyMap(), challengePage = false, pageLoaded = true)
        )
        assertEquals(
            UnlockGate.Phase.TIMED_OUT,
            gate.observe(90_000, emptyMap(), challengePage = false, pageLoaded = true)
        )
        // Timed out is a message, not a close: a clearance
        // earned after it still passes normally.
        gate.observe(95_000, cf(222), challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(100_000, cf(222), challengePage = false, pageLoaded = true)
        )
    }

    @Test
    fun doneBeforePassWarnsThenFinishesAnyway() {
        val gate = UnlockGate()
        gate.observe(1_000, emptyMap(), challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.DoneDecision.WARN, gate.doneDecision()
        )
        assertEquals(
            UnlockGate.DoneDecision.FINISH_ANYWAY, gate.doneDecision()
        )
    }

    @Test
    fun doneAfterTimeoutFinishesInOneTap() {
        // The timeout wording already says this tap tries
        // anyway — warning again would contradict it.
        val gate = UnlockGate()
        gate.observe(90_000, emptyMap(), challengePage = false, pageLoaded = true)
        assertTrue(gate.timedOut)
        assertEquals(
            UnlockGate.DoneDecision.FINISH_ANYWAY, gate.doneDecision()
        )
    }

    @Test
    fun doneAfterPassFinishesAtOnce() {
        val gate = UnlockGate()
        gate.observe(0, cf(222), challengePage = false, pageLoaded = true)
        gate.observe(5_000, cf(222), challengePage = false, pageLoaded = true)
        assertEquals(
            UnlockGate.DoneDecision.FINISH, gate.doneDecision()
        )
    }

    @Test
    fun clearanceFingerprintsArePerName() {
        val a = SourceWebUnlock.clearanceFingerprints(
            "session=x; cf_clearance=abc; __ddg1_=one"
        )
        val b = SourceWebUnlock.clearanceFingerprints(
            "__ddg1_=one; cf_clearance=abc; session=y"
        )
        assertEquals(a, b)
        // Subset: only the cf survives — its fingerprint
        // is unchanged, so per-name freshness sees stale.
        val subset = SourceWebUnlock.clearanceFingerprints(
            "cf_clearance=abc"
        )
        assertEquals(a["cf_clearance"], subset["cf_clearance"])
        val rotated = SourceWebUnlock.clearanceFingerprints(
            "cf_clearance=def"
        )
        assertTrue(a["cf_clearance"] != rotated["cf_clearance"])
        assertTrue(
            SourceWebUnlock.clearanceFingerprints("session=x").isEmpty()
        )
        assertTrue(
            SourceWebUnlock.clearanceFingerprints("cf_clearance=").isEmpty()
        )
        assertTrue(
            SourceWebUnlock.clearanceFingerprints(null).isEmpty()
        )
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

    @Test
    fun exactTargetProbePassesThroughStabilityWindow() {
        // No clearance cookie at all: the exact failing
        // page probing clean, held stable, is the pass.
        val gate = UnlockGate()
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate.observe(
                0, emptyMap(), challengePage = false,
                pageLoaded = true,
                exactTargetProbePassed = true
            )
        )
        assertEquals(
            UnlockGate.Phase.PASSED,
            gate.observe(
                5_000, emptyMap(), challengePage = false,
                pageLoaded = true,
                exactTargetProbePassed = true
            )
        )
        // Probe lost mid-window (check page back) resets.
        val gate2 = UnlockGate()
        gate2.observe(
            0, emptyMap(), challengePage = false,
            pageLoaded = true, exactTargetProbePassed = true
        )
        gate2.observe(
            4_000, emptyMap(), challengePage = true,
            pageLoaded = true, exactTargetProbePassed = false
        )
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate2.observe(
                5_000, emptyMap(), challengePage = false,
                pageLoaded = true,
                exactTargetProbePassed = true
            )
        )
        // No probe, no clearance: never passes (homepage
        // with no check proves nothing).
        val gate3 = UnlockGate()
        assertEquals(
            UnlockGate.Phase.VERIFYING,
            gate3.observe(
                30_000, emptyMap(), challengePage = false,
                pageLoaded = true,
                exactTargetProbePassed = false
            )
        )
    }
}
