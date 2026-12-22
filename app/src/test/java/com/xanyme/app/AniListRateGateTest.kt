package com.xanyme.app

import com.xanyme.app.data.AniListRateGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Package C contracts: the shared AniList rate gate (§6) —
 * hard 30/min cap as >= 2.1 s spacing, headers lower-only,
 * 429 not-before. Driven by the gate's injectable fake clock:
 * the delay function advances the clock instead of sleeping.
 */
class AniListRateGateTest {

    private class FakeClock {
        var now = 0L
        val gate = AniListRateGate(
            nowMs = { now },
            delayMs = { ms -> now += ms }
        )
    }

    @Test
    fun spacing_firstAcquireImmediate_then2100Apart() = runBlocking {
        val clock = FakeClock()
        clock.gate.acquire()
        assertEquals(0L, clock.now)
        clock.gate.acquire()
        assertEquals(2_100L, clock.now)
        clock.gate.acquire()
        assertEquals(4_200L, clock.now)
    }

    @Test
    fun noteRateLimited_pushesNextAcquirePastRetryAfter() = runBlocking {
        val clock = FakeClock()
        clock.gate.acquire()
        clock.gate.noteRateLimited(retryAfterSec = 30, resetEpochSec = null)
        clock.gate.acquire()
        assertTrue("next acquire must wait out Retry-After, now=${clock.now}", clock.now >= 30_000L)
    }

    @Test
    fun noteRateLimited_fallsBackToResetThen60s() = runBlocking {
        val clock = FakeClock()
        clock.gate.acquire()
        clock.gate.noteRateLimited(retryAfterSec = null, resetEpochSec = 45)
        clock.gate.acquire()
        assertEquals(45_000L, clock.now)

        val clock2 = FakeClock()
        clock2.gate.acquire()
        clock2.gate.noteRateLimited(retryAfterSec = null, resetEpochSec = null)
        clock2.gate.acquire()
        assertEquals(60_000L, clock2.now)
    }

    @Test
    fun generousRemaining_doesNotShortenSpacing() = runBlocking {
        val clock = FakeClock()
        clock.gate.acquire()
        // Headers claim plenty of room (AniList's degraded-state
        // headers still say 90): the cap must NOT relax.
        clock.gate.noteResponse(remaining = 90, resetEpochSec = 60)
        clock.gate.acquire()
        assertEquals(2_100L, clock.now)
    }

    @Test
    fun priority_jumpsQueuedBackground_butKeepsSpacing() =
        runBlocking {
            var now = 0L
            val parked = mutableListOf<CompletableDeferred<Unit>>()
            val gate = AniListRateGate(
                nowMs = { now },
                delayMs = {
                    val d = CompletableDeferred<Unit>()
                    parked.add(d)
                    d.await()
                }
            )
            gate.acquire() // first start at t=0
            val order = mutableListOf<String>()
            val background = async {
                gate.acquire()
                order.add("background@$now")
            }
            yield() // background registers and parks
            val tap = async {
                gate.acquire(priority = true)
                order.add("tap@$now")
            }
            yield() // tap registers behind it, parks
            // Waking both before the spacing instant must
            // start NEITHER: priority never breaks spacing.
            now = 1_000L
            parked.forEach { it.complete(Unit) }
            parked.clear()
            repeat(10) { yield() }
            assertTrue(order.isEmpty())
            // At the legal instant the tap takes the slot
            // the background waiter was sleeping toward.
            now = 2_100L
            parked.forEach { it.complete(Unit) }
            parked.clear()
            repeat(10) { yield() }
            assertEquals(listOf("tap@2100"), order)
            // Background re-spaces a full interval behind.
            now = 4_200L
            parked.forEach { it.complete(Unit) }
            parked.clear()
            background.await()
            tap.await()
            assertEquals(
                listOf("tap@2100", "background@4200"),
                order
            )
        }

    @Test
    fun priority_stillWaitsOut429Pause() = runBlocking {
        val clock = FakeClock()
        clock.gate.acquire()
        clock.gate.noteRateLimited(
            retryAfterSec = 30, resetEpochSec = null
        )
        clock.gate.acquire(priority = true)
        assertTrue(
            "priority must wait out the 429 pause, now=${clock.now}",
            clock.now >= 30_000L
        )
    }

    @Test
    fun lowRemaining_pausesUntilReset() = runBlocking {
        val clock = FakeClock()
        clock.gate.acquire() // 1 issued in the window
        // Remaining (3) is within 5 of issued (1): pause to reset.
        clock.gate.noteResponse(remaining = 3, resetEpochSec = 50)
        clock.gate.acquire()
        assertEquals(50_000L, clock.now)
    }
}
