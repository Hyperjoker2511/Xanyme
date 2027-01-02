package com.xanyme.app

import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.healthOutcomeRecordable
import com.xanyme.app.data.isPlaceholderOnlyOutcome
import com.xanyme.app.data.normalizedTrackDedupeKey
import com.xanyme.app.data.preStripDeadlineMs
import com.xanyme.app.data.representativeInitialized
import com.xanyme.app.data.variantNeedsFreshResolve
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * 1.23.37 bridge fixes: placeholder-only details
 * answers stay pending deferredOnly (never READY),
 * quality-tap variant resolve on one 20s deadline,
 * signed playlists never fetched / raw signed
 * links never parked, verified in-stream audio
 * stripped on every road with recovery deferred,
 * normalized recovery dedupe, and the initialized
 * fact passed to representative choice.
 */
class Fix12337BridgeTest {

    private fun bridge(): String = File(
        "src/main/java/com/xanyme/app/data/" +
            "ExtensionBridge.kt"
    ).readText()

    @Test fun variantFreshResolveDecision() {
        // Initialized + usable unsigned: final.
        assertFalse(variantNeedsFreshResolve(
            initialized = true,
            originalUrl = "https://cdn.example/v.m3u8"
        ))
        // Initialized placeholder: must resolve.
        assertTrue(variantNeedsFreshResolve(
            initialized = true, originalUrl = null
        ))
        assertTrue(variantNeedsFreshResolve(
            initialized = true, originalUrl = ""
        ))
        // Initialized signed: fresh resolve, signed
        // original is fallback only.
        assertTrue(variantNeedsFreshResolve(
            initialized = true,
            originalUrl =
                "https://cdn.example/v.m3u8?token=abc"
        ))
        // Uninitialized always resolves.
        assertTrue(variantNeedsFreshResolve(
            initialized = false,
            originalUrl = "https://cdn.example/v.m3u8"
        ))
    }

    @Test fun normalizedTrackDedupe() {
        // Relative vs absolute, host case and the
        // default port are one rendition.
        assertEquals(
            normalizedTrackDedupeKey(
                " English ",
                "https://CDN.example:443/a/en.m3u8"
            ),
            normalizedTrackDedupeKey(
                "english", "/a/en.m3u8",
                baseUrl = "https://cdn.example/v.m3u8"
            )
        )
        // Different language / different signed
        // query stay different tracks.
        assertNotEquals(
            normalizedTrackDedupeKey(
                "en", "https://cdn.example/a.m3u8?token=1"
            ),
            normalizedTrackDedupeKey(
                "en", "https://cdn.example/a.m3u8?token=2"
            )
        )
        assertNotEquals(
            normalizedTrackDedupeKey(
                "en", "https://cdn.example/a.m3u8"
            ),
            normalizedTrackDedupeKey(
                "ja", "https://cdn.example/a.m3u8"
            )
        )
        // Recovery union dedupes on the normalized
        // key, stated copy first.
        val stated = listOf(
            "en" to "https://CDN.example:443/a/en.m3u8"
        )
        val recovered = listOf(
            "en" to "https://cdn.example/a/en.m3u8",
            "ja" to "https://cdn.example/a/ja.m3u8"
        )
        val union = (stated + recovered).distinctBy {
            normalizedTrackDedupeKey(it.first, it.second)
        }
        assertEquals(2, union.size)
        assertEquals(stated[0].second, union[0].second)
    }

    @Test fun representativeInitializedTieBreak() {
        // The bridge passes initialized ONLY for a
        // usable unsigned address (review): an
        // initialized placeholder or signed address
        // passes false and never wins the tie-break
        // over a variant that plays as stated.
        assertTrue(bridge().contains(
            "initialized = representativeInitialized("
        ))
        assertFalse(bridge().contains(
            "initialized = video.initialized"
        ))
        assertTrue(representativeInitialized(
            true, "https://cdn.example/v.m3u8"
        ))
        assertFalse(representativeInitialized(
            true, null
        ))
        assertFalse(representativeInitialized(
            true, ""
        ))
        assertFalse(representativeInitialized(
            true,
            "https://cdn.example/v.m3u8?token=abc"
        ))
        assertFalse(representativeInitialized(
            false, "https://cdn.example/v.m3u8"
        ))
        // Policy breaks a score tie toward the
        // initialized (ready-to-play) variant and
        // never lets readiness override score.
        val tied = StreamWalkPolicy.resolveNowIndices(
            listOf(
                StreamWalkPolicy.ResolveCandidate(
                    false, "dub|en", 0,
                    initialized = false
                ),
                StreamWalkPolicy.ResolveCandidate(
                    false, "dub|en", 0,
                    initialized = true
                )
            ),
            deferVariants = true
        )
        assertEquals(setOf(1), tied)
        val scored = StreamWalkPolicy.resolveNowIndices(
            listOf(
                StreamWalkPolicy.ResolveCandidate(
                    false, "dub|en", 10,
                    initialized = false
                ),
                StreamWalkPolicy.ResolveCandidate(
                    false, "dub|en", 0,
                    initialized = true
                )
            ),
            deferVariants = true
        )
        assertEquals(setOf(0), scored)
    }

    @Test fun placeholderOnlyNeverReady() {
        val src = bridge()
        // READY branch requires playable videos; the
        // old videos-or-variants ready gate is gone.
        assertFalse(src.contains(
            "outcome.videos.isNotEmpty() ||\n" +
                "                            outcome.pendingVariants"
        ))
        assertTrue(src.contains(
            "Placeholder-only"
        ))
        // Placeholder branch: pending deferredOnly,
        // ledger back to NOT_TRIED, no ready count
        // or stream success on that branch.
        val branch = src.substringAfter(
            "// Placeholder-only\n" +
                "                            " +
                "// (1.23.37): stated"
        ).substringBefore(
            "outcome.deadlineDeferred ||"
        )
        assertTrue(branch.contains("deferredOnlyKeys +="))
        assertTrue(branch.contains("restoreFront(hoster)"))
        assertTrue(branch.contains("NOT_TRIED"))
        assertFalse(branch.contains("readyCount"))
        assertFalse(branch.contains("noteStreamSuccess"))
        assertFalse(branch.contains("SlotState.READY"))
    }

    @Test fun qualityTapOneDeadline() {
        val src = bridge()
        // One 20s deadline fixed at the tap and
        // passed as deadlineAt; drain join charged
        // to it; mutex wait charged (deadline fixed
        // before withLock); legacy only remaining;
        // 429 propagates on both legs.
        assertTrue(src.contains(
            "StreamWalkPolicy.MANUAL_PENDING_TOTAL_MS"
        ))
        assertEquals(
            20_000L,
            StreamWalkPolicy.MANUAL_PENDING_TOTAL_MS
        )
        assertTrue(src.contains(
            "deadlineAtMs = deadlineAtMs"
        ))
        assertTrue(src.contains(
            "cancelAndJoinDrain(pending)"
        ))
        assertTrue(src.contains("legacyLeftMs"))
        assertFalse(src.contains("(budget / 2)"))
        assertFalse(src.contains(
            "budget.coerceAtLeast(1_000L),\n" +
                "                \"resolving variant"
        ))
        val variant = src.substringAfter(
            "suspend fun resolveVariantManual"
        ).substringBefore(
            "suspend fun fetchSubtitleDonorManual"
        )
        assertTrue(variant.contains(
            "if (SourceRateGate.isRateLimited(t)) throw t"
        ))
        assertTrue(variant.contains(
            "variantNeedsFreshResolve("
        ))
        // Signed fallback: fresh unusable keeps the
        // original, never null.
        assertTrue(variant.contains(
            "resolvedNormalized == null -> original"
        ))
    }

    @Test fun signedGuardAndNoRawSignedPark() {
        val src = bridge()
        // fetchPlaylistOutcome refuses signed URLs
        // before cache or HTTP.
        val fetch = src.substringAfter(
            "private fun fetchPlaylistOutcome"
        ).substringBefore(
            "private fun fetchPlaylistTextUncached"
        )
        val guardAt = fetch.indexOf("looksSignedUrl")
        val cacheAt = fetch.indexOf("playlistTextCache[")
        val httpAt = fetch.indexOf(
            "fetchPlaylistTextUncached("
        )
        assertTrue(guardAt in 0 until cacheAt)
        assertTrue(guardAt in 0 until httpAt)
        assertTrue(fetch.contains(
            "return PlaylistFetch(null)"
        ))
        // parkLate stores only unsigned parkable
        // links; signed still publishes live. The
        // parked copy also drops signed audio /
        // subtitle track addresses (review) while
        // the live publish keeps every track.
        val park = src.substringAfter(
            "private fun parkLate"
        ).substringBefore(
            "Hosters a serial resolve did NOT extract"
        )
        assertTrue(park.contains(
            "val parkable = fresh.mapNotNull"
        ))
        assertTrue(park.contains(
            "video.subtitleTracks.filter"
        ))
        assertTrue(park.contains(
            "video.audioTracks.filter"
        ))
        assertTrue(park.contains(
            "looksSignedUrl(it.url)"
        ))
        assertTrue(park.contains(
            "Parked(\n                    parkable"
        ))
        assertTrue(park.contains("videos = fresh"))
    }

    @Test fun stripEveryRoadRecoveryDeferred() {
        val src = bridge()
        // Play/explicit road: recovery deferred,
        // strip unconditional after it.
        assertTrue(src.contains("val deferRecovery"))
        assertTrue(src.contains(
            "val processed = stripVerifiedInStreamAudio("
        ))
        assertFalse(src.contains("deferPostProcess"))
        // Details road strips its expansion.
        val details = src.substringAfter(
            "Verified in-stream audio stripped\n" +
                "                // on the details road too"
        )
        assertTrue(details.contains(
            "stripVerifiedInStreamAudio("
        ))
        // Quality-tap variant road strips inside
        // the tap deadline.
        val variant = src.substringAfter(
            "suspend fun resolveVariantManual"
        ).substringBefore(
            "suspend fun fetchSubtitleDonorManual"
        )
        assertTrue(variant.contains(
            "stripVerifiedInStreamAudio("
        ))
        // Known-masters expansion road strips too.
        val expand = src.substringAfter(
            "fun expandKnownMasters"
        ).substringBefore(
            "All qualities of every master"
        )
        assertTrue(expand.contains(
            "stripVerifiedInStreamAudio("
        ))
        // Recovery dedupe is normalized.
        val recovery = src.substringAfter(
            "private fun recoverMissingTracks"
        ).substringBefore(
            "One master+pin quality choice"
        )
        assertTrue(recovery.contains(
            "normalizedTrackDedupeKey("
        ))
    }

    @Test fun placeholderOnlyManualDonorSelfTest() {
        // Pure decision: variants kept, nothing
        // playable, no failure verdict earned.
        assertTrue(isPlaceholderOnlyOutcome(
            videosEmpty = true,
            pendingVariantsEmpty = false,
            droppedEmpty = true
        ))
        // A real failure carries a dropped row and
        // still fails; a playable answer and a
        // variant-less empty answer are not it.
        assertFalse(isPlaceholderOnlyOutcome(
            true, false, droppedEmpty = false
        ))
        assertFalse(isPlaceholderOnlyOutcome(
            videosEmpty = false,
            pendingVariantsEmpty = false,
            droppedEmpty = true
        ))
        assertFalse(isPlaceholderOnlyOutcome(
            true, pendingVariantsEmpty = true, true
        ))
        // No health strike for placeholder-only.
        assertFalse(healthOutcomeRecordable(
            playable = false, manual = true,
            detailsOnly = false, rateLimited = false,
            neverTried = false, timedOut = false,
            deadlineDeferred = false,
            placeholderOnly = true
        ))
        val src = bridge()
        // Manual + donor: placeholder branch maps
        // to NOT_TRIED before FAILED, deferredOnly
        // + restore, in both roads.
        assertEquals(
            2,
            src.split(
                "placeholderOnly -> " +
                    "ManualPickState.NOT_TRIED"
            ).size - 1
        )
        val manual = src.substringAfter(
            "suspend fun fetchPendingManual"
        ).substringBefore(
            "suspend fun resolvePendingVariantForQuality"
        )
        assertTrue(manual.contains("placeholderOnly"))
        assertTrue(manual.contains("deferredOnlyKeys +="))
        val donor = src.substringAfter(
            "suspend fun fetchSubtitleDonorManual"
        ).substringBefore(
            "fun noteManualPickUnusable"
        )
        assertTrue(donor.contains("placeholderOnly"))
        assertTrue(donor.contains("deferredOnlyKeys +="))
        // Self-test: placeholder restores pending
        // deferredOnly, rotates behind untried
        // servers, parks no dropped row, and the
        // markFailed road is the else branch only.
        val selfTest = src.substringAfter(
            "suspend fun fetchNextPending"
        ).substringBefore(
            "suspend fun videos("
        )
        val phAt = selfTest.indexOf(
            "if (placeholderOnly) {"
        )
        // The outcome markFailed sits in the else
        // branch AFTER the placeholder branch (an
        // earlier markFailed is the stated-ERROR
        // hoster, a different road).
        val failAt = selfTest.indexOf(
            "pending.markFailed(", phAt
        )
        assertTrue(phAt >= 0 && failAt > phAt)
        assertTrue(selfTest.contains("deferredOnlyKeys +="))
        assertTrue(selfTest.contains(
            "pending.addPending(listOf(it))"
        ))
        assertTrue(selfTest.contains("!placeholderOnly"))
    }

    @Test fun variantMutexWaitBoundedByDeadline() {
        val src = bridge()
        val variant = src.substringAfter(
            "suspend fun resolveVariantManual"
        ).substringBefore(
            "suspend fun fetchSubtitleDonorManual"
        )
        // Lock wait timed out at the remaining tap
        // deadline; no unbounded withLock queueing.
        assertTrue(variant.contains(
            "withTimeoutOrNull(lockWaitMs)"
        ))
        assertTrue(variant.contains("variantMutex.lock()"))
        assertTrue(variant.contains(
            "variantMutex.unlock()"
        ))
        assertFalse(variant.contains(
            "variantMutex.withLock"
        ))
        // Deadline spent queueing answers the
        // original fallback, never invented time.
        assertTrue(variant.contains(
            "if (lockWaitMs <= 0L)"
        ))
        assertTrue(variant.contains(
            "?: return stripped(original)"
        ))
    }

    @Test fun stripReserveTime() {
        // Roomy window: prior legs stop 900ms
        // short of the shared deadline, the strip
        // keeps that slice.
        assertEquals(
            9_100L, preStripDeadlineMs(0L, 10_000L)
        )
        assertEquals(
            5_100L, preStripDeadlineMs(4_000L, 6_000L)
        )
        // Tiny window left whole: reserving would
        // starve both legs; strip runs cache-only.
        assertEquals(
            1_000L, preStripDeadlineMs(0L, 1_000L)
        )
        assertEquals(
            1_300L, preStripDeadlineMs(0L, 1_300L)
        )
        assertEquals(
            401L, preStripDeadlineMs(0L, 1_301L)
        )
        // All three shared-deadline roads reserve:
        // details expansion, post expansion +
        // recovery, known-masters expansion; the
        // strip itself keeps the full deadline.
        val src = bridge()
        assertTrue(src.contains("val preStripDeadline ="))
        assertTrue(src.contains(
            "recoverMissingTracks(\n" +
                "                expansion.videos, " +
                "preStripDeadline"
        ))
        assertTrue(src.contains(
            "stripVerifiedInStreamAudio(\n" +
                "            recovered, postDeadline"
        ))
        assertTrue(src.split("preStripDeadlineMs(")
            .size - 1 >= 4)
    }
}
