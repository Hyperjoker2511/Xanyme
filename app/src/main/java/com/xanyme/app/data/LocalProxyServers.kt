package com.xanyme.app.data

import eu.kanade.tachiyomi.animesource.model.HttpServer
import eu.kanade.tachiyomi.animesource.model.Video
import fi.iki.elonen.NanoHTTPD

/**
 * Host side of the extensions-lib local proxy contract
 * ([HttpServer], lib 17 / Animiru): a source that needs to
 * proxy its streams returns video / subtitle / audio URLs
 * built on [HttpServer.PLACEHOLDER_URL] (`http://localhost:1`)
 * and hands the app a server from
 * `AnimeHttpSource.createHttpServer()`. The app starts that
 * server on its ephemeral port, rewrites the placeholder to
 * the server's real [HttpServer.url], and keeps it alive for
 * exactly as long as the rewritten URLs are in use.
 *
 * Lifecycle, by caller:
 *  - Playback: [ExtensionBridge.videos] starts + rewrites;
 *    PlayerCore releases by URL when the session ends
 *    (dispose), when the link set is replaced (source switch,
 *    cross-source failover, retry), and NextLinkHolder
 *    releases a prefetched set it overwrites. A prefetched
 *    next episode carries its OWN lease (its own port), so
 *    disposing the playing episode never stops it.
 *  - Downloads: the lease is deliberately left running —
 *    the stored row points at the rewritten localhost URL
 *    and the download may run long after resolution. It
 *    dies with the process; a row that outlives the process
 *    re-resolves through the bridge (DownloadEngine), which
 *    starts a fresh server.
 *  - Source self-test: released after the playable check.
 *
 * Failure shape: no placeholder, no server offered, or a
 * server that throws on create/start all return the videos
 * UNCHANGED — a proxy source then fails exactly as it did
 * before this wiring, and a direct-URL source never pays
 * for a server it does not use.
 */
object LocalProxyServers {

    private class Lease(val server: HttpServer, val url: String)

    private val leases = mutableListOf<Lease>()

    /** Live leases (diagnostics / tests). */
    internal val activeCount: Int
        @Synchronized get() = leases.size

    /**
     * If any of [videos] carries the placeholder in its video,
     * subtitle or audio URL, create + start a server via
     * [createServer] and return copies with the placeholder
     * replaced by the server's URL. Otherwise [videos] as-is.
     */
    fun startAndRewrite(
        createServer: () -> HttpServer?,
        videos: List<Video>
    ): List<Video> {
        if (videos.none { it.hasPlaceholder() }) return videos
        val server = try {
            createServer()
        } catch (t: Throwable) {
            null
        } ?: return videos
        val url = try {
            if (!server.isAlive) {
                // Daemon threads: a leaked lease (download road)
                // must never hold the process open.
                server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
            }
            server.url.takeIf { server.listeningPort > 0 }
        } catch (t: Throwable) {
            null
        }
        if (url == null) {
            runCatching { server.stop() }
            return videos
        }
        synchronized(this) { leases += Lease(server, url) }
        return videos.map { video ->
            if (!video.hasPlaceholder()) {
                video
            } else {
                VideoAbiCompat.carryVideoState(video, video.copy(
                    videoUrl = video.videoUrl.replace(
                        HttpServer.PLACEHOLDER_URL, url
                    ),
                    subtitleTracks = video.subtitleTracks.map { track ->
                        track.copy(
                            url = track.url.replace(
                                HttpServer.PLACEHOLDER_URL, url
                            )
                        )
                    },
                    audioTracks = video.audioTracks.map { track ->
                        track.copy(
                            url = track.url.replace(
                                HttpServer.PLACEHOLDER_URL, url
                            )
                        )
                    }
                ))
            }
        }
    }

    private fun Video.hasPlaceholder(): Boolean =
        HttpServer.PLACEHOLDER_URL in videoUrl ||
            subtitleTracks.any { HttpServer.PLACEHOLDER_URL in it.url } ||
            audioTracks.any { HttpServer.PLACEHOLDER_URL in it.url }

    /**
     * Release ONE claim on every lease whose server URL
     * appears in [urls] (a replaced link set, a disposed
     * player session, an overwritten prefetch), stopping a
     * server only when its last claim goes. Claims are
     * per-resolution: if an extension hands back the same
     * server instance for the playing episode and its
     * prefetched next episode, disposing the playing core
     * drops one claim and the prefetch keeps the server.
     * URLs naming no lease — every direct-URL source — are
     * a no-op.
     */
    fun releaseForUrls(urls: Collection<String>) {
        if (urls.isEmpty()) return
        val doomed = synchronized(this) {
            val claimedUrls = leases.map { it.url }.distinct()
                .filter { serverUrl ->
                    urls.any { it.containsServerUrl(serverUrl) }
                }
            val stopped = mutableListOf<Lease>()
            for (serverUrl in claimedUrls) {
                val claim = leases.firstOrNull { it.url == serverUrl }
                    ?: continue
                leases.remove(claim)
                if (leases.none { it.url == serverUrl }) {
                    stopped += claim
                }
            }
            stopped
        }
        doomed.forEach { runCatching { it.server.stop() } }
    }

    /** [releaseForUrls] over a resolved video list. */
    fun releaseForVideos(videos: List<Video>) {
        releaseForUrls(
            videos.flatMap { video ->
                listOf(video.videoUrl) +
                    video.subtitleTracks.map { it.url } +
                    video.audioTracks.map { it.url }
            }
        )
    }

    /** [releaseForUrls] over a player link set. */
    fun releaseForLinks(links: List<VideoLink>) {
        releaseForUrls(
            links.flatMap { link ->
                listOf(link.url) +
                    link.subtitleUrls.map { it.second } +
                    link.audioUrls.map { it.second }
            }
        )
    }

    /**
     * True when [serverUrl] occurs in this URL as a whole
     * authority — the character after the port must not be a
     * digit, so `localhost:5432` never matches a URL naming
     * `localhost:54321`. The placeholder may sit mid-URL
     * (a proxy path in a query value), so this is a contains
     * check, not a prefix check.
     */
    private fun String.containsServerUrl(serverUrl: String): Boolean {
        var from = 0
        while (true) {
            val at = indexOf(serverUrl, from)
            if (at < 0) return false
            val after = getOrNull(at + serverUrl.length)
            if (after == null || !after.isDigit()) return true
            from = at + 1
        }
    }
}
