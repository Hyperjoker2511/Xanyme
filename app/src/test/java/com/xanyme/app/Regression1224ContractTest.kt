package com.xanyme.app

import com.xanyme.app.data.SourceCloudflareChallengeException
import com.xanyme.app.data.SourceRateLimitedException
import com.xanyme.app.data.plainReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.22.4 regression guards (owner proof 1.22.3): the error
 * line must name the ACTUAL cause — a real server 429 (with
 * the server's own wait), a Cloudflare check, or our own
 * background pause — never one flattened "rate-limiting".
 */
class Regression1224ContractTest {

    @Test
    fun real429KeepsServerWait() {
        val line = plainReason(SourceRateLimitedException(42))
        assertTrue(line.contains("HTTP 429"))
        assertTrue(line.contains("42 seconds"))
    }

    @Test
    fun ourGateNamesItselfAndManualStillWorks() {
        val line = plainReason(
            SourceRateLimitedException(fromOurGate = true)
        )
        assertTrue(line.contains("Background checks"))
        assertTrue(line.contains("your own tap still goes through"))
    }

    @Test
    fun cloudflareCheckIsNotRateLimit() {
        val line = plainReason(SourceCloudflareChallengeException(403))
        assertTrue(line.contains("Cloudflare check"))
        assertTrue(line.contains("HTTP 403"))
        assertTrue(!line.contains("429"))
    }

    @Test
    fun cfMitigatedMessageMapsToCloudflare() {
        val line = plainReason(
            RuntimeException("HTTP error 403 cf-mitigated: challenge")
        )
        assertTrue(line.contains("Cloudflare"))
    }

    @Test
    fun plain403StaysRefusedNotRateLimited() {
        assertEquals(
            "The site refused the request (HTTP 403)",
            plainReason(RuntimeException("HTTP error 403"))
        )
    }
}
