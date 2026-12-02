package com.xanyme.app

import android.content.Context
import android.net.Uri
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.test.core.app.ApplicationProvider
import com.xanyme.app.data.StreamingEpisode
import com.xanyme.app.data.StreamTyping
import com.xanyme.app.data.VideoLink
import com.xanyme.app.data.anchorEpisodes
import com.xanyme.app.data.coverageText
import com.xanyme.app.data.plainReason
import com.xanyme.app.data.plainStreamHeadline
import com.xanyme.app.ui.screens.buildAudioMediaItem
import com.xanyme.app.ui.screens.buildVideoMediaItem
import eu.kanade.tachiyomi.animesource.model.SEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.UnknownHostException

/**
 * The 1.1.9 resilience contracts, proven at the level a JVM can
 * reach (Robolectric cannot decode media — playback itself stays
 * box-proof, and the report says so):
 *
 * 1. STREAM TYPING — the convicted 1.1.8 failure shape: an
 *    extension-less HLS playlist URL served with a lying
 *    Content-Type (image/jpeg). The old player built the MediaItem
 *    untyped, Media3 inferred OTHER from the URI and routed it to
 *    the progressive extractors, which threw
 *    UnrecognizedInputFormatException ("None of the available
 *    extractors … could read the stream"). These tests pin the
 *    fix at the media-source construction level: the same URL,
 *    built through the production item builders, now carries an
 *    explicit HLS MIME type and the default factory routes it to
 *    HlsMediaSource; the recovery overrides route both ways.
 *
 * 2. PLAIN WORDS — known failures translate; raw exception names
 *    never reach the viewer.
 *
 * 3. EPISODE ANCHOR — AniList's list is the pane's list; source
 *    episodes match by number; gaps stay visible; extras append.
 */
@RunWith(RobolectricTestRunner::class)
class ResilienceContractTest {

    // The convicted URL shape, taken from the live 123Anime flow
    // (2026-12-02): a real HLS master playlist at an
    // extension-less path, ".m3u8" only in the query, served as
    // Content-Type: image/jpeg.
    private val convictedUrl = "https://eu-cdn1.dragonbyte.cc/cdn/0123456789abcdef?t.m3u8"

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    // ---- 1. Stream typing -------------------------------------

    @Test
    fun explicitMime_convictedShape_isHls() {
        assertEquals(MimeTypes.APPLICATION_M3U8, StreamTyping.explicitMime(convictedUrl))
    }

    @Test
    fun explicitMime_plainShapes() {
        assertEquals(MimeTypes.APPLICATION_M3U8, StreamTyping.explicitMime("https://x.example/pl.m3u8"))
        assertEquals(MimeTypes.APPLICATION_M3U8, StreamTyping.explicitMime("https://x.example/pl.m3u8?tok=1"))
        assertEquals(MimeTypes.APPLICATION_MPD, StreamTyping.explicitMime("https://x.example/manifest.mpd"))
        assertNull(StreamTyping.explicitMime("https://x.example/movie.mp4"))
        assertNull(StreamTyping.explicitMime("https://x.example/stream"))
    }

    @Test
    fun mediaItem_convictedUrl_isTypedHls_andRoutesToHlsSource() {
        val item = buildVideoMediaItem(VideoLink(url = convictedUrl, quality = "Auto"))
        assertEquals(MimeTypes.APPLICATION_M3U8, item.localConfiguration?.mimeType)
        val source = DefaultMediaSourceFactory(context).createMediaSource(item)
        assertTrue(
            "convicted URL must route to the HLS source, got ${source.javaClass.name}",
            source is HlsMediaSource
        )
    }

    @Test
    fun mediaItem_plainMp4_staysProgressive() {
        val item = buildVideoMediaItem(VideoLink(url = "https://x.example/movie.mp4", quality = "720p"))
        assertNull(item.localConfiguration?.mimeType)
        val source = DefaultMediaSourceFactory(context).createMediaSource(item)
        assertTrue(source is ProgressiveMediaSource)
    }

    @Test
    fun mediaItem_recoveryOverrides_routeBothWays() {
        // Recovery step 1: an untyped failure retried AS HLS.
        val forced = buildVideoMediaItem(
            VideoLink(url = "https://x.example/movie.mp4", quality = "720p"),
            StreamTyping.MimeOverride.FORCE_HLS
        )
        assertEquals(MimeTypes.APPLICATION_M3U8, forced.localConfiguration?.mimeType)
        assertTrue(
            DefaultMediaSourceFactory(context).createMediaSource(forced) is HlsMediaSource
        )
        // Recovery step 2: a wrongly-declared format retried UNTYPED.
        val untyped = buildVideoMediaItem(
            VideoLink(url = convictedUrl, quality = "Auto"),
            StreamTyping.MimeOverride.FORCE_UNTYPED
        )
        assertNull(untyped.localConfiguration?.mimeType)
        assertTrue(
            DefaultMediaSourceFactory(context).createMediaSource(untyped) is ProgressiveMediaSource
        )
    }

    @Test
    fun audioItem_convictedUrl_isTypedHls() {
        val item = buildAudioMediaItem(convictedUrl)
        assertEquals(MimeTypes.APPLICATION_M3U8, item.localConfiguration?.mimeType)
    }

    // ---- 2. Plain words ----------------------------------------

    @Test
    fun plainWords_containerError() {
        val chain = RuntimeException(
            "Source error",
            UnrecognizedInputFormatException(
                "None of the available extractors could read the stream",
                Uri.parse("https://x.example/stream")
            )
        )
        assertEquals("This link didn't serve a playable video", plainReason(chain))
        assertEquals(
            "This link didn't serve a playable video",
            plainStreamHeadline("errorCode=ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED cause=UnrecognizedInputFormatException")
        )
    }

    @Test
    fun plainWords_networkAndScheme() {
        assertEquals(
            "Couldn't reach the site — its address didn't answer",
            plainReason(UnknownHostException("Unable to resolve host \"x.example\""))
        )
        assertEquals(
            "The source sent a link the player can't use",
            plainReason(
                IllegalArgumentException(
                    "Expected URL scheme 'http' or 'https' but no scheme was found for "
                )
            )
        )
        assertEquals(
            "The site refused the request (HTTP 403)",
            plainReason(RuntimeException("HTTP 403 Forbidden"))
        )
    }

    @Test
    fun plainWords_jsonParseFailureNeverSurfacesRaw() {
        // The owner's DesiDubAnime photo (2026-12-02): the install
        // check printed kotlinx's raw message on the Sources page.
        // That message is what parsing a Cloudflare challenge page
        // (<html at offset 11) throws; it must translate, and the
        // looksPlain fallback must never resurrect it. The fixture
        // is the REAL exception: kotlinx's own parser throwing on
        // a challenge-page-shaped body (JsonDecodingException is
        // internal in 1.9.0, so it can't be constructed directly —
        // and a parser-thrown one is the honest fixture anyway).
        val raw = try {
            kotlinx.serialization.json.Json.parseToJsonElement(
                "<!DOCTYPE html><html lang=\"en-US\">"
            )
            throw AssertionError("the challenge page must not parse")
        } catch (e: kotlinx.serialization.SerializationException) {
            e
        }
        assertEquals(
            "The site answered in a shape this source couldn't read",
            plainReason(raw)
        )
    }

    @Test
    fun plainWords_rawNamesNeverSurface() {
        // An exception whose only text is its own class name must
        // fall back to the generic sentence, never the raw name.
        val raw = RuntimeException("com.example.internal.WidgetExplodedException")
        val out = plainReason(raw)
        assertEquals("Something went wrong while loading this", out)
        assertTrue(!out.contains("Exception"))
    }

    // ---- 3. Episode anchor --------------------------------------

    private fun sourceEp(n: Float, name: String = "Episode ${n.toInt()}"): SEpisode =
        SEpisode.create().apply {
            url = "show/${n}"
            this.name = name
            episode_number = n
        }

    @Test
    fun anchor_gapsStayVisible_extrasAppend() {
        val stream = (1..12).associateWith {
            StreamingEpisode(title = "Episode $it - Title $it", thumbnail = "t$it")
        }
        val source = (1..9).map { sourceEp(it.toFloat()) } +
            listOf(sourceEp(7.5f, "Special"), sourceEp(13f))
        val anchored = anchorEpisodes(12, stream, source)
        // 12 AniList rows + 2 extras.
        assertEquals(14, anchored.size)
        // Rows 10..12 exist with no source episode.
        for (n in 10..12) {
            val row = anchored.first { it.number == n }
            assertNull("episode $n must be visibly unmatched", row.sourceEpisode)
            assertEquals("Episode $n - Title $n", row.anilistTitle)
        }
        // Matched rows carry the source episode.
        assertEquals(9, anchored.count { it.sourceEpisode != null && !it.isExtra })
        // Extras at the end, fractional before the out-of-range one.
        val extras = anchored.filter { it.isExtra }
        assertEquals(listOf(7.5f, 13f), extras.map { it.sourceEpisode?.episode_number })
        assertEquals("9 of 12 episodes", coverageText(9, 12))
    }

    @Test
    fun anchor_noAnilistCount_fallsBackToSourceList() {
        val source = (1..3).map { sourceEp(it.toFloat()) }
        val anchored = anchorEpisodes(null, emptyMap(), source)
        assertEquals(3, anchored.size)
        assertTrue(anchored.all { it.sourceEpisode != null && !it.isExtra })
        assertEquals("3 episodes", coverageText(3, null))
    }
}
