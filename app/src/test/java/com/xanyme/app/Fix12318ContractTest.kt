package com.xanyme.app

import com.xanyme.app.data.CallLedger
import com.xanyme.app.data.HosterIdentity
import com.xanyme.app.data.StreamEngine
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.PLAYER_SETTINGS_GROUPS
import com.xanyme.app.ui.screens.normalizePlayerSheetDoor
import com.xanyme.app.ui.screens.borrowSiblingSubtitles
import com.xanyme.app.ui.screens.manualPendingTargetIndex
import com.xanyme.app.ui.screens.mergeIncomingLinks
import com.xanyme.app.ui.screens.plainBitrateLabel
import com.xanyme.app.ui.screens.qualityGroupLabel
import com.xanyme.app.ui.screens.qualityRowIndices
import com.xanyme.app.ui.screens.qualityRowLanguage
import com.xanyme.app.ui.screens.qualityRowStableKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1.23.18 gates: AniDB hoster identity (Japanese/
 * English never merged), serial tiers + per-root cap,
 * exact attribution, GET/HEAD-only socket retry, no
 * shared-pool evictAll, 429 stop, compact settings +
 * phone source header pins. Pure helpers driven
 * directly; wiring source-traced (device proof owed).
 */
class Fix12318ContractTest {

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java"),
            File("src/main/java")
        )
        val root = roots.firstOrNull { it.exists() }
            ?: roots[0]
        return File(root, path).readText()
    }

    private fun aniDbLinks(): List<VideoLink> {
        val jp = HosterIdentity(
            "AniDB Japanese", "AniDB · Japanese",
            "Japanese", "soft"
        )
        val en = HosterIdentity(
            "AniDB English", "AniDB · English",
            "English", "dub"
        )
        return listOf(
            VideoLink(
                url = "https://cdn.example.com/jp/1080",
                quality = "1080p", subType = "soft",
                resolution = 1080, bitrate = 5_400_000,
                hoster = jp
            ),
            VideoLink(
                url = "https://cdn.example.com/jp/720",
                quality = "720p", subType = "soft",
                resolution = 720, hoster = jp
            ),
            VideoLink(
                url = "https://cdn.example.com/jp/360",
                quality = "360p", subType = "soft",
                resolution = 360, hoster = jp
            ),
            VideoLink(
                url = "https://cdn.example.com/en/1080",
                quality = "1080p", subType = "dub",
                resolution = 1080, hoster = en
            ),
            VideoLink(
                url = "https://cdn.example.com/en/720",
                quality = "720p", subType = "dub",
                resolution = 720, hoster = en
            ),
            VideoLink(
                url = "https://cdn.example.com/en/360",
                quality = "360p", subType = "dub",
                resolution = 360, hoster = en
            )
        )
    }

    @Test
    fun aniDbJapaneseEnglishGroupsNeverMerge() {
        val links = aniDbLinks()
        assertEquals(
            "Japanese", qualityRowLanguage(links[0])
        )
        assertEquals(
            "English", qualityRowLanguage(links[3])
        )
        assertEquals(
            "Japanese · Soft sub",
            qualityGroupLabel(links[0])
        )
        assertEquals(
            "English · Dub", qualityGroupLabel(links[3])
        )
        // All six rows survive row collapsing.
        val types = links.map { it.subType }
        assertEquals(
            6, qualityRowIndices(links, types, 0).size
        )
        assertTrue(
            qualityRowStableKey(links[0]) !=
                qualityRowStableKey(links[3])
        )
        // Same URL+title, different hoster identity:
        // merge keeps both choices.
        val sameUrl = links[3].copy(url = links[0].url)
        val (merged, fresh) = mergeIncomingLinks(
            listOf(links[0]), listOf(sameUrl)
        )
        assertEquals(2, merged.size)
        assertEquals(listOf(1), fresh)
        // Same identity returning fills tracks in place.
        val richer = links[0].copy(
            subtitleUrls = listOf(
                "English" to "https://cdn.example.com/en.vtt"
            )
        )
        val (merged2, fresh2) = mergeIncomingLinks(
            listOf(links[0]), listOf(richer)
        )
        assertEquals(1, merged2.size)
        assertTrue(fresh2.isEmpty())
        assertEquals(1, merged2[0].subtitleUrls.size)
        // Bitrate stated plain, rounded.
        assertEquals("5 Mbps", plainBitrateLabel(5_400_000))
        assertEquals("6 Mbps", plainBitrateLabel(5_600_000))
        assertEquals(null, plainBitrateLabel(null))
    }

    @Test
    fun aniDbServerBlocksHeaderOnce() {
        fun row(
            language: String, group: String, res: Int
        ) = StreamEngine.QualityPanelRow(
            label = "AniDB · ${res}p",
            group = group,
            server = "AniDB",
            language = language,
            resolution = res,
            serverBase = "AniDB"
        )
        val rows = listOf(
            row("Japanese", "Japanese · Soft sub", 1080),
            row("Japanese", "Japanese · Soft sub", 720),
            row("Japanese", "Japanese · Soft sub", 360),
            row("English", "English · Dub", 1080),
            row("English", "English · Dub", 720),
            row("English", "English · Dub", 360)
        )
        val entries = StreamEngine.buildQualityEntries(
            rows, rows.indices.toList()
        )
        val headers = entries.filter {
            it.contentType == "q-server"
        }.map { it.headerText }
        assertEquals(
            listOf(
                "AniDB · Japanese · Soft sub · 3 videos",
                "AniDB · English · Dub · 3 videos"
            ),
            headers
        )
        assertEquals(
            6, entries.count { it.contentType == "q-row" }
        )
    }

    @Test
    fun hosterIdentityDerivation() {
        val jp = StreamWalkPolicy.hosterIdentity(
            "AniDB Japanese", listOf("1080p")
        )
        assertEquals("Japanese", jp.statedLanguage)
        val fromData = StreamWalkPolicy.hosterIdentity(
            "AniDB", listOf("1080p"), "lang=eng"
        )
        assertEquals("English", fromData.statedLanguage)
        val silent = StreamWalkPolicy.hosterIdentity(
            "no_hoster_list", listOf("1080p")
        )
        assertEquals("", silent.name)
        assertFalse(silent.isStated)
    }

    @Test
    fun serialTiersPerRootAndHedge() {
        assertEquals(2, StreamWalkPolicy.perRootCap(true, false))
        assertEquals(2, StreamWalkPolicy.perRootCap(false, false))
        assertEquals(3, StreamWalkPolicy.perRootCap(false, true))
        // Hedge: strong/powerful manual, 7s, no
        // success, never weak, never after 429.
        assertTrue(
            StreamWalkPolicy.hedgeAllowed(
                manual = true, weak = false,
                elapsedMs = 7_000L, hasSuccess = false,
                rateLimited = false, alreadyHedged = false
            )
        )
        assertFalse(
            StreamWalkPolicy.hedgeAllowed(
                manual = true, weak = true,
                elapsedMs = 9_000L, hasSuccess = false,
                rateLimited = false, alreadyHedged = false
            )
        )
        assertFalse(
            StreamWalkPolicy.hedgeAllowed(
                manual = true, weak = false,
                elapsedMs = 9_000L, hasSuccess = false,
                rateLimited = true, alreadyHedged = false
            )
        )
        assertFalse(
            StreamWalkPolicy.hedgeAllowed(
                manual = false, weak = false,
                elapsedMs = 9_000L, hasSuccess = false,
                rateLimited = false, alreadyHedged = false
            )
        )
    }

    @Test
    fun abandonFiniteByTier() {
        // Weak: abandoned 3, manual total cap+2 = 4.
        val weak = StreamWalkPolicy.AbandonCap(
            weak = true, powerful = false
        )
        repeat(3) {
            assertTrue(weak.tryReserve(manual = true))
            weak.onAbandon(manual = true)
        }
        // First manual exempt (1.23.19): Play never
        // refused by lingering; parallel stays bounded.
        assertTrue(weak.tryReserve(manual = true))
        assertFalse(weak.tryReserve(manual = true))
        // Powerful: abandoned 6.
        val powerful = StreamWalkPolicy.AbandonCap(
            weak = false, powerful = true
        )
        repeat(6) {
            assertTrue(powerful.tryReserve(manual = true))
            powerful.onAbandon(manual = true)
        }
        assertTrue(powerful.tryReserve(manual = true))
        assertFalse(powerful.tryReserve(manual = true))
        // Background in flight never blocks manual.
        val mixed = StreamWalkPolicy.AbandonCap()
        repeat(2) {
            assertTrue(mixed.tryReserve(manual = false))
        }
        repeat(3) {
            assertTrue(mixed.tryReserve(manual = true))
        }
    }

    @Test
    fun attributionExactOrNonePins() {
        val net = src(
            "eu/kanade/tachiyomi/network/NetworkHelper.kt"
        )
        assertFalse(net.contains("uniqueDeepest"))
        assertTrue(net.contains("attributionOf"))
        assertTrue(net.contains("\"other-source\""))
        assertTrue(net.contains("\"unattributed\""))
        // Ledger mismatch visible in the line.
        val line = CallLedger.lineOf(
            CallLedger.Entry(
                atMs = 0L, stage = "servers",
                method = "GET", host = "example.com",
                status = 200,
                attribution = "other-source"
            )
        )
        assertTrue(
            line.contains("[attribution: other-source]")
        )
        val exact = CallLedger.lineOf(
            CallLedger.Entry(
                atMs = 0L, stage = "servers",
                method = "GET", host = "example.com",
                status = 200, attribution = "exact"
            )
        )
        assertFalse(exact.contains("attribution"))
    }

    @Test
    fun socketRetryGetHeadOnlyNoSharedEvict() {
        val net = src(
            "eu/kanade/tachiyomi/network/NetworkHelper.kt"
        )
        // 1.23.19: GET/HEAD + proven read-only catalog
        // GraphQL query POST only; writes never replay.
        assertTrue(net.contains("isReadOnlyCatalogPost"))
        assertTrue(src("eu/kanade/tachiyomi/network/NetworkIsolation.kt").contains("GraphQlOperation.READ"))
        assertFalse(
            net.contains("\n            client.connectionPool.evictAll()")
        )
        assertFalse(
            net.contains(
                "sourceClient.connectionPool.evictAll()"
            )
        )
        // No pool is evicted per retry at all: a
        // fresh throwaway pool per retry instead.
        assertFalse(
            net.contains(
                "http1RetryClient.connectionPool.evictAll()"
            )
        )
        assertTrue(net.contains("freshSocketRetryCapMs"))
        assertTrue(net.contains("retryClientFor"))
    }

    @Test
    fun rateLimitStopAndDrainPins() {
        val bridge = src(
            "com/xanyme/app/data/ExtensionBridge.kt"
        )
        // 429: stop launching + same-host cancel.
        assertTrue(bridge.contains("rateLimitedSeen = true"))
        assertTrue(bridge.contains("limitedRoot"))
        // Pending during walk + answered removal.
        assertTrue(
            bridge.contains("Pending published DURING")
        )
        assertTrue(bridge.contains("answered = ordered"))
        // Drain pause/resume + retained retry.
        assertTrue(
            bridge.contains("retainedDomains.clear()")
        )
        assertTrue(bridge.contains("drainWasActive"))
        assertFalse(bridge.contains("DRAIN_MAX_ROUNDS"))
        // Identity threading end to end.
        assertTrue(bridge.contains("hosterIdentityFor"))
        assertTrue(bridge.contains("identities = identities"))
        val screen = src(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        assertTrue(screen.contains("hoster = arrival.identity"))
        assertTrue(
            screen.contains("queueManualQualityIntent")
        )
    }

    @Test
    fun settingsAndHeaderPins() {
        // Eight list-first groups, no Server tab
        // (servers live inside Quality); the gear
        // (null / unknown door) opens the list, and
        // the old Quality door still reports "server".
        assertEquals(
            listOf(
                "Playback", "Quality", "Audio",
                "Subtitles", "Gestures & seek",
                "Player layout", "Speed", "Advanced"
            ),
            PLAYER_SETTINGS_GROUPS.map { it.second }
        )
        assertEquals(
            "server", normalizePlayerSheetDoor("quality")
        )
        assertEquals(
            "player", normalizePlayerSheetDoor(null)
        )
        assertEquals(
            "player", normalizePlayerSheetDoor("gear")
        )
        val panels = src(
            "com/xanyme/app/ui/screens/PlayerPanels.kt"
        )
        // List-first groups, reserved ghost slots.
        assertTrue(panels.contains("Choose video quality"))
        assertFalse(panels.contains("height(34.dp)"))
        assertFalse(panels.contains("height(16.dp)\n                                        )"))
        // Compact rows: phone 64, TV 56, headers 32.
        assertTrue(panels.contains("big -> 72.dp"))
        assertTrue(panels.contains("du(32f)"))
        val browse = src(
            "com/xanyme/app/ui/screens/" +
                "SourceBrowseScreen.kt"
        )
        assertTrue(browse.contains("Phone compact header"))
        assertTrue(browse.contains("Icons.Filled.ArrowBack"))
        assertTrue(browse.contains(".height(48.dp)"))
        assertTrue(browse.contains(".height(52.dp)"))
        // Version pin.
        val gradle = listOf(
            File("app/build.gradle.kts"),
            File("build.gradle.kts")
        ).first { it.exists() }.readText()
        assertTrue(gradle.contains("versionCode = 158"))
        assertTrue(
            gradle.contains("versionName = \"1.23.26\"")
        )
    }

    // ---- Gate P1 fixes (second check) ----

    @Test
    fun p1RateLimitCancelKeepsLandedSuccess() {
        // P1-1: index 1 already completed (landed
        // success later in the done list) — the 429
        // at index 0 cancels only still-running
        // same-root work, never the completed sibling.
        val roots = mapOf(
            0 to "host:example", 1 to "host:example",
            2 to "host:example", 3 to "host:other"
        )
        assertEquals(
            listOf(2),
            StreamWalkPolicy.rateLimitCancelIndices(
                roots, completedIndices = setOf(0, 1),
                limitedRoot = "host:example"
            )
        )
    }

    @Test
    fun p1HosterKeyCarriedLanguageSeparates() {
        // P1-2: same name/address/internal, carried
        // titles state Japanese vs English — two keys.
        val jp = StreamWalkPolicy.hosterPendingKey(
            "AniDB", "https://example.com/embed", "",
            listOf("Japanese 1080p")
        )
        val en = StreamWalkPolicy.hosterPendingKey(
            "AniDB", "https://example.com/embed", "",
            listOf("English 1080p")
        )
        assertTrue(jp != en)
        assertEquals(
            jp,
            StreamWalkPolicy.hosterPendingKey(
                "AniDB", "https://example.com/embed", "",
                listOf("Japanese 1080p")
            )
        )
        // P1-3: identity key separates JP/EN at one
        // dedupe key.
        assertTrue(
            StreamWalkPolicy.videoIdentityKey(
                "url|1080p", "anidb|japanese|soft"
            ) != StreamWalkPolicy.videoIdentityKey(
                "url|1080p", "anidb|english|dub"
            )
        )
    }

    @Test
    fun p1HedgeSerialLaneRootCapCandidateAge() {
        // P1-6: in-flight JP lane on root example,
        // started 8 s ago.
        val now = 100_000L
        val inFlight = mapOf(
            0 to "host:example|anidb|japanese|sub"
        )
        val started = mapOf(0 to now - 8_000L)
        fun hedge(
            candidates: List<Int>,
            keys: Map<Int, String>,
            cap: Int = 2,
            startedAt: Map<Int, Long> = started,
            manual: Boolean = true,
            weak: Boolean = false
        ) = StreamWalkPolicy.hedgeCandidateIndex(
            candidateIndices = candidates,
            serialKeyOf = { keys.getValue(it) },
            inFlightSerialKeys = inFlight,
            inFlightStartedAtMs = startedAt,
            perRootCap = cap, nowMs = now,
            manual = manual, weak = weak,
            hasSuccess = false, rateLimited = false,
            alreadyHedged = false
        )
        // Distinct lane, same root, under cap: hedges.
        assertEquals(
            2,
            hedge(
                listOf(2),
                mapOf(2 to "host:example|anidb|english|dub")
            )
        )
        // Same serial lane: never.
        assertEquals(
            null,
            hedge(
                listOf(1),
                mapOf(1 to "host:example|anidb|japanese|sub")
            )
        )
        // Root already at cap: never.
        assertEquals(
            null,
            hedge(
                listOf(2),
                mapOf(2 to "host:example|anidb|english|dub"),
                cap = 1
            )
        )
        // Candidate only 1 s old (walk may be old):
        // no hedge yet.
        assertEquals(
            null,
            hedge(
                listOf(2),
                mapOf(2 to "host:example|anidb|english|dub"),
                startedAt = mapOf(0 to now - 1_000L)
            )
        )
        // Weak / background: never.
        assertEquals(
            null,
            hedge(
                listOf(2),
                mapOf(2 to "host:example|anidb|english|dub"),
                weak = true
            )
        )
        assertEquals(
            null,
            hedge(
                listOf(2),
                mapOf(2 to "host:example|anidb|english|dub"),
                manual = false
            )
        )
    }

    @Test
    fun p1DroppedRetryIdentityNotSuffix() {
        // P1-7: dropped numbered "(2)", pending
        // marked "#456" — each duplicate resolves its
        // own pending row, tappable.
        val dropped = listOf("AniDB", "AniDB (2)")
        val pending = listOf("AniDB #111", "AniDB #222")
        assertEquals(
            "AniDB #111",
            StreamWalkPolicy.droppedRetryPick(
                dropped, 0, pending
            )
        )
        assertEquals(
            "AniDB #222",
            StreamWalkPolicy.droppedRetryPick(
                dropped, 1, pending
            )
        )
        // Language still separates.
        assertEquals(
            "AniDB · English #222",
            StreamWalkPolicy.droppedRetryPick(
                listOf("AniDB · English (2)"), 0,
                listOf(
                    "AniDB · Japanese #111",
                    "AniDB · English #222"
                )
            )
        )
        // Bare dropped never claims a stated-language
        // pending row.
        assertEquals(
            null,
            StreamWalkPolicy.droppedRetryPick(
                listOf("AniDB"), 0,
                listOf("AniDB · Japanese #111")
            )
        )
    }

    @Test
    fun p1ManualRateLimitRetryStreamNever() {
        // P1-9: stream block is the whole walk.
        assertFalse(
            StreamWalkPolicy.manualRateLimitRetryAllowed(
                streamRoad = true
            )
        )
        assertTrue(
            StreamWalkPolicy.manualRateLimitRetryAllowed(
                streamRoad = false
            )
        )
        val gate = src(
            "com/xanyme/app/data/SourceRateGate.kt"
        )
        assertTrue(
            gate.contains("manualRateLimitRetryAllowed")
        )
    }

    @Test
    fun p1ManualPickTargetIdentityIntent() {
        // P1-10: JP and EN share one URL; the pick
        // was EN and intent resolution is 720 — the
        // target is EN 720, never JP by URL, never
        // ranked-first 1080.
        val links = aniDbLinks()
        val jp1080 = links[0]
        val en1080 = links[3].copy(url = jp1080.url)
        val en720 = links[4]
        val merged = listOf(jp1080, en1080, en720)
        val incoming = listOf(en1080, en720)
        assertEquals(
            2,
            manualPendingTargetIndex(
                merged, incoming, emptyList(), 720
            )
        )
        // Fresh rows: intent still beats first-fresh.
        assertEquals(
            2,
            manualPendingTargetIndex(
                merged, incoming, listOf(1, 2), 720
            )
        )
        assertEquals(
            1,
            manualPendingTargetIndex(
                merged, incoming, listOf(1, 2), 1080
            )
        )
    }

    @Test
    fun p2MergeIdentityAppearsAndDonorSameUrl() {
        val links = aniDbLinks()
        // Identity appears: unstated existing row +
        // stated arrival at same URL+quality merges
        // in place, no duplicate.
        val unstated = links[0].copy(
            hoster = HosterIdentity()
        )
        val (merged, fresh) = mergeIncomingLinks(
            listOf(unstated), listOf(links[0])
        )
        assertEquals(1, merged.size)
        assertTrue(fresh.isEmpty())
        assertEquals(
            "Japanese", merged[0].hoster.statedLanguage
        )
        // Ambiguous: two unstated same-URL rows, a
        // stated arrival claims neither by guess.
        val (merged2, _) = mergeIncomingLinks(
            listOf(unstated, unstated.copy()),
            listOf(links[0])
        )
        assertEquals(3, merged2.size)
        // Donor same URL: EN dub sharing the JP soft
        // donor's URL still borrows its subtitles.
        val donor = links[0].copy(
            subtitleUrls = listOf(
                "English" to "https://cdn.example.com/en.vtt"
            )
        )
        val recipient = links[3].copy(url = donor.url)
        val borrowed = borrowSiblingSubtitles(
            listOf(donor, recipient)
        )
        assertEquals(1, borrowed[1].subtitleUrls.size)
        assertTrue(
            borrowed[1].borrowedSubtitlesFrom.isNotBlank()
        )
    }

    @Test
    fun p1WiringPins() {
        val bridge = src(
            "com/xanyme/app/data/ExtensionBridge.kt"
        )
        // P1-1/P1-5/P1-6 walk + coordination.
        assertTrue(bridge.contains("rateLimitCancelIndices"))
        assertTrue(bridge.contains("hedgeCandidateIndex"))
        assertTrue(bridge.contains("activeExtraction"))
        assertTrue(bridge.contains("sharedIndices"))
        assertTrue(bridge.contains("peekByName"))
        // P1-2/P1-3 identity keys.
        assertTrue(bridge.contains("hosterPendingKey"))
        assertTrue(bridge.contains("videoIdentityKey"))
        assertTrue(
            bridge.contains("identityByVideoInstance")
        )
        // P1-8 failed moves out of untried; drain
        // pops only the untried queue.
        assertTrue(
            bridge.contains("MOVES the server out of")
        )
        assertTrue(bridge.contains("failedKeys"))
        val screen = src(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        // P1-4 door change reaches drain + refresh.
        assertTrue(screen.contains("onDoorChanged"))
        assertTrue(screen.contains("sheetDoor == \"server\""))
        assertTrue(
            screen.contains("manualPendingTargetIndex")
        )
        val panels = src(
            "com/xanyme/app/ui/screens/PlayerPanels.kt"
        )
        // Dropped-only Retry resolves the exact slot
        // (slotless: name+type/language occurrence).
        assertTrue(
            panels.contains("resolveDroppedRetryRow(")
        )
        assertTrue(
            panels.contains("qualityDroppedSlotIds")
        )
        assertTrue(panels.contains("onDoorChanged(playerSheetDoorForGroup(group))"))
        // P2 ledger global + header Back target
        // (declutter 1.23.25: one 52dp row, Back is a
        // 48dp target inside it).
        val net = src(
            "eu/kanade/tachiyomi/network/NetworkHelper.kt"
        )
        assertTrue(net.contains("sourceId == 0L"))
        assertTrue(net.contains("\"global\""))
        val browse = src(
            "com/xanyme/app/ui/screens/" +
                "SourceBrowseScreen.kt"
        )
        assertTrue(browse.contains(".height(52.dp)"))
        assertTrue(
            browse.contains(
                "Modifier.width(48.dp).height(48.dp)"
            )
        )
    }
}
