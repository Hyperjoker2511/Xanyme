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
}
