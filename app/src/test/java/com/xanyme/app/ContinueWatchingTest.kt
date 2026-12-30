package com.xanyme.app

import com.xanyme.app.data.CwKind
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.WatchProgress
import com.xanyme.app.data.deriveContinueWatching
import com.xanyme.app.data.effectiveWatchStatus
import com.xanyme.app.data.partialCompletedHeal
import com.xanyme.app.ui.screens.phoneDetailsTabFontSp
import com.xanyme.app.ui.screens.phoneDetailsTabWeight
import com.xanyme.app.ui.screens.tvDetailsBringIntoViewDistance
import com.xanyme.app.ui.screens.tvDetailsBringIntoViewScrollMs
import com.xanyme.app.ui.screens.tvRangeRailScrollTarget
import com.xanyme.app.data.parseMalUpdatedAt
import com.xanyme.app.data.primaryTrackerWarning
import com.xanyme.app.ui.screens.cwCardLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Tracker-first Continue Watching: the synced library
 *  derives the row, local progress only refines it, and the
 *  labels never claim a position travelled. */
class ContinueWatchingTest {

    private fun entry(
        id: Int,
        status: String = "WATCHING",
        watched: Int = 5,
        total: Int? = 12,
        lastWatched: Long = 1_000L
    ) = LibraryEntry(
        mediaId = id, title = "Show $id", coverUrl = null,
        status = status, watchedEpisode = watched,
        totalEpisodes = total, lastWatched = lastWatched,
        updatedAt = lastWatched
    )

    private fun progress(
        id: Int, episode: Int, positionMs: Long,
        durationMs: Long = 1_440_000L, updatedAt: Long = 2_000L
    ) = WatchProgress(
        key = "$id:$episode", mediaId = id, episode = episode,
        positionMs = positionMs, durationMs = durationMs,
        updatedAt = updatedAt
    )

    @Test
    fun trackerOnlyShow_appearsAtWatchedPlusOne() {
        val out = deriveContinueWatching(listOf(entry(1)), emptyList())
        assertEquals(1, out.size)
        assertEquals(6, out[0].episode)
        assertEquals(CwKind.UP_NEXT, out[0].kind)
        assertEquals(
            "Up next E6 · from AniList",
            cwCardLabel(out[0], "AniList", tv = true)
        )
    }

    @Test
    fun exactLocalPosition_mergesAndLabelsThisDevice() {
        val out = deriveContinueWatching(
            listOf(entry(1)),
            listOf(progress(1, episode = 6, positionMs = 720_000L))
        )
        assertEquals(CwKind.EXACT_LOCAL, out[0].kind)
        assertEquals(6, out[0].episode)
        assertEquals(
            "Episode 6  •  12 min left  •  on this device",
            cwCardLabel(out[0], "AniList", tv = false)
        )
    }

    @Test
    fun finishedShows_leaveTheRow() {
        val out = deriveContinueWatching(
            listOf(
                entry(1, status = "COMPLETED", watched = 12),
                entry(2, watched = 12), // watching but at total
                entry(3, status = "PLANNING", watched = 0),
                entry(4, status = "REPEATING", watched = 3)
            ),
            emptyList()
        )
        assertEquals(listOf(4), out.map { it.mediaId })
        assertEquals(4, out[0].episode)
    }

    @Test
    fun finishedLocalEpisode_advancesToNext() {
        val out = deriveContinueWatching(
            listOf(entry(1, watched = 5)),
            listOf(progress(1, episode = 6, positionMs = 1_400_000L))
        )
        assertEquals(CwKind.UP_NEXT, out[0].kind)
        assertEquals(7, out[0].episode)
    }

    @Test
    fun dismissedCard_returnsOnlyWhenProgressAdvances() {
        val first = deriveContinueWatching(listOf(entry(1)), emptyList())
        val key = first[0].dismissKey
        assertTrue(
            deriveContinueWatching(listOf(entry(1)), emptyList(), setOf(key))
                .isEmpty()
        )
        val advanced = deriveContinueWatching(
            listOf(entry(1, watched = 6)), emptyList(), setOf(key)
        )
        assertEquals(7, advanced[0].episode)
    }

    @Test
    fun progressOnlyShow_exactLocalOnly() {
        val out = deriveContinueWatching(
            emptyList(),
            listOf(progress(9, episode = 2, positionMs = 60_000L))
        )
        assertEquals(1, out.size)
        assertEquals(CwKind.EXACT_LOCAL, out[0].kind)
    }

    @Test
    fun nonWatchingLibraryRow_progressNeverResurrects() {
        // A leftover local position must not resurrect a
        // COMPLETED / PLANNING / ON_HOLD / DROPPED row through
        // the progress-only road.
        val out = deriveContinueWatching(
            listOf(
                entry(1, status = "COMPLETED", watched = 12),
                entry(2, status = "PLANNING", watched = 0),
                entry(3, status = "ON_HOLD", watched = 4),
                entry(4, status = "DROPPED", watched = 4)
            ),
            listOf(
                progress(1, episode = 12, positionMs = 60_000L),
                progress(2, episode = 1, positionMs = 60_000L),
                progress(3, episode = 5, positionMs = 60_000L),
                progress(4, episode = 5, positionMs = 60_000L)
            )
        )
        assertTrue(out.isEmpty())
    }

    @Test
    fun watchingZero_neverFloodsUpNext_exactOnly() {
        val flood = (1..20).map { entry(it, watched = 0) }
        assertTrue(deriveContinueWatching(flood, emptyList()).isEmpty())
        assertTrue(
            deriveContinueWatching(
                listOf(entry(1, status = "REPEATING", watched = 0)),
                emptyList()
            ).isEmpty()
        )
        // Actually started episode 1 here: exact resume earns
        // the card even at watched 0.
        val exact = deriveContinueWatching(
            listOf(entry(1, watched = 0)),
            listOf(progress(1, episode = 1, positionMs = 60_000L))
        )
        assertEquals(1, exact.size)
        assertEquals(CwKind.EXACT_LOCAL, exact[0].kind)
        assertEquals(1, exact[0].episode)
    }

    @Test
    fun rewatchResume_staleCyclePositionNeverHijacks() {
        // REPEATING at 3: the old cycle's final-episode
        // position is stale; the rewatch resumes at E4, exact
        // when E4 has a position here.
        val exact = deriveContinueWatching(
            listOf(entry(1, status = "REPEATING", watched = 3)),
            listOf(
                progress(1, episode = 12, positionMs = 60_000L, updatedAt = 9_000L),
                progress(1, episode = 4, positionMs = 120_000L, updatedAt = 2_000L)
            )
        )
        assertEquals(CwKind.EXACT_LOCAL, exact[0].kind)
        assertEquals(4, exact[0].episode)

        val upNext = deriveContinueWatching(
            listOf(entry(1, status = "REPEATING", watched = 3)),
            listOf(progress(1, episode = 12, positionMs = 1_400_000L))
        )
        assertEquals(CwKind.UP_NEXT, upNext[0].kind)
        assertEquals(4, upNext[0].episode)
    }

    @Test
    fun exactDismissal_positionAdvanceEarnsCardBack() {
        val first = deriveContinueWatching(
            listOf(entry(1)),
            listOf(progress(1, episode = 6, positionMs = 600_000L))
        )
        val key = first[0].dismissKey
        assertTrue(
            deriveContinueWatching(
                listOf(entry(1)),
                listOf(progress(1, episode = 6, positionMs = 600_000L)),
                setOf(key)
            ).isEmpty()
        )
        // Watched on within the same episode: new exact
        // position, card returns.
        val advanced = deriveContinueWatching(
            listOf(entry(1)),
            listOf(progress(1, episode = 6, positionMs = 900_000L)),
            setOf(key)
        )
        assertEquals(1, advanced.size)
        assertEquals(CwKind.EXACT_LOCAL, advanced[0].kind)
        // A legacy position-less dismissal is still honoured.
        assertTrue(
            deriveContinueWatching(
                listOf(entry(1)),
                listOf(progress(1, episode = 6, positionMs = 600_000L)),
                setOf("1:5:6")
            ).isEmpty()
        )
    }

    @Test
    fun primaryWarning_namesAccountsAndSignedOutPrimary() {
        assertTrue(
            primaryTrackerWarning(
                primaryIsMal = true, aniListUser = "alice", malUser = null
            ).contains("MyAnimeList is primary but not signed in")
        )
        val both = primaryTrackerWarning(
            primaryIsMal = false, aniListUser = "alice", malUser = "alice_mal"
        )
        assertTrue(both.contains("AniList: alice"))
        assertTrue(both.contains("MyAnimeList: alice_mal"))
    }

    @Test
    fun malUpdatedAt_parsesIsoAndRejectsGarbage() {
        assertTrue(parseMalUpdatedAt("2026-12-17T10:00:00+00:00") > 0L)
        assertEquals(0L, parseMalUpdatedAt(null))
        assertEquals(0L, parseMalUpdatedAt("not a date"))
    }

    @Test
    fun partialCompleted_isWatchingAndEntersCw() {
        // Watched 21 of 24 but status COMPLETED (premature
        // auto-complete): ticks/CW treat it as Watching.
        assertEquals(
            "WATCHING", effectiveWatchStatus("COMPLETED", 21, 24)
        )
        assertEquals(
            "COMPLETED", effectiveWatchStatus("COMPLETED", 24, 24)
        )
        assertEquals(
            "COMPLETED", effectiveWatchStatus("COMPLETED", 21, null)
        )
        val out = deriveContinueWatching(
            listOf(entry(1, status = "COMPLETED", watched = 21, total = 24)),
            emptyList()
        )
        assertEquals(1, out.size)
        assertEquals(22, out[0].episode)
    }

    @Test
    fun partialExact_anyEpisodePastWatched() {
        val out = deriveContinueWatching(
            listOf(entry(1, watched = 0)),
            listOf(progress(1, episode = 5, positionMs = 60_000L))
        )
        assertEquals(1, out.size)
        assertEquals(CwKind.EXACT_LOCAL, out[0].kind)
        assertEquals(5, out[0].episode)
    }

    @Test
    fun recentWatchingZero_earnsUpNext_oldDoesNot() {
        val now = 100L * 24 * 3600 * 1000
        val recent = deriveContinueWatching(
            listOf(entry(1, watched = 0, lastWatched = now - 1000)),
            emptyList(), nowMs = now
        )
        assertEquals(1, recent.size)
        assertEquals(1, recent[0].episode)
        val old = deriveContinueWatching(
            listOf(entry(1, watched = 0, lastWatched = 1_000L)),
            emptyList(), nowMs = now
        )
        assertTrue(old.isEmpty())
    }

    @Test
    fun planningPartial_recentEntersCw_oldDoesNot() {
        val now = 100L * 24 * 3600 * 1000
        val recent = deriveContinueWatching(
            listOf(
                entry(
                    1, status = "PLANNING", watched = 5,
                    lastWatched = now - 1000
                )
            ),
            emptyList(), nowMs = now
        )
        assertEquals(1, recent.size)
        assertEquals(6, recent[0].episode)
        val old = deriveContinueWatching(
            listOf(
                entry(1, status = "PLANNING", watched = 5, lastWatched = 1_000L)
            ),
            emptyList(), nowMs = now
        )
        assertTrue(old.isEmpty())
        // Planning with no progress never enters.
        val zero = deriveContinueWatching(
            listOf(
                entry(
                    1, status = "PLANNING", watched = 0,
                    lastWatched = now - 1000
                )
            ),
            emptyList(), nowMs = now
        )
        assertTrue(zero.isEmpty())
    }

    @Test
    fun recentRepeatingZero_earnsUpNext() {
        val now = 100L * 24 * 3600 * 1000
        val out = deriveContinueWatching(
            listOf(
                entry(
                    1, status = "REPEATING", watched = 0,
                    lastWatched = now - 1000
                )
            ),
            emptyList(), nowMs = now
        )
        assertEquals(1, out.size)
        assertEquals(1, out[0].episode)
    }

    @Test
    fun detailsBringIntoView_visibleChildAsksNoScroll() {
        // Play fully visible in the header: no scroll, so
        // the poster is never dragged off the top on open.
        assertEquals(
            0f,
            tvDetailsBringIntoViewDistance(
                offset = 300f, size = 40f, containerSize = 540f,
                bottomMarginPx = 72f, topMarginPx = 12f
            )
        )
    }

    @Test
    fun detailsBringIntoView_minimumScrollBothMargins() {
        // Bottom-crossing (Down into the body): scroll
        // only enough to clear the bottom margin — the
        // old 30% pivot asked 500-162=338 and cut the
        // poster; minimum asks 540-468=72.
        assertEquals(
            72f,
            tvDetailsBringIntoViewDistance(
                offset = 500f, size = 40f, containerSize = 540f,
                bottomMarginPx = 72f, topMarginPx = 12f
            )
        )
        // Top-crossing (Up-back): scroll up only enough
        // to rest the top at the margin — the pivot
        // asked 5-162=-157.
        assertEquals(
            -7f,
            tvDetailsBringIntoViewDistance(
                offset = 5f, size = 40f, containerSize = 540f,
                bottomMarginPx = 72f, topMarginPx = 12f
            )
        )
        // Child above the viewport: minimum to the margin.
        assertEquals(
            -212f,
            tvDetailsBringIntoViewDistance(
                offset = -200f, size = 40f, containerSize = 540f,
                bottomMarginPx = 72f, topMarginPx = 12f
            )
        )
        // Too tall for both margins: align the top.
        assertEquals(
            88f,
            tvDetailsBringIntoViewDistance(
                offset = 100f, size = 500f, containerSize = 540f,
                bottomMarginPx = 72f, topMarginPx = 12f
            )
        )
    }

    @Test
    fun detailsBringIntoView_scrollPacingKeepsAheadOfKeyRepeat() {
        // 1.23.14: holding Down/Up through a long episode
        // list restarted the platform's 300 ms tween on
        // every key repeat, so the scroll lagged the focus
        // ring until it stalled and jumped. On gets a short
        // tween; Reduced/Off snap (null), matching
        // motionScrollToItem's rule for programmatic scrolls.
        assertEquals(120, tvDetailsBringIntoViewScrollMs(true))
        assertEquals(null, tvDetailsBringIntoViewScrollMs(false))
    }

    @Test
    fun detailsRowBringIntoView_minimumScrollSymmetricMargins() {
        // Second check P2-1: the horizontal rows (range
        // rail / genres / sources) share the body's
        // minimal-distance rule with symmetric 12 margins
        // instead of the platform pivot, which dragged a
        // focused chip toward a fixed fraction of the row.
        // Fully visible chip: no scroll at all.
        assertEquals(
            0f,
            tvDetailsBringIntoViewDistance(
                offset = 200f, size = 60f, containerSize = 900f,
                bottomMarginPx = 12f, topMarginPx = 12f
            )
        )
        // Crossing the trailing edge (holding Right):
        // scroll only enough to rest the chip 12 clear of
        // the edge — 870+60-(900-12)=42, never a pivot jump.
        assertEquals(
            42f,
            tvDetailsBringIntoViewDistance(
                offset = 870f, size = 60f, containerSize = 900f,
                bottomMarginPx = 12f, topMarginPx = 12f
            )
        )
        // Crossing the leading edge (holding Left back):
        // scroll up only enough to rest it at the margin.
        assertEquals(
            -42f,
            tvDetailsBringIntoViewDistance(
                offset = -30f, size = 60f, containerSize = 900f,
                bottomMarginPx = 12f, topMarginPx = 12f
            )
        )
        // A card too wide for both margins (a source card
        // in a narrow row) aligns its leading edge.
        assertEquals(
            88f,
            tvDetailsBringIntoViewDistance(
                offset = 100f, size = 890f, containerSize = 900f,
                bottomMarginPx = 12f, topMarginPx = 12f
            )
        )
    }

    @Test
    fun detailsHorizontalRows_useRowSpecNotPlatformPivot() {
        // Every nested horizontal row in the TV Details
        // body re-provides the minimal-distance row spec;
        // none may fall back to the platform pivot spec,
        // and the body keeps its own margin spec.
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        val details = File(
            root, "ui/screens/DetailsScreen.kt"
        ).readText()
        assertFalse(details.contains("platformBringIntoViewSpec"))
        assertEquals(
            5,
            details.split(
                "LocalBringIntoViewSpec provides " +
                    "tvRowBringIntoViewSpec"
            ).size - 1
        )
        assertTrue(
            details.contains(
                "LocalBringIntoViewSpec provides " +
                    "tvBodyBringIntoViewSpec"
            )
        )
    }

    @Test
    fun rangeRailScroll_onlyWhenActiveChipOffScreen() {
        // 1.23.14: a visible active chip (the viewer just
        // focused/clicked it) must not be scrolled by the
        // rail — that animation fought focus
        // bring-into-view and the chips jumped.
        assertEquals(
            null,
            tvRangeRailScrollTarget(
                activeIndex = 2, total = 22,
                firstVisibleIndex = 0, lastVisibleIndex = 5
            )
        )
        assertEquals(
            null,
            tvRangeRailScrollTarget(
                activeIndex = 5, total = 22,
                firstVisibleIndex = 0, lastVisibleIndex = 5
            )
        )
        // Off-screen active chip (a jump button switched
        // the range): the rail travels to it.
        assertEquals(
            10,
            tvRangeRailScrollTarget(
                activeIndex = 10, total = 22,
                firstVisibleIndex = 0, lastVisibleIndex = 5
            )
        )
        assertEquals(
            1,
            tvRangeRailScrollTarget(
                activeIndex = 1, total = 22,
                firstVisibleIndex = 8, lastVisibleIndex = 13
            )
        )
        // Nothing laid out yet (first composition): land
        // on the active chip.
        assertEquals(
            10,
            tvRangeRailScrollTarget(
                activeIndex = 10, total = 22,
                firstVisibleIndex = -1, lastVisibleIndex = -1
            )
        )
        // Invalid active index / empty rail: never scroll.
        assertEquals(
            null,
            tvRangeRailScrollTarget(
                activeIndex = -1, total = 22,
                firstVisibleIndex = 0, lastVisibleIndex = 5
            )
        )
        assertEquals(
            null,
            tvRangeRailScrollTarget(
                activeIndex = 22, total = 22,
                firstVisibleIndex = 0, lastVisibleIndex = 5
            )
        )
        assertEquals(
            null,
            tvRangeRailScrollTarget(
                activeIndex = 0, total = 0,
                firstVisibleIndex = -1, lastVisibleIndex = -1
            )
        )
    }

    @Test
    fun partialCompletedHeal_onlyBelowKnownTotal() {
        assertTrue(partialCompletedHeal("COMPLETED", 21, 24))
        assertFalse(partialCompletedHeal("COMPLETED", 24, 24))
        assertFalse(partialCompletedHeal("COMPLETED", 21, null))
        assertFalse(partialCompletedHeal("COMPLETED", 21, 0))
        assertFalse(partialCompletedHeal("WATCHING", 21, 24))
        assertFalse(partialCompletedHeal("REPEATING", 21, 24))
    }

    @Test
    fun phoneDetailsTabs_recommendationsWeightAndFontFit() {
        assertEquals(1.85f, phoneDetailsTabWeight("Recommendations"))
        assertEquals(1f, phoneDetailsTabWeight("Overview"))
        assertEquals(1f, phoneDetailsTabWeight("Related"))
        assertEquals(
            10f, phoneDetailsTabFontSp("Recommendations", true)
        )
        assertEquals(
            10f, phoneDetailsTabFontSp("Recommendations", false)
        )
        assertEquals(11.5f, phoneDetailsTabFontSp("Overview", true))
        assertEquals(13f, phoneDetailsTabFontSp("Overview", false))
    }
}
