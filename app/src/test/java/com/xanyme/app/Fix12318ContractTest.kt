package com.xanyme.app

import com.xanyme.app.data.CallLedger
import com.xanyme.app.data.HosterIdentity
import com.xanyme.app.data.StreamEngine
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.PLAYER_SHEET_PHONE_LABELS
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
        assertFalse(weak.tryReserve(manual = true))
        // Powerful: abandoned 6.
        val powerful = StreamWalkPolicy.AbandonCap(
            weak = false, powerful = true
        )
        repeat(6) {
            assertTrue(powerful.tryReserve(manual = true))
            powerful.onAbandon(manual = true)
        }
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
        assertTrue(
            net.contains(
                "request.method !in setOf(\"GET\", \"HEAD\")"
            )
        )
        assertFalse(
            net.contains("client.connectionPool.evictAll()")
        )
        assertFalse(
            net.contains(
                "sourceClient.connectionPool.evictAll()"
            )
        )
        // Only the dedicated retry pool is evicted.
        assertTrue(
            net.contains(
                "http1RetryClient.connectionPool.evictAll()"
            )
        )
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
        assertEquals(
            listOf(
                "Audio", "Subs", "Quality", "Speed",
                "Server"
            ),
            PLAYER_SHEET_PHONE_LABELS.map { it.second }
        )
        val panels = src(
            "com/xanyme/app/ui/screens/PlayerPanels.kt"
        )
        // Equal tabs, no blank reserved slots.
        assertTrue(panels.contains("Five EQUAL tabs"))
        assertFalse(panels.contains("height(34.dp)"))
        assertFalse(panels.contains("height(16.dp)\n                                        )"))
        // Compact rows: phone 64, TV 56, headers 32.
        assertTrue(panels.contains("if (isTv) du(56f) else 64.dp"))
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
        assertTrue(gradle.contains("versionCode = 149"))
        assertTrue(
            gradle.contains("versionName = \"1.23.18\"")
        )
    }
}
