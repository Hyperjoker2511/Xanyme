package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.xanyme.app.ui.screens.TvHomeSpec
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.XanymeTheme
import com.xanyme.app.ui.tv.LocalTvSafeFrame
import com.xanyme.app.ui.tv.TV_RAIL_ITEMS
import com.xanyme.app.ui.tv.TvRail
import com.xanyme.app.ui.tv.TvRailSpec
import com.xanyme.app.ui.tv.TvSafeFrame
import com.xanyme.app.ui.tv.du
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * 1.17.1 (Defect 1) — the overscan-safe frame, proven.
 *
 * The owner's Jio box crops the outer few percent of the
 * picture; 1.17.0 drew the rail at the window's absolute
 * left edge and the crop sliced its icons. The fix puts ONE
 * safe frame (default 48dp — the SafeMargins default)
 * between the window edge and every control, while art
 * still bleeds edge-to-edge.
 *
 * What is proven here:
 *  1. Pure frame math at TWO window sizes: the frame is
 *     the window minus twice the inset on each axis. The
 *     hero's height basis moved OFF the frame in 1.17.2
 *     (780/1080 of the WINDOW — the frame-basis year was
 *     the small-hero defect); the frame still bounds the
 *     hero's CONTENT. The default frame carries the
 *     hero-fix mockup's insets: 48 horizontal, 32 vertical.
 *  2. Composed: the production rail, arranged exactly as
 *     TvShell arranges it since 1.17.2 (a FLOATING glass
 *     column, centred vertically at the frame's left line
 *     + the float margin), stands with every tile fully
 *     inside the frame with air — the bar is one object,
 *     never bare icons over art. (The arrangement is
 *     replicated because TvShell itself needs the app's
 *     nav/auth/db graph; the shell's own wiring is pinned
 *     by the source assertions in test 3, so a shell
 *     change that dropped the placement would fail there.)
 *  3. Source pins: TvShell provides LocalTvSafeFrame and
 *     places the floating bar by the frame.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class SafeFrameProofTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // ---- 1. Pure frame math, two window sizes ----

    @Test
    fun safeFrameMath_referenceWindow() {
        val frame = TvSafeFrame.of(960f, 540f, 48f)
        assertEquals(864f, frame.widthDp, 0.01f)
        assertEquals(444f, frame.heightDp, 0.01f)
        assertEquals(48f, frame.insetHDp, 0.01f)
        assertEquals(48f, frame.insetVDp, 0.01f)
        // 1.17.2: the hero's 780/1080 is of the WINDOW
        // (390dp at the reference window) — the frame-basis
        // 310.8dp of 1.17.1 was the small-hero defect.
        assertEquals(390f, TvHomeSpec.heroHeightDp(540f), 0.05f)
    }

    @Test
    fun safeFrameMath_largerWindow() {
        val frame = TvSafeFrame.of(1280f, 720f, 48f)
        assertEquals(1184f, frame.widthDp, 0.01f)
        assertEquals(624f, frame.heightDp, 0.01f)
        assertEquals(520f, TvHomeSpec.heroHeightDp(720f), 0.05f)
    }

    @Test
    fun safeFrameMath_defaultIsTheReferenceFrame() {
        // The mockup's frame: 48 horizontal, 32 vertical.
        assertEquals(TvSafeFrame.of(960f, 540f, 48f, 32f), TvSafeFrame.DEFAULT)
        assertEquals(476f, TvSafeFrame.DEFAULT.heightDp, 0.01f)
    }

    // ---- 2. The floating bar stands inside the frame ----

    @Test
    fun railTilesStandFullyInsideTheSafeFrame() {
        val frame = TvSafeFrame.DEFAULT
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                CompositionLocalProvider(LocalTvSafeFrame provides frame) {
                    Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
                        // TvShell's arrangement since 1.17.2,
                        // verbatim in shape: the bar floats,
                        // centred vertically, at the frame's
                        // left line + the float margin.
                        Box(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(
                                        start = frame.insetHDp.dp +
                                            du(TvRailSpec.FLOAT_MARGIN)
                                    )
                            ) {
                                TvRail(
                                    currentRoute = "home",
                                    signedIn = false,
                                    viewerName = null,
                                    avatarUrl = null,
                                    avatarRequester = FocusRequester(),
                                    itemRequesters = TV_RAIL_ITEMS.map { FocusRequester() },
                                    onNavigate = {}
                                )
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        // xhdpi harness: 1dp = 2px; the window is 960x540dp.
        // The bar's left edge is at (48 + 12) x 2 = 120px;
        // its tiles are centred in the 104px-wide bar, so
        // no tile may start left of 120px, and every tile
        // must clear the frame's vertical lines (64px top,
        // (540 - 32) x 2 = 1016px bottom).
        val tiles: List<SemanticsNode> =
            composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue("the rail must compose its tiles (found ${tiles.size})", tiles.size >= 4)
        for (tile in tiles) {
            val b = tile.boundsInRoot
            assertTrue(
                "tile left ${b.left}px must not cross the bar's left edge 120px",
                b.left >= 120f - 2f
            )
            assertTrue(
                "tile top ${b.top}px must not cross the frame's top 64px",
                b.top >= 64f - 2f
            )
            assertTrue(
                "tile bottom ${b.bottom}px must not cross the frame's bottom 1016px",
                b.bottom <= 1016f + 2f
            )
            assertTrue(
                "tile right ${b.right}px must stay inside the window",
                b.right <= 960f * 2 + 2f
            )
        }
        println(
            "SAFEFRAME tiles=${tiles.size} " +
                tiles.joinToString(" ") { "${it.boundsInRoot}" }
        )
    }

    // ---- 3. The shell's wiring, pinned ----

    @Test
    fun shellProvidesTheFrameAndPadsTheRailByIt() {
        val shell = sourceOf("ui/tv/TvShell.kt")
        assertTrue(
            "TvShell must provide the safe frame",
            shell.contains("LocalTvSafeFrame provides safeFrame")
        )
        assertTrue(
            "TvShell must derive the frame from the window + the stored margin",
            shell.contains("TvSafeFrame.of(") &&
                shell.contains("SafeMargins.storedDp(context)")
        )
        assertTrue(
            "the bar must float at the frame's left line + the float margin",
            shell.contains("Alignment.CenterStart") &&
                shell.contains("start = safeFrame.insetHDp.dp +") &&
                shell.contains("TvRailSpec.FLOAT_MARGIN")
        )
    }

    private fun sourceOf(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (candidate in listOf(
                File(dir, "src/main/java/com/xanyme/app/$relative"),
                File(dir, "app/src/main/java/com/xanyme/app/$relative")
            )) {
                if (candidate.exists()) return candidate.readText()
            }
            dir = dir.parentFile
        }
        throw AssertionError("source not found: $relative")
    }
}
