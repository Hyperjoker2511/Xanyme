package com.xanyme.app

import com.xanyme.app.data.AniListRateGate
import com.xanyme.app.data.seanimePosterArtMerge
import com.xanyme.app.data.seanimePosterBatchQuery
import com.xanyme.app.data.seanimePosterCacheable
import com.xanyme.app.data.seanimePosterExactMatch
import com.xanyme.app.data.seanimePosterMatch
import com.xanyme.app.data.seanimePosterSearchTitle
import com.xanyme.app.data.seanimeTitleNorm
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Seanime posters basic fix (1.22.54 patch 2):
 * Page(perPage: 10) aliases never 404 a chunk,
 * exact-match vs up to ten candidates with
 * identical (Sub)/(Dub)-stripping normalisation,
 * never loose containment, cache only answered
 * aliases, observable art map, and a rate-gate
 * peek so the first-screen budget is not eaten
 * by waiting. Pure JVM; device proof still owed.
 */
class SeanimePosterContractTest {

    @Test
    fun batchQueryIsPageAliasesNeverMedia() {
        val q = seanimePosterBatchQuery(24)
        for (i in 0 until 24) {
            assertTrue(
                q.contains(
                    "a$i: Page(page: 1, perPage: 10)"
                )
            )
            assertTrue(
                q.contains("media(search: \$s$i")
            )
        }
        assertFalse(q.contains("a24:"))
        // The 404 shape is gone entirely.
        assertFalse(q.contains(": Media(search:"))
        assertTrue(q.contains("sort: SEARCH_MATCH"))
        // Count clamps to the alias budget.
        assertFalse(
            seanimePosterBatchQuery(99).contains("a25:")
        )
        assertTrue(
            seanimePosterBatchQuery(0).contains("a0:")
        )
    }

    @Test
    fun sideTagsStripIdenticallyBothSides() {
        assertEquals(
            "demon slayer",
            seanimeTitleNorm("Demon Slayer (Dub)")
        )
        assertEquals(
            seanimeTitleNorm("Demon Slayer"),
            seanimeTitleNorm("Demon Slayer [Hard Sub]")
        )
        assertEquals(
            seanimeTitleNorm("Foo (Sub)"),
            seanimeTitleNorm("Foo (Dub)")
        )
        // A candidate carrying the tag matches a
        // plain result, and the reverse.
        assertEquals(
            "https://cdn.example/f.jpg",
            seanimePosterMatch(
                "Foo",
                listOf(
                    listOf("Foo (Dub)") to
                        "https://cdn.example/f.jpg"
                )
            )
        )
        // The word inside a real title stays.
        assertEquals(
            "dub city",
            seanimeTitleNorm("Dub City")
        )
        // Native-script titles keep their letters
        // (a blank norm would skip the lookup).
        assertTrue(
            seanimeTitleNorm("葬送のフリーレン (Dub)")
                .isNotBlank()
        )
        assertEquals(
            seanimeTitleNorm("葬送のフリーレン"),
            seanimeTitleNorm("葬送のフリーレン (Sub)")
        )
        // Search word: tag gone, show words kept.
        assertEquals(
            "Demon Slayer: Kimetsu no Yaiba",
            seanimePosterSearchTitle(
                "Demon Slayer: Kimetsu no Yaiba (Sub)"
            )
        )
    }

    @Test
    fun exactMatchAmongTenNeverContainment() {
        val candidates = listOf(
            listOf("Demon Slayer") to
                "https://cdn.example/s1.jpg",
            listOf(
                "Demon Slayer: Entertainment District Arc"
            ) to "https://cdn.example/s2.jpg",
            listOf("Demon Slayer: Swordsmith Village Arc")
                to "https://cdn.example/s3.jpg"
        )
        // Correct season is not AniList's first hit.
        assertEquals(
            "https://cdn.example/s3.jpg",
            seanimePosterExactMatch(
                "Demon Slayer: Swordsmith Village Arc (Dub)",
                candidates
            )
        )
        // Containment in either direction: no art.
        assertNull(
            seanimePosterExactMatch(
                "Demon Slayer The Movie",
                candidates
            )
        )
        assertNull(
            seanimePosterExactMatch(
                "Demon",
                candidates
            )
        )
        // A sixth candidate is inside the widened
        // contract (Patch 3); an eleventh is not.
        val six = (1..5).map {
            listOf("Other $it") to
                "https://cdn.example/o$it.jpg"
        } + listOf(
            listOf("Wanted") to
                "https://cdn.example/w.jpg"
        )
        assertEquals(
            "https://cdn.example/w.jpg",
            seanimePosterExactMatch("Wanted", six)
        )
        val eleven = (1..10).map {
            listOf("Other $it") to
                "https://cdn.example/o$it.jpg"
        } + listOf(
            listOf("Wanted") to
                "https://cdn.example/w.jpg"
        )
        assertNull(
            seanimePosterExactMatch("Wanted", eleven)
        )
        // Blank cover never wins over a later exact.
        assertEquals(
            "https://cdn.example/w.jpg",
            seanimePosterExactMatch(
                "Wanted",
                listOf(
                    listOf("Wanted") to "",
                    listOf("Wanted") to
                        "https://cdn.example/w.jpg"
                )
            )
        )
    }

    @Test
    fun cacheOnlyAnsweredAliases() {
        // Rejected/errored alias: unknown, no cache.
        assertFalse(seanimePosterCacheable(null))
        // Answered empty / answered no-exact: cache.
        assertTrue(
            seanimePosterCacheable(emptyList())
        )
        assertTrue(
            seanimePosterCacheable(
                listOf(
                    listOf("Other") to
                        "https://cdn.example/o.jpg"
                )
            )
        )
    }

    @Test
    fun artMergePublishesNewBoundedMap() {
        val start = mapOf("foo" to "https://cdn.example/f.jpg")
        val merged = seanimePosterArtMerge(
            start,
            mapOf(
                "Bar (Dub)" to "https://cdn.example/b.jpg",
                "Blank" to "",
                "  " to "https://cdn.example/x.jpg"
            )
        )
        // New instance: collectors always see it.
        assertNotSame(start, merged)
        assertEquals(
            "https://cdn.example/b.jpg", merged["bar"]
        )
        assertEquals(
            "https://cdn.example/f.jpg", merged["foo"]
        )
        assertFalse(merged.containsKey("blank"))
        // Nothing usable: same instance, no emission.
        assertSame(
            merged,
            seanimePosterArtMerge(
                merged, mapOf("Blank" to "")
            )
        )
        // Bounded: oldest drops past the cap.
        var big: Map<String, String> = emptyMap()
        for (i in 0 until 520) {
            big = seanimePosterArtMerge(
                big,
                mapOf("Show $i" to "https://cdn.example/$i.jpg")
            )
        }
        assertEquals(512, big.size)
        assertFalse(big.containsKey("show 0"))
        assertTrue(big.containsKey("show 519"))
    }

    @Test
    fun gatePeekSeesSpacingAndPause() = runBlocking {
        var now = 0L
        val gate = AniListRateGate(
            nowMs = { now },
            delayMs = { ms -> now += ms }
        )
        assertEquals(0L, gate.peekWaitMs())
        gate.acquire()
        // Next start is a spacing away: a caller
        // with a smaller budget defers instead of
        // queueing and timing out inside the gate.
        assertEquals(2_100L, gate.peekWaitMs())
        now += 2_100L
        assertEquals(0L, gate.peekWaitMs())
        gate.noteRateLimited(
            retryAfterSec = 30, resetEpochSec = null
        )
        assertEquals(30_000L, gate.peekWaitMs())
    }

    @Test
    fun gatePeekSeesWaiterAndCancelClearsIt() =
        runBlocking {
            var now = 0L
            val hold = CompletableDeferred<Unit>()
            val gate = AniListRateGate(
                nowMs = { now },
                delayMs = { hold.await() }
            )
            gate.acquire()
            val waiter = async {
                runCatching { gate.acquire() }
            }
            yield()
            // Waiter starts at 2_100; a newcomer
            // queues a spacing behind it.
            assertEquals(4_200L, gate.peekWaitMs())
            waiter.cancel()
            yield()
            // No phantom queue after cancellation.
            assertEquals(2_100L, gate.peekWaitMs())
            hold.complete(Unit)
            waiter.join()
            Unit
        }
}
