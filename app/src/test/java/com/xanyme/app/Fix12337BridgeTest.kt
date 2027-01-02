package com.xanyme.app

import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.HosterIdentity
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.healthOutcomeRecordable
import com.xanyme.app.data.isPlaceholderOnlyOutcome
import com.xanyme.app.data.normalizedTrackDedupeKey
import com.xanyme.app.data.preStripDeadlineMs
import com.xanyme.app.data.representativeInitialized
import com.xanyme.app.data.variantNeedsFreshResolve
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.model.VideoType
import okhttp3.Headers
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
        // Self-test never marks FAILED now.
        assertTrue(phAt >= 0)
        assertFalse(selfTest.contains(
            "pending.markFailed("))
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

    // ---- Full-fact video identity ----

    private fun identityVideo(
        url: String = "https://cdn.example/master.m3u8",
        bitrate: Int? = 2_500_000,
        headers: Headers? = Headers.headersOf(
            "Referer", "https://embed.example/",
            "Cookie", "session=abc"
        ),
        initialized: Boolean = true,
        subs: List<Track> = listOf(
            Track("https://cdn.example/en.vtt", "en")
        ),
        audios: List<Track> = listOf(
            Track("https://cdn.example/ja.m4a", "ja")
        )
    ): Video = Video(
        videoUrl = url, videoTitle = "720p",
        resolution = 720, bitrate = bitrate,
        headers = headers, subtitleTracks = subs,
        audioTracks = audios,
        initialized = initialized
    )

    @Test fun videoDedupeFullFacts() {
        val b = ExtensionBridge
        val base = identityVideo()
        val baseKey = b.videoDedupeKey(base)
        // Exact copy dedupes; header name case and
        // order are not identity.
        assertEquals(baseKey, b.videoDedupeKey(
            identityVideo(headers = Headers.headersOf(
                "cookie", "session=abc",
                "referer", "https://embed.example/"
            ))
        ))
        // Every stated fact separates.
        assertNotEquals(baseKey, b.videoDedupeKey(
            identityVideo(bitrate = 800_000)))
        assertNotEquals(baseKey, b.videoDedupeKey(
            identityVideo(headers = Headers.headersOf(
                "Referer", "https://embed.example/",
                "Cookie", "session=xyz"
            ))))
        assertNotEquals(baseKey, b.videoDedupeKey(
            identityVideo(initialized = false)))
        assertNotEquals(baseKey, b.videoDedupeKey(
            identityVideo(subs = listOf(
                Track("https://cdn.example/hi.vtt", "hi")
            ))))
        assertNotEquals(baseKey, b.videoDedupeKey(
            identityVideo(audios = listOf(
                Track("https://cdn.example/en.m4a", "en")
            ))))
        val typed = identityVideo().apply {
            type = VideoType.HLS
            mimeType = "application/x-mpegURL"
        }
        assertNotEquals(
            baseKey, b.videoDedupeKey(typed))
        val mimeOnly = identityVideo().apply {
            mimeType = "video/mp4"
        }
        assertNotEquals(
            baseKey, b.videoDedupeKey(mimeOnly))
    }

    @Test fun videoIdentitySlotAndPinTwins() {
        val b = ExtensionBridge
        val url =
            "https://cdn.example/twins-${System.nanoTime()}.m3u8"
        val slotA = HosterIdentity(
            name = "AniDB",
            displayLabel = "AniDB · Japanese",
            statedLanguage = "Japanese",
            statedType = "sub", slotId = "slot:a"
        )
        val slotB = slotA.copy(slotId = "slot:b")
        val videoA = identityVideo(url = url)
        val videoB = identityVideo(url = url)
        // Slot twins never share an identity key.
        assertNotEquals(
            b.videoIdentityKey(videoA, slotA),
            b.videoIdentityKey(videoB, slotB)
        )
        // Registry: exact instances answer their
        // own twin; an unregistered equal copy is
        // ambiguous and answers unstated, never
        // the other twin's facts.
        b.registerHosterIdentity(videoA, slotA)
        b.registerHosterIdentity(videoB, slotB)
        assertEquals(
            slotA, b.hosterIdentityFor(videoA))
        assertEquals(
            slotB, b.hosterIdentityFor(videoB))
        assertNull(b.hosterIdentityFor(
            identityVideo(url = url)))
        // Pin twins: Auto vs pinned 720 of one
        // master are different identities.
        val auto = identityVideo(url = url)
        val pinned = identityVideo(url = url)
        b.registerMasterPin(
            auto,
            ExtensionBridge.MasterPin(url, null, 0L)
        )
        b.registerMasterPin(
            pinned,
            ExtensionBridge.MasterPin(
                url, 720, 2_500_000L)
        )
        assertNotEquals(
            b.videoIdentityKey(auto, slotA),
            b.videoIdentityKey(pinned, slotA)
        )
        assertTrue(b.videoIdentityKey(auto, slotA)
            .contains("|pin:$url:auto:0"))
    }

    @Test fun pendingVariantsFullDedupeSource() {
        val src = bridge()
        val add = src.substringAfter(
            "fun addPendingVariants("
        ).substringBefore("fun pendingVariants(")
        // Dedupe by full identity key (audio/sub/
        // bitrate/headers/type/initialized/slot/
        // pin), never URL+title alone.
        assertTrue(add.contains("videoIdentityKey("))
        assertFalse(add.contains(
            "it.video.videoUrl =="))
    }

    @Test fun expansionKeepOriginalBareFactless() {
        val src = bridge()
        val expand = src.substringAfter(
            "private fun expandAutoMaster("
        )
        // Bare 420 cleans from the base name; a
        // stated height the master does not
        // declare keeps the original row; factless
        // never labels 0p.
        assertTrue(expand.contains("480|420|360"))
        assertTrue(expand.contains("Always keep the stated original"))
        assertTrue(expand.contains(
            "listOf(video) + rows"))
        assertTrue(expand.contains(
            "\"Quality not stated\""))
        assertFalse(expand.contains(
            "else -> \"\${row.height}p\""))
    }

    // ---- Creator origin: strike / park ----

    @Test fun creatorOriginStrikeGate() {
        fun recordable(
            origin: StreamWalkPolicy.RoadOrigin?,
            manual: Boolean = true,
            detailsOnly: Boolean = false,
            playable: Boolean = false
        ) = healthOutcomeRecordable(
            playable = playable, manual = manual,
            detailsOnly = detailsOnly,
            rateLimited = false, neverTried = false,
            timedOut = false,
            deadlineDeferred = false,
            placeholderOnly = false,
            origin = origin
        )
        val o = StreamWalkPolicy.RoadOrigin.values()
        // PLAY/TAP strike; DETAILS/LOAD_ALL/
        // SELF_TEST never, even manual=true.
        assertEquals(
            listOf(true, true, false, false, false, false),
            o.map { recordable(it) }
        )
        // Playable records from every origin;
        // detailsOnly blocks a tap strike.
        assertTrue(o.all {
            recordable(it, playable = true)
        })
        assertFalse(recordable(
            StreamWalkPolicy.RoadOrigin.TAP,
            detailsOnly = true
        ))
        // Legacy flag reading unchanged.
        assertTrue(recordable(null, manual = true))
        assertFalse(recordable(null, manual = false))
    }

    @Test fun originCallerAndRacedStampSource() {
        val src = bridge()
        // loadAll caller names manual; origin is
        // LOAD_ALL either way.
        assertTrue(src.contains(
            "includeFailedServers: Boolean = true,\n" +
                "        manual: Boolean = false"))
        assertTrue(src.contains("manual = manual,"))
        // fetchNext honours its manual param on
        // lane, extraction and origin.
        val next = src.substringAfter(
            "suspend fun fetchNextPending("
        ).substringBefore("suspend fun videos(")
        assertTrue(next.contains(
            "source, manual = manual,"))
        assertTrue(next.contains("origin = origin"))
        assertFalse(next.contains("manual = false"))
        // Creator stamp: guarded stamps outcome,
        // registration stamps in-flight, apply
        // sites strike/park by the stamp.
        assertTrue(src.contains(
            ".also { it.origin = origin }"))
        assertTrue(src.contains(
            "originManual(\n" +
                "                                            outcome.origin"))
        assertTrue(src.contains(
            "parkDroppedAllowed(\n" +
                "                outcome.origin"))
        assertTrue(src.split("origin = outcome.origin")
            .size - 1 >= 4)
        assertTrue(src.split(".LOAD_ALL")
            .size - 1 >= 3)
        assertTrue(src.split("RoadOrigin.TAP")
            .size - 1 >= 3)
    }
}
