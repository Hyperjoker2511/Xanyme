package com.xanyme.app

import com.xanyme.app.data.ExtensionLoader
import com.xanyme.app.data.StreamEngine
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.SETTINGS_SEARCH_KEYS
import com.xanyme.app.ui.screens.browseReportCopyText
import com.xanyme.app.ui.screens.intentServerName
import com.xanyme.app.ui.screens.qualityAudioLanguage
import com.xanyme.app.ui.screens.qualityGroupLabel
import com.xanyme.app.ui.screens.videoLinkServerName
import com.xanyme.app.ui.screens.qualityRowDisplayLabel
import com.xanyme.app.ui.screens.qualityRowLanguage
import com.xanyme.app.ui.screens.qualityServerKey
import com.xanyme.app.ui.screens.settingsSearchMatches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Patch A (final-week proof): Anistream own-package,
 * "Report a problem" rename, browse Copy report +
 * true-reload Retry, Quality server named once, and
 * clean loading/switching with no names in player UI.
 * Pure helpers are driven directly; Compose wiring is
 * source-traced (device proof owed, phone + TV).
 */
class PatchAContractTest {

    private fun mainRoot(): File {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        return roots.firstOrNull { it.exists() } ?: roots[0]
    }

    private fun src(path: String): String =
        File(mainRoot(), path).readText()

    // A1: Anistream in both own-package lists (7 -> 8),
    // signer check + ours mark ride the same lists, and
    // no repo source in the tree shares the package.
    @Test
    fun anistreamIsOurEighthPackage() {
        val pkg =
            "eu.kanade.tachiyomi.animeextension.all.anistream"
        assertEquals(
            8, ExtensionLoader.BUILTIN_EXTENSION_PACKAGES.size
        )
        assertTrue(pkg in ExtensionLoader.BUILTIN_EXTENSION_PACKAGES)
        assertTrue(ExtensionLoader.isOurExtensionPackage(pkg))
        val helpers = src("ui/screens/SourcesHelpers.kt")
        val block = helpers
            .substringAfter("BUILTIN_PACKAGES = setOf(")
            .substringBefore(")")
        assertTrue(block.contains("all.anistream"))
        assertEquals(
            8, block.split("animeextension.all.").size - 1
        )
        // Wrong-signer same-package APK is refused at
        // both single-file choke points (preview + install).
        assertTrue(
            src("data/SourcePackImport.kt").contains(
                "facts.pkg in " +
                    "ExtensionLoader.BUILTIN_EXTENSION_PACKAGES"
            )
        )
        assertTrue(
            src("data/ExtensionLoader.kt").contains(
                "pkg in BUILTIN_EXTENSION_PACKAGES &&"
            )
        )
        // No repo collision in the tree: the package is
        // named only by the two own-package lists.
        val naming = mainRoot().walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("all.anistream") }
            .map { it.name }
            .toSet()
        assertEquals(
            setOf("ExtensionLoader.kt", "SourcesHelpers.kt"),
            naming
        )
    }

    // A2: "Report a problem" everywhere user-facing,
    // old words kept as search keywords only.
    @Test
    fun reportAProblemRenameKeepsSearchWords() {
        for (path in listOf(
            "ui/screens/SettingsScreen.kt",
            "ui/screens/SettingsTv.kt",
            "ui/screens/DiagnosticsScreen.kt",
            "ui/screens/HomeScreen.kt",
            "ui/screens/PlayerScreen.kt"
        )) {
            val text = src(path)
            assertTrue(path, text.contains("Report a problem"))
            assertFalse(
                path, text.contains("\"Problem history\"")
            )
            assertFalse(
                path, text.contains("See problem history")
            )
        }
        // Searching the old words still finds the row.
        for (query in listOf(
            "problem", "problem history",
            "report a problem", "diagnostics"
        )) {
            assertTrue(
                query,
                SETTINGS_SEARCH_KEYS.any {
                    settingsSearchMatches(query, it)
                }
            )
        }
    }

    // A3: browse error/empty Copy report (source + HTTP
    // status in the copied text) and empty Retry is a
    // true reload, never a page-1 append.
    @Test
    fun browseCopyReportAndTrueReload() {
        val copied = browseReportCopyText(
            sourceName = "AniHub",
            problem = "HTTP 502 from the site",
            ledgerReport = "Xanyme call report\n" +
                "Source: AniHub\n" +
                "GET zenapi.example -> 502"
        )
        assertTrue(copied.contains("AniHub"))
        assertTrue(copied.contains("502"))
        val noLedger = browseReportCopyText(
            "AniHub", "This source returned nothing here.", null
        )
        assertTrue(noLedger.contains("Source: AniHub"))
        assertTrue(noLedger.contains("nothing here"))

        val browse = src("ui/screens/SourceBrowseScreen.kt")
        assertTrue(browse.contains("\"Copy report\""))
        assertTrue(browse.contains("browseReportCopyText("))
        assertTrue(browse.contains("clipboard.setText("))
        // Error Retry + empty Retry both reset-reload;
        // the old empty append road is gone.
        assertFalse(browse.contains("loadPage(1, false)"))
        assertTrue(
            browse.split("loadPage(1, true)").size - 1 >= 2
        )
        // Unlock door stays beside Retry on the error
        // screen (429 still never Unlock — untouched).
        assertTrue(browse.contains("\"Unlock site\""))
        assertTrue(browse.contains("isRateLimitedText"))
    }

    // A4: server named once as a header; rows state
    // their language when known (never bare identical
    // resolutions), no-language rows unchanged, type
    // sections + counts untouched.
    @Test
    fun qualityServerNamedOnce() {
        assertEquals(
            "1080p",
            qualityRowDisplayLabel("Nero · 1080p", 1080, 3)
        )
        assertEquals(
            "720p",
            qualityRowDisplayLabel("Nero · 720p", 720, 3)
        )
        // Single-row server: full row unchanged.
        assertEquals(
            "Yuki · 1080p",
            qualityRowDisplayLabel("Yuki · 1080p", 1080, 1)
        )
        // No known resolution: never a blank row.
        assertEquals(
            "Nero",
            qualityRowDisplayLabel("Nero", null, 3)
        )
        // Known language (1.23.18): the server block
        // header states language once, multi-row rows
        // are the quality itself; single-row names
        // server too, never stated twice.
        assertEquals(
            "1080p",
            qualityRowDisplayLabel(
                "AniDB · 1080p", 1080, 2,
                language = "Japanese", server = "AniDB"
            )
        )
        assertEquals(
            "Japanese · AniDB · 1080p",
            qualityRowDisplayLabel(
                "AniDB · 1080p", 1080, 1,
                language = "Japanese", server = "AniDB"
            )
        )
        assertEquals(
            "English · AniDB · 1080p",
            qualityRowDisplayLabel(
                "AniDB eng · 1080p", 1080, 1,
                language = "English", server = "AniDB eng"
            )
        )
        assertEquals(
            "Japanese · AniDB · 1080p",
            qualityRowDisplayLabel(
                "AniDB · Japanese · 1080p", 1080, 1,
                language = "Japanese",
                server = "AniDB · Japanese"
            )
        )
        // No language with a display server: same
        // content, one order both faces.
        assertEquals(
            "AniDB · 1080p",
            qualityRowDisplayLabel(
                "AniDB · 1080p", 1080, 1, server = "AniDB"
            )
        )
        val panels = src("ui/screens/PlayerPanels.kt")
        // Header entry emitted only for multi-row servers
        // and rendered as plain (non-focusable) text, so
        // TV focus stops are unchanged.
        // Row 648: the qs header entry is built in
        // StreamEngine (stable qs:section|server key,
        // multi-row blocks only) and rendered in the
        // panel as the plain q-server note.
        val engine = src("data/StreamEngine.kt")
        assertTrue(engine.contains("\"qs:\" + blockKey"))
        assertTrue(engine.contains("blockTotal > 1"))
        assertTrue(panels.contains("\"q-server\""))
        assertTrue(engine.contains("videos\""))
        assertTrue(panels.contains("resolutionChip") || panels.contains("Playing"))
        assertTrue(panels.contains("PlayerSettingsGroupHeader("))
        assertTrue(panels.contains("\" videos\"") || panels.contains(" videos"))
        // Language rides identity/server keys and the
        // qs header ("AniDB · Japanese"), and the
        // variant header appends it once.
        assertTrue(panels.contains("qualityServerKey("))
        assertTrue(panels.contains("qualityLanguages"))
        assertTrue(panels.contains("entry.headerText"))
        assertTrue(panels.contains("variantLanguage"))
    }

    // AniDB REAL shape (1.23.18): the HOSTER states
    // Japanese/English, videos are titled bare "1080p".
    // Typed hoster identity keeps them two choices —
    // the old test put language in the video title,
    // which is not the shape that broke.
    @Test
    fun aniDbSameServerLanguagesStaySeparate() {
        val jpn = VideoLink(
            url = "https://cdn.example.com/jpn/index.m3u8",
            quality = "1080p",
            subType = "soft",
            hoster = com.xanyme.app.data.HosterIdentity(
                name = "AniDB Japanese",
                displayLabel = "AniDB · Japanese",
                statedLanguage = "Japanese",
                statedType = "soft"
            )
        )
        val eng = VideoLink(
            url = "https://cdn.example.com/eng/index.m3u8",
            quality = "1080p",
            subType = "dub",
            hoster = com.xanyme.app.data.HosterIdentity(
                name = "AniDB English",
                displayLabel = "AniDB · English",
                statedLanguage = "English",
                statedType = "dub"
            )
        )
        // Server name from hoster, never generic Server.
        assertEquals("AniDB", videoLinkServerName(jpn))
        assertEquals("AniDB", videoLinkServerName(eng))
        assertEquals(
            "AniDB Japanese", intentServerName(jpn)
        )
        assertEquals(
            "AniDB English", intentServerName(eng)
        )
        assertEquals(
            "Japanese · Soft sub",
            qualityGroupLabel(jpn, "soft")
        )
        assertEquals(
            "English · Dub",
            qualityGroupLabel(eng, "dub")
        )
        assertEquals(
            "Japanese", qualityAudioLanguage(jpn, "soft")
        )
        assertEquals(
            "English", qualityAudioLanguage(eng, "dub")
        )
        assertEquals(
            "Japanese", qualityRowLanguage(jpn, "soft")
        )
        assertEquals(
            "English", qualityRowLanguage(eng, "dub")
        )
        // Title-language fallback: a Soft title language
        // is the subtitle language, still the row word;
        // nothing stated invents nothing. Hoster cleared:
        // a stated hoster language wins the title parse
        // (1.23.18 row 687), so the fallback road is
        // only reachable with no hoster identity.
        val englishSoft = jpn.copy(
            quality = "English Soft sub · Vid",
            hoster = com.xanyme.app.data.HosterIdentity()
        )
        assertEquals(
            null, qualityAudioLanguage(englishSoft, "soft")
        )
        assertEquals(
            "English",
            qualityRowLanguage(englishSoft, "soft")
        )
        assertEquals(
            "",
            qualityRowLanguage(
                jpn.copy(
                    quality = "Vid 1080p",
                    hoster =
                        com.xanyme.app.data.HosterIdentity()
                ),
                "soft"
            )
        )

        fun row(language: String, resolution: Int) =
            StreamEngine.QualityPanelRow(
                label = "AniDB · ${resolution}p",
                group = "Soft sub",
                server = "AniDB",
                language = language,
                resolution = resolution
            )
        val rows = listOf(
            row("Japanese", 1080), row("Japanese", 720),
            row("English", 1080), row("English", 720)
        )
        val counts = rows.groupingBy {
            qualityServerKey(it.group, it.server, it.language)
        }.eachCount()
        // Two server choices of two resolutions each —
        // never one merged AniDB bucket of four.
        assertEquals(2, counts.size)
        assertEquals(setOf(2), counts.values.toSet())
        assertTrue(
            qualityServerKey(
                "Soft sub", "AniDB", "Japanese"
            ) != qualityServerKey(
                "Soft sub", "AniDB", "English"
            )
        )
        assertEquals(
            "1080p",
            qualityRowDisplayLabel(
                rows[0].label, rows[0].resolution, 2,
                language = rows[0].language,
                server = rows[0].server
            )
        )
        assertEquals(
            "1080p",
            qualityRowDisplayLabel(
                rows[2].label, rows[2].resolution, 2,
                language = rows[2].language,
                server = rows[2].server
            )
        )
        // Wiring: PlayerScreen populates the field.
        val player = src("ui/screens/PlayerScreen.kt")
        assertTrue(
            player.contains("language = qualityRowLanguage(")
        )
    }

    // Boost discoverability + keep-screen-on:
    // shared boost ladder (no +9 dB hand-written pill),
    // boost/night mode in the Player tab beside Volume
    // on both faces (Audio tab stays tracks only),
    // active pill's TV ring in the on-accent ink
    // (accent-filled rule); screen held awake only
    // while playing, or buffering WITH play intent,
    // outside PiP — paused mid-buffer clears it.
    @Test
    fun boostPillsAndKeepScreenOn() {
        val panels = src("ui/screens/PlayerPanels.kt")
        assertTrue(panels.contains("fun BoostPillRow("))
        assertTrue(
            panels.contains("PlayerPrefs.BOOST_CHOICES_MB")
        )
        assertTrue(
            panels.contains("volumeBoostLabel(gainMb)")
        )
        assertFalse(panels.contains("900 to"))
        // One boost home, both faces: inside the Player
        // tab's audiolook section (only the Player door
        // carries that section), after Volume and before
        // Speed — never back in the Audio tracks list,
        // and not split phone/TV any more.
        val playerSection = panels.indexOf(
            "// ---------- PLAYER (volume + boost) ----------"
        )
        val audiolook = panels.indexOf(
            "if (\"audiolook\" in sections) {"
        )
        val boostHead = panels.indexOf(
            "item(key = \"aud:boost-head\")"
        )
        val boostRowItem = panels.indexOf(
            "item(key = \"aud:boost-row\")"
        )
        val speedSection = panels.indexOf(
            "if (\"speed\" in sections) {"
        )
        val audioHead = panels.indexOf(
            "item(key = \"aud:head\")"
        )
        assertTrue(playerSection in 0 until audiolook)
        assertTrue(audiolook in 0 until boostHead)
        assertTrue(boostHead in 0 until boostRowItem)
        assertTrue(boostRowItem in 0 until speedSection)
        assertTrue(audioHead in 0 until playerSection)
        assertEquals(
            1,
            panels.split("item(key = \"aud:boost-head\")")
                .size - 1
        )
        // Active boost pill is accent-filled, so its TV
        // focus ring rides the on-accent ink; inactive
        // pills keep the default ring (null).
        val boostRow = panels
            .substringAfter("fun BoostPillRow(")
            .substringBefore("internal fun PlayerSettingsPanel(")
        assertTrue(boostRow.contains("ringColor = if (active)"))
        assertTrue(boostRow.contains("AccentStore.onColor"))
        val player = src("ui/screens/PlayerScreen.kt")
        assertTrue(
            player.contains(
                "DisposableEffect(isPlaying, buffering, playIntent, inPip)"
            )
        )
        // Buffering holds the screen only with play
        // intent, mirrored from the player listener.
        assertTrue(
            player.contains("(buffering && playIntent)")
        )
        assertTrue(
            player.contains("onPlayWhenReadyChanged(")
        )
        assertTrue(
            player.contains("playIntent = playWhenReady")
        )
        assertTrue(player.contains("FLAG_KEEP_SCREEN_ON"))
        assertTrue(player.contains("addFlags("))
        assertTrue(player.contains("clearFlags("))
    }

    // A5: clean loading/switching — no resolving/server/
    // source names in player UI, spinner + title/episode,
    // "Still loading…" after the existing 9s bar.
    @Test
    fun cleanLoadingNoNames() {
        assertFalse(
            StreamWalkPolicy.stageFetchingServers("AniHub")
                .contains("AniHub")
        )
        assertFalse(
            StreamWalkPolicy.stageResolving("Nero Sub")
                .contains("Nero")
        )
        assertEquals(
            "Still loading…",
            StreamWalkPolicy.stageVerifying("Nero Sub")
        )
        assertEquals(
            8_000L, StreamWalkPolicy.CLEARANCE_FAST_BAIL_MS
        )
        val player = src("ui/screens/PlayerScreen.kt")
        for (leak in listOf(
            "Switching to ",
            "Fetching servers",
            "Still resolving",
            "verifying security",
            "Loading episodes from",
            "Finding the show on",
            "Loading videos from"
        )) {
            assertFalse(leak, player.contains(leak))
        }
        assertTrue(player.contains("\"Still loading…\""))
        assertTrue(player.contains("\"Switching…\""))
        // The raw stage text is never displayed; only the
        // plain rate-limited wait may surface.
        assertTrue(
            player.contains("startsWith(\"Rate-limited\")")
        )
        val logic = src("ui/screens/PlayerLogic.kt")
        assertFalse(logic.contains("Loading episodes from"))
        assertFalse(logic.contains("Finding the show on"))
    }
}
