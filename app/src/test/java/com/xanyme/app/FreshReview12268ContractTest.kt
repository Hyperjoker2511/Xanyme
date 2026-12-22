package com.xanyme.app

import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.PlaybackIntent
import com.xanyme.app.ui.screens.intentServerName
import com.xanyme.app.ui.screens.phoneChromeNarrowPortrait
import com.xanyme.app.ui.screens.phoneChromeShowEpisodesDoor
import com.xanyme.app.ui.screens.playbackIntentDivergenceNote
import com.xanyme.app.ui.screens.rankLinkIndices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Fresh-review blockers on the 1.22.68 proof (proof
 * rebuild, same version/code): P1 playlist cache key
 * ignored query/headers, P2-1 chosen-server match
 * stripped language (Abyss Hindi vs Japanese), P2-2
 * phone bottom chrome overflowed narrow portrait,
 * P2-7 TV Skip subtitle never explained the OP/ED
 * switches. Pure policy driven directly; source
 * contracts pin the wiring. Device proof still owed.
 */
class FreshReview12268ContractTest {

    private val p = StreamWalkPolicy

    // ---- P1: playlist cache identity ----

    @Test
    fun playlistCacheKeySameHostPathDifferentQueryNoHit() {
        val a = p.playlistCacheKey(
            "https://cdn.example/master.m3u8?token=aaa"
        )
        val b = p.playlistCacheKey(
            "https://cdn.example/master.m3u8?token=bbb"
        )
        val bare = p.playlistCacheKey(
            "https://cdn.example/master.m3u8"
        )
        // Same host+path, different query: no hit.
        assertNotEquals(a, b)
        assertNotEquals(a, bare)
        // The exact same playlist identity still hits.
        assertEquals(
            a,
            p.playlistCacheKey(
                "https://cdn.example/master.m3u8?token=aaa"
            )
        )
    }

    @Test
    fun playlistCacheKeyHeaderIdentity() {
        val url = "https://cdn.example/master.m3u8?t=1"
        val hindi = p.playlistCacheKey(
            url,
            listOf(
                "Referer" to "https://site.example/hindi",
                "User-Agent" to "UA-1"
            )
        )
        // A different Referer is a different playlist.
        assertNotEquals(
            hindi,
            p.playlistCacheKey(
                url,
                listOf(
                    "Referer" to "https://site.example/japanese",
                    "User-Agent" to "UA-1"
                )
            )
        )
        // Header order and name case are not identity.
        assertEquals(
            hindi,
            p.playlistCacheKey(
                url,
                listOf(
                    "user-agent" to "UA-1",
                    "REFERER" to "https://site.example/hindi"
                )
            )
        )
        // No headers is its own identity.
        assertNotEquals(hindi, p.playlistCacheKey(url))
        assertNotEquals(
            hindi, p.playlistCacheKey(url, emptyList())
        )
    }

    @Test
    fun playlistCacheWiredToFullIdentity() {
        val bridge = sourceText(
            "src/main/java/com/xanyme/app/data/" +
                "ExtensionBridge.kt"
        )
        assertTrue(
            bridge.contains(
                "val cacheKey = " +
                    "playlistIdentity(url.toString(), video)"
            )
        )
        // The old host+path key is gone from the cache.
        assertFalse(
            bridge.contains("val cacheKey = url.host")
        )
        // Playlist-derived caches share the identity.
        assertTrue(bridge.contains("masterTrackCache[dashKey]"))
        assertTrue(
            bridge.contains("masterTrackCache[candidateKey]")
        )
    }

    // ---- P2-1: chosen server keeps its language ----

    @Test
    fun serverNameKeyPreservesLanguage() {
        assertEquals(
            "abyss hindi",
            p.serverNameKey("Abyss Hindi Dub 1080p")
        )
        assertEquals(
            "abyss japanese",
            p.serverNameKey("Abyss Japanese Dub 1080p")
        )
        // Language codes canonicalise to the same key.
        assertEquals(
            "abyss hindi", p.serverNameKey("Abyss hin Dub")
        )
        // No language stated: the old key shape stands.
        assertEquals("yuki", p.serverNameKey("Yuki Sub 1080p"))
    }

    @Test
    fun chosenAbyssHindiLeadsOnlyHindi() {
        assertEquals(
            0,
            p.chosenServerRank(
                "Hindi Dub - Abyss", "dub",
                "Abyss Hindi", "dub"
            )
        )
        assertEquals(
            1,
            p.chosenServerRank(
                "Japanese Dub - Abyss", "dub",
                "Abyss Hindi", "dub"
            )
        )
        // Language-unstated Abyss is not the Hindi pick.
        assertEquals(
            1,
            p.chosenServerRank(
                "Abyss Dub", "dub", "Abyss Hindi", "dub"
            )
        )
        // A multi-language hoster stating Hindi counts.
        assertEquals(
            0,
            p.chosenServerRank(
                "Abyss Hindi Japanese Dub", "dub",
                "Abyss Hindi", "dub"
            )
        )
        // The Sub/Dub gate still wins over language.
        assertEquals(
            1,
            p.chosenServerRank(
                "Hindi Dub - Abyss", "dub",
                "Abyss Hindi", "soft"
            )
        )
    }

    @Test
    fun legacyBareChosenNameNeverGuessesLanguage() {
        // Stored before the language was preserved:
        // leads neither language variant…
        assertEquals(
            1,
            p.chosenServerRank(
                "Hindi Dub - Abyss", "dub", "Abyss", "dub"
            )
        )
        assertEquals(
            1,
            p.chosenServerRank(
                "Japanese Dub - Abyss", "dub", "Abyss", "dub"
            )
        )
        // …but still leads a language-unstated hoster.
        assertEquals(
            0,
            p.chosenServerRank(
                "Abyss Dub", "dub", "Abyss", "dub"
            )
        )
    }

    @Test
    fun intentServerNameAndRankKeepLanguage() {
        val hindi = VideoLink(
            url = "https://cdn.example/hindi.m3u8",
            quality = "Abyss Hindi Dub 1080p",
            subType = "dub",
            resolution = 1080
        )
        val japanese = VideoLink(
            url = "https://cdn.example/japanese.m3u8",
            quality = "Abyss Japanese Dub 1080p",
            subType = "dub",
            resolution = 1080
        )
        assertEquals("Abyss Hindi", intentServerName(hindi))
        assertEquals(
            "Abyss Japanese", intentServerName(japanese)
        )
        // Subtitles Off isolates the server identity:
        // the Hindi pick ranks Hindi first even listed
        // second, and Japanese is named as divergence.
        val intent = PlaybackIntent(
            type = "dub",
            server = "Abyss Hindi",
            resolution = 1080,
            audioLang = "Hindi",
            subtitleMode = "off",
            subtitleLang = ""
        )
        assertEquals(
            listOf(1, 0),
            rankLinkIndices(
                listOf(japanese, hindi), intent, "hard"
            )
        )
        assertNull(
            playbackIntentDivergenceNote(intent, hindi)
        )
        assertTrue(
            playbackIntentDivergenceNote(intent, japanese)
                != null
        )
    }

    // ---- P2-2: narrow portrait bottom chrome ----

    @Test
    fun narrowPortraitRuleKeepsLandscapeUnchanged() {
        assertTrue(phoneChromeNarrowPortrait(360, 800))
        assertTrue(phoneChromeNarrowPortrait(320, 640))
        assertTrue(phoneChromeNarrowPortrait(411, 915))
        // Landscape is never narrow: old bar stands.
        assertFalse(phoneChromeNarrowPortrait(800, 360))
        assertFalse(phoneChromeNarrowPortrait(640, 360))
        // Wide portrait keeps the full bar too.
        assertFalse(phoneChromeNarrowPortrait(440, 900))
        assertFalse(phoneChromeNarrowPortrait(600, 960))
    }

    @Test
    fun narrowPortraitEpisodesDoorRule() {
        // Under 400dp portrait the optional Episodes
        // door leaves the bottom row (Settings keeps
        // it) so the essentials fit.
        assertFalse(phoneChromeShowEpisodesDoor(360, 800))
        assertFalse(phoneChromeShowEpisodesDoor(320, 640))
        // Wider portrait and every landscape keep it.
        assertTrue(phoneChromeShowEpisodesDoor(411, 915))
        assertTrue(phoneChromeShowEpisodesDoor(800, 360))
        assertTrue(phoneChromeShowEpisodesDoor(600, 960))
    }

    @Test
    fun narrowChromeWiringKeepsEssentials() {
        val player = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerScreen.kt"
        )
        assertTrue(
            player.contains("phoneChromeNarrowPortrait(")
        )
        assertTrue(
            player.contains("phoneChromeShowEpisodesDoor(")
        )
        // Essential doors are unconditional in the row.
        assertTrue(
            player.contains(
                "iconDoor(Icons.Filled.Audiotrack, " +
                    "\"Audio\", Modifier)"
            )
        )
        assertTrue(player.contains("textDoor(\"CC\""))
        assertTrue(
            player.contains(
                "textDoor(qualityDoorLabel, \"Quality\")"
            )
        )
        assertTrue(
            player.contains(
                "iconDoor(\n                            " +
                    "Icons.Filled.SkipNext, \"Next\""
            ) || player.contains("\"Next\", Modifier")
        )
    }

    // ---- P2-7: TV skip subtitle explains OP/ED ----

    @Test
    fun tvSkipSubtitleExplainsOpEdSwitches() {
        val tv = sourceText(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "SettingsTv.kt"
        )
        assertTrue(
            tv.contains(
                "Off shows no button. The two switches " +
                    "above choose openings/endings."
            )
        )
    }

    private fun sourceText(path: String): String {
        val candidates = listOf(
            File(path),
            File("app/$path"),
            File("../$path")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("missing $path")
        return file.readText()
    }
}
