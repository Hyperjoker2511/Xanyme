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
    fun auditGlobalBucketRecorded() {
        // Re-review P1: global shared/cloudflare/
        // network.client road records under 0L; the
        // bucket must exist or Test goes false-green.
        SourceDomain.beginAudit(4242L)
        try {
            SourceDomain.recordAuditHost(
                0L, "api.anichan.net"
            )
            SourceDomain.recordAuditHost(
                4242L, "anichan.to"
            )
            assertEquals(
                setOf("api.anichan.net", "anichan.to"),
                SourceDomain.auditHosts(4242L)
            )
            SourceDomain.noteRedirectToRemoved(
                0L, "anichan.net"
            )
            assertTrue(
                SourceDomain.redirectsToRemoved(4242L)
                    .contains("anichan.net")
            )
        } finally {
            SourceDomain.endAudit(4242L)
        }
    }

    @Test
    fun stillOldOutranksServersSuccess() {
        // Re-review P1: servers answering while the
        // old domain/API is still called is never
        // "Works through the new domain".
        val v = SourceDomain.stagedVerdict(
            siteAnswered = true, catalogOk = true,
            episodesOk = true, serversOk = true,
            serversError = null, rateLimited = false,
            redirectToOld = false,
            stillCallsOldApi = true
        )
        assertFalse(v.contains("Works through"))
        assertTrue(v.contains("still calls its old"))
        assertTrue(
            v.contains("not proof the new domain")
        )
    }

    @Test
    fun removedHostMirrorCandidates() {
        // Re-review P1: mirror-only + Remove old ->
        // mirrors only, old never tried as-is.
        val removed = SourceDomain.Profile(
            declaredBase = "https://anichan.net",
            mirrors = listOf("https://anichan.to"),
            removedHosts = setOf("anichan.net"),
            mode = SourceDomain.Mode.MIRROR
        )
        assertEquals(
            listOf("https://anichan.to/api/x?ep=1"),
            SourceDomain.candidatesForProfile(
                removed,
                "https://anichan.net/api/x?ep=1"
            )
        )
        assertEquals(
            listOf("https://anichan.to/api/x"),
            SourceDomain.candidatesForProfile(
                removed, "https://www.anichan.net/api/x"
            )
        )
        // Mirror-only, old NOT removed: declared
        // first, mirror fallback (unchanged).
        val kept = removed.copy(
            removedHosts = emptySet()
        )
        assertEquals(
            listOf(
                "https://anichan.net/api/x",
                "https://anichan.to/api/x"
            ),
            SourceDomain.candidatesForProfile(
                kept, "https://anichan.net/api/x"
            )
        )
        // Removed api.old, no mapping: single
        // untouched candidate (scoped road blocks).
        val apiRemoved = removed.copy(
            removedHosts = setOf("api.anichan.net")
        )
        assertEquals(
            listOf("https://api.anichan.net/x"),
            SourceDomain.candidatesForProfile(
                apiRemoved, "https://api.anichan.net/x"
            )
        )
    }

    @Test
    fun legacyMirrorLoadedAtReload() {
        // Re-review P1: pre-333 mirror_/original_
        // keys become a live MAIN profile at reload,
        // so the first scoped request rewrites.
        val stored = mapOf<String, Any>(
            "mirror_77" to "https://anichan.to",
            "original_77" to "https://anichan.net"
        )
        val profiles =
            SourceDomain.profilesFromStored(stored)
        val legacy = profiles[77L]
        assertEquals(
            "https://anichan.to", legacy?.mainBase
        )
        assertEquals(
            SourceDomain.Mode.MAIN, legacy?.mode
        )
        assertEquals(
            listOf("https://anichan.to/api/x"),
            SourceDomain.candidatesForProfile(
                legacy!!, "https://anichan.net/api/x"
            )
        )
        // A real profile_ wins over legacy keys.
        val withProfile = stored + (
            "profile_77" to SourceDomain.encodeProfile(
                SourceDomain.Profile(
                    declaredBase = "https://anichan.net",
                    mirrors = listOf(
                        "https://mirror.example"
                    ),
                    mode = SourceDomain.Mode.MIRROR
                )
            )
            )
        assertEquals(
            null,
            SourceDomain.profilesFromStored(
                withProfile
            )[77L]?.mainBase
        )
    }

    @Test
    fun p2Shapes() {
        // Colon-form token scrubbed from copies.
        val report = Diagnostics.copyableReport(
            "1.22.52", "AniChan", "catalog",
            "token: colonsecret123 failed",
            "session: sessionsecret456"
        )
        assertFalse(report.contains("colonsecret123"))
        assertFalse(report.contains("sessionsecret456"))
        // Ordinary e/st/h API params still rewrite.
        assertFalse(
            SourceDomain.looksSigned(
                "https://anichan.to/api/x?e=1&st=ok&h=720"
            )
        )
        assertFalse(
            SourceDomain.looksSigned(
                "https://anichan.to/api/e=12/list"
            )
        )
        // Token-shaped e/st/h still protected.
        assertTrue(
            SourceDomain.looksSigned(
                "https://cdn.example/v.m3u8" +
                    "?h=0123456789abcdef0123"
            )
        )
        assertTrue(
            SourceDomain.looksSigned(
                "https://cdn.example/v.m3u8?e=1893456000"
            )
        )
        // www/bare force-network twins share a key.
        assertEquals(
            SourceDomain.forceNetworkHostKey(
                "www.anichan.to"
            ),
            SourceDomain.forceNetworkHostKey(
                "ANICHAN.TO."
            )
        )
        // Test profile outlives the stage budget.
        assertTrue(
            SourceDomain.TEST_PROFILE_TTL_MS >
                15_000L + 45_000L + 45_000L +
                60_000L + 60_000L
        )
    }

    @Test
    fun unknownOldHostCapsVerdict() {
        // Final review P1: Seanime/no-website source,
        // declaredBase blank at Test start, old host
        // never learned — servers answering is NOT
        // "Works through the new domain".
        val v = SourceDomain.stagedVerdict(
            siteAnswered = true, catalogOk = true,
            episodesOk = true, serversOk = true,
            serversError = null, rateLimited = false,
            redirectToOld = false,
            stillCallsOldApi = false,
            oldHostKnown = false
        )
        assertFalse(v.contains("Works through"))
        assertTrue(
            v.contains(
                "old domain not stated — cannot " +
                    "prove new domain alone works"
            )
        )
        // Learned mid-Test: old API in the audit is
        // still-old once the learned host is known.
        assertTrue(
            SourceDomain.stillCallsOld(
                setOf("new.example", "api.old.example"),
                "old.example", "new.example"
            )
        )
        assertTrue(
            SourceDomain.stillCallsOld(
                setOf("www.old.example"),
                "old.example", "new.example"
            )
        )
        assertFalse(
            SourceDomain.stillCallsOld(
                setOf("new.example", "api.new.example"),
                "old.example", "new.example"
            )
        )
        // Unknown old host alone never flags still-old;
        // the cap above is its honest verdict.
        assertFalse(
            SourceDomain.stillCallsOld(
                setOf("api.old.example"),
                null, "new.example"
            )
        )
    }

    @Test
    fun diagnosticsScrubJsonForm() {
        // Final review P2: JSON secret form.
        val report = Diagnostics.copyableReport(
            "1.22.52", "AniChan", "catalog",
            """{"token":"jsonsecret123","ok":true}""",
            """{'session': 'jsonsession456'} """ +
                """"api_key": "jsonkey789" """ +
                """"authorization":"Bearer jsonbearer000""""
        )
        assertFalse(report.contains("jsonsecret123"))
        assertFalse(report.contains("jsonsession456"))
        assertFalse(report.contains("jsonkey789"))
        assertFalse(report.contains("jsonbearer000"))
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
