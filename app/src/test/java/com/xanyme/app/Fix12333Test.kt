package com.xanyme.app

import com.xanyme.app.data.StreamTyping
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.ui.screens.playingIdentityLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Fix12333Test {
    @Test fun masterKeepsSameHeightAndFactless() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=8000000,RESOLUTION=1920X1080,CODECS="avc1"
            v1080a.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=4000000,RESOLUTION=1920x1080,CODECS="hev1"
            v1080b.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280X720
            v720.m3u8
            #EXT-X-STREAM-INF:CODECS="avc1"
            mystery.m3u8
        """.trimIndent()
        val rows = StreamWalkPolicy.parseMasterRenditions(text)
        assertEquals(4, rows.size)
        assertEquals(2, rows.count { it.height == 1080 })
        assertTrue(rows.any { it.height == 720 })
        assertTrue(rows.any { it.height == 0 && it.label == "Quality" })
    }

    @Test fun percentEncodedTyping() {
        assertTrue(StreamTyping.explicitMime("https://cdn/x/pl%2Em3u8") != null)
        assertTrue(
            StreamTyping.explicitMime(
                "https://cdn/x/play?type=application%2Fx-mpegurl"
            ) != null
        )
    }

    @Test fun identityNeverBlank() {
        val line = playingIdentityLine(null, null, null, null)
        assertTrue(line.contains("Type not stated"))
        assertTrue(line.contains("Audio not stated"))
        assertTrue(line.contains("Quality not stated"))
        assertTrue(
            playingIdentityLine("Dub", "Hindi", "English", null, 720)
                .contains("Auto (playing 720p)")
        )
    }
}
