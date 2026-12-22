package com.xanyme.app

import com.xanyme.app.data.MalBaseline
import com.xanyme.app.data.absenceDeletionSane
import com.xanyme.app.data.isDeliberateDecrease
import com.xanyme.app.data.mergeField
import com.xanyme.app.data.pushableStatus
import com.xanyme.app.data.parseMalListPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * P0 sync safety: a MAL page that is partial or malformed
 * fails the whole pull (parse = null, nothing reconciles),
 * and absence-deletion passes a completeness sanity
 * threshold before it may clear anything.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MalSyncSafetyTest {

    private fun row(id: Int, status: String = "watching", progress: Int = 3) =
        """{"node":{"id":$id},"list_status":{"status":"$status",""" +
            """"num_episodes_watched":$progress,"is_rewatching":false,""" +
            """"updated_at":"2026-12-17T10:00:00+00:00"}}"""

    @Test
    fun validPage_parsesEntriesAndNext() {
        val page = parseMalListPage(
            """{"data":[${row(1)},${row(2, "completed", 12)}],""" +
                """"paging":{"next":"https://api.myanimelist.net/v2/users/@me/animelist?offset=2"}}""",
            pageLimit = 1000
        )
        assertNotNull(page)
        assertEquals(setOf(1, 2), page!!.entries.keys)
        assertEquals("WATCHING", page.entries[1]?.localStatus)
        assertEquals("COMPLETED", page.entries[2]?.localStatus)
        assertTrue(page.nextUrl!!.startsWith("https://api.myanimelist.net/"))
    }

    @Test
    fun validLastPage_noPaging_isComplete() {
        val page = parseMalListPage("""{"data":[${row(1)}]}""", pageLimit = 1000)
        assertNotNull(page)
        assertNull(page!!.nextUrl)
        val empty = parseMalListPage("""{"data":[],"paging":{}}""", pageLimit = 1000)
        assertNotNull(empty)
        assertTrue(empty!!.entries.isEmpty())
    }

    @Test
    fun malformedPages_failWholePull() {
        val bad = listOf(
            "not json",
            """{}""", // no data array: never an empty list
            """{"data":{}}""",
            """{"data":[null]}""",
            """{"data":[{"list_status":{"status":"watching","num_episodes_watched":1}}]}""",
            """{"data":[{"node":{"id":"1"},"list_status":{"status":"watching","num_episodes_watched":1}}]}""",
            """{"data":[{"node":{"id":0},"list_status":{"status":"watching","num_episodes_watched":1}}]}""",
            """{"data":[{"node":{"id":1}}]}""", // no list_status
            """{"data":[{"node":{"id":1},"list_status":{"num_episodes_watched":1}}]}""",
            """{"data":[{"node":{"id":1},"list_status":{"status":"bogus","num_episodes_watched":1}}]}""",
            """{"data":[{"node":{"id":1},"list_status":{"status":"watching"}}]}""",
            """{"data":[{"node":{"id":1},"list_status":{"status":"watching","num_episodes_watched":-1}}]}""",
            """{"data":[${row(1)},${row(1)}]}""", // duplicate id
            """{"data":[${row(1)}],"paging":"next"}""",
            """{"data":[${row(1)}],"paging":{"next":""}}""",
            """{"data":[${row(1)}],"paging":{"next":42}}""",
            // The bearer token rides the next URL: never off-host.
            """{"data":[${row(1)}],"paging":{"next":"https://example.com/steal"}}""",
            """{"data":[${row(1)}],"paging":{"next":"http://api.myanimelist.net/v2/x"}}"""
        )
        for (body in bad) {
            assertNull("must fail: $body", parseMalListPage(body, pageLimit = 1000))
        }
    }

    @Test
    fun fullPageWithoutNext_isPartialAndFails() {
        val body = """{"data":[${row(1)},${row(2)}]}"""
        assertNull(parseMalListPage(body, pageLimit = 2))
        val continued = """{"data":[${row(1)},${row(2)}],""" +
            """"paging":{"next":"https://api.myanimelist.net/v2/users/@me/animelist?offset=2"}}"""
        assertNotNull(parseMalListPage(continued, pageLimit = 2))
    }

    @Test
    fun threeWayMerge_deliberateDecreaseWins_remoteUnchanged() {
        // Untick all: baseline 12, local 0, remote still 12.
        val merged = mergeField(
            baseline = 12, local = 0, remote = 12,
            localStampMs = 2_000L, remoteStampMs = 1_000L,
            localDirty = true
        )
        assertEquals(0, merged.value)
        assertFalse(merged.conflict)
        assertTrue(isDeliberateDecrease(12, 0))
        assertFalse(isDeliberateDecrease(12, 12))
        assertFalse(isDeliberateDecrease(null, 0))
    }

    @Test
    fun threeWayMerge_remoteDecreaseLands_localUnchanged() {
        val merged = mergeField(
            baseline = 12, local = 12, remote = 4,
            localStampMs = 1_000L, remoteStampMs = 2_000L,
            localDirty = false
        )
        assertEquals(4, merged.value)
        assertFalse(merged.conflict)
    }

    @Test
    fun threeWayMerge_bothChanged_newerWins_neverMax() {
        val remoteNewer = mergeField(
            baseline = 3, local = 8, remote = 5,
            localStampMs = 1_000L, remoteStampMs = 2_000L,
            localDirty = true
        )
        assertEquals(5, remoteNewer.value)
        assertTrue(remoteNewer.conflict)
        val localNewer = mergeField(
            baseline = 12, local = 0, remote = 13,
            localStampMs = 3_000L, remoteStampMs = 2_000L,
            localDirty = true
        )
        assertEquals(0, localNewer.value)
        assertTrue(localNewer.conflict)
    }

    @Test
    fun threeWayMerge_noBaseline_dirtyLocalWinsUnstampedRemote() {
        // MAL updated_at absent (0 = unknown, never invented):
        // a dirty deliberate edit wins; a clean local row
        // takes the remote.
        assertEquals(
            0,
            mergeField(
                baseline = null, local = 0, remote = 12,
                localStampMs = 2_000L, remoteStampMs = 0L,
                localDirty = true
            ).value
        )
        assertEquals(
            12,
            mergeField(
                baseline = null, local = 0, remote = 12,
                localStampMs = 2_000L, remoteStampMs = 0L,
                localDirty = false
            ).value
        )
    }

    @Test
    fun pushableStatus_completedOnlyAgainstVerifiedTotal() {
        assertEquals("WATCHING", pushableStatus("COMPLETED", 21, null))
        assertEquals("WATCHING", pushableStatus("COMPLETED", 21, 0))
        assertEquals("WATCHING", pushableStatus("COMPLETED", 21, 24))
        assertEquals("WATCHING", pushableStatus("COMPLETED", 24, 21))
        assertEquals("COMPLETED", pushableStatus("COMPLETED", 21, 21))
        assertEquals("WATCHING", pushableStatus("WATCHING", 21, null))
        assertEquals("REPEATING", pushableStatus("REPEATING", 3, 12))
    }

    @Test
    fun malBaseline_roundTrips_andLegacyFormParses() {
        val baseline = MalBaseline("WATCHING", 5, 1_700_000_000_000L, 12)
        assertEquals(baseline, MalBaseline.parse(baseline.format()))
        val legacy = MalBaseline.parse("COMPLETED:24")
        assertEquals("COMPLETED", legacy?.status)
        assertEquals(24, legacy?.progress)
        assertEquals(0L, legacy?.stampMs)
        assertNull(legacy?.totalEpisodes)
        assertNull(MalBaseline.parse("garbage"))
        assertNull(MalBaseline.parse(null))
        assertNull(MalBaseline.parse("WATCHING:-1"))
    }

    @Test
    fun validPage_parsesNumEpisodesTotal() {
        val body = """{"data":[{"node":{"id":7,"num_episodes":24},""" +
            """"list_status":{"status":"watching","num_episodes_watched":21,""" +
            """"is_rewatching":false,"updated_at":"2026-12-17T10:00:00+00:00"}}]}"""
        val page = parseMalListPage(body, pageLimit = 1000)
        assertEquals(24, page?.entries?.get(7)?.totalEpisodes)
        val unknown = parseMalListPage(
            body.replace("24", "0"), pageLimit = 1000
        )
        assertNull(unknown?.entries?.get(7)?.totalEpisodes)
    }

    @Test
    fun absenceSanity_smallRemovalsApply_massAbsenceBlocked() {
        assertFalse(absenceDeletionSane(baselinedCount = 100, absentCount = 0))
        assertTrue(absenceDeletionSane(baselinedCount = 2, absentCount = 1))
        assertTrue(absenceDeletionSane(baselinedCount = 100, absentCount = 10))
        assertTrue(absenceDeletionSane(baselinedCount = 100, absentCount = 25))
        assertFalse(absenceDeletionSane(baselinedCount = 100, absentCount = 26))
        assertFalse(absenceDeletionSane(baselinedCount = 20, absentCount = 20))
        assertFalse(absenceDeletionSane(baselinedCount = 0, absentCount = 5))
    }
}
