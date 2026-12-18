package com.xanyme.app

import com.xanyme.app.data.ExternalPlayer
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.nearestVariantHeight
import com.xanyme.app.ui.screens.variantLabel
import com.xanyme.app.ui.theme.AppearanceStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fix slice B (2026-12-18): Quality variants inside one
 * server link, external-player memory/labels, app size.
 * Pure seams only; Media3 track pinning, the picker,
 * VLC bounce and density override are owner phone+box
 * proof.
 */
class SliceBPlayerContractTest {

    @Test fun variantLabelNamesHeightOrBitrate() {
        assertEquals("1080p", variantLabel(1080, 5_000_000))
        assertEquals("720p", variantLabel(720, 0))
        assertEquals("2.5 Mbps", variantLabel(0, 2_500_000))
        assertEquals("Quality", variantLabel(0, 0))
    }

    @Test fun rememberedHeightLandsNearestNeverUp() {
        val heights = listOf(1080, 720, 480)
        assertEquals(720, nearestVariantHeight(heights, 720))
        // Data-saving pick never jumps up a rung.
        assertEquals(480, nearestVariantHeight(heights, 540))
        assertEquals(1080, nearestVariantHeight(heights, 2160))
        // Below everything: the lowest there is.
        assertEquals(480, nearestVariantHeight(heights, 360))
        assertNull(nearestVariantHeight(emptyList(), 720))
        assertNull(nearestVariantHeight(heights, 0))
        assertNull(nearestVariantHeight(listOf(0, 0), 720))
    }

    @Test fun bestVariantIsHighestBandwidthResolved() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
            hi/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720
            mid/index.m3u8
        """.trimIndent()
        assertEquals(
            "https://cdn.example/show/hi/index.m3u8",
            ExternalPlayer.bestHlsVariantUrl(
                master, "https://cdn.example/show/master.m3u8"
            )
        )
        // Media playlist: no variants.
        assertNull(
            ExternalPlayer.bestHlsVariantUrl(
                "#EXTM3U\n#EXTINF:6,\nseg1.ts\n",
                "https://cdn.example/show/media.m3u8"
            )
        )
    }

    @Test fun firstSegmentResolvesAndMapIsFallback() {
        val media = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.0,
            seg-001.ts
            #EXTINF:6.0,
            seg-002.ts
        """.trimIndent()
        assertEquals(
            "https://cdn.example/show/seg-001.ts",
            ExternalPlayer.firstHlsSegmentUrl(
                media, "https://cdn.example/show/media.m3u8"
            )
        )
        val mapOnly = """
            #EXTM3U
            #EXT-X-MAP:URI="init.mp4"
        """.trimIndent()
        assertEquals(
            "https://cdn.example/show/init.mp4",
            ExternalPlayer.firstHlsSegmentUrl(
                mapOnly, "https://cdn.example/show/media.m3u8"
            )
        )
        assertNull(
            ExternalPlayer.firstHlsSegmentUrl(
                "#EXTM3U\n", "https://cdn.example/show/media.m3u8"
            )
        )
    }

    @Test fun playerModeLabelsAreTheThreeOwnerOptions() {
        assertEquals(
            "Our player",
            ExternalPlayer.label(ExternalPlayer.MODE_INTERNAL)
        )
        assertEquals(
            "External player",
            ExternalPlayer.label(ExternalPlayer.MODE_EXTERNAL)
        )
        assertEquals(
            "Ask every time",
            ExternalPlayer.label(ExternalPlayer.MODE_ASK)
        )
    }

    @Test fun hlsDetectionReadsPathAndQuery() {
        fun link(url: String) =
            VideoLink(url = url, quality = "HD")
        assertTrue(
            ExternalPlayer.isHlsStream(
                link("https://host.example/master.m3u8")
            )
        )
        assertTrue(
            ExternalPlayer.isHlsStream(
                link("https://host.example/watch/abc?t.m3u8")
            )
        )
        assertFalse(
            ExternalPlayer.isHlsStream(
                link("https://host.example/ep1.mp4")
            )
        )
    }

    @Test fun appSizeOptionsDefaultNormal() {
        assertEquals(
            listOf(90, 100, 115, 130),
            AppearanceStore.APP_SIZE_OPTIONS
        )
        assertEquals("Smaller", AppearanceStore.appSizeLabel(90))
        assertEquals("Normal", AppearanceStore.appSizeLabel(100))
        assertEquals("Large", AppearanceStore.appSizeLabel(115))
        assertEquals(
            "Extra large", AppearanceStore.appSizeLabel(130)
        )
    }
}
