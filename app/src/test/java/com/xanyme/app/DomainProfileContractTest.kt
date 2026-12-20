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
}
