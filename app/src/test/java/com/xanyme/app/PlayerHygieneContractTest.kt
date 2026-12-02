package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.ui.components.SafeMargins
import com.xanyme.app.ui.screens.InstalledSourceRow
import com.xanyme.app.ui.screens.PanelFocusRestore
import com.xanyme.app.ui.screens.PlayerBackAction
import com.xanyme.app.ui.screens.PlayerBackDiscipline
import com.xanyme.app.ui.screens.PlayerPrefs
import com.xanyme.app.ui.screens.autoPickIndex
import com.xanyme.app.ui.screens.nextPageExists
import com.xanyme.app.ui.theme.XanymeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The 1.2.0 hygiene contracts, proven at the level this harness
 * can prove them (Robolectric; focus DELIVERY is measurably dead
 * here — semantics RequestFocus leaves zero nodes focused, per
 * the 1.1.5/1.1.6 measurements recorded in HeroBackdropProofTest —
 * so focus contracts are proven on the state machinery and the
 * semantics STRUCTURE, and D-pad delivery itself remains
 * box-proof, stated plainly in the delivery report):
 *
 *  - PanelFocusRestore: the settings panel's focus bookkeeping
 *    (select → the row's key is pending; the row claiming focus
 *    clears it; a vanished row falls back to the panel's home).
 *  - PlayerBackDiscipline: Back eats the topmost overlay first.
 *  - autoPickIndex (Details item 8): Auto prefers a source that
 *    passed its check; a failed check never locks a source out.
 *  - nextPageExists (source browse item 4): pagination follows
 *    new items, not the source's flag alone.
 *  - The subtitle ladder's exact 1.2.0 fractions (item 2): the
 *    stored preference is the position INDEX, so these values
 *    ARE the migration — an existing "Raised" pick lands at 0.20.
 *  - SafeMargins (R3): default, persistence, clamping, phone.
 *  - InstalledSourceRow's structure (Sources item 6a): every
 *    control is its own clickable node, and NO clickable node
 *    geometrically contains another — the focus trap's signature.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class PlayerHygieneContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // ---- Player settings panel focus (item 1) ----

    @Test
    fun panelFocus_selectionRecordsPendingKey() {
        val restore = PanelFocusRestore()
        assertEquals(null, restore.pendingKey)
        restore.onRowSelected("audio:1")
        assertEquals("audio:1", restore.pendingKey)
    }

    @Test
    fun panelFocus_rowClaimingFocusClearsItsKey() {
        val restore = PanelFocusRestore()
        restore.onRowSelected("audio:1")
        restore.onRowFocused("audio:1")
        assertEquals(null, restore.pendingKey)
    }

    @Test
    fun panelFocus_otherRowFocusDoesNotClear() {
        val restore = PanelFocusRestore()
        restore.onRowSelected("q:2")
        restore.onRowFocused("sum:subs")
        assertEquals("q:2", restore.pendingKey)
    }

    @Test
    fun panelFocus_fallbackGoesHome() {
        val restore = PanelFocusRestore()
        restore.onRowSelected("audio:3")
        restore.fallbackHome()
        assertEquals(PanelFocusRestore.HOME_KEY, restore.pendingKey)
        // The home row claiming focus then clears it.
        restore.onRowFocused(PanelFocusRestore.HOME_KEY)
        assertEquals(null, restore.pendingKey)
    }

    @Test
    fun panelFocus_latestSelectionWins() {
        val restore = PanelFocusRestore()
        restore.onRowSelected("audio:0")
        restore.onRowSelected("sub:2")
        assertEquals("sub:2", restore.pendingKey)
    }

    // ---- Player Back discipline (item 1) ----

    @Test
    fun back_panelOpen_closesPanel() {
        assertEquals(
            PlayerBackAction.CLOSE_PANEL,
            PlayerBackDiscipline.onBack(settingsOpen = true, nextCardVisible = false)
        )
        assertEquals(
            PlayerBackAction.CLOSE_PANEL,
            PlayerBackDiscipline.onBack(settingsOpen = true, nextCardVisible = true)
        )
    }

    @Test
    fun back_nextCardOnly_dismissesCard() {
        assertEquals(
            PlayerBackAction.DISMISS_NEXT_CARD,
            PlayerBackDiscipline.onBack(settingsOpen = false, nextCardVisible = true)
        )
    }

    @Test
    fun back_nothingOpen_exits() {
        assertEquals(
            PlayerBackAction.EXIT,
            PlayerBackDiscipline.onBack(settingsOpen = false, nextCardVisible = false)
        )
    }

    // ---- Details Auto pick with failed checks (item 8) ----

    @Test
    fun autoPick_prefersPassedSource() {
        assertEquals(1, autoPickIndex(listOf(true, false, false)))
        assertEquals(0, autoPickIndex(listOf(false, true)))
    }

    @Test
    fun autoPick_allFailed_stillPicksFirst() {
        // A failed check is advisory: Auto still needs a route.
        assertEquals(0, autoPickIndex(listOf(true, true)))
    }

    @Test
    fun autoPick_noCandidates() {
        assertEquals(-1, autoPickIndex(emptyList()))
    }

    // ---- Source browse pagination (item 4) ----

    @Test
    fun pagination_underReportedFlag_keepsGoingWhileNewItemsArrive() {
        assertTrue(nextPageExists(reportedHasNext = false, pageItemCount = 20, newItemCount = 20))
        assertTrue(nextPageExists(reportedHasNext = false, pageItemCount = 20, newItemCount = 7))
    }

    @Test
    fun pagination_stopsWhenPageAddsNothingNew() {
        assertFalse(nextPageExists(reportedHasNext = true, pageItemCount = 20, newItemCount = 0))
        assertFalse(nextPageExists(reportedHasNext = false, pageItemCount = 0, newItemCount = 0))
    }

    @Test
    fun pagination_reportedNext_withNewItems() {
        assertTrue(nextPageExists(reportedHasNext = true, pageItemCount = 5, newItemCount = 5))
    }

    // ---- Subtitle ladder (item 2) ----

    @Test
    fun subtitleLadder_exactFractions() {
        // The stored preference is the position index — the name —
        // so these fractions are where existing picks land.
        assertEquals(0.13f, PlayerPrefs.subtitleBottomPaddingFraction(0), 0.0001f)
        assertEquals(0.20f, PlayerPrefs.subtitleBottomPaddingFraction(1), 0.0001f)
        assertEquals(0.28f, PlayerPrefs.subtitleBottomPaddingFraction(2), 0.0001f)
    }

    // ---- Screen-edges margin (R3) ----

    @Test
    fun safeMargins_defaultPersistClamp() {
        val ctx = RuntimeEnvironment.getApplication()
        assertEquals(SafeMargins.DEFAULT_TV_DP, SafeMargins.storedDp(ctx))
        SafeMargins.save(ctx, 72)
        assertEquals(72, SafeMargins.storedDp(ctx))
        assertEquals(72.dp, SafeMargins.margin(ctx, isTv = true))
        // The phone never takes the TV margin.
        assertEquals(16.dp, SafeMargins.margin(ctx, isTv = false))
        // Out-of-range values clamp to the checked band.
        SafeMargins.save(ctx, 500)
        assertEquals(SafeMargins.MAX_DP, SafeMargins.storedDp(ctx))
        SafeMargins.save(ctx, 1)
        assertEquals(SafeMargins.MIN_DP, SafeMargins.storedDp(ctx))
        // Restore the default for other tests sharing the sandbox.
        SafeMargins.save(ctx, SafeMargins.DEFAULT_TV_DP)
    }

    // ---- Sources row structure (item 6a) ----

    @Test
    fun sourcesRow_everyControlIsItsOwnStop_noContainerTrap() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Column {
                    InstalledSourceRow(
                        name = "123Anime",
                        metaLine = "EN  •  v1.0  •  Yuzono  •  Enabled",
                        health = SourceStatus.Working("Working"),
                        healthSummary = "Working",
                        loaded = true,
                        updateLine = "Update available — v1.0 → v1.1",
                        updating = false,
                        anyBusy = false,
                        uninstallEnabled = true,
                        updateError = null,
                        enabled = true,
                        isTv = true,
                        onOpen = {},
                        onUpdate = {},
                        onTest = {},
                        onToggleEnabled = {},
                        onUninstall = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Every control exists as its own clickable stop.
        composeRule.onNodeWithText("123Anime").assertHasClickAction()
        composeRule.onNodeWithText("Update").assertHasClickAction()
        composeRule.onNodeWithText("Test again").assertHasClickAction()
        composeRule.onNodeWithText("Uninstall").assertHasClickAction()

        // The trap's signature: a clickable node whose bounds
        // CONTAIN another clickable node (the pre-1.2.0 row was
        // clickable across its full width with the buttons inside
        // it). There must be none.
        val nodes = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        val bounds = nodes.map { it.boundsInRoot }
        println(
            "HYGIENE sourcesRow clickableNodes=${bounds.size} " +
                bounds.joinToString(" ") {
                    "[${it.left.toInt()},${it.top.toInt()} ${it.width.toInt()}x${it.height.toInt()}]"
                }
        )
        assertTrue(
            "expected at least 4 clickable stops (open, Update, Test again, Uninstall — the Switch makes 5), got ${bounds.size}",
            bounds.size >= 4
        )
        for (i in bounds.indices) {
            for (j in bounds.indices) {
                if (i == j) continue
                val outer = bounds[i]
                val inner = bounds[j]
                val contains = inner.left >= outer.left - 1f && inner.top >= outer.top - 1f &&
                    inner.right <= outer.right + 1f && inner.bottom <= outer.bottom + 1f &&
                    (outer.width > inner.width + 1f || outer.height > inner.height + 1f)
                assertFalse(
                    "clickable node $i ${outer} contains clickable node $j ${inner} — the focus trap",
                    contains
                )
            }
        }
    }
}
