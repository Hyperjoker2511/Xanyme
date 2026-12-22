package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.data.SourceStatus
import com.xanyme.app.ui.components.PosterCard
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
import org.junit.Before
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

    /** Covers come back solid blue; anything else solid green. */
    private class CardImageInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            val data = chain.request.data.toString()
            val bmp = Bitmap.createBitmap(720, 1080, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(
                if (data.contains("cover")) AndroidColor.rgb(0, 0, 220)
                else AndroidColor.rgb(0, 220, 0)
            )
            return coil.request.SuccessResult(
                drawable = BitmapDrawable(chain.request.context.resources, bmp),
                request = chain.request,
                dataSource = DataSource.MEMORY
            )
        }
    }

    @Before
    fun fakeCoil() {
        coil.Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(CardImageInterceptor()) }
                .build()
        )
    }

    // ---- Browse portrait card, rendered (item 3) ----

    @Test
    fun browseCard_backed_titleBlockIsSolid_artIsPortrait() {
        val media = Media(
            id = 7,
            title = MediaTitle(english = "A Very Long Proof Title For The Backed Card"),
            description = "proof",
            coverImage = CoverImage(large = "fake://cover", extraLarge = "fake://cover"),
            bannerImage = null,
            averageScore = 80,
            genres = listOf("Action"),
            episodes = 12,
            status = "RELEASING",
            format = "TV",
            seasonYear = 2026
        )
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                // The "page" behind the grid is bright green: if the
                // title floated over the page (the pre-1.2.0 Browse
                // defect), the text zone would sample green.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0, 220, 0))
                        .padding(24.dp)
                ) {
                    PosterCard(
                        media = media,
                        width = 180.dp,
                        height = 270.dp,
                        onClick = {},
                        subtitle = "2026  •  12 episodes",
                        isTv = true,
                        backed = true
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("A Very Long Proof Title For The Backed Card")
            .assertIsDisplayed()
        composeRule.onNodeWithText("2026  •  12 episodes").assertIsDisplayed()

        // Draw the view hierarchy into a software canvas — the
        // screenshot route HeroBackdropProofTest established for
        // this harness (captureToImage's window-capture path waits
        // for a redraw pass that never completes under
        // Robolectric).
        composeRule.waitForIdle()
        repeat(3) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
        val root = composeRule.activity.window.decorView
        if (root.width == 0 || root.height == 0) {
            val w = android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY)
            val h = android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY)
            root.measure(w, h)
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)
        // Density 2: the card starts at (48,48) px, is 360 px wide,
        // its art 540 px tall.
        val art = bmp.getPixel(48 + 180, 48 + 200)
        // Inside the solid block, left of the text inset, level with
        // the title lines (below the art + 10dp spacer).
        val block = bmp.getPixel(48 + 5, 48 + 540 + 40)
        // Far below the card: the green page itself.
        val page = bmp.getPixel(48 + 5, 1000)
        println(
            "HYGIENE browseCard art=${hex(art)} block=${hex(block)} page=${hex(page)} " +
                "bitmap=${bmp.width}x${bmp.height}"
        )
        // Art zone is the cover (blue family).
        assertTrue(
            "art zone is not the cover: ${hex(art)}",
            AndroidColor.blue(art) >= 40 &&
                AndroidColor.blue(art) > AndroidColor.red(art) + 30 &&
                AndroidColor.blue(art) > AndroidColor.green(art) + 30
        )
        // The title block is a dark solid — NOT the green page.
        assertTrue(
            "title block is not a dark solid (page showing through?): ${hex(block)}",
            AndroidColor.red(block) <= 56 && AndroidColor.green(block) <= 56 &&
                AndroidColor.blue(block) <= 64
        )
        // And the page really is green where the card isn't.
        assertTrue(
            "page sample is not green: ${hex(page)}",
            AndroidColor.green(page) >= 100 && AndroidColor.green(page) > AndroidColor.blue(page) + 30
        )
    }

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
        // Patch D low ladder. The stored preference is
        // the position index, so existing Low / Raised /
        // High picks land on Low / Normal / Raised here.
        // Phone: Low 4 / Normal 5.5 (default) / Raised 8.
        assertEquals(0.04f, PlayerPrefs.subtitleBottomPaddingFraction(0, false), 0.0001f)
        assertEquals(0.055f, PlayerPrefs.subtitleBottomPaddingFraction(1, false), 0.0001f)
        assertEquals(0.08f, PlayerPrefs.subtitleBottomPaddingFraction(2, false), 0.0001f)
        // TV Normal is 7 (overscan); Low/Raised shared.
        assertEquals(0.04f, PlayerPrefs.subtitleBottomPaddingFraction(0, true), 0.0001f)
        assertEquals(0.07f, PlayerPrefs.subtitleBottomPaddingFraction(1, true), 0.0001f)
        assertEquals(0.08f, PlayerPrefs.subtitleBottomPaddingFraction(2, true), 0.0001f)
        // Controls-up lift is small only, hard-capped:
        // phone 11.5% max, TV 10% max, every position —
        // Patch C's 112dp chrome floor (22-30% on a
        // landscape phone) is retired, not stacked.
        assertEquals(0.095f, PlayerPrefs.subtitleBottomBudgetFraction(0, true, false), 0.0001f)
        assertEquals(0.11f, PlayerPrefs.subtitleBottomBudgetFraction(1, true, false), 0.0001f)
        assertEquals(0.115f, PlayerPrefs.subtitleBottomBudgetFraction(2, true, false), 0.0001f)
        assertEquals(0.07f, PlayerPrefs.subtitleBottomBudgetFraction(0, true, true), 0.0001f)
        assertEquals(0.10f, PlayerPrefs.subtitleBottomBudgetFraction(1, true, true), 0.0001f)
        assertEquals(0.10f, PlayerPrefs.subtitleBottomBudgetFraction(2, true, true), 0.0001f)
        // Controls down keeps the plain distance.
        assertEquals(0.055f, PlayerPrefs.subtitleBottomBudgetFraction(1, false, false), 0.0001f)
        assertEquals(0.07f, PlayerPrefs.subtitleBottomBudgetFraction(1, false, true), 0.0001f)
        for (position in 0..2) {
            assertTrue(
                PlayerPrefs.subtitleBottomBudgetFraction(position, true, false) <= 0.12f
            )
            assertTrue(
                PlayerPrefs.subtitleBottomBudgetFraction(position, true, true) <= 0.10f
            )
        }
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
        assertEquals(20.dp, SafeMargins.margin(ctx, isTv = false))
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
        composeRule.onNodeWithText("Check again").assertHasClickAction()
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
