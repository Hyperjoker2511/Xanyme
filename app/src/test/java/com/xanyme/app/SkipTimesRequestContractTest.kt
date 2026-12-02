package com.xanyme.app

import com.xanyme.app.data.SkipTimes
import com.xanyme.app.data.buildSkipTimesUrl
import com.xanyme.app.data.parseAniSkipJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The 1.5.0 AniSkip request contracts — the gate the 1.3.0
 * build didn't have. The shipped player fetched with
 * durationSec = 0.0, so `episodeLength` was never appended to
 * the request; AniSkip answers that shape with HTTP 400, and
 * no skip interval ever arrived on either road — while the
 * 1.3.0 gates (parser + local match) all passed, because they
 * pinned everything EXCEPT the request. These pins hold the
 * request itself, and replay the audit's recorded live pair:
 * the same episodes answer 200 with real intervals when the
 * length is sent, and the wrong-length variant is refused by
 * the local gate.
 *
 * Recorded live values (audit, 2026-12-02, verified against
 * api.aniskip.com): Frieren ep 1 (MAL 52991) — op
 * 3.221→93.221, tagged episodeLength 1420.1; Death Note ep 1
 * (MAL 1535) — op 1.039→91.039 and ed 1284→1377, tagged
 * ≈1377.3. The 200 bodies below are built from those numbers
 * in the API's wire shape.
 */
@RunWith(RobolectricTestRunner::class)
class SkipTimesRequestContractTest {

    // ---- The request builder: episodeLength is ALWAYS sent ----

    @Test
    fun request_alwaysCarriesEpisodeLength() {
        val url = buildSkipTimesUrl(malId = 1535, episode = 1, durationSec = 1377.0)
        assertEquals(
            "https://api.aniskip.com/v2/skip-times/1535/1" +
                "?types[]=op&types[]=ed&types[]=mixed-op&types[]=mixed-ed&types[]=recap" +
                "&episodeLength=1377",
            url
        )
    }

    @Test
    fun request_fractionalDurationIsSentAsWholeSeconds() {
        val url = buildSkipTimesUrl(malId = 52991, episode = 1, durationSec = 1420.9)
        assertTrue(url.endsWith("&episodeLength=1420"))
    }

    @Test
    fun request_keysByMalIdAndEpisode() {
        val url = buildSkipTimesUrl(malId = 52991, episode = 7, durationSec = 1420.0)
        assertTrue(url.startsWith("https://api.aniskip.com/v2/skip-times/52991/7?"))
    }

    // ---- The recorded 200s: parse + the length gate ----

    private val frierenEp1Body = """
        {"found":true,"results":[
          {"interval":{"startTime":3.221,"endTime":93.221},"skipType":"op","episodeLength":1420.1}
        ]}
    """.trimIndent()

    private val deathNoteEp1Body = """
        {"found":true,"results":[
          {"interval":{"startTime":1.039,"endTime":91.039},"skipType":"op","episodeLength":1377.3},
          {"interval":{"startTime":1284.0,"endTime":1377.0},"skipType":"ed","episodeLength":1377.3}
        ]}
    """.trimIndent()

    @Test
    fun recorded200_frieren_parsesAndMatchesAtTheRealLength() {
        val raw = parseAniSkipJson(frierenEp1Body)
        assertEquals(1, raw.size)
        assertEquals("op", raw[0].type)
        val matched = SkipTimes.match(raw, durationSec = 1420.0)
        assertEquals(1, matched.size)
        assertEquals("Skip Intro", matched[0].label)
        assertEquals(3.221, matched[0].startSec, 0.001)
        assertEquals(93.221, matched[0].endSec, 0.001)
    }

    @Test
    fun recorded200_frieren_refusedAtAWrongLength() {
        // The variant trap the length exists to disarm: the
        // same intervals against a different cut's duration
        // (1559.9 — the tag the API itself returned when the
        // length was omitted at audit time) are off by ~10%,
        // far outside the ~2% gate: no button, ever.
        val raw = parseAniSkipJson(frierenEp1Body)
        assertTrue(SkipTimes.match(raw, durationSec = 1559.9).isEmpty())
    }

    @Test
    fun recorded200_deathNote_introAndEndingBothMatch() {
        val raw = parseAniSkipJson(deathNoteEp1Body)
        assertEquals(2, raw.size)
        val matched = SkipTimes.match(raw, durationSec = 1377.0)
        assertEquals(2, matched.size)
        assertEquals("Skip Intro", matched[0].label)
        assertEquals("Skip Ending", matched[1].label)
        assertEquals("op", SkipTimes.activeAt(matched, 30.0)?.type)
        assertEquals("ed", SkipTimes.activeAt(matched, 1300.0)?.type)
        assertEquals(null, SkipTimes.activeAt(matched, 600.0))
    }

    // ---- The 400 shape: an error body is no data, never a crash ----

    @Test
    fun errorBody_isNoData_notACrash() {
        // What the broken request earned: an HTTP error whose
        // body is not the success wire shape. The parser's
        // contract is that ANY such body is simply no data —
        // the failure stays silent in the player.
        assertTrue(parseAniSkipJson("").isEmpty())
        assertTrue(parseAniSkipJson("""{"detail":"episodeLength: NaN"}""").isEmpty())
        assertTrue(parseAniSkipJson("""{"found":false,"results":[]}""").isEmpty())
    }
}
