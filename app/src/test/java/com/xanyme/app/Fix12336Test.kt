package com.xanyme.app

import com.xanyme.app.data.DownloadItem
import com.xanyme.app.data.DownloadState
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.TitleMatcher
import com.xanyme.app.data.downloadBadges
import com.xanyme.app.ui.screens.PlaybackWatchdogState
import com.xanyme.app.ui.screens.ServerLinkQuality
import com.xanyme.app.ui.screens.ServerVariantQuality
import com.xanyme.app.ui.screens.WatchdogAction
import com.xanyme.app.ui.screens.planServerQualities
import org.junit.Assert.*
import org.junit.Test

class Fix12336Test {
    @Test fun qualitySemanticDedupeExactSet() {
        val rows = planServerQualities(
            links = listOf(
                ServerLinkQuality(1080, 0, true, null)
            ),
            variants = listOf(
                ServerVariantQuality(1080, false, false,
                    slotId = "s", title = "1080p"),
                ServerVariantQuality(1080, false, true),
                ServerVariantQuality(720, false, false,
                    bitrate = 2_000_000),
                ServerVariantQuality(720, false, false,
                    bitrate = 800_000),
                ServerVariantQuality(420, false, false)
            ))
        assertEquals(
            listOf("Auto", "1080p", "1080p",
                "1080p", "720p", "720p", "420p"),
            rows.map { it.label })
        assertEquals(
            listOf(2_000_000, 800_000),
            rows.filter { it.height == 720 }
                .map { it.bitrate })
        assertEquals(rows.size,
            rows.map { it.key }.distinct().size)
    }

    @Test fun identityEpisodeCompare() {
        assertFalse(TitleMatcher.videoEpisodeAgrees(
            "VidStreaming Episode 1",
            "https://x/watch?ep=1", 19))
        assertTrue(TitleMatcher.videoEpisodeAgrees(
            "VidStreaming Dub 720p",
            "https://x/watch?ep=19", 19))
        assertTrue(TitleMatcher.videoEpisodeAgrees(
            "VidStreaming Dub 720p",
            "https://x/stream.m3u8", 19))
        assertEquals(-1, TitleMatcher.exactEpisodePick(
            listOf(19f, 19f),
            listOf("S2 E19", "S3 E19"), 19))
        assertEquals(1, TitleMatcher.exactEpisodePick(
            listOf(19f, 19f),
            listOf("S2 E19", "S3 E19"), 19, 3))
    }

    @Test fun pendingLoneSetNeverAdopted() {
        assertNull(StreamWalkPolicy.pendingIdentityKey(
            setOf("7|ep19"), "", "", null))
        assertEquals("7|ep19",
            StreamWalkPolicy.pendingIdentityKey(
                setOf("7|ep19"), "7|ep19", "", null))
    }

    @Test fun signedUrlDetector() {
        assertTrue(StreamWalkPolicy.looksSignedUrl(
            "https://cdn.example/v.m3u8?token=abc"))
        assertTrue(StreamWalkPolicy.looksSignedUrl(
            "https://cdn.example/v.m3u8?x-amz-signature=a"))
        assertFalse(StreamWalkPolicy.looksSignedUrl(
            "https://cdn.example/v.m3u8?quality=720"))
        assertFalse(StreamWalkPolicy.looksSignedUrl(
            "https://cdn.example/v.m3u8"))
    }

    @Test fun watchdogSpeedPauseSeek() {
        var st = PlaybackWatchdogState()
            .onPrepare(0, "a")
            .onFirstFrame(1_000, 0)
        // 0.5x: 500ms advance per wall second healthy.
        for (i in 1..8) {
            val (n, a) = st.evaluate(
                1_000 + i * 1_000L, true, false,
                i * 500L, false, false,
                playbackSpeed = 0.5f)
            st = n
            assertEquals(WatchdogAction.NONE, a)
        }
        assertEquals(0L, st.accumulatedStallMs)
        // Explicit pause never accumulates.
        var paused = PlaybackWatchdogState()
            .onPrepare(0, "a").onFirstFrame(1_000, 5_000)
        for (i in 1..15) {
            val (n, a) = paused.evaluate(
                1_000 + i * 1_000L, false, false,
                5_000, true, false,
                explicitUserPaused = true)
            paused = n
            assertEquals(WatchdogAction.NONE, a)
        }
        assertEquals(0L, paused.accumulatedStallMs)
    }

    @Test fun downloadIdentityBadges() {
        val item = DownloadItem(
            id = "1", mediaId = 1, title = "Show",
            coverUrl = null, episodeNumber = 1,
            episodeTitle = "Ep 1", sourceId = "s",
            animeUrl = "a", episodeUrl = "e",
            state = DownloadState.DONE,
            downloadedBytes = 10, totalBytes = 10,
            localPath = "/tmp/x", plainError = null,
            createdAt = 0, resolution = 720,
            typeLabel = "Dub",
            audioLanguage = "Hindi",
            subtitleLanguage = "English",
            droppedNote = "Hindi audio not included"
        )
        val badges = downloadBadges(item)
        assertTrue(badges.containsAll(listOf(
            "Dub", "Hindi audio", "English subs",
            "720p", "Hindi audio not included")))
    }

    @Test fun serverLabelNeverBlank() {
        assertTrue(StreamWalkPolicy
            .hosterDisplayLabel("").isNotBlank())
        assertTrue(StreamWalkPolicy
            .hosterDisplayLabel("  ").isNotBlank())
    }
}
