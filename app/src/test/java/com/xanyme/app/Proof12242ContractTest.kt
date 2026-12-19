package com.xanyme.app

import com.xanyme.app.data.ExternalPlayer
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.borrowSiblingSubtitles
import com.xanyme.app.ui.screens.externalResumeMs
import com.xanyme.app.ui.screens.qualityGroupLabel
import com.xanyme.app.ui.screens.videoLinkDetail
import com.xanyme.app.ui.screens.videoLinkRowLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Patch 2 (1.22.42): chosen-only external shape,
 * bounce verdict, carried place, plain Quality,
 * soft-donor-only borrowing.
 */
class Proof12242ContractTest {

    @Test fun bounceAtFourSecondsKeepsPlace() {
        // KickAss evidence: loading, back at 0:04
        // from the middle — bounce, not a watch.
        assertEquals(
            ExternalPlayer.ReturnVerdict.BOUNCE,
            ExternalPlayer.returnVerdict(
                elapsedMs = 12_000L,
                returnedPosMs = 4_000L,
                resumeMs = 612_000L,
                completed = false
            )
        )
        assertEquals(
            ExternalPlayer.ReturnVerdict.BOUNCE,
            ExternalPlayer.returnVerdict(
                20_000L, null, 612_000L, false
            )
        )
        assertEquals(
            ExternalPlayer.ReturnVerdict.PLACE,
            ExternalPlayer.returnVerdict(
                120_000L, 700_000L, 612_000L, false
            )
        )
        assertEquals(
            ExternalPlayer.ReturnVerdict.ASK,
            ExternalPlayer.returnVerdict(
                120_000L, null, 612_000L, false
            )
        )
        // Slow bounce: >60 s loading, back at 0:04.
        assertEquals(
            ExternalPlayer.ReturnVerdict.BOUNCE,
            ExternalPlayer.returnVerdict(
                95_000L, 4_000L, 612_000L, false
            )
        )
        // Deliberate rewind into the episode stands.
        assertEquals(
            ExternalPlayer.ReturnVerdict.PLACE,
            ExternalPlayer.returnVerdict(
                20_000L, 180_000L, 612_000L, false
            )
        )
        // Fake finish seconds after mid-episode.
        assertEquals(
            ExternalPlayer.ReturnVerdict.BOUNCE,
            ExternalPlayer.returnVerdict(
                8_000L, 1_350_000L, 612_000L, false,
                durationMs = 1_380_000L
            )
        )
        // Real finish near the end.
        assertEquals(
            ExternalPlayer.ReturnVerdict.FINISHED,
            ExternalPlayer.returnVerdict(
                120_000L, 1_350_000L, 1_200_000L,
                false, durationMs = 1_380_000L
            )
        )
    }

    @Test fun carriedPlaceBeatsBufferingHead() {
        // Changed server buffering: live head 4 s,
        // carried place is the middle.
        assertEquals(
            612_000L,
            externalResumeMs(
                liveMs = 4_000L,
                carriedMs = 612_000L,
                pendingMs = 0L,
                tickerMs = 4_000L,
                startAtMs = 0L
            )
        )
        // Playing past it: live head stands.
        assertEquals(
            700_000L,
            externalResumeMs(
                700_000L, 612_000L, 0L, 700_000L, 0L
            )
        )
    }

    @Test fun chosenAudioExactAndSlaveShape() {
        val audios = listOf(
            "Japanese" to "https://cdn.example.com/ja.m3u8",
            "English" to "https://cdn.example.com/en.m4a"
        )
        assertEquals(
            "English",
            ExternalPlayer.chosenAudioEntry(
                audios, 1, "Japanese"
            )?.first
        )
        assertEquals(
            null,
            ExternalPlayer.chosenAudioEntry(
                audios, -1, "English"
            )
        )
        assertTrue(
            ExternalPlayer.audioFileNeedsSlave(
                "https://cdn.example.com/en.m4a?tok=1"
            )
        )
        assertFalse(
            ExternalPlayer.audioFileNeedsSlave(
                "https://cdn.example.com/en/index.m3u8"
            )
        )
    }

    @Test fun qualityPlainNoJargonNoTruncationPrefix() {
        val link = VideoLink(
            url = "https://cdn.example.com/v/index.m3u8",
            quality = "CRUCiBLE - 1280x720",
            audioUrls = listOf(
                "Japanese" to "https://cdn.example.com/ja.m3u8",
                "English" to "https://cdn.example.com/en.m3u8"
            ),
            subtitleUrls = listOf(
                "English" to "https://cdn.example.com/en.vtt"
            ),
            subType = "soft"
        )
        assertEquals(
            "CRUCiBLE · 720p",
            videoLinkRowLabel(link, "soft")
        )
        assertEquals(
            "Japanese · Soft sub",
            qualityGroupLabel(link, "soft")
        )
        assertEquals(
            "Audio: Japanese, English · " +
                "Subtitles: English",
            videoLinkDetail(link, "soft")
        )
    }

    @Test fun aniDbDubNoSoftDonorHonest() {
        val hard = VideoLink(
            url = "https://cdn.example.com/jpn/index.m3u8",
            quality = "jpn",
            hardSubbed = true,
            subType = "hard"
        )
        val dub = VideoLink(
            url = "https://cdn.example.com/eng/index.m3u8",
            quality = "eng",
            subType = "dub"
        )
        val out = borrowSiblingSubtitles(listOf(hard, dub))
        assertTrue(out[1].subtitleUrls.isEmpty())
        assertEquals(
            "English dub · no subtitles from source",
            videoLinkDetail(
                out[1], "dub", knownNoSubtitles = true
            )
        )
        // Unknown shape: not stated, never claimed.
        assertEquals(
            "English dub · subtitles not stated " +
                "by source",
            videoLinkDetail(out[1], "dub")
        )
    }

    @Test fun englishSubtitleChosenByDefault() {
        assertEquals(
            1,
            ExternalPlayer.preferredSubtitleIndex(
                listOf("Hindi", "English"), ""
            )
        )
        assertEquals(
            -1,
            ExternalPlayer.preferredSubtitleIndex(
                listOf("Hindi", "English"), "off"
            )
        )
    }
}
