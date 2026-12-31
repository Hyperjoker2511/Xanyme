package com.xanyme.app

import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.VideoAbiCompat
import com.xanyme.app.ui.screens.defaultSubtitleIndex
import com.xanyme.app.ui.screens.toLink
import com.xanyme.app.ui.screens.toLinks
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SerializableHoster.Companion.serialize
import eu.kanade.tachiyomi.animesource.model.SerializableHoster.Companion.toHosterList
import eu.kanade.tachiyomi.animesource.model.SerializableVideo.Companion.serialize
import eu.kanade.tachiyomi.animesource.model.SerializableVideo.Companion.toVideoList
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.model.VideoType
import eu.kanade.tachiyomi.network.freshSocketRetryCapMs
import eu.kanade.tachiyomi.network.normalizeUrlForHttp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Headers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ABI compat (Hoster/Video memo/status/type/mime,
 * copy carries, reflective safe access, old
 * constructors), downstream conversion never
 * silently dropping, headers exact, blank subtitle
 * preference = source default, and the AnimeX diff
 * fixes (legacy cookie sweep, retry pool/cap,
 * cookie bridge exact host, opaque-id serial shape,
 * httpUrlOrRaw no-throw). Pure helpers driven
 * directly; wiring source-traced.
 */
class AbiCompatAndAnimeXDiffTest {

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java"),
            File("src/main/java")
        )
        val root = roots.firstOrNull { it.exists() }
            ?: roots[0]
        return File(root, path).readText()
    }

    // ---- (1) ABI compat ----

    @Test
    fun videoNewFieldsDefaultSafelyAndCopyCarries() {
        val plain = Video(videoUrl = "https://cdn.example/v.m3u8")
        assertEquals(JsonObject(emptyMap()), plain.memo)
        assertEquals(Video.State.QUEUE, plain.status)
        assertEquals(VideoType.VIDEO, plain.type)
        assertNull(plain.mimeType)

        val stated = Video(
            videoUrl = "https://cdn.example/v.m3u8",
            videoTitle = "1080p",
            memo = JsonObject(
                mapOf("k" to JsonPrimitive("v"))
            )
        ).also {
            it.status = Video.State.READY
            it.type = VideoType.HLS
            it.mimeType = "application/x-mpegURL"
            it.videoPageUrl = "https://example/watch/1"
        }
        // Generated copy (memo field) + carry: body
        // state must not reset.
        val copied = VideoAbiCompat.carryVideoState(
            stated,
            stated.copy(videoUrl = "https://cdn.example/w.m3u8")
        )
        assertEquals(stated.memo, copied.memo)
        assertEquals(Video.State.READY, copied.status)
        assertEquals(VideoType.HLS, copied.type)
        assertEquals("application/x-mpegURL", copied.mimeType)
        assertEquals(
            "https://example/watch/1", copied.videoPageUrl
        )
        // Ext-lib-16 copy shape carries everything too.
        @Suppress("DEPRECATION")
        val legacyCopy = stated.copy(
            videoUrl = stated.videoUrl,
            videoTitle = stated.videoTitle,
            resolution = null,
            bitrate = null,
            headers = null,
            preferred = false,
            subtitleTracks = emptyList(),
            audioTracks = emptyList(),
            timestamps = emptyList(),
            mpvArgs = emptyList(),
            ffmpegStreamArgs = emptyList(),
            ffmpegVideoArgs = emptyList(),
            internalData = "",
            initialized = false
        )
        assertEquals(stated.memo, legacyCopy.memo)
        assertEquals(VideoType.HLS, legacyCopy.type)
        assertEquals(Video.State.READY, legacyCopy.status)
    }

    @Test
    fun oldConstructorsStillLink() {
        // Legacy (url, quality, videoUrl, …) shape.
        @Suppress("DEPRECATION")
        val legacy = Video(
            "https://example/watch/1", "720p",
            "https://cdn.example/v.mp4"
        )
        assertEquals("720p", legacy.videoTitle)
        assertEquals(
            "https://example/watch/1", legacy.videoPageUrl
        )
        // Hoster old shapes: 4-field and 5-field.
        @Suppress("DEPRECATION")
        val four = Hoster("https://example/e", "Server")
        assertEquals("Server", four.hosterName)
        assertEquals(Hoster.State.IDLE, four.status)
        assertFalse(four.selected)
        val hoster = Hoster(
            hosterUrl = "slug|1|sub|provider",
            hosterName = "Provider Sub",
            memo = JsonObject(
                mapOf("a" to JsonPrimitive(1))
            )
        ).also {
            it.status = Hoster.State.READY
            it.selected = true
        }
        val copied = hoster.copy(lazy = true)
        assertEquals(hoster.memo, copied.memo)
        assertEquals(Hoster.State.READY, copied.status)
        assertTrue(copied.selected)
        assertTrue(copied.lazy)
    }

    @Test
    fun constructorDescriptorsKeepOldShapes() {
        // Primary = v17 shape (15 / 6 params ending
        // memo); ext-16 secondary (14 / 5) and the
        // pre-lazy Hoster (4) also exist. Descriptor
        // level, so a reorder breaks this test.
        val videoCtors = Video::class.java.constructors
            .map { it.parameterCount }.toSet()
        assertTrue(15 in videoCtors)
        assertTrue(14 in videoCtors)
        val hosterCtors = Hoster::class.java.constructors
            .map { it.parameterCount }.toSet()
        assertTrue(6 in hosterCtors)
        assertTrue(5 in hosterCtors)
        assertTrue(4 in hosterCtors)
        // Getters/setters newer extensions link against.
        for (name in listOf(
            "getMemo", "getStatus", "setStatus",
            "getType", "setType",
            "getMimeType", "setMimeType"
        )) {
            assertTrue(
                name,
                Video::class.java.methods.any {
                    it.name == name
                }
            )
        }
        for (name in listOf(
            "getMemo", "getStatus", "setStatus",
            "getSelected", "setSelected", "copy"
        )) {
            assertTrue(
                name,
                Hoster::class.java.methods.any {
                    it.name == name
                }
            )
        }
    }

    private class FakeNewerVideo {
        fun getMemo(): Any = JsonObject(
            mapOf("x" to JsonPrimitive("y"))
        )
        fun getStatus(): Any = Video.State.READY
        fun getType(): Any = VideoType.DASH
        fun getMimeType(): Any = "application/dash+xml"
    }

    private class FakeOldVideo

    private class FakeThrowingVideo {
        fun getMemo(): Any = error("boom")
        fun getMimeType(): Any = error("boom")
    }

    @Test
    fun reflectiveAccessDegradesSafely() {
        val newer = FakeNewerVideo()
        assertEquals(
            """{"x":"y"}""",
            VideoAbiCompat.memoJsonOf(newer)
        )
        assertEquals(
            "READY", VideoAbiCompat.statusNameOf(newer)
        )
        assertEquals(
            "DASH", VideoAbiCompat.typeNameOf(newer)
        )
        assertEquals(
            "application/dash+xml",
            VideoAbiCompat.mimeTypeOf(newer)
        )
        // Old object: unstated defaults, no crash.
        val old = FakeOldVideo()
        assertEquals("", VideoAbiCompat.memoJsonOf(old))
        assertEquals("", VideoAbiCompat.statusNameOf(old))
        assertEquals("VIDEO", VideoAbiCompat.typeNameOf(old))
        assertNull(VideoAbiCompat.mimeTypeOf(old))
        // Throwing getters and null: same defaults.
        val throwing = FakeThrowingVideo()
        assertEquals(
            "", VideoAbiCompat.memoJsonOf(throwing)
        )
        assertNull(VideoAbiCompat.mimeTypeOf(throwing))
        assertEquals("", VideoAbiCompat.memoJsonOf(null))
        assertFalse(VideoAbiCompat.hosterSelectedOf(null))
    }

    @Test
    fun serializableShapesRoundTripAbiFields() {
        val video = Video(
            videoUrl = "https://cdn.example/v.m3u8",
            videoTitle = "1080p",
            headers = Headers.headersOf(
                "Referer", "https://example/"
            ),
            memo = JsonObject(
                mapOf("k" to JsonPrimitive("v"))
            )
        ).also {
            it.type = VideoType.HLS
            it.mimeType = "application/x-mpegURL"
        }
        val back = listOf(video).serialize()
            .toVideoList().single()
        assertEquals(video.memo, back.memo)
        assertEquals(VideoType.HLS, back.type)
        assertEquals("application/x-mpegURL", back.mimeType)
        assertEquals(
            "https://example/",
            back.headers?.get("Referer")
        )
        val hoster = Hoster(
            hosterName = "Provider",
            videoList = listOf(video),
            memo = video.memo
        ).also { it.selected = true }
        val hosterBack = listOf(hoster).serialize()
            .toHosterList().single()
        assertEquals(video.memo, hosterBack.memo)
        assertTrue(hosterBack.selected)
        assertEquals(
            VideoType.HLS,
            hosterBack.videoList!!.single().type
        )
    }

    // ---- (2) downstream never silently drops ----

    @Test
    fun unusableVideoIsNamedDroppedNotSilent() {
        val good = Video(
            videoUrl = "https://cdn.example/v.m3u8",
            videoTitle = "Good"
        )
        val blank = Video(videoUrl = "", videoTitle = "Blank")
        val blob = Video(
            videoUrl = "blob:123e4567-e89b-12d3",
            videoTitle = "Blob"
        )
        val conversion = listOf(good, blank, blob)
            .toLinks(null, "hard")
        assertEquals(1, conversion.links.size)
        assertEquals(2, conversion.dropped.size)
        assertEquals(
            listOf("Blank", "Blob"),
            conversion.dropped.map { it.title }
        )
        // Verbatim stated addresses + plain reasons.
        assertEquals("", conversion.dropped[0].url)
        assertEquals(
            "blob:123e4567-e89b-12d3",
            conversion.dropped[1].url
        )
        assertTrue(
            conversion.dropped.all {
                it.reason.isNotBlank()
            }
        )
    }

    @Test
    fun unusableTrackKeptVerbatimBlankNamed() {
        val video = Video(
            videoUrl = "https://cdn.example/v.m3u8",
            videoTitle = "1080p",
            subtitleTracks = listOf(
                Track("magnet:?xt=urn:btih:abc", "English"),
                Track("", "Hindi"),
                Track(
                    "https://cdn.example/es.vtt", "Spanish"
                )
            ),
            audioTracks = listOf(
                Track("about:blank", "Japanese")
            )
        )
        val link = video.toLink(null)!!
        // Non-blank unusable rides verbatim.
        assertTrue(
            link.subtitleUrls.any {
                it.second == "magnet:?xt=urn:btih:abc"
            }
        )
        assertEquals(2, link.subtitleUrls.size)
        // Blank/placeholder named, verbatim.
        assertEquals(2, link.droppedTracks.size)
        assertEquals(
            "Hindi",
            link.droppedTracks
                .first { it.kind == "subtitle" }.lang
        )
        assertEquals(
            "about:blank",
            link.droppedTracks
                .first { it.kind == "audio" }.url
        )
    }

    // ---- (3) headers exact ----

    @Test
    fun statedHeadersRideExactNoUaInjection() {
        val stated = Video(
            videoUrl = "https://cdn.example/v.m3u8",
            headers = Headers.headersOf(
                "Referer", "https://example/",
                "Cookie", "a=b"
            )
        )
        val link = stated.toLink(null)!!
        assertEquals(
            mapOf(
                "Referer" to "https://example/",
                "Cookie" to "a=b"
            ),
            link.headers
        )
        // Stated UA is never overridden.
        val withUa = Video(
            videoUrl = "https://cdn.example/v.m3u8",
            headers = Headers.headersOf(
                "User-Agent", "StatedAgent/1.0"
            )
        )
        assertEquals(
            "StatedAgent/1.0",
            withUa.toLink(null)!!.headers["User-Agent"]
        )
        // No headers stated: default UA alone.
        val bare = Video(
            videoUrl = "https://cdn.example/v.m3u8"
        ).toLink(null)!!
        assertEquals(1, bare.headers.size)
        assertTrue(
            bare.headers.containsKey("User-Agent")
        )
        // Both-stated resolve merge is gone: resolved
        // exact wins (wiring trace).
        val bridge = src(
            "com/xanyme/app/data/ExtensionBridge.kt"
        )
        assertTrue(
            bridge.contains("Headers exact, never merged")
        )
        assertFalse(
            bridge.contains("builder.set(\n                                        it.first")
        )
        // Stated UA beats lockstep/default injection.
        val net = src(
            "eu/kanade/tachiyomi/network/NetworkHelper.kt"
        )
        assertTrue(
            net.contains(
                "a User-Agent the request"
            )
        )
    }

    // ---- (4) blank != English ----

    @Test
    fun blankSubtitlePrefIsSourceDefault() {
        val langs = listOf("Hindi", "English", "Spanish")
        assertEquals(0, defaultSubtitleIndex(langs, ""))
        assertEquals(
            0,
            defaultSubtitleIndex(langs, "source-default")
        )
        assertEquals(
            1, defaultSubtitleIndex(langs, "English")
        )
        assertEquals(
            -1, defaultSubtitleIndex(langs, "off")
        )
        // Stated-but-absent: none, never English.
        assertEquals(
            -1, defaultSubtitleIndex(langs, "Tamil")
        )
        // Blank-language first track is the source
        // default, not relabelled English.
        assertEquals(
            0,
            defaultSubtitleIndex(listOf("", "English"), "")
        )
        assertEquals(
            -1, defaultSubtitleIndex(emptyList(), "")
        )
        val logic = src(
            "com/xanyme/app/ui/screens/PlayerLogic.kt"
        )
        assertFalse(
            logic.contains("ifBlank { \"English\" }")
        )
    }

    // ---- AnimeX diff fixes ----

    @Test
    fun retryCapNeverExceedsRemainingBudget() {
        assertEquals(30_000L, freshSocketRetryCapMs(null))
        assertEquals(30_000L, freshSocketRetryCapMs(90_000L))
        assertEquals(5_000L, freshSocketRetryCapMs(5_000L))
        assertEquals(500L, freshSocketRetryCapMs(500L))
        assertEquals(1L, freshSocketRetryCapMs(0L))
        assertEquals(1L, freshSocketRetryCapMs(-5L))
        val net = src(
            "eu/kanade/tachiyomi/network/NetworkHelper.kt"
        )
        assertFalse(net.contains(".evictAll()"))
        assertTrue(net.contains("freshSocketRetryCapMs"))
    }

    @Test
    fun cookieBridgeExactHostOnlyWiring() {
        val jar = src(
            "eu/kanade/tachiyomi/network/AndroidCookieJar.kt"
        )
        assertTrue(jar.contains("hostOnlyDomain(url.host)"))
        assertTrue(jar.contains("__xanyme_api_set__"))
        assertTrue(jar.contains("isApiSubdomainHost(url.host)"))
    }

    @Test
    fun opaqueHosterSerialShapeStable() {
        assertTrue(
            StreamWalkPolicy.isOpaqueHosterId(
                "slug|1|sub|providera"
            )
        )
        assertTrue(
            StreamWalkPolicy.isOpaqueHosterId("baretoken")
        )
        assertFalse(
            StreamWalkPolicy.isOpaqueHosterId("/watch/1")
        )
        assertFalse(
            StreamWalkPolicy.isOpaqueHosterId("watch/1")
        )
        assertFalse(
            StreamWalkPolicy.isOpaqueHosterId(
                "https://embed.example/watch/1"
            )
        )
        assertFalse(
            StreamWalkPolicy.isOpaqueHosterId("")
        )
        // Named opaque: same key lazy or carried.
        val key = StreamWalkPolicy.domainKey(
            42L, "ProviderA Sub", "slug|1|sub|providera",
            uniqueId = "slug|1|sub|providera"
        )
        assertEquals(
            key,
            StreamWalkPolicy.hostSerialKey(
                key, "slug|1|sub|providera",
                hosterName = "ProviderA Sub"
            )
        )
        assertEquals(
            key,
            StreamWalkPolicy.hostSerialKey(
                key, "slug|1|sub|providera",
                carriedVideoUrls = listOf(
                    "https://cdn.other.example/v.m3u8"
                ),
                hosterName = "ProviderA Sub"
            )
        )
        // Generic opaque: stable 4-segment shape, raw
        // id never in the key, same lazy or carried.
        val genericKey = StreamWalkPolicy.domainKey(
            42L, "Server", "slug|1|sub|providera",
            uniqueId = "slug|1|sub|providera"
        )
        assertEquals(3, genericKey.count { it == '|' })
        assertFalse(genericKey.contains("slug"))
        assertEquals(
            genericKey,
            StreamWalkPolicy.hostSerialKey(
                genericKey, "slug|1|sub|providera",
                carriedVideoUrls = listOf(
                    "https://cdn.other.example/v.m3u8"
                ),
                hosterName = "Server"
            )
        )
        // Sub/Dub opaque lanes stay separate.
        val dubKey = StreamWalkPolicy.domainKey(
            42L, "ProviderA Dub", "slug|1|dub|providera",
            uniqueId = "slug|1|dub|providera"
        )
        assertTrue(key != dubKey)
    }

    @Test
    fun httpUrlOrRawShapesNeverThrow() {
        // Opaque id resolves as a stable encoded path.
        assertEquals(
            "https://animex.one/slug%7C1%7Csub%7Cprovidera",
            normalizeUrlForHttp(
                "slug|1|sub|providera",
                "https://animex.one"
            )
        )
        assertEquals(
            "https://animex.one/embed/a%7Cb",
            normalizeUrlForHttp(
                "/embed/a|b", "https://animex.one"
            )
        )
        // Absolute signed URL byte-identical.
        assertEquals(
            "https://cdn.example/v.m3u8?tok=a|b",
            normalizeUrlForHttp(
                "https://cdn.example/v.m3u8?tok=a|b"
            )
        )
        val source = src(
            "eu/kanade/tachiyomi/animesource/online/" +
                "AnimeHttpSource.kt"
        )
        val door = source.substringAfter(
            "protected fun httpUrlOrRaw"
        ).substringBefore("open fun getAnimeUrl")
        assertFalse(door.contains("requireHttpUrl"))
        assertTrue(
            door.contains("normalizeUrlForHttp(baseUrl)")
        )
    }
}
