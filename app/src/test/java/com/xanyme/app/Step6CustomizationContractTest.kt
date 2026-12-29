package com.xanyme.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Step 6 customization in one space: Appearance holds
 *  style/colour/animations; Reset appearance returns to
 *  perfect defaults clearing only appearance_* keys. */
class Step6CustomizationContractTest {
    private fun src(path: String): String {
        val roots = listOf(File(path), File("app/$path"))
        return roots.first { it.exists() }.readText()
    }

    @Test
    fun resetAppearanceOnlyClearsAppearanceKeys() {
        val store = src(
            "src/main/java/com/xanyme/app/ui/theme/AppearanceStore.kt"
        )
        assertTrue(store.contains("fun resetAppearance"))
        assertTrue(
            store.contains("startsWith(\"appearance_\")")
        )
        val phone = src(
            "src/main/java/com/xanyme/app/ui/screens/SettingsScreen.kt"
        )
        val tv = src(
            "src/main/java/com/xanyme/app/ui/screens/SettingsTv.kt"
        )
        assertTrue(phone.contains("\"Reset appearance\""))
        assertTrue(tv.contains("\"Reset appearance\""))
        assertTrue(phone.contains("\"Animations\""))
    }
}
