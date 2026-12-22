package com.xanyme.app

import com.xanyme.app.data.ExternalPlayer
import com.xanyme.app.data.ExternalStreamProxy
import com.xanyme.app.data.VideoLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Rows 191-193: external-player black cone (query HLS + headers
 *  VLC ignores), TV handler resolution, source pick during
 *  loading. Pure seams only; the proxy fetch, chooser and
 *  D-pad paths are owner phone+box proof. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class Row191ContractTest {

    private fun link(
        url: String,
        headers: Map<String, String> = emptyMap()
    ) = VideoLink(url = url, quality = "1080p", headers = headers)

    @Test fun queryHlsTypesAsPlaylistNotVideo() {
        // The MKissa/ReANIME shape: .m3u8 only in the query.
        // Lowercase: intent-filter MIME matching is
        // case-sensitive on the TV box.
        assertEquals(
            "application/x-mpegurl",
            ExternalPlayer.mimeForStream(
                "https://host.example/watch/abc?t.m3u8"
            )
        )
        assertEquals(
            "video/mp4",
            ExternalPlayer.mimeForStream(
                "https://host.example/ep1.mp4?token=1"
            )
        )
    }

    @Test fun proxyOnlyWhenDirectWouldLoseSomething() {
        // Clean direct file/playlist, no headers: direct.
        assertFalse(
            ExternalStreamProxy.needsProxy(
                link("https://host.example/ep1.mp4")
            )
        )
        assertFalse(
            ExternalStreamProxy.needsProxy(
                link("https://host.example/master.m3u8")
            )
        )
        // Any header (Referer/UA/credential): VLC ignores
        // the MX headers extra, so the proxy must apply it.
        assertTrue(
            ExternalStreamProxy.needsProxy(
                link(
                    "https://host.example/ep1.mp4",
                    mapOf("Referer" to "https://host.example/")
                )
            )
        )
        assertTrue(
            ExternalStreamProxy.needsProxy(
                link(
                    "https://host.example/master.m3u8",
                    mapOf("Authorization" to "Bearer x")
                )
            )
        )
        // Format hidden in the query / extension-less path.
        assertTrue(
            ExternalStreamProxy.needsProxy(
                link("https://host.example/watch/abc?t.m3u8")
            )
        )
        assertTrue(
            ExternalStreamProxy.needsProxy(
                link("https://host.example/stream/abc123")
            )
        )
    }

    @Test fun playlistRewriteRoutesEverythingThroughProxy() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,URI="audio/en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=1000
            720/index.m3u8?tok=1
            #EXT-X-KEY:METHOD=AES-128,URI="https://keys.example/k.bin"
            seg1.ts
        """.trimIndent()
        val out = ExternalStreamProxy.rewritePlaylist(
            master, "https://host.example/hls/master.m3u8"
        ) { "http://127.0.0.1:9/p/t/stream.m3u8?u=$it" }
        assertTrue(
            out.contains(
                "URI=\"http://127.0.0.1:9/p/t/stream.m3u8" +
                    "?u=https://host.example/hls/audio/en.m3u8\""
            )
        )
        assertTrue(
            out.contains(
                "?u=https://host.example/hls/720/index.m3u8?tok=1"
            )
        )
        assertTrue(out.contains("?u=https://keys.example/k.bin"))
        assertTrue(
            out.contains("?u=https://host.example/hls/seg1.ts")
        )
        assertTrue(out.startsWith("#EXTM3U"))
    }

    @Test fun proxyTargetRoundTripAndFileName() {
        val url = "https://host.example/watch/abc?t.m3u8&x=1"
        assertEquals(
            url,
            ExternalStreamProxy.decodeTarget(
                ExternalStreamProxy.encodeTarget(url)
            )
        )
        assertEquals(
            "stream.m3u8",
            ExternalStreamProxy.proxyFileName(url)
        )
        assertEquals(
            "stream.mp4",
            ExternalStreamProxy.proxyFileName(
                "https://host.example/stream/abc123"
            )
        )
        assertTrue(ExternalStreamProxy.isPlaylistUrl(url))
        assertFalse(
            ExternalStreamProxy.isPlaylistUrl(
                "https://host.example/ep1.mp4"
            )
        )
    }
}
