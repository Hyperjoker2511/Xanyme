package com.xanyme.app

import com.xanyme.app.data.ExtensionBridge
import com.xanyme.app.ui.screens.ServerLinkQuality
import com.xanyme.app.ui.screens.ServerVariantQuality
import com.xanyme.app.ui.screens.planServerQualities
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Fix12331Test {
    @Test fun statedHeightDimensionBare() {
        assertEquals(720, ExtensionBridge.statedHeightFromTitle("Zoro 1280x720"))
        assertEquals(720, ExtensionBridge.statedHeightFromTitle("Zoro 720"))
        assertEquals(1080, ExtensionBridge.statedHeightFromTitle("Zoro 1080p"))
    }
    @Test fun titleVariantKept() {
        val rows = planServerQualities(
            listOf(ServerLinkQuality(1080, 0, true)),
            listOf(ServerVariantQuality(0, false, false, slotId = "s", title = "720"))
        )
        assertTrue(rows.any { it.label == "720" })
    }
    @Test fun wiring() {
        val bridge = File("app/src/main/java/com/xanyme/app/data/ExtensionBridge.kt").readText()
        val panels = File("app/src/main/java/com/xanyme/app/ui/screens/PlayerPanels.kt").readText()
        assertTrue(bridge.contains("Details-only = list like other apps"))
        assertTrue(bridge.contains("expandAutoRenditions("))
        assertTrue(bridge.contains("getVideoUrl(video)"))
        assertTrue(bridge.contains("val parallelCap = if (manual"))
        assertTrue(panels.contains("Mobile C anime cards"))
        assertTrue(panels.contains("TV Option A right panel"))
    }
}
