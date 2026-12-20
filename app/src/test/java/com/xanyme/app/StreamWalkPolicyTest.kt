package com.xanyme.app

import com.xanyme.app.data.StreamWalkPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.22.44 architecture contracts: domain-failure
 * short-circuit, Sub/Dub non-crossing, budget arithmetic.
 * Pure policy driven directly — the walk wiring in
 * ExtensionBridge is traced, device proof owed.
 */
class StreamWalkPolicyTest {

    private fun key(name: String, url: String = "https://animepahe.pw/play/x") =
        StreamWalkPolicy.domainKey(7L, name, url)

    @Test
    fun animepaheQualitiesShareOneDomainGroup() {
        val sub1080 = key("Soft sub · 1080p · Yameii")
        val sub720 = key("Soft sub · 720p · Yameii")
        val dub = key("Dub · English · 1080p · Yameii")
        assertEquals(sub1080, sub720)
        assertEquals(sub1080, dub)
    }

    @Test
    fun differentServerFamiliesStaySeparate() {
        val vid = StreamWalkPolicy.domainKey(
            7L, "Vid · Soft sub", "https://kickassanime.example/ep"
        )
        val bird = StreamWalkPolicy.domainKey(
            7L, "Bird · Hard sub", "https://kickassanime.example/ep"
        )
        assertTrue(vid != bird)
    }

    @Test
    fun domainFailureSkipsRemainingSameDomainQualities() {
        val gate = StreamWalkPolicy.WalkGate("soft")
        val k = key("Soft sub · 1080p · Yameii")
        assertEquals(
            StreamWalkPolicy.Decision.TRY,
            gate.decide(k, "soft")
        )
        gate.recordFailure(
            k,
            StreamWalkPolicy.classifyFailure(
                "TimeoutException", "server timed out", null
            )
        )
        assertEquals(
            StreamWalkPolicy.Decision.SKIP_DOMAIN,
            gate.decide(key("Soft sub · 720p · Yameii"), "soft")
        )
        assertEquals(
            StreamWalkPolicy.Decision.SKIP_DOMAIN,
            gate.decide(key("Soft sub · 360p · Yameii"), "soft")
        )
    }

    @Test
    fun itemFailureTriesSiblingQuality() {
        val gate = StreamWalkPolicy.WalkGate("soft")
        val k = key("Soft sub · 1080p · Yameii")
        gate.recordFailure(
            k,
            StreamWalkPolicy.classifyFailure(
                "HttpException", "HTTP 404", 404
            )
        )
        assertEquals(
            StreamWalkPolicy.Decision.TRY,
            gate.decide(key("Soft sub · 720p · Yameii"), "soft")
        )
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM,
            StreamWalkPolicy.classifyFailure(
                "IllegalStateException",
                "Server X gave no videos", null
            )
        )
    }

    @Test
    fun domainSignalsClassifyDomain() {
        for ((name, msg, code) in listOf(
            Triple("TimeoutException", "timed out", null),
            Triple("HttpException", "HTTP 429", 429),
            Triple("HttpException", "cf-mitigated: challenge", 403),
            Triple("ConnectException", "failed to connect", null),
            Triple("UnknownHostException", "no host", null),
            Triple("HttpException", "HTTP 419", 419),
            Triple("HttpException", "HTTP 503", 503)
        )) {
            assertEquals(
                "$name $msg",
                StreamWalkPolicy.FailureKind.DOMAIN,
                StreamWalkPolicy.classifyFailure(name, msg, code)
            )
        }
    }

    @Test
    fun walkNeverCrossesSubDubSilently() {
        val softGate = StreamWalkPolicy.WalkGate("soft")
        assertEquals(
            StreamWalkPolicy.Decision.SKIP_OTHER_TYPE,
            softGate.decide(key("Dub · English · 1080p · Yameii"), "dub")
        )
        val dubGate = StreamWalkPolicy.WalkGate("dub")
        assertEquals(
            StreamWalkPolicy.Decision.SKIP_OTHER_TYPE,
            dubGate.decide(key("Soft sub · 1080p · Yameii"), "soft")
        )
        // Unstated type is never a crossing.
        assertEquals(
            StreamWalkPolicy.Decision.TRY,
            softGate.decide(key("Yameii 1080p"), "")
        )
    }

    @Test
    fun budgetsFitInsideEachOther() {
        val p = StreamWalkPolicy
        assertTrue(p.CLEARANCE_FAST_BAIL_MS < p.FIRST_CANDIDATE_MS)
        assertTrue(p.FIRST_CANDIDATE_MS <= 12_500L)
        assertTrue(
            p.HOSTER_LIST_MS + p.FIRST_CANDIDATE_MS +
                p.LATER_CANDIDATE_MS < p.WALK_EXTENDED_MS
        )
        assertTrue(p.WALK_EXTENDED_MS < p.BRIDGE_MANUAL_MS)
        assertTrue(p.BRIDGE_MANUAL_MS < p.PLAYER_VIDEO_ATTEMPT_MS)
        assertTrue(p.WALK_BACKGROUND_MS < p.BRIDGE_BACKGROUND_MS)
        assertTrue(p.RESOLVE_SHARE_MS < p.FIRST_CANDIDATE_MS)
        assertTrue(p.REMAINING_HOSTER_MS <= p.FIRST_CANDIDATE_MS)
    }

    @Test
    fun statedTypesReadPlainly() {
        assertEquals("soft", StreamWalkPolicy.statedType("Soft sub · 1080p"))
        assertEquals("dub", StreamWalkPolicy.statedType("Dub · English"))
        assertEquals("hard", StreamWalkPolicy.statedType("Hard sub"))
        assertEquals("", StreamWalkPolicy.statedType("Yameii 1080p"))
    }

    @Test
    fun breakerCooldownStatedWaitWinsClamped() {
        assertEquals(30L, StreamWalkPolicy.breakerCooldownSeconds(30, 1))
        assertEquals(600L, StreamWalkPolicy.breakerCooldownSeconds(9_999, 1))
        assertEquals(1L, StreamWalkPolicy.breakerCooldownSeconds(0, 1))
    }

    @Test
    fun breakerCooldownEscalatesWithoutStatedWait() {
        assertEquals(60L, StreamWalkPolicy.breakerCooldownSeconds(null, 1))
        assertEquals(180L, StreamWalkPolicy.breakerCooldownSeconds(null, 2))
        assertEquals(600L, StreamWalkPolicy.breakerCooldownSeconds(null, 3))
        assertEquals(600L, StreamWalkPolicy.breakerCooldownSeconds(null, 9))
    }

    @Test
    fun stageWordsNameTheWait() {
        assertTrue(
            StreamWalkPolicy.stageFetchingServers("AnimePahe")
                .contains("AnimePahe")
        )
        assertTrue(
            StreamWalkPolicy.stageResolving("Soft sub 1080p")
                .contains("Soft sub")
        )
        assertTrue(
            StreamWalkPolicy.stageVerifying("Yameii")
                .contains("verifying security")
        )
        assertTrue(
            StreamWalkPolicy.stageRateLimited(45)
                .contains("45")
        )
    }

    @Test
    fun streamHealthSeparateFromCatalog() {
        val h = com.xanyme.app.data.SourceHealth
        h.set(4242L, com.xanyme.app.data.SourceStatus.Working("catalog"))
        h.markStreamFailing(4242L, "timed out")
        assertTrue(
            h.statusOf(4242L) is
                com.xanyme.app.data.SourceStatus.Working
        )
        assertTrue(
            h.streamStatusOf(4242L) is
                com.xanyme.app.data.StreamStatus.Failing
        )
        assertTrue(
            h.streamFailingWords(4242L)!!.contains("stream failing")
        )
        h.markStreamReady(4242L)
        assertEquals(null, h.streamFailingWords(4242L))
        h.remove(4242L)
    }

    @Test
    fun genericNamesDoNotFalseGroup() {
        // Server 1 failing must not skip Server 2.
        val s1 = key("Server 1", "https://site.example/ep")
        val s2 = key("Server 2", "https://site.example/ep")
        assertTrue(s1 != s2)
        assertEquals(s1, key("Server 1", "https://site.example/ep"))
        // Quality-only generic names stay distinct too.
        assertTrue(
            key("1080p", "https://site.example/ep") !=
                key("720p", "https://site.example/ep")
        )
    }

    @Test
    fun mirrorAndQualityNamesGroup() {
        val base = key("Yameii · Soft sub · 1080p")
        assertEquals(base, key("Yameii mirror · Soft sub · FHD"))
        assertEquals(base, key("Yameii2 · Dub · HD"))
        assertEquals(base, key("Mirror Yameii · SD"))
        // cdn subdomain is the same road.
        assertEquals(
            StreamWalkPolicy.domainKey(
                7L, "Yameii 1080p", "https://cdn.animepahe.pw/x"
            ),
            StreamWalkPolicy.domainKey(
                7L, "Yameii 720p", "https://animepahe.pw/x"
            )
        )
    }

    @Test
    fun classificationDomainSignalsBeatItemWords() {
        // Challenge page containing "not found" = DOMAIN.
        assertEquals(
            StreamWalkPolicy.FailureKind.DOMAIN,
            StreamWalkPolicy.classifyFailure(
                "HttpException",
                "cf-mitigated: challenge — page not found",
                403
            )
        )
        assertEquals(
            StreamWalkPolicy.FailureKind.DOMAIN,
            StreamWalkPolicy.classifyFailure(
                "TimeoutException",
                "timed out, video not found", null
            )
        )
        assertEquals(
            StreamWalkPolicy.FailureKind.DOMAIN,
            StreamWalkPolicy.classifyFailure(
                "HttpException",
                "HTTP 429 too many requests, not found", 429
            )
        )
        // Plain item still item.
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM,
            StreamWalkPolicy.classifyFailure(
                "HttpException", "HTTP 404 not found", 404
            )
        )
    }

    @Test
    fun failoverTypeGateSides() {
        val p = StreamWalkPolicy
        // Soft viewer, Dub-only source: skipped in auto.
        assertTrue(!p.failoverTypeAllowed("soft", listOf("dub", "dub")))
        assertTrue(!p.failoverTypeAllowed("hard", listOf("dub")))
        // Dub viewer, sub-only: skipped.
        assertTrue(!p.failoverTypeAllowed("dub", listOf("soft", "hard")))
        // Same side / unstated / mixed: allowed.
        assertTrue(p.failoverTypeAllowed("soft", listOf("hard")))
        assertTrue(p.failoverTypeAllowed("soft", listOf("")))
        assertTrue(p.failoverTypeAllowed("soft", listOf("dub", "soft")))
        assertTrue(p.failoverTypeAllowed(null, listOf("dub")))
        assertTrue(p.failoverTypeAllowed("dub", emptyList()))
    }

    @Test
    fun drainBoundsAndRetain() {
        val p = StreamWalkPolicy
        assertEquals(
            StreamWalkPolicy.DrainDecision.TRY,
            p.drainDecision("a|b", emptySet(), 0L, 0)
        )
        assertEquals(
            StreamWalkPolicy.DrainDecision.RETAIN_FAILED_DOMAIN,
            p.drainDecision("a|b", setOf("a|b"), 0L, 0)
        )
        assertEquals(
            StreamWalkPolicy.DrainDecision.STOP_BUDGET,
            p.drainDecision("a|b", emptySet(), p.DRAIN_TOTAL_MS, 0)
        )
        assertEquals(
            StreamWalkPolicy.DrainDecision.STOP_COUNT,
            p.drainDecision(
                "a|b", emptySet(), 0L, p.DRAIN_MAX_HOSTERS
            )
        )
        assertTrue(p.DRAIN_TOTAL_MS <= 30_000L)
        assertTrue(
            p.RESOLVE_TOTAL_MANUAL_MS >
                p.TITLE_MATCH_MS + p.PLAYER_VIDEO_ATTEMPT_MS
        )
        assertTrue(p.POST_PROCESS_RESERVE_MS < p.FIRST_CANDIDATE_MS)
    }

    @Test
    fun lateResultGenerationGuard() {
        val g = StreamWalkPolicy.GenerationGuard()
        val gen = g.begin()
        assertTrue(g.accept(gen))
        g.invalidate() // timeout abandons the child
        assertTrue(!g.accept(gen))
        val gen2 = g.begin()
        assertTrue(g.accept(gen2))
        assertTrue(!g.accept(gen))
    }

    @Test
    fun breakerPersistenceShapeAndHonestWords() {
        val p = StreamWalkPolicy
        val line = p.encodeBreaker(42L, "stream", 9_999_999L, 2)
        val decoded = p.decodeBreaker(line, 1_000L)!!
        assertEquals(42L, decoded[0])
        assertEquals("stream", decoded[1])
        assertEquals(2, decoded[3])
        assertEquals(null, p.decodeBreaker("junk", 0L))
        assertEquals(
            null, p.decodeBreaker("1|stream|10|0", 1_000L)
        )
        assertTrue(
            p.rateLimitedWords(60, statedBySite = false)
                .contains("the app is waiting")
        )
        assertTrue(
            p.rateLimitedWords(60, statedBySite = true)
                .contains("it asked to wait")
        )
    }

    @Test
    fun preservedOriginIsOurs() {
        assertTrue(
            com.xanyme.app.data.SourceOrigin.isOurs(
                com.xanyme.app.data.SourceOrigin.PRESERVED
            )
        )
        assertTrue(
            com.xanyme.app.data.SourceOrigin.isOurs(
                com.xanyme.app.data.SourceOrigin.PACK
            )
        )
        assertTrue(
            !com.xanyme.app.data.SourceOrigin.isOurs(
                com.xanyme.app.data.SourceOrigin.REPO
            )
        )
    }

    @Test
    fun builtinRemovalMigration() {
        val o = com.xanyme.app.data.SourceOrigin
        val ours =
            "eu.kanade.tachiyomi.animeextension.all.animepahe"
        // Legacy builtin row converts to preserved.
        assertEquals(
            o.PRESERVED,
            o.migratedOrigin(ours, o.BUILTIN, "builtin://x")
        )
        assertEquals(
            o.PRESERVED, o.migratedOrigin(ours, null, "")
        )
        assertEquals(
            o.PRESERVED,
            o.migratedOrigin(
                ours, o.REPO,
                "builtin://xanyme/regional/index.min.json"
            )
        )
        // Pack/file/repo copies never convert.
        assertEquals(null, o.migratedOrigin(ours, o.PACK, "pack://x"))
        assertEquals(null, o.migratedOrigin(ours, o.FILE, "file://x"))
        assertEquals(
            null, o.migratedOrigin(ours, o.PRESERVED, "")
        )
        // Other packages never convert.
        assertEquals(
            null,
            o.migratedOrigin(
                "eu.kanade.tachiyomi.animeextension.en.other",
                o.BUILTIN, "builtin://x"
            )
        )
        assertEquals(null, o.migratedOrigin(null, o.BUILTIN, ""))
    }
}
