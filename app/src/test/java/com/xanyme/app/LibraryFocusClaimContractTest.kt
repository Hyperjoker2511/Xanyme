package com.xanyme.app

import com.xanyme.app.ui.screens.libraryFocusClaimKey
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Library focus-claim contracts (1.6.0, workstream L).
 *
 * The defect: Library was the one screen left with an UNLATCHED
 * in-item focus claim — the first card of the first row carried
 * tvRestoreFocus / tvInitialFocus inside its LazyRow item, whose
 * LaunchedEffects re-ran whenever the item was disposed and
 * recomposed (scroll away and back), teleporting focus to the
 * top mid-travel. Every other screen was cured of this in 1.5.0.
 * Library was left because its claim is entangled with
 * TvFocusMemory: on return, focus must restore to the card the
 * viewer last held, not jump to the first card.
 *
 * What is pinned, and how:
 *
 *  (a) THE DECISION, exactly: [libraryFocusClaimKey] is pure and
 *      is proven across every rule — already-claimed → none;
 *      remembered key present → the remembered key; remembered
 *      key absent / nothing remembered → the first card; empty
 *      list → none. The screen's wiring routes through it.
 *
 *  (b) THE STRUCTURE: focus DELIVERY is measurably dead under
 *      Robolectric (the 1.1.5/1.1.6 measurements recorded in
 *      HeroBackdropProofTest — semantics RequestFocus leaves
 *      zero nodes focused), so composing the screen cannot prove
 *      the claim's placement; a source-structure assertion can,
 *      and is the stronger proof this harness supports for (b):
 *      the shipped LibraryScreen.kt must carry NO
 *      requestFocus-carrying effect and NO tvRestoreFocus /
 *      tvInitialFocus inside LibraryRow (the list-item region),
 *      its one requestFocus must sit in the screen body behind
 *      the latch, and the empty state's Browse button keeps the
 *      screen's only tvInitialFocus (it is not a list item).
 *      D-pad landing itself remains box-proof, stated plainly.
 */
@RunWith(RobolectricTestRunner::class)
class LibraryFocusClaimContractTest {

    // ---- (a) The pure decision ----

    @Test
    fun alreadyClaimed_claimsNothing() {
        // Even with a remembered card present, the latch wins:
        // one claim per entry, never a steal-back.
        assertNull(libraryFocusClaimKey(rememberedKey = 42, cardKeys = listOf(7, 42, 9), alreadyClaimed = true))
        assertNull(libraryFocusClaimKey(rememberedKey = null, cardKeys = listOf(7, 9), alreadyClaimed = true))
        assertNull(libraryFocusClaimKey(rememberedKey = 42, cardKeys = emptyList(), alreadyClaimed = true))
    }

    @Test
    fun rememberedKeyPresent_claimsTheRememberedCard() {
        // Return from Details: focus goes back to the card the
        // viewer came from — wherever it sits, not the first card.
        assertEquals(42, libraryFocusClaimKey(rememberedKey = 42, cardKeys = listOf(7, 42, 9), alreadyClaimed = false))
        assertEquals(9, libraryFocusClaimKey(rememberedKey = 9, cardKeys = listOf(7, 42, 9), alreadyClaimed = false))
        // The remembered card happens to BE the first card.
        assertEquals(7, libraryFocusClaimKey(rememberedKey = 7, cardKeys = listOf(7, 42, 9), alreadyClaimed = false))
    }

    @Test
    fun nothingRemembered_claimsTheFirstCard() {
        assertEquals(7, libraryFocusClaimKey(rememberedKey = null, cardKeys = listOf(7, 42, 9), alreadyClaimed = false))
    }

    @Test
    fun rememberedKeyGone_claimsTheFirstCard() {
        // The remembered show was removed from the library while
        // away: fall back to the first card, never claim nothing
        // and leave the first D-pad press dead.
        assertEquals(7, libraryFocusClaimKey(rememberedKey = 99, cardKeys = listOf(7, 42, 9), alreadyClaimed = false))
    }

    @Test
    fun emptyList_claimsNothing() {
        assertNull(libraryFocusClaimKey(rememberedKey = null, cardKeys = emptyList(), alreadyClaimed = false))
        assertNull(libraryFocusClaimKey(rememberedKey = 42, cardKeys = emptyList(), alreadyClaimed = false))
    }

    // ---- (b) The structure of the shipped screen ----

    private fun libraryScreenSource(): String {
        val relative = "src/main/java/com/xanyme/app/ui/screens/LibraryScreen.kt"
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (candidate in listOf(File(dir, relative), File(dir, "app/$relative"))) {
                if (candidate.isFile) return candidate.readText()
            }
            dir = dir.parentFile
        }
        throw AssertionError("LibraryScreen.kt not found above ${System.getProperty("user.dir")}")
    }

    @Test
    fun noFocusClaimInsideAListItem() {
        val source = libraryScreenSource()
        val rowRegion = source.substring(source.indexOf("private fun LibraryRow"))
        assertFalse(
            "LibraryRow must not carry a LaunchedEffect (the unlatched in-item claim)",
            rowRegion.contains("LaunchedEffect")
        )
        assertFalse(
            "LibraryRow must not call requestFocus",
            rowRegion.contains("requestFocus")
        )
        assertFalse(
            "LibraryRow must not carry tvRestoreFocus",
            rowRegion.contains("tvRestoreFocus")
        )
        assertFalse(
            "LibraryRow must not carry tvInitialFocus",
            rowRegion.contains("tvInitialFocus")
        )
        // Nowhere in the file is the old in-item restorer called.
        assertFalse(source.contains(".tvRestoreFocus("))
    }

    @Test
    fun theOneClaimLivesInTheScreenBodyBehindTheLatch() {
        val source = libraryScreenSource()
        val bodyRegion = source.substring(0, source.indexOf("private fun LibraryRow"))
        // The latch and the requester registry live in the body.
        assertTrue(bodyRegion.contains("var focusClaimed by remember"))
        assertTrue(bodyRegion.contains("mutableStateMapOf<Int, FocusRequester>()"))
        // The body routes its decision through the pure function.
        assertTrue(bodyRegion.contains("libraryFocusClaimKey(rememberedFocusKey, cardKeysInOrder, focusClaimed)"))
        // The body's single requestFocus is gated by the latch.
        assertEquals(1, bodyRegion.split("requestFocus()").size - 1)
        assertTrue(bodyRegion.contains("if (!isTv || focusClaimed) return@LaunchedEffect"))
        // The memory snapshot is taken once, at entry.
        assertTrue(bodyRegion.contains("remember { TvFocusMemory.lastDetailsId }"))
        // Rows only REGISTER requesters for the body to claim.
        val rowRegion = source.substring(source.indexOf("private fun LibraryRow"))
        assertTrue(rowRegion.contains("cardFocusRequesters[e.mediaId] = cardRequester"))
        assertTrue(rowRegion.contains("Modifier.focusRequester(cardRequester)"))
    }
}
