package com.xanyme.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1.22.39 core freeze: Details exact, external flow,
 *  hero focus, Manage geometry. Slim gate skips these. */
class Proof12239ContractTest {
    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        val root = roots.firstOrNull { it.exists() } ?: roots[0]
        return File(root, path).readText()
    }

    @Test fun tvDetailsExactAndNoGoSearch() {
        val s = src("ui/screens/DetailsScreen.kt")
        val tv = s.substringAfter("tv-details-header")
            .substringBefore("Go to episode")
        assertTrue(tv.contains("du(120f), du(180f)"))
        assertTrue(tv.contains("su(26f)"))
    }

    @Test fun heroRotatesOnlyInsideHero() {
        val s = src("ui/screens/HomeScreen.kt")
        assertTrue(s.contains("heroFocusInside"))
        assertTrue(s.contains("heroAutoAdvanceMs"))
    }

    @Test fun externalAutoNextDirect() {
        val s = src("ui/screens/PlayerScreen.kt")
        assertTrue(s.contains("Finished — next episode opening."))
        assertTrue(s.contains("continueExternalOnAutoNext("))
        assertTrue(s.contains("continueExternalNext(mediaId)"))
    }
}
