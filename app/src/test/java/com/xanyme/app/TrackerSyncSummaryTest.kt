package com.xanyme.app

import com.xanyme.app.data.MalAuth
import com.xanyme.app.data.malSyncSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.21.0: sync summaries must never be a silent zero, and
 *  the MAL authorize URL is pinned character-level. */
class TrackerSyncSummaryTest {

    private fun summary(
        updated: Int = 0,
        added: Int = 0,
        pushed: Int = 0,
        agree: Int = 0,
        library: Int = 0,
        noMalId: Int = 0,
        unchecked: Int = 0,
        unmatched: Int = 0,
        historyOnly: Int = 0,
        malOnly: Int = 0,
        importFailed: Boolean = false,
        failed: Int = 0,
        rateLimited: Boolean = false
    ) = malSyncSummary(
        updated, added, pushed, agree, library, noMalId,
        unchecked, unmatched, historyOnly, malOnly,
        importFailed, failed, rateLimited
    )

    @Test
    fun alreadyMatching_saysSoWithCount() {
        assertEquals(
            "Last synced with MyAnimeList — everything already " +
                "matches MyAnimeList (12 shows checked)",
            summary(agree = 12, library = 12)
        )
    }

    @Test
    fun emptyLibrary_saysNothingToSend() {
        assertTrue(summary().contains("your library is empty"))
    }

    @Test
    fun changesAndSkips_allCounted() {
        val text = summary(
            updated = 3, added = 2, pushed = 5, library = 20,
            noMalId = 1, unmatched = 2, historyOnly = 4
        )
        assertTrue(text.contains("3 updated here, 2 added from MyAnimeList, 5 sent"))
        assertTrue(text.contains("1 show couldn't be matched"))
        assertTrue(text.contains("2 shows in your library aren't matched"))
        assertTrue(text.contains("4 shows you've watched aren't in your library"))
    }

    @Test
    fun unchecked_isNotCleanSuccessWording() {
        assertTrue(summary(unchecked = 7, library = 7).contains("couldn't be checked"))
    }

    @Test
    fun malAuthorizeUrl_exactParams() {
        val pending = MalAuth.PendingAuth("v".repeat(64), "state123")
        val url = MalAuth.authorizeUrl(pending)
        assertEquals(
            "https://myanimelist.net/v1/oauth2/authorize" +
                "?response_type=code" +
                "&client_id=39c371736b67ce8de48de93f3643011c" +
                "&redirect_uri=xanyme%3A%2F%2Foauth" +
                "&code_challenge=" + "v".repeat(64) +
                "&code_challenge_method=plain" +
                "&state=state123",
            url
        )
    }
}
