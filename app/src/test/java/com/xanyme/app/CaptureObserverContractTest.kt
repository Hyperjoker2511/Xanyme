package com.xanyme.app

import com.xanyme.app.data.LearnedCapture
import com.xanyme.app.data.LearnedCaptureKind
import com.xanyme.app.data.classifyCapturedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.22.60 capture-zero contract (owner 1.22.59
 *  Anistream proof: video playing, pills empty,
 *  "Nothing requested yet"). Root cause: the
 *  intercept read view.url off the UI thread and
 *  threw before recording. These tests pin the
 *  evidence separation: observer never fires vs
 *  recording fails vs unrecognised. */
class CaptureObserverContractTest {

    @Test
    fun entryWithoutRecordNamesRecordingFailure() {
        val id = 910001L
        LearnedCapture.clear(id)
        assertTrue(
            LearnedCapture.summaryFor(id)
                .contains("observer has seen no")
        )
        LearnedCapture.noteInterceptEntry(id, "MAIN")
        LearnedCapture.noteInterceptError(
            id, "MAIN",
            IllegalStateException("wrong thread")
        )
        val summary = LearnedCapture.summaryFor(id)
        assertTrue(summary.contains("Observer saw 1"))
        assertTrue(
            summary.contains("recording failed")
        )
        val report = LearnedCapture.reportFor(id)
        assertTrue(report.contains("entry=1"))
        assertTrue(report.contains("entryMain=1"))
        assertTrue(report.contains("recorded=0"))
        assertTrue(
            report.contains(
                "MAIN:IllegalStateException=1"
            )
        )
        LearnedCapture.clear(id)
    }

    @Test
    fun recordCountsOtherAndShapes() {
        val id = 910002L
        LearnedCapture.clear(id)
        LearnedCapture.noteInterceptEntry(id, "MAIN")
        LearnedCapture.record(
            id, "GET",
            "https://anistream.one/assets/app.js"
        )
        LearnedCapture.noteInterceptEntry(id, "MAIN")
        LearnedCapture.record(
            id, "GET",
            "https://anistream.one/api/episode/" +
                "servers?id=1&server=yuki"
        )
        LearnedCapture.noteInterceptEntry(id, "SW")
        LearnedCapture.record(
            id, "GET",
            "https://cdn.example.net/master.m3u8",
            origin = "SW"
        )
        val counts = LearnedCapture.countersFor(id)
        assertEquals(3, counts["entry"])
        assertEquals(3, counts["total"])
        assertEquals(1, counts["kind:OTHER"])
        assertEquals(1, counts["kind:API_GET"])
        assertEquals(1, counts["kind:MEDIA"])
        assertEquals(1, counts["road:SW"])
        assertTrue(
            LearnedCapture.serverNamesFor(id)
                .contains("Yuki")
        )
        assertTrue(
            LearnedCapture.hasShape(
                id, LearnedCaptureKind.MEDIA
            )
        )
        LearnedCapture.clear(id)
    }

    @Test
    fun domEvidenceLightsShapesHostOnly() {
        val id = 910003L
        LearnedCapture.clear(id)
        LearnedCapture.recordDomEvidence(
            id,
            mediaHost = "cdn.example.net",
            embedHosts = listOf(
                "embed.example.net",
                "127.0.0.1"
            ),
            trackCount = 2
        )
        assertTrue(
            LearnedCapture.hasShape(
                id, LearnedCaptureKind.MEDIA
            )
        )
        assertTrue(
            LearnedCapture.hasShape(
                id, LearnedCaptureKind.EMBED
            )
        )
        val counts = LearnedCapture.countersFor(id)
        assertEquals(1, counts["dom:media"])
        assertEquals(1, counts["dom:embed"])
        assertEquals(1, counts["dom:tracks"])
        LearnedCapture.clear(id)
    }

    @Test
    fun classifierStaticAjaxCaptionRoads() {
        // Static bundle under /api/ is OTHER.
        assertEquals(
            LearnedCaptureKind.OTHER,
            classifyCapturedRequest(
                "GET",
                "https://site.example.net/api/app.js"
            )
        )
        assertEquals(
            LearnedCaptureKind.API_GET,
            classifyCapturedRequest(
                "GET",
                "https://site.example.net/ajax/" +
                    "episode/servers/1"
            )
        )
        assertEquals(
            LearnedCaptureKind.SUBTITLE,
            classifyCapturedRequest(
                "GET",
                "https://cdn.example.net/caption/en"
            )
        )
        // POST stays honestly unobservable.
        assertEquals(
            LearnedCaptureKind.POST_UNOBSERVABLE,
            classifyCapturedRequest(
                "POST",
                "https://site.example.net/api/play"
            )
        )
    }
}
