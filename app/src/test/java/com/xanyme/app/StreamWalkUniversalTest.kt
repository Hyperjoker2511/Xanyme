package com.xanyme.app

import com.xanyme.app.data.StreamWalkPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Universal stream walk (AniSnatch collapse fix):
 * source-root generic/same-family hosters parallel
 * with distinct identity under per-root caps,
 * external generic serial, opaque AnimeX unchanged,
 * same-lane source-root hedge, timeout never skips
 * siblings, abandon refusal never poisons, resolve
 * share from the walk deadline, link typing for
 * disguised playlists, tracks union across resolve.
 * Pure policy driven directly; bridge wiring
 * source-traced (device proof: tap servers, check
 * sound + subtitles, per owner gate).
 */
class StreamWalkUniversalTest {

    private val p = StreamWalkPolicy
    private val base = "https://anisnatch.example"

    private fun serial(
        name: String,
        url: String,
        distinct: String,
        sourceBase: String? = base
    ): String = p.hostSerialKey(
        domainKey = p.domainKey(7L, name, url),
        hosterUrl = url,
        hosterName = name,
        sourceBaseUrl = sourceBase,
        distinctId = distinct
    )

    @Test
    fun sourceRootGenericServersGetDistinctLanes() {
        val a = serial(
            "Server 1", "https://anisnatch.example/watch/1",
            "id-a"
        )
        val b = serial(
            "Server 2", "https://anisnatch.example/watch/2",
            "id-b"
        )
        val genericA = serial(
            "Server", "https://anisnatch.example/watch/1",
            "id-a"
        )
        val genericB = serial(
            "Server", "https://anisnatch.example/watch/2",
            "id-b"
        )
        assertTrue(a != b)
        // Even identical generic names: distinct embeds.
        assertTrue(genericA != genericB)
        // Same root segment: per-root cap still binds.
        assertEquals(
            p.serialRootOf(a), p.serialRootOf(b)
        )
        assertEquals(
            "host:anisnatch.example", p.serialRootOf(a)
        )
    }

    @Test
    fun sourceRootSameFamilyQualitiesParallel() {
        val q1080 = serial(
            "Yameii Soft sub 1080p",
            "https://anisnatch.example/embed/y1", "id-1"
        )
        val q720 = serial(
            "Yameii Soft sub 720p",
            "https://anisnatch.example/embed/y2", "id-2"
        )
        assertTrue(q1080 != q720)
        // Relative hosterUrl resolves on the source.
        assertTrue(
            p.isSourceRootHoster(base, "/watch/ep1/s1")
        )
        assertTrue(
            p.isSourceRootHoster(base, "watch/ep1/s1")
        )
        // Subdomain of the source root counts.
        assertTrue(
            p.isSourceRootHoster(
                base, "https://cdn.anisnatch.example/e/1"
            )
        )
    }

    @Test
    fun externalGenericStaysSerialAndAniDbLanesSplit() {
        val extA = serial(
            "Server", "https://embed.example/e/1", "id-a"
        )
        val extB = serial(
            "Server", "https://embed.example/e/2", "id-b"
        )
        assertEquals(extA, extB)
        assertEquals("host:embed.example|generic", extA)
        // AniDB Japanese vs English: different lanes,
        // same root cap (donor protected, both load).
        val jp = serial(
            "AniDB Japanese",
            "https://anidb.example/embed/jp", "id-jp",
            sourceBase = "https://other.example"
        )
        val en = serial(
            "AniDB English",
            "https://anidb.example/embed/en", "id-en",
            sourceBase = "https://other.example"
        )
        assertTrue(jp != en)
        assertEquals(p.serialRootOf(jp), p.serialRootOf(en))
    }

    @Test
    fun opaqueAnimeXRoadUnchanged() {
        val domain = p.domainKey(
            7L, "ProviderA (Sub)", "slug|1|sub|providera"
        )
        val key = p.hostSerialKey(
            domain, "slug|1|sub|providera",
            hosterName = "ProviderA (Sub)",
            sourceBaseUrl = "https://animex.example",
            distinctId = "whatever"
        )
        assertEquals(domain, key)
        assertFalse(
            p.isSourceRootHoster(
                "https://animex.example",
                "slug|1|sub|providera"
            )
        )
    }

    @Test
    fun capsMatchOwnerTiers() {
        // Manual caps weak2/strong3/powerful4.
        assertEquals(
            2, p.parallelHosterCap(true, false, true, false)
        )
        assertEquals(
            3, p.parallelHosterCap(true, false, false, false)
        )
        assertEquals(
            4, p.parallelHosterCap(true, false, false, true)
        )
        // Per-root weak2/strong2/powerful3.
        assertEquals(2, p.perRootCap(true, false))
        assertEquals(2, p.perRootCap(false, false))
        assertEquals(3, p.perRootCap(false, true))
        // Drain: auto gentle, Quality-open manual caps.
        assertEquals(1, p.drainHosterCap(false, true, false))
        assertEquals(2, p.drainHosterCap(true, true, false))
        assertEquals(3, p.drainHosterCap(true, false, false))
        assertEquals(4, p.drainHosterCap(true, false, true))
    }

    @Test
    fun parallelBatchSourceRootBoundedByPerRoot() {
        val keys = (1..6).map {
            serial(
                "Server $it",
                "https://anisnatch.example/watch/$it",
                "id-$it"
            )
        }
        val batch = p.parallelBatchTiered(
            keys.indices.toList(),
            domainOf = { keys[it] },
            inFlightDomains = emptySet(),
            cap = 4,
            perRootCap = 2
        )
        // Distinct lanes, but per-root cap holds at 2.
        assertEquals(listOf(0, 1), batch)
    }

    @Test
    fun hedgeSourceRootSameLanePastCapStrongOnly() {
        val inFlight = mapOf(
            0 to "host:anisnatch.example|src|id:a",
            1 to "host:anisnatch.example|src|id:b"
        )
        val started = mapOf(0 to 0L, 1 to 0L)
        fun hedge(
            weak: Boolean,
            rateLimited: Boolean,
            now: Long,
            sourceRoot: Set<Int>
        ): Int? = p.hedgeCandidateIndex(
            candidateIndices = listOf(2),
            serialKeyOf = {
                "host:anisnatch.example|src|id:c"
            },
            inFlightSerialKeys = inFlight,
            inFlightStartedAtMs = started,
            perRootCap = 2,
            nowMs = now,
            manual = true,
            weak = weak,
            hasSuccess = false,
            rateLimited = rateLimited,
            alreadyHedged = false,
            sourceRootIndices = sourceRoot
        )
        // At per-root cap: source-root hedges one past
        // after ~7s on strong; external does not.
        assertEquals(2, hedge(false, false, 7_000L, setOf(2)))
        assertEquals(null, hedge(false, false, 7_000L, emptySet()))
        // Never weak, never after 429, never early.
        assertEquals(null, hedge(true, false, 9_000L, setOf(2)))
        assertEquals(null, hedge(false, true, 9_000L, setOf(2)))
        assertEquals(null, hedge(false, false, 6_999L, setOf(2)))
    }

    @Test
    fun timeoutNeverDomainSkipsSiblings() {
        val timeout = listOf(
            Triple("TimeoutException", "timed out", null)
        )
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM, p.walkFailureKind(timeout)
        )
        val gate = StreamWalkPolicy.WalkGate("soft")
        val k = p.domainKey(
            7L, "Yameii Soft sub",
            "https://anisnatch.example/embed/y1"
        )
        gate.recordFailure(k, p.walkFailureKind(timeout))
        assertEquals(
            StreamWalkPolicy.Decision.TRY, gate.decide(k, "soft")
        )
        // Proven dead road still skips the group.
        val refused = listOf(
            Triple("HttpException", "HTTP 403", 403)
        )
        assertEquals(
            StreamWalkPolicy.FailureKind.DOMAIN, p.walkFailureKind(refused)
        )
        // Timeout beside a 403 is not timeout-only.
        assertEquals(
            StreamWalkPolicy.FailureKind.DOMAIN,
            p.walkFailureKind(timeout + refused)
        )
    }

    @Test
    fun abandonRefusalOutcomeAndFirstManualExempt() {
        val refusal = listOf(
            Triple(
                "AbandonCapRefusalException",
                "earlier calls inside this source " +
                    "are still running",
                null
            )
        )
        assertTrue(p.isAbandonRefusalOutcome(refusal))
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM, p.walkFailureKind(refusal)
        )
        // Lingering abandoned calls never refuse the
        // first manual try; parallel manual stays capped.
        val cap = StreamWalkPolicy.AbandonCap(weak = true)
        repeat(6) {
            assertTrue(cap.tryReserve(manual = true))
            cap.onAbandon(manual = true)
        }
        // manualInFlight back to 0 each time: first
        // manual exempt every tap, never self-poison.
        assertTrue(cap.tryReserve(manual = true))
    }

    @Test
    fun candidateResolveShareDrawsOnlyFromCandidate() {
        // Candidate spent: NO share, however much room
        // the wider walk might hold — the candidate
        // bound is whole (1.23.25).
        assertEquals(0L, p.candidateResolveShareMs(true, 0L))
        assertEquals(
            0L, p.candidateResolveShareMs(true, -5_000L)
        )
        // Bounded by candidate-remaining below the cap.
        assertEquals(
            5_000L, p.candidateResolveShareMs(true, 5_000L)
        )
        // Capped at 8s manual / 5s background.
        assertEquals(
            8_000L, p.candidateResolveShareMs(true, 20_000L)
        )
        assertEquals(
            5_000L, p.candidateResolveShareMs(false, 20_000L)
        )
        assertEquals(
            3_000L, p.candidateResolveShareMs(false, 3_000L)
        )
    }

    @Test
    fun resolveSweepDuePlayRoadAndDeadline() {
        // Play road + playable: sweep (stated ride,
        // rest deadline-deferred).
        assertTrue(p.resolveSweepDue(true, true, 10_000L))
        // Play road, nothing playable yet: keep resolving.
        assertFalse(p.resolveSweepDue(true, false, 10_000L))
        // Drain road resolves every variant while the
        // candidate budget holds, playable or not.
        assertFalse(p.resolveSweepDue(false, true, 10_000L))
        // Budget spent: sweep on every road.
        assertTrue(p.resolveSweepDue(true, false, 0L))
        assertTrue(p.resolveSweepDue(false, false, -1L))
        assertTrue(p.resolveSweepDue(false, true, 0L))
    }

    @Test
    fun linkKindCoversDisguisedPlaylists() {
        assertEquals(
            StreamWalkPolicy.LinkKind.HLS,
            p.linkKind("https://cdn.example/v/master.txt?t=1")
        )
        assertEquals(
            StreamWalkPolicy.LinkKind.HLS,
            p.linkKind("https://cdn.example/v/master")
        )
        assertEquals(
            StreamWalkPolicy.LinkKind.HLS,
            p.linkKind("https://cdn.example/v/index?tok=x")
        )
        assertEquals(
            StreamWalkPolicy.LinkKind.HLS,
            p.linkKind("cdn.example/v/list.m3u8")
        )
        assertEquals(
            StreamWalkPolicy.LinkKind.DASH,
            p.linkKind("https://cdn.example/v/manifest.mpd")
        )
        // Stated progressive file never retyped.
        assertEquals(
            StreamWalkPolicy.LinkKind.PROGRESSIVE,
            p.linkKind("https://cdn.example/v/movie.mp4?x=.m3u8")
        )
        assertEquals(
            StreamWalkPolicy.LinkKind.UNKNOWN,
            p.linkKind("https://cdn.example/v/abc123")
        )
        assertTrue(
            p.isPlaylistLike("https://cdn.example/v/master.txt")
        )
    }

    @Test
    fun trackUnionAcrossResolveKeepsEverything() {
        val merged = p.mergeTrackPairs(
            resolved = listOf("English" to "https://x/en.vtt"),
            original = listOf(
                "English" to "https://x/en.vtt",
                "Hindi" to "https://x/hi.vtt",
                "English" to "https://x/en2.vtt"
            )
        )
        // Resolved first, original alternates kept,
        // exact duplicate once, same-language twin kept.
        assertEquals(
            listOf(
                "English" to "https://x/en.vtt",
                "Hindi" to "https://x/hi.vtt",
                "English" to "https://x/en2.vtt"
            ),
            merged
        )
        // Bare resolve inherits every original track.
        assertEquals(
            2,
            p.mergeTrackPairs(
                emptyList(),
                listOf(
                    "Japanese" to "https://x/ja.m3u8",
                    "English" to "https://x/en.m3u8"
                )
            ).size
        )
    }

    @Test
    fun walkRecordLineIsBoundedAndScrubbed() {
        val line = p.walkRecordLine(
            sourceName = "AniSnatch",
            serverLabel = "Server 1",
            host = "anisnatch.example",
            root = "anisnatch.example",
            family = "",
            serialKey = "host:anisnatch.example|src|" +
                "id:https://secret.example/?token=abc",
            event = "launch",
            budgetMs = 18_000L,
            elapsedMs = 0L,
            parallelCap = 3,
            perRootCap = 2,
            breakerWaitSeconds = 0L,
            healthRank = 1,
            outcome = "source-root distinct lane"
        )
        assertTrue(line.startsWith("AniSnatch | walk |"))
        assertTrue("serial=#" in line)
        assertTrue("caps=3/2" in line)
        assertFalse("token=abc" in line)
        assertFalse("secret.example" in line)
    }

    @Test
    fun bridgeWiringSourceTraced() {
        val roots = listOf(
            File("app/src/main/java"),
            File("src/main/java")
        )
        val root = roots.firstOrNull { it.exists() }
            ?: roots[0]
        val bridge = File(
            root, "com/xanyme/app/data/ExtensionBridge.kt"
        ).readText()
        // Outer videos out of the abandon cap.
        assertTrue("countInCap = false" in bridge)
        // Pending rows published live during loading.
        assertTrue("pendingServersFlow" in bridge)
        assertTrue("publishPendingServers" in bridge)
        // First success stops launching.
        assertTrue(
            "First success stops launching" in bridge
        )
        // Hedge knows source-root candidates.
        assertTrue("sourceRootIndices" in bridge)
        // Resolve share from candidate-remaining only;
        // no walk-deadline borrowing anywhere.
        assertTrue("candidateResolveShareMs" in bridge)
        assertFalse("resolveShareFromWalkMs" in bridge)
        assertFalse("walkDeadlineAtMs" in bridge)
        assertTrue("deadlineDeferred" in bridge)
        assertTrue("ManualPickResult" in bridge)
        // Incremental walk records.
        assertTrue("noteWalkEvent" in bridge)
        val logic = File(
            root,
            "com/xanyme/app/ui/screens/PlayerLogic.kt"
        ).readText()
        // Disguised playlist typing in the MediaItem.
        assertTrue("LinkKind.HLS" in logic)
    }
}
