package com.xanyme.app

import com.xanyme.app.data.ChapterMark
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.borrowSiblingSubtitles
import com.xanyme.app.ui.screens.borrowSubtitlesFromExplicitDonor
import com.xanyme.app.ui.screens.borrowedSubtitleRouteUrls
import com.xanyme.app.ui.screens.detailsFillDueLocal
import com.xanyme.app.ui.screens.detailsPausedForBuffer
import com.xanyme.app.ui.screens.hardStripBorrowedSubtitles
import com.xanyme.app.ui.screens.keptQualityResolveDue
import com.xanyme.app.ui.screens.playbackCacheHeaderIdentity
import com.xanyme.app.ui.screens.rankedSubtitleDonors
import com.xanyme.app.ui.screens.subOffsetReprepareDue
import com.xanyme.app.ui.screens.subtitleEncodeMatch
import com.xanyme.app.ui.screens.toLink
import eu.kanade.tachiyomi.animesource.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.23.37 player fixes: details-fill pause (never
 * cancel) with preset-aware low-buffer hysteresis and
 * a halfway minimum, kept-placeholder initialized
 * mirror, encode-before-family donor ranking with
 * auto rank-3 refusal (manual donor still allowed),
 * exact borrowedSubtitleUrls stamping, and the manual
 * subtitle-offset re-prepare decision. Review fixes:
 * initialized signed/placeholder quality taps enter
 * the fresh resolve, exact-stamped-only donor routing
 * and hard strip, signed links never offset
 * re-prepare, cache identity combines base+subtitle
 * headers, and the details-fill time fallback.
 * Wiring in PlayerScreen (pause-not-cancel, debounced
 * same-link re-prepare, hard prepare filter,
 * generation guard, donor offset stamp) is traced
 * there; device proof owed.
 */
class Fix12337PlayerTest {

    // Light preset (min 15 s) fills at 15 s ahead —
    // the old fixed 30 s bar was its whole window.
    @Test fun detailsDueIsPresetAware() {
        assertTrue(
            detailsFillDueLocal(15_000L, 0L, 1_400_000L, 15_000)
        )
        assertFalse(
            detailsFillDueLocal(14_999L, 0L, 1_400_000L, 15_000)
        )
        assertFalse(
            detailsFillDueLocal(15_000L, 0L, 1_400_000L, 20_000)
        )
        assertTrue(
            detailsFillDueLocal(30_000L, 0L, 1_400_000L, 30_000)
        )
    }

    // Halfway alone never launches the fill on a
    // struggling stream: it needs half the preset bar
    // buffered ahead (Standard: 10 s).
    @Test fun halfwayNeedsMinimumBuffer() {
        val half = 700_000L
        val dur = 1_400_000L
        assertFalse(
            detailsFillDueLocal(2_000L, half, dur, 20_000)
        )
        assertFalse(
            detailsFillDueLocal(9_999L, half, dur, 20_000)
        )
        assertTrue(
            detailsFillDueLocal(10_000L, half, dur, 20_000)
        )
        // Fully buffered remainder is due at once.
        assertTrue(
            detailsFillDueLocal(5_000L, dur - 5_000L, dur, 20_000)
        )
        assertFalse(
            detailsFillDueLocal(0L, dur, dur, 20_000)
        )
    }

    // Hysteresis: buffering/low buffer pauses, the
    // 2.5-3 s after-rebuffer recovery does NOT resume,
    // only the preset resume bar does.
    @Test fun lowBufferHysteresisResume() {
        // Buffering always pauses.
        assertTrue(
            detailsPausedForBuffer(
                true, 60_000L, 0L, 1_400_000L, 20_000, false
            )
        )
        // Low buffer pauses before the rebuffer lands
        // (Standard pause bar 5 s).
        assertTrue(
            detailsPausedForBuffer(
                false, 4_000L, 100_000L, 1_400_000L,
                20_000, false
            )
        )
        // Healthy mid buffer does not pause a running
        // fill, but does not resume a paused one.
        assertFalse(
            detailsPausedForBuffer(
                false, 8_000L, 100_000L, 1_400_000L,
                20_000, false
            )
        )
        assertTrue(
            detailsPausedForBuffer(
                false, 8_000L, 100_000L, 1_400_000L,
                20_000, true
            )
        )
        // Resume bar reached: unpauses.
        assertFalse(
            detailsPausedForBuffer(
                false, 20_000L, 100_000L, 1_400_000L,
                20_000, true
            )
        )
        // Light resumes at its own 15 s bar.
        assertFalse(
            detailsPausedForBuffer(
                false, 15_000L, 100_000L, 1_400_000L,
                15_000, true
            )
        )
    }

    private fun marks(opStart: Double, end: Double) = listOf(
        ChapterMark(opStart, opStart + 90.0, "OP", "Opening"),
        ChapterMark(opStart + 90.0, end, "Episode", "Other")
    )

    // Encode before family: a same-family donor from a
    // different cut loses to another family's same cut.
    @Test fun encodeBeatsFamilyInDonorRanking() {
        val dub = VideoLink(
            url = "https://cdn.example/yuki-dub.m3u8",
            quality = "Yuki Dub",
            subType = "dub",
            timestamps = marks(10.0, 1420.0)
        )
        val sameFamilyFarCut = VideoLink(
            url = "https://cdn.example/yuki-sub.m3u8",
            quality = "Yuki Soft sub",
            subtitleUrls = listOf(
                "English" to "https://subs.example/yuki-en.vtt"
            ),
            subType = "soft",
            timestamps = marks(100.0, 1510.0)
        )
        val otherFamilySameCut = VideoLink(
            url = "https://other.example/alpha.m3u8",
            quality = "Alpha Soft sub",
            subtitleUrls = listOf(
                "English" to "https://subs.example/alpha-en.vtt"
            ),
            subType = "soft",
            timestamps = marks(11.0, 1421.0)
        )
        assertEquals(
            3, subtitleEncodeMatch(dub, sameFamilyFarCut).first
        )
        assertEquals(
            0, subtitleEncodeMatch(dub, otherFamilySameCut).first
        )
        val ranked = rankedSubtitleDonors(
            listOf(sameFamilyFarCut, otherFamilySameCut, dub),
            dub
        )
        assertEquals(otherFamilySameCut.url, ranked.first().url)
    }

    // Auto borrowing refuses a rank-3-only donor set;
    // the viewer's explicit donor tap still borrows,
    // and both roads stamp borrowedSubtitleUrls.
    @Test fun autoRefusesRank3ManualDonorRemains() {
        val dub = VideoLink(
            url = "https://cdn.example/yuki-dub.m3u8",
            quality = "Yuki Dub",
            subType = "dub",
            timestamps = marks(10.0, 1420.0)
        )
        val farDonor = VideoLink(
            url = "https://cdn.example/yuki-sub.m3u8",
            quality = "Yuki Soft sub",
            subtitleUrls = listOf(
                "English" to "https://subs.example/yuki-en.vtt",
                "Hindi" to "https://subs.example/yuki-hi.vtt"
            ),
            subType = "soft",
            timestamps = marks(100.0, 1510.0)
        )
        val auto = borrowSiblingSubtitles(listOf(farDonor, dub))
        assertTrue(auto[1].subtitleUrls.isEmpty())
        assertTrue(auto[1].borrowedSubtitleUrls.isEmpty())
        assertEquals("", auto[1].borrowedSubtitlesFrom)

        val manual = borrowSubtitlesFromExplicitDonor(
            listOf(farDonor, dub), 1, farDonor
        )
        assertEquals(
            farDonor.subtitleUrls, manual[1].subtitleUrls
        )
        assertEquals(
            listOf(
                "https://subs.example/yuki-en.vtt",
                "https://subs.example/yuki-hi.vtt"
            ),
            manual[1].borrowedSubtitleUrls
        )
    }

    // A rank-0/1 auto borrow stamps the exact file set
    // prepare filters/routes by.
    @Test fun autoBorrowStampsBorrowedUrls() {
        val dub = VideoLink(
            url = "https://cdn.example/dub.m3u8",
            quality = "Bird Dub",
            subType = "dub"
        )
        val donor = VideoLink(
            url = "https://cdn.example/sub.m3u8",
            quality = "Bird Soft sub",
            subtitleUrls = listOf(
                "English" to "https://subs.example/en.vtt"
            ),
            subType = "soft"
        )
        val out = borrowSiblingSubtitles(listOf(donor, dub))
        assertEquals(
            listOf("https://subs.example/en.vtt"),
            out[1].borrowedSubtitleUrls
        )
    }

    // Kept-placeholder mirror: toLink carries the
    // stated Video.initialized; hand-built links are
    // final by default.
    @Test fun initializedMirror() {
        val placeholder = Video(
            videoUrl = "https://cdn.example/v.m3u8",
            videoTitle = "720p",
            initialized = false
        ).toLink(null)
        assertEquals(false, placeholder?.initialized)
        val finished = Video(
            videoUrl = "https://cdn.example/v.m3u8",
            videoTitle = "720p",
            initialized = true
        ).toLink(null)
        assertEquals(true, finished?.initialized)
        assertTrue(
            VideoLink(
                url = "https://cdn.example/v.m3u8",
                quality = "720p"
            ).initialized
        )
    }

    // Manual offset: changed value on the still-current
    // link with text re-prepares; unchanged, stale
    // link, or no text never does.
    @Test fun subOffsetReprepareDecision() {
        assertTrue(
            subOffsetReprepareDue(
                0, 1_500, "https://x/v", "https://x/v", true
            )
        )
        assertFalse(
            subOffsetReprepareDue(
                1_500, 1_500, "https://x/v", "https://x/v", true
            )
        )
        assertFalse(
            subOffsetReprepareDue(
                0, 1_500, "https://x/old", "https://x/new", true
            )
        )
        assertFalse(
            subOffsetReprepareDue(
                0, 1_500, "https://x/v", "https://x/v", false
            )
        )
        // Clamp-equal values are unchanged.
        assertFalse(
            subOffsetReprepareDue(
                30_000, 45_000, "https://x/v", "https://x/v", true
            )
        )
        // Signed-looking link: never re-prepare —
        // rebuilding would re-fetch a possibly
        // single-use address.
        assertFalse(
            subOffsetReprepareDue(
                0, 1_500,
                "https://x/v.m3u8?token=abc",
                "https://x/v.m3u8?token=abc", true
            )
        )
    }

    // Details resume fallback: 20 s playing since
    // first frame with 5 s ahead is due even under
    // the preset resume bar and before halfway;
    // either leg short, or buffering, still pauses.
    @Test fun detailsTimeFallbackResumes() {
        assertTrue(
            detailsFillDueLocal(
                5_000L, 100_000L, 1_400_000L, 20_000,
                playingSinceFirstFrameMs = 20_000L
            )
        )
        assertFalse(
            detailsFillDueLocal(
                5_000L, 100_000L, 1_400_000L, 20_000,
                playingSinceFirstFrameMs = 19_999L
            )
        )
        assertFalse(
            detailsFillDueLocal(
                4_999L, 100_000L, 1_400_000L, 20_000,
                playingSinceFirstFrameMs = 60_000L
            )
        )
        // A paused fill unpauses on the fallback...
        assertFalse(
            detailsPausedForBuffer(
                false, 5_000L, 100_000L, 1_400_000L,
                20_000, true,
                playingSinceFirstFrameMs = 20_000L
            )
        )
        // ...but not before it, and buffering always
        // pauses new launches.
        assertTrue(
            detailsPausedForBuffer(
                false, 5_000L, 100_000L, 1_400_000L,
                20_000, true,
                playingSinceFirstFrameMs = 0L
            )
        )
        assertTrue(
            detailsPausedForBuffer(
                true, 5_000L, 100_000L, 1_400_000L,
                20_000, true,
                playingSinceFirstFrameMs = 60_000L
            )
        )
    }

    // Initialized signed/placeholder enters the
    // fresh resolve; initialized unsigned is final.
    @Test fun keptQualityFreshResolveGate() {
        val signed =
            "https://cdn.example/v.m3u8?expires=123&sig=x"
        val plain = "https://cdn.example/v.m3u8"
        // Matching initialized signed variant.
        assertTrue(
            keptQualityResolveDue(
                true, plain,
                listOf(true to signed), true
            )
        )
        // Matching initialized placeholder variant.
        assertTrue(
            keptQualityResolveDue(
                true, plain,
                listOf(true to "about:blank"), true
            )
        )
        // Signed tapped link, matching final variant
        // to resolve against.
        assertTrue(
            keptQualityResolveDue(
                true, signed,
                listOf(true to plain), true
            )
        )
        // Final link + final matching variant: plays
        // as stated, no resolve.
        assertFalse(
            keptQualityResolveDue(
                true, plain,
                listOf(true to plain), true
            )
        )
        // Signed link but no matching kept variant:
        // nothing to resolve against.
        assertFalse(
            keptQualityResolveDue(
                true, signed, emptyList(), true
            )
        )
        // Kept-placeholder mirror: uninitialized
        // link, any kept variant.
        assertTrue(
            keptQualityResolveDue(
                false, plain, emptyList(), true
            )
        )
        // No kept variants at all.
        assertFalse(
            keptQualityResolveDue(
                false, signed, emptyList(), false
            )
        )
    }

    // Donor routing is exact-stamped only: a
    // disjoint stamp or a legacy unstamped set
    // routes nothing, never every file.
    @Test fun borrowedRoutingExactStampedOnly() {
        val own = "English" to "https://subs.example/own.vtt"
        val borrowed =
            "Hindi" to "https://subs.example/donor.vtt"
        val mixed = VideoLink(
            url = "https://cdn.example/dub.m3u8",
            quality = "Bird Dub",
            subtitleUrls = listOf(own, borrowed),
            borrowedSubtitlesFrom = "Bird Soft sub",
            borrowedSubtitleHeaders = mapOf(
                "Referer" to "https://donor.example/"
            ),
            borrowedSubtitleUrls = listOf(borrowed.second)
        )
        assertEquals(
            setOf(borrowed.second),
            borrowedSubtitleRouteUrls(mixed)
        )
        // Disjoint stamp: own file must not route
        // under the donor identity.
        val disjoint = mixed.copy(
            subtitleUrls = listOf(own),
            borrowedSubtitleUrls =
                listOf("https://subs.example/gone.vtt")
        )
        assertTrue(
            borrowedSubtitleRouteUrls(disjoint).isEmpty()
        )
        // Legacy unstamped: no all-files routing.
        val legacy = mixed.copy(
            borrowedSubtitleUrls = emptyList()
        )
        assertTrue(
            borrowedSubtitleRouteUrls(legacy).isEmpty()
        )
    }

    // Hard strip removes exactly the stamped files;
    // own files stay, legacy unstamped is untouched.
    @Test fun hardStripExactStampedOnly() {
        val own = "English" to "https://subs.example/own.vtt"
        val borrowed =
            "Hindi" to "https://subs.example/donor.vtt"
        val mixed = VideoLink(
            url = "https://cdn.example/hard.m3u8",
            quality = "Bird Hard sub",
            subtitleUrls = listOf(own, borrowed),
            borrowedSubtitlesFrom = "Bird Soft sub",
            borrowedSubtitleHeaders = mapOf(
                "Referer" to "https://donor.example/"
            ),
            borrowedSubtitleUrls = listOf(borrowed.second)
        )
        val stripped = hardStripBorrowedSubtitles(mixed)
        assertEquals(listOf(own), stripped.subtitleUrls)
        assertEquals("", stripped.borrowedSubtitlesFrom)
        assertTrue(stripped.borrowedSubtitleUrls.isEmpty())
        // Disjoint stamp: own file stays, stale
        // identity clears.
        val disjoint = hardStripBorrowedSubtitles(
            mixed.copy(
                subtitleUrls = listOf(own),
                borrowedSubtitleUrls =
                    listOf("https://subs.example/gone.vtt")
            )
        )
        assertEquals(listOf(own), disjoint.subtitleUrls)
        assertEquals("", disjoint.borrowedSubtitlesFrom)
        // Legacy unstamped: borrowedFrom alone never
        // strips the whole set.
        val legacy = mixed.copy(
            borrowedSubtitleUrls = emptyList()
        )
        assertEquals(
            legacy, hardStripBorrowedSubtitles(legacy)
        )
    }

    // Cache identity combines base + subtitle/donor
    // headers without either overwriting the other.
    @Test fun cacheIdentityCombinesHeaders() {
        val base = mapOf(
            "Referer" to "https://stream.example/",
            "Cookie" to "s=1"
        )
        val donor = mapOf(
            "Referer" to "https://donor.example/"
        )
        val combined =
            playbackCacheHeaderIdentity(base, donor)
        assertEquals(
            "https://stream.example/", combined["Referer"]
        )
        assertEquals(
            "https://donor.example/",
            combined["subtitle:Referer"]
        )
        assertEquals("s=1", combined["Cookie"])
        // No subtitle routing: base identity alone.
        assertEquals(
            base,
            playbackCacheHeaderIdentity(base, emptyMap())
        )
    }
}
