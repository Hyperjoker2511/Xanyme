package com.xanyme.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1.22.40 patch 1: Details/hero rounded square,
 *  external subtitles/paused/door, auto-next direct,
 *  AniHub master-only restore, Source Details guards,
 *  DesiDubAnime removed. Slim gate skips these. */
class Proof12240ContractTest {
    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        return File(root, path).let { it.readText() + splitGroupText(it) }
    }

    @Test fun tvDetailsButtonsBiggerRoundedSquare() {
        val s = src("ui/screens/DetailsScreen.kt")
        val actions = s.substringAfter("tv-details-actions")
            .substringBefore("tv-details-tabs")
        assertTrue(actions.contains(".height(du(32f))"))
        assertFalse(actions.contains(".height(du(27f))"))
        assertTrue(actions.contains("RoundedCornerShape(du(10f))"))
    }

    @Test fun heroButtonsCleanerPill() {
        // Superseded 1.23.9: owner-approved TV Aperture
        // small pieces — cleaner pill buttons (improvement,
        // not a UI change). Radius = half the 34 height;
        // Details buttons keep their rounded square above.
        val s = src("ui/screens/HomeScreen.kt")
        assertTrue(s.contains("HERO_BTN_RADIUS = 17f"))
        assertTrue(s.contains("HERO_BTN_H = 34f"))
    }

    @Test fun externalDoorBothFacesAndParkedPaused() {
        val s = src("ui/screens/PlayerScreen.kt")
        assertTrue(s.contains("\"External player\""))
        assertTrue(
            s.contains("textDoor(\"External\", \"External player\")") ||
                s.contains("\"External player\"")
        )
        assertTrue(s.contains("externalParked"))
        assertTrue(
            s.contains("playWhenReady = play && !externalParked")
        )
    }

    @Test fun autoNextOnDirectNoCard() {
        val s = src("ui/screens/PlayerScreen.kt")
        assertTrue(s.contains("Next episode — playing now"))
        assertTrue(s.contains("nextCardStopped = true"))
    }

    @Test fun aniHubMasterOnlyNotSplitMerged() {
        val loader = src("data/ExtensionLoader.kt")
        assertTrue(
            loader.contains("renditions stay in-stream")
        )
        val player = src("ui/screens/PlayerScreen.kt")
        assertTrue(player.contains("rawAudioEntry"))
    }

    @Test fun externalSubtitleChosenDefaultVtt() {
        val proxy = src("data/ExternalStreamProxy.kt")
        assertTrue(proxy.contains("preferredSubLang"))
        assertTrue(proxy.contains("subtitleToVtt"))
        assertTrue(proxy.contains("subtrack.m3u8"))
        assertTrue(proxy.contains("AUTOSELECT=YES,FORCED=NO"))
        assertFalse(proxy.contains("Xanyme Subtitles"))
    }

    @Test fun sourceDetailsGuards() {
        val s = src("ui/screens/SourceDetailsScreen.kt")
        assertTrue(s.contains("firstRealArt("))
        assertTrue(s.contains("cleanSourceGenres("))
        assertTrue(s.contains("episodes.maxOfOrNull"))
    }

    @Test fun desiDubBuiltInRemoved() {
        // Removed from the bundle, the shortlist and
        // Manage promotion; the package name survives
        // ONLY in the loader's removed-package
        // quarantine + upgrade migration, so a copy
        // installed under an earlier proof build never
        // loads again (reviewer P0, patch 5).
        val loader = src("data/ExtensionLoader.kt")
        assertTrue(loader.contains("REMOVED_EXTENSION_PACKAGES"))
        assertTrue(
            loader.contains("animeextension.all.desidubanime")
        )
        val sources = src("ui/screens/SourcesScreen.kt")
        assertFalse(
            sources.contains("animeextension.all.desidubanime")
        )
        val catalogue = src("data/Sources.kt")
        assertFalse(catalogue.contains("DesiDubAnime"))
        val main = src("MainActivity.kt")
        assertTrue(main.contains("REMOVED_EXTENSION_PACKAGES"))
        assertTrue(main.contains("Source cleanup"))
    }

    // ---- Reviewer P0 fixes (patch 5) ----

    private fun subDefaults(out: String): List<String> =
        out.lineSequence().filter {
            it.startsWith("#EXT-X-MEDIA") &&
                it.contains("TYPE=SUBTITLES") &&
                it.contains("DEFAULT=YES")
        }.toList()

    @Test fun chosenSubtitleSurvivesExtraTrackMerge() {
        // Chosen Hindi subtitle file + extra tracks: the
        // merge must not demote the chosen rendition,
        // exactly one subtitle DEFAULT (the chosen one),
        // every other rendition AUTOSELECT=YES, and an
        // audio "Hindi" must not suppress a subtitle
        // "Hindi" (separate name sets per type).
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Hindi",LANGUAGE="hi",DEFAULT=YES,AUTOSELECT=YES,URI="audio/hi.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="English",LANGUAGE="en",DEFAULT=YES,AUTOSELECT=YES,URI="subs/en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,AUDIO="aud",SUBTITLES="sub"
            v720.m3u8
        """.trimIndent()
        val out = com.xanyme.app.data.ExternalStreamProxy
            .rewritePlaylist(
                master, "https://host.example/master.m3u8",
                subtitleRenditionUrl =
                    "http://127.0.0.1:9/s/t/subtitle.m3u8",
                preferredSubLang = "Hindi",
                extraAudio = listOf(
                    "Japanese" to
                        "https://host.example/audio/ja.m3u8"
                ),
                extraSubs = listOf(
                    "Hindi" to
                        "https://host.example/subs/hi.vtt",
                    "Tamil" to
                        "https://host.example/subs/ta.vtt"
                )
            ) { it }
        val defaults = subDefaults(out)
        assertTrue(defaults.size == 1)
        assertTrue(
            defaults[0].contains(
                "URI=\"http://127.0.0.1:9/s/t/subtitle.m3u8\""
            )
        )
        assertTrue(defaults[0].contains("AUTOSELECT=YES"))
        assertFalse(out.contains("AUTOSELECT=NO"))
        // Subtitle Hindi was not suppressed by audio Hindi:
        // the chosen Hindi rendition is present.
        assertTrue(
            out.contains("TYPE=SUBTITLES") &&
                out.contains("NAME=\"Hindi\"")
        )
    }

    @Test fun embeddedOnlyPromotesPreferredSubtitle() {
        // Embedded-only master: the preferred language
        // is promoted, never simply the first rendition.
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="English",LANGUAGE="en",DEFAULT=YES,AUTOSELECT=YES,URI="subs/en.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="Hindi",LANGUAGE="hi",DEFAULT=NO,AUTOSELECT=NO,URI="subs/hi.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,SUBTITLES="sub"
            v720.m3u8
        """.trimIndent()
        val out = com.xanyme.app.data.ExternalStreamProxy
            .rewritePlaylist(
                master, "https://host.example/master.m3u8",
                preferredSubLang = "Hindi"
            ) { it }
        val defaults = subDefaults(out)
        assertTrue(defaults.size == 1)
        assertTrue(defaults[0].contains("NAME=\"Hindi\""))
        assertTrue(
            out.contains(
                "NAME=\"English\",LANGUAGE=\"en\"," +
                    "DEFAULT=NO,AUTOSELECT=YES"
            )
        )
        assertFalse(out.contains("AUTOSELECT=NO"))
    }

    @Test fun extraChosenSubtitleDefaultAudioNameSeparate() {
        // No chosen file: the chosen extra subtitle is
        // the one DEFAULT; embedded demotes to
        // AUTOSELECT; audio Hindi does not suppress
        // subtitle Hindi.
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Hindi",LANGUAGE="hi",DEFAULT=YES,URI="audio/hi.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="sub",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="subs/en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,AUDIO="aud",SUBTITLES="sub"
            v720.m3u8
        """.trimIndent()
        val out = com.xanyme.app.data.ExternalStreamProxy
            .rewritePlaylist(
                master, "https://host.example/master.m3u8",
                preferredSubLang = "Hindi",
                extraSubs = listOf(
                    "Hindi" to
                        "https://host.example/subs/hi.vtt"
                )
            ) { it }
        val defaults = subDefaults(out)
        assertTrue(defaults.size == 1)
        assertTrue(defaults[0].contains("NAME=\"Hindi\""))
        assertFalse(out.contains("AUTOSELECT=NO"))
    }

    @Test fun verifiedInStreamAudioDistinction() {
        // Master handed over: its audio rendition (in
        // ANOTHER directory) is verified in-stream; a
        // separate dub playlist in the SAME directory
        // as the variant is not.
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Hindi",LANGUAGE="hi",URI="renditions/hi/index.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,AUDIO="aud"
            v720/index.m3u8
        """.trimIndent()
        val paths = com.xanyme.app.data.TrackRecovery
            .inStreamAudioHostPaths(
                master, "https://host.example/ep1/master.m3u8"
            )
        assertTrue(
            com.xanyme.app.data.TrackRecovery.isInStreamAudio(
                "https://host.example/ep1/renditions/hi/index.m3u8",
                "https://host.example/ep1/master.m3u8",
                paths
            )
        )
        assertFalse(
            com.xanyme.app.data.TrackRecovery.isInStreamAudio(
                "https://host.example/ep1/dub-hi.m3u8",
                "https://host.example/ep1/master.m3u8",
                paths
            )
        )
        // A variant/media playlist verifies nothing:
        // separate audio beside it is kept and merged.
        val variant = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6,
            seg1.ts
        """.trimIndent()
        assertTrue(
            com.xanyme.app.data.TrackRecovery
                .inStreamAudioHostPaths(
                    variant,
                    "https://host.example/ep1/v720/index.m3u8"
                ).isEmpty()
        )
        // No directory heuristic left in prepare().
        val player = src("ui/screens/PlayerScreen.kt")
        assertFalse(
            player.contains("Master-only guard (AniHub 1.22.39)")
        )
        val loader = src("data/ExtensionLoader.kt")
        assertTrue(loader.contains("stripVerifiedInStreamAudio"))
    }

    @Test fun kickAssTwinBuiltinWinsOwnership() {
        // SUPERSEDED by 1.22.54 Patch 3 (universal
        // twins): the built-in/package-tail twin
        // blocking this test pinned is DELETED.
        // Both copies install and load; one ACTIVE
        // copy per source id, plain labelled switch.
        // See TwinIdentityContractTest.
        val loader = src("data/ExtensionLoader.kt")
        assertFalse(loader.contains("builtinTwinOf"))
        assertTrue(loader.contains("object TwinSwitch"))
        val sources = src("data/Sources.kt")
        assertFalse(sources.contains("builtinIds"))
        val screen = src("ui/screens/SourcesScreen.kt")
        assertFalse(
            screen.contains("repo copy is not installed")
        )
        assertTrue(screen.contains("Use this copy"))
    }

    @Test fun externalParkedAndAutoAdvanceP1() {
        val player = src("ui/screens/PlayerScreen.kt")
        // Picker-cancel + blocked both park paused.
        assertTrue(
            player.split("externalParked = true").size >= 3
        )
        // External used in any mode auto-advances.
        assertTrue(player.contains("externalUsedThisEpisode"))
        assertTrue(player.contains("continueExternalNext"))
        // Phone visible External label when wide.
        assertTrue(
            player.contains("textDoor(\n                            \"External\"")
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

