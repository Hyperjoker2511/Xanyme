package com.xanyme.app

import com.xanyme.app.data.ExternalStreamProxy
import com.xanyme.app.data.TrackRecovery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.22.38: universal audio (extension-less variants,
 *  verified embedded-only master), external rendition
 *  defaults. Slim gate does not run these. */
class Proof12238ContractTest {

    @Test fun extensionlessVariantDerivesMasterCandidates() {
        val c = TrackRecovery.masterCandidates(
            "https://cdn.example.com/hls/ep1/720p/stream?token=x"
        )
        assertTrue(c.size in 2..4)
        assertTrue(c.any { it.contains("master.m3u8") })
    }

    @Test fun verifiedMasterNoRenditionsIsHonestEmbedded() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=3500000
            720p/index.m3u8
        """.trimIndent()
        val r = TrackRecovery.parseVerifiedMaster(
            text,
            "https://cdn.example.com/hls/ep1/master.m3u8",
            "https://cdn.example.com/hls/ep1/720p/index.m3u8"
        )
        assertNotNull(r)
        assertTrue(r!!.audio.isEmpty())
        assertTrue(r.result.contains("embedded audio only"))
    }

    @Test fun sameDirectoryQualityVerifiesSignedVariant() {
        val text = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Hindi",LANGUAGE="hi",URI="audio/hi.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=3500000,AUDIO="a"
            720p/index.m3u8
        """.trimIndent()
        val r = TrackRecovery.parseVerifiedMaster(
            text,
            "https://cdn.example.com/hls/ep1/master.m3u8",
            "https://cdn.example.com/hls/ep1/720p/signed-abc"
        )
        assertNotNull(r)
        assertEquals(1, r!!.audio.size)
    }

    @Test fun otherEpisodeMasterStillRejected() {
        val text = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Hindi",URI="audio/hi.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=1,AUDIO="a"
            720p/index.m3u8
        """.trimIndent()
        assertNull(
            TrackRecovery.parseVerifiedMaster(
                text,
                "https://cdn.example.com/hls/ep2/master.m3u8",
                "https://cdn.example.com/hls/ep1/720p/index.m3u8"
            )
        )
    }

    @Test fun nonDefaultRenditionStaysAutoselect() {
        // Current behaviour (reviewer P0, 1.22.40):
        // AUTOSELECT=NO hid non-default renditions in
        // VLC; DEFAULT alone names the chosen one.
        val line = ExternalStreamProxy.mediaLine(
            "AUDIO", "g", "Hindi", false, "https://x/a.m3u8"
        )
        assertTrue(line.contains("DEFAULT=NO,AUTOSELECT=YES"))
        assertTrue(line.contains("LANGUAGE=\"hi\""))
    }
}
