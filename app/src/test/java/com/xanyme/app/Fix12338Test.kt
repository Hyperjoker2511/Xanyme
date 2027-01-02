package com.xanyme.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
}
