package com.xanyme.app

import com.xanyme.app.data.CallLedger
import com.xanyme.app.data.Diagnostics
import com.xanyme.app.data.SourceDomain
import com.xanyme.app.data.seanimePosterExactMatch
import com.xanyme.app.data.seanimePosterMatch
import com.xanyme.app.data.seanimePosterRetrySearchTitle
import com.xanyme.app.data.seanimeTitleCanon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Patch 3 contracts (1.22.55 proof): CallLedger
 * report/annotation/ring, atomic observed-base +
 * audit-mapping carry into Clone/Set-main/Save-
 * mirror (Miruro seam), Test catalog-path honesty
 * + bounded total budget, poster canonical
 * season/OVA/part matching without wrong posters.
 * Pure JVM; device proof still owed.
 */
class Patch3ContractTest {

    @Before
    fun resetLedger() {
        CallLedger.clearAllForTest()
    }

    private fun entry(
        host: String,
        status: Int? = 200,
        stage: String = "browse Popular",
        annotation: String? = null,
        error: String? = null
    ) = CallLedger.Entry(
        atMs = System.currentTimeMillis(),
        stage = stage,
        method = "GET",
        host = host,
        status = status,
        contentType = "text/html",
        sizeBytes = 12_345,
        uaAligned = true,
        cookiesSent = 2,
        annotation = annotation,
        error = error
    )

    // ---- CallLedger ----

    @Test
    fun unarmedGateRecordsFailuresOnly() {
        assertFalse(
            CallLedger.shouldRecordUnarmed(200, false)
        )
        assertFalse(
            CallLedger.shouldRecordUnarmed(302, false)
        )
        assertTrue(
            CallLedger.shouldRecordUnarmed(403, false)
        )
        assertTrue(
            CallLedger.shouldRecordUnarmed(429, false)
        )
        assertTrue(
            CallLedger.shouldRecordUnarmed(null, true)
        )
    }

    @Test
    fun armClearsRingNestedArmKeepsIt() {
        CallLedger.arm(41L, "browse Popular")
        CallLedger.record(41L, entry("old.example"))
        // Nested arm (self-test beside browse)
        // must not wipe the browse evidence.
        CallLedger.arm(41L, "self-test")
        CallLedger.record(41L, entry("api.old.example"))
        CallLedger.disarm(41L)
        assertTrue(CallLedger.isArmed(41L))
        CallLedger.disarm(41L)
        assertFalse(CallLedger.isArmed(41L))
        assertEquals(
            2, CallLedger.entriesFor(41L).size
        )
        // Next session starts fresh.
        CallLedger.arm(41L, "browse Popular")
        assertEquals(
            0, CallLedger.entriesFor(41L).size
        )
        CallLedger.disarm(41L)
    }

    @Test
    fun globalRoadEntriesAreStageFiltered() {
        // Reviewer fix: a browse and a self-test armed
        // at once share the global ring; each report
        // sees only its own session's global calls.
        CallLedger.arm(43L, "browse Popular")
        CallLedger.record(
            0L,
            entry(
                "shared.example",
                stage = "browse Popular (global road)"
            )
        )
        CallLedger.record(
            0L,
            entry(
                "other.example",
                stage = "self-test (global road)"
            )
        )
        val mine = CallLedger.entriesFor(
            43L, "browse Popular"
        )
        assertEquals(1, mine.size)
        assertEquals("shared.example", mine.first().host)
        CallLedger.disarm(43L)
    }

    @Test
    fun ringIsBoundedNewestWin() {
        CallLedger.arm(42L, "domain Test")
        repeat(CallLedger.MAX_ENTRIES + 15) { i ->
            CallLedger.record(
                42L, entry("host$i.example")
            )
        }
        val entries = CallLedger.entriesFor(42L)
        assertEquals(
            CallLedger.MAX_ENTRIES, entries.size
        )
        assertEquals(
            "host15.example", entries.first().host
        )
        CallLedger.disarm(42L)
    }

    @Test
    fun annotateNamesOldHostNotRewritten() {
        assertEquals(
            "OLD host — not rewritten",
            CallLedger.annotate(
                "miruro.tv", "miruro.tv", "miruro.tv",
                "miruro.tv", "miruro.cx", emptySet()
            )
        )
        // API subdomain of the old host counts.
        assertEquals(
            "OLD host — not rewritten",
            CallLedger.annotate(
                "api.miruro.tv", "api.miruro.tv",
                "api.miruro.tv",
                "miruro.tv", "miruro.cx", emptySet()
            )
        )
        assertEquals(
            "rewritten miruro.tv -> miruro.cx",
            CallLedger.annotate(
                "miruro.tv", "miruro.cx", "miruro.cx",
                "miruro.tv", "miruro.cx", emptySet()
            )
        )
        // Redirect landing back on old is named.
        assertEquals(
            "OLD host — landed back on old domain",
            CallLedger.annotate(
                "miruro.tv", "miruro.cx", "miruro.tv",
                "miruro.tv", "miruro.cx", emptySet()
            )
        )
        assertEquals(
            "removed old host",
            CallLedger.annotate(
                "miruro.tv", "miruro.tv", "miruro.tv",
                "miruro.tv", "miruro.cx",
                setOf("miruro.tv")
            )
        )
        // Ordinary third-party call: no annotation.
        assertNull(
            CallLedger.annotate(
                "cdn.example", "cdn.example",
                "cdn.example",
                "miruro.tv", "miruro.cx", emptySet()
            )
        )
        // Testing the declared domain itself is
        // never "old host" (old == new).
        assertNull(
            CallLedger.annotate(
                "miruro.tv", "miruro.tv", "miruro.tv",
                "miruro.tv", "miruro.tv", emptySet()
            )
        )
    }

    @Test
    fun reportIsPlainCopyableAndScrubbed() {
        val report = CallLedger.report(
            "Miruro",
            "browse Popular",
            listOf(
                entry(
                    "miruro.tv", status = 403,
                    annotation =
                        "OLD host — not rewritten"
                ),
                entry(
                    "miruro.cx", status = 200,
                    stage = "domain Test"
                )
            ),
            profileLine = "Domain mode: clone · " +
                "old host miruro.tv · main host " +
                "miruro.cx token=supersecretvalue"
        )
        assertTrue(report.contains("Source: Miruro"))
        assertTrue(
            report.contains(
                "GET miruro.tv -> 403 text/html"
            )
        )
        assertTrue(report.contains("UA same"))
        assertTrue(report.contains("cookies 2"))
        assertTrue(
            report.contains("OLD host — not rewritten")
        )
        // Secrets scrubbed even if a caller line
        // carried one.
        assertFalse(report.contains("supersecretvalue"))
        // Empty report is honest, never blank.
        val empty = CallLedger.report(
            "Foo", "browse Popular", emptyList()
        )
        assertTrue(
            empty.contains("No calls recorded")
        )
        // Scrub cap parameter: default stays 2000.
        assertEquals(
            2000,
            Diagnostics.scrubForCopy(
                "x".repeat(5000)
            ).length
        )
        assertEquals(
            8000,
            Diagnostics.scrubForCopy(
                "x".repeat(9000), 8000
            ).length
        )
    }

    // ---- Atomic carry (Miruro seam) ----

    @Test
    fun cloneMergeCarriesObservedBaseAndMappings() {
        // Panel snapshot stale: no observed base, no
        // declared (placeholder), no mappings.
        val next = SourceDomain.Profile(
            mainBase = "https://miruro.cx",
            mode = SourceDomain.Mode.CLONE
        )
        // Stored profile observed the old website
        // after the panel opened.
        val stored = SourceDomain.Profile(
            observedBase = "https://miruro.tv"
        )
        val evidence = SourceDomain.TestEvidence(
            mirror = "https://miruro.cx",
            observedBase = "https://miruro.tv",
            auditHosts = setOf(
                "miruro.cx", "api.miruro.tv"
            ),
            atMs = 0L
        )
        val merged = SourceDomain.mergeCarriedProfile(
            next, stored, evidence,
            "https://miruro.cx"
        )
        assertEquals(
            "https://miruro.tv", merged.observedBase
        )
        assertEquals(
            "https://miruro.tv",
            merged.rewriteFromBase
        )
        assertEquals(
            "miruro.cx",
            merged.hostMappings["miruro.tv"]
        )
        assertEquals(
            "api.miruro.cx",
            merged.hostMappings["api.miruro.tv"]
        )
        // Live browse now calls the NEW domain:
        // website and API hosts both rewrite.
        val site = SourceDomain.candidatesForProfile(
            merged, "https://miruro.tv/browse"
        )
        assertEquals(
            "miruro.cx",
            SourceDomain.hostOf(site.first())
        )
        val api = SourceDomain.candidatesForProfile(
            merged, "https://api.miruro.tv/v1/list"
        )
        assertEquals(
            "api.miruro.cx",
            SourceDomain.hostOf(api.first())
        )
        // Signed URLs stay untouched through the
        // merged profile.
        val signed =
            "https://miruro.tv/video.mp4?token=abc123"
        assertEquals(
            listOf(signed),
            SourceDomain.candidatesForProfile(
                merged, signed
            )
        )
    }

    @Test
    fun mergeRefusesWrongMirrorAndNewHostObserved() {
        val next = SourceDomain.Profile(
            mainBase = "https://miruro.cx",
            mode = SourceDomain.Mode.MAIN
        )
        // Evidence for a DIFFERENT typed address
        // never carries.
        val wrong = SourceDomain.TestEvidence(
            mirror = "https://other.example",
            observedBase = "https://miruro.tv",
            auditHosts = setOf("api.miruro.tv"),
            atMs = 0L
        )
        val mergedWrong =
            SourceDomain.mergeCarriedProfile(
                next, SourceDomain.Profile(), wrong,
                "https://miruro.cx"
            )
        assertNull(mergedWrong.observedBase)
        assertTrue(mergedWrong.hostMappings.isEmpty())
        // A "observed" base equal to the typed new
        // host is the new domain read back, never
        // the old one.
        val poisoned = SourceDomain.TestEvidence(
            mirror = "https://miruro.cx",
            observedBase = "https://miruro.cx",
            auditHosts = setOf("miruro.cx"),
            atMs = 0L
        )
        val mergedPoisoned =
            SourceDomain.mergeCarriedProfile(
                next, SourceDomain.Profile(), poisoned,
                "https://miruro.cx"
            )
        assertNull(mergedPoisoned.observedBase)
        // Stored mappings survive a panel save that
        // did not know about them.
        val stored = SourceDomain.Profile(
            hostMappings = mapOf(
                "api.old.example" to
                    "api.new.example"
            )
        )
        val mergedStored =
            SourceDomain.mergeCarriedProfile(
                next, stored, null,
                "https://miruro.cx"
            )
        assertEquals(
            "api.new.example",
            mergedStored.hostMappings[
                "api.old.example"
            ]
        )
    }

    @Test
    fun testEvidenceIsPerAddress() {
        SourceDomain.rememberTestEvidence(
            777001L, "https://miruro.cx",
            "https://miruro.tv",
            setOf("miruro.cx")
        )
        assertEquals(
            "https://miruro.tv",
            SourceDomain.testEvidenceFor(
                777001L, "https://miruro.cx"
            )?.observedBase
        )
        assertNull(
            SourceDomain.testEvidenceFor(
                777001L, "https://other.example"
            )
        )
        assertNull(
            SourceDomain.testEvidenceFor(
                777002L, "https://miruro.cx"
            )
        )
    }

    // ---- Test honesty + budget ----

    @Test
    fun catalogPathNoteNamesRoadAndCounts() {
        assertTrue(
            SourceDomain.catalogPathNote(
                true, 24, false, false, 0
            ).contains("Popular list answered (24")
        )
        // Search success never masks Popular 0.
        val masked = SourceDomain.catalogPathNote(
            true, 0, false, true, 12
        )
        assertTrue(masked.contains("Popular returned"))
        assertTrue(masked.contains("Search"))
        assertTrue(
            masked.contains("Popular tab may")
        )
        assertTrue(
            SourceDomain.catalogPathNote(
                true, 0, true, true, 12
            ).contains("Popular failed")
        )
        assertTrue(
            SourceDomain.catalogPathNote(
                false, 0, false, true, 12
            ).contains("Search")
        )
        assertTrue(
            SourceDomain.catalogPathNote(
                true, 0, false, true, 0
            ).contains("both returned nothing")
        )
    }

    @Test
    fun testStageTimeoutBoundedTotal() {
        // Stage cap wins early.
        assertEquals(
            40_000L,
            SourceDomain.testStageTimeoutMs(
                40_000, 10_000
            )
        )
        // Remaining budget wins late.
        assertEquals(
            20_000L,
            SourceDomain.testStageTimeoutMs(
                40_000, 100_000
            )
        )
        // Budget used up: stage skipped honestly.
        assertEquals(
            0L,
            SourceDomain.testStageTimeoutMs(
                40_000, 120_000
            )
        )
        assertEquals(
            0L,
            SourceDomain.testStageTimeoutMs(
                40_000, 999_000
            )
        )
    }

    @Test
    fun stagedVerdictNeverWorksWhileOldCalled() {
        val verdict = SourceDomain.stagedVerdict(
            siteAnswered = true,
            catalogOk = true,
            episodesOk = true,
            serversOk = true,
            serversError = null,
            rateLimited = false,
            redirectToOld = false,
            stillCallsOldApi = true,
            catalogCloudflare = false,
            oldHostKnown = true
        )
        assertFalse(verdict.startsWith("Works"))
        assertTrue(verdict.contains("still"))
    }

    // ---- Posters: canonical, never wrong ----

    @Test
    fun posterCanonSeasonPartForms() {
        assertEquals(
            seanimeTitleCanon("Foo Season 2"),
            seanimeTitleCanon("Foo 2nd Season")
        )
        assertEquals(
            seanimeTitleCanon("Overlord Season 4"),
            seanimeTitleCanon("Overlord IV")
        )
        assertEquals(
            seanimeTitleCanon("Foo Season 2"),
            seanimeTitleCanon("Foo 2")
        )
        assertEquals(
            seanimeTitleCanon("Foo Part 2"),
            seanimeTitleCanon("Foo Cour 2")
        )
        // Part is not season.
        assertFalse(
            seanimeTitleCanon("Foo Part 2") ==
                seanimeTitleCanon("Foo Season 2")
        )
        assertEquals(
            seanimeTitleCanon("Tom and Jerry"),
            seanimeTitleCanon("Tom & Jerry")
        )
        assertEquals(
            seanimeTitleCanon("Foo (2024)"),
            seanimeTitleCanon("Foo")
        )
        // Format facts stay distinct.
        assertFalse(
            seanimeTitleCanon("Hakuouki OVA") ==
                seanimeTitleCanon("Hakuouki")
        )
    }

    @Test
    fun posterMatchCanonicalUniqueOnly() {
        // Season written the other way matches.
        assertEquals(
            "https://cdn.example/s2.jpg",
            seanimePosterMatch(
                "Foo Season 2",
                listOf(
                    listOf("Foo") to
                        "https://cdn.example/s1.jpg",
                    listOf("Foo 2nd Season") to
                        "https://cdn.example/s2.jpg"
                )
            )
        )
        // Two different covers collapse to one
        // canonical form: ambiguity stays blank.
        assertNull(
            seanimePosterMatch(
                "Foo Season 2",
                listOf(
                    listOf("Foo II") to
                        "https://cdn.example/a.jpg",
                    listOf("Foo 2nd Season") to
                        "https://cdn.example/b.jpg"
                )
            )
        )
        // Hakuouki OVA never takes the TV poster.
        assertNull(
            seanimePosterMatch(
                "Hakuouki OVA",
                listOf(
                    listOf("Hakuouki") to
                        "https://cdn.example/tv.jpg",
                    listOf("Hakuouki: Sekkaroku") to
                        "https://cdn.example/ova.jpg"
                )
            )
        )
        // Its exact synonym does match.
        assertEquals(
            "https://cdn.example/ova.jpg",
            seanimePosterMatch(
                "Hakuouki OVA",
                listOf(
                    listOf("Hakuouki") to
                        "https://cdn.example/tv.jpg",
                    listOf(
                        "Hakuouki: Sekkaroku",
                        "Hakuouki OVA"
                    ) to "https://cdn.example/ova.jpg"
                )
            )
        )
        // Containment is still never enough.
        assertNull(
            seanimePosterExactMatch(
                "Majin Tantei",
                listOf(
                    listOf(
                        "Majin Tantei Nougami Neuro"
                    ) to "https://cdn.example/m.jpg"
                )
            )
        )
        // Exact name among wider candidates.
        assertEquals(
            "https://cdn.example/3.jpg",
            seanimePosterExactMatch(
                "3x3 Eyes",
                listOf(
                    listOf("3x3 Eyes: Seima Densetsu")
                        to "https://cdn.example/x.jpg",
                    listOf("3x3 EYES", "Sazan Eyes")
                        to "https://cdn.example/3.jpg"
                )
            )
        )
    }

    @Test
    fun posterRetrySearchTitleStripsFactsOnly() {
        assertEquals(
            "Hakuouki",
            seanimePosterRetrySearchTitle(
                "Hakuouki OVA"
            )
        )
        assertEquals(
            "Foo",
            seanimePosterRetrySearchTitle(
                "Foo Season 2 Part 1"
            )
        )
        assertEquals(
            "Foo",
            seanimePosterRetrySearchTitle(
                "Foo 2nd Season"
            )
        )
        assertEquals(
            "Foo",
            seanimePosterRetrySearchTitle(
                "Foo (2024)"
            )
        )
        // Nothing to strip: no retry, honest blank.
        assertNull(
            seanimePosterRetrySearchTitle(
                "Majin Tantei"
            )
        )
        assertNull(
            seanimePosterRetrySearchTitle("3x3 Eyes")
        )
        // Side tags already strip on the main road.
        assertNull(
            seanimePosterRetrySearchTitle(
                "Foo (Dub)"
            )
        )
    }
}
