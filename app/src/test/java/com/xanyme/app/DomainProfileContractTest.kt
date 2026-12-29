package com.xanyme.app

import com.xanyme.app.data.Diagnostics
import com.xanyme.app.data.RepoFormat
import com.xanyme.app.data.RepoIndex
import com.xanyme.app.data.SourceDomain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        assertTrue(v.contains("need Unlock on new site"))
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
        // URLs reduce to host only; source name stays.
        assertTrue(report.contains("anichan.to"))
        assertTrue(report.contains("AniChan"))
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
        // POST API/GraphQL browse challenges record
        // too: Unlock learns the exact failing page.
        assertTrue(
            SourceDomain.shouldRecordChallenged(
                "POST", 403, "challenge"
            )
        )
        assertFalse(
            SourceDomain.shouldRecordChallenged(
                "POST", 429, "challenge"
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
        // never observed — servers answering is NOT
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
        // Observed mid-Test: old API in the audit is
        // still-old once the observed host is known.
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
    fun seanimeBlankBaseNeverFallsThroughToBaseUrl() {
        // Row 339 re-review P1: SeanimeSource extends
        // AnimeHttpSource; blank statedBaseUrl used
        // to fall through to baseUrl = effective
        // typed new domain, oldHost == newHost, cap
        // bypassed, false green. Branch type first:
        // Seanime reads statedBaseUrl only.
        assertNull(
            SourceDomain.chooseObservedOldBase(
                isSeanime = true,
                statedBaseUrl = "",
                httpBaseUrl = "https://new.example",
                newHost = "new.example"
            )
        )
        // Even an old-looking baseUrl is never a
        // Seanime source's stated old base.
        assertNull(
            SourceDomain.chooseObservedOldBase(
                isSeanime = true,
                statedBaseUrl = null,
                httpBaseUrl = "https://old.example",
                newHost = "new.example"
            )
        )
        // Observed stated base wins, baseUrl ignored.
        assertEquals(
            "https://old.example",
            SourceDomain.chooseObservedOldBase(
                isSeanime = true,
                statedBaseUrl = "https://old.example",
                httpBaseUrl = "https://new.example",
                newHost = "new.example"
            )
        )
        // Defence: observed host == typed new host
        // (www twin too) refused as old, whoever
        // states it.
        assertNull(
            SourceDomain.chooseObservedOldBase(
                isSeanime = true,
                statedBaseUrl = "https://www.new.example",
                httpBaseUrl = null,
                newHost = "new.example"
            )
        )
        assertNull(
            SourceDomain.chooseObservedOldBase(
                isSeanime = false,
                statedBaseUrl = null,
                httpBaseUrl = "https://new.example",
                newHost = "new.example"
            )
        )
        // Non-Seanime HTTP source: baseUrl is its
        // stated base.
        assertEquals(
            "https://old.example",
            SourceDomain.chooseObservedOldBase(
                isSeanime = false,
                statedBaseUrl = null,
                httpBaseUrl = "https://old.example",
                newHost = "new.example"
            )
        )
        // Never observed: null, so oldHostKnown=false
        // and the verdict cap applies, never success.
        assertNull(
            SourceDomain.chooseObservedOldBase(
                isSeanime = true,
                statedBaseUrl = "",
                httpBaseUrl = null,
                newHost = "new.example"
            )
        )
        assertNull(
            SourceDomain.chooseObservedOldBase(
                isSeanime = false,
                statedBaseUrl = null,
                httpBaseUrl = "  ",
                newHost = "new.example"
            )
        )
        val v = SourceDomain.stagedVerdict(
            siteAnswered = true, catalogOk = true,
            episodesOk = true, serversOk = true,
            serversError = null, rateLimited = false,
            redirectToOld = false,
            stillCallsOldApi = false,
            oldHostKnown = SourceDomain
                .chooseObservedOldBase(
                    isSeanime = true,
                    statedBaseUrl = "",
                    httpBaseUrl = "https://new.example",
                    newHost = "new.example"
                ) != null
        )
        assertFalse(v.contains("Works through"))
        assertTrue(v.contains("cannot prove"))
    }

    @Test
    fun diagnosticsScrubEscapedQuoteAndNewKeys() {
        // Row 339 re-review P2: escaped quote inside
        // a JSON value leaked the tail after it;
        // accessToken/id_token/client_secret/
        // x-auth-token were not scrubbed at all.
        val report = Diagnostics.copyableReport(
            "1.22.52", "AniChan", "catalog",
            """{"token":"abc\"TAILSECRET123"}""",
            """{"accessToken":"camelSECRET1",""" +
                """"id_token":"idSECRET2",""" +
                """"client_secret":"clientSECRET3",""" +
                """"x-auth-token":"xauthSECRET4"} """ +
                """{\"session\":\"strSECRET5\"} """ +
                "x-auth-token: headerSECRET6 " +
                "accessToken=eqSECRET7 " +
                "client_secret: colonSECRET8"
        )
        assertFalse(report.contains("TAILSECRET123"))
        assertFalse(report.contains("camelSECRET1"))
        assertFalse(report.contains("idSECRET2"))
        assertFalse(report.contains("clientSECRET3"))
        assertFalse(report.contains("xauthSECRET4"))
        assertFalse(report.contains("strSECRET5"))
        assertFalse(report.contains("headerSECRET6"))
        assertFalse(report.contains("eqSECRET7"))
        assertFalse(report.contains("colonSECRET8"))
    }

    @Test
    fun panelDeclaredBaseTypeFirst() {
        // Row 339 replacement-4 P1: the panel read
        // AnimeHttpSource.baseUrl for every source;
        // Seanime's baseUrl is the EFFECTIVE
        // main/mirror, so a blank-stated Seanime
        // source showed its new domain as declared.
        assertNull(
            SourceDomain.panelDeclaredBase(
                isSeanime = true, statedBaseUrl = "",
                httpBaseUrl = "https://new.example"
            )
        )
        assertNull(
            SourceDomain.panelDeclaredBase(
                isSeanime = true, statedBaseUrl = null,
                httpBaseUrl = "https://old.example"
            )
        )
        assertEquals(
            "https://old.example",
            SourceDomain.panelDeclaredBase(
                isSeanime = true,
                statedBaseUrl = "https://old.example",
                httpBaseUrl = "https://new.example"
            )
        )
        assertEquals(
            "https://old.example",
            SourceDomain.panelDeclaredBase(
                isSeanime = false, statedBaseUrl = null,
                httpBaseUrl = "https://old.example"
            )
        )
        assertNull(
            SourceDomain.panelDeclaredBase(
                isSeanime = false, statedBaseUrl = null,
                httpBaseUrl = "  "
            )
        )
    }

    @Test
    fun stagedInitialOldValueShape() {
        // Poisoned saved profile: declared == main
        // == typed new (www twin), stated blank.
        // Initial old is UNKNOWN — refresh may observe
        // it, else the verdict cap, never success.
        assertNull(
            SourceDomain.initialOldBase(
                savedDeclaredBase =
                    "https://www.new.example",
                panelDeclaredBase = null,
                mainBase = "https://new.example",
                mirrors = emptyList(),
                newBase = "https://new.example"
            )
        )
        // Poisoned declared == mirror, typed a
        // different new host: still unknown, not
        // the mirror host as "old".
        assertNull(
            SourceDomain.initialOldBase(
                savedDeclaredBase =
                    "https://mirror.example",
                panelDeclaredBase = null,
                mainBase = null,
                mirrors = listOf(
                    "https://mirror.example"
                ),
                newBase = "https://new.example"
            )
        )
        // Poisoned saved, but stated base known:
        // the stated old domain wins.
        assertEquals(
            "https://old.example",
            SourceDomain.initialOldBase(
                savedDeclaredBase =
                    "https://new.example",
                panelDeclaredBase =
                    "https://old.example",
                mainBase = "https://new.example",
                mirrors = emptyList(),
                newBase = "https://new.example"
            )
        )
        // Genuine saved declared (non-effective
        // evidence) with a saved main: old known.
        assertEquals(
            "https://old.example",
            SourceDomain.initialOldBase(
                savedDeclaredBase =
                    "https://old.example",
                panelDeclaredBase = null,
                mainBase = "https://new.example",
                mirrors = emptyList(),
                newBase = "https://new.example"
            )
        )
        // Testing the declared domain itself:
        // saved declared non-effective evidence,
        // old == new genuinely known.
        assertEquals(
            "https://old.example",
            SourceDomain.initialOldBase(
                savedDeclaredBase =
                    "https://old.example",
                panelDeclaredBase = null,
                mainBase = null,
                mirrors = emptyList(),
                newBase = "https://www.old.example"
            )
        )
        // Genuinely stated old == main == new:
        // stated evidence corroborates, known.
        assertEquals(
            "https://new.example",
            SourceDomain.initialOldBase(
                savedDeclaredBase =
                    "https://new.example",
                panelDeclaredBase =
                    "https://new.example",
                mainBase = "https://new.example",
                mirrors = emptyList(),
                newBase = "https://www.new.example"
            )
        )
        // Unknown initial caps the verdict.
        val v = SourceDomain.stagedVerdict(
            siteAnswered = true, catalogOk = true,
            episodesOk = true, serversOk = true,
            serversError = null, rateLimited = false,
            redirectToOld = false,
            stillCallsOldApi = false,
            oldHostKnown = SourceDomain.initialOldBase(
                "https://new.example", null,
                "https://new.example", emptyList(),
                "https://new.example"
            ) != null
        )
        assertFalse(v.contains("Works through"))
        assertTrue(v.contains("cannot prove"))
        // Genuine old == new: api.new is not
        // still-old; old != new still flags api.old.
        assertFalse(
            SourceDomain.stillCallsOld(
                setOf("new.example", "api.new.example"),
                "new.example", "new.example"
            )
        )
        assertTrue(
            SourceDomain.stillCallsOld(
                setOf("new.example", "api.old.example"),
                "old.example", "new.example"
            )
        )
    }

    @Test
    fun domainChangeGuardsAndRemoveOldTarget() {
        // One guard shape for Set as main / Save as
        // mirror / Clone: known old domain, or a
        // native domain preference, else refused.
        assertFalse(
            SourceDomain.domainChangeAllowed(null, false)
        )
        assertFalse(
            SourceDomain.domainChangeAllowed("", false)
        )
        assertTrue(
            SourceDomain.domainChangeAllowed(null, true)
        )
        assertTrue(
            SourceDomain.domainChangeAllowed(
                "https://old.example", false
            )
        )
        // Remove old: genuine old target stands.
        assertEquals(
            "old.example",
            SourceDomain.removeOldTarget(
                "https://www.old.example",
                "https://new.example",
                listOf("https://mirror.example"),
                "https://new.example"
            )
        )
        // Never main, mirror, or typed new (www
        // twins included), never unknown.
        assertNull(
            SourceDomain.removeOldTarget(
                "https://new.example",
                "https://www.new.example",
                emptyList(), null
            )
        )
        assertNull(
            SourceDomain.removeOldTarget(
                "https://www.mirror.example",
                null,
                listOf("https://mirror.example"),
                null
            )
        )
        assertNull(
            SourceDomain.removeOldTarget(
                "https://new.example", null,
                emptyList(),
                "https://www.new.example"
            )
        )
        assertNull(
            SourceDomain.removeOldTarget(
                null, "https://new.example",
                emptyList(), "https://new.example"
            )
        )
        // Poisoned removed hosts targeting
        // main/mirror/new are dropped, old stands.
        assertEquals(
            setOf("old.example"),
            SourceDomain.sanitizedRemovedHosts(
                setOf(
                    "old.example", "new.example",
                    "www.mirror.example",
                    "typed.example"
                ),
                "https://new.example",
                listOf("https://mirror.example"),
                "https://typed.example"
            )
        )
        // Sanitized declared: poisoned saved drops
        // to stated/unknown, genuine saved stands.
        assertNull(
            SourceDomain.sanitizedDeclaredBase(
                "https://new.example", null,
                "https://new.example", emptyList()
            )
        )
        assertEquals(
            "https://old.example",
            SourceDomain.sanitizedDeclaredBase(
                "https://new.example",
                "https://old.example",
                "https://new.example", emptyList()
            )
        )
        assertEquals(
            "https://old.example",
            SourceDomain.sanitizedDeclaredBase(
                "https://old.example", null,
                "https://new.example", emptyList()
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

    // ---- 1.22.54 Patch 4: Beta domain universal ----

    @Test
    fun placeholderDeclaredBaseIsSiteNotStated() {
        // Miruro.tv shape: API-only source declares
        // a CDN image as baseUrl.
        assertNull(
            SourceDomain.validatedSiteBase(
                "https://cdn.dribbble.com/users/1/" +
                    "screenshots/2/media/abc.png"
            )
        )
        assertNull(
            SourceDomain.panelDeclaredBase(
                isSeanime = false, statedBaseUrl = null,
                httpBaseUrl = "https://cdn.dribbble.com" +
                    "/x/placeholder.png"
            )
        )
        for (bad in listOf(
            "https://img.example.net/cover.jpg",
            "https://static.example.net/",
            "https://api.example.net/",
            "https://example.net/cover.webp",
            "https://example.net/?q=placeholder",
            "https://via.placeholder.com/300",
            "https://example.com/",
            "", "  ", "not a url"
        )) {
            assertNull(
                bad, SourceDomain.validatedSiteBase(bad)
            )
        }
        assertEquals(
            "https://www.miruro.tv",
            SourceDomain.validatedSiteBase(
                "https://www.miruro.tv/"
            )
        )
        assertEquals(
            "https://miruro.tv",
            SourceDomain.validatedSiteBase("miruro.tv")
        )
        // Typed new site: same validation.
        assertNull(
            SourceDomain.normalizeMirror(
                "https://cdn.example.net/x.png"
            )
        )
        assertNull(
            SourceDomain.normalizeMirror(
                "https://api.example.net"
            )
        )
        assertEquals(
            "https://miruro.cx",
            SourceDomain.normalizeMirror("miruro.cx")
        )
    }

    @Test
    fun nowDerivationNeverCdnOrApi() {
        // The owner bug: Now showed cdn.dribbble.com.
        assertEquals(
            "https://www.miruro.tv",
            SourceDomain.nowBase(
                mainBase = null, nativeCurrent = null,
                declaredBase = "https://cdn.dribbble" +
                    ".com/x.png",
                observedBase = "https://www.miruro.tv"
            )
        )
        // Saved main wins over everything.
        assertEquals(
            "https://miruro.cx",
            SourceDomain.nowBase(
                "https://miruro.cx", "https://a.example",
                "https://b.example", "https://c.example"
            )
        )
        // Native pref current wins over declared.
        assertEquals(
            "https://native.example",
            SourceDomain.nowBase(
                null, "native.example",
                "https://declared.example",
                "https://observed.example"
            )
        )
        // Native current that is an API host is
        // skipped, declared stands.
        assertEquals(
            "https://declared.example",
            SourceDomain.nowBase(
                null, "https://api.example.net",
                "https://declared.example", null
            )
        )
        assertNull(
            SourceDomain.nowBase(
                null, null,
                "https://cdn.dribbble.com/x.png", null
            )
        )
    }

    @Test
    fun domainPrefScoringRejectsServerQualityImage() {
        fun cand(
            key: String?, title: String?,
            current: String?, values: List<String>,
            isList: Boolean
        ) = SourceDomain.DomainPrefCandidate(
            key, title, current, values, isList
        )
        // Server/quality/image prefs never win.
        assertEquals(
            0, SourceDomain.scoreDomainPref(
                cand(
                    "preferred_server", "Preferred server",
                    "Server 1", listOf("Server 1", "Server 2"),
                    true
                )
            )
        )
        assertEquals(
            0, SourceDomain.scoreDomainPref(
                cand(
                    "domain_quality", "Domain quality",
                    "720", listOf("360", "720"), true
                )
            )
        )
        assertEquals(
            0, SourceDomain.scoreDomainPref(
                cand(
                    "image_domain", "Image domain",
                    "https://img.example.net",
                    listOf("https://img.example.net"), true
                )
            )
        )
        // Domain key but values are not site hosts.
        assertEquals(
            0, SourceDomain.scoreDomainPref(
                cand(
                    "domain", "Domain", "Server 1",
                    listOf("Server 1", "Server 2"), true
                )
            )
        )
        // Bare url key uncorroborated: rejected.
        assertEquals(
            0, SourceDomain.scoreDomainPref(
                cand("url", "URL", "", emptyList(), false)
            )
        )
        // Bare url corroborated by site values: ok.
        assertTrue(
            SourceDomain.scoreDomainPref(
                cand(
                    "url", "Site URL",
                    "https://miruro.tv",
                    listOf("https://miruro.tv"), false
                )
            ) > 0
        )
        // Real domain list wins over a server list.
        val chosen = SourceDomain.chooseDomainPref(
            listOf(
                cand(
                    "preferred_server", "Server",
                    "A", listOf("A", "B"), true
                ),
                cand(
                    "preferred_domain", "Preferred domain",
                    "https://miruro.tv",
                    listOf(
                        "https://miruro.tv",
                        "https://miruro.cx"
                    ),
                    true
                )
            )
        )
        assertEquals("preferred_domain", chosen?.key)
    }

    @Test
    fun listOnlyIsFallbackNotRefusal() {
        assertTrue(
            SourceDomain.listOnlyFallback(
                isListPreference = true,
                nativeWriteOk = false
            )
        )
        assertFalse(
            SourceDomain.listOnlyFallback(
                isListPreference = true,
                nativeWriteOk = true
            )
        )
        assertFalse(
            SourceDomain.listOnlyFallback(
                isListPreference = false,
                nativeWriteOk = false
            )
        )
    }

    @Test
    fun cloneCarriesTestAuditMappings() {
        val mappings = SourceDomain.auditHostMappings(
            oldWebsiteHost = null,
            newBase = "https://miruro.cx",
            auditHosts = setOf(
                "miruro.cx", "www.miruro.tv",
                "api.miruro.tv", "cdn.miruro.tv",
                "video.miruro.tv", "img.example.net"
            )
        )
        assertEquals(
            "miruro.cx", mappings["miruro.tv"]
        )
        assertEquals(
            "api.miruro.cx", mappings["api.miruro.tv"]
        )
        assertFalse(mappings.containsKey("cdn.miruro.tv"))
        assertFalse(
            mappings.containsKey("video.miruro.tv")
        )
        // Clone profile with those mappings + observed
        // website: website and API requests move,
        // CDN/signed stay exact.
        val clone = SourceDomain.Profile(
            declaredBase = null,
            mainBase = "https://miruro.cx",
            hostMappings = mappings,
            mode = SourceDomain.Mode.CLONE,
            observedBase = "https://miruro.tv"
        )
        assertEquals(
            listOf("https://api.miruro.cx/anime/1"),
            SourceDomain.candidatesForProfile(
                clone, "https://api.miruro.tv/anime/1"
            )
        )
        assertEquals(
            listOf("https://miruro.cx/watch/1"),
            SourceDomain.candidatesForProfile(
                clone, "https://www.miruro.tv/watch/1"
            )
        )
        assertEquals(
            listOf(
                "https://cdn.miruro.tv/v.m3u8" +
                    "?token=abc"
            ),
            SourceDomain.candidatesForProfile(
                clone,
                "https://cdn.miruro.tv/v.m3u8?token=abc"
            )
        )
        // Original untouched: previous snapshot is
        // the pre-clone profile exactly.
        val original = SourceDomain.Profile(
            observedBase = "https://miruro.tv"
        )
        val withSnapshot = clone.copy(
            previousEncoded =
                SourceDomain.encodeProfile(original)
        )
        assertEquals(
            original,
            SourceDomain.decodeProfile(
                withSnapshot.previousEncoded
            )
        )
    }

    @Test
    fun observedWebsiteFromCatalogAndAudit() {
        assertEquals(
            "https://miruro.tv",
            SourceDomain.observedWebsiteFromUrls(
                listOf(
                    "https://www.miruro.tv/anime/1",
                    "https://www.miruro.tv/anime/2",
                    "https://cdn.dribbble.com/x.png",
                    "/relative/path"
                )
            )
        )
        assertNull(
            SourceDomain.observedWebsiteFromUrls(
                listOf("https://cdn.example.net/x.png")
            )
        )
        assertEquals(
            "https://miruro.tv",
            SourceDomain.observedWebsiteFromApiAudit(
                setOf("api.miruro.tv", "miruro.cx"),
                "miruro.cx"
            )
        )
        assertNull(
            SourceDomain.observedWebsiteFromApiAudit(
                setOf("anilist.co", "miruro.cx"),
                "miruro.cx"
            )
        )
    }

    @Test
    fun observedBaseRoundTripsAndPoisonCleans() {
        val p = SourceDomain.Profile(
            mainBase = "https://miruro.cx",
            mode = SourceDomain.Mode.CLONE,
            observedBase = "https://miruro.tv"
        )
        assertEquals(
            p,
            SourceDomain.decodeProfile(
                SourceDomain.encodeProfile(p)
            )
        )
        // Saved poisoned declared cleans on decode.
        val poisoned = SourceDomain.Profile(
            declaredBase = "https://cdn.dribbble" +
                ".com/x.png",
            mainBase = "https://miruro.cx"
        )
        assertNull(
            SourceDomain.decodeProfile(
                SourceDomain.encodeProfile(poisoned)
            )?.declaredBase
        )
        // Observed/audit road allows a domain change
        // with no declared base and no native pref.
        assertTrue(
            SourceDomain.domainChangeAllowed(
                null, false,
                hasObservedOrAuditMappings = true
            )
        )
        assertFalse(
            SourceDomain.domainChangeAllowed(
                "https://cdn.dribbble.com/x.png",
                false
            )
        )
    }

    @Test
    fun rewrittenHopRefusesPrivateAndDowngrade() {
        assertFalse(
            SourceDomain.rewrittenHopRefused(
                "https", "new.example"
            )
        )
        assertTrue(
            SourceDomain.rewrittenHopRefused(
                "http", "new.example"
            )
        )
        assertTrue(
            SourceDomain.rewrittenHopRefused(
                "https", "127.0.0.1"
            )
        )
        assertTrue(
            SourceDomain.rewrittenHopRefused(
                "https", "192.168.1.5"
            )
        )
        assertTrue(
            SourceDomain.rewrittenHopRefused(
                "https", "localhost"
            )
        )
    }

    @Test
    fun stagedVerdictNamesShowPageStage() {
        val failed = SourceDomain.stagedVerdict(
            siteAnswered = true, catalogOk = true,
            episodesOk = true, serversOk = true,
            serversError = null, rateLimited = false,
            redirectToOld = false,
            stillCallsOldApi = false,
            detailsOk = false
        )
        assertTrue(failed.contains("show page"))
        val ok = SourceDomain.stagedVerdict(
            siteAnswered = true, catalogOk = true,
            episodesOk = true, serversOk = true,
            serversError = null, rateLimited = false,
            redirectToOld = false,
            stillCallsOldApi = false,
            detailsOk = true
        )
        assertTrue(ok.contains("show page"))
        assertTrue(ok.startsWith("Works"))
    }
}
