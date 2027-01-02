package com.xanyme.app

import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.ui.screens.QUALITY_TYPE_SECTIONS
import com.xanyme.app.ui.screens.ServerLinkQuality
import com.xanyme.app.ui.screens.ServerVariantQuality
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.failedServerRowDetail
import com.xanyme.app.ui.screens.parseSubType
import com.xanyme.app.ui.screens.pendingRowIdentity
import com.xanyme.app.ui.screens.planServerQualities
import com.xanyme.app.ui.screens.qualityRowIndices
import com.xanyme.app.ui.screens.qualityTypeSectionLabel
import com.xanyme.app.ui.screens.qualityTypeSectionOf
import com.xanyme.app.ui.screens.resolveDroppedRetryRow
import com.xanyme.app.ui.screens.subDubPill
import com.xanyme.app.ui.screens.subTypeLabel
import com.xanyme.app.ui.screens.unionPendingServerRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1.23.25 outer UI: forced-dark player settings,
 * Back-only loading bar, Copy report on both error
 * surfaces, panel truth (typed pending rows unioned
 * by slotId, every server/quality/track shown fully),
 * ManualPickResult hand pick, distinct Sub type.
 */
class OuterUi12325ContractTest {

    private fun mainFile(path: String): String {
        val roots = listOf(
            File("app/src/main/java"),
            File("src/main/java")
        )
        val root = roots.first { it.exists() }
        return File(root, path).readText()
    }

    private fun row(
        name: String,
        slotId: String,
        failed: Boolean = false,
        type: String = ""
    ) = ExtensionBridge.PendingServerRow(
        name = name,
        failed = failed,
        slotId = slotId,
        type = type
    )

    @Test
    fun pendingUnionBySlotIdReplaceDropStale() {
        val a = row("A", "slot-a")
        val b = row("B", "slot-b")
        val bFailed = row("B", "slot-b", failed = true)
        val c = row("C", "slot-c")
        // Replace in place, absent drops, new appends.
        assertEquals(
            listOf(bFailed, c),
            unionPendingServerRows(
                listOf(a, b), listOf(bFailed, c),
                sameKey = true
            )
        )
        // Same name, different slots: never merged.
        val twin = row("A", "slot-a2")
        assertEquals(
            listOf(a, twin),
            unionPendingServerRows(
                listOf(a), listOf(a, twin),
                sameKey = true
            )
        )
        // Stale key: old rows never ride along.
        assertEquals(
            listOf(c),
            unionPendingServerRows(
                listOf(a, b), listOf(c),
                sameKey = false
            )
        )
        assertEquals("slot-a", pendingRowIdentity(a))
    }

    @Test
    fun droppedRetryExactSlotTwinsDistinct() {
        val twinA = row("AniDB", "slot-a", failed = true)
        val twinB = row("AniDB", "slot-b", failed = true)
        // Known slot: that twin exactly, even with a
        // same-named sibling pending beside it.
        assertEquals(
            twinB,
            resolveDroppedRetryRow(
                "AniDB", "slot-b",
                listOf("AniDB", "AniDB"), 1,
                listOf(twinA, twinB)
            )
        )
        // Known slot, no pending row published: the
        // retry row still carries the exact slot,
        // never a synthesised name identity.
        val carried = resolveDroppedRetryRow(
            "AniDB", "slot-b",
            listOf("AniDB"), 0, emptyList()
        )
        assertEquals("slot-b", carried.slotId)
        assertTrue(carried.failed)
        // Slotless twins: Nth dropped takes Nth
        // matching pending row.
        assertEquals(
            twinB,
            resolveDroppedRetryRow(
                "AniDB (2)", "",
                listOf("AniDB (2)", "AniDB (2)"), 1,
                listOf(twinA, twinB)
            )
        )
        // Slotless language/type must agree exactly:
        // a Japanese Sub row never stands in for an
        // English Dub failure.
        val jaSub = row(
            "AniDB \u00b7 Japanese", "slot-ja",
            failed = true, type = "sub"
        )
        val unresolved = resolveDroppedRetryRow(
            "AniDB \u00b7 English \u00b7 Dub", "",
            listOf("AniDB \u00b7 English \u00b7 Dub"), 0,
            listOf(jaSub)
        )
        assertEquals("", unresolved.slotId)
        assertEquals(
            "AniDB \u00b7 English \u00b7 Dub",
            unresolved.name
        )
        val jaDub = row(
            "AniDB \u00b7 Japanese", "slot-jadub",
            failed = true, type = "dub"
        )
        assertEquals(
            jaDub,
            resolveDroppedRetryRow(
                "AniDB \u00b7 Japanese \u00b7 Dub", "",
                listOf("AniDB \u00b7 Japanese \u00b7 Dub"),
                0, listOf(jaSub, jaDub)
            )
        )
        // Same-named dropped twins with known slots
        // never dedupe into one row.
        val droppedA = ExtensionBridge.DroppedHoster(
            hosterName = "AniDB", detail = "timed out",
            displayName = "AniDB", slotId = "slot-a"
        )
        val droppedB = droppedA.copy(slotId = "slot-b")
        assertTrue(
            ExtensionBridge.droppedHosterDedupeKey(
                droppedA
            ) != ExtensionBridge.droppedHosterDedupeKey(
                droppedB
            )
        )
    }

    @Test
    fun failedRowDetailVerdictFirst() {
        // Bare source status never hides the verdict.
        assertEquals(
            "Server blocked us \u00b7 Error",
            failedServerRowDetail(
                "Server blocked us", "Error"
            )
        )
        assertEquals(
            "Server blocked us",
            failedServerRowDetail("Server blocked us", "")
        )
        assertEquals(
            "Server asked us to wait \u00b7 Error",
            failedServerRowDetail(
                "Rate-limited \u2014 wait", "Error",
                httpStatus = 429
            )
        )
    }

    @Test
    fun subTypeDistinctEverywhere() {
        assertEquals("sub", parseSubType("SUB HD-2", false))
        assertEquals(
            "soft", parseSubType("Soft sub HD-2", false)
        )
        assertEquals(
            "hard", parseSubType("Hard sub HD-2", false)
        )
        assertEquals("dub", parseSubType("DUB HD-2", false))
        assertEquals("Sub", subTypeLabel("sub"))
        assertEquals("Soft sub", subTypeLabel("soft"))
        assertEquals(
            listOf("sub", "soft", "dub", "hard", "multi", ""),
            QUALITY_TYPE_SECTIONS
        )
        assertEquals(
            listOf(
                "Sub", "Soft sub", "Dub", "Hard sub",
                "Sub & Dub", "Type not stated"
            ),
            QUALITY_TYPE_SECTIONS.map {
                qualityTypeSectionLabel(it)
            }
        )
        assertEquals("sub", qualityTypeSectionOf("Sub"))
        assertEquals(
            "sub", qualityTypeSectionOf("Japanese · Sub")
        )
        assertEquals(
            "soft", qualityTypeSectionOf("Japanese · Soft sub")
        )
        assertEquals("dub", qualityTypeSectionOf("Dub"))
        assertEquals(
            "hard", qualityTypeSectionOf("Hard sub")
        )
        // Subtitle language words alone state no type.
        assertEquals(
            "", qualityTypeSectionOf("English subtitles")
        )
        assertEquals("Sub", subDubPill("Japanese · Sub"))
        assertEquals(
            "Soft sub", subDubPill("Japanese · Soft sub")
        )
    }

    @Test
    fun everyQualityRowPlannedInline() {
        val planned = planServerQualities(
            links = listOf(
                ServerLinkQuality(1080, 1, true),
                ServerLinkQuality(1080, 2, false),
                ServerLinkQuality(720, 3, false)
            ),
            variants = listOf(
                ServerVariantQuality(1080, false, true),
                ServerVariantQuality(1080, true, false)
            )
        )
        // Auto once + each height once (1.23.27
        // deduped), keys unique, one Playing marker.
        assertEquals(3, planned.size)
        assertEquals(1, planned.count { it.playing })
        assertEquals(
            planned.size,
            planned.map { it.key }.distinct().size
        )
        val links = listOf(
            VideoLink(
                url = "https://example.com/a",
                quality = "1080p", subType = "sub"
            ),
            VideoLink(
                url = "https://example.com/a",
                quality = "1080p", subType = "sub"
            )
        )
        assertEquals(
            listOf(0, 1),
            qualityRowIndices(links, listOf("sub", "sub"), 0)
        )
    }

    @Test
    fun darkPlayerSettingsTokens() {
        val theme = mainFile(
            "com/xanyme/app/ui/theme/Theme.kt"
        )
        assertTrue(theme.contains("0xFF101014"))
        assertTrue(theme.contains("0xFF0A0A0A"))
        assertTrue(theme.contains("0xFF1B1B22"))
        assertTrue(theme.contains("0xFF1A1A1A"))
        assertTrue(theme.contains("0xFFF4F2FA"))
        assertTrue(theme.contains("0xFFA7A3B8"))
        val accent = mainFile(
            "com/xanyme/app/ui/theme/AccentStore.kt"
        )
        assertTrue(accent.contains("currentOnDark"))
        assertTrue(accent.contains("onColorOnDark"))
        val panels = mainFile(
            "com/xanyme/app/ui/screens/PlayerPanels.kt"
        )
        // No dark sheet text anywhere in the panels.
        assertFalse(panels.contains("0xFF141419"))
        assertTrue(panels.contains("currentOnDark"))
    }

    @Test
    fun loadingBarBackOnlyAndCopyReport() {
        val screen = mainFile(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        val bar = screen.substringAfter(
            "Loading bar (1.23.25 clean loading)"
        ).substringBefore("if (sourcesOpen)")
        assertTrue(bar.contains("label = \"Back\""))
        assertTrue(bar.contains("isLast = true"))
        assertTrue(bar.contains("claimFocus = claimDoor"))
        assertFalse(bar.contains("\"Servers\""))
        assertFalse(bar.contains("sourceDoorLabel"))
        // Playing chrome / error Servers doors stay.
        assertTrue(screen.contains("Text(\"Servers\""))
        // Copy report beside Report a problem, twice.
        assertEquals(
            2,
            Regex("CopyReportButton\\(")
                .findAll(screen).count() - 1
        )
        assertTrue(screen.contains("\"Copy report\""))
        assertTrue(screen.contains("\"Copied\""))
        assertTrue(screen.contains("copyableReport("))
    }

    @Test
    fun panelShowsFullyNothingHidden() {
        val panels = mainFile(
            "com/xanyme/app/ui/screens/PlayerPanels.kt"
        )
        assertFalse(panels.contains("alreadyWorking"))
        assertFalse(panels.contains("Tap to choose quality"))
        assertFalse(panels.contains("oneRowPerLanguage("))
        assertFalse(panels.contains("showUnknownSubs"))
        assertFalse(panels.contains("expandedServerKey"))
        assertTrue(panels.contains("qualityPendingRows"))
        assertTrue(panels.contains("QUALITY_TYPE_SECTIONS"))
        val screen = mainFile(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        assertFalse(screen.contains("pendingServerNames"))
        assertFalse(screen.contains("dedupeSubtitleOptions("))
        assertFalse(screen.contains("dedupeTrackOptions("))
        assertTrue(screen.contains("ManualPickState"))
        assertTrue(screen.contains("noteManualPickUnusable("))
        assertTrue(screen.contains("plainUserReason()"))
    }
}
