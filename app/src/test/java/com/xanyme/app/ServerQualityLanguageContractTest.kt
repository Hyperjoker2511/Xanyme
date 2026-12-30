package com.xanyme.app

import com.xanyme.app.data.Diagnostics
import com.xanyme.app.data.StreamWalkPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Server Quality + plain-language hosters: servers
 * never vanish or collapse by name, Japanese/English
 * (and every stated language) is plain and first-class,
 * failed servers carry a plain reason, and dedup
 * includes language.
 */
class ServerQualityLanguageContractTest {

    private val p = StreamWalkPolicy

    // Source roots like the neighbouring contract
    // tests: the suite runs from the repo root
    // (app/src/...) and from the module dir (src/...).
    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        return File(root, path).readText()
    }

    @Test fun bareLanguageCodesStatePlainLanguage() {
        assertEquals(listOf("japanese"), p.statedLanguages("ja"))
        assertEquals(listOf("english"), p.statedLanguages("en"))
        assertEquals(
            listOf("japanese"), p.statedLanguages("jpn 1080p")
        )
        assertEquals("Japanese", p.hosterDisplayLabel("ja"))
        assertEquals("English", p.hosterDisplayLabel("eng"))
        assertEquals(
            "Japanese", p.hosterDisplayLabel("Japanese Dub")
        )
        assertEquals(
            "AniDB · Japanese",
            p.hosterDisplayLabel("AniDB ja")
        )
        // HI beside another language is hearing-impaired,
        // never Hindi; alone it states Hindi.
        assertEquals(
            listOf("english"),
            p.statedLanguages("English HI")
        )
        assertEquals(listOf("hindi"), p.statedLanguages("hi"))
        assertEquals(
            "english hindi",
            p.serverNameKey("English Hindi")
        )
        assertEquals("english", p.serverNameKey("English HI"))
        assertEquals(
            "anidb japanese", p.serverNameKey("AniDB ja")
        )
        assertTrue(
            p.serverNameKey("AniDB ja") !=
                p.serverNameKey("AniDB en")
        )
    }

    @Test fun languageFromTitlesAndInternalDataOnlyWhenStated() {
        assertEquals(
            "Yuki · Japanese",
            p.hosterDisplayLabel(
                "Yuki", listOf("Japanese Soft sub 1080p")
            )
        )
        assertEquals(
            "Yuki · English",
            p.hosterDisplayLabel(
                "Yuki", emptyList(), """{"lang":"en"}"""
            )
        )
        // Opaque ids are never mined for a language.
        assertEquals(
            "Yuki",
            p.hosterDisplayLabel(
                "Yuki", emptyList(), "srv-9f2ja81"
            )
        )
        assertEquals("Server", p.hosterDisplayLabel(""))
        assertEquals(
            "Korean", p.hosterDisplayLabel("", listOf("ko"))
        )
        assertEquals(
            "english", p.firstStatedLanguage("English Hindi Dub")
        )
        assertEquals(
            "japanese", p.firstStatedLanguage("ja soft sub")
        )
    }

    @Test fun sameNamedServersNeverCollapse() {
        val labels = p.uniqueHosterLabels(
            identities = listOf(
                "anidb|https://a.example/ja|ja",
                "anidb|https://a.example/en|en",
                "anidb|https://b.example/ja|ja2",
                "|https://c.example/x|",
                "|https://d.example/y|"
            ),
            labels = listOf(
                "AniDB · Japanese",
                "AniDB · English",
                "AniDB · Japanese",
                "Server",
                "Server"
            ),
            hosts = listOf(
                "a.example", "a.example", "b.example",
                "c.example", "d.example"
            )
        )
        assertEquals(5, labels.distinct().size)
        assertEquals("AniDB · English", labels[1])
        assertTrue(labels[0].contains("Japanese"))
        assertTrue(labels[2].contains("Japanese"))
        assertTrue(labels[0] != labels[2])
        // Stable: same input, same labels on refresh.
        assertEquals(
            labels,
            p.uniqueHosterLabels(
                identities = listOf(
                    "anidb|https://a.example/ja|ja",
                    "anidb|https://a.example/en|en",
                    "anidb|https://b.example/ja|ja2",
                    "|https://c.example/x|",
                    "|https://d.example/y|"
                ),
                labels = listOf(
                    "AniDB · Japanese",
                    "AniDB · English",
                    "AniDB · Japanese",
                    "Server",
                    "Server"
                ),
                hosts = listOf(
                    "a.example", "a.example", "b.example",
                    "c.example", "d.example"
                )
            )
        )
    }

    @Test fun preferredLanguageLeadsPendingAndQualityRank() {
        // Remembered Japanese audio ranks before English
        // even when English is listed first.
        assertEquals(
            0, p.languageRank("ja", emptyList(), "Japanese")
        )
        assertEquals(
            1, p.languageRank("en", emptyList(), "Japanese")
        )
        assertEquals(
            0,
            p.languageRank(
                "English · Dub", emptyList(), "English"
            )
        )
        assertEquals(
            0, p.languageRank("Hindi Dub", emptyList(), "hi")
        )
    }

    @Test fun dedupeSignatureIncludesLanguage() {
        val japanese = p.videoLanguageSignature(
            "1080p", emptyList(), listOf("ja")
        )
        val english = p.videoLanguageSignature(
            "1080p", emptyList(), listOf("en-US")
        )
        assertEquals("japanese", japanese)
        assertEquals("english", english)
        assertTrue(japanese != english)
        assertEquals(
            "english+japanese",
            p.videoLanguageSignature(
                "Japanese 1080p",
                listOf("English"),
                emptyList()
            )
        )
    }

    @Test fun failedServersCarryPlainReason() {
        assertTrue(
            p.failedPlainReason(
                "java.net.SocketTimeoutException: timeout"
            ).contains("too long")
        )
        assertTrue(
            p.failedPlainReason("HTTP error 403")
                .contains("403")
        )
        assertTrue(
            p.failedPlainReason("HTTP 429 Too Many Requests")
                .contains("Rate-limited")
        )
        assertTrue(
            p.failedPlainReason("cf-mitigated: challenge")
                .contains("Unlock")
        )
        assertEquals(
            "Gave no playable link",
            p.failedPlainReason("Server X gave no videos")
        )
        assertEquals(
            "Didn't answer",
            p.failedPlainReason("java.lang.Exception: boom")
        )
        assertFalse(
            p.failedPlainReason("java.lang.Exception: boom")
                .contains("Exception")
        )
    }

    @Test fun diagnosticsSwitchAndServerAccounting() {
        assertEquals(
            "2 working · 3 pending · 1 failed",
            Diagnostics.serverStatusSummary(2, 3, 1)
        )
        assertEquals(
            "AniDB · Japanese — Took too long to answer",
            Diagnostics.droppedServerLine(
                "AniDB · Japanese",
                "Took too long to answer"
            )
        )
        assertEquals(
            "Playback", Diagnostics.categoryOf("Source switch")
        )
        assertEquals(
            "Playback", Diagnostics.categoryOf("Quality servers")
        )
        assertTrue(
            Diagnostics.plainVerdict(
                "Source switch",
                "No playable videos came back. " +
                    "Still playing the old source.",
                ""
            ).contains("old stream kept playing")
        )
        // Specific cause outranks generic stream words.
        assertEquals(
            "Site too slow / timed out",
            Diagnostics.plainVerdict(
                "Playing the stream", "timeout", ""
            )
        )
        // Bare Cloudflare CDN word is not an Unlock verdict.
        assertFalse(
            Diagnostics.plainVerdict(
                "catalog", "Server: cloudflare", ""
            ).contains("Unlock")
        )
    }

    @Test fun bridgePendingLabelsAndDroppedReasonsWired() {
        val bridge = src("data/ExtensionBridge.kt")
        // Pending dedup by identity, never by name.
        assertTrue(bridge.contains("labelledPickable()"))
        val pendingSection = bridge
            .substringAfter("fun pendingServerNames(")
            .substringBefore("fun fetchPendingManual(")
        assertFalse(
            pendingSection.contains("distinctBy")
        )
        assertTrue(pendingSection.contains("labelledPickable"))
        assertTrue(bridge.contains("drainAttemptTimingNotesFor"))
        assertTrue(bridge.contains("videoLanguageSignature"))
        assertTrue(bridge.contains("val label: String"))
        assertTrue(bridge.contains("val reason: String"))
    }

    @Test fun panelQualityServerWiring() {
        val panels = src("ui/screens/PlayerPanels.kt")
        assertTrue(panels.contains("qualityPreferredLanguage"))
        assertTrue(panels.contains("qualityDroppedReasons"))
        assertTrue(panels.contains("qualityUnionKey"))
        assertTrue(panels.contains("qualityClaimantKey"))
        assertTrue(panels.contains("effectiveVariantManualHeight"))
        // Failed rows in both Quality and Server sheet.
        assertTrue(
            panels.split("DIDN'T ANSWER").size >= 3
        )
        // Stable focus keys, not positions.
        assertTrue(panels.contains("\"q:pending:\" +"))
        assertFalse(panels.contains("\"q:pending:$pi\""))
        assertFalse(panels.contains("\"server:row:$si\""))
    }
}
