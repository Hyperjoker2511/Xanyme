package com.xanyme.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Step 4 mobile Aperture-style home (phone only):
 *  pill hero buttons, ambient artwork tint (weak matte),
 *  ranked Trending numerals. TV rows untouched. */
class Step4MobileHomeContractTest {
    private fun home(): String {
        val roots = listOf(
            File("src/main/java/com/xanyme/app/ui/screens/HomeScreen.kt"),
            File("app/src/main/java/com/xanyme/app/ui/screens/HomeScreen.kt")
        )
        return roots.first { it.exists() }.readText()
    }

    @Test
    fun phoneHeroPillsAmbientAndRankedTrending() {
        val s = home()
        assertTrue(s.contains("RoundedCornerShape(23.dp)"))
        assertTrue(s.contains("Ambient artwork tint (step 4"))
        assertTrue(s.contains("DeviceTier.weak"))
        assertTrue(
            s.contains(
                "phoneRow(\"trending\", \"Trending Now\", trending, ranked = true)"
            )
        )
        assertTrue(s.contains("ranked: Boolean = false"))
    }
}
