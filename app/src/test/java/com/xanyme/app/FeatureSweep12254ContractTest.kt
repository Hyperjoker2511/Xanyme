package com.xanyme.app

import com.xanyme.app.ui.screens.historyClaimIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1.22.54 Patch 5 — full feature sweep.
 *
 * Owner: check ALL features for unknown broken ones
 * like Clone (a tap that does nothing / says
 * nothing). Every finding fixed here is pinned:
 * a control that cannot act must say so plainly at
 * the tap point, on both faces.
 */
class FeatureSweep12254ContractTest {

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java"),
            File("src/main/java"),
            File("../app/src/main/java")
        )
        for (root in roots) {
            val f = File(root, path)
            if (f.exists()) return f.readText() + splitGroupText(f)
        }
        // Walk up from the working directory.
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val f = File(
                dir,
                "app/src/main/java/$path"
            )
            if (f.exists()) return f.readText() + splitGroupText(f)
            dir = dir.parentFile
        }
        error("source not found: $path")
    }

    private fun screen(name: String): String =
        src("com/xanyme/app/ui/screens/$name")

    @Test
    fun historyEveryRowOpens() {
        // Source-only (synthetic id) rows open their
        // source page; claimant is the first row.
        assertEquals(0, historyClaimIndex(listOf(-3)))
        assertEquals(0, historyClaimIndex(listOf(0, 9)))
        assertEquals(-1, historyClaimIndex(emptyList()))
        val history = screen("HistoryScreen.kt")
        assertTrue(history.contains("onOpenSourceShow"))
        assertTrue(
            history.contains("can't be opened")
        )
        assertFalse(
            history.contains(
                "if (entry.mediaId > 0) Modifier.clickable"
            )
        )
    }

    @Test
    fun detailsTrackingSheetBothFaces() {
        val details = screen("DetailsScreen.kt")
        // The status sheet offers AniList tracking on
        // both faces; the sheet must not be TV-gated.
        assertTrue(details.contains("AniList tracking"))
        assertFalse(
            details.contains(
                "if (isTv && trackingSheetOpen)"
            )
        )
        assertTrue(
            details.contains("if (trackingSheetOpen)")
        )
    }

    @Test
    fun playerNoEmptyClickRows() {
        val player = screen("PlayerScreen.kt")
        // The one literal empty onClick in the app
        // (dropped-server Quality row) is gone; the
        // tap answers at the row.
        assertFalse(player.contains("onClick = {},"))
        // 1.23.22 merged Server tab: failed rows answer
        // with a plain reason + Retry in the panels.
        val panels = screen("PlayerPanels.kt")
        assertFalse(panels.contains("onClick = {},"))
        assertTrue(panels.contains("\"Retry\""))
        // Dropped external headers reach Diagnostics.
        assertTrue(
            player.contains("droppedHeaders=true")
        )
    }

    @Test
    fun downloadsPlayNeverSilent() {
        val downloads = screen("DownloadsScreen.kt")
        assertTrue(
            downloads.contains("downloaded file is gone")
        )
        assertFalse(
            downloads.contains(
                "if (episodes.isEmpty()) return"
            )
        )
    }

    @Test
    fun sourceActionsSayWhyInactive() {
        val sources = screen("SourcesScreen.kt")
        assertTrue(sources.contains("guardedNote"))
        assertTrue(
            sources.contains("Use this copy first")
        )
        assertTrue(
            sources.contains("wait for ")
        )
    }

    @Test
    fun nativeSourceSettingsSayWhy() {
        val panel = screen("SourceSettingsPanel.kt")
        assertTrue(panel.contains("prefNote"))
        assertTrue(panel.contains("setupFailed"))
        assertTrue(
            panel.contains("information only")
        )
    }

    @Test
    fun settingsTapsNeverSilent() {
        val settings = screen("SettingsScreen.kt")
        assertTrue(
            settings.contains("settingsPlainToast")
        )
        assertTrue(
            settings.contains(
                "No app here can open the Telegram"
            )
        )
        assertTrue(settings.contains("Checking…"))
        assertTrue(settings.contains("Backing up…"))
    }

    @Test
    fun checkAllEmptySaysSo() {
        val installed =
            screen("InstalledSourcesScreen.kt")
        assertTrue(
            installed.contains("No sources are")
        )
    }
    // 1.22.55 code-cleaning splits: a contract that read the
    // old big file now reads its split group together.
    private fun splitGroupText(file: File): String {
        val siblings = when (file.name) {
            "PlayerScreen.kt" -> listOf(
                "PlayerLogic.kt", "PlayerPanels.kt"
            )
            "SourcesScreen.kt" -> listOf(
                "SourcesHelpers.kt", "SourcesRows.kt"
            )
            "SettingsScreen.kt" -> listOf(
                "SettingsComponents.kt", "SettingsTv.kt"
            )
            "ExtensionLoader.kt" -> listOf(
                "LoadedExtensions.kt", "TwinSwitch.kt",
                "SourceRateGate.kt", "ExtensionBridge.kt"
            )
            else -> emptyList()
        }
        return siblings.joinToString("\n") { name ->
            File(file.parentFile, name)
                .takeIf { it.isFile }?.readText().orEmpty()
        }
    }

}
