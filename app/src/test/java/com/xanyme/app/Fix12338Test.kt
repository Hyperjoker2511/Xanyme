package com.xanyme.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.data.StreamWalkPolicy
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Headers
import org.junit.Test
import java.io.File

/**
 * 1.23.38 crash split (Gemini VerifyError):
 * PlayerCore took 31 parameters and captured
 * hundreds of locals, so its dex method needed
 * 466+ registers and ART rejected it on play.
 * The split is Args + Controller (state/methods)
 * + PlayerUnlockEffect + PlayerContent, with
 * PlayerCore itself a thin one-argument shell.
 * Behaviour is unchanged; this contract pins the
 * shape so the union-capture cannot creep back.
 */
class Fix12338Test {

    private fun playerScreen(): String {
        val candidates = listOf(
            File("src/main/java/com/xanyme/app/ui/screens/PlayerScreen.kt"),
            File("app/src/main/java/com/xanyme/app/ui/screens/PlayerScreen.kt"),
            File("../app/src/main/java/com/xanyme/app/ui/screens/PlayerScreen.kt")
        )
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("PlayerScreen.kt not found")
    }

    @Test fun playerCoreIsOneArgumentShell() {
        val src = playerScreen()
        assertTrue(src.contains(
            "internal fun PlayerCore(args: PlayerCoreArgs)"))
        assertFalse(src.contains(
            "internal fun PlayerCore(\n    episodeLabel"))
        // All three entry doors pass one Args holder.
        assertEquals(3, Regex("PlayerCore\\(PlayerCoreArgs\\(")
            .findAll(src).count())
    }

    @Test fun argsControllerUnlockContentExist() {
        val src = playerScreen()
        assertTrue(src.contains("internal data class PlayerCoreArgs("))
        assertTrue(src.contains("internal class PlayerController("))
        assertTrue(src.contains(
            "internal fun PlayerUnlockEffect(c: PlayerController)"))
        assertTrue(src.contains(
            "internal fun PlayerContent(c: PlayerController)"))
        // Unlock effect collects its own three flows.
        val unlock = src.substringAfter(
            "internal fun PlayerUnlockEffect")
            .substringBefore("internal fun PlayerContent")
        assertTrue(unlock.contains("videoServerDoor.collectAsState()"))
        assertTrue(unlock.contains("completed.collectAsState()"))
        assertTrue(unlock.contains("pending.collectAsState()"))
        assertTrue(unlock.contains("c.switchSource("))
        assertTrue(unlock.contains("c.prepare("))
    }

    @Test fun controllerOwnsStateAndMethods() {
        val src = playerScreen()
        val controller = src.substringAfter(
            "internal class PlayerController(")
            .substringBefore("internal fun PlayerUnlockEffect")
        // State delegates + behaviour methods moved.
        assertTrue(controller.contains("var videos by"))
        assertTrue(controller.contains("var exoPlayer by"))
        assertTrue(controller.contains("fun prepare("))
        assertTrue(controller.contains("fun switchSource("))
        assertTrue(controller.contains("fun openUnlockDoor()"))
        // No composable machinery inside the holder.
        assertFalse(controller.contains("LaunchedEffect("))
        assertFalse(controller.contains("collectAsState()"))
        // Saveable external state rides holders, so
        // process-death restore is preserved.
        assertTrue(src.contains("rememberSaveable"))
        assertTrue(controller.contains("externalDecisionMadeState"))
    }

    @Test fun dedupeTwinsExactSet() {
        fun v(
            url: String = "https://cdn.example/v.m3u8",
            headers: Headers? = null,
            internalData: String = "",
            memo: JsonObject = JsonObject(emptyMap()),
            audios: List<Track> = emptyList()
        ) = Video(
            videoUrl = url, videoTitle = "720p",
            resolution = 720, headers = headers,
            audioTracks = audios,
            internalData = internalData, memo = memo,
            initialized = true
        )
        val twins = listOf(
            v(),
            v(url = "https://cdn.example/other.m3u8"),
            v(headers = Headers.headersOf(
                "Cookie", "session=abc")),
            // Codec/action fact only in internalData.
            v(internalData = "codec=h265"),
            // Codec fact only in memo.
            v(memo = JsonObject(mapOf(
                "codec" to JsonPrimitive("av1")))),
            v(audios = listOf(
                Track("https://cdn.example/hi.m4a", "hi")))
        )
        // Exact set: all six survive dedupe; an
        // exact copy of the first does not add one.
        val keys = (twins + v()).map {
            ExtensionBridge.videoDedupeKey(it)
        }.toSet()
        assertEquals(6, keys.size)
    }

    @Test fun downloadOriginNeverStrikesOrParks() {
        val p = StreamWalkPolicy
        val download = StreamWalkPolicy.RoadOrigin.DOWNLOAD
        assertFalse(p.originManual(download))
        assertFalse(p.strikeAllowed(download, false, false))
        assertFalse(p.parkDroppedAllowed(download))
        // Only actual Play/Tap park a dropped row.
        assertEquals(
            listOf(true, true, false, false, false, false),
            StreamWalkPolicy.RoadOrigin.values()
                .map { p.parkDroppedAllowed(it) }
        )
    }
}
