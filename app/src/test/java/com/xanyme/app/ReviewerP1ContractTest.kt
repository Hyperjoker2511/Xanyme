package com.xanyme.app

import com.xanyme.app.data.ExternalStreamProxy
import com.xanyme.app.ui.screens.maskRepoUrlForDisplay
import com.xanyme.app.ui.screens.tvSynopsisChunks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reviewer P1/P2 (1.22.26): proxy SSRF/credential guard,
 *  format sniffing, variant naming, repo-link masking,
 *  synopsis chunking. Pure seams only; the fetch, chooser
 *  and D-pad paths are owner phone+box proof. */
class ReviewerP1ContractTest {

    @Test fun privateTargetsBlockedUnlessOriginalHost() {
        val original = "cdn.example"
        assertTrue(
            ExternalStreamProxy.isBlockedTarget(
                "http://127.0.0.1:8080/admin", original
            )
        )
        assertTrue(
            ExternalStreamProxy.isBlockedTarget(
                "http://192.168.1.1/router", original
            )
        )
        assertTrue(
            ExternalStreamProxy.isBlockedTarget(
                "http://localhost/x", original
            )
        )
        assertTrue(
            ExternalStreamProxy.isBlockedTarget(
                "http://intranet/x", original
            )
        )
        assertFalse(
            ExternalStreamProxy.isBlockedTarget(
                "https://cdn.example/seg1.ts", original
            )
        )
        // The original link's own host stays reachable
        // even on the LAN — the viewer pointed there.
        assertFalse(
            ExternalStreamProxy.isBlockedTarget(
                "http://192.168.1.5:8096/stream",
                "192.168.1.5"
            )
        )
    }

    @Test fun credentialsOnlyToTrustedHosts() {
        val headers = mapOf(
            "Authorization" to "Bearer secret",
            "Cookie" to "session=abc",
            "Referer" to "https://host.example/",
            "User-Agent" to "Xanyme"
        )
        val wider = ExternalStreamProxy.headersForHost(
            headers, "segments.example", setOf("cdn.example")
        ).map { it.first }
        assertEquals(listOf("Referer", "User-Agent"), wider)
        val trusted = ExternalStreamProxy.headersForHost(
            headers, "cdn.example", setOf("cdn.example")
        ).map { it.first }
        assertEquals(
            listOf(
                "Authorization", "Cookie",
                "Referer", "User-Agent"
            ),
            trusted
        )
    }

    @Test fun sniffDecidesNotUrlShape() {
        assertEquals(
            ExternalStreamProxy.SniffKind.HLS,
            ExternalStreamProxy.sniffKind(
                "image/jpeg",
                "#EXTM3U\n#EXT-X-VERSION:3".toByteArray()
            )
        )
        assertEquals(
            ExternalStreamProxy.SniffKind.DASH,
            ExternalStreamProxy.sniffKind(
                "video/mp4",
                "<?xml version=\"1.0\"?><MPD></MPD>"
                    .toByteArray()
            )
        )
        assertEquals(
            ExternalStreamProxy.SniffKind.DASH,
            ExternalStreamProxy.sniffKind(
                "application/dash+xml", ByteArray(0)
            )
        )
        assertEquals(
            ExternalStreamProxy.SniffKind.HLS,
            ExternalStreamProxy.sniffKind(
                "application/vnd.apple.mpegurl", ByteArray(0)
            )
        )
        assertEquals(
            ExternalStreamProxy.SniffKind.OTHER,
            ExternalStreamProxy.sniffKind(
                "video/mp4",
                byteArrayOf(0, 0, 0, 24) +
                    "ftypisom".toByteArray()
            )
        )
    }

    @Test fun extensionLessVariantNamedPlaylist() {
        assertEquals(
            "stream.m3u8",
            ExternalStreamProxy.proxyVariantFileName(
                "https://cdn.example/hls/720p"
            )
        )
        assertEquals(
            "stream.m3u8",
            ExternalStreamProxy.proxyVariantFileName(
                "https://cdn.example/watch?t.m3u8"
            )
        )
        assertEquals(
            "stream.ts",
            ExternalStreamProxy.proxyVariantFileName(
                "https://cdn.example/seg1.ts"
            )
        )
    }

    @Test fun repoLinkTokenMaskedForDisplay() {
        assertEquals(
            "https://host.example/repo/index.min.json?…hidden",
            maskRepoUrlForDisplay(
                "https://user:pass@host.example/repo/" +
                    "index.min.json?token=abc#frag"
            )
        )
        assertEquals(
            "https://host.example/index.min.json",
            maskRepoUrlForDisplay(
                "https://host.example/index.min.json"
            )
        )
    }

    @Test fun synopsisChunksParagraphsAndHardSplit() {
        assertEquals(
            listOf("Para one.", "Para two."),
            tvSynopsisChunks("Para one.\n\nPara two.")
        )
        val longToken = tvSynopsisChunks("x".repeat(1000))
        assertTrue(longToken.all { it.length <= 340 })
        assertEquals(1000, longToken.sumOf { it.length })
    }
}
