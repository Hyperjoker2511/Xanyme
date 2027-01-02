package com.xanyme.app

import com.xanyme.app.data.HosterIdentity
import com.xanyme.app.data.PlaybackCache
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.StreamWalkPolicy.ResolveCandidate
import com.xanyme.app.data.TitleMatcher
import com.xanyme.app.data.seanimeVideoHeaderMap
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.23.37 core fixtures: symmetric title
 *  discriminators, Seanime header/initialized
 *  shape, resolve representative tie-break,
 *  details-fill gate, playback-cache identity. */
class Fix12337CoreTest {

    // ---- TitleMatcher: symmetric discriminators ----

    @Test fun movieOvaSpinoffSymmetricBothDirections() {
        val plain = listOf("Apothecary Diaries")
        // Marker only on the candidate: wrong work.
        assertFalse(TitleMatcher.titleAccepted(
            "Apothecary Diaries Movie", plain))
        assertFalse(TitleMatcher.titleAccepted(
            "Apothecary Diaries OVA", plain))
        assertFalse(TitleMatcher.titleAccepted(
            "Apothecary Diaries Gaiden", plain))
        assertFalse(TitleMatcher.titleAccepted(
            "Apothecary Diaries Spin-off", plain))
        // Marker only on the AniList side: a plain
        // TV result for a Movie/OVA/spinoff entry is
        // equally the wrong work.
        assertFalse(TitleMatcher.titleAccepted(
            "Apothecary Diaries",
            listOf("Apothecary Diaries Movie")))
        assertFalse(TitleMatcher.titleAccepted(
            "Apothecary Diaries",
            listOf("Apothecary Diaries OVA")))
        assertFalse(TitleMatcher.titleAccepted(
            "Apothecary Diaries",
            listOf("Apothecary Diaries Spinoff")))
        // Different markers differ; same marker in
        // another spelling is the same work.
        assertFalse(TitleMatcher.titleAccepted(
            "Apothecary Diaries OVA",
            listOf("Apothecary Diaries Movie")))
        assertTrue(TitleMatcher.titleAccepted(
            "Apothecary Diaries Film",
            listOf("Apothecary Diaries Movie")))
        assertTrue(TitleMatcher.titleAccepted(
            "Apothecary Diaries Gaiden",
            listOf("Apothecary Diaries Spinoff")))
        assertTrue(TitleMatcher.titleAccepted(
            "Apothecary Diaries Movie",
            listOf("Apothecary Diaries: The Movie")))
    }

    @Test fun numericRomanYearSetsBothDirections() {
        val plain = listOf("Moonlit Blade")
        // Numeric stated on one side only, either way.
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade 2", plain))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade", listOf("Moonlit Blade 2")))
        // Roman stated on one side only, either way;
        // roman vs arabic of the same value agrees,
        // a different value does not.
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade II", plain))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade", listOf("Moonlit Blade II")))
        assertTrue(TitleMatcher.titleAccepted(
            "Moonlit Blade II",
            listOf("Moonlit Blade Season 2")))
        assertTrue(TitleMatcher.titleAccepted(
            "Moonlit Blade 2nd Season",
            listOf("Moonlit Blade II")))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade III",
            listOf("Moonlit Blade Season 2")))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade Season 2",
            listOf("Moonlit Blade Season 3")))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade",
            listOf("Moonlit Blade Season 2")))
        // Year stated on one side only, either way;
        // same year agrees, different years do not.
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade 2024", plain))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade",
            listOf("Moonlit Blade 2024")))
        assertTrue(TitleMatcher.titleAccepted(
            "Moonlit Blade (2024)",
            listOf("Moonlit Blade 2024")))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade 2023",
            listOf("Moonlit Blade 2024")))
        // The implicit base: Season 1 / Part 1 is
        // still the plain entry, both directions.
        assertTrue(TitleMatcher.titleAccepted(
            "Moonlit Blade Season 1", plain))
        assertTrue(TitleMatcher.titleAccepted(
            "Moonlit Blade",
            listOf("Moonlit Blade Season 1")))
        assertTrue(TitleMatcher.titleAccepted(
            "Naruto Season 1", listOf("Naruto")))
        // A bare number may stand for a season, but
        // dimensions never cross.
        assertTrue(TitleMatcher.titleAccepted(
            "Moonlit Blade 2",
            listOf("Moonlit Blade Season 2")))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade Part 2",
            listOf("Moonlit Blade Season 2")))
        // A set, not a first number: an extra stated
        // discriminator on either side vetoes.
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade 2 Part 2",
            listOf("Moonlit Blade 2")))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade 2",
            listOf("Moonlit Blade 2 Part 2")))
    }

    @Test fun properTitleXAndSpecialNotDiscriminators() {
        // "x" is a proper-title letter, not roman 10:
        // the × spelling tokenises the x away, and
        // neither side may veto the other.
        assertTrue(TitleMatcher.titleAccepted(
            "Spy x Family", listOf("SPY×FAMILY")))
        assertTrue(TitleMatcher.titleAccepted(
            "Hunter x Hunter",
            listOf("Hunter×Hunter")))
        assertTrue(TitleMatcher.titleAccepted(
            "Spy x Family", listOf("Spy Family")))
        // In season context x IS roman 10, both ways.
        assertTrue(TitleMatcher.titleAccepted(
            "Moonlit Blade Season X",
            listOf("Moonlit Blade Season 10")))
        assertTrue(TitleMatcher.titleAccepted(
            "Moonlit Blade X Season",
            listOf("Moonlit Blade Season 10")))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade Season X",
            listOf("Moonlit Blade")))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade Season X",
            listOf("Moonlit Blade Season 9")))
        // "Special" inside a proper title is a word,
        // not a format: one side spelling the name
        // without it still identities.
        assertTrue(TitleMatcher.titleAccepted(
            "Special Moonlit Blade",
            listOf("Moonlit Blade")))
        assertTrue(TitleMatcher.titleAccepted(
            "My Special Moonlit Blade",
            listOf("My Moonlit Blade")))
        assertTrue(TitleMatcher.titleAccepted(
            "Special A", listOf("Special A")))
        // Trailing/format Special still vetoes, both
        // directions.
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade Special",
            listOf("Moonlit Blade")))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade",
            listOf("Moonlit Blade Special")))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade Special Episode",
            listOf("Moonlit Blade")))
        assertFalse(TitleMatcher.titleAccepted(
            "Moonlit Blade Special 1",
            listOf("Moonlit Blade")))
        assertTrue(TitleMatcher.titleAccepted(
            "Moonlit Blade Specials",
            listOf("Moonlit Blade Special")))
    }

    @Test fun cachedFoundRevalidatedAndEmptyEvicted() {
        fun found(
            title: String, url: String,
            episodes: Int, paired: Boolean
        ) = TitleMatcher.Outcome.Found(
            SAnime.create().apply {
                this.title = title
                this.url = url
            },
            List(episodes) { SEpisode.create() },
            matchedVariant = null, paired = paired
        )
        val variants = listOf("Apothecary Diaries")
        // Search road: a paired-flagged leftover with
        // a wrong title no longer serves on its flag.
        assertFalse(TitleMatcher.cachedSearchFoundUsable(
            found("Naruto", "/n", 12, paired = true),
            variants))
        assertTrue(TitleMatcher.cachedSearchFoundUsable(
            found(
                "Apothecary Diaries", "/a", 12,
                paired = true),
            variants))
        // Empty episodes never serve, either road.
        assertFalse(TitleMatcher.cachedSearchFoundUsable(
            found(
                "Apothecary Diaries", "/a", 0,
                paired = false),
            variants))
        assertFalse(TitleMatcher.cachedKnownFoundUsable(
            found("Source Name", "/s", 0, paired = true),
            "/s", "Source Name"))
        // Known road: same URL + stored title serves
        // (a pairing's different source name is the
        // point); a different title cached under the
        // paired URL, or another URL, evicts.
        assertTrue(TitleMatcher.cachedKnownFoundUsable(
            found("Source Name", "/s", 3, paired = true),
            "/s", "source name!"))
        assertFalse(TitleMatcher.cachedKnownFoundUsable(
            found("Naruto", "/s", 3, paired = true),
            "/s", "Source Name"))
        assertFalse(TitleMatcher.cachedKnownFoundUsable(
            found("Source Name", "/other", 3, true),
            "/s", "Source Name"))
        assertTrue(TitleMatcher.cachedKnownFoundUsable(
            found("Anything", "/s", 3, paired = true),
            "/s", ""))
    }

    // ---- Seanime headers ----

    @Test fun seanimeCookieKeptHostStripped() {
        val headers = seanimeVideoHeaderMap(
            listOf(
                "Host" to "embed.example",
                "Cookie" to "session=abc",
                "Referer" to "https://embed.example/"
            ),
            fallbackReferer = "https://site.example/",
            fallbackUserAgent = "UA"
        )
        assertFalse(headers.keys.any {
            it.equals("host", true)
        })
        assertEquals("session=abc", headers["Cookie"])
        // A stated Referer rides exactly; no fallback
        // is merged over a non-cookie-only set.
        assertEquals(
            "https://embed.example/", headers["Referer"])
        assertFalse(headers.containsKey("User-Agent"))
    }

    @Test fun seanimeCookieOnlyGainsFallbackRefererUa() {
        val headers = seanimeVideoHeaderMap(
            listOf(
                "host" to "embed.example",
                "cookie" to "a=1",
                "Cookie" to "b=2; a=1"
            ),
            fallbackReferer = "https://site.example/",
            fallbackUserAgent = "Fallback UA"
        )
        // Cookies merge, duplicates drop.
        assertEquals("a=1; b=2", headers["cookie"])
        assertEquals(
            "https://site.example/", headers["Referer"])
        assertEquals("Fallback UA", headers["User-Agent"])
        // Empty stated set stays empty: the bridge's
        // source-headers fallback still applies.
        assertTrue(seanimeVideoHeaderMap(
            emptyList(), "https://site.example/", "UA"
        ).isEmpty())
    }

    @Test fun seanimeCookieSameNameLastWins() {
        // A re-stated cookie name takes its last
        // value only — across entries and within
        // one stated value.
        val headers = seanimeVideoHeaderMap(
            listOf(
                "Cookie" to "session=old; theme=dark",
                "cookie" to "session=new"
            ),
            fallbackReferer = null,
            fallbackUserAgent = null
        )
        assertEquals(
            "session=new; theme=dark",
            headers["Cookie"])
        val within = seanimeVideoHeaderMap(
            listOf("Cookie" to "a=1; b=2; a=3"),
            fallbackReferer = null,
            fallbackUserAgent = null
        )
        assertEquals("a=3; b=2", within["Cookie"])
        // Cookie names are case-sensitive: A and a
        // are different cookies, both ride.
        val cased = seanimeVideoHeaderMap(
            listOf("Cookie" to "A=1; a=2"),
            fallbackReferer = null,
            fallbackUserAgent = null
        )
        assertEquals("A=1; a=2", cased["Cookie"])
    }

    // ---- StreamWalkPolicy ----

    @Test fun resolveCandidateInitializedTieAfterScore() {
        val p = StreamWalkPolicy
        // Equal score: the initialized variant is the
        // representative (no resolve round trip).
        val tied = listOf(
            ResolveCandidate(false, "sub|en", 720),
            ResolveCandidate(
                false, "sub|en", 720, initialized = true)
        )
        assertEquals(
            setOf(1), p.resolveNowIndices(tied, true))
        // Higher score still wins over initialized:
        // readiness breaks ties, never overrides
        // quality preference.
        val scored = listOf(
            ResolveCandidate(
                false, "sub|en", 480, initialized = true),
            ResolveCandidate(false, "sub|en", 720)
        )
        assertEquals(
            setOf(1), p.resolveNowIndices(scored, true))
        // Preferred still leads its group.
        val preferred = listOf(
            ResolveCandidate(
                false, "sub|en", 720, initialized = true),
            ResolveCandidate(true, "sub|en", 480)
        )
        assertEquals(
            setOf(1), p.resolveNowIndices(preferred, true))
    }

    @Test fun detailsFillDueHalfwayMinBufferAndPreset() {
        val p = StreamWalkPolicy
        // Default threshold keeps the old 30s shape.
        assertFalse(p.detailsFillDue(29_999, 10_000, 1_400_000))
        assertTrue(p.detailsFillDue(30_000, 10_000, 1_400_000))
        // Halfway alone no longer launches: a minimum
        // buffer must still be ahead.
        assertFalse(p.detailsFillDue(0, 700_000, 1_400_000))
        assertFalse(p.detailsFillDue(4_999, 700_000, 1_400_000))
        assertTrue(p.detailsFillDue(5_000, 700_000, 1_400_000))
        // A Light-preset threshold (15s) launches at
        // its own buffer, not Standard's 30s.
        assertTrue(p.detailsFillDue(
            15_000, 10_000, 1_400_000,
            bufferedThresholdMs = 15_000L))
        assertFalse(p.detailsFillDue(
            14_999, 10_000, 1_400_000,
            bufferedThresholdMs = 15_000L))
        // Unknown duration: only the buffer road.
        assertFalse(p.detailsFillDue(5_000, 700_000, 0))
    }

    // ---- PlaybackCache identity / bypass ----

    @Test fun playbackCacheHeaderIdentityHash() {
        val a = PlaybackCache.headerIdentityHash(mapOf(
            "Cookie" to "session=abc",
            "Referer" to "https://embed.example/"
        ))
        // Order and name casing are not identity.
        assertEquals(a, PlaybackCache.headerIdentityHash(
            mapOf(
                "referer" to "https://embed.example/",
                "cookie" to "session=abc"
            )))
        // A different Cookie is a different identity,
        // and so is no Cookie at all.
        assertNotEquals(a, PlaybackCache.headerIdentityHash(
            mapOf(
                "Cookie" to "session=xyz",
                "Referer" to "https://embed.example/"
            )))
        assertNotEquals(a, PlaybackCache.headerIdentityHash(
            mapOf("Referer" to "https://embed.example/")))
        // The cache key carries the hash, never the
        // raw credential.
        val key = PlaybackCache.cacheKeyFor(
            "https://cdn.example/v.m3u8", null,
            mapOf("Cookie" to "session=abc")
        )
        assertFalse(key.contains("session=abc"))
        assertTrue(key.startsWith(
            "pb${PlaybackCache.CACHE_IDENTITY_VERSION}|"))
        assertNotEquals(key, PlaybackCache.cacheKeyFor(
            "https://cdn.example/v.m3u8", null,
            mapOf("Cookie" to "session=xyz")))
        assertEquals(key, PlaybackCache.cacheKeyFor(
            "https://cdn.example/other.m3u8",
            "https://cdn.example/v.m3u8",
            mapOf("Cookie" to "session=abc")))
    }

    @Test fun playbackCacheSignedQueryStrippedFromKey() {
        val headers = mapOf("Referer" to "https://e.example/")
        // A fresh signature for the same stream hits
        // the same entry; no token rides the key.
        val signed = PlaybackCache.cacheKeyFor(
            "https://cdn.example/v.m3u8" +
                "?token=SECRET1&expires=1893456000" +
                "&quality=720",
            null, headers)
        assertFalse(signed.contains("SECRET1"))
        assertFalse(signed.contains("1893456000"))
        assertEquals(signed, PlaybackCache.cacheKeyFor(
            "https://cdn.example/v.m3u8" +
                "?quality=720&token=SECRET2" +
                "&X-Amz-Signature=abc" +
                "&X-Amz-Date=20270102T000000Z",
            null, headers))
        // Identity params stay: a different stated
        // quality/episode is a different entry.
        assertNotEquals(signed, PlaybackCache.cacheKeyFor(
            "https://cdn.example/v.m3u8?quality=1080",
            null, headers))
        assertNotEquals(
            PlaybackCache.cacheKeyFor(
                "https://cdn.example/v.m3u8?e=1",
                null, headers),
            PlaybackCache.cacheKeyFor(
                "https://cdn.example/v.m3u8?e=2",
                null, headers))
        // CloudFront / Akamai / generic spellings,
        // percent-encoded names, userinfo and
        // fragment all strip.
        assertEquals(
            "https://cdn.example/v.m3u8",
            PlaybackCache.cacheKeyUri(
                "https://user:pw@cdn.example/v.m3u8" +
                    "?Policy=p&Signature=s" +
                    "&Key-Pair-Id=k&hdnea=exp=1~hmac=x" +
                    "&%74oken=t#frag"))
        // An explicit signed key strips the same way.
        assertEquals(signed, PlaybackCache.cacheKeyFor(
            "https://cdn.example/other.m3u8",
            "https://cdn.example/v.m3u8" +
                "?quality=720&auth_token=zzz",
            headers))
    }

    @Test fun playbackCacheLoopbackProxyBypass() {
        // Ephemeral local-proxy shapes bypass.
        assertTrue(PlaybackCache.playbackCacheBypass(
            "http://127.0.0.1:54321/s/token/v.m3u8"))
        assertTrue(PlaybackCache.playbackCacheBypass(
            "http://127.0.0.5:8080/v.m3u8"))
        assertTrue(PlaybackCache.playbackCacheBypass(
            "http://localhost:1/v.m3u8"))
        assertTrue(PlaybackCache.playbackCacheBypass(
            "http://proxy.localhost:9000/v.m3u8"))
        assertTrue(PlaybackCache.playbackCacheBypass(
            "http://[::1]:9000/v.m3u8"))
        // inet_aton shorthand is the same loopback:
        // short, hex, octal and single-number forms.
        for (host in listOf(
            "127.1", "127.0.1", "127.255.255.255",
            "0x7f.1", "0x7f000001", "0177.0.0.1",
            "017700000001", "2130706433", "0",
            "0.0.0.0", "0.1", "%31%32%37.1"
        )) {
            assertTrue(host, PlaybackCache
                .playbackCacheBypass(
                    "http://$host:9000/v.m3u8"))
        }
        // IPv6 unspecified and IPv4-mapped loopback.
        for (host in listOf(
            "[::]", "[0:0:0:0:0:0:0:1]",
            "[::ffff:127.0.0.1]", "[::ffff:7f00:1]",
            "[::127.1]"
        )) {
            assertTrue(host, PlaybackCache
                .playbackCacheBypass(
                    "http://$host:9000/v.m3u8"))
        }
        // Non-http(s) rides upstream directly.
        assertTrue(PlaybackCache.playbackCacheBypass(
            "file:///storage/v.mp4"))
        assertTrue(PlaybackCache.playbackCacheBypass(
            "content://media/v.mp4"))
        // Real CDN hosts cache, userinfo/port included.
        assertFalse(PlaybackCache.playbackCacheBypass(
            "https://cdn.example.com/v.m3u8"))
        assertFalse(PlaybackCache.playbackCacheBypass(
            "https://user@cdn.example.com:8443/v.m3u8"))
        assertFalse(PlaybackCache.playbackCacheBypass(
            "https://localhost.example.com/v.m3u8"))
        // Numeric-looking non-loopback hosts cache:
        // a public address in shorthand, and a name
        // that merely starts with 127.
        assertFalse(PlaybackCache.playbackCacheBypass(
            "https://3232235521/v.m3u8"))
        assertFalse(PlaybackCache.playbackCacheBypass(
            "https://127.0.0.1.example.com/v.m3u8"))
        assertFalse(PlaybackCache.playbackCacheBypass(
            "https://[::ffff:203.0.113.7]/v.m3u8"))
        assertFalse(PlaybackCache.playbackCacheBypass(
            "https://[2001:db8::1]/v.m3u8"))
    }

    @Test fun playbackCacheClearOnceForVersion() {
        // Pre-identity installs (no marker) and any
        // older scheme clear once; the current
        // version never re-clears.
        assertTrue(PlaybackCache.shouldClearForVersion(null))
        assertTrue(PlaybackCache.shouldClearForVersion(""))
        assertTrue(PlaybackCache.shouldClearForVersion("1"))
        // "2" keys can carry a signed token in the
        // key URI; they clear rather than linger.
        assertTrue(PlaybackCache.shouldClearForVersion("2"))
        assertFalse(PlaybackCache.shouldClearForVersion(
            PlaybackCache.CACHE_IDENTITY_VERSION))
    }

    // ---- HosterIdentity slot/display ----

    @Test fun hosterIdentitySlotDisplayIsStated() {
        // Legacy identity keys exactly as before.
        assertEquals(
            "anidb|japanese|sub",
            HosterIdentity(
                name = "AniDB",
                statedLanguage = "Japanese",
                statedType = "sub"
            ).key
        )
        assertFalse(HosterIdentity().isStated)
        // Display-only and slot-only are stated.
        assertTrue(HosterIdentity(
            displayLabel = "AniDB · Japanese"
        ).isStated)
        assertTrue(HosterIdentity(
            slotId = "slot:1"
        ).isStated)
        // Same-named twins: slot separates, and a
        // different display separates slotless rows.
        val twinA = HosterIdentity(
            name = "AniDB",
            displayLabel = "AniDB · Japanese",
            statedLanguage = "Japanese",
            statedType = "sub", slotId = "slot:1"
        )
        val twinB = twinA.copy(slotId = "slot:2")
        assertNotEquals(twinA.key, twinB.key)
        assertNotEquals(
            twinA.copy(slotId = "").key,
            twinA.copy(
                slotId = "",
                displayLabel = "AniDB · English"
            ).key
        )
        assertTrue(twinA.key.endsWith("|slot:slot:1"))
    }

    // ---- Master rows: factless / Auto ----

    @Test fun masterRowsOneHeightFactlessNoInvent() {
        val p = StreamWalkPolicy
        fun rows(text: String) = p.masterQualityRows(
            p.parseMasterRenditions(text)
        )
        // One height + factless: height + Auto,
        // no 0p row, no invented factless pin.
        val onePlusFactless = rows(
            "#EXTM3U\n" +
                "#EXT-X-STREAM-INF:BANDWIDTH=2500000," +
                "RESOLUTION=1280x720\n720.m3u8\n" +
                "#EXT-X-STREAM-INF:CODECS=\"avc1\"\n" +
                "mystery.m3u8\n"
        )
        assertEquals(
            listOf("720p", "Auto"),
            onePlusFactless.map { it.label }
        )
        assertEquals(
            listOf(720, null),
            onePlusFactless.map { it.height }
        )
        // All-factless and single-height masters
        // make no rows: the stated row stands.
        assertTrue(rows(
            "#EXTM3U\n#EXT-X-STREAM-INF:CODECS=\"a\"\n" +
                "a.m3u8\n#EXT-X-STREAM-INF:CODECS=\"b\"\n" +
                "b.m3u8\n"
        ).isEmpty())
        assertTrue(rows(
            "#EXTM3U\n#EXT-X-STREAM-INF:" +
                "RESOLUTION=1280x720\n720.m3u8\n"
        ).isEmpty())
        // Heights + factless: factless adds no row.
        assertEquals(
            listOf("1080p", "720p", "Auto"),
            rows(
                "#EXTM3U\n" +
                    "#EXT-X-STREAM-INF:" +
                    "RESOLUTION=1920x1080\n1080.m3u8\n" +
                    "#EXT-X-STREAM-INF:" +
                    "RESOLUTION=1280x720\n720.m3u8\n" +
                    "#EXT-X-STREAM-INF:CODECS=\"a\"\n" +
                    "mystery.m3u8\n"
            ).map { it.label }
        )
        assertEquals(
            "Quality not stated",
            StreamWalkPolicy.MasterQualityRow(0, 0L, false).label
        )
    }

    // ---- Road origin ----

    @Test fun roadOriginStrikeAndParkTable() {
        val p = StreamWalkPolicy
        val o = StreamWalkPolicy.RoadOrigin::class.java.enumConstants
        assertEquals(
            listOf(true, true, false, false, false, false),
            o.map { p.originManual(it) }
        )
        assertEquals(
            listOf(true, true, false, false, false, false),
            o.map { p.strikeAllowed(it, false, false) }
        )
        // Timeout/429 never strike, any origin.
        assertFalse(p.strikeAllowed(
            StreamWalkPolicy.RoadOrigin.TAP, timedOut = true,
            rateLimited = false))
        assertFalse(p.strikeAllowed(
            StreamWalkPolicy.RoadOrigin.PLAY, timedOut = false,
            rateLimited = true))
        // Dropped parks: play/tap/self-test yes,
        // details/load-all never.
        assertEquals(
            listOf(true, true, false, false, false, false),
            o.map { p.parkDroppedAllowed(it) }
        )
        // Pin segment only when stated (compat).
        assertEquals(
            "d|hoster:h",
            p.videoIdentityKey("d", "h")
        )
        assertEquals(
            "d|hoster:h|pin:m:auto:0",
            p.videoIdentityKey("d", "h", "m:auto:0")
        )
    }
}
