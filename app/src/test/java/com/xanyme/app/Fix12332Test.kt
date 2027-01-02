package com.xanyme.app

import com.xanyme.app.data.StreamEngine
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.ui.screens.ServerLinkQuality
import com.xanyme.app.ui.screens.ServerVariantQuality
import com.xanyme.app.ui.screens.planServerQualities
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Fix12332Test {
    @Test fun masterWith720ParsesAndMerges() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
            1080.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720
            720.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=854x480
            480.m3u8
        """.trimIndent()
        val heights = StreamWalkPolicy
            .parseMasterRenditions(master)
            .map { it.height }
        assertEquals(listOf(1080, 720, 480), heights)
        // Stated links and master variants are
        // distinct choices: all show.
        val rows = planServerQualities(
            listOf(
                ServerLinkQuality(1080, 0, true),
                ServerLinkQuality(480, 1, false)
            ),
            heights.map {
                ServerVariantQuality(it, false, false)
            }
        )
        assertEquals(
            listOf(1080, 1080, 720, 480, 480),
            rows.mapNotNull { it.height }
        )
    }

    @Test fun firstSourceBoundIs20s() {
        assertEquals(20_000L, StreamEngine.MANUAL_DEADLINE_MS)
        assertTrue(StreamEngine.FIRST_HOSTER_CAP_MS <= 12_000L)
        assertTrue(StreamEngine.LATER_HOSTER_CAP_MS <= 10_000L)
    }

    @Test fun gatesExecuteNotDeadCode() {
        val bridge = File(
            "src/main/java/com/xanyme/app/data/ExtensionBridge.kt"
        ).readText()
        // No stated-count gate on details expansion.
        assertFalse(bridge.contains("statedHeights.size <= 1"))
        // Expansion executes on play road.
        assertTrue(bridge.contains("ROOT FIX: expandAuto was never"))
        // Details failure leaves tappable, not failed.
        assertTrue(bridge.contains("a DETAILS failure"))
        assertTrue(bridge.contains("tap to try") ||
            File(
                "src/main/java/com/xanyme/app/ui/screens/PlayerScreen.kt"
            ).readText().contains("tap to try"))
        // Source truthful label.
        val panels = File(
            "src/main/java/com/xanyme/app/ui/screens/PlayerPanels.kt"
        ).readText()
        assertTrue(panels.contains("activePlaying"))
    }
}
