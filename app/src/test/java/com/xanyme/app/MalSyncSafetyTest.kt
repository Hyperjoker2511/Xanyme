package com.xanyme.app

import com.xanyme.app.data.absenceDeletionSane
import com.xanyme.app.data.parseMalListPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P0 sync safety: a MAL page that is partial or malformed
 * fails the whole pull (parse = null, nothing reconciles),
 * and absence-deletion passes a completeness sanity
 * threshold before it may clear anything.
 */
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
