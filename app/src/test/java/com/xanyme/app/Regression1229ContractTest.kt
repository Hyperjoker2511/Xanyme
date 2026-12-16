package com.xanyme.app

import com.xanyme.app.ui.screens.nextUntriedLinkIndex
import com.xanyme.app.ui.screens.parseSubType
import com.xanyme.app.ui.screens.subTypeRank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.22.9 fresh-review guards (pure seams only): unknown
 * servers never beat named ones, dub audio evidence
 * outranks a generic sub title, and the failover ladder
 * wraps to earlier untried links. The Compose/focus/cache
 * fixes have no pure seam and are device-proof only.
 * NOT run in the slim [skip-tests] gate.
 */
class Regression1229ContractTest {

    @Test
    fun unknownNeverBeatsNamed() {
        for (preferred in listOf("hard", "soft", "dub")) {
            val unknown = subTypeRank("", preferred)
            for (named in listOf("hard", "soft", "dub")) {
                assertTrue(
                    "$preferred: unknown must rank after $named",
                    unknown > subTypeRank(named, preferred)
                )
            }
            assertEquals(0, subTypeRank(preferred, preferred))
        }
    }

    @Test
    fun dubAudioOutranksGenericSubTitle() {
        // Generic SUB + dub audio file = the dub server.
        assertEquals(
            "dub",
            parseSubType("SUB HD-2", true, listOf("English"))
        )
        assertEquals(
            "dub",
            parseSubType("Subbed 1080p", true, listOf("Hindi"))
        )
        // Explicit markers still win over dub audio.
        assertEquals(
            "soft",
            parseSubType("Soft sub HD-2", true, listOf("English"))
        )
        assertEquals(
            "soft",
            parseSubType("Softsubbed HD-2", true, listOf("English"))
        )
        assertEquals(
            "hard",
            parseSubType("H-SUB HD-1", true, listOf("English"))
        )
        // Generic SUB with only original audio stays Soft.
        assertEquals(
            "soft",
            parseSubType("SUB HD-2", true, listOf("Japanese"))
        )
        assertEquals(
            "soft",
            parseSubType("SUB HD-2", false, emptyList())
        )
    }

    @Test
    fun failoverWrapsToEarlierUntried() {
        // Manual pick at 2 fails: walk 3, 4, then wrap 0, 1.
        assertEquals(3, nextUntriedLinkIndex(2, 5, setOf(2)))
        assertEquals(4, nextUntriedLinkIndex(3, 5, setOf(2, 3)))
        assertEquals(0, nextUntriedLinkIndex(4, 5, setOf(2, 3, 4)))
        assertEquals(1, nextUntriedLinkIndex(0, 5, setOf(0, 2, 3, 4)))
        // Everything tried: only then the next source.
        assertNull(nextUntriedLinkIndex(1, 5, setOf(0, 1, 2, 3, 4)))
        // The plain forward ladder is unchanged.
        assertEquals(1, nextUntriedLinkIndex(0, 3, setOf(0)))
        assertNull(nextUntriedLinkIndex(2, 3, setOf(0, 1, 2)))
        assertNull(nextUntriedLinkIndex(0, 0, emptySet()))
        assertNull(nextUntriedLinkIndex(0, 1, setOf(0)))
    }
}
