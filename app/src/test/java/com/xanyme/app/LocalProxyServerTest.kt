package com.xanyme.app

import com.xanyme.app.data.LocalProxyServers
import com.xanyme.app.data.VideoLink
import eu.kanade.tachiyomi.animesource.model.HttpServer
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import fi.iki.elonen.NanoHTTPD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Proxy
import java.net.URL

/**
 * Host local-proxy contract: a source emitting
 * [HttpServer.PLACEHOLDER_URL] video/subtitle/audio URLs
 * gets its `createHttpServer()` server started at
 * resolution, the placeholder rewritten to the live
 * ephemeral URL, and the server stopped when the session
 * releases its claim. Direct-URL sources never start one.
 */
class LocalProxyServerTest {

    private class EchoServer : HttpServer() {
        override fun serve(session: IHTTPSession): Response =
            newFixedLengthResponse(
                NanoHTTPD.Response.Status.OK,
                "text/plain",
                "proxied:${session.uri}"
            )
    }

    /**
     * GET bypassing any proxy, via 127.0.0.1: NanoHTTPD's
     * wildcard bind is IPv4, while "localhost" may resolve
     * to ::1 first (this sandbox resets that instead of
     * refusing, so no fallback happens). The rewrite itself
     * is asserted on the localhost URL shape above.
     */
    private fun fetch(url: String): String =
        URL(url.replace("http://localhost:", "http://127.0.0.1:"))
            .openConnection(Proxy.NO_PROXY).getInputStream()
            .bufferedReader().use { it.readText() }

    private fun placeholderVideo() = Video(
        videoUrl = "${HttpServer.PLACEHOLDER_URL}/stream.m3u8",
        videoTitle = "1080p",
        subtitleTracks = listOf(
            Track("${HttpServer.PLACEHOLDER_URL}/en.vtt", "English")
        ),
        audioTracks = listOf(
            Track("${HttpServer.PLACEHOLDER_URL}/dub.m4a", "English Dub")
        )
    )

    @Test
    fun `placeholder urls are rewritten to the started server and serve`() {
        var created: EchoServer? = null
        val out = LocalProxyServers.startAndRewrite(
            createServer = { EchoServer().also { created = it } },
            videos = listOf(placeholderVideo())
        )
        try {
            val video = out.single()
            assertTrue(video.videoUrl.startsWith("http://localhost:"))
            assertFalse(video.videoUrl.contains(HttpServer.PLACEHOLDER_URL))
            assertTrue(
                video.subtitleTracks.single().url
                    .endsWith("/en.vtt")
            )
            assertFalse(
                video.subtitleTracks.single().url
                    .contains(HttpServer.PLACEHOLDER_URL)
            )
            assertTrue(
                video.audioTracks.single().url.endsWith("/dub.m4a")
            )
            assertTrue(created!!.isAlive)
            assertTrue(created.listeningPort > 0)
            // The rewritten URL really reaches the extension server.
            val body = fetch(video.videoUrl)
            assertEquals("proxied:/stream.m3u8", body)
        } finally {
            LocalProxyServers.releaseForVideos(out)
        }
        assertFalse(created.isAlive)
    }

    @Test
    fun `direct urls never create a server`() {
        var creates = 0
        val videos = listOf(
            Video(videoUrl = "https://cdn.example/v.m3u8", videoTitle = "720p")
        )
        val out = LocalProxyServers.startAndRewrite(
            createServer = { creates++; EchoServer() },
            videos = videos
        )
        assertEquals(0, creates)
        assertSame(videos.single(), out.single())
    }

    @Test
    fun `no server offered or create throws leaves urls unchanged`() {
        val videos = listOf(placeholderVideo())
        assertSame(
            videos.single(),
            LocalProxyServers.startAndRewrite({ null }, videos).single()
        )
        assertSame(
            videos.single(),
            LocalProxyServers.startAndRewrite(
                { throw IllegalStateException("boom") }, videos
            ).single()
        )
    }

    @Test
    fun `release by link set stops only that session's server`() {
        val first = LocalProxyServers.startAndRewrite(
            { EchoServer() }, listOf(placeholderVideo())
        )
        val second = LocalProxyServers.startAndRewrite(
            { EchoServer() }, listOf(placeholderVideo())
        )
        try {
            assertFalse(
                first.single().videoUrl == second.single().videoUrl
            )
            // Session end / source switch releases by link set.
            LocalProxyServers.releaseForLinks(
                listOf(
                    VideoLink(
                        url = first.single().videoUrl,
                        quality = "1080p"
                    )
                )
            )
            // The other session (e.g. prefetched next episode)
            // still serves.
            val body = fetch(second.single().videoUrl)
            assertEquals("proxied:/stream.m3u8", body)
        } finally {
            LocalProxyServers.releaseForVideos(first)
            LocalProxyServers.releaseForVideos(second)
        }
    }

    @Test
    fun `shared server instance is refcounted across claims`() {
        val shared = EchoServer()
        val playing = LocalProxyServers.startAndRewrite(
            { shared }, listOf(placeholderVideo())
        )
        val prefetched = LocalProxyServers.startAndRewrite(
            { shared }, listOf(placeholderVideo())
        )
        try {
            assertEquals(
                playing.single().videoUrl,
                prefetched.single().videoUrl
            )
            // Disposing the playing session drops one claim;
            // the prefetch keeps the server alive.
            LocalProxyServers.releaseForVideos(playing)
            assertTrue(shared.isAlive)
        } finally {
            LocalProxyServers.releaseForVideos(prefetched)
        }
        assertFalse(shared.isAlive)
    }
}
