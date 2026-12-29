package com.xanyme.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Step 5: TV no UI change, latest toolchain stays.
 *  Pins the TV rail/focus-law seams and the tested
 *  latest set so a later step cannot quietly move TV. */
class Step5TvUnchangedContractTest {
    private fun src(path: String): String {
        val roots = listOf(File(path), File("app/$path"))
        return roots.first { it.exists() }.readText()
    }

    @Test
    fun tvRailAndFocusLawSeamsPresent() {
        val shell = src(
            "src/main/java/com/xanyme/app/ui/tv/TvShell.kt"
        )
        val logic = src(
            "src/main/java/com/xanyme/app/ui/tv/TvNavLogic.kt"
        )
        assertTrue(shell.contains("TvRail("))
        assertTrue(logic.contains("enum class TvRailKey"))
        assertTrue(logic.contains("TvRailAction.FocusRail"))
    }

    @Test
    fun latestTestedToolchainPinned() {
        // CI runs from app/; local may run from root.
        val gradles = listOf(
            File("build.gradle.kts"),
            File("app/build.gradle.kts"),
            File("../build.gradle.kts")
        ).filter { it.exists() }
            .joinToString("\n") { it.readText() }
        assertTrue(gradles.contains("2.5.0"))
        assertTrue(gradles.contains("compose-bom:2026.12.00"))
    }
}
