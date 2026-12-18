package com.xanyme.app

import com.xanyme.app.data.ExternalPlayer
import com.xanyme.app.data.VideoLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * External-player audit round (2026-12-18): per-player
 * proxy decision, strict header allowlist, HLS key/audio
 * legs for loopback preflight. Pure seams only; VLC/MX
 * device behaviour is owner phone+TV proof.
 */
class ExternalPlayerAuditContractTest {

    private fun link(
        url: String,
        headers: Map<String, String> = emptyMap()
    ) = VideoLink(url = url, quality = "1080p", headers = headers)

    @Test fun cleanHlsProxiesForVlcDirectForMx() {
        val hls = link("https://host.example/master.m3u8")
        // Clean .m3u8 must not bypass the proxy for VLC:
        // it loses the browser UA / DoH fetch direct.
        assertTrue(
            ExternalPlayer.shouldProxy(hls, "org.videolan.vlc")
        )
        assertTrue(ExternalPlayer.shouldProxy(hls, null))
        assertFalse(
            ExternalPlayer.shouldProxy(
                hls, "com.mxtech.videoplayer.ad"
            )
        )
        assertFalse(
            ExternalPlayer.shouldProxy(hls, "is.xyz.mpv")
        )
    }

    @Test fun headersOutsideAllowlistForceProxyForEveryone() {
        val hls = link(
            "https://host.example/master.m3u8",
            mapOf("Authorization" to "Bearer x")
        )
        assertTrue(
            ExternalPlayer.shouldProxy(
                hls, "com.mxtech.videoplayer.ad"
            )
        )
        val unknown = link(
            "https://host.example/ep1.mp4",
            mapOf("X-Custom-Sign" to "abc")
        )
        assertTrue(
            ExternalPlayer.shouldProxy(
                unknown, "com.mxtech.videoplayer.pro"
            )
        )
    }

    @Test fun cleanFileDirectAllowlistFileMxOnly() {
        val mp4 = link("https://host.example/ep1.mp4")
        assertFalse(
            ExternalPlayer.shouldProxy(mp4, "org.videolan.vlc")
        )
        val referer = link(
            "https://host.example/ep1.mp4",
            mapOf("Referer" to "https://host.example/")
        )
        assertTrue(
            ExternalPlayer.shouldProxy(
                referer, "org.videolan.vlc"
            )
        )
        assertFalse(
            ExternalPlayer.shouldProxy(
                referer, "dev.anilbeesetti.nextplayer"
            )
        )
    }

    @Test fun shareableHeadersAreStrictAllowlist() {
        val split = ExternalPlayer.shareableHeaders(
            mapOf(
                "user-agent" to "UA",
                "Referer" to "https://host.example/",
                "Cookie" to "session=secret",
                "X-Api-Key" to "secret",
                "Accept-Language" to "en"
            )
        )
        assertEquals(
            listOf("User-Agent", "Referer", "Accept-Language"),
            split.kept.map { it.first }
        )
        assertTrue(split.droppedSensitive)
        assertTrue(
            ExternalPlayer.hasHeadersOutsideAllowlist(
                mapOf("Cookie" to "x")
            )
        )
        assertFalse(
            ExternalPlayer.hasHeadersOutsideAllowlist(
                mapOf("Origin" to "https://host.example")
            )
        )
    }

    @Test fun hlsKeyAudioMapLegsResolve() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="EN",URI="audio/en.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="s",NAME="EN",URI="subs/en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=1000,AUDIO="a"
            v/index.m3u8
        """.trimIndent()
        assertEquals(
            "https://host.example/hls/audio/en.m3u8",
            ExternalPlayer.hlsAudioRenditionUrl(
                master, "https://host.example/hls/master.m3u8"
            )
        )
        val media = """
            #EXTM3U
            #EXT-X-MAP:URI="init.mp4"
            #EXT-X-KEY:METHOD=AES-128,URI="keys/k1.bin"
            #EXTINF:6,
            seg1.m4s
        """.trimIndent()
        assertEquals(
            "https://host.example/hls/keys/k1.bin",
            ExternalPlayer.hlsKeyUrl(
                media, "https://host.example/hls/media.m3u8"
            )
        )
        assertEquals(
            "https://host.example/hls/init.mp4",
            ExternalPlayer.hlsMapUrl(
                media, "https://host.example/hls/media.m3u8"
            )
        )
        assertNull(
            ExternalPlayer.hlsKeyUrl(
                "#EXTM3U\n#EXT-X-KEY:METHOD=NONE\nseg.ts\n",
                "https://host.example/hls/media.m3u8"
            )
        )
    }
}
