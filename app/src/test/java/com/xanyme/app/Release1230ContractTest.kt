package com.xanyme.app

import com.xanyme.app.data.UpdateNotice
import com.xanyme.app.ui.theme.MotionMode
import com.xanyme.app.ui.theme.MotionPolicy
import com.xanyme.app.ui.theme.TabTransitionKind
import com.xanyme.app.ui.tv.TvClaimOrigin
import com.xanyme.app.ui.tv.tvPreferredGraceMs
import com.xanyme.app.ui.tv.tvRestorePendingMs
import com.xanyme.app.ui.tv.tvShouldClaimHostLastResort
import com.xanyme.app.ui.screens.heroIndexFor
import com.xanyme.app.ui.tv.TV_ARRIVAL_DEADLINE_MS
import com.xanyme.app.ui.tv.tvArrivalWindowOpen
import com.xanyme.app.ui.tv.tvShouldPreemptEnterOnRepress
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.23.0 focused contracts only: TV arrival-focus law,
 * hero auto-advance, spatial page transition, update
 * sheet logic. Playback/Resume/subtitle/Quality keep
 * their existing contract suites; this build does not
 * touch those roads.
 */
class Release1230ContractTest {

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        return File(root, path).readText()
    }

    @Test fun arrivalGraceIsShortOnRail() {
        assertEquals(
            400L,
            tvPreferredGraceMs(
                TvClaimOrigin.ARRIVAL,
                railFocused = true,
                fallbackAttached = true
            )
        )
        assertEquals(
            700L,
            tvPreferredGraceMs(
                TvClaimOrigin.ARRIVAL,
                railFocused = true,
                fallbackAttached = false
            )
        )
        // Explicit enter keeps the long same-place grace.
        assertEquals(
            2_500L,
            tvPreferredGraceMs(
                TvClaimOrigin.EXPLICIT,
                railFocused = true,
                fallbackAttached = true
            )
        )
        // Focus nowhere (cold start) keeps the long grace.
        assertEquals(
            2_500L,
            tvPreferredGraceMs(
                TvClaimOrigin.ARRIVAL,
                railFocused = false,
                fallbackAttached = false
            )
        )
        assertEquals(
            800L, tvRestorePendingMs(TvClaimOrigin.ARRIVAL)
        )
        assertEquals(
            1_600L, tvRestorePendingMs(TvClaimOrigin.EXPLICIT)
        )
    }

    @Test fun homeClaimRunsStableGraceNoCap() {
        // Copy-stable: Home supplies no grace cap to
        // the host — arrival/explicit/recovery run the
        // stable windows pinned above. The extracted
        // preferred/fallback gate vals stay, and
        // TV_HOME_CLAIM_CAP_MS now bounds only Home's
        // own entry scrolls / restore attach waits.
        val home = src("ui/screens/HomeScreen.kt")
        assertFalse(home.contains("preferredGraceCapMs"))
        assertFalse(home.contains("homeReturnPending"))
        assertTrue(home.contains("TV_HOME_CLAIM_CAP_MS"))
        assertTrue(home.contains("homePreferredGate"))
        assertTrue(home.contains("homeFallbackGate"))
        assertTrue(
            home.contains(
                "firstRowEntryTarget?.isAttached == true"
            )
        )
        // Host is the stable claim machine: timeout
        // auto-recovery mint (bounded to one per
        // entry), no rail landing, no settled-token
        // block, no force-fallback, no cap plumbing.
        val host = src("ui/tv/TvFocusHost.kt")
        assertFalse(host.contains("preferredGraceCapMs"))
        assertFalse(host.contains("landRailAfterTimeout"))
        assertFalse(host.contains("settledToken"))
        assertFalse(host.contains("forceFallback"))
        assertFalse(host.contains("cancelClaimAndLandRail"))
        assertTrue(host.contains("autoRecoveryToken"))
        assertTrue(
            host.contains("requestAutoRecoveryAfterTimeout")
        )
        // Shell preview observes only: recovery mint
        // on a focus-nowhere press, never consumed,
        // never a claim cancel.
        val shell = src("ui/tv/TvShell.kt")
        assertTrue(shell.contains("tvShouldRecoverFocus("))
        assertTrue(shell.contains("requestRecoveryEnter("))
        assertFalse(shell.contains("cancelClaimAndLandRail"))
    }

    @Test fun noLateHostJumpWhileRailFocused() {
        fun decide(windowOpen: Boolean) =
            tvShouldClaimHostLastResort(
                overlayOpen = false,
                externalFocusHeld = false,
                cancelledByUser = false,
                restorePending = false,
                namedRungAvailable = false,
                allNamedRungsSpentOrAbsent = false,
                graceExpired = true,
                origin = TvClaimOrigin.ARRIVAL,
                railFocused = true,
                arrivalWindowOpen = windowOpen
            )
        assertTrue(decide(windowOpen = true))
        assertFalse(decide(windowOpen = false))
        // Explicit Right preempts a waiting arrival claim.
        assertTrue(
            tvShouldPreemptEnterOnRepress(
                duplicateEnter = true,
                claimSpent = false,
                pageFocusObserved = false,
                origin = TvClaimOrigin.ARRIVAL
            )
        )
        assertFalse(
            tvShouldPreemptEnterOnRepress(
                duplicateEnter = true,
                claimSpent = false,
                pageFocusObserved = true,
                origin = TvClaimOrigin.ARRIVAL
            )
        )
    }

    @Test fun heroAutoAdvanceIntervals() {
        assertEquals(
            6_500L,
            MotionPolicy.heroAutoAdvanceMs(
                MotionMode.On, weakDevice = false
            )
        )
        assertEquals(
            8_000L,
            MotionPolicy.heroAutoAdvanceMs(
                MotionMode.On, weakDevice = true
            )
        )
        // Reduced / weak Auto still advances, slower.
        assertEquals(
            10_000L,
            MotionPolicy.heroAutoAdvanceMs(
                MotionMode.Reduced, weakDevice = true
            )
        )
        assertNull(
            MotionPolicy.heroAutoAdvanceMs(
                MotionMode.Off, weakDevice = false
            )
        )
        val home = src("ui/screens/HomeScreen.kt")
        assertTrue(home.contains("heroAutoAdvanceMs"))
        assertTrue(home.contains("heroFocusInside"))
        assertTrue(home.contains("selectedRoute != \"home\""))
    }

    @Test fun pageTransitionIsSpatialNotLineWipe() {
        assertEquals(
            0.985f,
            MotionPolicy.pageScale(
                0f, TabTransitionKind.Curtain
            ),
            0.0001f
        )
        assertEquals(
            1f,
            MotionPolicy.pageScale(
                1f, TabTransitionKind.Curtain
            ),
            0.0001f
        )
        assertEquals(
            1f,
            MotionPolicy.pageScale(
                0f, TabTransitionKind.Instant
            ),
            0.0001f
        )
        assertTrue(
            MotionPolicy.pageTravelDp(
                0f, TabTransitionKind.Curtain
            ) > 0f
        )
        assertEquals(
            0f,
            MotionPolicy.pageTravelDp(
                1f, TabTransitionKind.Curtain
            ),
            0.0001f
        )
        // Rounded leading edge mid-travel, square at ends.
        assertEquals(
            0f, MotionPolicy.curtainLeadingRadiusDp(0f),
            0.0001f
        )
        assertTrue(
            MotionPolicy.curtainLeadingRadiusDp(0.5f) > 20f
        )
        assertEquals(
            0f, MotionPolicy.curtainLeadingRadiusDp(1f),
            0.0001f
        )
        val stage = src("ui/components/TabStage.kt")
        assertTrue(stage.contains("curtainLeadingRadiusDp"))
        assertTrue(stage.contains("pageScale"))
        assertTrue(stage.contains("baseDimAlpha"))
    }

    @Test fun updateSheetLogic() {
        assertTrue(
            UpdateNotice.isNewerVersion("v1.23.0", "1.22.18")
        )
        assertFalse(
            UpdateNotice.isNewerVersion("1.23.0", "1.23.0")
        )
        val notes = UpdateNotice.cleanReleaseNotes(
            """
            ## What's new
            ### Fixes
            - **Hero** changes by itself now
            - Page changes feel smoother
            - Download https://example.com/Xanyme.apk
            - SHA-256 abc debug proof build
            """.trimIndent()
        )
        assertEquals(
            listOf(
                "Hero changes by itself now",
                "Page changes feel smoother"
            ),
            notes
        )
        val gh =
            "https://github.com/Hyperjoker2511/Xanyme" +
                "/releases/download/v1.23.0/"
        val apk = UpdateNotice.pickApkAsset(
            listOf(
                UpdateNotice.ReleaseAsset(
                    "sources-pack.apk", gh + "sources-pack.apk", 99
                ),
                // Bigger, but debug/proof/test/unsigned
                // and a non-GitHub host never win (P1-5).
                UpdateNotice.ReleaseAsset(
                    "Xanyme-1.23.0-debug.apk",
                    gh + "Xanyme-1.23.0-debug.apk", 999
                ),
                UpdateNotice.ReleaseAsset(
                    "Xanyme-1.23.0-proof.apk",
                    gh + "Xanyme-1.23.0-proof.apk", 998
                ),
                UpdateNotice.ReleaseAsset(
                    "Xanyme-1.23.0-test.apk",
                    gh + "Xanyme-1.23.0-test.apk", 997
                ),
                UpdateNotice.ReleaseAsset(
                    "Xanyme-1.23.0-unsigned.apk",
                    gh + "Xanyme-1.23.0-unsigned.apk", 996
                ),
                UpdateNotice.ReleaseAsset(
                    "Xanyme-1.23.0.apk",
                    "https://example.com/Xanyme-1.23.0.apk",
                    995
                ),
                // Exact version name beats a larger
                // other-version Xanyme APK.
                UpdateNotice.ReleaseAsset(
                    "Xanyme-1.22.0.apk",
                    gh + "Xanyme-1.22.0.apk", 500
                ),
                UpdateNotice.ReleaseAsset(
                    "Xanyme-1.23.0.apk",
                    gh + "Xanyme-1.23.0.apk", 10
                ),
                UpdateNotice.ReleaseAsset(
                    "notes.txt", gh + "notes.txt", 10
                )
            ),
            version = "v1.23.0"
        )
        assertEquals("Xanyme-1.23.0.apk", apk?.name)
        assertEquals(gh + "Xanyme-1.23.0.apk", apk?.url)
        assertTrue(
            UpdateNotice.isGitHubDownloadUrl(
                gh + "Xanyme-1.23.0.apk"
            )
        )
        assertFalse(
            UpdateNotice.isGitHubDownloadUrl(
                "https://github.com.evil.example/x.apk"
            )
        )
        assertFalse(
            UpdateNotice.isGitHubDownloadUrl(
                "http://github.com/x.apk"
            )
        )
        assertTrue(
            UpdateNotice.isSnoozed("1.23.0", 2000L, "1.23.0", 1000L)
        )
        assertFalse(
            UpdateNotice.isSnoozed("1.23.0", 2000L, "1.24.0", 1000L)
        )
        assertFalse(
            UpdateNotice.isSnoozed("1.23.0", 2000L, "1.23.0", 3000L)
        )
        val sheet = src("ui/components/UpdateSheet.kt")
        assertTrue(sheet.contains("Download & Install"))
        assertTrue(sheet.contains("\"Later\""))
        assertTrue(sheet.contains("What's new"))
    }

    @Test fun heroPlaceSurvivesScrollAndTabReturn() {
        val ids = listOf(10, 20, 30, 40)
        // Same anime by id, even after the list reorders.
        assertEquals(2, heroIndexFor(ids, 30, 0))
        assertEquals(
            0, heroIndexFor(listOf(30, 10, 20), 30, 2)
        )
        // Saved anime gone: saved index, clamped.
        assertEquals(1, heroIndexFor(ids, 99, 1))
        assertEquals(3, heroIndexFor(ids, null, 99))
        assertEquals(0, heroIndexFor(emptyList(), 30, 2))
        val home = src("ui/screens/HomeScreen.kt")
        // Phone index hoisted above the LazyColumn and
        // written through to the cache; TV likewise.
        assertTrue(home.contains("phoneHeroSafeIndex"))
        assertTrue(home.contains("HomeStateCache.phoneHeroMediaId"))
        assertTrue(home.contains("HomeStateCache.tvHeroMediaId"))
        assertFalse(
            home.contains(
                "var heroIndex by remember { mutableStateOf(0) }"
            )
        )
        // Next hero art preloads on both faces.
        assertTrue(home.contains("phoneNextHero"))
        assertTrue(home.contains("allowWeak = true"))
    }

    @Test fun heroTextOpaqueAndNoPlaceholderTitle() {
        val home = src("ui/screens/HomeScreen.kt")
        // Copy alpha fade deleted: text opaque always.
        assertFalse(home.contains("titleIn"))
        assertFalse(home.contains("metaIn"))
        // Hero art paints no placeholder title (phone
        // + TV); poster cards keep theirs.
        assertEquals(
            2, home.split("title = \"\"").size - 1
        )
        assertTrue(home.contains("title = media.titleText()"))
        val tvMotion = src("ui/tv/TvMotion.kt")
        assertTrue(tvMotion.contains("initialAlpha = 1f"))
    }

    @Test fun freshReviewNoGoFixes() {
        val home = src("ui/screens/HomeScreen.kt")
        // P0: TV rotation relaunches per hero place —
        // keyed on index/id, one delay, no while-loop
        // capturing a stale index (stuck after one step).
        assertTrue(home.contains("heroSafeIndex, hero?.id,"))
        assertFalse(
            home.contains(
                "while (true) {\n            delay(intervalMs)"
            )
        )
        // P1: phone touching resets on hero disposal
        // and when scrolled away, never sticks true.
        assertTrue(
            home.contains(
                "onDispose { onTouchingChanged(false) }"
            )
        )
        assertTrue(
            home.contains(
                "if (!phoneHeroVisible) " +
                    "phoneHeroTouching = false"
            )
        )
        // P2: preload gated — TV heroEnabled + not Off,
        // phone visible + interval present (not Off).
        assertTrue(home.contains("tvHeroPreloadOn"))
        assertTrue(
            home.contains(
                "DisposableEffect(nextHero?.id, tvHeroPreloadOn)"
            )
        )
        assertTrue(home.contains("phoneHeroIntervalMs != null"))
        val host = src("ui/tv/TvFocusHost.kt")
        // P1: any mint consumes the pending suppress;
        // only a matching arrival cancels its token.
        assertTrue(host.contains("val suppressThisArrival ="))
        assertTrue(
            host.split("pendingSuppressRoute = null").size - 1 >= 4
        )
    }

    @Test fun arrivalLatencyBounded() {
        // Rail-focused arrival may land inside the
        // deadline, never after it (stand down, rail
        // stays viewer-controlled).
        assertTrue(
            tvArrivalWindowOpen(
                TvClaimOrigin.ARRIVAL, railFocused = true,
                nowMs = 1_000L + TV_ARRIVAL_DEADLINE_MS,
                tokenMintedAtMs = 1_000L
            )
        )
        assertFalse(
            tvArrivalWindowOpen(
                TvClaimOrigin.ARRIVAL, railFocused = true,
                nowMs = 1_001L + TV_ARRIVAL_DEADLINE_MS,
                tokenMintedAtMs = 1_000L
            )
        )
        assertTrue(TV_ARRIVAL_DEADLINE_MS <= 1_000L)
    }
}
