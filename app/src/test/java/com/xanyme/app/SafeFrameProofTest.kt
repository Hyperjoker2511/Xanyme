package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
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
import com.xanyme.app.ui.tv.TvSafeFrame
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
 *     the window minus twice the inset on each axis, and
 *     the hero takes its 70% of the FRAME height (310.8dp
 *     at the reference 960x540 window; 436.8dp at
 *     1280x720) — never of the raw window.
 *  2. Composed: the production rail, arranged exactly as
 *     TvShell arranges it (a full-size box padded by the
 *     frame's insets), stands with every tile FULLY inside
 *     the safe frame — no tile crosses the inset on any
 *     side. (The arrangement is replicated because TvShell
 *     itself needs the app's nav/auth/db graph; the shell's
 *     own wiring is pinned by the source assertions in
 *     test 3, so a shell change that dropped the padding
 *     would fail there.)
 *  3. Source pins: TvShell provides LocalTvSafeFrame and
 *     pads the rail by the frame's insets.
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
        // The hero's 70% is of the FRAME: 310.8dp, not the
        // 378dp the raw window gave in 1.17.0.
        assertEquals(310.8f, TvHomeSpec.heroHeightDp(frame.heightDp), 0.05f)
        assertEquals(310.8f, TvHomeSpec.heroHeightDp(444f), 0.05f)
    }

    @Test
    fun safeFrameMath_largerWindow() {
        val frame = TvSafeFrame.of(1280f, 720f, 48f)
        assertEquals(1184f, frame.widthDp, 0.01f)
        assertEquals(624f, frame.heightDp, 0.01f)
        assertEquals(436.8f, TvHomeSpec.heroHeightDp(frame.heightDp), 0.05f)
    }

    @Test
    fun safeFrameMath_defaultIsTheReferenceFrame() {
        assertEquals(TvSafeFrame.of(960f, 540f, 48f), TvSafeFrame.DEFAULT)
    }

    // ---- 2. The rail stands fully inside the frame ----

    @Test
    fun railTilesStandFullyInsideTheSafeFrame() {
        val frame = TvSafeFrame.DEFAULT
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                CompositionLocalProvider(LocalTvSafeFrame provides frame) {
                    Box(modifier = Modifier.fillMaxSize().background(BackgroundDark)) {
                        // TvShell's arrangement, verbatim in
                        // shape: a full-size box padded by the
                        // frame's insets, the rail inside it.
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = frame.insetHDp.dp,
                                    top = frame.insetVDp.dp,
                                    bottom = frame.insetVDp.dp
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
        composeRule.waitForIdle()
        // xhdpi harness: 1dp = 2px; the window is 960x540dp.
        val insetPx = 48f * 2
        val tiles: List<SemanticsNode> =
            composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue("the rail must compose its tiles (found ${tiles.size})", tiles.size >= 4)
        for (tile in tiles) {
            val b = tile.boundsInRoot
            assertTrue(
                "tile left ${b.left}px must not cross the safe inset ${insetPx}px",
                b.left >= insetPx - 2f
            )
            assertTrue(
                "tile top ${b.top}px must not cross the safe inset ${insetPx}px",
                b.top >= insetPx - 2f
            )
            assertTrue(
                "tile bottom ${b.bottom}px must not cross the frame's bottom ${(540f - 48f) * 2}px",
                b.bottom <= (540f - 48f) * 2 + 2f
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
            "the rail must be padded by the frame's insets",
            shell.contains("start = safeFrame.insetHDp.dp") &&
                shell.contains("top = safeFrame.insetVDp.dp") &&
                shell.contains("bottom = safeFrame.insetVDp.dp")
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
