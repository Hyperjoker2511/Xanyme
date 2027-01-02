package com.xanyme.app

import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.TitleMatcher
import com.xanyme.app.data.UnlockHostMarker
import com.xanyme.app.data.VideoLink
import com.xanyme.app.data.droppedRenditionNote
import com.xanyme.app.data.lastPlayedFastPathAllowed
import com.xanyme.app.data.LastPlayedIdentity
import com.xanyme.app.ui.screens.PlaybackWatchdogState
import com.xanyme.app.ui.screens.ServerLinkQuality
import com.xanyme.app.ui.screens.ServerVariantQuality
import com.xanyme.app.ui.screens.WatchdogAction
import com.xanyme.app.ui.screens.headerLadderFor
import com.xanyme.app.ui.screens.mergeIncomingLinks
import com.xanyme.app.ui.screens.planServerQualities
import com.xanyme.app.ui.screens.playingIdentityLine
import org.junit.Assert.*
import org.junit.Test

class Fix12335Test {
    @Test fun oneAttemptClock20() {
        val p = StreamWalkPolicy
        assertEquals(20_000L, p.BRIDGE_MANUAL_MS)
        assertEquals(20_000L, p.PLAYER_VIDEO_ATTEMPT_MS)
        assertEquals(20_000L, p.MANUAL_PENDING_TOTAL_MS)
        assertEquals(8_000L, p.HOSTER_LIST_MS)
        assertEquals(12_000L, p.FIRST_CANDIDATE_MS)
        assertEquals(10_000L, p.LATER_CANDIDATE_MS)
        // match6+list5+candidate9 truncated at 20
        assertEquals(0L, p.attemptRemainingMs(0, 20_000))
        assertEquals(3_000L, p.attemptLegMs(9_000, 0, 17_000))
        // slow 7s extraction fits first leg
        assertTrue(p.extractionLegMs(12_000, false) >= 7_000)
        assertFalse(p.sameSourcePendingDue(19_000))
        assertEquals(0L, p.RESOLVE_OVERDRAW_MAX_MS)
        assertEquals(0L, p.graceMs(true))
    }
    @Test fun detailsGateAndConcurrency() {
        val p = StreamWalkPolicy
        assertEquals(1, p.detailsConcurrency(true, false))
        assertEquals(1, p.detailsConcurrency(false, false))
        assertEquals(2, p.detailsConcurrency(false, true))
        assertFalse(p.detailsFillDue(5_000, 10_000, 1_400_000))
        assertTrue(p.detailsFillDue(30_000, 10_000, 1_400_000))
        assertFalse(p.detailsFillDue(0, 700_000, 1_400_000)) // 1.23.37 halfway needs min buffer
    }
    @Test fun trickleAccumulatesReprepareDropFailover() {
        var st = PlaybackWatchdogState()
            .onResolveStart(0, false)
            .onPrepare(1_000, "a|pin:1080", hasMaster = true)
            .onFirstFrame(2_000, 5_000)
        var actions = listOf<WatchdogAction>()
        var now = 2_000L; var pos = 5_000L
        // drip: 250ms advance per 1s wall = below real rate
        repeat(16) {
            now += 1_000; pos += 250
            val (n, a) = st.evaluate(now, true, true, pos, false, false)
            st = n; if (a != WatchdogAction.NONE) actions += a
        }
        assertTrue(WatchdogAction.REPREPARE_SAME_LINK in actions)
        assertTrue(WatchdogAction.DROP_QUALITY in actions ||
            WatchdogAction.FAILOVER_NEXT_SERVER in actions)
        assertTrue(st.accumulatedStallMs >= 6_000)
    }
    @Test fun frozenReadyFiresAndAdvanceProves() {
        var st = PlaybackWatchdogState().onPrepare(0, "a")
            .onFirstFrame(1_000, 5_000)
        var act = WatchdogAction.NONE
        for (i in 1..14) {
            val (n, a) = st.evaluate(1_000 + i * 1_000L, true, false, 5_000, false, true)
            st = n; if (a != WatchdogAction.NONE) act = a
        }
        assertNotEquals(WatchdogAction.NONE, act)
        var ok = PlaybackWatchdogState().onPrepare(0, "a")
            .onFirstFrame(1_000, 0)
        for (i in 1..6) {
            ok = ok.evaluate(1_000 + i * 1_000L, true, false,
                i * 1_000L, false, false).first
        }
        assertTrue(ok.advanceProven)
        assertEquals(0L, ok.accumulatedStallMs)
    }
    @Test fun prepareInsideAttemptClock() {
        val st = PlaybackWatchdogState().onResolveStart(0, false)
            .onPrepare(17_000, "a")
        assertEquals(WatchdogAction.FAILOVER_NEXT_SERVER,
            st.evaluate(20_000, true, true, 0, false, false).second)
        val tap = PlaybackWatchdogState().onResolveStart(0, true)
        assertEquals(20_000L, tap.resolveDeadlineMs)
    }
    @Test fun qualityFixture420to1080Auto() {
        val rows = planServerQualities(
            links = listOf(ServerLinkQuality(null, 0, true, null, isMasterAuto = true)),
            variants = listOf(
                ServerVariantQuality(420, false, false, slotId = "s", title = "420p"),
                ServerVariantQuality(1080, false, false, slotId = "s", title = "1080p"),
                ServerVariantQuality(1080, false, true),
                ServerVariantQuality(720, false, false),
                ServerVariantQuality(480, false, false)
            ))
        val labels = rows.map { it.label }
        assertTrue(labels.containsAll(listOf("420p", "480p", "720p", "1080p", "Auto")))
        assertEquals(rows.size, rows.map { it.key }.distinct().size)
    }
    @Test fun mergeHeightAware() {
        val a = VideoLink("https://x/v.m3u8", "Server", resolution = 720)
        val b = VideoLink("https://x/v.m3u8", "Server", resolution = 420)
        assertEquals(2, mergeIncomingLinks(listOf(a), listOf(b)).first.size)
    }
    @Test fun identityVetoesAndFastPath() {
        val v = listOf("The Apothecary Diaries")
        assertFalse(TitleMatcher.titleAccepted("Apothecary Diaries Movie", v))
        assertFalse(TitleMatcher.titleAccepted("Apothecary Diaries Part 2", v))
        assertEquals(1, TitleMatcher.exactEpisodePick(
            listOf(19f, 19f), listOf("S2 E19", "S3 E19"), 19, 3))
        assertEquals(-1, TitleMatcher.exactEpisodePick(
            listOf(19.5f), listOf("special"), 19))
        val poison = LastPlayedIdentity(mediaId = 0, sourceId = 1,
            animeUrl = "u", animeTitle = "Naruto")
        assertFalse(lastPlayedFastPathAllowed(poison, 99, null,
            false, emptySet(), setOf(1L), emptyMap()))
        val blank = poison.copy(mediaId = 99, animeTitle = "")
        assertFalse(lastPlayedFastPathAllowed(blank, 99, null,
            false, emptySet(), setOf(1L), emptyMap()))
    }
    @Test fun unlockGateAndHeadersAndLabels() {
        assertNull(UnlockHostMarker.doorHost(
            "XANYME_UNLOCK_HOST=example.com timeout 500"))
        assertNotNull(UnlockHostMarker.doorHost(
            "XANYME_UNLOCK_HOST=example.com code=403 challenge"))
        val ladder = headerLadderFor("https://cdn.example/v.m3u8",
            mapOf("Referer" to "https://embed.example/",
                "Cookie" to "secret", "Authorization" to "x"))
        assertTrue(ladder.all { m ->
            m.keys.none { it.equals("Cookie", true) ||
                it.equals("Authorization", true) } })
        assertTrue(playingIdentityLine("soft", "Japanese",
            "English", 720).contains("English subs"))
        assertNotNull(droppedRenditionNote(listOf("Hindi audio")))
        assertFalse(StreamWalkPolicy.strikeAllowed(
            StreamWalkPolicy.RoadOrigin.DETAILS, false, false))
        assertTrue(StreamWalkPolicy.strikeAllowed(
            StreamWalkPolicy.RoadOrigin.TAP, false, false))
    }
}
