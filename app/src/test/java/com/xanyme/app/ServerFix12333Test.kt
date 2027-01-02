package com.xanyme.app

import com.xanyme.app.data.Diagnostics
import com.xanyme.app.data.healthOutcomeRecordable
import com.xanyme.app.data.listingParksFailed
import com.xanyme.app.data.sanitiseStreamHeaders
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.23.33 fresh-eyes server fixes: structured
 *  401/403 recovery gate, per-link same-link retry
 *  budget, header sanitise at prepare, health
 *  strike only from manual/tap roads, and
 *  timeout / stated-ERROR listing rows staying
 *  tappable pending instead of FAILED-sticky. */
class ServerFix12333Test {

    @Test fun authGateUsesStructuredCodeFirst() {
        // Media3 code with no "HTTP 403" words in
        // the chain still opens recovery.
        assertTrue(
            Diagnostics.isHttpAuthFailure(
                403, "InvalidResponseCodeException"
            )
        )
        assertTrue(
            Diagnostics.isHttpAuthFailure(401, "")
        )
        // Text fallback still works with no code.
        assertTrue(
            Diagnostics.isHttpAuthFailure(
                null, "HTTP error 403"
            )
        )
        // A structured non-auth code never opens
        // it by itself, and bare numbers in text
        // are not auth evidence.
        assertFalse(
            Diagnostics.isHttpAuthFailure(
                404, "episode 403 bytes 4010"
            )
        )
        assertFalse(
            Diagnostics.isHttpAuthFailure(429, "")
        )
        assertFalse(
            Diagnostics.isHttpAuthFailure(null, "")
        )
    }

    @Test fun headerSanitiseStripsMergesAndDropsInvalid() {
        val out = sanitiseStreamHeaders(
            linkedMapOf(
                "Host" to "wrong.example.com",
                "Range" to "bytes=0-99",
                "Content-Length" to "123",
                "Connection" to "keep-alive",
                "Accept-Encoding" to "gzip",
                "Referer" to "https://embed.example.com/",
                "Cookie" to "a=1; b=2",
                "cookie" to "b=2; c=3",
                "User-Agent" to "UA",
                "user-agent" to "UA2",
                "Bad Name" to "x",
                "" to "x",
                "X-Empty" to "  ",
                "X-Crlf" to "a\r\nInjected: 1"
            )
        )
        assertEquals(
            linkedMapOf(
                "Referer" to "https://embed.example.com/",
                "Cookie" to "a=1; b=2; c=3",
                "User-Agent" to "UA2"
            ),
            out
        )
        // Clean headers ride byte-exact, order kept.
        assertEquals(
            linkedMapOf(
                "Origin" to "https://o.example.com",
                "Authorization" to "Bearer t"
            ),
            sanitiseStreamHeaders(
                linkedMapOf(
                    "Origin" to "https://o.example.com",
                    "Authorization" to "Bearer t"
                )
            )
        )
    }

    @Test fun healthStrikeOnlyFromManualTapRoads() {
        fun recordable(
            playable: Boolean,
            manual: Boolean,
            detailsOnly: Boolean = false,
            rateLimited: Boolean = false,
            neverTried: Boolean = false,
            timedOut: Boolean = false,
            deadlineDeferred: Boolean = false
        ) = healthOutcomeRecordable(
            playable, manual, detailsOnly,
            rateLimited, neverTried, timedOut,
            deadlineDeferred
        )
        // Failure strikes: tap/manual only.
        assertTrue(recordable(false, manual = true))
        assertFalse(recordable(false, manual = false))
        assertFalse(
            recordable(
                false, manual = true,
                detailsOnly = true
            )
        )
        // Playable records remembered-working
        // from any road, listing included.
        assertTrue(recordable(true, manual = false))
        assertTrue(
            recordable(
                true, manual = false,
                detailsOnly = true
            )
        )
        // 429 / never-tried / timeout / deferred
        // never record, playable or not.
        assertFalse(
            recordable(
                false, manual = true,
                rateLimited = true
            )
        )
        assertFalse(
            recordable(
                true, manual = true, timedOut = true
            )
        )
        assertFalse(
            recordable(
                false, manual = true,
                deadlineDeferred = true
            )
        )
        assertFalse(
            recordable(
                false, manual = true,
                neverTried = true
            )
        )
    }

    @Test fun listingTimeoutAndStatedErrorNotFailed() {
        fun parks(
            timedOutOnly: Boolean = false,
            statedError: Boolean = false,
            deadlineDeferred: Boolean = false,
            rateLimited: Boolean = false,
            videosEmpty: Boolean = true
        ) = listingParksFailed(
            videosEmpty, deadlineDeferred,
            rateLimited, timedOutOnly, statedError
        )
        // Real failure answer still parks FAILED.
        assertTrue(parks())
        // Timeout-only / stated-ERROR listing
        // stays tappable pending, not FAILED.
        assertFalse(parks(timedOutOnly = true))
        assertFalse(parks(statedError = true))
        assertFalse(parks(deadlineDeferred = true))
        assertFalse(parks(rateLimited = true))
        assertFalse(parks(videosEmpty = false))
    }

    @Test fun recoveryGatesExecuteNotDeadCode() {
        val player = File(
            "src/main/java/com/xanyme/app/ui/screens/" +
                "PlayerScreen.kt"
        ).readText()
        // Structured gate feeds both recovery
        // branches; regex-only gate is gone here.
        assertTrue(player.contains("isHttpAuthFailure("))
        assertFalse(
            player.contains("isHttpAuthFailureText(chain)")
        )
        // Per-link retry budget re-arms on a new
        // link / resolve generation.
        assertTrue(player.contains("sameLinkRetryKey"))
        assertTrue(
            player.contains("sameLinkRetryCount = 0")
        )
        // Sanitise runs at prepare.
        assertTrue(
            player.contains(
                "val baseStreamHeaders = " +
                    "sanitiseStreamHeaders("
            )
        )
        val bridge = File(
            "src/main/java/com/xanyme/app/data/" +
                "ExtensionBridge.kt"
        ).readText()
        assertTrue(
            bridge.contains("healthOutcomeRecordable(")
        )
        assertTrue(bridge.contains("listingParksFailed("))
        // Stated-ERROR listing no longer stores
        // failed rows.
        assertFalse(bridge.contains("failed = errorHosters"))
        assertFalse(
            bridge.contains("failed = failedTried +")
        )
    }
}
