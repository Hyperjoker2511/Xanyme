package com.xanyme.app

import com.xanyme.app.data.Diagnostics
import com.xanyme.app.data.ExtensionBridge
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

    @Test fun sameNamedLanguageDroppedServersNeverVanish() {
        // Second check P2-2: two "AniDB" servers, Japanese
        // and English, failing the same way. Every dedupe /
        // removal road keyed on the raw name (plus detail)
        // collapsed or removed both; the plain label
        // carries the language and must be in the identity.
        val detail = "java.net.SocketTimeoutException: timed out"
        val ja = ExtensionBridge.DroppedHoster(
            hosterName = "AniDB", detail = detail,
            displayName = "AniDB \u00b7 Japanese",
            plainReason = "Timed out"
        )
        val en = ExtensionBridge.DroppedHoster(
            hosterName = "AniDB", detail = detail,
            displayName = "AniDB \u00b7 English",
            plainReason = "Timed out"
        )
        // Bridge dedupe: same name + same detail, different
        // language label -> both rows survive; an exact
        // repeat of one server still dedupes to one.
        assertTrue(
            ExtensionBridge.droppedHosterDedupeKey(ja) !=
                ExtensionBridge.droppedHosterDedupeKey(en)
        )
        assertEquals(
            listOf(ja, en),
            listOf(ja, en, ja).distinctBy {
                ExtensionBridge.droppedHosterDedupeKey(it)
            }
        )
        // Arrival success removes only its own language's
        // row; the still-dead namesake stays named.
        assertEquals(
            listOf(en),
            ExtensionBridge.droppedAfterArrivalSuccess(
                listOf(ja, en), "AniDB", "AniDB \u00b7 Japanese"
            )
        )
        assertEquals(
            listOf(ja),
            ExtensionBridge.droppedAfterArrivalSuccess(
                listOf(ja, en), "anidb", "anidb \u00b7 english"
            )
        )
        // No label threaded: a language row is never
        // removed on the raw name alone (unproven), while
        // a row that stated no language still clears.
        assertEquals(
            listOf(ja, en),
            ExtensionBridge.droppedAfterArrivalSuccess(
                listOf(ja, en), "AniDB", ""
            )
        )
        val plain = ExtensionBridge.DroppedHoster(
            hosterName = "VidCloud", detail = detail,
            displayName = "VidCloud", plainReason = "Timed out"
        )
        assertEquals(
            emptyList<ExtensionBridge.DroppedHoster>(),
            ExtensionBridge.droppedAfterArrivalSuccess(
                listOf(plain), "VidCloud", ""
            )
        )
        // Late dropped merge: the second language's row is
        // shown, an exact repeat is refused, and a later
        // different failure of the same server is its own
        // row. Rows already shown are never collapsed.
        assertEquals(
            listOf(ja, en),
            ExtensionBridge.mergeLateDropped(
                listOf(ja), listOf(en, ja)
            )
        )
        val jaLater = ja.copy(
            detail = "HTTP 403", plainReason = "Blocked"
        )
        assertEquals(
            listOf(ja, jaLater),
            ExtensionBridge.mergeLateDropped(
                listOf(ja), listOf(jaLater)
            )
        )
        assertEquals(
            listOf(ja, ja, en),
            ExtensionBridge.mergeLateDropped(
                listOf(ja, ja), listOf(en)
            )
        )
    }

    @Test fun droppedIdentityWiringUsesLabelEverywhere() {
        val bridge = src("data/ExtensionBridge.kt")
        val player = src("ui/screens/PlayerScreen.kt")
        // Both bridge dedupe sites key on the label-aware
        // identity; the name+detail key is gone.
        assertTrue(
            bridge.split("droppedHosterDedupeKey(it)").size >= 3
        )
        assertFalse(
            bridge.contains("it.hosterName + \"|\" + it.detail")
        )
        // The answering hoster's label is threaded from
        // the hoster itself to its late arrival, so the
        // success road can match its own dropped row.
        assertTrue(
            bridge.contains("displayName = hosterDisplayName(hoster)")
        )
        assertTrue(
            bridge.contains("displayName = outcome.displayName")
        )
        // Player merge/removal go through the label-aware
        // helpers; raw-name dedupe is gone.
        assertTrue(player.contains("droppedAfterArrivalSuccess("))
        assertTrue(player.contains("mergeLateDropped("))
        assertTrue(player.contains("arrival.displayName"))
        assertFalse(player.contains("knownNames"))
    }

    @Test fun panelQualityServerWiring() {
        val panels = src("ui/screens/PlayerPanels.kt")
        assertTrue(panels.contains("qualityPreferredLanguage"))
        assertTrue(panels.contains("qualityDroppedReasons"))
        assertTrue(panels.contains("qualityUnionKey"))
        // Quality group: one claimant, the effective
        // pin height, failed rows inside their typed
        // type section (no separate failed header).
        assertTrue(panels.contains("serverClaimantKey"))
        assertFalse(panels.contains("qualityClaimantKey"))
        val player = src("ui/screens/PlayerScreen.kt")
        assertTrue(
            player.contains("effectiveVariantHeight")
        )
        assertTrue(panels.contains("qualitySections"))
        assertTrue(
            panels.contains("QUALITY_TYPE_SECTIONS")
        )
        assertTrue(
            panels.contains("qualityTypeSectionLabel(")
        )
        assertFalse(
            panels.contains("\"DIDN'T ANSWER\"")
        )
        // Stable focus keys: name AND index.
        assertTrue(panels.contains("serverPendingRowKey("))
        assertFalse(panels.contains("\"q:pending:\""))
        assertFalse(panels.contains("\"server:row:\$si\""))
        // Language agreement gates every server-row
        // merge (reviewer P2): a bare dropped/working
        // row never hides a language-stated pending
        // row, and a dropped row's retry never
        // resolves a different-language pending row.
        // Occurrences in the Quality group: the
        // definition(s) + the dropped-only filter.
        assertTrue(
            panels.split("serverLanguagesAgree(").size - 1 >= 4
        )
        // Dropped-only Retry: exact slot threaded
        // from the bridge, slotless resolved by
        // name+type/language — never a dead
        // synthesised name identity.
        assertTrue(
            panels.contains("resolveDroppedRetryRow(")
        )
        assertTrue(
            panels.contains("qualityDroppedSlotIds")
        )
        assertFalse(panels.contains("slotId = \"\""))
        // The old bare-pending-agrees-with-anything arm
        // in alreadyWorking is gone.
        assertFalse(
            panels.contains("pendingLangs.isEmpty() ||")
        )
    }
}
