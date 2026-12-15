package com.xanyme.app

import com.xanyme.app.data.malPullStatus
import com.xanyme.app.data.mapMalStatusToLocal
import com.xanyme.app.ui.screens.libraryQuickPlay
import com.xanyme.app.ui.screens.settingsSearchMatches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.22.5 doubt-review guards: library quick-play clamping,
 * settings multi-word/synonym search, and MAL rewatching
 * preservation. NOT run in the slim [skip-tests] CI gate.
 */
class Regression1225ContractTest {

    @Test
    fun quickPlayClampsToAiredAndTotal() {
        assertEquals(
            6,
            libraryQuickPlay("WATCHING", 5, totalEpisodes = 12, airedEpisodes = 8).episode
        )
        // Caught up with airing: no unaired launch.
        val caughtUp =
            libraryQuickPlay("WATCHING", 8, totalEpisodes = 12, airedEpisodes = 8)
        assertNull(caughtUp.episode)
        assertTrue(caughtUp.label.contains("caught up"))
        // Watched past the known total (bad data): still no
        // episode beyond the cap.
        assertNull(
            libraryQuickPlay("WATCHING", 13, totalEpisodes = 12, airedEpisodes = 12).episode
        )
    }

    @Test
    fun quickPlayCompletedReplaysEpisodeOneWithMatchingLabel() {
        val done =
            libraryQuickPlay("COMPLETED", 12, totalEpisodes = 12, airedEpisodes = 12)
        assertEquals(1, done.episode)
        assertEquals("Play episode 1 again", done.label)
    }

    @Test
    fun quickPlayUnairedIsPlain() {
        val unaired =
            libraryQuickPlay("PLANNING", 0, totalEpisodes = 12, airedEpisodes = 0)
        assertNull(unaired.episode)
        assertTrue(unaired.plainNote!!.contains("aired yet"))
    }

    @Test
    fun quickPlayUnknownCapsStillPlaysNext() {
        assertEquals(
            3,
            libraryQuickPlay("WATCHING", 2, totalEpisodes = null, airedEpisodes = null).episode
        )
    }

    @Test
    fun settingsSearchMultiWordAnyOrderAndSynonyms() {
        assertTrue(settingsSearchMatches("skip opening", "auto-skip openings intro skip"))
        assertTrue(settingsSearchMatches("auto skip", "auto-skip endings outro skip"))
        assertTrue(settingsSearchMatches("intro", "auto-skip openings intro skip"))
        assertTrue(settingsSearchMatches("color", "accent colour color theme"))
        assertTrue(settingsSearchMatches("login mal", "myanimelist mal account sync sign in"))
        assertTrue(settingsSearchMatches("", "anything"))
        assertFalse(settingsSearchMatches("skip colour", "auto-skip openings intro skip"))
        assertFalse(settingsSearchMatches("zzzz", "accent colour color theme"))
    }

    @Test
    fun malPullNeverFlattensRepeating() {
        assertEquals("REPEATING", malPullStatus("REPEATING", "WATCHING"))
        assertEquals("COMPLETED", malPullStatus("REPEATING", "COMPLETED"))
        assertEquals("WATCHING", malPullStatus("WATCHING", "WATCHING"))
        assertEquals("REPEATING", mapMalStatusToLocal("watching", isRewatching = true))
        assertEquals("WATCHING", mapMalStatusToLocal("watching", isRewatching = false))
    }
}
