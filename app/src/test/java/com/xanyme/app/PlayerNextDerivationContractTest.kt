package com.xanyme.app

import com.xanyme.app.ui.screens.hasNextEpisode
import com.xanyme.app.ui.screens.nextEpisodeInList
import eu.kanade.tachiyomi.animesource.model.SEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The 1.5.0 Next-episode derivation contracts. Before this
 * patch, NOTHING pinned how either road decides a next episode
 * exists — the audit found Next wired in the dex but
 * unsurfaced in the UI, and a derivation break would have been
 * just as invisible. Both roads now route through the two pure
 * functions these tests pin (the AniList road's total-count
 * rule and the source road's list rule), and the player's
 * centre cluster composes its labelled Next exactly when the
 * road's onNext is non-null.
 */
@RunWith(RobolectricTestRunner::class)
class PlayerNextDerivationContractTest {

    // ---- AniList road: episode < total, unknown total shows Next ----

    @Test
    fun anilistRoad_nextBelowTotal() {
        assertTrue(hasNextEpisode(episode = 1, totalEpisodes = 12))
        assertTrue(hasNextEpisode(episode = 11, totalEpisodes = 12))
    }

    @Test
    fun anilistRoad_noNextAtOrPastTotal() {
        assertFalse(hasNextEpisode(episode = 12, totalEpisodes = 12))
        assertFalse(hasNextEpisode(episode = 13, totalEpisodes = 12))
    }

    @Test
    fun anilistRoad_unknownTotalNeverHidesNext() {
        assertTrue(hasNextEpisode(episode = 1, totalEpisodes = null))
        assertTrue(hasNextEpisode(episode = 999, totalEpisodes = null))
    }

    // ---- Source road: the next entry in the source's own list ----

    private fun ep(number: Float): SEpisode = SEpisode.create().apply {
        episode_number = number
        name = "Episode $number"
        url = "/ep-$number"
    }

    @Test
    fun sourceRoad_nextIsTheFollowingEntry() {
        val episodes = listOf(ep(1f), ep(2f), ep(3f))
        assertEquals(2f, nextEpisodeInList(episodes, current = 1)?.episode_number)
        assertEquals(3f, nextEpisodeInList(episodes, current = 2)?.episode_number)
    }

    @Test
    fun sourceRoad_lastEpisodeHasNoNext() {
        val episodes = listOf(ep(1f), ep(2f), ep(3f))
        assertNull(nextEpisodeInList(episodes, current = 3))
    }

    @Test
    fun sourceRoad_episodeNotInListHasNoNext() {
        val episodes = listOf(ep(1f), ep(2f), ep(3f))
        assertNull(nextEpisodeInList(episodes, current = 7))
        assertNull(nextEpisodeInList(emptyList(), current = 1))
    }

    @Test
    fun sourceRoad_fractionalSpecialsKeepListOrder() {
        // A 7.5 special between 7 and 8: the derivation follows
        // the list, exactly as the shipped index arithmetic did.
        val episodes = listOf(ep(7f), ep(7.5f), ep(8f))
        assertEquals(7.5f, nextEpisodeInList(episodes, current = 7)?.episode_number)
    }
}
