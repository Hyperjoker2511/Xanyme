package com.xanyme.app

import com.xanyme.app.data.Diagnostics
import com.xanyme.app.data.RepoFormat
import com.xanyme.app.data.RepoIndex
import com.xanyme.app.data.SourceDomain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 333/334 pure contracts: domain profile
 *  encode/decode, AniChan staged verdict, API-host
 *  suggestion, signed-URL guard, diagnostics verdict
 *  + copy scrub, repo format detection. */
class DomainProfileContractTest {

    @Test
    fun profileRoundTrip() {
        val p = SourceDomain.Profile(
            declaredBase = "https://anichan.net",
            mainBase = "https://anichan.to",
            mirrors = listOf("https://anichan.example"),
            removedHosts = setOf("anichan.net"),
            hostMappings = mapOf(
                "api.anichan.net" to "api.anichan.to"
            ),
            mode = SourceDomain.Mode.CLONE,
            nativeKey = "domain",
            nativeBefore = "https://anichan.net"
        )
        val back = SourceDomain.decodeProfile(
            SourceDomain.encodeProfile(p)
        )
        assertEquals(p, back)
        assertEquals(
            "https://anichan.to", back?.effectiveBase
        )
    }

    @Test
    fun aniChanSessionVerdictIsUnlockNotSuccess() {
        val v = SourceDomain.stagedVerdict(
            siteAnswered = true, catalogOk = true,
            episodesOk = true, serversOk = false,
            serversError = "Open AniChan in WebView " +
                "and play an episode there to pass " +
                "its check (watch session missing)",
            rateLimited = false, redirectToOld = false,
            stillCallsOldApi = false
        )
        assertTrue(v.contains("needs Unlock on new site"))
        assertTrue(v.contains("does not yet mean stream"))
    }

    @Test
    fun rateLimitNeverUnlock() {
        val v = SourceDomain.stagedVerdict(
            true, false, null, null, null,
            rateLimited = true, redirectToOld = false,
            stillCallsOldApi = false
        )
        assertTrue(v.contains("429"))
        assertTrue(v.contains("not an Unlock"))
    }

    @Test
    fun apiHostSuggestionOnlyFromAudit() {
        val s = SourceDomain.suggestHostMappings(
            "https://anichan.net", "https://anichan.to",
            setOf(
                "anichan.to", "api.anichan.net",
                "cdn.anichan.net", "video.example.com"
            )
        )
        assertEquals(
            mapOf("api.anichan.net" to "api.anichan.to"), s
        )
    }

    @Test
    fun signedUrlsDetected() {
        assertTrue(
            SourceDomain.looksSigned(
                "https://cdn.example/v.m3u8?token=abc"
            )
        )
        assertFalse(
            SourceDomain.looksSigned(
                "https://anichan.to/api/watch/servers?ep=1"
            )
        )
    }

    @Test
    fun diagnosticsVerdictAndScrub() {
        assertEquals(
            "Rate limited — wait, not Unlock",
            Diagnostics.plainVerdict(
                "catalog", "HTTP 429", ""
            )
        )
        val report = Diagnostics.copyableReport(
            "1.22.52", "AniChan", "servers",
            "failed https://anichan.to/api/x?token=secret",
            "see https://anichan.to/watch?sig=secret"
        )
        assertFalse(report.contains("secret"))
        assertTrue(report.contains("anichan.to"))
    }

    @Test
    fun repoFormatsNamed() {
        assertEquals(
            RepoFormat.CloudStream,
            RepoIndex.detectRepoFormat(
                """{"name":"x","pluginLists":[]}"""
            )
        )
        assertEquals(
            RepoFormat.Kototoro,
            RepoIndex.detectRepoFormat(
                """{"sites":[]}"""
            )
        )
        assertEquals(
            RepoFormat.Mangayomi,
            RepoIndex.detectRepoFormat(
                """[{"name":"x","sourceCodeUrl":"https://e/x.js"}]"""
            )
        )
    }

    @Test
    fun previousEncodedRoundTripNested() {
        // Reviewer P0: clone snapshot nested inside the
        // profile must survive encode/decode exactly.
        val snapshot = SourceDomain.Profile(
            declaredBase = "https://anichan.net",
            mainBase = "https://mirror.example",
            mirrors = listOf("https://m2.example"),
            removedHosts = setOf("old.example"),
            hostMappings = mapOf(
                "api.anichan.net" to "api.mirror.example"
            ),
            mode = SourceDomain.Mode.MAIN,
            nativeKey = "domain",
            nativeBefore = "https://anichan.net"
        )
        val clone = snapshot.copy(
            mainBase = "https://anichan.to",
            mode = SourceDomain.Mode.CLONE,
            previousEncoded = SourceDomain
                .encodeProfile(snapshot)
        )
        val back = SourceDomain.decodeProfile(
            SourceDomain.encodeProfile(clone)
        )
        assertEquals(clone, back)
        val restored = back?.previousEncoded
            ?.let { SourceDomain.decodeProfile(it) }
        assertEquals(snapshot, restored)
        // Double nesting stays exact too.
        val clone2 = clone.copy(
            previousEncoded = SourceDomain
                .encodeProfile(clone)
        )
        val back2 = SourceDomain.decodeProfile(
            SourceDomain.encodeProfile(clone2)
        )
        assertEquals(clone2, back2)
        assertEquals(
            clone,
            back2?.previousEncoded
                ?.let { SourceDomain.decodeProfile(it) }
        )
    }

    @Test
    fun redirectToOldFinalHopVerdict() {
        assertTrue(
            SourceDomain.isRedirectToOld(
                "anichan.net", "anichan.net",
                emptySet(), "anichan.to"
            )
        )
        assertTrue(
            SourceDomain.isRedirectToOld(
                "www.anichan.net", "anichan.net",
                emptySet(), "anichan.to"
            )
        )
        assertTrue(
            SourceDomain.isRedirectToOld(
                "removed.example", "anichan.net",
                setOf("removed.example"), "anichan.to"
            )
        )
        assertFalse(
            SourceDomain.isRedirectToOld(
                "anichan.to", "anichan.net",
                setOf("anichan.net"), "anichan.to"
            )
        )
        assertFalse(
            SourceDomain.isRedirectToOld(
                "cdn.example", "anichan.net",
                emptySet(), "anichan.to"
            )
        )
        val v = SourceDomain.stagedVerdict(
            siteAnswered = true, catalogOk = false,
            episodesOk = null, serversOk = null,
            serversError = null, rateLimited = false,
            redirectToOld = true, stillCallsOldApi = true
        )
        assertTrue(v.contains("sends back to the old"))
    }

    @Test
    fun scopedChallengedRecordingDecision() {
        // Exact-page Unlock recording gate shared by
        // scoped/cloudflare/shared/Seanime roads.
        assertTrue(
            SourceDomain.shouldRecordChallenged(
                "GET", 403, "challenge"
            )
        )
        assertFalse(
            SourceDomain.shouldRecordChallenged(
                "GET", 429, "challenge"
            )
        )
        assertFalse(
            SourceDomain.shouldRecordChallenged(
                "POST", 403, "challenge"
            )
        )
        assertFalse(
            SourceDomain.shouldRecordChallenged(
                "GET", 403, null
            )
        )
        assertFalse(
            SourceDomain.shouldRecordChallenged(
                "GET", 200, "other"
            )
        )
    }

    @Test
    fun signedShapesAndMirrorSemantics() {
        assertTrue(
            SourceDomain.looksSigned(
                "https://cdn.example/v.m3u8?exp=1893456000&h=abc"
            )
        )
        assertTrue(
            SourceDomain.looksSigned(
                "https://cdn.example/token/abc123/v.m3u8"
            )
        )
        assertTrue(
            SourceDomain.looksSigned(
                "https://cdn.example/" +
                    "0123456789abcdef0123456789abcdef/v.m3u8"
            )
        )
        assertTrue(
            SourceDomain.looksSigned(
                "https://anichan.to/api/watch?token=abc"
            )
        )
        assertFalse(
            SourceDomain.looksSigned(
                "https://anichan.to/api/watch/servers?ep=1"
            )
        )
        // Mirror alone never replaces declared.
        val mirrorOnly = SourceDomain.Profile(
            declaredBase = "https://anichan.net",
            mirrors = listOf("https://anichan.to")
        )
        assertEquals(
            "https://anichan.net",
            mirrorOnly.effectiveBase
        )
    }

    @Test
    fun diagnosticsScrubAndPrecise429() {
        val report = Diagnostics.copyableReport(
            "1.22.52", "AniChan", "catalog",
            "token=supersecret Bearer abc.def.ghi",
            "Cookie: cf_clearance=clearsecret; " +
                "x-api-key: keysecret " +
                "https://user:pass@anichan.to/api?sig=x " +
                "episode 4290 bytes 40312"
        )
        assertFalse(report.contains("supersecret"))
        assertFalse(report.contains("abc.def.ghi"))
        assertFalse(report.contains("clearsecret"))
        assertFalse(report.contains("keysecret"))
        assertFalse(report.contains("user:pass"))
        assertTrue(report.contains("anichan.to"))
        assertFalse(
            Diagnostics.isRateLimitedText(
                "episode 4290 failed"
            )
        )
        assertTrue(
            Diagnostics.isRateLimitedText("HTTP 429")
        )
        assertFalse(
            Diagnostics.isHttpAuthFailureText(
                "40312 bytes"
            )
        )
        assertTrue(
            Diagnostics.isHttpAuthFailureText(
                "HTTP error 403"
            )
        )
        // Bare 429 substring is not a rate verdict.
        assertFalse(
            Diagnostics.plainVerdict(
                "catalog", "episode 4290", ""
            ).contains("Rate limited")
        )
    }

    @Test
    fun repoMixedArrayAndDefinitive() {
        assertTrue(RepoFormat.Mangayomi.definitive)
        assertTrue(RepoFormat.Kototoro.definitive)
        // Mixed: installable Aniyomi rows win.
        assertEquals(
            RepoFormat.Aniyomi,
            RepoIndex.detectRepoFormat(
                """[{"name":"x","sourceCodeUrl":"https://e/x.js"},""" +
                    """{"pkg":"a.b","apk":"a.apk","sources":[]}]"""
            )
        )
        assertEquals(
            RepoFormat.Mangayomi,
            RepoIndex.detectRepoFormat(
                """[{"name":"x","lang":"en","baseUrl":"https://e","typeSource":"single"}]"""
            )
        )
    }

    @Test
    fun catalogCloudflareVerdictGuidance() {
        val v = SourceDomain.stagedVerdict(
            siteAnswered = true, catalogOk = false,
            episodesOk = null, serversOk = null,
            serversError = null, rateLimited = false,
            redirectToOld = false,
            stillCallsOldApi = false,
            catalogCloudflare = true
        )
        assertTrue(v.contains("Unlock new site"))
    }
}
