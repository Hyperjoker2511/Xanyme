package com.xanyme.app

import com.xanyme.app.data.AniListSync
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
        rateLimited: Boolean = false,
        removedOnMal: Int = 0,
        lookupFailed: Boolean = false
    ) = malSyncSummary(
        updated, added, pushed, agree, library, noMalId,
        unchecked, unmatched, historyOnly, malOnly,
        importFailed, failed, rateLimited, removedOnMal,
        lookupFailed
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
    fun errorsButEverythingMatched_couldntCheckClauseBothDirections() {
        // Resolve direction: GraphQL errors, partial data,
        // every show still matched (unchecked == 0).
        val resolve = summary(agree = 5, library = 5, lookupFailed = true)
        assertTrue(resolve.contains("everything already matches"))
        assertTrue(resolve.contains("couldn't check everything just now"))
        // Import direction: errors, no unmatched MAL shows.
        val import = summary(agree = 5, library = 5, importFailed = true)
        assertTrue(import.contains("couldn't check everything just now"))
        // Both at once: one clause, not a repeated pair.
        val both = summary(
            agree = 5, library = 5,
            lookupFailed = true, importFailed = true
        )
        assertEquals(1, both.split("couldn't check everything").size - 1)
        // Counted cases keep their counted clause only.
        val counted = summary(
            unchecked = 2, library = 5, lookupFailed = true
        )
        assertTrue(counted.contains("2 shows couldn't be checked"))
        assertTrue(!counted.contains("couldn't check everything"))
    }

    @Test
    fun removedOnMal_saidInSummary() {
        val text = summary(agree = 3, library = 5, removedOnMal = 2)
        assertTrue(text.contains("2 shows you removed on MyAnimeList were left as they are here"))
        val one = summary(agree = 1, library = 2, removedOnMal = 1)
        assertTrue(one.contains("1 show you removed on MyAnimeList was left as it is here"))
    }

    @Test
    fun aniListZero_allSynthetic_noSelfContradiction() {
        val text = AniListSync.buildSuccessSummary(
            System.currentTimeMillis(), 0, 0, 0, 0, 0, 0,
            unmatchedLocal = 4, matchedLocal = 0
        )
        assertTrue(text.contains("nothing changed"))
        assertTrue(text.contains("4 shows in your library aren't matched"))
        assertTrue(!text.contains("everything already matches"))
    }

    @Test
    fun aniListZero_emptyAndMatching_wording() {
        val empty = AniListSync.buildSuccessSummary(
            System.currentTimeMillis(), 0, 0, 0, 0, 0, 0,
            unmatchedLocal = 0, matchedLocal = 0
        )
        assertTrue(empty.contains("your library is empty"))
        val matching = AniListSync.buildSuccessSummary(
            System.currentTimeMillis(), 0, 0, 0, 0, 0, 0,
            unmatchedLocal = 1, matchedLocal = 9
        )
        assertTrue(matching.contains("everything already matches AniList"))
        assertTrue(matching.contains("1 show in your library isn't matched"))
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
