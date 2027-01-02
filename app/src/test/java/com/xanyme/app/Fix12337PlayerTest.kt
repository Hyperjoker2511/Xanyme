package com.xanyme.app

import com.xanyme.app.data.ChapterMark
import com.xanyme.app.data.HosterIdentity
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.borrowSiblingSubtitles
import com.xanyme.app.ui.screens.borrowSubtitlesFromExplicitDonor
import com.xanyme.app.ui.screens.borrowedSubtitleRouteUrls
import com.xanyme.app.ui.screens.detailsFillDueLocal
import com.xanyme.app.ui.screens.detailsPausedForBuffer
import com.xanyme.app.ui.screens.exactVariantOption
import com.xanyme.app.ui.screens.manualPendingTargetIndex
import com.xanyme.app.ui.screens.mergeIncomingLinks
import com.xanyme.app.ui.screens.stampStatedSlot
import com.xanyme.app.ui.screens.subtitleSnapshotKey
import com.xanyme.app.ui.screens.subtitleSummaryLabel
import com.xanyme.app.ui.screens.VideoVariantOption
import com.xanyme.app.ui.screens.videoLinkResolution
import com.xanyme.app.ui.screens.videoLinkServerDisplayName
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
import org.junit.Assert.assertNull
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
 * there; device proof owed. Review blockers below:
 * exact merge identity (slot/type/tracks/headers/
 * MIME/borrowed, incoming slot kept), exact manifest
 * bitrate/track (no nearest), stated post-resolve
 * slot, blank-server stated disambiguation, bounded
 * resolution, subtitle snapshot key + Off/manual
 * summary precedence, Load-all manual origin.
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

    // Merge identity is exact: a stated difference on
    // slot, type, tracks, headers, MIME or borrowed
    // identity is a second reachable choice, never a
    // silent merge that drops the incoming facts.
    @Test fun mergeKeyExactIdentity() {
        val base = VideoLink(
            url = "https://cdn.example/v.m3u8",
            quality = "Yuki 720p",
            headers = mapOf(
                "Referer" to "https://a.example/"
            ),
            subtitleUrls = listOf(
                "English" to "https://subs.example/en.vtt"
            ),
            audioUrls = listOf(
                "Japanese" to "https://cdn.example/ja.m4a"
            ),
            subType = "soft",
            resolution = 720,
            hoster = HosterIdentity(
                name = "Yuki",
                statedLanguage = "Japanese",
                statedType = "soft",
                slotId = "slot-a"
            ),
            statedMimeType = "application/x-mpegURL"
        )
        val distinct = listOf(
            base.copy(
                hoster = base.hoster.copy(slotId = "slot-b")
            ),
            base.copy(subType = "dub"),
            base.copy(
                subtitleUrls = listOf(
                    "Hindi" to
                        "https://subs.example/hi.vtt"
                )
            ),
            base.copy(
                audioUrls = listOf(
                    "English" to
                        "https://cdn.example/en.m4a"
                )
            ),
            base.copy(
                headers = mapOf(
                    "Referer" to "https://b.example/"
                )
            ),
            base.copy(statedMimeType = "video/mp4"),
            base.copy(statedVideoType = "TRAILER")
        )
        for (variant in distinct) {
            val (merged, fresh) =
                mergeIncomingLinks(listOf(base), listOf(variant))
            assertEquals(2, merged.size)
            assertEquals(listOf(1), fresh)
        }
        // Borrowed identity alone differs: same tracks,
        // different donor + borrowed file set.
        val borrowedBase = base.copy(
            borrowedSubtitlesFrom = "Bird Soft sub",
            borrowedSubtitleUrls = listOf(
                "https://subs.example/bird-en.vtt"
            )
        )
        val borrowedOther = base.copy(
            borrowedSubtitlesFrom = "Alpha Soft sub",
            borrowedSubtitleUrls = listOf(
                "https://subs.example/alpha-en.vtt"
            )
        )
        assertEquals(
            2,
            mergeIncomingLinks(
                listOf(borrowedBase), listOf(borrowedOther)
            ).first.size
        )
    }

    // A return that only fills facts in merges in
    // place and keeps the INCOMING exact slot.
    @Test fun mergeFillsFactsKeepsIncomingSlot() {
        val old = VideoLink(
            url = "https://cdn.example/v.m3u8",
            quality = "Yuki 720p",
            subtitleUrls = listOf(
                "English" to "https://subs.example/en.vtt"
            ),
            resolution = 720,
            hoster = HosterIdentity(
                name = "Yuki",
                statedLanguage = "Japanese",
                statedType = "soft"
            )
        )
        val incoming = old.copy(
            headers = mapOf(
                "Referer" to "https://a.example/"
            ),
            subtitleUrls = listOf(
                "English" to "https://subs.example/en.vtt",
                "Hindi" to "https://subs.example/hi.vtt"
            ),
            subType = "soft",
            borrowedSubtitlesFrom = "Bird Soft sub",
            borrowedSubtitleUrls = listOf(
                "https://subs.example/hi.vtt"
            ),
            hoster = old.hoster.copy(slotId = "slot-z"),
            statedMimeType = "application/x-mpegURL"
        )
        val (merged, fresh) =
            mergeIncomingLinks(listOf(old), listOf(incoming))
        assertEquals(1, merged.size)
        assertTrue(fresh.isEmpty())
        assertEquals("slot-z", merged[0].hoster.slotId)
        assertEquals(
            mapOf("Referer" to "https://a.example/"),
            merged[0].headers
        )
        assertEquals(
            "application/x-mpegURL",
            merged[0].statedMimeType
        )
        assertEquals("soft", merged[0].subType)
        assertEquals(2, merged[0].subtitleUrls.size)
        assertEquals(
            listOf("https://subs.example/hi.vtt"),
            merged[0].borrowedSubtitleUrls
        )
    }

    // Manifest tap: exact height+bitrate track, exact
    // bitrate alone, and NO nearest substitution.
    @Test fun manifestTapExactBitrateNoNearest() {
        fun option(
            height: Int, bitrate: Int, index: Int,
            selected: Boolean = false
        ) = VideoVariantOption(
            label = "${height}p",
            detail = "",
            height = height,
            bitrate = bitrate,
            group = null,
            trackIndex = index,
            selected = selected,
            playingNow = false,
            key = "qv:$height:$bitrate:$index"
        )
        val options = listOf(
            option(720, 2_000_000, 0),
            option(720, 4_000_000, 1, selected = true),
            option(1080, 4_000_000, 2),
            option(720, 0, 3)
        )
        assertEquals(
            1,
            exactVariantOption(
                options, 720, 4_000_000
            )?.trackIndex
        )
        // 3 Mbps was never stated: no nearest 2/4 Mbps.
        assertNull(
            exactVariantOption(options, 720, 3_000_000)
        )
        assertNull(
            exactVariantOption(options, 0, 3_000_000)
        )
        // Bitrate-only tap matches bitrate exactly.
        assertEquals(
            1,
            exactVariantOption(
                options, 0, 4_000_000
            )?.trackIndex
        )
        // Height-only tap keeps the selected row.
        assertEquals(
            1,
            exactVariantOption(options, 720, 0)?.trackIndex
        )
        assertNull(exactVariantOption(options, 480, 0))
        assertNull(exactVariantOption(options, 0, 0))
    }

    // Stated resolve: the tapped slot stamps onto the
    // resolved link, and targeting picks that slot's
    // twin, not the same-title other slot.
    @Test fun statedPostResolveSlot() {
        val resolved = VideoLink(
            url = "https://cdn.example/v.m3u8",
            quality = "720p",
            resolution = 720
        )
        val existing = HosterIdentity(
            name = "Yuki",
            displayLabel = "Yuki Japanese",
            statedLanguage = "Japanese",
            statedType = "soft",
            slotId = "slot-old"
        )
        val stamped =
            stampStatedSlot(resolved, "slot-new", existing)
        assertEquals("slot-new", stamped.hoster.slotId)
        assertEquals("Yuki", stamped.hoster.name)
        assertEquals(
            "Japanese", stamped.hoster.statedLanguage
        )
        assertEquals("soft", stamped.subType)
        assertEquals(
            resolved, stampStatedSlot(resolved, " ", existing)
        )
        val twinA = stamped.copy(
            hoster = stamped.hoster.copy(slotId = "slot-a")
        )
        val twinB = stamped.copy(
            hoster = stamped.hoster.copy(slotId = "slot-b")
        )
        assertEquals(
            1,
            manualPendingTargetIndex(
                listOf(twinA, twinB),
                listOf(twinB), emptyList(), 720
            )
        )
        assertEquals(
            0,
            manualPendingTargetIndex(
                listOf(twinA, twinB),
                listOf(twinA), emptyList(), 720
            )
        )
    }

    // Blank server: stated title/type/language stay
    // visible so twins are tellable apart.
    @Test fun blankServerKeepsStatedFacts() {
        assertEquals(
            "1080p · Soft sub · English",
            videoLinkServerDisplayName(
                VideoLink(
                    url = "https://cdn.example/v.m3u8",
                    quality = "1080p",
                    subType = "soft",
                    hoster = HosterIdentity(
                        statedLanguage = "English",
                        statedType = "soft"
                    )
                )
            )
        )
        assertEquals(
            "720p · Hard sub",
            videoLinkServerDisplayName(
                VideoLink(
                    url = "https://cdn.example/v.m3u8",
                    quality = "720p",
                    subType = "hard"
                )
            )
        )
        assertEquals(
            "Dub · Hindi",
            videoLinkServerDisplayName(
                VideoLink(
                    url = "https://cdn.example/v.m3u8",
                    quality = "",
                    subType = "dub",
                    hoster = HosterIdentity(
                        statedLanguage = "Hindi",
                        statedType = "dub"
                    )
                )
            )
        )
        assertEquals(
            "Server",
            videoLinkServerDisplayName(
                VideoLink(
                    url = "https://cdn.example/v.m3u8",
                    quality = "Auto"
                )
            )
        )
        // A named server is unchanged.
        assertEquals(
            "Yuki",
            videoLinkServerDisplayName(
                VideoLink(
                    url = "https://cdn.example/v.m3u8",
                    quality = "Yuki 720p",
                    subType = "soft"
                )
            )
        )
    }

    // Resolution bounds: 144..4320 only, field or
    // title, first in-bound title height wins.
    @Test fun videoLinkResolutionBounds() {
        fun res(field: Int?, title: String) =
            videoLinkResolution(
                VideoLink(
                    url = "https://cdn.example/v.m3u8",
                    quality = title,
                    resolution = field
                )
            )
        assertEquals(144, res(144, ""))
        assertEquals(4320, res(4320, ""))
        assertEquals(720, res(143, "720p"))
        assertEquals(720, res(9999, "720p"))
        assertNull(res(4321, ""))
        assertNull(res(-2500, ""))
        assertEquals(720, res(null, "9999p 720p"))
        assertNull(res(null, "10800p"))
        assertEquals(1080, res(null, "1080p60"))
        assertEquals(1080, res(null, "1920x1080"))
        assertEquals(1280, res(null, "720x1280"))
        assertNull(res(null, "9999x720"))
        assertNull(res(null, "128x720"))
        assertNull(res(null, "Auto"))
    }

    // Subtitle snapshot key is the playing link (or
    // none); summary Off/manual outrank hard/none.
    @Test fun subtitleSnapshotAndSummaryPrecedence() {
        assertEquals("none", subtitleSnapshotKey(null, -1))
        val playing = VideoLink(
            url = "https://cdn.example/v.m3u8",
            quality = "Yuki 720p",
            hoster = HosterIdentity(slotId = "slot-a")
        )
        assertEquals(
            "slot-a|https://cdn.example/v.m3u8|Yuki 720p|2",
            subtitleSnapshotKey(playing, 2)
        )
        assertFalse(
            subtitleSnapshotKey(playing, 2) ==
                subtitleSnapshotKey(
                    playing.copy(
                        hoster = HosterIdentity(
                            slotId = "slot-b"
                        )
                    ),
                    2
                )
        )
        fun summary(
            hard: Boolean = false,
            pref: String = "auto",
            intentOff: Boolean = false,
            manual: Boolean = false,
            ready: Boolean = true,
            selected: String? = null,
            options: Boolean = true
        ) = subtitleSummaryLabel(
            hard, pref, intentOff, manual, ready,
            selected, options
        )
        // Off beats hard and settled-none.
        assertEquals(
            "Off",
            summary(hard = true, pref = "off")
        )
        assertEquals(
            "Off",
            summary(pref = "off", options = false)
        )
        // Manual track beats hard, none and intent Off.
        assertEquals(
            "English",
            summary(
                hard = true, pref = "track:en",
                intentOff = true, selected = "English"
            )
        )
        assertEquals(
            "Auto (chosen track not in this source)",
            summary(pref = "track:en", options = false)
        )
        // Remembered Off counts until a manual pick.
        assertEquals(
            "Off", summary(intentOff = true)
        )
        assertEquals(
            "Auto · English",
            summary(
                intentOff = true, manual = true,
                selected = "English"
            )
        )
        assertEquals(
            "Hard subs (in video)", summary(hard = true)
        )
        assertEquals(
            "None in this stream",
            summary(options = false)
        )
    }

    // Wiring: Load all passes its origin (manual tap
    // is manual, auto fill is background), the stated
    // tap stamps its slot, and no nearest-bitrate
    // track road remains in the player.
    @Test fun loadAllOriginAndExactWiring() {
        val roots = listOf(
            java.io.File("app/src/main/java"),
            java.io.File("src/main/java")
        )
        val root = roots.first { it.isDirectory }
        val screen = java.io.File(
            root,
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        ).readText()
        assertTrue(screen.contains("manualOrigin = !auto"))
        assertTrue(screen.contains("stampStatedSlot("))
        assertTrue(
            screen.contains("exactVideoTrackByBitrate(")
        )
        assertFalse(
            screen.contains("nearestVideoTrackByBitrate")
        )
        assertTrue(
            screen.contains("subtitleSnapshotKey(")
        )
        assertTrue(
            screen.contains("videoLinkServerDisplayName(")
        )
    }
}
