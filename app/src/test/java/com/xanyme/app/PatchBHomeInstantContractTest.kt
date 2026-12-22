package com.xanyme.app

import com.xanyme.app.data.HomeRowFreshness
import com.xanyme.app.ui.tv.TvEnterIntent
import com.xanyme.app.ui.tv.TvRailAction
import com.xanyme.app.ui.tv.TvRailKey
import com.xanyme.app.ui.tv.tvRailAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Patch B (1.22.68 diagnosis §2 + owner TV verdict):
 * Home instant — tab saveState/restoreState helper,
 * per-row freshness, cached rows never skeleton, disk
 * snapshot stale-while-revalidate, split primaries /
 * lean deferred, poster prefetch never starves visible,
 * sync/enrichment deferred, cheap glow/ring — and TV
 * Home reachable: OK/Right enter content at the same
 * place, incoming-only tab fade (no dual-tree ghost,
 * no zoom), focus never trapped on the Home door.
 * Pure policy driven directly; source contracts pin
 * the wiring. Phone+TV device proof still owed.
 */
class PatchBHomeInstantContractTest {

    private val window = 30L * 60L * 1000L
    private val now = 1_700_000_000_000L

    // ---- per-row freshness ----

    @Test
    fun oneFailedRowDoesNotPoisonFreshNeighbours() {
        val wanted = setOf("trending", "airing", "genre:Action")
        val succeeded = mapOf(
            "trending" to now - 60_000L,
            "airing" to now - 60_000L,
            "genre:Action" to now - 60_000L
        )
        // Only the failed row reloads on return.
        assertEquals(
            setOf("genre:Action"),
            HomeRowFreshness.staleRows(
                wanted, succeeded, setOf("genre:Action"),
                now, window
            )
        )
        assertFalse(
            HomeRowFreshness.isFresh(
                wanted, succeeded, setOf("genre:Action"),
                now, window
            )
        )
        assertTrue(
            HomeRowFreshness.isFresh(
                wanted, succeeded, emptySet(), now, window
            )
        )
    }

    @Test
    fun expiredOrNeverLoadedRowsAreStaleAlone() {
        val wanted = setOf("trending", "airing", "season")
        val succeeded = mapOf(
            "trending" to now - window - 1L,
            "airing" to now - 1_000L
            // season never loaded
        )
        assertEquals(
            setOf("trending", "season"),
            HomeRowFreshness.staleRows(
                wanted, succeeded, emptySet(), now, window
            )
        )
    }

    // ---- TV Home reachable ----

    @Test
    fun okOnHomeDoorEntersHomeContentSamePlace() {
        val routes = listOf(
            "home", "search", "installed", "library",
            "history", "downloads", "schedule", "settings"
        )
        // The dead Stay is gone: OK enters Home RESTORE.
        assertEquals(
            TvRailAction.EnterPage(
                "home", TvEnterIntent.RESTORE
            ),
            tvRailAction(routes, "home", 0, TvRailKey.CENTRE)
        )
        // Right from any door enters the showing page
        // (Home) at the same place; Left stays on rail.
        for (i in routes.indices) {
            assertEquals(
                TvRailAction.EnterPage(
                    "home", TvEnterIntent.RESTORE
                ),
                tvRailAction(routes, "home", i, TvRailKey.RIGHT)
            )
            assertEquals(
                TvRailAction.Stay,
                tvRailAction(routes, "home", i, TvRailKey.LEFT)
            )
        }
        // OK on Home from another page navigates Home.
        assertEquals(
            TvRailAction.Navigate("home", armFreshTop = false),
            tvRailAction(routes, "installed", 0, TvRailKey.CENTRE)
        )
    }

    // ---- source contracts ----

    private fun sourceText(path: String): String {
        val file = listOf(
            File(path),
            File("app/$path"),
            File("../$path")
        ).firstOrNull { it.isFile }
            ?: error("missing source $path")
        return file.readText()
    }

    @Test
    fun tabHelperSavesAndRestoresEveryDoor() {
        val main = sourceText(
            "src/main/java/com/xanyme/app/MainActivity.kt"
        )
        assertTrue(main.contains("fun navigateTab(route: String)"))
        // 1.22.72: doors live in TabStage, out of NavHost.
        // A door tap retargets the stage; from a drill it
        // first pops back to the stage. Each tab's place
        // is kept by the stage's SaveableStateHolder, not
        // by NavHost saveState/restoreState any more.
        assertTrue(main.contains("if (route !in TAB_ROUTES)"))
        assertTrue(main.contains("selectedTab = route"))
        assertTrue(
            main.contains("navController.popBackStack(\"tabs\", false)")
        )
        assertTrue(main.contains("launchSingleTop = true"))
        assertFalse(
            main.contains("popUpTo(\"home\") { saveState = true }")
        )
        assertFalse(main.contains("restoreState = true"))
        val stage = sourceText(
            "src/main/java/com/xanyme/app/ui/components/" +
                "TabStage.kt"
        )
        assertTrue(stage.contains("rememberSaveableStateHolder()"))
        assertTrue(stage.contains("holder.SaveableStateProvider(route)"))
        // Settings place foundation rides the helper.
        val settingsTv = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "SettingsTv.kt"
        )
        assertTrue(
            settingsTv.contains(
                "var page by rememberSaveable"
            )
        )
    }

    @Test
    fun homePaintsHeldRowsAndSplitsLoad() {
        val home = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "HomeScreen.kt"
        )
        // Cached/snapshot rows never skeleton.
        assertTrue(home.contains("!HomeStateCache.hasCachedRows()"))
        // Disk snapshot seed + save, stale-only reload.
        assertTrue(home.contains("HomeSnapshotStore"))
        assertTrue(home.contains("HomeStateCache.staleRows(wantedRows)"))
        // Primaries first, deferred lean second.
        assertTrue(
            home.contains("HOME_GENRES, stalePrimaries, false")
        )
        assertTrue(
            home.contains("HOME_GENRES, staleDeferred, true")
        )
        // A failed alias never publishes empty over cache.
        assertTrue(home.contains("if (key !in fast.failed)"))
        // Sync + CW enrichment yield the rate gate.
        assertTrue(home.contains("delay(3_000L)"))
        assertTrue(home.contains("delay(1_500L)"))
        // Recommendations remembered, not rebuilt per frame.
        assertTrue(
            home.contains("val visibleRecommendations = remember(")
        )
        val api = sourceText(
            "src/main/java/com/xanyme/app/data/AniListApi.kt"
        )
        assertTrue(api.contains("leanFields: Boolean = false"))
    }

    @Test
    fun posterPrefetchAndGlowStayCheap() {
        val common = sourceText(
            "src/main/java/com/xanyme/app/ui/components/" +
                "Common.kt"
        )
        // Prefetch skips the visible screenful, capped.
        assertTrue(common.contains("skip: Int = 0"))
        assertTrue(common.contains("const val MAX_IN_FLIGHT = 8"))
        // Ring path cached; glow elevation capped.
        assertTrue(common.contains("drawWithCache"))
        assertTrue(
            common.contains("elevation.coerceAtMost(10.dp)")
        )
        // Entry freeze snaps focus grow (no zoom read).
        assertTrue(common.contains("object TvEntryMotionFreeze"))
    }

    @Test
    fun tvTabTransitionIsIncomingOnly() {
        val main = sourceText(
            "src/main/java/com/xanyme/app/MainActivity.kt"
        )
        // 1.22.72: tabs switch in TabStage (TV Auto cuts
        // instantly, focus ring never waits); NavHost
        // holds drills and its exit always cuts, so the
        // old page never prints through (Sources -> any).
        assertTrue(main.contains("{ EnterTransition.None }"))
        assertTrue(main.contains("{ ExitTransition.None }"))
        assertTrue(main.contains("TabStage("))
        assertTrue(main.contains("startDestination = \"tabs\""))
    }
}
