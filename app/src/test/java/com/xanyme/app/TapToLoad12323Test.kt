package com.xanyme.app

import com.xanyme.app.ui.screens.plainServerFailureReason
import eu.kanade.tachiyomi.network.normalizeUrlForHttp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TapToLoad12323Test {
    @Test fun verdictStatusBeforeLinkWords() {
        assertEquals(
            "Server blocked us",
            plainServerFailureReason("HTTP 403 parse link header")
        )
        assertEquals(
            "Server asked us to wait",
            plainServerFailureReason("429 extractor null")
        )
        assertEquals(
            "Server has no episode",
            plainServerFailureReason("gave no playable link")
        )
        assertEquals(
            "Tap to load",
            plainServerFailureReason("lazy pending")
        )
    }

    @Test fun escapedLinksRepairCleanSignedUntouched() {
        assertEquals(
            "https://cdn.example.com/v.m3u8?a=1&b=2",
            normalizeUrlForHttp(
                "https://cdn.example.com/v.m3u8?a=1\\u0026b=2"
            )
        )
        assertEquals(
            "https://cdn.example.com/v.m3u8?a=1&b=2",
            normalizeUrlForHttp(
                "https://cdn.example.com/v.m3u8?a=1&#x26;b=2"
            )
        )
        val clean = "https://cdn.example.com/v.m3u8?t=a%26b"
        assertEquals(clean, normalizeUrlForHttp(clean))
    }

    @Test fun detailsFillAndAtomicVolumePins() {
        fun src(path: String): String {
            val f = File(path)
            return if (f.exists()) f.readText()
            else File(path.removePrefix("app/")).readText()
        }
        val bridge = src(
            "app/src/main/java/com/xanyme/app/data/ExtensionBridge.kt"
        )
        assertTrue(bridge.contains("DetailsScheduler("))
        assertTrue(bridge.contains("detailsOnly = true"))
        assertTrue(bridge.contains("val parallelCap = if (manual"))
        val panels = src(
            "app/src/main/java/com/xanyme/app/ui/screens/PlayerPanels.kt"
        )
        assertTrue(panels.contains("onVolumePercent(picked)"))
        assertTrue(panels.contains("\"Tap to load\""))
        val screen = src(
            "app/src/main/java/com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        assertTrue(screen.contains("STREAM_MUSIC"))
        assertTrue(screen.contains("exoPlayer.volume = 1f"))
    }
}
