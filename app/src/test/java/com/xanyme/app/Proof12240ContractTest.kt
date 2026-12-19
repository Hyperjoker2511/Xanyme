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
        return File(root, path).readText()
    }

    @Test fun tvDetailsButtonsBiggerRoundedSquare() {
        val s = src("ui/screens/DetailsScreen.kt")
        val actions = s.substringAfter("tv-details-actions")
            .substringBefore("tv-details-tabs")
        assertTrue(actions.contains(".height(du(32f))"))
        assertFalse(actions.contains(".height(du(27f))"))
        assertTrue(actions.contains("RoundedCornerShape(du(10f))"))
    }

    @Test fun heroButtonsRoundedSquareNotPill() {
        val s = src("ui/screens/HomeScreen.kt")
        assertTrue(s.contains("HERO_BTN_RADIUS = 10f"))
        assertFalse(s.contains("HERO_BTN_RADIUS = 17f"))
    }

    @Test fun externalDoorBothFacesAndParkedPaused() {
        val s = src("ui/screens/PlayerScreen.kt")
        assertTrue(s.contains("\"External player\""))
        assertTrue(s.contains("label = \"External\""))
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
        val loader = src("data/ExtensionLoader.kt")
        val sources = src("ui/screens/SourcesScreen.kt")
        assertFalse(
            loader.contains("animeextension.all.desidubanime")
        )
        assertFalse(
            sources.contains("animeextension.all.desidubanime")
        )
    }
}
