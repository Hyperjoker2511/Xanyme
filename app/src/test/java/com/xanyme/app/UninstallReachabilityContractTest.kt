package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onNodeWithText
import com.xanyme.app.data.InstalledSource
import com.xanyme.app.ui.screens.ExtensionGroup
import com.xanyme.app.ui.screens.InstalledEntryRow
import com.xanyme.app.ui.screens.InstalledSectionRow
import com.xanyme.app.ui.screens.installedCountText
import com.xanyme.app.ui.screens.uninstallTarget
import com.xanyme.app.ui.theme.XanymeTheme
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import okhttp3.Request
import okhttp3.Response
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
 * The reachability contracts behind the uninstall doors.
 *
 * The honest-counting pins (1.3.0): the owner's two complaints
 * were one confusion — Manage said "4 installed" (extension
 * FILES) while the Sources tab listed the same install's 11+
 * sections (SOURCES), and neither number named its unit. Every
 * installed count goes through [installedCountText], which
 * names both units; these pins hold that wording.
 *
 * The row-structure proofs (next-patch fix, 1.4.0 box proof):
 * 1.3.0 put the tab's Uninstall behind a long-press that the
 * owner's remote cannot deliver (key repeats instead of a
 * readable long-press; a pointer-gesture detector fed no
 * pointer), and two of his extensions had no uninstall target
 * at all (no database row → no package → the synthesised
 * target was null). The rows are now composed here in their
 * production seam form and asserted the way the 1.2.0 item-6a
 * test asserts the management row: Uninstall exists as its own
 * clickable stop, the content is its own stop, and NO clickable
 * node geometrically contains another (the focus trap's
 * signature — a focusable child inside a clickable container
 * is unreachable by directional focus search). What this
 * harness still cannot prove, stated plainly: D-pad DELIVERY
 * to the button on the real remote, and the
 * confirm → removal → clean-reinstall sequence end to end.
 * Those remain box-proof.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class UninstallReachabilityContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // ---- Honest counting (1.3.0) ----

    @Test
    fun countText_namesBothUnits() {
        assertEquals("4 extensions  •  15 sources", installedCountText(4, 15))
        assertEquals("4 extensions  •  11 sources", installedCountText(4, 11))
    }

    @Test
    fun countText_singularsAreExact() {
        assertEquals("1 extension  •  1 source", installedCountText(1, 1))
        assertEquals("1 extension  •  9 sources", installedCountText(1, 9))
        assertEquals("3 extensions  •  1 source", installedCountText(3, 1))
    }

    @Test
    fun countText_zeroIsHonest() {
        assertEquals("0 extensions  •  0 sources", installedCountText(0, 0))
    }

    // ---- The tab's rows: a visible door (next-patch fix) ----

    /** The focus trap's signature, as in the item-6a test: a
     *  clickable node whose bounds contain another clickable
     *  node. There must be none, in any row shape. */
    private fun assertNoClickableContainment(rowLabel: String) {
        val nodes = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        val bounds = nodes.map { it.boundsInRoot }
        println(
            "UNINSTALL $rowLabel clickableNodes=${bounds.size} " +
                bounds.joinToString(" ") {
                    "[${it.left.toInt()},${it.top.toInt()} ${it.width.toInt()}x${it.height.toInt()}]"
                }
        )
        assertTrue(
            "$rowLabel: expected at least 2 clickable stops (content, Uninstall), got ${bounds.size}",
            bounds.size >= 2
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
                    "$rowLabel: clickable node $i $outer contains clickable node $j $inner — the focus trap",
                    contains
                )
            }
        }
    }

    @Test
    fun entryRow_single_uninstallIsItsOwnStop() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Column {
                    InstalledEntryRow(
                        name = "DesiDubAnime",
                        subLine = "Hindi  •  v16.17",
                        healthText = "Failed its check at Search: The site answered in a shape this source couldn't read",
                        healthColor = Color(0xFFCF6679),
                        iconBitmap = null,
                        browseLabel = "Browse ›",
                        isTv = true,
                        onContentClick = {},
                        onUninstallRequest = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // The content stop (browse) and the Uninstall stop are
        // separate clickable nodes; neither swallows the other.
        composeRule.onNodeWithText("DesiDubAnime").assertHasClickAction()
        composeRule.onNodeWithText("Uninstall").assertHasClickAction()
        assertNoClickableContainment("entryRow-single")
    }

    @Test
    fun entryRow_group_uninstallPresent_noBrowseLabel() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Column {
                    InstalledEntryRow(
                        name = "AnimeWorld India",
                        subLine = "v14.25  •  9 sections",
                        healthText = "All 9 sections failed their last check — see the sections below",
                        healthColor = Color(0xFFCF6679),
                        iconBitmap = null,
                        browseLabel = null,
                        isTv = true,
                        onContentClick = {},
                        onUninstallRequest = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // The group header's content stop folds; its Uninstall
        // stop is present in the same row. A group header never
        // carries a Browse label (browsing lives on its
        // sections) — as shipped.
        composeRule.onNodeWithText("AnimeWorld India").assertHasClickAction()
        composeRule.onNodeWithText("Uninstall").assertHasClickAction()
        composeRule.onNodeWithText("Browse ›").assertDoesNotExist()
        assertNoClickableContainment("entryRow-group")
    }

    @Test
    fun sectionRow_uninstallIsItsOwnStop() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Column {
                    InstalledSectionRow(
                        title = "Tamil",
                        healthText = "Search came back empty",
                        healthColor = Color(0xFFCF6679),
                        isTv = true,
                        onBrowse = {},
                        onUninstallRequest = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // The section's content stop browses the section; the
        // Uninstall stop beside it removes the whole extension
        // (the confirmation it opens says so).
        composeRule.onNodeWithText("Browse ›").assertHasClickAction()
        composeRule.onNodeWithText("Uninstall").assertHasClickAction()
        assertNoClickableContainment("sectionRow")
    }

    // ---- The install⇒delete property (owner's standing gate,
    // 1.5.0): "Any source I install, I should be able to
    // delete." The property lives in the target synthesis: a
    // group gets an Uninstall target from ANY recorded row, or
    // — the AWI/DesiDub shape, sections loaded but no row
    // anywhere because the install-time check FAILED — from
    // its package alone (which the registry now records at
    // load). Only a group with neither has no door, and that
    // group names nothing installed.

    /** A source instance for group fixtures; the target
     *  synthesis never calls it. */
    private class FakeSource : AnimeHttpSource() {
        override val name: String = "Fake"
        override val lang: String = "en"
        override val supportsLatest: Boolean = true
        override val baseUrl: String = "https://example.com"
        override fun popularAnimeRequest(page: Int): Request = error("not used")
        override fun popularAnimeParse(response: Response): AnimesPage = error("not used")
        override fun searchAnimeRequest(page: Int, query: String, filters: AnimeFilterList): Request =
            error("not used")
        override fun searchAnimeParse(response: Response): AnimesPage = error("not used")
        override fun latestUpdatesRequest(page: Int): Request = error("not used")
        override fun latestUpdatesParse(response: Response): AnimesPage = error("not used")
        override fun animeDetailsParse(response: Response): SAnime = error("not used")
        override fun episodeListParse(response: Response): List<SEpisode> = error("not used")
        override fun seasonListParse(response: Response): List<SAnime> = error("not used")
        override fun hosterListParse(response: Response): List<Hoster> = error("not used")
    }

    @Test
    fun property_rowlessGroup_withRegistryPackage_stillGetsATarget() {
        val group = ExtensionGroup(
            key = "k",
            name = "DesiDubAnime",
            pkg = "eu.kanade.tachiyomi.animeextension.hi.desidubanime",
            sections = listOf(FakeSource() to null)
        )
        val target = group.uninstallTarget()
        assertTrue("a row-less group with a package must still be deletable", target != null)
        assertEquals("eu.kanade.tachiyomi.animeextension.hi.desidubanime", target!!.pkg)
    }

    @Test
    fun property_groupWithRow_targetsTheRow() {
        val row = InstalledSource(
            id = "1", name = "AniDB", language = "en", version = "1",
            repoUrl = "", pkg = "eu.kanade.tachiyomi.animeextension.en.anidb"
        )
        val group = ExtensionGroup(
            key = "k",
            name = "AniDB",
            pkg = row.pkg,
            sections = listOf(FakeSource() to row)
        )
        assertEquals(row, group.uninstallTarget())
    }

    @Test
    fun property_onlyNamelessGroupHasNoTarget() {
        val group = ExtensionGroup(
            key = "k",
            name = "Nameless",
            pkg = "",
            sections = listOf(FakeSource() to null)
        )
        assertEquals(null, group.uninstallTarget())
    }

    @Test
    fun entryRow_noTarget_noUninstallButton() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Column {
                    InstalledEntryRow(
                        name = "Nameless",
                        subLine = "English  •  v?",
                        healthText = "Not checked yet",
                        healthColor = Color.White,
                        iconBitmap = null,
                        browseLabel = "Browse ›",
                        isTv = true,
                        onContentClick = {},
                        onUninstallRequest = null
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // No removable target can be named (no row, no package):
        // the row carries NO Uninstall button rather than a dead
        // one — and browsing still works.
        composeRule.onNodeWithText("Uninstall").assertDoesNotExist()
        composeRule.onNodeWithText("Nameless").assertHasClickAction()
    }
}
