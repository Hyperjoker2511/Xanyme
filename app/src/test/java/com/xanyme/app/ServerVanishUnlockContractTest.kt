package com.xanyme.app

import com.xanyme.app.data.SourceDomain
import com.xanyme.app.data.StreamEngine
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.UnlockHostMarker
import com.xanyme.app.data.UnlockReplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Server-vanish + Unlock exact-page fixtures (1.23.10):
 * many servers, later extraction, failed retention
 * shape, restored budgets, serial hedging, and the
 * exact-page / no-homepage-pass Unlock road.
 */
class ServerVanishUnlockContractTest {

    @Test fun manyServersUnionOnlyGrows() {
        val first = (1..12).map { "server-$it" }
        val locked = StreamEngine.LockedQualitySection(first) { it }
        // Drain extracts 8 more, in two waves; a wave
        // that only re-states old rows shrinks nothing.
        val wave1 = (5..16).map { "server-$it" }
        locked.onLaterDiscovery(wave1, emptyMap())
        assertEquals(16, locked.rowCount)
        assertEquals(first, locked.current().take(12))
        locked.onLaterDiscovery(listOf("server-1"), emptyMap())
        assertEquals(16, locked.rowCount)
        val wave2 = (17..24).map { "server-$it" }
        locked.onLaterDiscovery(wave2, emptyMap())
        assertEquals(24, locked.rowCount)
        assertEquals(
            (1..24).map { "server-$it" }, locked.current()
        )
    }

    @Test fun pendingQueueUnionMerge() {
        val queue = StreamWalkPolicy.PendingQueue(
            listOf("a", "b", "c")
        )
        queue.addAll(listOf("b", "d", "e"))
        assertEquals(
            listOf("a", "b", "c", "d", "e"), queue.snapshot()
        )
        // A shorter later store removes nothing.
        queue.addAll(listOf("a"))
        assertEquals(5, queue.snapshot().size)
        assertEquals("a", queue.pop())
        queue.restoreFront("a")
        assertEquals("a", queue.snapshot().first())
    }

    @Test fun restoredProvenBudgets() {
        assertEquals(12_000L, StreamWalkPolicy.HOSTER_LIST_MS)
        assertEquals(18_000L, StreamEngine.FIRST_HOSTER_CAP_MS)
        assertEquals(15_000L, StreamEngine.LATER_HOSTER_CAP_MS)
        assertEquals(60_000L, StreamEngine.MANUAL_DEADLINE_MS)
        assertEquals(48_000L, StreamWalkPolicy.WALK_MANUAL_MS)
        assertEquals(60_000L, StreamWalkPolicy.DRAIN_TOTAL_MS)
        assertEquals(18_000L, StreamWalkPolicy.REMAINING_HOSTER_MS)
        assertEquals(18_000L, StreamWalkPolicy.MANUAL_PENDING_MS)
        assertTrue(
            StreamWalkPolicy.HOSTER_LIST_MS +
                StreamEngine.FIRST_HOSTER_CAP_MS +
                2 * StreamEngine.LATER_HOSTER_CAP_MS <=
                StreamEngine.MANUAL_DEADLINE_MS
        )
        assertTrue(
            StreamWalkPolicy.WALK_EXTENDED_MS <
                StreamWalkPolicy.BRIDGE_MANUAL_MS
        )
        assertTrue(
            StreamWalkPolicy.BRIDGE_MANUAL_MS <
                StreamWalkPolicy.PLAYER_VIDEO_ATTEMPT_MS
        )
    }

    @Test fun hedgingSerialByDefaultAnd429HardStop() {
        assertTrue(StreamEngine.SERIAL_FALLBACK_DEFAULT)
        assertFalse(
            StreamEngine.canHedge(
                StreamEngine.HedgeInput(
                    manual = true, concurrent = 1,
                    sameSide = true, independentHosts = true,
                    recent429 = false,
                    serialFallback =
                        StreamEngine.SERIAL_FALLBACK_DEFAULT
                )
            )
        )
        assertEquals(
            "cancel-hedge+breaker+stop",
            StreamEngine.hedgeAction(
                StreamEngine.HedgeEvent.RATE_LIMITED
            )
        )
    }

    @Test fun unlockExactPageNeverHomepage() {
        // POST GraphQL browse challenge records.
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
        // Exact API-host page opens, not the homepage.
        assertEquals(
            "https://graphql.example.net/graphql",
            UnlockHostMarker.catalogTarget(
                "https://graphql.example.net/graphql",
                "https://example.com/"
            )
        )
        assertTrue(
            UnlockHostMarker.isExactTargetUrl(
                "https://graphql.example.net/graphql"
            )
        )
        assertFalse(
            UnlockHostMarker.isExactTargetUrl(
                "https://example.com/"
            )
        )
        // Replay plan: exact page required; homepage
        // road alone never proves a pass.
        val exact = UnlockReplay.plan(
            exactTargetUrl =
                "https://api.example.com/servers?id=x&epNum=1",
            openedUrl = "https://api.example.com/servers?id=x&epNum=1",
            sessionDoor = false,
            looksSigned = { false }
        )
        assertTrue(exact.exact)
        assertTrue(exact.required)
        val home = UnlockReplay.plan(
            exactTargetUrl = null,
            openedUrl = "https://example.com/",
            sessionDoor = false,
            looksSigned = { false }
        )
        assertFalse(home.exact)
    }
}
