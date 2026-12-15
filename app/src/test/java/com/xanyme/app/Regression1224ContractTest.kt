package com.xanyme.app

import com.xanyme.app.data.SourceCloudflareChallengeException
import com.xanyme.app.data.SourceRateGate
import com.xanyme.app.data.SourceRateLimitedException
import com.xanyme.app.data.plainReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * 1.22.4 regression guards (owner proof 1.22.3 + doubt
 * review): the error line names the ACTUAL cause — a real
 * server 429 (with the server's own wait), a Cloudflare
 * check (cf-mitigated: challenge ONLY), or our own
 * background pause — never one flattened "rate-limiting".
 * Classification is bounded, Retry-After parses both forms,
 * and the manual retry delay honours the server wait to a
 * sane cap.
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
        assertTrue(line.contains("opening the source yourself"))
    }

    @Test
    fun ourGateNamesServerWaitWhenKnown() {
        val line = plainReason(
            SourceRateLimitedException(30, fromOurGate = true)
        )
        assertTrue(line.contains("wait about 30 seconds"))
        assertTrue(line.contains("Background checks"))
    }

    @Test
    fun cloudflareCheckIsNotRateLimit() {
        val line = plainReason(SourceCloudflareChallengeException(403))
        assertTrue(line.contains("Cloudflare check"))
        assertTrue(line.contains("HTTP 403"))
        assertFalse(line.contains("429"))
    }

    @Test
    fun cfMitigatedMessageMapsToCloudflareWithActualCode() {
        val line = plainReason(
            RuntimeException("HTTP error 503 cf-mitigated: challenge")
        )
        assertTrue(line.contains("Cloudflare"))
        assertTrue(line.contains("HTTP 503"))
        assertFalse(line.contains("403"))
    }

    @Test
    fun cfMitigatedWithoutCodeInventsNone() {
        val line = plainReason(
            RuntimeException("cf-mitigated: challenge")
        )
        assertTrue(line.contains("Cloudflare"))
        assertFalse(line.contains("HTTP"))
    }

    @Test
    fun serverCloudflareAloneIsPlainRefusal() {
        // Server: cloudflare is just the CDN answering.
        assertEquals(
            "The site refused the request (HTTP 403)",
            plainReason(
                RuntimeException("HTTP error 403 Server: cloudflare")
            )
        )
        assertEquals(
            "The site itself had a problem (HTTP 503)",
            plainReason(
                RuntimeException("HTTP error 503 cloudflare challenge page")
            )
        )
    }

    @Test
    fun plain403StaysRefusedNotRateLimited() {
        assertEquals(
            "The site refused the request (HTTP 403)",
            plainReason(RuntimeException("HTTP error 403"))
        )
    }

    @Test
    fun httpCodeIsBounded() {
        assertEquals(429, SourceRateGate.httpCodeInMessage("HTTP 429"))
        assertEquals(403, SourceRateGate.httpCodeInMessage("HTTP error 403"))
        assertNull(SourceRateGate.httpCodeInMessage("HTTP 4290"))
        assertNull(SourceRateGate.httpCodeInMessage("xHTTP 429"))
        assertNull(SourceRateGate.httpCodeInMessage("episode 429"))
        assertNull(SourceRateGate.httpCodeInMessage("HTTP 999"))
        assertNull(SourceRateGate.httpCodeInMessage("HTTP 99"))
    }

    @Test
    fun rateLimitTextAloneIsNot429() {
        assertFalse(
            SourceRateGate.isRateLimited(
                RuntimeException("HTTP error 403 rate limit page")
            )
        )
        assertFalse(
            SourceRateGate.isRateLimited(
                RuntimeException("too many requests")
            )
        )
        assertTrue(
            SourceRateGate.isRateLimited(
                RuntimeException("HTTP error 429")
            )
        )
    }

    @Test
    fun retryAfterDeltaSeconds() {
        assertEquals(42L, SourceRateGate.parseRetryAfterSeconds("42"))
        assertNull(SourceRateGate.parseRetryAfterSeconds("0"))
        assertNull(SourceRateGate.parseRetryAfterSeconds("99999"))
        assertNull(SourceRateGate.parseRetryAfterSeconds(null))
        assertNull(SourceRateGate.parseRetryAfterSeconds("soon"))
    }

    @Test
    fun retryAfterHttpDate() {
        // Wed, 21 Oct 2015 07:28:00 GMT; now = 07:27:30 GMT.
        val nowMs = java.time.ZonedDateTime.parse(
            "Wed, 21 Oct 2015 07:27:30 GMT",
            java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
        ).toInstant().toEpochMilli()
        assertEquals(
            30L,
            SourceRateGate.parseRetryAfterSeconds(
                "Wed, 21 Oct 2015 07:28:00 GMT", nowMs
            )
        )
        // A past date states no wait.
        assertNull(
            SourceRateGate.parseRetryAfterSeconds(
                "Wed, 21 Oct 2015 07:27:00 GMT", nowMs
            )
        )
    }

    @Test
    fun manualRetryDelayHonoursServerWaitToCap() {
        assertEquals(3_000L, SourceRateGate.manualRetryDelayMs(null))
        assertEquals(5_000L, SourceRateGate.manualRetryDelayMs(5))
        assertEquals(60_000L, SourceRateGate.manualRetryDelayMs(60))
        // Longer than the cap: no in-line wait, plain
        // countdown line instead.
        assertNull(SourceRateGate.manualRetryDelayMs(61))
        assertNull(SourceRateGate.manualRetryDelayMs(3600))
    }

    private class FakeSource(override val id: Long) : AnimeCatalogueSource {
        override val name: String = "Fake$id"
        override val lang: String = "en"
        override val supportsLatest: Boolean = false
        override suspend fun getPopularAnime(page: Int): AnimesPage =
            AnimesPage(emptyList(), false)
        override suspend fun getSearchAnime(
            page: Int, query: String, filters: AnimeFilterList
        ): AnimesPage = AnimesPage(emptyList(), false)
        override suspend fun getLatestUpdates(page: Int): AnimesPage =
            AnimesPage(emptyList(), false)
        override fun getFilterList(): AnimeFilterList =
            AnimeFilterList(emptyList())
        override suspend fun getAnimeDetails(anime: SAnime): SAnime = anime
        override suspend fun getEpisodeList(anime: SAnime): List<SEpisode> =
            emptyList()
        override suspend fun getSeasonList(anime: SAnime): List<SAnime> =
            emptyList()
        override suspend fun getHosterList(episode: SEpisode): List<Hoster> =
            emptyList()
        override suspend fun getVideoList(hoster: Hoster): List<Video> =
            emptyList()
    }

    @Test
    fun manualBypassesBackgroundQuiet() = runBlocking {
        val source = FakeSource(122401L)
        // Background hits a real 429: background goes quiet.
        try {
            SourceRateGate.run(source, manual = false) {
                throw RuntimeException("HTTP error 429")
            }
            throw AssertionError("background 429 should throw")
        } catch (e: SourceRateLimitedException) {
            // expected, named as the site's 429
        }
        // Background now fails fast with OUR gate named...
        try {
            SourceRateGate.run(source, manual = false) { "bg" }
            throw AssertionError("background should be quiet")
        } catch (e: SourceRateLimitedException) {
            assertTrue(e.message!!.contains("Background checks"))
        }
        // ...but the viewer's own tap still goes through.
        val out = SourceRateGate.run(source, manual = true) { "manual" }
        assertEquals("manual", out)
    }

    @Test
    fun manual429RetriesOnceAfterServerWait() = runBlocking {
        val source = FakeSource(122402L)
        var calls = 0
        val out = SourceRateGate.run(source, manual = true) {
            calls++
            if (calls == 1) {
                throw RuntimeException(
                    "HTTP error 429 retry-after: 1 seconds"
                )
            }
            "recovered"
        }
        assertEquals("recovered", out)
        assertEquals(2, calls)
    }

    @Test
    fun manual429LongWaitDoesNotRetry() = runBlocking {
        val source = FakeSource(122403L)
        var calls = 0
        try {
            SourceRateGate.run(source, manual = true) {
                calls++
                throw RuntimeException(
                    "HTTP error 429 retry-after: 300 seconds"
                )
            }
            throw AssertionError("long-wait 429 should throw")
        } catch (e: SourceRateLimitedException) {
            assertTrue(e.message!!.contains("300 seconds"))
        }
        assertEquals(1, calls)
    }
}
