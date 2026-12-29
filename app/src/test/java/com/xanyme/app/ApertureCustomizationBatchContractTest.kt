package com.xanyme.app

import com.xanyme.app.ui.theme.AppearanceStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Aperture batch D: customization gaps. */
class ApertureCustomizationBatchContractTest {

    @Test
    fun controlsSizeDefaultsProtectShippedPlayer() {
        // Unset = Normal on both faces (current UI
        // protected); manual Small/Zoomed scale chrome.
        assertEquals(
            AppearanceStore.CONTROLS_NORMAL,
            AppearanceStore.effectiveControlsSize(isTv = true)
        )
        assertEquals(1f, AppearanceStore.controlsScale(true), 0.001f)
        assertEquals(
            listOf("Small", "Normal", "Zoomed"),
            AppearanceStore.CONTROLS_SIZE_LABELS
        )
        assertEquals(
            listOf("Selected only", "Always"),
            AppearanceStore.NAV_LABEL_MODE_LABELS
        )
    }

    @Test
    fun rowsExistBothFacesAndWireThrough() {
        val phone = File(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "SettingsScreen.kt"
        ).readText()
        assertTrue(phone.contains("Hero auto-advance"))
        assertTrue(phone.contains("Navigation labels"))
        assertTrue(phone.contains("Player controls size"))
        val tv = File(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "SettingsTv.kt"
        ).readText()
        assertTrue(tv.contains("Hero auto-advance"))
        assertTrue(tv.contains("Player controls size"))
        val home = File(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "HomeScreen.kt"
        ).readText()
        assertTrue(home.contains("AppearanceStore.heroAutoAdvance"))
        val main = File(
            "src/main/java/com/xanyme/app/MainActivity.kt"
        ).readText()
        assertTrue(main.contains("NAV_LABEL_ALWAYS"))
    }
}
