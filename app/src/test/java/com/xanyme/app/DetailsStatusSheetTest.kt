package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import com.xanyme.app.ui.screens.DetailsActionsRow
import com.xanyme.app.ui.screens.DetailsStatusKeyAction
import com.xanyme.app.ui.screens.detailsStatusSheetDismissAllowed
import com.xanyme.app.ui.screens.DetailsStatusSheet
import com.xanyme.app.ui.screens.DetailsStatusSheetKeyGate
import com.xanyme.app.ui.screens.detailsStatusButtonKeyAction
import com.xanyme.app.ui.screens.detailsStatusOptions
import com.xanyme.app.ui.theme.XanymeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Row 170/305: the Anime Details status button
 * ("Watching" etc.) looked dead on phone and TV. The old
 * TV road required the opening press's native downTime
 * identity to match between Down and Up while consuming
 * both halves, so a mismatched press opened nothing and
 * clickable never fired as a fallback; the sheet guarded
 * its actions behind the same identity.
 *
 * These tests pin the replacement: the button opens on
 * Centre Up for every complete press (slow hold with
 * repeats, fast tap, Up whose Down was never seen), the
 * sheet consumes only a stray opening-press Up and lets
 * a real in-sheet press act at once, and the sheet
 * itself offers Watching / Plan to Watch / Completed /
 * On Hold / Rewatching / Dropped / Remove, picks a
 * status, switches back, and dismisses.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-xhdpi")
class DetailsStatusSheetTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // ---- Button key road (pure) ----

    @Test
    fun `fast centre press opens once on the up`() {
        assertEquals(
            DetailsStatusKeyAction.CONSUME,
            detailsStatusButtonKeyAction(isCentre = true, isDown = true, isUp = false)
        )
        assertEquals(
            DetailsStatusKeyAction.OPEN,
            detailsStatusButtonKeyAction(isCentre = true, isDown = false, isUp = true)
        )
    }

    @Test
    fun `slow held centre press with repeats still opens on the up`() {
        repeat(5) {
            assertEquals(
                DetailsStatusKeyAction.CONSUME,
                detailsStatusButtonKeyAction(isCentre = true, isDown = true, isUp = false)
            )
        }
        assertEquals(
            DetailsStatusKeyAction.OPEN,
            detailsStatusButtonKeyAction(isCentre = true, isDown = false, isUp = true)
        )
    }

    @Test
    fun `centre up whose down was never seen still opens`() {
        // Synthetic remote events / focus settling mid-press:
        // the press the viewer completed on the button must
        // never be eaten for lacking a matching Down.
        assertEquals(
            DetailsStatusKeyAction.OPEN,
            detailsStatusButtonKeyAction(isCentre = true, isDown = false, isUp = true)
        )
    }

    @Test
    fun `non-centre keys pass untouched for dpad travel`() {
        assertEquals(
            DetailsStatusKeyAction.PASS,
            detailsStatusButtonKeyAction(isCentre = false, isDown = true, isUp = false)
        )
        assertEquals(
            DetailsStatusKeyAction.PASS,
            detailsStatusButtonKeyAction(isCentre = false, isDown = false, isUp = true)
        )
    }

    // ---- Sheet key gate (pure) ----

    @Test
    fun `stray opening-press up inside the sheet is consumed`() {
        val gate = DetailsStatusSheetKeyGate()
        assertTrue(gate.onKey(isCentre = true, isDown = false, isUp = true))
    }

    @Test
    fun `real press inside the sheet passes and acts`() {
        val gate = DetailsStatusSheetKeyGate()
        // Opening press finishing: consumed.
        assertTrue(gate.onKey(isCentre = true, isDown = false, isUp = true))
        // The viewer's first real press, however fast after
        // opening: Down and Up both pass to the row.
        assertFalse(gate.onKey(isCentre = true, isDown = true, isUp = false))
        assertFalse(gate.onKey(isCentre = true, isDown = false, isUp = true))
        // And the next press too (switching status back).
        assertFalse(gate.onKey(isCentre = true, isDown = true, isUp = false))
        assertFalse(gate.onKey(isCentre = true, isDown = false, isUp = true))
    }

    @Test
    fun `slow held press inside the sheet passes on its up`() {
        val gate = DetailsStatusSheetKeyGate()
        assertFalse(gate.onKey(isCentre = true, isDown = true, isUp = false))
        assertFalse(gate.onKey(isCentre = true, isDown = true, isUp = false))
        assertFalse(gate.onKey(isCentre = true, isDown = false, isUp = true))
    }

    @Test
    fun `back and dpad keys always pass the sheet gate`() {
        val gate = DetailsStatusSheetKeyGate()
        assertFalse(gate.onKey(isCentre = false, isDown = true, isUp = false))
        assertFalse(gate.onKey(isCentre = false, isDown = false, isUp = true))
    }

    // ---- Sheet options + actions (composed) ----

    @Test
    fun `options are the six statuses in sheet order`() {
        assertEquals(
            listOf(
                "WATCHING" to "Watching",
                "PLANNING" to "Plan to Watch",
                "COMPLETED" to "Completed",
                "ON_HOLD" to "On Hold",
                "REPEATING" to "Rewatching",
                "DROPPED" to "Dropped"
            ),
            detailsStatusOptions
        )
    }

    @Test
    fun `sheet shows every status plus remove and cancel, pick reports value`() {
        var picked: String? = null
        composeRule.setContent {
            XanymeTheme {
                DetailsStatusSheet(
                    isTv = false,
                    inLibrary = true,
                    libraryStatus = "WATCHING",
                    showTracking = false,
                    onPick = { picked = it },
                    onRemove = {},
                    onTracking = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.onNodeWithText("My List").assertIsDisplayed()
        for (label in listOf(
            "Watching", "Plan to Watch", "Completed",
            "On Hold", "Rewatching", "Dropped",
            "Remove from My List", "Cancel"
        )) {
            composeRule.onNodeWithText(label).assertIsDisplayed()
        }
        composeRule.onNodeWithText("Plan to Watch").performClick()
        assertEquals("PLANNING", picked)
    }

    @Test
    fun `remove and cancel report their actions`() {
        var removed = false
        var dismissed = false
        composeRule.setContent {
            XanymeTheme {
                DetailsStatusSheet(
                    isTv = true,
                    inLibrary = true,
                    libraryStatus = "WATCHING",
                    showTracking = false,
                    onPick = {},
                    onRemove = { removed = true },
                    onTracking = {},
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeRule.onNodeWithText("Remove from My List").performClick()
        assertTrue(removed)
        composeRule.onNodeWithText("Cancel").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `unlisted title has no remove door and pick adds it`() {
        var picked: String? = null
        composeRule.setContent {
            XanymeTheme {
                DetailsStatusSheet(
                    isTv = false,
                    inLibrary = false,
                    libraryStatus = null,
                    showTracking = false,
                    onPick = { picked = it },
                    onRemove = {},
                    onTracking = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.onNodeWithText("Remove from My List").assertDoesNotExist()
        composeRule.onNodeWithText("Watching").performClick()
        assertEquals("WATCHING", picked)
    }

    @Test
    fun `open pick switch back and dismiss through button wiring`() {
        // Mirrors DetailsScreen's wiring: button opens the
        // sheet, a pick closes it and writes the status,
        // reopening and picking the old status switches
        // back, Cancel dismisses without a write.
        composeRule.setContent {
            XanymeTheme {
                var open by remember { mutableStateOf(false) }
                var status by remember { mutableStateOf("WATCHING") }
                Button(onClick = { open = true }) {
                    Text("Status: $status")
                }
                if (open) {
                    DetailsStatusSheet(
                        isTv = false,
                        inLibrary = true,
                        libraryStatus = status,
                        showTracking = false,
                        onPick = { value ->
                            open = false
                            status = value
                        },
                        onRemove = { open = false },
                        onTracking = {},
                        onDismiss = { open = false }
                    )
                }
            }
        }
        composeRule.onNodeWithText("Status: WATCHING").performClick()
        composeRule.onNodeWithText("My List").assertIsDisplayed()
        composeRule.onNodeWithText("Completed").performClick()
        composeRule.onNodeWithText("Status: COMPLETED").assertIsDisplayed()
        composeRule.onNodeWithText("My List").assertDoesNotExist()

        // Switch back.
        composeRule.onNodeWithText("Status: COMPLETED").performClick()
        composeRule.onNodeWithText("Watching").performClick()
        composeRule.onNodeWithText("Status: WATCHING").assertIsDisplayed()

        // Dismiss leaves the status alone.
        composeRule.onNodeWithText("Status: WATCHING").performClick()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onNodeWithText("Status: WATCHING").assertIsDisplayed()
        composeRule.onNodeWithText("My List").assertDoesNotExist()
    }

    // ---- Patch5 reviewer: phone Watching real wiring ----

    @Test
    fun `instant dismiss guard ignores only the opening press`() {
        // The opening tap finishing on the scrim (or the
        // opening OK's Up) must not close the sheet in the
        // beat it appeared; a real later dismiss works.
        assertFalse(detailsStatusSheetDismissAllowed(1_000, 1_000))
        assertFalse(detailsStatusSheetDismissAllowed(1_000, 1_399))
        assertTrue(detailsStatusSheetDismissAllowed(1_000, 1_400))
        assertTrue(detailsStatusSheetDismissAllowed(1_000, 60_000))
    }

    @Test
    fun `phone watching button opens sheet by real touch in lazy list`() {
        // The production row (FlowRow + weighted Row inside
        // a LazyColumn item, exactly as Details composes
        // it) driven by REAL touch input — down/up at the
        // button's centre, not a semantics click — into
        // the production sheet: open, pick, switch back,
        // dismiss. Row 305's dead-button road.
        var trailerTapped = false
        composeRule.setContent {
            XanymeTheme {
                var open by remember { mutableStateOf(false) }
                var status by remember { mutableStateOf("WATCHING") }
                androidx.compose.foundation.lazy.LazyColumn {
                    item(key = "phone-details-actions-1") {
                        DetailsActionsRow(
                            isTv = false,
                            playLabel = "Play",
                            inLibrary = true,
                            libraryStatus = status,
                            hasTrailer = true,
                            sidePad = 16.dp,
                            sheetColor =
                                androidx.compose.ui.graphics.Color.Black,
                            onPlay = {},
                            onOpenStatusSheet = { open = true },
                            onTrailer = { trailerTapped = true }
                        )
                    }
                }
                if (open) {
                    DetailsStatusSheet(
                        isTv = false,
                        inLibrary = true,
                        libraryStatus = status,
                        showTracking = false,
                        onPick = { value ->
                            open = false
                            status = value
                        },
                        onRemove = { open = false },
                        onTracking = {},
                        onDismiss = { open = false }
                    )
                }
            }
        }
        // Neighbour door first: Trailer touch lands.
        composeRule.onNodeWithText("Trailer")
            .performTouchInput { click() }
        assertTrue(trailerTapped)

        // Watching touch opens the sheet and it STAYS.
        composeRule.onNodeWithText("Watching")
            .performTouchInput { click() }
        composeRule.onNodeWithText("My List").assertIsDisplayed()
        composeRule.onNodeWithText("Completed")
            .performTouchInput { click() }
        composeRule.onNodeWithText("My List").assertDoesNotExist()
        composeRule.onNodeWithText("Completed").assertIsDisplayed()

        // Switch again by touch, then dismiss by touch.
        // (Labels chosen so the button behind the dialog
        // never duplicates the row being tapped.)
        composeRule.onNodeWithText("Completed")
            .performTouchInput { click() }
        composeRule.onNodeWithText("My List").assertIsDisplayed()
        composeRule.onNodeWithText("Plan to Watch")
            .performTouchInput { click() }
        composeRule.onNodeWithText("Plan to Watch").assertIsDisplayed()
        composeRule.onNodeWithText("Plan to Watch")
            .performTouchInput { click() }
        composeRule.onNodeWithText("Cancel")
            .performTouchInput { click() }
        composeRule.onNodeWithText("My List").assertDoesNotExist()
        composeRule.onNodeWithText("Plan to Watch").assertIsDisplayed()
    }
}
