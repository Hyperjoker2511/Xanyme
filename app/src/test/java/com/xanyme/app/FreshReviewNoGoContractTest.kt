package com.xanyme.app

import com.xanyme.app.data.HomeRowFreshness
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.TitleMatcher
import com.xanyme.app.data.capResumeEpisode
import com.xanyme.app.ui.screens.SettingsPlaceMemory
import com.xanyme.app.ui.screens.TV_SETTINGS_RESTORE_CLAIM_MS
import com.xanyme.app.ui.theme.MotionPolicy
import com.xanyme.app.ui.tv.tvRailActivationAllowed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Fresh-review NO-GO fixes: seed must not decide the
 * Resume episode (DB refresh on Details entry, fast ep
 * capped like the session road, matcher Found total-age
 * cap), hide-adult clears Home cache + snapshot (save
 * filters too), TV Settings restore bounded with a
 * first-row fallback on stable row ids, entrance alpha
 * visible floors (TV ring readable, OK never unseen),
 * and the P2 set: direct-road short budget, picker
 * sheet tap-through, extraSmall 10 dp, snapshot seed
 * off main / async paint, future stamps stale, Home OK
 * guard never swallowing a deliberate hero OK.
 * Pure decisions driven directly; wiring source-traced.
 * Static only — device proof still owed.
 */
class FreshReviewNoGoContractTest {

    private fun mainRoot(): File {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        return roots.firstOrNull { it.exists() } ?: roots[0]
    }

    private fun src(path: String): String =
        File(mainRoot(), path).readText()

    // ---- P1-1 seed / Resume episode ----

    @Test
    fun fastResumeEpisodeCappedLikeSession() {
        // Finished show: watched == total, next asks
        // total+1 — capped back to the proven max.
        assertEquals(12, capResumeEpisode(13, 12))
        assertEquals(12, capResumeEpisode(12, 12))
        assertEquals(5, capResumeEpisode(5, 12))
        // No proven max (releasing show, nothing landed):
        // the episode stands — it may have just aired.
        assertEquals(13, capResumeEpisode(13, null))
        assertEquals(13, capResumeEpisode(13, 0))
        assertEquals(1, capResumeEpisode(0, 12))
    }

    @Test
    fun matcherFoundTotalAgeCapAndFutureStale() {
        val now = 1_700_000_000_000L
        val ttl = TitleMatcher.CACHE_TTL_MS
        val cap = TitleMatcher.FOUND_TOTAL_AGE_CAP_MS
        // Fresh Found, touched just now: usable.
        assertTrue(
            TitleMatcher.cacheUsable(now - ttl, now, now, true)
        )
        // Touched just now but FIRST stored past the
        // total-age cap: refetch — new episodes appear.
        assertFalse(
            TitleMatcher.cacheUsable(
                now - cap - 1L, now, now, true
            )
        )
        // Exactly at the cap still serves.
        assertTrue(
            TitleMatcher.cacheUsable(now - cap, now, now, true)
        )
        // NotFound has no total-age cap, only the touch TTL.
        assertTrue(
            TitleMatcher.cacheUsable(
                now - cap - ttl, now, now, false
            )
        )
        assertFalse(
            TitleMatcher.cacheUsable(
                now - ttl - 1L, now - ttl - 1L, now, false
            )
        )
        // Future stamps (clock skew) are stale.
        assertFalse(
            TitleMatcher.cacheUsable(now + 60_000L, now, now, true)
        )
        assertFalse(
            TitleMatcher.cacheUsable(now, now + 60_000L, now, true)
        )
    }

    @Test
    fun seedCarriesNoWatchedOrProgress() {
        val details = src("ui/screens/DetailsScreen.kt")
        val seed = details.substringAfter(
            "internal data class DetailsSeed("
        ).substringBefore(")")
        assertFalse(seed.contains("watchedEp"))
        assertFalse(seed.contains("epProgress"))
        // Entry DB refresh in its own effect, and the
        // fast road caps through the shared helper.
        assertTrue(details.contains("Entry DB refresh"))
        assertTrue(details.contains("db.progress().forMedia(mediaId)"))
        assertTrue(details.contains("capResumeEpisode("))
    }

    // ---- P1-2 hide adult ----

    @Test
    fun hideAdultClearsHomeCacheAndSnapshot() {
        val store = src("ui/theme/AppearanceStore.kt")
        val setter = store.substringAfter(
            "fun setHideAdult("
        ).substringBefore("fun setEpisodeStyle(")
        assertTrue(setter.contains("clearCatalogueRows()"))
        assertTrue(setter.contains("HomeSnapshotStore.clear("))
        val home = src("ui/screens/HomeScreen.kt")
        assertTrue(home.contains("fun clearCatalogueRows()"))
        // Save filters too, and a queued save cannot
        // resurrect rows after a flip.
        assertTrue(home.contains("hideAdult = hideAdultAtSave"))
        val snapshot = src("data/HomeSnapshot.kt")
        assertTrue(snapshot.contains("fun clear(context: Context)"))
        assertTrue(
            snapshot.contains("filter { !hideAdult || !it.isAdult }")
        )
    }

    // ---- P1-3 TV Settings restore ----

    @Test
    fun tvSettingsRestoreBoundedStableIdFallback() {
        assertTrue(TV_SETTINGS_RESTORE_CLAIM_MS <= 600L)
        val tv = src("ui/screens/SettingsTv.kt")
        // Stable row id, never title matching.
        assertTrue(tv.contains("val rowId: String?"))
        assertTrue(tv.contains("rowId = \"source:\${source.id}\""))
        assertTrue(tv.contains("tvFocusedRowIdByPage"))
        assertFalse(tv.contains("title == restore.title"))
        // Bounded claim + first-row fallback gate.
        assertTrue(tv.contains("pageFallbackGate"))
        assertTrue(tv.contains("TV_SETTINGS_RESTORE_CLAIM_MS"))
        assertFalse(tv.contains("pageGate.claim()"))
        assertFalse(tv.contains("currentGate.claim()"))
    }

    // ---- P1-4 entrance alpha floors ----

    @Test
    fun entranceAlphaVisibleFloors() {
        // Frame one is visible on both faces; TV higher
        // so the focus ring reads at 10 feet.
        assertEquals(
            MotionPolicy.ENTRANCE_ALPHA_FLOOR_TV,
            MotionPolicy.entranceAlpha(0f, true), 0.001f
        )
        assertEquals(
            MotionPolicy.ENTRANCE_ALPHA_FLOOR_PHONE,
            MotionPolicy.entranceAlpha(0f, false), 0.001f
        )
        assertTrue(
            MotionPolicy.ENTRANCE_ALPHA_FLOOR_TV >
                MotionPolicy.ENTRANCE_ALPHA_FLOOR_PHONE
        )
        assertTrue(MotionPolicy.ENTRANCE_ALPHA_FLOOR_PHONE > 0f)
        assertEquals(
            1f, MotionPolicy.entranceAlpha(1f, true), 0.001f
        )
        assertEquals(
            MotionPolicy.STAGGER_ALPHA_FLOOR,
            MotionPolicy.staggerAlpha(0f), 0.001f
        )
        assertTrue(MotionPolicy.STAGGER_ALPHA_FLOOR > 0f)
        assertEquals(
            1f, MotionPolicy.staggerAlpha(1f), 0.001f
        )
        // 1.22.72 deleted the nested entrances outright:
        // in-place swaps and card stagger are identity
        // modifiers, so content is opaque (alpha 1) from
        // frame one — stronger than the old visible floor,
        // and no initialAlpha ramp remains to print
        // through. (Overlay/HUD fade is a different
        // surface, over video/page, not a page entrance.)
        val motion = src("ui/theme/Motion.kt")
        assertTrue(motion.contains("fun Modifier.motionIncoming("))
        // 1.22.73 Premium Spring: inner life back as
        // transform-only rise on one entrance clock,
        // alpha never touched (opaque from frame one).
        assertTrue(motion.contains("alpha never"))
        assertTrue(motion.contains("LocalEntranceClock"))
        // Home face: OK consumed only while fully covered,
        // content rests opaque under the face (only the
        // face fades), so the reveal is readable at once.
        val home = src("ui/screens/HomeScreen.kt")
        assertTrue(home.contains("isOk && showFace && !faceFading"))
        assertTrue(
            home.contains("content rests opaque under the opaque")
        )
    }

    // ---- P2 set ----

    @Test
    fun directRoadShortBudgetBeforeFallback() {
        assertEquals(
            StreamWalkPolicy.DIRECT_ROAD_MANUAL_MS,
            StreamWalkPolicy.directRoadBudgetMs(true)
        )
        assertEquals(
            StreamWalkPolicy.DIRECT_ROAD_BACKGROUND_MS,
            StreamWalkPolicy.directRoadBudgetMs(false)
        )
        // Short: well inside the resolve deadline, so the
        // fallback keeps real room.
        assertTrue(
            StreamWalkPolicy.DIRECT_ROAD_MANUAL_MS <
                StreamWalkPolicy.RESOLVE_TOTAL_MANUAL_MS / 2
        )
        val logic = src("ui/screens/PlayerLogic.kt")
        assertTrue(logic.contains("directRoadBudgetMs(manual)"))
        // Deadline counts the direct road's time.
        val directAt = logic.indexOf("directRoadBudgetMs(manual)")
        val startedAt = logic.indexOf(
            "val resolveStartedAt = System.currentTimeMillis()"
        )
        assertTrue(startedAt in 0 until directAt)
    }

    @Test
    fun pickerSheetTapThroughAndExtraSmall() {
        val motion = src("ui/theme/Motion.kt")
        assertTrue(motion.contains("detectTapGestures { }"))
        val theme = src("ui/theme/Theme.kt")
        assertTrue(
            theme.contains(
                "extraSmall = RoundedCornerShape(10.dp)"
            )
        )
    }

    @Test
    fun snapshotSeedOffMainAsyncPaint() {
        val home = src("ui/screens/HomeScreen.kt")
        val seedAt = home.indexOf("Disk snapshot seed")
        val seedBlock = home.substring(
            seedAt, minOf(home.length, seedAt + 4_000)
        )
        assertTrue(seedBlock.contains("LaunchedEffect(Unit)"))
        assertTrue(seedBlock.contains("Dispatchers.IO"))
        // No synchronous remember{} file read remains.
        assertFalse(
            home.contains(
                "Synchronous by design"
            )
        )
    }

    @Test
    fun futureStampsAreStale() {
        val now = 1_700_000_000_000L
        val window = 30L * 60L * 1000L
        assertEquals(
            setOf("trending"),
            HomeRowFreshness.staleRows(
                setOf("trending"),
                mapOf("trending" to now + 60_000L),
                emptySet(), now, window
            )
        )
        SettingsPlaceMemory.clear()
        SettingsPlaceMemory.noteLeft(now + 60_000L)
        assertTrue(SettingsPlaceMemory.isExpired(now))
        SettingsPlaceMemory.clear()
        val snapshot = src("data/HomeSnapshot.kt")
        assertTrue(
            snapshot.contains("at in 1..System.currentTimeMillis()")
        )
    }

    @Test
    fun homeOkGuardNeverSwallowsDeliberateHeroOk() {
        // Leaked navigating press: no fresh down after
        // the rail arm — blocked inside the window.
        assertFalse(tvRailActivationAllowed(1_000L, 0L, 1_500L))
        assertFalse(tvRailActivationAllowed(1_000L, 900L, 1_500L))
        // Deliberate hero OK: fresh down after the arm —
        // allowed at once, however soon.
        assertTrue(tvRailActivationAllowed(1_000L, 1_300L, 1_450L))
        // Window passed: allowed with no press identity.
        assertTrue(tvRailActivationAllowed(1_000L, 0L, 2_500L))
        // Never armed: never blocks.
        assertTrue(tvRailActivationAllowed(0L, 0L, 500L))
        val main = src("MainActivity.kt")
        assertTrue(main.contains("freshPressAfter("))
        val shell = src("ui/tv/TvShell.kt")
        assertTrue(shell.contains("TvRailPressGuard.noteCentreDown()"))
    }
}
