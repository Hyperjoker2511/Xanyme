package com.xanyme.app

import com.xanyme.app.data.SourceWebUnlock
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
