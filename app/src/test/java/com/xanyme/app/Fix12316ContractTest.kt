package com.xanyme.app

import com.xanyme.app.data.CwKind
import com.xanyme.app.data.Diagnostics
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.MalBaseline
import com.xanyme.app.data.malPendingCount
import com.xanyme.app.data.StreamEngine
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.VideoLink
import com.xanyme.app.data.deriveContinueWatching
import com.xanyme.app.data.syncDetailLines
import com.xanyme.app.ui.screens.borrowSiblingSubtitles
import com.xanyme.app.ui.screens.extensionQualityText
import com.xanyme.app.ui.screens.mergeIncomingLinks
import com.xanyme.app.ui.screens.PlaybackIntent
import com.xanyme.app.ui.screens.parseSecondaryCues
import com.xanyme.app.ui.screens.rankLinkIndices
import com.xanyme.app.ui.screens.readBoundedBytes
import com.xanyme.app.ui.screens.wantedAudioLanguage
import com.xanyme.app.ui.screens.qualityRowStableKey
import com.xanyme.app.ui.screens.secondaryCueAt
import eu.kanade.tachiyomi.network.RequestDeadline
import eu.kanade.tachiyomi.network.normalizeUrlForPlayback
import eu.kanade.tachiyomi.network.SourceUrlContext
import eu.kanade.tachiyomi.network.UnusableUrlException
import eu.kanade.tachiyomi.network.normalizeUrlForHttp
import eu.kanade.tachiyomi.network.requireHttpUrl
import eu.kanade.tachiyomi.network.urlShapeClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * 1.23.16 fix build, regression rows 628-644:
 * scheme-less host doors, Quality freeze/stable keys,
 * late subtitle donor, server health + resolve-defer,
 * sync truth. Pure policy driven directly; wiring is
 * pinned by source text. Device proof owed.
 */
class Fix12316ContractTest {

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java"),
            File("src/main/java")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        return File(root, path).readText()
    }

    // ---- Row 628: scheme-less normalization ----

    @Test fun absoluteUrlByteIdentical() {
        val url = "https://cdn.example.com/v/1.m3u8?sig=Ab%2FCd"
        assertEquals(url, normalizeUrlForHttp(url))
    }

    @Test fun blobUnwrapAndBareBlobFails() {
        assertEquals(
            "https://cdn.example.com/v.m3u8",
            normalizeUrlForHttp(
                "blob:https://cdn.example.com/v.m3u8"
            )
        )
        assertNull(normalizeUrlForHttp("blob:9f2c-uuid"))
        assertEquals("blob", urlShapeClass("blob:9f2c-uuid"))
    }

    @Test fun escapedAndEntityForms() {
        assertEquals(
            "https://cdn.example.com/v.m3u8?a=1&b=2",
            normalizeUrlForHttp(
                "https:\\/\\/cdn.example.com\\/v.m3u8" +
                    "?a=1&amp;b=2"
            )
        )
        assertEquals(
            "https://cdn.example.com/v.m3u8",
            normalizeUrlForHttp(
                "https:\\\\cdn.example.com\\v.m3u8"
            )
        )
    }

    @Test fun singleSlashAndNoSlashScheme() {
        assertEquals(
            "https://cdn.example.com/v.m3u8",
            normalizeUrlForHttp("https:/cdn.example.com/v.m3u8")
        )
        assertEquals(
            "https://cdn.example.com/v.m3u8",
            normalizeUrlForHttp("https:cdn.example.com/v.m3u8")
        )
    }

    @Test fun protocolRelativeAndBareHost() {
        assertEquals(
            "https://cdn.example.com/v.m3u8",
            normalizeUrlForHttp("//cdn.example.com/v.m3u8")
        )
        assertEquals(
            "https://cdn.example.com/v/1.m3u8",
            normalizeUrlForHttp("cdn.example.com/v/1.m3u8")
        )
        assertEquals(
            "https://cdn.example.com:8443/v.m3u8",
            normalizeUrlForHttp("cdn.example.com:8443/v.m3u8")
        )
    }

    @Test fun relativeAgainstBase() {
        val base = "https://site.example/watch/ep1"
        assertEquals(
            "https://site.example/embed/1",
            normalizeUrlForHttp("/embed/1", base)
        )
        assertEquals(
            "https://site.example/watch/subs/en.vtt",
            normalizeUrlForHttp("subs/en.vtt", base)
        )
        assertEquals(
            "https://site.example/subs/en.vtt",
            normalizeUrlForHttp("../subs/en.vtt", base)
        )
        // A filename is not a bare host.
        assertEquals(
            "https://site.example/watch/video.mp4",
            normalizeUrlForHttp("video.mp4", base)
        )
    }

    @Test fun otherSchemeRejectedTypedShapeOnly() {
        assertNull(
            normalizeUrlForHttp("rtsp://cdn.example.com/v")
        )
        try {
            requireHttpUrl("blob:secret-uuid-value")
            fail("expected UnusableUrlException")
        } catch (e: UnusableUrlException) {
            assertEquals("blob", e.shape)
            assertFalse(e.message!!.contains("secret"))
        }
    }

    @Test fun sourceBaseContextRidesAndRestores() {
        assertNull(SourceUrlContext.currentBase())
        val resolved = SourceUrlContext.withBase(
            "https://source.example/anime/ep1"
        ) {
            normalizeUrlForHttp("/embed/9")
        }
        assertEquals("https://source.example/embed/9", resolved)
        assertNull(SourceUrlContext.currentBase())
    }

    @Test fun failedPlainReasonSchemeBranch() {
        assertEquals(
            "Gave a link the player can't use",
            StreamWalkPolicy.failedPlainReason(
                "unusable link shape (bare-host): " +
                    "link player can't use"
            )
        )
        // 429 stays rate-limit, never Unlock/scheme.
        val rate = StreamWalkPolicy.failedPlainReason(
            "HTTP 429 too many requests"
        )
        assertFalse(rate.contains("can't use"))
        assertFalse(rate.lowercase().contains("unlock"))
    }

    @Test fun diagnosticsShapeScrub() {
        assertEquals(
            "protocol-relative",
            Diagnostics.linkShapeClass("//cdn.example.com/v?sig=x")
        )
        val scrubbed = Diagnostics.scrubForCopy(
            "failed //cdn.example.com/v.m3u8?sig=SECRET " +
                "and blob:https://cdn.example.com/v?sig=SECRET"
        )
        assertFalse(scrubbed.contains("SECRET"))
        assertFalse(scrubbed.contains("cdn.example.com"))
    }

    @Test fun hostDoorsNeverRawFallback() {
        val requests = src(
            "eu/kanade/tachiyomi/network/Requests.kt"
        )
        assertTrue(requests.contains("requireHttpUrl(url)"))
        assertFalse(requests.contains("?: url"))
        val keiyoushi = src("keiyoushi/utils/Network.kt") +
            src("keiyoushi/network/OkHttp.kt")
        assertTrue(keiyoushi.contains("requireHttpUrl"))
        assertFalse(keiyoushi.contains("?: url"))
        val bridge = src("com/xanyme/app/data/ExtensionBridge.kt")
        // Opaque hoster IDs pass through untouched;
        // normalization only at fetch doors/context.
        assertFalse(bridge.contains("normalizeHosterUrl"))
        assertTrue(bridge.contains("source.getVideoList(hoster)"))
        assertTrue(bridge.contains("hosterFetchBase"))
        assertTrue(
            bridge.contains("SourceUrlContext.withBaseSuspend")
        )
        assertTrue(bridge.contains("UnusableUrlException("))
    }

    // ---- Row 632: Quality freeze / stable keys ----

    private fun row(
        serverBase: String,
        language: String,
        resolution: Int,
        group: String = "Dub",
        linkIndex: Int = -1,
        detail: String = ""
    ) = StreamEngine.QualityPanelRow(
        label = "$language · ${resolution}p",
        group = group,
        detail = detail,
        server = serverBase,
        language = language,
        resolution = resolution,
        linkIndex = linkIndex,
        stableKey = "dub|$serverBase|$resolution|" +
            language.lowercase(),
        serverBase = serverBase
    )

    @Test fun stableIdIgnoresMutableFields() {
        val a = row("AniDB", "Japanese", 1080, linkIndex = 3)
        val b = a.copy(
            linkIndex = 9, detail = "H.264 · 2.1 Mbps",
            badge = "Playing", label = "changed"
        )
        assertEquals(
            StreamEngine.qualityContentId(a),
            StreamEngine.qualityContentId(b)
        )
    }

    @Test fun frozenOrderAppendsArrivals() {
        val frozen = StreamEngine.FrozenQualityOrder()
        val byLabel = compareBy<StreamEngine.QualityPanelRow> {
            it.label
        }
        val first = listOf(
            row("Beep", "Japanese", 720),
            row("AniDB", "Japanese", 1080)
        )
        val firstOrder = frozen.update(first, byLabel)
        // Arrivals sorted among themselves at open.
        assertEquals(listOf(1, 0), firstOrder)
        // A late arrival that would sort first appends;
        // visible rows never move.
        val grown = first + row("Aardvark", "English", 1080)
        assertEquals(
            listOf(1, 0, 2),
            frozen.update(grown, byLabel)
        )
    }

    @Test fun serverBlockContiguousLanguageInsideRow() {
        // 1.23.18 rows 687/692: Japanese and English
        // are SEPARATE AniDB blocks, header once each
        // carrying language + type + count — never one
        // merged AniDB bucket. Beep single row needs
        // no server header.
        val rows = listOf(
            row("AniDB", "Japanese", 1080),
            row("AniDB", "Japanese", 720),
            row("AniDB", "English", 1080),
            row("AniDB", "English", 720),
            row("Beep", "English", 720)
        )
        val entries = StreamEngine.buildQualityEntries(
            rows, rows.indices.toList()
        )
        val serverHeaders = entries.filter {
            it.contentType == "q-server"
        }
        assertEquals(2, serverHeaders.size)
        assertEquals(
            "AniDB \u00b7 Japanese \u00b7 Dub \u00b7 2 videos",
            serverHeaders[0].headerText
        )
        assertEquals(
            "AniDB \u00b7 English \u00b7 Dub \u00b7 2 videos",
            serverHeaders[1].headerText
        )
        assertEquals(2, serverHeaders[0].blockRowCount)
        assertEquals(2, serverHeaders[1].blockRowCount)
        assertEquals(
            "qs:dub|anidb|japanese|dub",
            serverHeaders[0].key
        )
        assertEquals(
            "qs:dub|anidb|english|dub",
            serverHeaders[1].key
        )
        val rowKeys = entries.filter {
            it.contentType == "q-row"
        }.map { it.key }
        assertEquals(5, rowKeys.toSet().size)
        assertTrue(rowKeys.none { it.contains("seq") })
    }

    @Test fun sameLanguageHeaderCarriesLanguage() {
        val rows = listOf(
            row("AniDB", "Japanese", 1080),
            row("AniDB", "Japanese", 720)
        )
        val entries = StreamEngine.buildQualityEntries(
            rows, rows.indices.toList()
        )
        val header = entries.first {
            it.contentType == "q-server"
        }
        assertEquals(
            "AniDB · Japanese · Dub · 2 videos",
            header.headerText
        )
    }

    @Test fun qualityPanelPins() {
        val panels = src(
            "com/xanyme/app/ui/screens/PlayerPanels.kt"
        )
        assertTrue(panels.contains("FrozenQualityOrder"))
        // Merged Server tab (1.23.22): entry content
        // types live in StreamEngine; the panel keys
        // quality rows by server block + quality.
        val engine = src(
            "com/xanyme/app/data/StreamEngine.kt"
        )
        assertTrue(engine.contains("contentType = \"q-row\""))
        assertTrue(panels.contains("\"srvq:\" + block.key"))
        assertTrue(
            panels.contains("remember(focusKey, label)")
        )
        // Show-fully typed rows wrap whole instead of
        // reserving a fixed one-line detail height.
        assertTrue(panels.contains("wrapDetail = true"))
        assertFalse(
            panels.contains("reserveDetailHeight = true")
        )
        assertFalse(panels.contains("headerSeq"))
    }

    // ---- Row 633: late subtitle donor ----

    private fun link(
        url: String,
        quality: String,
        subType: String,
        subs: List<Pair<String, String>> = emptyList(),
        headers: Map<String, String> = emptyMap()
    ) = VideoLink(
        url = url, quality = quality, subType = subType,
        subtitleUrls = subs, headers = headers
    )

    @Test fun lateDonorUnionAttachesToPlaying() {
        val playing = link(
            "https://beep.example/v.m3u8", "Beep Dub", "dub"
        )
        val donor = link(
            "https://yuki.example/v.m3u8", "Yuki Soft", "soft",
            subs = listOf(
                "English" to "https://subs.example/en.vtt"
            ),
            headers = mapOf(
                "Referer" to "https://yuki.example/",
                "Cookie" to "must-not-ride"
            )
        )
        // First batch: no donor yet, nothing invented.
        assertTrue(
            borrowSiblingSubtitles(listOf(playing))[0]
                .subtitleUrls.isEmpty()
        )
        // Late arrival: union re-run attaches.
        val merged = borrowSiblingSubtitles(
            listOf(playing, donor)
        )
        assertEquals(1, merged[0].subtitleUrls.size)
        assertFalse(
            merged[0].borrowedSubtitleHeaders
                .containsKey("Cookie")
        )
    }

    @Test fun softRecipientOnlyWhenProvenNoText() {
        val playing = link(
            "https://beep.example/v.m3u8", "Beep Soft", "soft"
        )
        val donor = link(
            "https://yuki.example/v.m3u8", "Yuki Soft", "soft",
            subs = listOf(
                "English" to "https://subs.example/en.vtt"
            )
        )
        assertTrue(
            borrowSiblingSubtitles(listOf(playing, donor))[0]
                .subtitleUrls.isEmpty()
        )
        assertEquals(
            1,
            borrowSiblingSubtitles(
                listOf(playing, donor),
                provenNoTextUrls = setOf(playing.url)
            )[0].subtitleUrls.size
        )
        // Hard never borrows, proof or not.
        val hard = link(
            "https://hard.example/v.m3u8", "Hard", "hard"
        )
        assertTrue(
            borrowSiblingSubtitles(
                listOf(hard, donor),
                provenNoTextUrls = setOf(hard.url)
            )[0].subtitleUrls.isEmpty()
        )
    }

    @Test fun subtitleReattachPins() {
        val screen = src(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        assertTrue(screen.contains("subtitleReattachKey"))
        assertTrue(screen.contains("provenNoTextUrls()"))
        // Multiline borrow call over the merged union.
        assertTrue(
            screen.contains("borrowSiblingSubtitles(") &&
                screen.contains("mergedLinks, provenNoTextUrls()")
        )
        assertTrue(screen.contains("mergeIncomingLinks"))
        assertTrue(screen.contains("reattachSubtitles = true"))
    }

    // ---- Rows 634-636: health, defer, hedging ----

    @Test fun serverHealthRanks() {
        val now = 1_000_000_000L
        val hour = 3_600_000L
        assertEquals(
            0,
            StreamWalkPolicy.serverHealthRank(
                StreamWalkPolicy.ServerHealthMemory(
                    lastSuccessMs = now - hour
                ), now
            )
        )
        assertEquals(
            1,
            StreamWalkPolicy.serverHealthRank(null, now)
        )
        assertEquals(
            2,
            StreamWalkPolicy.serverHealthRank(
                StreamWalkPolicy.ServerHealthMemory(
                    lastFailMs = now - hour, failStreak = 2
                ), now
            )
        )
        // One fail after a fresh success is not dead yet.
        assertEquals(
            1,
            StreamWalkPolicy.serverHealthRank(
                StreamWalkPolicy.ServerHealthMemory(
                    lastSuccessMs = now - 2 * hour,
                    lastFailMs = now - hour, failStreak = 1
                ), now
            )
        )
        // Dead verdict decays.
        assertEquals(
            1,
            StreamWalkPolicy.serverHealthRank(
                StreamWalkPolicy.ServerHealthMemory(
                    lastFailMs = now - 24 * hour, failStreak = 5
                ), now
            )
        )
    }

    @Test fun softDonorRank() {
        assertEquals(
            0,
            StreamWalkPolicy.softDonorRank(
                "Yuki Soft", emptyList(), false
            )
        )
        assertEquals(
            0,
            StreamWalkPolicy.softDonorRank(
                "Beep", emptyList(), true
            )
        )
        assertEquals(
            2,
            StreamWalkPolicy.softDonorRank(
                "Beep Dub", emptyList(), false
            )
        )
    }

    @Test fun resolvePreferredOnlyDefersVariants() {
        val candidates = listOf(
            StreamWalkPolicy.ResolveCandidate(false, "dub|en", 1080),
            StreamWalkPolicy.ResolveCandidate(false, "dub|en", 720),
            StreamWalkPolicy.ResolveCandidate(true, "dub|ja", 720),
            StreamWalkPolicy.ResolveCandidate(false, "dub|ja", 1080)
        )
        assertEquals(
            setOf(0, 2),
            StreamWalkPolicy.resolveNowIndices(candidates, true)
        )
        assertEquals(
            setOf(0, 1, 2, 3),
            StreamWalkPolicy.resolveNowIndices(candidates, false)
        )
    }

    @Test fun hedgingOffByDefault() {
        assertTrue(StreamEngine.SERIAL_FALLBACK_DEFAULT)
        assertFalse(
            StreamEngine.canHedge(
                StreamEngine.HedgeInput(
                    manual = true, concurrent = 0,
                    sameSide = true, independentHosts = true,
                    recent429 = false, serialFallback = true
                )
            )
        )
    }

    // ---- Rows 637-643: sync truth ----

    @Test fun syncDetailLinesFull() {
        val now = System.currentTimeMillis()
        val lines = syncDetailLines(
            lastPullMs = now, lastPushMs = 0L, pending = 2,
            summary = "AniList: pulled 3, pushed 1 — " +
                "everything is in sync now",
            nowMs = now
        )
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("Last pull today"))
        assertTrue(lines[0].contains("Last push never"))
        assertTrue(lines[0].contains("2 changes waiting"))
        assertTrue(lines[1].contains("everything is in sync"))
    }

    @Test fun cwRecencyFallsBackToUpdatedAt() {
        val now = System.currentTimeMillis()
        val synced = LibraryEntry(
            mediaId = 7, title = "Synced Show", coverUrl = null,
            status = "WATCHING", watchedEpisode = 5,
            totalEpisodes = 12, lastWatched = 0L,
            updatedAt = now - 60_000L
        )
        val out = deriveContinueWatching(
            listOf(synced), emptyList(), nowMs = now
        )
        assertEquals(1, out.size)
        assertEquals(CwKind.UP_NEXT, out[0].kind)
        assertEquals(6, out[0].episode)
        // Truly old still excluded.
        val old = synced.copy(
            mediaId = 8,
            updatedAt = now - 365L * 24 * 3_600_000L
        )
        assertTrue(
            deriveContinueWatching(
                listOf(old), emptyList(), nowMs = now
            ).isEmpty()
        )
    }

    @Test fun syncWiringPins() {
        val aniSync = src("com/xanyme/app/data/AniListSync.kt")
        assertTrue(aniSync.contains("manual: Boolean = false"))
        assertTrue(aniSync.contains("scheduleDeferredRetry"))
        assertTrue(aniSync.contains("fun flushPush"))
        assertTrue(aniSync.contains("supervisorStarted.set(false)"))
        val mal = src("com/xanyme/app/data/MalApi.kt")
        assertTrue(mal.contains("fun flushPush"))
        assertTrue(mal.contains("watcherStarted.set(false)"))
        assertTrue(
            mal.contains("libraryWatcherStarted.set(false)")
        )
        val screen = src(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        assertTrue(screen.contains("flushPush(context)"))
        assertTrue(screen.contains("requestPush(context)"))
        assertTrue(screen.contains("not in My List"))
        // Watching never auto-adds: the explicit-only
        // guard comment/branch survives.
        assertTrue(
            screen.contains(
                "Library explicit only: watching never adds"
            )
        )
    }

    @Test fun brokenTokenPins() {
        val aniAuth = src("com/xanyme/app/data/AniListAuth.kt")
        assertTrue(aniAuth.contains("fun hasBrokenToken"))
        assertTrue(aniAuth.contains("existingKey()"))
        val malAuth = src("com/xanyme/app/data/MalAuth.kt")
        assertTrue(malAuth.contains("fun hasBrokenToken"))
        assertTrue(malAuth.contains("existingKey()"))
        val settings = src(
            "com/xanyme/app/ui/screens/SettingsComponents.kt"
        ) + src("com/xanyme/app/ui/screens/SettingsTv.kt")
        assertTrue(settings.contains("Saved sign-in can't be read"))
        assertTrue(settings.contains("syncDetailLines"))
        assertTrue(settings.contains("manual = true"))
    }

    // ---- Fresh-review P1/P2 + AniZen behaviour ----

    @Test fun urlFreshReviewShapes() {
        val base = "https://site.example/watch/ep1"
        // blob:uuid never invents a base-resolved URL.
        assertNull(normalizeUrlForHttp("blob:9f2c-uuid", base))
        assertNull(
            normalizeUrlForPlayback("blob:9f2c-uuid", base)
        )
        // Bare IP host.
        assertEquals(
            "https://192.168.1.1:8080/v.m3u8",
            normalizeUrlForHttp("192.168.1.1:8080/v.m3u8")
        )
        // Relative with spaces.
        assertEquals(
            "https://site.example/watch/my%20file.vtt",
            normalizeUrlForHttp("my file.vtt", base)
        )
        // Signed absolute byte-identical, backslash and
        // trailing quote inside the token preserved.
        val signed =
            "https://cdn.example.com/v.m3u8?sig=a\\b'c%2Fd"
        assertEquals(signed, normalizeUrlForHttp(signed))
        // Non-HTTP tracks preserved on playback road.
        assertEquals(
            "content://media/external/video/1",
            normalizeUrlForPlayback(
                "content://media/external/video/1", base
            )
        )
        assertEquals(
            "file:///storage/emulated/0/subs/en.vtt",
            normalizeUrlForPlayback(
                "file:///storage/emulated/0/subs/en.vtt", base
            )
        )
    }

    @Test fun diagnosticsBareHostScrub() {
        val scrubbed = Diagnostics.scrubForCopy(
            "a //cdn.example.com b //cdn.example.com?sig=SECRET " +
                "c cdn.example.com d 192.168.1.1:8080/v?sig=SECRET"
        )
        assertFalse(scrubbed.contains("SECRET"))
        assertFalse(scrubbed.contains("cdn.example.com"))
        assertFalse(scrubbed.contains("192.168.1.1"))
    }

    @Test fun stableKeyExcludesDonorEvidence() {
        val before = link(
            "https://beep.example/v.m3u8", "Beep Dub 1080p",
            "dub"
        )
        val after = before.copy(
            subtitleUrls = listOf(
                "English" to "https://subs.example/en.vtt"
            ),
            audioUrls = listOf(
                "English" to "https://audio.example/en.m4a"
            )
        )
        assertEquals(
            qualityRowStableKey(before, "dub"),
            qualityRowStableKey(after, "dub")
        )
        // Merge: same server returns with subs, no dup row.
        val (merged, fresh) = mergeIncomingLinks(
            listOf(before), listOf(after)
        )
        assertEquals(1, merged.size)
        assertTrue(fresh.isEmpty())
        assertEquals(1, merged[0].subtitleUrls.size)
    }

    @Test fun frozenSectionsCleanGrouping() {
        val frozen = StreamEngine.FrozenQualityOrder(
            StreamEngine.qualitySectionOrder("hard")
        )
        val byLabel = compareBy<StreamEngine.QualityPanelRow> {
            it.label
        }
        val hard = row(
            "Yuki", "English", 1080, group = "Hard sub"
        )
        val first = frozen.update(listOf(hard), byLabel)
        assertEquals(listOf(0), first)
        val dub = row("Beep", "English", 720, group = "Dub")
        val soft = row(
            "Kwik", "English", 1080, group = "Soft sub"
        )
        val order = frozen.update(
            listOf(hard, dub, soft), byLabel
        )
        // Hard, then Soft section, then Dub section;
        // visible Hard row never moved.
        assertEquals(listOf(0, 2, 1), order)
        val entries = StreamEngine.buildQualityEntries(
            order.map { listOf(hard, dub, soft)[it] },
            order
        )
        val groups = entries.filter {
            it.contentType == "q-group"
        }
        assertEquals(3, groups.size)
        assertEquals(
            listOf("qg:hard", "qg:soft", "qg:dub"),
            groups.map { it.key }
        )
    }

    @Test fun parallelBatchDomainSerialStable() {
        val domains = mapOf(
            0 to "a.example", 1 to "a.example",
            2 to "b.example", 3 to "c.example"
        )
        assertEquals(
            listOf(0, 2, 3),
            StreamWalkPolicy.parallelBatch(
                listOf(0, 1, 2, 3),
                domainOf = { domains[it] ?: "" },
                inFlightDomains = emptySet(),
                cap = 3
            )
        )
        assertEquals(
            2,
            StreamWalkPolicy.parallelHosterCap(
                manual = true, drain = false,
                weak = true, powerful = false
            )
        )
        assertEquals(
            4,
            StreamWalkPolicy.parallelHosterCap(
                manual = true, drain = false,
                weak = false, powerful = true
            )
        )
        assertEquals(
            1,
            StreamWalkPolicy.parallelHosterCap(
                manual = false, drain = false,
                weak = false, powerful = true
            )
        )
    }

    @Test fun timeoutNotDeadStrike() {
        assertTrue(
            StreamWalkPolicy.isTimeoutFailure(
                java.net.SocketTimeoutException("read timed out")
            )
        )
        assertFalse(
            StreamWalkPolicy.isTimeoutFailure(
                RuntimeException("HTTP 403")
            )
        )
    }

    @Test fun extensionQualityTextPreserved() {
        val premium = link(
            "https://cdn.example.com/v.m3u8",
            "Beep Dub 1080p Premium HEVC", "dub"
        )
        val text = extensionQualityText(premium)
        assertTrue(text.contains("Premium"))
        assertTrue(text.contains("HEVC"))
    }

    @Test fun secondaryCuesParse() {
        val cues = parseSecondaryCues(
            "1\n00:00:01,000 --> 00:00:03,000\nHello\n\n" +
                "00:04.000 --> 00:06.000\nWorld"
        )
        assertEquals(2, cues.size)
        assertEquals("Hello", secondaryCueAt(cues, 2_000L))
        assertEquals("World", secondaryCueAt(cues, 5_000L))
        assertNull(secondaryCueAt(cues, 9_000L))
    }

    @Test fun cwBulkUpdatedAtFloodGuard() {
        val now = System.currentTimeMillis()
        val bulk = (1..15).map { i ->
            LibraryEntry(
                mediaId = i, title = "Bulk $i",
                coverUrl = null, status = "WATCHING",
                watchedEpisode = 0, totalEpisodes = 12,
                lastWatched = 0L, updatedAt = now - 60_000L
            )
        }
        assertTrue(
            deriveContinueWatching(
                bulk, emptyList(), nowMs = now
            ).isEmpty()
        )
        // Genuine few synced rows still cross.
        val genuine = bulk.take(2)
        assertEquals(
            2,
            deriveContinueWatching(
                genuine, emptyList(), nowMs = now
            ).size
        )
    }

    @Test fun freshReviewWiringPins() {
        val bridge = src("com/xanyme/app/data/ExtensionBridge.kt")
        assertTrue(bridge.contains("parallelBatch"))
        assertTrue(bridge.contains("deferredOnlyKeys"))
        assertTrue(bridge.contains("needsSubtitleDonor"))
        val panels = src(
            "com/xanyme/app/ui/screens/PlayerPanels.kt"
        )
        assertTrue(panels.contains("blockPreferredRank"))
        assertTrue(panels.contains("qualitySectionOrder"))
        // Merged Server tab (1.23.22): section headers
        // are group headers keyed by section + block,
        // not truncated server-note rows.
        assertTrue(panels.contains("\"srvsec:\" +"))
        // Typed type sections (Sub/Soft/Dub/Hard/Not
        // stated) head each group; no per-block
        // sectionHeader rendering remains.
        assertTrue(panels.contains("qualitySections"))
        assertTrue(
            panels.contains("QUALITY_TYPE_SECTIONS")
        )
        assertTrue(
            panels.contains("qualityTypeSectionLabel(")
        )
        assertFalse(panels.contains("block.sectionHeader"))
        // 1.23.18 row 692: no blank reserved pill
        // slots; pending servers stay named instead.
        assertFalse(panels.contains("pillExpectation"))
        // Typed pending rows, untried vs failed.
        assertTrue(panels.contains("untriedPendingRows"))
        assertTrue(panels.contains("failedPendingRows"))
        assertFalse(
            panels.contains("untriedPendingServers")
        )
        val motion = src("com/xanyme/app/ui/theme/Motion.kt")
        assertTrue(motion.contains("PLAYER_ENTER_MS = 100"))
        assertTrue(motion.contains("PLAYER_EXIT_MS = 300"))
        assertTrue(motion.contains("SHEET_MS = 350"))
        assertTrue(motion.contains("DeviceTierKind.Powerful"))
        val aniSync = src("com/xanyme/app/data/AniListSync.kt")
        assertTrue(aniSync.contains("pendingCount(appContext) > 0"))
    }


    // ---- Second review P1: late AniDB English joins
    // its server block, no duplicate Lazy key ----

    @Test fun lateAniDbEnglishJoinsBlockNoVisibleMove() {
        val frozen = StreamEngine.FrozenQualityOrder(
            StreamEngine.qualitySectionOrder("hard")
        )
        // Production comparator shape: server block
        // first, then the row label inside the block
        // (a label-only sort would put Beep English
        // before AniDB Japanese on first arrival).
        val byLabel = compareBy<StreamEngine.QualityPanelRow> {
            it.serverBase
        }.thenBy { it.label }
        val first = listOf(
            row("AniDB", "Japanese", 1080),
            row("AniDB", "Japanese", 720),
            row("Beep", "English", 720)
        )
        assertEquals(
            listOf(0, 1, 2), frozen.update(first, byLabel)
        )
        // AniDB English arrives late, after Beep is
        // already visible: its own SEPARATE block
        // (1.23.18 row 687) lands right after the
        // AniDB Japanese block — adjacent family, no
        // merge, no split past Beep, visible rows keep
        // relative order, distinct Lazy keys.
        val grown = first + listOf(
            row("AniDB", "English", 1080),
            row("AniDB", "English", 720)
        )
        val order = frozen.update(grown, byLabel)
        assertEquals(listOf(0, 1, 3, 4, 2), order)
        val entries = StreamEngine.buildQualityEntries(
            order.map { grown[it] }, order
        )
        val keys = entries.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        val aniDbHeaders = entries.filter {
            it.contentType == "q-server" &&
                it.key.startsWith("qs:dub|anidb|")
        }
        assertEquals(2, aniDbHeaders.size)
        assertEquals(
            "qs:dub|anidb|japanese|dub",
            aniDbHeaders[0].key
        )
        assertEquals(
            "qs:dub|anidb|english|dub",
            aniDbHeaders[1].key
        )
        assertEquals(2, aniDbHeaders[0].blockRowCount)
        assertEquals(2, aniDbHeaders[1].blockRowCount)
    }

    // ---- Second review P1: per-candidate deadline
    // attribution, abandon cancels own only ----

    @Test fun parallelSiblingsOwnDeadlineAttribution() {
        val sourceId = 987_001L
        val a = RequestDeadline.begin(sourceId, 60_000, true)
        val b = RequestDeadline.begin(sourceId, 60_000, true)
        try {
            // Same depth siblings: unattributed requests
            // are ambiguous and govern NOTHING, never a
            // sibling (the old earliest-entry rule).
            assertNull(RequestDeadline.governing(sourceId))
            assertNull(RequestDeadline.governingUnknownSource())
            // Attributed: each candidate governs itself.
            RequestDeadline.withEntry(a) {
                assertSame(a, RequestDeadline.governing(sourceId))
                assertSame(
                    a, RequestDeadline.governingUnknownSource()
                )
            }
            runBlocking {
                withContext(RequestDeadline.element(b)) {
                    assertSame(
                        b,
                        RequestDeadline.governingUnknownSource()
                    )
                }
            }
            // Abandoning A cancels A only; B still
            // governs its own road.
            RequestDeadline.cancel(a)
            assertTrue(a.cancelled.get())
            assertFalse(b.cancelled.get())
            RequestDeadline.withEntry(b) {
                assertSame(b, RequestDeadline.governing(sourceId))
            }
        } finally {
            RequestDeadline.end(a)
            RequestDeadline.end(b)
        }
    }

    @Test fun serialNestedDeadlineStillGoverns() {
        // AnimeX serial shape: stage -> hoster leg, one
        // deepest candidate — unattributed extension
        // HTTP still rides the leg's deadline.
        val sourceId = 987_002L
        val stage = RequestDeadline.begin(sourceId, 60_000, true)
        try {
            val leg = RequestDeadline.withEntry(stage) {
                RequestDeadline.begin(sourceId, 30_000, true)
            }
            try {
                assertSame(
                    leg, RequestDeadline.governing(sourceId)
                )
                assertSame(
                    leg,
                    RequestDeadline.governingUnknownSource()
                )
            } finally {
                RequestDeadline.end(leg)
            }
        } finally {
            RequestDeadline.end(stage)
        }
    }

    // ---- AnimeX shape protection (owner steer):
    // opaque ids, Sub/Dub separate, serial fallback ----

    @Test fun animeXOpaqueIdsKeepTheirRoad() {
        val subKey = StreamWalkPolicy.domainKey(
            42L, "ProviderA Sub", "slug|1|sub|providera",
            uniqueId = "slug|1|sub|providera"
        )
        val dubKey = StreamWalkPolicy.domainKey(
            42L, "ProviderA Dub", "slug|1|dub|providera",
            uniqueId = "slug|1|dub|providera"
        )
        // Sub and Dub of one provider stay separate
        // failure groups.
        assertTrue(subKey != dubKey)
        // No real host is stated, so host-serial must
        // NOT collapse them into one serial lane: the
        // domain key stands, parallel road unchanged.
        assertEquals(
            subKey,
            StreamWalkPolicy.hostSerialKey(
                subKey, "slug|1|sub|providera"
            )
        )
        assertEquals(
            dubKey,
            StreamWalkPolicy.hostSerialKey(
                dubKey, "slug|1|dub|providera"
            )
        )
        assertEquals(
            listOf(0, 1),
            StreamWalkPolicy.parallelBatch(
                listOf(0, 1),
                domainOf = { listOf(subKey, dubKey)[it] },
                inFlightDomains = emptySet(),
                cap = 2
            )
        )
        // Background/probe extraction stays serial;
        // the manual cap is the working road, unchanged.
        assertEquals(
            1,
            StreamWalkPolicy.parallelHosterCap(
                manual = false, drain = false,
                weak = false, powerful = true
            )
        )
        val bridge = src("com/xanyme/app/data/ExtensionBridge.kt")
        // Deadline attribution rides the candidate's
        // own child job; a success beside a 429 is
        // kept while launching stops.
        assertTrue(bridge.contains(".element(deadlineEntry)"))
        assertTrue(bridge.contains("stopLaunching = true"))
        assertTrue(
            bridge.contains("collectCompleted()\n" +
                "                        if (stopLaunching) break") ||
                bridge.contains("if (stopLaunching) break")
        )
    }

    // ---- Second review P2: host-level serial ----

    @Test fun sameHostSerialAcrossLanguageAndFamily() {
        // Serial tiers (1.23.18): same root, different
        // family/language/side may run parallel under
        // the per-root cap; same family+language+side
        // serial; generic same-host serial; opaque
        // AnimeX domain key unchanged.
        val jp = StreamWalkPolicy.hostSerialKey(
            "embed.example|anidb|japanese|sub",
            "https://embed.example/watch/jp",
            hosterName = "AniDB Japanese Sub"
        )
        val en = StreamWalkPolicy.hostSerialKey(
            "embed.example|anidb|english|dub",
            "https://cdn.embed.example/watch/en",
            hosterName = "AniDB English Dub"
        )
        assertTrue(jp != en)
        assertEquals(
            listOf(0, 1),
            StreamWalkPolicy.parallelBatchTiered(
                listOf(0, 1),
                domainOf = { listOf(jp, en)[it] },
                inFlightDomains = emptySet(),
                cap = 3,
                perRootCap = StreamWalkPolicy.perRootCap(
                    weak = false, powerful = false
                )
            )
        )
        // Same family+language+side: serial.
        val jp2 = StreamWalkPolicy.hostSerialKey(
            "embed.example|anidb|japanese|sub",
            "https://embed.example/watch/jp2",
            hosterName = "AniDB Japanese Sub"
        )
        assertEquals(jp, jp2)
        // Generic/language-only same host: serial.
        val generic1 = StreamWalkPolicy.hostSerialKey(
            "embed.example|-|-|-",
            "https://embed.example/a",
            hosterName = "Japanese"
        )
        val generic2 = StreamWalkPolicy.hostSerialKey(
            "embed.example|-|-|-",
            "https://embed.example/b",
            hosterName = "English"
        )
        assertEquals(generic1, generic2)
        // Opaque (no host stated): domain key exact.
        assertEquals(
            "slug|ep|sub|provider",
            StreamWalkPolicy.hostSerialKey(
                "slug|ep|sub|provider", ""
            )
        )
        // Per-root cap: strong 2 — third same-root
        // lane waits however free its serial key is.
        val third = StreamWalkPolicy.hostSerialKey(
            "embed.example|other|hindi|dub",
            "https://embed.example/watch/hi",
            hosterName = "Other Hindi Dub"
        )
        assertEquals(
            listOf(0, 1),
            StreamWalkPolicy.parallelBatchTiered(
                listOf(0, 1, 2),
                domainOf = { listOf(jp, en, third)[it] },
                inFlightDomains = emptySet(),
                cap = 4,
                perRootCap = 2
            )
        )
    }

    // ---- Second review P1/P2 wiring pins: 429 stop,
    // drain caps/mutex/gateRefused ----

    @Test fun rateLimitAndDrainPins() {
        val bridge = src("com/xanyme/app/data/ExtensionBridge.kt")
        // Any 429 stops launching, success beside it
        // or not; drain counts the batch as a batch.
        assertTrue(bridge.contains("isRateLimited(it)"))
        assertTrue(
            bridge.contains(
                "DRAIN_MAX_HOSTERS - extracted"
            )
        )
        assertTrue(bridge.contains("extracted += batch.size"))
        assertTrue(bridge.contains("AtomicBoolean(false)"))
        assertTrue(bridge.contains("gateRefused.set(true)"))
        assertTrue(bridge.contains("gateRefused.get()"))
        assertTrue(bridge.contains("parallelBatch = true"))
        val gate = src("com/xanyme/app/data/SourceRateGate.kt")
        assertTrue(gate.contains("parallelBatch: Boolean"))
        assertTrue(gate.contains("bgMutex.withLock { admit() }"))
    }

    // ---- Second review P2: late reattach preserves
    // manual audio/resolution ----

    @Test fun manualAudioLanguageLeadsReapply() {
        assertEquals(
            "Hindi",
            wantedAudioLanguage(true, "Hindi", "English", "English")
        )
        // Manual original blocks every preferred dub.
        assertEquals(
            "",
            wantedAudioLanguage(true, "orig", "English", "English")
        )
        assertEquals(
            "English",
            wantedAudioLanguage(false, null, null, "English")
        )
        assertEquals(
            "",
            wantedAudioLanguage(false, null, "orig", "English")
        )
        val screen = src(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        // Reattach clears stale group overrides and
        // re-applies language + height by name.
        assertTrue(screen.contains("appliedAudioKey = null"))
        assertTrue(
            screen.contains(
                "clearOverridesOfType(C.TRACK_TYPE_AUDIO)"
            )
        )
        assertTrue(
            screen.contains(
                "clearOverridesOfType(C.TRACK_TYPE_VIDEO)"
            )
        )
        assertTrue(screen.contains("appliedVariantLinkKey = null"))
        assertTrue(screen.contains("wantedAudioLanguage("))
        assertTrue(screen.contains("originalAudioPickIndex("))
    }

    // ---- Second review P2: secondary subs bounded,
    // shared client, headers, status ----

    @Test fun secondarySubsBoundedStreaming() {
        val bytes = readBoundedBytes(
            java.io.ByteArrayInputStream(
                ByteArray(100_000) { 65 }
            ),
            2_000
        )
        assertEquals(2_000, bytes.size)
        val logic = src(
            "com/xanyme/app/ui/screens/PlayerLogic.kt"
        )
        assertTrue(logic.contains("fetchSecondarySubtitleCues"))
        assertTrue(logic.contains("NetworkHelper"))
        assertTrue(logic.contains("response.code !in 200..299"))
        assertTrue(logic.contains("X-Xanyme-App-Road"))
        val screen = src(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        assertTrue(
            screen.contains(
                "fetchSecondarySubtitleCues(\n" +
                    "                url, subtitleHeadersFor(link)"
            )
        )
        assertFalse(screen.contains("HttpURLConnection"))
        assertFalse(screen.contains("readBytes().take"))
    }

    // ---- Second review P2: preferredQuality auto-pick ----

    @Test fun preferredQualityDrivesAutoPick() {
        val links = listOf(
            link(
                "https://cdn.example/a-1080.m3u8",
                "Hard sub AniDB 1080p", "hard"
            ).copy(resolution = 1080, hardSubbed = true),
            link(
                "https://cdn.example/a-720.m3u8",
                "Hard sub AniDB 720p", "hard"
            ).copy(resolution = 720, hardSubbed = true)
        )
        assertEquals(
            1,
            rankLinkIndices(
                links, null, "hard",
                preferredSubtitleLang = "",
                preferredQuality = 720
            ).first()
        )
        assertEquals(
            0,
            rankLinkIndices(
                links, null, "hard",
                preferredSubtitleLang = "",
                preferredQuality = 1080
            ).first()
        )
        // Per-show intent resolution still wins over
        // the Settings preference.
        val intent = PlaybackIntent(
            sourceName = "AniDBSource", type = "hard",
            server = "AniDB", resolution = 1080
        )
        assertEquals(
            0,
            rankLinkIndices(
                links, intent, "hard",
                preferredSubtitleLang = "",
                preferredQuality = 720
            ).first()
        )
        val bridge = src("com/xanyme/app/data/ExtensionBridge.kt")
        assertTrue(bridge.contains("cachedPreferredQuality"))
    }

    // ---- Second review P2: noteFrameTime wired,
    // phone only ----

    @Test fun frameTimeDowngradeWiredPhoneOnly() {
        val main = src("com/xanyme/app/MainActivity.kt")
        assertTrue(main.contains("OnFrameMetricsAvailableListener"))
        assertTrue(main.contains("noteFrameTime(frameMs)"))
        assertTrue(main.contains("if (!isTv())"))
        assertTrue(
            main.contains(
                "removeOnFrameMetricsAvailableListener"
            )
        )
    }

    // ---- Second review P2: dotted filename relative ----

    @Test fun dottedFilenameStaysRelative() {
        val base = "https://site.example/watch/ep1"
        assertEquals(
            "https://site.example/watch/subs.en.vtt",
            normalizeUrlForHttp("subs.en.vtt", base)
        )
        assertEquals(
            "https://site.example/watch/english.subs.srt",
            normalizeUrlForHttp("english.subs.srt", base)
        )
        assertEquals(
            "https://site.example/watch/en.vtt?x=1",
            normalizeUrlForHttp("en.vtt?x=1", base)
        )
        // A real bare host carrying a file still gains
        // https; the authority ends in a TLD.
        assertEquals(
            "https://cdn.example.com/v/1.m3u8",
            normalizeUrlForHttp("cdn.example.com/v/1.m3u8")
        )
    }

    // ---- Second review P2: MAL pending honest ----

    @Test fun malPendingHonestCount() {
        fun entry(
            id: Int, status: String = "WATCHING",
            watched: Int = 3
        ) = LibraryEntry(
            mediaId = id, title = "Show $id",
            coverUrl = null, status = status,
            watchedEpisode = watched, totalEpisodes = 12
        )
        val baseline = mapOf(
            1 to MalBaseline("WATCHING", 3),
            2 to MalBaseline("WATCHING", 1),
            9 to MalBaseline("WATCHING", 5)
        )
        // Agreeing row: nothing waiting.
        assertEquals(
            0,
            malPendingCount(
                listOf(entry(1)), baseline,
                mapOf(1 to 100), emptySet()
            )
        )
        // Differing row: waiting.
        assertEquals(
            1,
            malPendingCount(
                listOf(entry(2)), baseline,
                mapOf(2 to 200), emptySet()
            )
        )
        // Known no-MAL-id never counts, baseline or not.
        assertEquals(
            0,
            malPendingCount(
                listOf(entry(2)), baseline,
                mapOf(2 to 0), emptySet()
            )
        )
        // No baseline, unknown id: waiting; known
        // no-id: not.
        assertEquals(
            1,
            malPendingCount(
                listOf(entry(3)), baseline,
                emptyMap(), emptySet()
            )
        )
        assertEquals(
            0,
            malPendingCount(
                listOf(entry(3)), baseline,
                mapOf(3 to 0), emptySet()
            )
        )
        // Unmappable status never counts forever.
        assertEquals(
            0,
            malPendingCount(
                listOf(entry(3, status = "BOGUS")), baseline,
                emptyMap(), emptySet()
            )
        )
        // Delete tombstone with a MAL baseline counts;
        // without one it does not; pushable-only
        // triggers exclude it.
        assertEquals(
            1,
            malPendingCount(
                emptyList(), baseline,
                emptyMap(), setOf(9)
            )
        )
        assertEquals(
            0,
            malPendingCount(
                emptyList(), baseline,
                emptyMap(), setOf(8)
            )
        )
        assertEquals(
            0,
            malPendingCount(
                emptyList(), baseline,
                emptyMap(), setOf(9),
                includeDeletePending = false
            )
        )
        // Row back in the library: no double count.
        assertEquals(
            0,
            malPendingCount(
                listOf(entry(9, watched = 5)), baseline,
                mapOf(9 to 900), setOf(9)
            )
        )
    }

    @Test fun versionBumpPin() {
        val gradle = listOf(
            File("app/build.gradle.kts"),
            File("build.gradle.kts")
        ).first { it.exists() }.readText()
        // Current pin: 1.23.26/code157.
        assertTrue(gradle.contains("versionCode = 157"))
        assertTrue(gradle.contains("versionName = \"1.23.26\""))
    }
}
