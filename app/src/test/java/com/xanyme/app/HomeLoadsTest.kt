package com.xanyme.app

import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.ui.screens.HomeLoads
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.17.1 (Defects 2 + 3) — the staged Home load, pinned as
 * pure behaviour. 1.17.0 fired every AniList row query in one
 * coroutineScope and published all rows in a single burst when
 * the slowest query landed: the slow load the owner reported,
 * and the post-load memory peak behind the crash. These tests
 * pin the replacement's contract:
 *
 *  - deferred rows NEVER start before the primaries settle
 *    (the all-at-once regression),
 *  - deferred rows run strictly one at a time, in queue order,
 *  - each row publishes the moment IT lands,
 *  - a throwing row — primary or deferred — publishes empty
 *    and never stops the queue (row-failure isolation),
 *  - the pending set starts full and drains per row,
 *  - the return value is true only when every primary is
 *    empty (the screen's error condition).
 */
class HomeLoadsTest {

    private fun media(id: Int) = Media(
        id = id,
        title = MediaTitle(english = "Show $id"),
        coverImage = CoverImage(large = "fake://cover$id")
    )

    @Test
    fun `deferred rows never start before the primaries settle`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val primariesStarted = CompletableDeferred<Unit>()
        var startedCount = 0
        val deferredStarted = mutableListOf<String>()
        var settledFired = false
        var settledValue: Boolean? = null

        val primaries = List(3) { i ->
            suspend {
                startedCount++
                if (startedCount == 3) primariesStarted.complete(Unit)
                if (i == 1) gate.await()
                listOf(media(i))
            }
        }
        val deferred = listOf(
            "a" to suspend { deferredStarted += "a"; listOf(media(10)) },
            "b" to suspend { deferredStarted += "b"; listOf(media(11)) }
        )

        val job = async {
            HomeLoads.runStaged(
                primaries = primaries,
                deferred = deferred,
                onPrimary = { _, _ -> },
                onDeferred = { _, _ -> },
                onPending = { },
                onPrimariesSettled = { settledFired = true; settledValue = it }
            )
        }
        // All three primaries are in flight; primary 1 is held
        // at the gate. Nothing deferred may have started, and
        // the settled callback may not have fired.
        withTimeout(5_000) { primariesStarted.await() }
        assertTrue(deferredStarted.isEmpty())
        assertFalse(settledFired)

        gate.complete(Unit)
        val allEmpty = withTimeout(5_000) { job.await() }
        assertFalse(allEmpty)
        assertTrue(settledFired)
        assertEquals(false, settledValue)
        assertEquals(listOf("a", "b"), deferredStarted)
    }

    @Test
    fun `deferred rows run strictly one at a time in queue order`() = runBlocking {
        var inFlight = 0
        var maxInFlight = 0
        val completionOrder = mutableListOf<String>()
        val deferred = (0 until 5).map { i ->
            "row$i" to suspend {
                inFlight++
                maxInFlight = maxOf(maxInFlight, inFlight)
                kotlinx.coroutines.yield()
                inFlight--
                completionOrder += "row$i"
                listOf(media(i))
            }
        }
        HomeLoads.runStaged(
            primaries = listOf(suspend { listOf(media(99)) }),
            deferred = deferred,
            onPrimary = { _, _ -> },
            onDeferred = { _, _ -> },
            onPending = { },
            onPrimariesSettled = { }
        )
        assertEquals(1, maxInFlight)
        assertEquals((0 until 5).map { "row$it" }, completionOrder)
    }

    @Test
    fun `rows publish as they land and the pending set drains per row`() = runBlocking {
        val publishedPrimaries = mutableListOf<Int>()
        val publishedDeferred = mutableListOf<String>()
        val pendingSnapshots = mutableListOf<Set<String>>()
        HomeLoads.runStaged(
            primaries = listOf(
                suspend { listOf(media(1)) },
                suspend { listOf(media(2)) }
            ),
            deferred = listOf(
                "x" to suspend { listOf(media(3)) },
                "y" to suspend { listOf(media(4)) }
            ),
            onPrimary = { index, _ -> publishedPrimaries += index },
            onDeferred = { key, _ -> publishedDeferred += key },
            onPending = { pendingSnapshots += it },
            onPrimariesSettled = { }
        )
        assertEquals(setOf(0, 1), publishedPrimaries.toSet())
        assertEquals(listOf("x", "y"), publishedDeferred)
        // First snapshot: the full pending set. Last: drained.
        assertEquals(setOf("x", "y"), pendingSnapshots.first())
        assertEquals(emptySet<String>(), pendingSnapshots.last())
        // One snapshot per drain step, in order.
        assertEquals(
            listOf(setOf("x", "y"), setOf("y"), emptySet<String>()),
            pendingSnapshots
        )
    }

    @Test
    fun `a throwing row fails honestly and never stops the queue`() = runBlocking {
        val published = mutableMapOf<String, List<Media>>()
        val failed = mutableListOf<String>()
        var primaryOne: List<Media>? = null
        val allEmpty = HomeLoads.runStaged(
            primaries = listOf(
                suspend { throw RuntimeException("primary boom") },
                suspend { listOf(media(7)) }
            ),
            deferred = listOf(
                "bad" to suspend { throw RuntimeException("deferred boom") },
                "good" to suspend { listOf(media(8)) }
            ),
            onPrimary = { index, items -> if (index == 1) primaryOne = items },
            onDeferred = { key, items -> published[key] = items },
            onPending = { },
            onPrimariesSettled = { },
            onDeferredFailed = { failed += it }
        )
        // The healthy primary still published; the throwing
        // deferred FAILED (not published empty); queue continued.
        assertEquals(listOf(media(7)), primaryOne)
        assertEquals(listOf("bad"), failed)
        assertFalse(published.containsKey("bad"))
        assertEquals(listOf(media(8)), published["good"])
        assertFalse(allEmpty)
    }

    @Test
    fun `all primaries empty is the error condition`() = runBlocking {
        var settledValue: Boolean? = null
        val allEmpty = HomeLoads.runStaged(
            primaries = listOf(
                suspend { emptyList() },
                suspend { throw RuntimeException("boom") }
            ),
            deferred = listOf("x" to suspend { listOf(media(1)) }),
            onPrimary = { _, _ -> },
            onDeferred = { _, _ -> },
            onPending = { },
            onPrimariesSettled = { settledValue = it }
        )
        assertTrue(allEmpty)
        assertEquals(true, settledValue)
    }

    @Test
    fun `deferred row keys cover upcoming recommend and every genre in order`() {
        val keys = HomeLoads.deferredRowKeys()
        assertTrue(HomeLoads.KEY_UPCOMING in keys)
        assertTrue(HomeLoads.KEY_RECOMMEND in keys)
        assertEquals("genre:Action", HomeLoads.genreRowKey("Action"))
        // upcoming + recommend + one per HOME_GENRES entry.
        assertEquals(2 + com.xanyme.app.ui.screens.HOME_GENRES.size, keys.size)
        for (genre in com.xanyme.app.ui.screens.HOME_GENRES) {
            assertTrue(genre in keys.map { it.removePrefix("genre:") } || HomeLoads.genreRowKey(genre) in keys)
        }
    }

    @Test
    fun `empty row publishes empty, null row fails, budget bounds total`() = runBlocking {
        val published = mutableMapOf<String, List<Media>>()
        val failed = mutableListOf<String>()
        HomeLoads.runStaged(
            primaries = listOf(suspend { listOf(media(1)) }),
            deferred = listOf(
                "empty" to suspend { emptyList<Media>() },
                "null" to suspend { null }
            ),
            onPrimary = { _, _ -> },
            onDeferred = { key, items -> published[key] = items },
            onPending = { },
            onPrimariesSettled = { },
            onDeferredFailed = { failed += it }
        )
        assertEquals(emptyList<Media>(), published["empty"])
        assertEquals(listOf("null"), failed)

        // Budget exhausted: later rows fail without launching.
        var launched = false
        val failed2 = mutableListOf<String>()
        HomeLoads.runStaged(
            primaries = listOf(suspend { listOf(media(1)) }),
            deferred = listOf(
                "late" to suspend { launched = true; listOf(media(2)) }
            ),
            onPrimary = { _, _ -> },
            onDeferred = { _, _ -> },
            onPending = { },
            onPrimariesSettled = { },
            onDeferredFailed = { failed2 += it },
            budgetMs = 0L
        )
        // Primaries still ran (1ms floor); deferred budget
        // was spent, so it failed unlaunched.
        assertEquals(listOf("late"), failed2)
        assertFalse(launched)
    }
}
