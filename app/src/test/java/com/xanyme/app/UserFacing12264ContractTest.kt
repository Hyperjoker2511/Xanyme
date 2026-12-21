package com.xanyme.app

import com.xanyme.app.data.LearnedCapturePhase
import com.xanyme.app.data.LearnedLeg
import com.xanyme.app.data.learnedGuidedStep
import com.xanyme.app.data.learnedLegPills
import com.xanyme.app.data.learnedLegTiers
import com.xanyme.app.data.learnedPostLegLines
import com.xanyme.app.data.learnedStatusLabel
import com.xanyme.app.data.learnedTierVerdict
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.22.64 user words: no testing/debug telling
 *  on the verdict road; plain ready/help words. */
class UserFacing12264ContractTest {

    private fun legs(vararg proven: String) =
        listOf(
            "catalog", "search", "details",
            "episodes", "servers", "stream",
            "subtitles"
        ).associateWith {
            if (it in proven) {
                LearnedLeg.PROVEN.name
            } else {
                LearnedLeg.NOT_PROVEN.name
            }
        }

    @Test
    fun verdictAndPillsPlain() {
        val assisted = legs()
        val tiers = learnedLegTiers(
            assisted, "ANILIST",
            setOf("catalog"), true
        )
        val verdict = learnedTierVerdict(
            assisted, tiers, "ANILIST", "Anistream"
        )
        assertTrue(verdict.contains("plays with help"))
        listOf("proved", "legs", "assisted", "portal")
            .forEach {
                assertFalse(
                    verdict.lowercase().contains(it)
                )
            }
        val pills = learnedLegPills(assisted, tiers)
            .joinToString(" ") { it.label }
        assertTrue(pills.contains("Catalogue · AniList"))
        assertTrue(pills.contains("Stream · With help"))
        assertFalse(pills.contains("Assisted"))
        assertFalse(pills.contains("Native"))
    }

    @Test
    fun labelsPlain() {
        assertTrue(
            learnedStatusLabel(legs(), "", true) ==
                "Plays with help"
        )
        assertTrue(
            learnedStatusLabel(legs()) ==
                "Not ready to play yet"
        )
        val guided = learnedGuidedStep(
            setOf(LearnedCapturePhase.EPISODE),
            LearnedCapturePhase.EPISODE
        )
        assertFalse(guided.contains("Step"))
        val post = learnedPostLegLines(
            listOf("catalog api.example/x")
        ).joinToString(" ")
        assertFalse(post.contains("POST"))
        assertFalse(post.contains("learner"))
    }
}
