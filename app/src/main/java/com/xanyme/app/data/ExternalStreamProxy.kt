package com.xanyme.app.data

import fi.iki.elonen.NanoHTTPD
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response as OkResponse
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.SequenceInputStream
import java.net.InetAddress
import java.net.URI
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Local HTTP proxy for the external-player handoff (row 191,
 * owner: Hunter x Hunter MKissa/ReANIME opened in VLC as a
 * black screen with the cone — audio-less, picture-less,
 * no error).
 *
 * Why the direct handoff goes black on those streams, all
 * three legs at once:
 *  1. The HLS marker lives only in the QUERY (`?t.m3u8`),
 *     so the old path-only MIME guess handed VLC a video wildcard
 *     for a playlist. (ExternalPlayer now reuses
 *     [StreamTyping], which reads the query too.)
 *  2. The hoster refuses without the source's Referer /
 *     User-Agent. Those rode only in MX Player's "headers"
 *     extra, which VLC ignores — so VLC's own fetch was
 *     refused and it sat on the cone.
 *  3. Credential-shaped headers are (rightly) never shared
 *     with another app, so a stream that needs them could
 *     never play there directly either.
 *
 * The fix that covers all three without leaking anything:
 * Xanyme itself fetches the stream — with the link's
 * headers, exactly as the internal player does — and
 * re-serves it on 127.0.0.1 under an unguessable
 * per-handoff token. The other player gets a plain
 * localhost URL with a truthful extension
 * (`stream.m3u8` / `stream.mp4`); playlists are rewritten
 * so every variant, key, map and segment also comes back
 * through the proxy with the headers applied. Nothing
 * credential-shaped ever rides the intent: the token in
 * the URL is the only secret the other app sees, it dies
 * with the handoff, and the server binds loopback only.
 *
 * SSRF / credential-leak guard (reviewer P1): a playlist
 * names its own variant/segment/key URLs, and the token
 * holder can ask for any encoded target — so an upstream
 * (or a hostile playlist) must not be able to aim this
 * proxy at the LAN or harvest the link's credentials:
 *  - Credential-shaped headers (Authorization, Cookie,
 *    token/secret/… — [isCredentialHeader]) are sent ONLY
 *    to the original link's host, plus a host an original-
 *    host fetch redirected to (the signed-CDN road; the
 *    trust follows that redirect chain and no other).
 *    Referer / User-Agent / Origin style headers still
 *    ride wider — hosters check them on segment CDNs.
 *  - Private / loopback / link-local / reserved targets
 *    are refused outright, by literal, by local hostname
 *    shape, and by DNS answer — unless the target host IS
 *    the original link's host (a source the viewer
 *    themselves pointed at their LAN stays playable).
 *  - Redirects are followed by hand ([executeGuarded]),
 *    never by OkHttp, so every hop re-runs both checks;
 *    OkHttp's own follow would carry Cookie & friends
 *    cross-host (it strips only Authorization).
 *
 * Format sniffing (reviewer P1): the URL does not decide
 * what a body is. Content-Type and the first bytes
 * (`#EXTM3U` / `<MPD`) are sniffed on every fetch,
 * whatever the URL claims: an extension-less variant
 * serving a playlist is rewritten like any playlist, and
 * a DASH manifest is refused by sniff even at an
 * extension-less or `.mp4`-shaped URL (its segment
 * templates would resolve dead against loopback).
 * Extension-less variant/rendition playlist URLs are
 * named `stream.m3u8` in the rewrite so a player typing
 * by extension sees a playlist, not a mystery file.
 *
 * Which streams are proxied is decided per target player
 * in [ExternalPlayer.shouldProxy]: HLS always proxies for
 * a player that cannot take headers (VLC ignores the MX
 * headers extra and loses the browser UA / DoH fetch),
 * while a confirmed header-capable MX-family player may
 * go direct when every header is on the shareable
 * allowlist. [needsProxy] remains the header/format-shape
 * half of that decision.
 *
 * Lifecycle: one proxy at a time, owned by [ExternalPlayer]
 * (start on handoff, stop on return / blocked / player
 * dispose / next handoff). Daemon threads, so a leaked
 * lease can never hold the process open.
 */
object ExternalStreamProxy {

    private var server: ProxyServer? = null

    /** True while a handoff proxy is serving. */
    @Synchronized
    fun isRunning(): Boolean = server?.isAlive == true

    /**
     * Does this link need the proxy to have any chance in
     * another player? Yes when the direct handoff would
     * lose something the stream needs:
     *  - any SOURCE header beyond the app's own UA
     *    (Referer/custom UA/Origin are refused
     *    by hosters without them, and only MX reads the
     *    headers extra — VLC/mpv/Just Player do not), or
     *  - the format is declared only in the query
     *    ([StreamTyping] territory: extension-less path),
     *    so players typing by path see a mystery file, or
     *  - the path carries no recognisable video extension
     *    at all (extension-less segment/playlist hosts).
     * A clean `.mp4`/`.m3u8`/… path with no headers goes
     * direct, exactly as before.
     */
    // The app's own User-Agent, added to every link by the
    // player whether the source asked for it or not. It is
    // NOT a source header: counting it made needsProxy true
    // for every stream, so clean DASH/HLS that VLC plays
    // directly was forced through the proxy (and DASH
    // segment templates died against loopback).
    private const val APP_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"

    fun needsProxy(link: VideoLink): Boolean {
        // Only headers the SOURCE actually needs beyond the
        // app UA: a different UA, Referer, Origin, Cookie…
        val sourceHeaders = link.headers.filter { (name, value) ->
            name.isNotBlank() && value.isNotBlank() &&
                !(name.equals("User-Agent", ignoreCase = true) &&
                    value.trim() == APP_USER_AGENT)
        }
        if (sourceHeaders.isNotEmpty()) {
            return true
        }
        val path = link.url.substringBefore('?')
            .substringBefore('#').lowercase()
        val ext = path.substringAfterLast('.', "")
        if (ext in KNOWN_EXTS && StreamTyping.explicitMime(link.url) == null) {
            return false
        }
        if (ext in KNOWN_EXTS &&
            (path.endsWith(".m3u8") || path.endsWith(".mpd"))
        ) {
            return false
        }
        return true
    }

    private val KNOWN_EXTS = setOf(
        "m3u8", "mpd", "mp4", "m4v", "mkv", "webm", "ts",
        "avi", "mov", "flv", "wmv", "3gp"
    )

    /**
     * Start serving [link] and return the localhost URL to
     * hand the other player, or null when the server could
     * not start (caller then falls back plainly — never a
     * knowingly-black direct handoff). Any previous proxy
     * is stopped first: one handoff at a time.
     * [playlistHint] is the preflight sniff's verdict: the
     * body IS a playlist whatever the URL shape, so the
     * handed-over name says `stream.m3u8`.
     */
    @Synchronized
    fun start(
        link: VideoLink,
        playlistHint: Boolean = false,
        preferredAudioLang: String = "",
        preferredSubLang: String = "",
        serverLinks: List<VideoLink> = emptyList(),
        durationMs: Long = 0L,
        resumeMs: Long = 0L,
        subtitlesOff: Boolean = false
    ): String? {
        stopLocked()
        val token = UUID.randomUUID().toString().replace("-", "")
        val srv = ProxyServer(
            token, link.url, link.headers,
            preferredAudioLang = preferredAudioLang,
            preferredSubLang = preferredSubLang,
            extraAudio = link.audioUrls,
            extraSubs = link.subtitleUrls,
            siblingVariants = link.siblingVariants,
            chosenLabel = link.resolution?.let { "${it}p" }
                ?: link.quality,
            serverLinks = serverLinks,
            durationMs = durationMs,
            resumeMs = resumeMs,
            subtitlesOff = subtitlesOff,
            borrowedSubHeaders = link.borrowedSubtitleHeaders
        )
        // Bounded threads (low-end box): NanoHTTPD's default
        // runner is an unbounded cached pool — a player
        // opening many parallel segment connections could
        // spawn threads without limit on a 2 GB TV. Six
        // workers: the old four starved when a player held
        // keep-alive connections open for master + variant +
        // audio + segments at once; playlist/HEAD/error
        // answers close their connection (see serve), so
        // six bounded workers cannot be pinned by idle
        // keep-alives. Extra connections queue, never spawn.
        srv.setAsyncRunner(BoundedRunner())
        return try {
            srv.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
            if (srv.listeningPort <= 0) {
                runCatching { srv.stop() }
                null
            } else {
                server = srv
                srv.proxyUrl(
                    link.url,
                    if (link.audioUrls.isNotEmpty() ||
                        link.subtitleUrls.isNotEmpty() ||
                        link.siblingVariants.isNotEmpty()
                    ) "master.m3u8"
                    else if (playlistHint) "stream.m3u8"
                    else proxyFileName(link.url)
                )
            }
        } catch (t: Throwable) {
            runCatching { srv.stop() }
            null
        }
    }

    /** Stop serving (return / blocked / dispose / replace). */
    @Synchronized
    fun stop() = stopLocked()

    /** The running server's URL for [target] under
     *  [fileName] — used after preflight sniffing proves a
     *  playlist whose handed-over name must say stream.m3u8
     *  even though the proxy started before the sniff. */
    @Synchronized
    fun currentUrl(target: String, fileName: String): String? =
        server?.proxyUrl(target, fileName)

    /** VLC single-item playlist (1.22.42): ONE item
     *  (the chosen server) with the chosen separate
     *  audio file as input-slave. The old every-server
     *  playlist swallowed the resume position and
     *  multiplied the shape VLC had to accept. */
    @Synchronized
    fun singleItemPlaylistUrl(audioUrl: String): String? =
        server?.singleItemUrl(audioUrl)

    /** Serve [file] (the chosen subtitle) on loopback and
     *  return its URL, or null when no proxy is running.
     *  VLC's subtitles_location is a plain String path/URL
     *  handed to libVLC's slave loader: a content:// URI
     *  string carries no grant libVLC can use (the grant
     *  rides ClipData, which VLC never reads for this
     *  extra), so the subtitle silently never appears —
     *  picture plays, no text, soft sub and dub alike.
     *  A loopback http URL is the one shape every VLC
     *  build opens; the content-URI grant still rides
     *  in "subs" for MX-family. */
    @Synchronized
    fun registerSubtitle(file: File): String? =
        server?.subtitleUrl(file)

    /**
     * Start a subtitle-only loopback server for [file]
     * and return its URL, or null when it cannot start.
     * The direct-video road (clean MP4/MKV, DASH, a local
     * download) runs no stream proxy, but VLC still needs
     * its chosen subtitle over http (see above) — before
     * this, those roads handed VLC the content URI string
     * and subtitles were invisible while the picture
     * played. The server serves ONLY that one file: the
     * /p/ stream road is closed in this mode. Same
     * lifecycle as the stream proxy (stop on return /
     * blocked / dispose via [stop]).
     */
    @Synchronized
    fun startSubtitleOnly(file: File): String? {
        stopLocked()
        val token = UUID.randomUUID().toString().replace("-", "")
        val srv = ProxyServer(
            token, "", emptyMap(), subtitleOnly = true
        )
        srv.setAsyncRunner(BoundedRunner())
        return try {
            srv.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
            if (srv.listeningPort <= 0) {
                runCatching { srv.stop() }
                null
            } else {
                server = srv
                srv.subtitleUrl(file)
            }
        } catch (t: Throwable) {
            runCatching { srv.stop() }
            null
        }
    }

    /** Sanitized proxy diagnostics for the return note:
     *  request count + last status/kind ONLY — never a
     *  URL, token, header or exception text. */
    @Synchronized
    fun diagnostics(): String =
        server?.diagnostics()
            ?: "proxyRequests=0 lastStatus=0 lastKind=none"

    /** Media segments actually served (preflight counts
     *  too — callers snapshot a baseline at launch). A
     *  return with no new segment is a bounce, however
     *  long the other player's loading screen sat. */
    @Synchronized
    fun segmentRequestCount(): Int =
        server?.segmentRequests() ?: 0

    private fun stopLocked() {
        server?.let { runCatching { it.stop() } }
        server = null
    }

    // ── pure helpers (contract-tested) ─────────────────────

    internal fun encodeTarget(url: String): String =
        Base64.getUrlEncoder().withoutPadding()
            .encodeToString(url.toByteArray(Charsets.UTF_8))

    internal fun decodeTarget(encoded: String): String? = try {
        String(
            Base64.getUrlDecoder().decode(encoded),
            Charsets.UTF_8
        ).takeIf {
            it.startsWith("http://", ignoreCase = true) ||
                it.startsWith("https://", ignoreCase = true)
        }
    } catch (t: Throwable) {
        null
    }

    /** Truthful file name for a proxied target, so a player
     *  typing by extension sees the real format even when
     *  the upstream URL hides it in the query. */
    internal fun proxyFileName(url: String): String {
        val typed = StreamTyping.explicitMime(url)
        val path = url.substringBefore('?').substringBefore('#')
        val ext = path.substringAfterLast('.', "").lowercase()
        return when {
            typed == androidx.media3.common.MimeTypes.APPLICATION_M3U8 ||
                ext == "m3u8" -> "stream.m3u8"
            typed == androidx.media3.common.MimeTypes.APPLICATION_MPD ||
                ext == "mpd" -> "stream.mpd"
            ext in KNOWN_EXTS -> "stream.$ext"
            ext in setOf(
                "vtt", "srt", "ass", "ssa", "ttml",
                "aac", "mp3", "m4a", "opus", "flac"
            ) -> "stream.$ext"
            else -> "stream.mp4"
        }
    }

    /** File name for a playlist's variant/rendition URI:
     *  by HLS construction it IS a playlist, so an
     *  extension-less (or unknown-extension) variant is
     *  named `stream.m3u8` — the old `stream.mp4` default
     *  made players type a playlist as a movie file. A
     *  variant that honestly names a known extension
     *  keeps it. */
    internal fun proxyVariantFileName(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        val ext = path.substringAfterLast('.', "").lowercase()
        return if (ext in KNOWN_EXTS ||
            StreamTyping.explicitMime(url) != null
        ) {
            proxyFileName(url)
        } else {
            "stream.m3u8"
        }
    }

    internal fun isPlaylistUrl(url: String): Boolean =
        StreamTyping.explicitMime(url) ==
            androidx.media3.common.MimeTypes.APPLICATION_M3U8 ||
            url.substringBefore('?').substringBefore('#')
                .lowercase().endsWith(".m3u8")

    /** What a fetched body actually is, by Content-Type
     *  and first bytes — never by URL shape. */
    internal enum class SniffKind { HLS, DASH, OTHER }

    internal fun sniffKind(
        contentType: String?,
        head: ByteArray
    ): SniffKind {
        // First bytes win over the declared type: hosters
        // lie in both directions (the image/jpeg playlist,
        // the mpegurl-typed error page).
        val text = String(head, Charsets.UTF_8)
            .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (text.startsWith("#EXTM3U", ignoreCase = true)) {
            return SniffKind.HLS
        }
        if (text.startsWith("<") &&
            Regex("""<MPD[\s>]""").containsMatchIn(text)
        ) {
            return SniffKind.DASH
        }
        val type = contentType?.substringBefore(';')
            ?.trim()?.lowercase().orEmpty()
        return when {
            type.contains("dash+xml") -> SniffKind.DASH
            type.contains("mpegurl") -> SniffKind.HLS
            else -> SniffKind.OTHER
        }
    }

    /**
     * Credential-shaped header? The ONE definition, shared
     * with [ExternalPlayer]'s intent header filter: these
     * never ride to another app, and through this proxy
     * they travel only to the original link's host (plus
     * its redirect chain — see [executeGuarded]).
     */
    internal fun isCredentialHeader(name: String, value: String): Boolean {
        val lower = name.trim().lowercase()
        return lower == "authorization" ||
            lower == "proxy-authorization" ||
            lower == "cookie" ||
            lower == "set-cookie" ||
            lower == "auth" ||
            lower.startsWith("x-auth") ||
            "token" in lower ||
            "secret" in lower ||
            "password" in lower ||
            "passwd" in lower ||
            "api-key" in lower ||
            "apikey" in lower ||
            "session" in lower ||
            "credential" in lower ||
            "private" in lower ||
            value.startsWith("Bearer ", ignoreCase = true) ||
            value.startsWith("Basic ", ignoreCase = true)
    }

    /** Canonical host of an http(s) URL, or null. OkHttp's
     *  parser canonicalises numeric host forms
     *  (0x7f000001, 2130706433) to dotted quad, so the
     *  private-range checks below see the real address. */
    internal fun hostOf(url: String): String? =
        url.trim().toHttpUrlOrNull()?.host?.lowercase()

    private fun isIpLiteral(host: String): Boolean =
        host.contains(':') ||
            host.all { it.isDigit() || it == '.' }

    /** Private / loopback / link-local / reserved address,
     *  by raw bytes so ULA, CGNAT, documentation and
     *  v4-mapped forms are all covered, not just what
     *  [InetAddress.isSiteLocalAddress] knows. */
    internal fun isPrivateAddress(address: InetAddress): Boolean {
        if (address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isMulticastAddress ||
            address.isAnyLocalAddress ||
            address.isSiteLocalAddress
        ) {
            return true
        }
        val b = address.address
        fun u(i: Int) = b[i].toInt() and 0xFF
        return when (b.size) {
            4 -> isPrivateIpv4(u(0), u(1), u(2))
            16 -> {
                // ::ffff:a.b.c.d — judge the embedded IPv4.
                val mapped = (0 until 10).all { b[it] == 0.toByte() } &&
                    u(10) == 0xFF && u(11) == 0xFF
                when {
                    mapped -> isPrivateIpv4(u(12), u(13), u(14))
                    u(0) == 0xFC || u(0) == 0xFD -> true // ULA
                    u(0) == 0xFE && (u(1) and 0xC0) == 0x80 -> true
                    u(0) == 0xFF -> true // multicast
                    u(0) == 0x20 && u(1) == 0x01 &&
                        u(2) == 0x0D && u(3) == 0xB8 -> true // doc
                    b.all { it == 0.toByte() } -> true // ::
                    else -> false
                }
            }
            else -> true
        }
    }

    // 198.18/15 (benchmarking) is deliberately absent:
    // fake-IP VPN DNS answers every public host from
    // that range, and it is not a LAN target.
    private fun isPrivateIpv4(a: Int, b: Int, c: Int): Boolean =
        a == 0 || a == 10 || a == 127 ||
            (a == 100 && b in 64..127) || // CGNAT
            (a == 169 && b == 254) || // link-local
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 0 && c == 0) ||
            (a == 192 && b == 0 && c == 2) || // documentation
            (a == 192 && b == 168) ||
            (a == 198 && b == 51 && c == 100) ||
            (a == 203 && b == 0 && c == 113) ||
            a >= 224 // multicast + reserved + broadcast

    /**
     * Is this host private/loopback by its own shape —
     * IP literal in a private range, localhost / mDNS /
     * intranet name, or a single-label name (no public
     * stream host is single-label; `2130706433`-style
     * numeric forms land here too if uncanonicalised)?
     * No DNS here; [isBlockedByDns] covers names that
     * resolve private.
     */
    internal fun isPrivateOrLoopbackHost(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        if (h.isEmpty()) return true
        if (h == "localhost" ||
            h.endsWith(".localhost") ||
            h.endsWith(".local") ||
            h.endsWith(".internal") ||
            '.' !in h
        ) {
            return true
        }
        if (isIpLiteral(h)) {
            val address = try {
                InetAddress.getByName(h)
            } catch (t: Throwable) {
                return true
            }
            return isPrivateAddress(address)
        }
        return false
    }

    /**
     * May the proxy fetch [url] at all? Only http(s), and
     * never a private/loopback target — unless its host
     * IS [originalHost], the link the viewer/source
     * themselves handed over.
     */
    internal fun isBlockedTarget(
        url: String,
        originalHost: String?
    ): Boolean {
        val host = hostOf(url) ?: return true
        if (host == originalHost) return false
        return isPrivateOrLoopbackHost(host)
    }

    // Allowed DNS verdicts, cached briefly per host: a
    // segment CDN is resolved once, not per segment.
    // Blocked verdicts are never cached — a transient
    // resolver failure must not blacklist a host.
    private val dnsAllowedUntil =
        ConcurrentHashMap<String, Long>()

    /**
     * Does [host] resolve to a private/loopback address
     * (DNS rebinding shape: a public name pointing into
     * the LAN)? Resolved through the CLIENT's resolver —
     * the app default is DoH, and system DNS here may be
     * poisoned or dead, which must not false-block a
     * stream the client itself could fetch. The original
     * host is exempt, as in [isBlockedTarget]. An
     * unresolvable host blocks — the fetch would fail
     * anyway. Note the residual TOCTOU: OkHttp
     * re-resolves at connect; this check stops the plain
     * rebinding answer, it does not pin.
     */
    internal fun isBlockedByDns(
        client: OkHttpClient,
        host: String,
        originalHost: String?
    ): Boolean {
        val h = host.lowercase()
        if (h == originalHost || isIpLiteral(h)) return false
        val now = System.currentTimeMillis()
        if ((dnsAllowedUntil[h] ?: 0L) > now) return false
        val blocked = try {
            client.dns.lookup(h)
                .any { isPrivateAddress(it) }
        } catch (t: Throwable) {
            true
        }
        if (!blocked) {
            dnsAllowedUntil[h] = now + DNS_ALLOWED_TTL_MS
        }
        return blocked
    }

    private const val DNS_ALLOWED_TTL_MS = 5 * 60 * 1000L

    /**
     * The link headers that may travel to [host]:
     * Referer/User-Agent/Origin style headers ride wider
     * (segment CDNs check them), credential-shaped ones
     * only when [host] is in [credentialHosts] — the
     * original link's host plus its redirect chain.
     * Host/Range/Accept-Encoding never ride (the request
     * line, the seek and OkHttp's own gzip own those).
     */
    internal fun headersForHost(
        headers: Map<String, String>,
        host: String?,
        credentialHosts: Set<String>
    ): List<Pair<String, String>> {
        val trusted = host != null &&
            host.lowercase() in credentialHosts
        return headers.mapNotNull { (rawName, rawValue) ->
            val name = rawName.trim()
            val value = rawValue.trim()
            when {
                name.isEmpty() || value.isEmpty() -> null
                !name.all {
                    it.isLetterOrDigit() || it == '-' || it == '_'
                } -> null
                value.any { it == '\r' || it == '\n' } -> null
                name.equals("host", ignoreCase = true) ||
                    name.equals("range", ignoreCase = true) ||
                    name.equals("accept-encoding", ignoreCase = true) -> null
                !trusted && isCredentialHeader(name, value) -> null
                else -> name to value
            }
        }
    }

    /**
     * Fetch [url] under the SSRF/credential guard,
     * following redirects BY HAND (max 5) so every hop
     * re-runs the private-target block and the credential
     * filter. A redirect FROM a credential-trusted host
     * extends trust to the redirect target (the signed
     * CDN the original host itself sent us to); a redirect
     * from anywhere else grants nothing. Returns the final
     * response (caller closes it), or null when a hop was
     * blocked / unparseable / redirect-exhausted.
     * Shared by the proxy fetch, the handoff preflight
     * and subtitle download — one guard, every road.
     */
    internal fun executeGuarded(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>,
        originalHost: String?,
        credentialHosts: MutableSet<String>,
        range: String? = null,
        headOnly: Boolean = false,
        // Total-call bound (reviewer P1, timeout honesty):
        // execute() blocks its thread and coroutine
        // cancellation cannot interrupt it; connect/read
        // timeouts bound only IDLE gaps, so a slow-drip
        // upstream could hold the call forever. A positive
        // [callTimeoutMs] is the real total bound, body
        // read included. 0 = no total bound, ONLY for
        // streaming segment fetches whose body legitimately
        // outlives any fixed cap; head/preflight fetches
        // are bounded by default below.
        callTimeoutMs: Long = 0L
    ): OkResponse? {
        val effectiveCallTimeoutMs = when {
            callTimeoutMs > 0L -> callTimeoutMs
            headOnly -> 30_000L
            else -> 0L
        }
        val noFollow = client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .apply {
                if (effectiveCallTimeoutMs > 0L) {
                    callTimeout(
                        effectiveCallTimeoutMs,
                        java.util.concurrent.TimeUnit.MILLISECONDS
                    )
                }
            }
            // No inherited cookie jar: the shared client's
            // jar would silently attach stored cookies to
            // playlist-named hosts. The link's explicit
            // headers, filtered per host, are the only
            // credential channel on this road.
            .cookieJar(CookieJar.NO_COOKIES)
            .build()
        var current = url.trim()
        var rangeHeader = range
        var hops = 0
        while (true) {
            val host = hostOf(current) ?: return null
            if (isBlockedTarget(current, originalHost) ||
                isBlockedByDns(noFollow, host, originalHost)
            ) {
                return null
            }
            val request = Request.Builder().url(current).apply {
                for ((name, value) in headersForHost(
                    headers, host, credentialHosts
                )) {
                    header(name, value)
                }
                rangeHeader?.let { header("Range", it) }
                if (headOnly) head()
            }.build()
            val response = noFollow.newCall(request).execute()
            if (response.code !in REDIRECT_CODES) return response
            val location = response.header("Location")
            runCatching { response.close() }
            if (location.isNullOrBlank() || hops >= 5) return null
            val next = resolve(current, location) ?: return null
            val nextHost = hostOf(next) ?: return null
            // Trust follows the chain only from a trusted
            // host: original -> signed CDN keeps credentials;
            // playlist-named host -> anywhere grants none.
            if (host in credentialHosts) {
                credentialHosts += nextHost
            }
            if (response.code == 303) rangeHeader = null
            current = next
            hops++
        }
    }

    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    /**
     * Rewrite an HLS playlist so every URI it names —
     * variant/segment lines and URI="…" attributes
     * (EXT-X-KEY / EXT-X-MEDIA / EXT-X-MAP /
     * EXT-X-I-FRAME-STREAM-INF) — resolves against the
     * playlist's own URL and comes back through [proxyFor].
     * Variant lines (after EXT-X-STREAM-INF) and rendition
     * URIs (EXT-X-MEDIA / EXT-X-I-FRAME-STREAM-INF) are
     * playlists by construction and route through
     * [proxyForVariant] when given, so extension-less
     * variants get the `stream.m3u8` name. Non-URI lines
     * pass through untouched.
     */
    /** ISO code for a rendition label, when the label
     *  names a known language or already is a code.
     *  VLC lists/selects renditions by LANGUAGE; a
     *  NAME-only rendition can be invisible there. */
    internal fun languageCodeOf(label: String): String? {
        val clean = label.substringBefore('[').trim()
            .lowercase()
        val bracket = Regex("\\[([a-zA-Z-]{2,8})\\]")
            .find(label)?.groupValues?.get(1)?.lowercase()
        if (bracket != null) return bracket
        val map = mapOf(
            "english" to "en", "hindi" to "hi",
            "japanese" to "ja", "tamil" to "ta",
            "telugu" to "te", "malayalam" to "ml",
            "kannada" to "kn", "bengali" to "bn",
            "spanish" to "es", "portuguese" to "pt",
            "french" to "fr", "german" to "de",
            "italian" to "it", "korean" to "ko",
            "chinese" to "zh", "arabic" to "ar",
            "russian" to "ru", "indonesian" to "id",
            "thai" to "th", "vietnamese" to "vi",
            "turkish" to "tr", "polish" to "pl",
            "dutch" to "nl", "urdu" to "ur",
            "marathi" to "mr", "punjabi" to "pa",
            "gujarati" to "gu", "odia" to "or",
            "assamese" to "as"
        )
        map.entries.firstOrNull { clean.contains(it.key) }
            ?.let { return it.value }
        return clean.takeIf {
            Regex("[a-z]{2,3}(-[a-z]{2})?").matches(it)
        }
    }

    internal fun mediaLine(
        type: String,
        group: String,
        label: String,
        isDefault: Boolean,
        uri: String,
        // Subtitles Off (1.22.42 reviewer P1): no
        // rendition may AUTOSELECT — VLC must not
        // turn subtitles back on by itself. The
        // renditions stay listed for a manual pick.
        autoSelect: Boolean = true
    ): String {
        fun esc(v: String) = v.replace("\"", "'")
        val lang = languageCodeOf(label)
        return "#EXT-X-MEDIA:TYPE=$type,GROUP-ID=\"$group\"," +
            "NAME=\"${esc(label)}\"," +
            (lang?.let { "LANGUAGE=\"$it\"," } ?: "") +
            (if (isDefault && autoSelect) {
                "DEFAULT=YES,AUTOSELECT=YES,"
            } else if (!autoSelect) {
                "DEFAULT=NO,AUTOSELECT=NO," +
                    if (type == "SUBTITLES") "FORCED=NO," else ""
            } else if (type == "SUBTITLES") {
                // Non-default renditions stay AUTOSELECT
                // so VLC lists them and can select by
                // language; DEFAULT alone names the
                // chosen one (owner: subs selectable
                // but never playing; reviewer P0
                // 1.22.40: AUTOSELECT=NO hid the rest).
                "DEFAULT=NO,AUTOSELECT=YES,FORCED=NO,"
            } else {
                "DEFAULT=NO,AUTOSELECT=YES,"
            }) +
            "URI=\"$uri\""
    }

    /**
     * Any subtitle file shape -> WebVTT for the HLS
     * subtitle segment VLC actually parses. WebVTT
     * passes (timestamp map added when missing — HLS
     * WebVTT without it can sit at a wrong offset);
     * SRT commas become dots; ASS/SSA Dialogue lines
     * become cues; TTML <p> cues keep their times.
     * Unknown shapes pass under a WEBVTT header rather
     * than failing the track outright.
     */
    internal fun subtitleToVtt(raw: String): String {
        val text = raw.trimStart('\uFEFF')
        val trimmed = text.trimStart()
        if (trimmed.startsWith("WEBVTT")) {
            return if (text.contains("X-TIMESTAMP-MAP")) {
                text
            } else {
                text.replaceFirst(
                    "WEBVTT",
                    "WEBVTT\nX-TIMESTAMP-MAP=" +
                        "MPEGTS:0,LOCAL:00:00:00.000"
                )
            }
        }
        if (trimmed.contains("[Events]") ||
            trimmed.lineSequence().any {
                it.startsWith("Dialogue:")
            }
        ) {
            fun assTime(t: String): String {
                val parts = t.trim().split(":", ".")
                if (parts.size != 4) return "00:00:00.000"
                val h = parts[0].toIntOrNull() ?: 0
                val m = parts[1].toIntOrNull() ?: 0
                val sec = parts[2].toIntOrNull() ?: 0
                val cs = (parts[3].toIntOrNull() ?: 0) * 10
                return "%02d:%02d:%02d.%03d"
                    .format(h, m, sec, cs)
            }
            val cues = StringBuilder(
                "WEBVTT\nX-TIMESTAMP-MAP=" +
                    "MPEGTS:0,LOCAL:00:00:00.000\n\n"
            )
            for (line in text.lineSequence()) {
                if (!line.startsWith("Dialogue:")) continue
                val fields = line.removePrefix("Dialogue:")
                    .split(",", limit = 10)
                if (fields.size < 10) continue
                val body = fields[9]
                    .replace(Regex("\\{[^}]*\\}"), "")
                    .replace("\\N", "\n")
                    .replace("\\n", "\n")
                    .trim()
                if (body.isBlank()) continue
                cues.append(assTime(fields[1]))
                    .append(" --> ")
                    .append(assTime(fields[2]))
                    .append("\n").append(body)
                    .append("\n\n")
            }
            return cues.toString()
        }
        if (trimmed.startsWith("<") &&
            trimmed.contains("<p", true)
        ) {
            fun ttmlTime(t: String): String {
                val v = t.trim().removeSuffix("s")
                val sec = v.toDoubleOrNull()
                if (sec != null) {
                    val total = (sec * 1000).toLong()
                    return "%02d:%02d:%02d.%03d".format(
                        total / 3600000,
                        (total / 60000) % 60,
                        (total / 1000) % 60,
                        total % 1000
                    )
                }
                return v.replace(',', '.')
            }
            val cues = StringBuilder(
                "WEBVTT\nX-TIMESTAMP-MAP=" +
                    "MPEGTS:0,LOCAL:00:00:00.000\n\n"
            )
            val re = Regex(
                "<p\\b[^>]*begin=\"([^\"]+)\"" +
                    "[^>]*end=\"([^\"]+)\"[^>]*>" +
                    "(.*?)</p>",
                setOf(
                    RegexOption.IGNORE_CASE,
                    RegexOption.DOT_MATCHES_ALL
                )
            )
            for (m in re.findAll(text)) {
                val body = m.groupValues[3]
                    .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("<[^>]+>"), "")
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .trim()
                if (body.isBlank()) continue
                cues.append(ttmlTime(m.groupValues[1]))
                    .append(" --> ")
                    .append(ttmlTime(m.groupValues[2]))
                    .append("\n").append(body)
                    .append("\n\n")
            }
            if (cues.length > 60) return cues.toString()
        }
        // SRT (or unknown): header + comma timestamps.
        return "WEBVTT\nX-TIMESTAMP-MAP=" +
            "MPEGTS:0,LOCAL:00:00:00.000\n\n" +
            text.replace(
                Regex("(\\d{2}:\\d{2}:\\d{2}),(\\d{3})"),
                "$1.$2"
            ).trim() + "\n"
    }

    /**
     * Start offset for a MEDIA playlist (1.22.41): the
     * exact place rides inside the playlist itself
     * (EXT-X-START), not only in the intent extra —
     * VLC opening a servers playlist, and HLS players
     * generally, ignore the position extra for playlist
     * items and started from zero mid-episode. Master
     * playlists pass untouched (each variant/media
     * playlist the proxy rewrites carries its own).
     * Any upstream EXT-X-START is replaced: the
     * viewer's place outranks the hoster's.
     * Pure, contract-tested.
     */
    internal fun withStartOffset(
        text: String,
        resumeMs: Long
    ): String {
        if (resumeMs <= 0L) return text
        val isMedia = text.contains("#EXTINF") &&
            !text.contains("#EXT-X-STREAM-INF")
        if (!isMedia) return text
        val offset = "#EXT-X-START:TIME-OFFSET=" +
            "%.3f".format(
                java.util.Locale.US, resumeMs / 1000.0
            ) + ",PRECISE=YES"
        val lines = text.lineSequence()
            .map { it.trimEnd('\r') }
            .filter { !it.startsWith("#EXT-X-START") }
            .toMutableList()
        // Insert AFTER #EXT-X-VERSION when present
        // (reviewer fix: the old walk inserted right
        // after #EXTM3U, before VERSION), else after
        // #EXTM3U, always before the first segment.
        val versionIdx = lines.indexOfFirst {
            it.startsWith("#EXT-X-VERSION")
        }
        val extm3uIdx = lines.indexOfFirst {
            it.startsWith("#EXTM3U")
        }
        val firstSegIdx = lines.indexOfFirst {
            it.startsWith("#EXTINF")
        }
        var insertAt = when {
            versionIdx >= 0 -> versionIdx + 1
            extm3uIdx >= 0 -> extm3uIdx + 1
            else -> 0
        }
        if (firstSegIdx >= 0 && insertAt > firstSegIdx) {
            insertAt = firstSegIdx
        }
        lines.add(insertAt, offset)
        return lines.joinToString("\n") +
            if (text.endsWith("\n")) "\n" else ""
    }

    internal fun rewritePlaylist(
        text: String,
        playlistUrl: String,
        proxyForVariant: ((String) -> String)? = null,
        subtitleRenditionUrl: String? = null,
        preferredAudioLang: String = "",
        preferredSubLang: String = "",
        extraAudio: List<Pair<String, String>> = emptyList(),
        extraSubs: List<Pair<String, String>> = emptyList(),
        proxyForTrack: ((String) -> String)? = null,
        proxyForSubTrack: ((String) -> String)? = null,
        resumeMs: Long = 0L,
        subtitlesOff: Boolean = false,
        proxyFor: (String) -> String
    ): String {
        val uriAttr = Regex("""URI="([^"]+)"""")
        fun attrOf(line: String, name: String): String? =
            Regex(name + "=\"([^\"]*)\"")
                .find(line)?.groupValues?.get(1)
        fun normName(value: String?): String =
            value?.lowercase()?.substringBefore("[")
                ?.trim().orEmpty()
        fun labelMatches(label: String, preferred: String): Boolean {
            val pref = preferred.trim()
            if (pref.isBlank() || label.isBlank()) return false
            val bare = label.substringBefore('[').trim()
            val labelCode = languageCodeOf(label)
            return label.equals(pref, true) ||
                label.contains(pref, true) ||
                (bare.isNotBlank() && pref.contains(bare, true)) ||
                (labelCode != null &&
                    labelCode == languageCodeOf(pref))
        }
        fun lineMatches(line: String, preferred: String): Boolean {
            val pref = preferred.trim()
            if (pref.isBlank()) return false
            val name = attrOf(line, "NAME").orEmpty()
            val lang = attrOf(line, "LANGUAGE").orEmpty()
            return labelMatches(name, pref) ||
                lang.equals(pref, true) ||
                (lang.isNotBlank() &&
                    lang.lowercase() == languageCodeOf(pref))
        }
        // Exactly one DEFAULT per type, and it is the
        // CHOSEN language (reviewer P0, 1.22.40): the old
        // merge demoted the injected chosen subtitle to
        // DEFAULT=NO,AUTOSELECT=NO, the embedded-only road
        // promoted the FIRST subtitle whatever language
        // was chosen, and one shared existing-names set
        // let an audio "Hindi" suppress a subtitle
        // "Hindi". Every non-default rendition stays
        // AUTOSELECT=YES so VLC still lists it and can
        // select it by language; DEFAULT alone names the
        // chosen one.
        fun withDefault(
            line: String,
            isDefault: Boolean,
            // Off (reviewer P1): subtitle renditions
            // get AUTOSELECT=NO so VLC cannot turn
            // subtitles back on by itself; they stay
            // listed for a manual pick in VLC.
            autoSelect: Boolean = true
        ): String {
            val auto = if (autoSelect) {
                "AUTOSELECT=YES"
            } else {
                "AUTOSELECT=NO"
            }
            var out = line.replace(
                Regex("""DEFAULT=(YES|NO)"""),
                if (isDefault && autoSelect) {
                    "DEFAULT=YES"
                } else {
                    "DEFAULT=NO"
                }
            ).replace(
                Regex("""AUTOSELECT=(YES|NO)"""),
                auto
            )
            if (!out.contains("DEFAULT=")) {
                out += if (isDefault && autoSelect) {
                    ",DEFAULT=YES"
                } else {
                    ",DEFAULT=NO"
                }
            }
            if (!out.contains("AUTOSELECT=")) {
                out += ",$auto"
            }
            return out
        }
        val extraAudioDedup = extraAudio.distinctBy {
            normName(it.first)
        }
        // Remembered Off (reviewer fix): no subtitle
        // rendition is promoted DEFAULT — embedded or
        // injected. Renditions stay listed/selectable
        // in VLC; Off only means none starts on.
        // Chosen subtitle file already rides as its
        // own DEFAULT rendition below; injecting the
        // same language again from extraSubs made a
        // duplicate rendition VLC could pick instead
        // (1.22.42).
        val extraSubsDedup = if (subtitlesOff ||
            subtitleRenditionUrl != null
        ) {
            emptyList()
        } else {
            extraSubs.distinctBy { normName(it.first) }
        }
        val prefExtraAudioIdx = extraAudioDedup.indexOfFirst {
            labelMatches(it.first, preferredAudioLang)
        }
        val chosenExtraSubIdx = extraSubsDedup.indexOfFirst {
            labelMatches(it.first, preferredSubLang)
        }
        // The chosen subtitle file is injected below only
        // into a master that does not already carry our
        // group; only then do embedded subtitles all
        // demote for it.
        val willInjectChosenSub = !subtitlesOff &&
            subtitleRenditionUrl != null &&
            text.contains("#EXT-X-STREAM-INF") &&
            !text.contains("xanyme-subs")
        // Extra tracks only inject into a master; on a
        // media playlist they never land, so embedded
        // renditions keep their own default there.
        val isMaster = text.contains("#EXT-X-STREAM-INF")
        val extraAudioWillDefault = isMaster &&
            prefExtraAudioIdx >= 0
        val extraSubWillDefault = isMaster &&
            !willInjectChosenSub &&
            extraSubsDedup.isNotEmpty() &&
            (chosenExtraSubIdx >= 0 ||
                preferredSubLang.isBlank())
        val rawLines = text.lineSequence().toList()
        fun embeddedTarget(
            type: String,
            preferred: String,
            defaultElsewhere: Boolean
        ): Int {
            if (defaultElsewhere) return -1
            val idxs = rawLines.indices.filter { i ->
                val line = rawLines[i].trimEnd('\r')
                line.startsWith("#EXT-X-MEDIA") &&
                    line.contains("TYPE=$type")
            }
            if (idxs.isEmpty()) return -1
            return idxs.firstOrNull {
                lineMatches(rawLines[it], preferred)
            } ?: idxs.firstOrNull {
                rawLines[it].contains("DEFAULT=YES")
            } ?: idxs.first()
        }
        val embeddedAudioTarget = embeddedTarget(
            "AUDIO", preferredAudioLang, extraAudioWillDefault
        )
        val embeddedSubTarget = if (subtitlesOff) {
            -1
        } else {
            embeddedTarget(
                "SUBTITLES", preferredSubLang,
                willInjectChosenSub || extraSubWillDefault
            )
        }
        var nextLineIsVariant = false
        val rewritten = rawLines.withIndex()
            .joinToString("\n") { (index, raw) ->
            val line = raw.trimEnd('\r')
            when {
                line.isBlank() -> line
                line.startsWith("#") -> {
                    if (line.startsWith("#EXT-X-STREAM-INF")) {
                        nextLineIsVariant = true
                    }
                    // Embedded renditions: the chosen
                    // language (pre-scanned above, never
                    // simply the first line) is the one
                    // DEFAULT; the rest demote but stay
                    // AUTOSELECT. When a separate chosen
                    // track will be injected instead, all
                    // embedded lines demote here and the
                    // merge below re-promotes the embedded
                    // twin if that injection is deduped
                    // away against it.
                    val mediaLine = when {
                        line.startsWith("#EXT-X-MEDIA") &&
                            line.contains("TYPE=AUDIO") ->
                            withDefault(
                                line, index == embeddedAudioTarget
                            )
                        line.startsWith("#EXT-X-MEDIA") &&
                            line.contains("TYPE=SUBTITLES") ->
                            withDefault(
                                line,
                                index == embeddedSubTarget,
                                autoSelect = !subtitlesOff
                            )
                        else -> line
                    }
                    val rendition = line.startsWith("#EXT-X-MEDIA") ||
                        line.startsWith("#EXT-X-I-FRAME-STREAM-INF")
                    uriAttr.replace(mediaLine) { m ->
                        val resolved = resolve(playlistUrl, m.groupValues[1])
                        if (resolved == null) {
                            m.value
                        } else if (rendition && proxyForVariant != null) {
                            "URI=\"${proxyForVariant(resolved)}\""
                        } else {
                            "URI=\"${proxyFor(resolved)}\""
                        }
                    }
                }
                else -> {
                    val variant = nextLineIsVariant
                    nextLineIsVariant = false
                    resolve(playlistUrl, line.trim())?.let {
                        if (variant && proxyForVariant != null) {
                            proxyForVariant(it)
                        } else {
                            proxyFor(it)
                        }
                    } ?: line
                }
            }
        } + if (text.endsWith("\n")) "\n" else ""
        var out = rewritten
        // Chosen subtitle as a DEFAULT rendition of the
        // master (owner: VLC played soft/dub with no
        // subtitles — some VLC TV builds ignore the
        // subtitles_location slave for http HLS). The
        // rendition playlist serves the same chosen file
        // as WebVTT; the slave extra still rides too.
        if (!subtitlesOff &&
            subtitleRenditionUrl != null &&
            out.contains("#EXT-X-STREAM-INF") &&
            !out.contains("xanyme-subs")
        ) {
            // Attach to the group the variants ALREADY name
            // (1.22.34, ChatGPT defect verified): when a
            // variant carries SUBTITLES="existing", an
            // injected "xanyme-subs" group is referenced by
            // NO variant and VLC shows nothing. Inject
            // into the existing group instead; only a
            // master with no subtitle group gets ours,
            // attached to every variant below.
            val existingGroup = Regex(
                """SUBTITLES="([^"]+)""""
            ).find(out)?.groupValues?.get(1)
            val groupId = existingGroup ?: "xanyme-subs"
            val chosenName = preferredSubLang
                .takeIf { it.isNotBlank() } ?: "Subtitles"
            val chosenLang = languageCodeOf(chosenName)
            val media = "#EXT-X-MEDIA:TYPE=SUBTITLES," +
                "GROUP-ID=\"$groupId\"," +
                "NAME=\"${chosenName.replace("\"", "'")}\"," +
                (chosenLang?.let { "LANGUAGE=\"$it\"," }
                    ?: "") +
                "DEFAULT=YES,AUTOSELECT=YES,FORCED=NO," +
                "URI=\"$subtitleRenditionUrl\""
            out = out.lineSequence().joinToString("\n") { line ->
                when {
                    line.startsWith("#EXTM3U") ->
                        line + "\n" + media
                    line.startsWith("#EXT-X-STREAM-INF") &&
                        !line.contains("SUBTITLES=") ->
                        line + ",SUBTITLES=\"$groupId\""
                    else -> line
                }
            }
        }
        // Full-stream handoff (1.22.36, universal
        // 1.22.37): every separate audio/subtitle track
        // becomes a rendition in the master, selectable
        // inside VLC. Renditions carry LANGUAGE
        // (NAME-only renditions can be invisible in VLC)
        // and skip names the master already carries FOR
        // THAT TYPE (no duplicates, and an audio name
        // never suppresses a subtitle name). One group
        // per type only (1.22.39 dedupe: injecting into
        // every group multiplied VLC's track list);
        // variant attrs and existing renditions of that
        // type merge into it, so second-group tracks
        // stay reachable.
        if (out.contains("#EXT-X-STREAM-INF") &&
            (extraAudioDedup.isNotEmpty() ||
                extraSubsDedup.isNotEmpty())
        ) {
            fun groupsOf(attr: String): List<String> =
                Regex(attr + "=\"([^\"]+)\"").findAll(out)
                    .map { it.groupValues[1] }.distinct().toList()
            val audioGroup =
                groupsOf("AUDIO").firstOrNull() ?: "xanyme-audio"
            val subsGroup = groupsOf("SUBTITLES").firstOrNull()
                ?: "xanyme-subs-all"
            val outLines = out.lineSequence().toList()
            fun existingNames(type: String): Set<String> =
                outLines.filter {
                    it.startsWith("#EXT-X-MEDIA") &&
                        it.contains("TYPE=$type")
                }.map { normName(attrOf(it, "NAME")) }
                    .filter { it.isNotBlank() }.toSet()
            val existingAudioNames = existingNames("AUDIO")
            val existingSubNames = existingNames("SUBTITLES")
            val injectedAudio = extraAudioDedup.filter {
                normName(it.first) !in existingAudioNames
            }
            val injectedSubs = extraSubsDedup.filter {
                normName(it.first) !in existingSubNames
            }
            fun embeddedCount(type: String): Int =
                outLines.count {
                    it.startsWith("#EXT-X-MEDIA") &&
                        it.contains("TYPE=$type") &&
                        !(type == "SUBTITLES" &&
                            subtitleRenditionUrl != null &&
                            attrOf(it, "URI") ==
                            subtitleRenditionUrl)
                }
            // The injected DEFAULT, decided on what will
            // ACTUALLY be injected: a chosen track deduped
            // away against its embedded twin leaves the
            // twin to be promoted below, never zero
            // defaults and never two.
            var audioInjectedDefault = injectedAudio
                .indexOfFirst {
                    labelMatches(it.first, preferredAudioLang)
                }
            if (audioInjectedDefault < 0 &&
                injectedAudio.isNotEmpty() &&
                embeddedCount("AUDIO") == 0
            ) {
                audioInjectedDefault = 0
            }
            var subInjectedDefault = if (
                subtitleRenditionUrl != null
            ) {
                -1
            } else {
                injectedSubs.indexOfFirst {
                    labelMatches(it.first, preferredSubLang)
                }
            }
            if (subInjectedDefault < 0 &&
                !subtitlesOff &&
                subtitleRenditionUrl == null &&
                injectedSubs.isNotEmpty() &&
                (preferredSubLang.isBlank() ||
                    embeddedCount("SUBTITLES") == 0)
            ) {
                subInjectedDefault = 0
            }
            fun trackUri(url: String): String =
                if (isPlaylistUrl(url)) {
                    proxyForVariant?.invoke(url) ?: proxyFor(url)
                } else {
                    proxyForTrack?.invoke(url) ?: proxyFor(url)
                }
            fun subTrackUri(url: String): String =
                if (isPlaylistUrl(url)) {
                    proxyForVariant?.invoke(url) ?: proxyFor(url)
                } else {
                    // Subtitle files ride the subtrack
                    // road: the proxy serves them as a
                    // WebVTT HLS segment (raw SRT/ASS as
                    // an HLS segment never parsed in VLC).
                    proxyForSubTrack?.invoke(url)
                        ?: proxyForTrack?.invoke(url)
                        ?: proxyFor(url)
                }
            val media = buildString {
                injectedAudio.forEachIndexed { i, (label, url) ->
                    append(
                        mediaLine(
                            "AUDIO", audioGroup,
                            label.ifBlank { "Audio ${i + 1}" },
                            i == audioInjectedDefault,
                            trackUri(url)
                        )
                    )
                    append("\n")
                }
                injectedSubs.forEachIndexed { i, (label, url) ->
                    append(
                        mediaLine(
                            "SUBTITLES", subsGroup,
                            label.ifBlank { "Subtitle ${i + 1}" },
                            i == subInjectedDefault,
                            subTrackUri(url),
                            autoSelect = !subtitlesOff
                        )
                    )
                    append("\n")
                }
            }
            // Which EXISTING line carries the DEFAULT when
            // no injected line does: the injected chosen
            // subtitle itself, else the preferred-language
            // embedded twin, else the master's own default,
            // else the first rendition. First occurrence
            // per name only — duplicates drop below.
            fun existingTarget(
                type: String,
                preferred: String,
                injectedDefault: Int
            ): Int {
                if (type == "SUBTITLES" &&
                    subtitleRenditionUrl != null
                ) {
                    val chosen = outLines.indexOfFirst {
                        it.startsWith("#EXT-X-MEDIA") &&
                            it.contains("TYPE=SUBTITLES") &&
                            attrOf(it, "URI") ==
                            subtitleRenditionUrl
                    }
                    if (chosen >= 0) return chosen
                }
                if (injectedDefault >= 0) return -1
                val seen = mutableSetOf<String>()
                val idxs = outLines.indices.filter { i ->
                    val line = outLines[i]
                    if (!line.startsWith("#EXT-X-MEDIA") ||
                        !line.contains("TYPE=$type")
                    ) {
                        false
                    } else {
                        val name = normName(attrOf(line, "NAME"))
                        name.isBlank() || seen.add(name)
                    }
                }
                if (idxs.isEmpty()) return -1
                return idxs.firstOrNull {
                    lineMatches(outLines[it], preferred)
                } ?: idxs.firstOrNull {
                    outLines[it].contains("DEFAULT=YES")
                } ?: idxs.first()
            }
            val audioExistingTarget = existingTarget(
                "AUDIO", preferredAudioLang, audioInjectedDefault
            )
            val subExistingTarget = if (subtitlesOff) {
                -1
            } else {
                existingTarget(
                    "SUBTITLES", preferredSubLang,
                    subInjectedDefault
                )
            }
            // Merge every existing rendition of a type
            // that gained tracks into the chosen group,
            // dedupe identical TYPE+NAME lines, exactly
            // one DEFAULT per type, AUTOSELECT=YES on
            // every rendition. This pass runs even when
            // every extra track deduped away (media
            // blank): the embedded twin still needs its
            // promotion.
            val seenMedia = mutableSetOf<String>()
            out = outLines.withIndex().mapNotNull { (index, raw) ->
                var line = raw
                if (line.startsWith("#EXT-X-MEDIA")) {
                    val isAudio = line.contains("TYPE=AUDIO")
                    val isSubs = line.contains("TYPE=SUBTITLES")
                    if (isAudio || isSubs) {
                        val name = normName(attrOf(line, "NAME"))
                        val key = (if (isAudio) "A:" else "S:") + name
                        if (name.isNotBlank() &&
                            !seenMedia.add(key)
                        ) {
                            return@mapNotNull null
                        }
                        if (isAudio &&
                            extraAudioDedup.isNotEmpty()
                        ) {
                            line = line.replace(
                                Regex("GROUP-ID=\"[^\"]+\""),
                                "GROUP-ID=\"$audioGroup\""
                            )
                        }
                        if (isSubs &&
                            extraSubsDedup.isNotEmpty()
                        ) {
                            line = line.replace(
                                Regex("GROUP-ID=\"[^\"]+\""),
                                "GROUP-ID=\"$subsGroup\""
                            )
                        }
                        line = withDefault(
                            line,
                            index == if (isAudio) {
                                audioExistingTarget
                            } else {
                                subExistingTarget
                            },
                            autoSelect = isAudio ||
                                !subtitlesOff
                        )
                    }
                }
                line
            }.joinToString("\n") { line ->
                when {
                    line.startsWith("#EXTM3U") &&
                        media.isNotBlank() ->
                        line + "\n" + media.trimEnd()
                    line.startsWith("#EXT-X-STREAM-INF") -> {
                        var l = line
                        if (extraAudioDedup.isNotEmpty()) {
                            l = if (l.contains("AUDIO=")) {
                                l.replace(
                                    Regex("AUDIO=\"[^\"]+\""),
                                    "AUDIO=\"$audioGroup\""
                                )
                            } else {
                                l + ",AUDIO=\"$audioGroup\""
                            }
                        }
                        if (extraSubsDedup.isNotEmpty()) {
                            l = if (l.contains("SUBTITLES=")) {
                                l.replace(
                                    Regex("SUBTITLES=\"[^\"]+\""),
                                    "SUBTITLES=\"$subsGroup\""
                                )
                            } else {
                                l + ",SUBTITLES=\"$subsGroup\""
                            }
                        }
                        l
                    }
                    else -> line
                }
            }
        }
        return withStartOffset(
            ensureVodEndlist(
                dedupeMediaRenditions(
                    out, subtitleRenditionUrl
                )
            ),
            resumeMs
        )
    }

    /**
     * Duplicate EXT-X-MEDIA NAMEs in one group are
     * invalid HLS and a VLC bounce shape (reviewer
     * P1, 1.22.42): dedupe ALWAYS — embedded twins,
     * an injected chosen subtitle beside its embedded
     * twin, chosen-only or full shape alike. The
     * chosen subtitle file's own rendition wins its
     * name; else a DEFAULT=YES twin wins; else the
     * first. Pure, contract-tested.
     */
    internal fun dedupeMediaRenditions(
        text: String,
        preferredUri: String? = null
    ): String {
        fun attr(line: String, name: String): String =
            Regex(name + "=\"([^\"]*)\"")
                .find(line)?.groupValues?.get(1).orEmpty()
        val lines = text.lineSequence().toList()
        val winner = mutableMapOf<String, Int>()
        lines.forEachIndexed { i, line ->
            val t = line.trimEnd('\r')
            if (!t.startsWith("#EXT-X-MEDIA")) {
                return@forEachIndexed
            }
            val name = attr(t, "NAME").lowercase()
                .substringBefore("[").trim()
            if (name.isBlank()) return@forEachIndexed
            val key = attr(t, "TYPE") + "|" +
                attr(t, "GROUP-ID") + "|" + name
            val cur = winner[key]
            if (cur == null) {
                winner[key] = i
            } else {
                val curLine = lines[cur]
                val thisChosen = preferredUri != null &&
                    attr(t, "URI") == preferredUri
                val curChosen = preferredUri != null &&
                    attr(curLine, "URI") == preferredUri
                if ((thisChosen && !curChosen) ||
                    (!curChosen &&
                        t.contains("DEFAULT=YES") &&
                        !curLine.contains("DEFAULT=YES"))
                ) {
                    winner[key] = i
                }
            }
        }
        if (winner.isEmpty()) return text
        val keep = winner.values.toSet()
        return lines.withIndex().filter { (i, raw) ->
            val t = raw.trimEnd('\r')
            if (!t.startsWith("#EXT-X-MEDIA")) {
                true
            } else {
                val name = attr(t, "NAME").lowercase()
                    .substringBefore("[").trim()
                name.isBlank() || i in keep
            }
        }.joinToString("\n") { it.value } +
            if (text.endsWith("\n")) "\n" else ""
    }

    /**
     * A media playlist (EXTINF segments, no variant lines)
     * with no #EXT-X-ENDLIST is LIVE to every player: VLC
     * shows only the few minutes it has buffered as the
     * "duration", keeps reloading the playlist, and the
     * seek bar never learns the episode is ~23 minutes.
     * Anime episode hosters routinely serve the complete
     * VOD segment list without ENDLIST (or with
     * PLAYLIST-TYPE:EVENT and no end). The handoff is one
     * finished episode, never a live broadcast, so the
     * proxied copy is completed honestly: PLAYLIST-TYPE
     * becomes VOD and ENDLIST closes it, making the total
     * duration the sum of EXTINF — known up front, fully
     * seekable. Master playlists and already-closed media
     * playlists pass through untouched. Pure,
     * contract-tested.
     */
    internal fun ensureVodEndlist(text: String): String {
        val lines = text.lineSequence().map { it.trimEnd('\r') }
            .toList()
        val isMedia = lines.any { it.startsWith("#EXTINF") } &&
            lines.none { it.startsWith("#EXT-X-STREAM-INF") }
        if (!isMedia ||
            lines.any { it.startsWith("#EXT-X-ENDLIST") }
        ) {
            return text
        }
        val out = mutableListOf<String>()
        var typeWritten = false
        for (line in lines) {
            when {
                line.startsWith("#EXT-X-PLAYLIST-TYPE") -> {
                    out += "#EXT-X-PLAYLIST-TYPE:VOD"
                    typeWritten = true
                }
                else -> out += line
            }
            if (!typeWritten &&
                (line.startsWith("#EXTM3U") ||
                    line.startsWith("#EXT-X-VERSION"))
            ) {
                // Insert after the header block; a later
                // PLAYLIST-TYPE line is rewritten above and
                // would duplicate — so only insert when the
                // playlist declares no type at all.
                if (lines.none {
                        it.startsWith("#EXT-X-PLAYLIST-TYPE")
                    }
                ) {
                    out += "#EXT-X-PLAYLIST-TYPE:VOD"
                    typeWritten = true
                }
            }
        }
        while (out.isNotEmpty() && out.last().isBlank()) {
            out.removeAt(out.lastIndex)
        }
        out += "#EXT-X-ENDLIST"
        return out.joinToString("\n") + "\n"
    }

    internal fun resolve(base: String, ref: String): String? {
        val r = ref.trim()
        if (r.isEmpty()) return null
        if (r.startsWith("http://", ignoreCase = true) ||
            r.startsWith("https://", ignoreCase = true)
        ) {
            return r
        }
        if (r.startsWith("data:", ignoreCase = true)) return null
        return try {
            URI(base).resolve(r).toString().takeIf {
                it.startsWith("http://", ignoreCase = true) ||
                    it.startsWith("https://", ignoreCase = true)
            }
        } catch (t: Throwable) {
            null
        }
    }

    // ── the server ─────────────────────────────────────────

    /** Fixed 6-thread daemon runner for [ProxyServer]. */
    private class BoundedRunner : NanoHTTPD.AsyncRunner {
        private val pool = java.util.concurrent.Executors
            .newFixedThreadPool(6) { runnable ->
                Thread(runnable, "xanyme-external-proxy").apply {
                    isDaemon = true
                }
            }
        private val running =
            java.util.Collections.synchronizedList(
                mutableListOf<NanoHTTPD.ClientHandler>()
            )

        override fun closeAll() {
            synchronized(running) {
                running.toList().forEach {
                    runCatching { it.close() }
                }
            }
            pool.shutdownNow()
        }

        override fun closed(clientHandler: NanoHTTPD.ClientHandler) {
            running.remove(clientHandler)
        }

        override fun exec(clientHandler: NanoHTTPD.ClientHandler) {
            running.add(clientHandler)
            try {
                pool.execute(clientHandler)
            } catch (t: Throwable) {
                running.remove(clientHandler)
                runCatching { clientHandler.close() }
            }
        }
    }

    private class ProxyServer(
        private val token: String,
        originalUrl: String,
        private val headers: Map<String, String>,
        private val subtitleOnly: Boolean = false,
        private val preferredAudioLang: String = "",
        private val preferredSubLang: String = "",
        private val extraAudio: List<Pair<String, String>> = emptyList(),
        private val extraSubs: List<Pair<String, String>> = emptyList(),
        private val siblingVariants: List<Pair<String, String>> = emptyList(),
        private val chosenLabel: String = "",
        private val serverLinks: List<VideoLink> = emptyList(),
        private val durationMs: Long = 0L,
        private val resumeMs: Long = 0L,
        private val subtitlesOff: Boolean = false,
        private val borrowedSubHeaders: Map<String, String> =
            emptyMap()
    ) : NanoHTTPD("127.0.0.1", 0) {

        private val originalTarget: String = originalUrl
        private val originalHost: String? = hostOf(originalUrl)

        // Hosts credentials may travel to: the original
        // link's host, plus wherever ITS fetches redirect
        // (executeGuarded extends the set along that chain
        // only). Concurrent: NanoHTTPD serves in parallel.
        private val credentialHosts: MutableSet<String> =
            ConcurrentHashMap.newKeySet<String>().apply {
                originalHost?.let { add(it) }
                serverLinks.forEach { l -> hostOf(l.url)?.let { add(it) } }
            }

        // Sanitized diagnostics (request count, last
        // status/kind) — no URLs/tokens/headers ever.
        private val requestCount = AtomicInteger(0)
        private val segmentCount = AtomicInteger(0)
        private val lastStatus = AtomicInteger(0)

        fun segmentRequests(): Int = segmentCount.get()
        @Volatile private var lastKind: String = "none"
        // Per-request kind (reviewer fix): lastKind is
        // shared across the worker pool, so a playlist
        // request landing beside a segment request
        // could steal/forge the segment count the
        // bounce check reads. Counting reads THIS
        // request's kind only.
        private val requestKind = ThreadLocal<String>()
        private fun setKind(kind: String) {
            lastKind = kind
            requestKind.set(kind)
        }

        fun diagnostics(): String =
            "proxyRequests=${requestCount.get()} " +
                "segmentRequests=${segmentCount.get()} " +
                "lastStatus=${lastStatus.get()} " +
                "lastKind=$lastKind " +
                "audioRenditions=${extraAudio.size} " +
                "subtitleRenditions=${extraSubs.size} " +
                "qualityVariants=${siblingVariants.size + 1}"

        // Brief playlist cache (preflight -> player): the
        // preflight fetches master/variant through this
        // very server, so caching the rewritten playlist
        // briefly means the player's first fetch does not
        // consume a one-time signed upstream URL a second
        // time. Total cap 2 MB, TTL 20 s (live playlists
        // refresh right after), oldest evicted first.
        private val playlistCache =
            LinkedHashMap<String, Pair<Long, ByteArray>>()
        private var playlistCacheBytes = 0

        // Cache key carries the subtitle/audio choice
        // (1.22.34): a master cached before the subtitle
        // registered (or for another audio language) must
        // never serve as this handoff's playlist.
        private fun playlistCacheKey(target: String, name: String = ""): String =
            target + "|name:" + name + "|sub:" +
                (subtitleFile?.absolutePath ?: "") +
                "|aud:" + preferredAudioLang.lowercase() +
                "|sublang:" + preferredSubLang.lowercase()

        @Synchronized
        private fun cachedPlaylist(rawTarget: String, name: String = ""): ByteArray? {
            val target = playlistCacheKey(rawTarget, name)
            val hit = playlistCache[target] ?: return null
            if (System.currentTimeMillis() - hit.first >
                PLAYLIST_CACHE_TTL_MS
            ) {
                playlistCache.remove(target)
                playlistCacheBytes -= hit.second.size
                return null
            }
            return hit.second
        }

        @Synchronized
        private fun cachePlaylist(rawTarget: String, bytes: ByteArray, name: String = "") {
            val target = playlistCacheKey(rawTarget, name)
            if (bytes.size > MAX_PLAYLIST_CACHE_BYTES) return
            playlistCache.remove(target)?.let {
                playlistCacheBytes -= it.second.size
            }
            playlistCache[target] =
                System.currentTimeMillis() to bytes
            playlistCacheBytes += bytes.size
            val it = playlistCache.entries.iterator()
            while (playlistCacheBytes > MAX_PLAYLIST_CACHE_BYTES &&
                it.hasNext()
            ) {
                val eldest = it.next()
                playlistCacheBytes -= eldest.value.second.size
                it.remove()
            }
        }

        @Volatile private var subtitleFile: File? = null

        fun subtitleUrl(file: File): String {
            subtitleFile = file
            val ext = file.extension.lowercase()
                .takeIf { it.isNotBlank() } ?: "vtt"
            return "http://127.0.0.1:$listeningPort/s/$token/" +
                "subtitle.$ext"
        }

        private val client by lazy {
            eu.kanade.tachiyomi.network.NetworkHelper.get()
                .client.newBuilder()
                .cache(null)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        }

        fun proxyUrl(
            target: String,
            fileName: String = proxyFileName(target)
        ): String =
            "http://127.0.0.1:$listeningPort/p/$token/" +
                "$fileName?u=${encodeTarget(target)}"

        override fun serve(session: IHTTPSession): Response {
            requestCount.incrementAndGet()
            requestKind.remove()
            try {
                val response = try {
                    serveInner(session)
                } catch (t: Throwable) {
                    setKind("error")
                    text(
                        Response.Status.INTERNAL_ERROR,
                        "proxy error"
                    )
                }
                lastStatus.set(
                    response.status.requestStatus
                )
                if (requestKind.get() == "segment" &&
                    response.status.requestStatus in
                    setOf(200, 206)
                ) {
                    segmentCount.incrementAndGet()
                }
                return response
            } finally {
                requestKind.remove()
            }
        }

        fun singleItemUrl(audioUrl: String): String =
            "http://127.0.0.1:$listeningPort/pl/$token/" +
                "item.m3u?u=${encodeTarget(audioUrl)}"

        private fun trackDurationSec(): Long =
            if (durationMs > 0) (durationMs / 1000).coerceAtLeast(1) else 3600L

        private fun linkForTarget(target: String): VideoLink? =
            serverLinks.firstOrNull { it.url == target }

        private fun serveInner(session: IHTTPSession): Response {
            if (!subtitleOnly &&
                session.uri.startsWith("/pl/$token/")) {
                setKind("single-item-playlist")
                val audioTarget = session.parameters["u"]
                    ?.firstOrNull()?.let { decodeTarget(it) }
                    ?: return text(
                        Response.Status.BAD_REQUEST,
                        "bad request"
                    )
                val body = buildString {
                    append("#EXTM3U\n")
                    append("#EXTINF:-1,Xanyme episode\n")
                    append("#EXTVLCOPT:play-and-stop\n")
                    if (resumeMs > 0L) {
                        append(
                            "#EXTVLCOPT:start-time=" +
                                (resumeMs / 1000L) + "\n"
                        )
                    }
                    append(
                        "#EXTVLCOPT:input-slave=" +
                            proxyUrl(
                                audioTarget,
                                proxyFileName(audioTarget)
                            ) + "\n"
                    )
                    append(
                        proxyUrl(
                            originalTarget,
                            when {
                                !isPlaylistUrl(
                                    originalTarget
                                ) -> proxyFileName(
                                    originalTarget
                                )
                                extraAudio.isNotEmpty() ||
                                    extraSubs.isNotEmpty() ->
                                    "master.m3u8"
                                else -> "stream.m3u8"
                            }
                        )
                    )
                    append("\n")
                }
                val bytes = body.toByteArray(Charsets.UTF_8)
                return newFixedLengthResponse(
                    Response.Status.OK, "audio/x-mpegurl",
                    ByteArrayInputStream(bytes), bytes.size.toLong()
                ).apply {
                    addHeader("Connection", "close")
                    addHeader("Cache-Control", "no-cache")
                }
            }
            // Chosen subtitle on loopback (VLC road).
            if (session.uri.startsWith("/s/$token/")) {
                setKind("subtitle")
                val file = subtitleFile
                if (file == null || !file.isFile) {
                    return text(
                        Response.Status.NOT_FOUND, "not found"
                    )
                }
                if (session.uri.endsWith("subtitle.m3u8")) {
                    val body = "#EXTM3U\n" +
                        "#EXT-X-TARGETDURATION:${trackDurationSec()}\n" +
                        "#EXT-X-PLAYLIST-TYPE:VOD\n" +
                        "#EXTINF:${trackDurationSec()}.000,\n" +
                        "subtitle.vtt\n#EXT-X-ENDLIST\n"
                    val bytes = withStartOffset(body, resumeMs)
                        .toByteArray(Charsets.UTF_8)
                    return newFixedLengthResponse(
                        Response.Status.OK,
                        "application/vnd.apple.mpegurl",
                        ByteArrayInputStream(bytes),
                        bytes.size.toLong()
                    ).apply {
                        addHeader("Connection", "close")
                        addHeader("Cache-Control", "no-cache")
                    }
                }
                if (session.uri.endsWith("subtitle.vtt")) {
                    val raw = runCatching {
                        file.readText(Charsets.UTF_8)
                    }.getOrDefault("")
                    val vtt = subtitleToVtt(raw)
                    val bytes = vtt.toByteArray(Charsets.UTF_8)
                    return newFixedLengthResponse(
                        Response.Status.OK,
                        "text/vtt; charset=utf-8",
                        ByteArrayInputStream(bytes),
                        bytes.size.toLong()
                    ).apply {
                        addHeader("Connection", "close")
                        addHeader("Cache-Control", "no-cache")
                    }
                }
                val mime = when (file.extension.lowercase()) {
                    "srt" -> "application/x-subrip; charset=utf-8"
                    "ass", "ssa" -> "text/x-ssa; charset=utf-8"
                    "ttml", "dfxp" -> "application/ttml+xml"
                    else -> "text/vtt; charset=utf-8"
                }
                // libVLC's http access probes subtitles with
                // HEAD and ranged GETs on some builds; answer
                // both truthfully instead of a body it may
                // discard (a discarded slave = no subtitles
                // with a perfect picture).
                if (session.method == Method.HEAD) {
                    return newFixedLengthResponse(
                        Response.Status.OK, mime,
                        ByteArrayInputStream(ByteArray(0)), 0L
                    ).apply {
                        addHeader(
                            "Content-Length",
                            file.length().toString()
                        )
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Connection", "close")
                        addHeader("Cache-Control", "no-cache")
                    }
                }
                val range = session.headers["range"]
                    ?.let { parseByteRange(it, file.length()) }
                if (range != null) {
                    val (from, to) = range
                    val stream = FileInputStream(file).apply {
                        var skipped = 0L
                        while (skipped < from) {
                            val n = skip(from - skipped)
                            if (n <= 0L) break
                            skipped += n
                        }
                    }
                    return newFixedLengthResponse(
                        Response.Status.PARTIAL_CONTENT, mime,
                        BufferedInputStream(
                            stream, STREAM_BUFFER_BYTES
                        ),
                        to - from + 1
                    ).apply {
                        addHeader(
                            "Content-Range",
                            "bytes $from-$to/${file.length()}"
                        )
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Connection", "close")
                        addHeader("Cache-Control", "no-cache")
                    }
                }
                return newFixedLengthResponse(
                    Response.Status.OK, mime,
                    BufferedInputStream(
                        FileInputStream(file), STREAM_BUFFER_BYTES
                    ),
                    file.length()
                ).apply {
                    addHeader("Accept-Ranges", "bytes")
                    addHeader("Connection", "close")
                    addHeader("Cache-Control", "no-cache")
                }
            }
            // Token gate: only the app we handed the URL to
            // knows it; anything else on loopback gets 404.
            // Subtitle-only mode serves nothing else at all.
            if (subtitleOnly ||
                !session.uri.startsWith("/p/$token/")
            ) {
                setKind("error")
                return text(Response.Status.NOT_FOUND, "not found")
            }
            val target = session.parameters["u"]?.firstOrNull()
                ?.let { decodeTarget(it) }
                ?: run {
                    setKind("error")
                    return text(
                        Response.Status.BAD_REQUEST, "bad request"
                    )
                }
            setKind(kindOf(session.uri, target))
            return try {
                fetch(session, target)
            } catch (t: Throwable) {
                setKind("error")
                text(Response.Status.INTERNAL_ERROR, "proxy error")
            }
        }

        /** "bytes=a-b" / "bytes=a-" against [length], or
         *  null (serve whole). Suffix ranges are not
         *  answered partially — whole body is always safe. */
        private fun parseByteRange(
            header: String,
            length: Long
        ): Pair<Long, Long>? {
            val spec = header.trim().lowercase()
                .removePrefix("bytes=")
            if (!header.trim().lowercase()
                    .startsWith("bytes=")
            ) {
                return null
            }
            val from = spec.substringBefore('-')
                .trim().toLongOrNull() ?: return null
            if (from < 0L || from >= length) return null
            val to = spec.substringAfter('-', "")
                .trim().toLongOrNull()
                ?.coerceAtMost(length - 1) ?: (length - 1)
            return if (to >= from) from to to else null
        }

        /** Coarse request kind for diagnostics — shape
         *  only, never the target itself. */
        private fun kindOf(uri: String, target: String): String {
            val name = uri.substringAfterLast('/')
                .substringBefore('?').lowercase()
            val ext = name.substringAfterLast('.', "")
            return when {
                ext == "m3u8" || isPlaylistUrl(target) ->
                    "playlist"
                ext in setOf(
                    "ts", "m4s", "mp4", "mkv", "webm", "aac",
                    "mp3", "m4a"
                ) -> "segment"
                else -> "other"
            }
        }

        private fun fetch(
            session: IHTTPSession,
            target: String
        ): Response {
            val headOnly = session.method == Method.HEAD
            // Per-server tracks (1.22.38 playlist): a server
            // entry's master carries ITS audio/subtitles/
            // qualities/headers, never the chosen server's.
            val targetLink = linkForTarget(target)
            val effAudio = targetLink?.audioUrls ?: extraAudio
            val effSubs = targetLink?.subtitleUrls ?: extraSubs
            val effSiblings = targetLink?.siblingVariants ?: siblingVariants
            val effLabel = targetLink?.let {
                it.resolution?.let { r -> "${r}p" } ?: it.quality
            } ?: chosenLabel
            val effHeaders = targetLink?.headers?.takeIf { it.isNotEmpty() } ?: headers
            if (session.uri.contains("subtrack.m3u8") &&
                !isPlaylistUrl(target)
            ) {
                // Subtitle rendition playlist: one WebVTT
                // segment (converted in subseg below).
                val body = "#EXTM3U\n#EXT-X-VERSION:3\n" +
                    "#EXT-X-TARGETDURATION:${trackDurationSec()}\n" +
                    "#EXT-X-PLAYLIST-TYPE:VOD\n" +
                    "#EXTINF:${trackDurationSec()}.000,\n" +
                    proxyUrl(target, "subseg.vtt") +
                    "\n#EXT-X-ENDLIST\n"
                val bytes = withStartOffset(body, resumeMs)
                    .toByteArray(Charsets.UTF_8)
                return newFixedLengthResponse(
                    Response.Status.OK,
                    "application/vnd.apple.mpegurl",
                    ByteArrayInputStream(bytes),
                    bytes.size.toLong()
                ).apply {
                    addHeader("Connection", "close")
                    addHeader("Cache-Control", "no-cache")
                }
            }
            if (session.uri.contains("subseg.vtt")) {
                // The subtitle file itself, converted to
                // WebVTT: an HLS subtitle segment in SRT/
                // ASS/TTML shape is never parsed by VLC
                // (selectable track, no cues — owner
                // 1.22.39). Bounded fetch, link headers.
                // Borrowed subtitle files fetch with
                // the donor server's headers (reviewer
                // fix), whichever server entry they
                // rode in on.
                val donorHeaders = serverLinks
                    .firstOrNull { l ->
                        l.subtitleUrls.any {
                            it.second == target
                        }
                    }?.borrowedSubtitleHeaders
                    ?.takeIf { it.isNotEmpty() }
                    ?: borrowedSubHeaders
                val upstream = executeGuarded(
                    client, target,
                    effHeaders + donorHeaders,
                    originalHost, credentialHosts,
                    range = null, headOnly = false,
                    callTimeoutMs = 30_000L
                ) ?: return text(
                    Response.Status.FORBIDDEN,
                    "blocked target"
                )
                val raw = upstream.use { resp ->
                    if (!resp.isSuccessful) {
                        return text(
                            BAD_GATEWAY,
                            "upstream ${resp.code}"
                        )
                    }
                    val stream = resp.body?.byteStream()
                        ?: return text(
                            BAD_GATEWAY, "no subtitle"
                        )
                    String(
                        readUpTo(stream, 5 * 1024 * 1024),
                        Charsets.UTF_8
                    )
                }
                val bytes = subtitleToVtt(raw)
                    .toByteArray(Charsets.UTF_8)
                return newFixedLengthResponse(
                    Response.Status.OK,
                    "text/vtt; charset=utf-8",
                    ByteArrayInputStream(bytes),
                    bytes.size.toLong()
                ).apply {
                    addHeader("Connection", "close")
                    addHeader("Cache-Control", "no-cache")
                }
            }
            if (session.uri.contains("track.m3u8") &&
                !isPlaylistUrl(target)
            ) {
                val body = "#EXTM3U\n#EXT-X-TARGETDURATION:${trackDurationSec()}\n" +
                    "#EXT-X-PLAYLIST-TYPE:VOD\n" +
                    "#EXTINF:${trackDurationSec()}.000,\n" +
                    proxyUrl(target) + "\n#EXT-X-ENDLIST\n"
                val bytes = withStartOffset(body, resumeMs)
                    .toByteArray(Charsets.UTF_8)
                return newFixedLengthResponse(
                    Response.Status.OK,
                    "application/vnd.apple.mpegurl",
                    ByteArrayInputStream(bytes), bytes.size.toLong()
                ).apply {
                    addHeader("Connection", "close")
                    addHeader("Cache-Control", "no-cache")
                }
            }
            // Brief playlist cache: preflight already proved
            // (and cached) this exact rewritten playlist;
            // the player's first fetch must not re-consume
            // a one-time signed upstream URL.
            if (!headOnly) {
                cachedPlaylist(target, session.uri.substringAfterLast('/'))?.let { bytes ->
                    return newFixedLengthResponse(
                        Response.Status.OK,
                        "application/vnd.apple.mpegurl",
                        ByteArrayInputStream(bytes),
                        bytes.size.toLong()
                    ).apply {
                        addHeader("Connection", "close")
                        addHeader("Cache-Control", "no-cache")
                    }
                }
            }
            // A ranged answer to what turns out to be a
            // playlist (extension-less variant: the Range
            // rode because the URL never said playlist) is
            // refetched whole — a partial playlist cannot
            // be rewritten.
            var suppressRange = false
            while (true) {
                val upstream = executeGuarded(
                    client, target, effHeaders,
                    originalHost, credentialHosts,
                    range = if (isPlaylistUrl(target) || suppressRange) {
                        null
                    } else {
                        session.headers["range"]
                    },
                    headOnly = headOnly,
                    // Playlists are small documents: bound the
                    // whole call. Segments stream: idle
                    // read timeout only, no total cap that
                    // would kill a slow-but-progressing body.
                    callTimeoutMs = if (isPlaylistUrl(target)) {
                        45_000L
                    } else {
                        0L
                    }
                ) ?: return text(
                    Response.Status.FORBIDDEN, "blocked target"
                )
                val body = upstream.body
                if (!upstream.isSuccessful || body == null) {
                    val code = upstream.code
                    runCatching { upstream.close() }
                    return text(
                        when (code) {
                            403 -> Response.Status.FORBIDDEN
                            404 -> Response.Status.NOT_FOUND
                            416 -> Response.Status.RANGE_NOT_SATISFIABLE
                            else -> BAD_GATEWAY
                        },
                        "upstream $code"
                    )
                }
                val finalUrl = upstream.request.url.toString()
                val contentType = upstream.header("Content-Type")
                if (headOnly) {
                    // No body to sniff; the declared type
                    // still blocks a DASH manifest and types
                    // a playlist truthfully.
                    val kind = sniffKind(contentType, ByteArray(0))
                    runCatching { upstream.close() }
                    if (kind == SniffKind.DASH) {
                        return text(
                            BAD_GATEWAY,
                            "dash manifest blocked"
                        )
                    }
                    val mime = when {
                        kind == SniffKind.HLS || isPlaylistUrl(target) ->
                            "application/vnd.apple.mpegurl"
                        else -> sanitizedMime(contentType, target)
                    }
                    // Empty body, zero length: a declared
                    // length with no bytes can hang a player
                    // probing with HEAD; it falls back to GET.
                    return newFixedLengthResponse(
                        Response.Status.OK, mime,
                        ByteArrayInputStream(ByteArray(0)), 0L
                    ).apply {
                        addHeader("Accept-Ranges", "bytes")
                        addHeader("Connection", "close")
                        addHeader("Cache-Control", "no-cache")
                    }
                }
                // Sniff the first bytes whatever the URL
                // claims: extension-less variants serve
                // playlists, extension-less manifests are
                // DASH — the URL shape decides neither.
                val stream = body.byteStream()
                val prefix = readUpTo(stream, SNIFF_BYTES)
                val kind = sniffKind(contentType, prefix)
                if (kind == SniffKind.DASH) {
                    runCatching { upstream.close() }
                    return text(
                        BAD_GATEWAY,
                        "dash manifest blocked"
                    )
                }
                val isHls = kind == SniffKind.HLS ||
                    isPlaylistUrl(target)
                if (isHls && upstream.code == 206 && !suppressRange) {
                    runCatching { upstream.close() }
                    suppressRange = true
                    continue
                }
                if (isHls) {
                    // Playlists are small; read, rewrite,
                    // serve — capped, so a fake playlist
                    // cannot buffer an episode in a 2 GB box.
                    // Content-Type is OURS, not the hoster's —
                    // the lying `image/jpeg` playlist (1.1.9)
                    // must not reach the other player either.
                    val rest = readUpTo(
                        stream, MAX_PLAYLIST_BYTES - prefix.size + 1
                    )
                    runCatching { upstream.close() }
                    if (prefix.size + rest.size > MAX_PLAYLIST_BYTES) {
                        return text(
                            BAD_GATEWAY,
                            "playlist too large"
                        )
                    }
                    val textBody = String(
                        prefix + rest, Charsets.UTF_8
                    )
                    if (!textBody.trimStart(
                            '\uFEFF', ' ', '\t', '\r', '\n'
                        ).startsWith("#EXTM3U", ignoreCase = true)
                    ) {
                        return text(
                            BAD_GATEWAY,
                            "not a playlist"
                        )
                    }
                    val isMediaPlaylist = textBody.contains("#EXTINF") &&
                        !textBody.contains("#EXT-X-STREAM-INF")
                    if (isMediaPlaylist &&
                        session.uri.contains("master.m3u8") &&
                        (effAudio.isNotEmpty() ||
                            effSubs.isNotEmpty() ||
                            effSiblings.isNotEmpty())
                    ) {
                        // Synthetic master (universal): the
                        // chosen variant + every same-server
                        // quality sibling as STREAM-INF rows
                        // (VLC quality choice), every audio /
                        // subtitle track as a LANGUAGE-tagged
                        // rendition in groups every variant
                        // references.
                        fun bandwidthOf(label: String): Long {
                            val h = Regex("(\\d{3,4})")
                                .find(label)?.groupValues?.get(1)
                                ?.toIntOrNull() ?: 720
                            return when {
                                h >= 2160 -> 16_000_000L
                                h >= 1440 -> 10_000_000L
                                h >= 1080 -> 6_000_000L
                                h >= 720 -> 3_500_000L
                                h >= 480 -> 1_800_000L
                                h >= 360 -> 900_000L
                                else -> 500_000L
                            }
                        }
                        fun heightOf(label: String): Int? =
                            Regex("(\\d{3,4})").find(label)
                                ?.groupValues?.get(1)?.toIntOrNull()
                        // One rendition per language name
                        // (1.22.42): duplicate NAMEs in a
                        // group are invalid HLS and a VLC
                        // bounce shape. Chosen-only
                        // handoff normally sends one each;
                        // this guards every other caller.
                        val synthAudio = effAudio
                            .distinctBy {
                                it.first.lowercase()
                                    .substringBefore("[")
                                    .trim()
                            }
                        val synthSubs = effSubs
                            .distinctBy {
                                it.first.lowercase()
                                    .substringBefore("[")
                                    .trim()
                            }
                        val prefIdx = synthAudio.indexOfFirst {
                            preferredAudioLang.isNotBlank() &&
                                it.first.contains(
                                    preferredAudioLang, true
                                )
                        }.takeIf { it >= 0 } ?: 0
                        val synthetic = buildString {
                            append("#EXTM3U\n#EXT-X-VERSION:6\n#EXT-X-INDEPENDENT-SEGMENTS\n")
                            synthAudio.forEachIndexed { i, (label, url) ->
                                append(
                                    mediaLine(
                                        "AUDIO", "xanyme-audio",
                                        label.ifBlank { "Audio ${i + 1}" },
                                        i == prefIdx,
                                        proxyUrl(
                                            url,
                                            if (isPlaylistUrl(url)) {
                                                proxyVariantFileName(url)
                                            } else {
                                                "track.m3u8"
                                            }
                                        )
                                    )
                                )
                                append("\n")
                            }
                            // Chosen subtitle FILE is the
                            // one rendition when registered
                            // (downloaded + converted in
                            // Xanyme); the remote file is
                            // not injected beside it.
                            if (!subtitlesOff &&
                                subtitleFile != null
                            ) {
                                append(
                                    mediaLine(
                                        "SUBTITLES",
                                        "xanyme-subs-all",
                                        preferredSubLang
                                            .ifBlank {
                                                "Subtitles"
                                            },
                                        true,
                                        "http://127.0.0.1:" +
                                            "$listeningPort" +
                                            "/s/$token/" +
                                            "subtitle.m3u8"
                                    )
                                )
                                append("\n")
                            }
                            val chosenSubIdx = if (
                                subtitlesOff ||
                                subtitleFile != null
                            ) {
                                -1
                            } else {
                                synthSubs.indexOfFirst {
                                    (label, _) ->
                                    preferredSubLang
                                        .isNotBlank() &&
                                        (label.contains(
                                            preferredSubLang, true
                                        ) || languageCodeOf(
                                            label
                                        ) == languageCodeOf(
                                            preferredSubLang
                                        ))
                                    }
                                }
                            (if (subtitleFile != null) {
                                emptyList()
                            } else {
                                synthSubs
                            }).forEachIndexed { i, (label, url) ->
                                append(
                                    mediaLine(
                                        "SUBTITLES", "xanyme-subs-all",
                                        label.ifBlank { "Subtitle ${i + 1}" },
                                        // Off: none DEFAULT.
                                        // No chosen language:
                                        // first only when
                                        // subtitles are on.
                                        if (subtitlesOff) {
                                            false
                                        } else if (
                                            chosenSubIdx >= 0
                                        ) {
                                            i == chosenSubIdx
                                        } else {
                                            i == 0
                                        },
                                        proxyUrl(
                                            url,
                                            if (isPlaylistUrl(url)) {
                                                proxyVariantFileName(url)
                                            } else {
                                                "subtrack.m3u8"
                                            }
                                        ),
                                        autoSelect = !subtitlesOff
                                    )
                                )
                                append("\n")
                            }
                            val variants = listOf(
                                effLabel.ifBlank { "720p" } to target
                            ) + effSiblings
                            // Chosen variant first AND highest
                            // declared bandwidth: VLC starts
                            // on the chosen quality, not a
                            // guessed sibling whose first
                            // segments can be black/silent
                            // while the timeline moves.
                            val chosenBw = variants.maxOf {
                                bandwidthOf(it.first)
                            } + 1_000_000L
                            for ((vi, pair) in variants.withIndex()) {
                                val (label, url) = pair
                                append("#EXT-X-STREAM-INF:")
                                append(
                                    "BANDWIDTH=" +
                                        if (vi == 0) chosenBw
                                        else bandwidthOf(label)
                                )
                                append(",CLOSED-CAPTIONS=NONE")
                                heightOf(label)?.let { h ->
                                    append(
                                        ",RESOLUTION=" +
                                            "${h * 16 / 9}x$h"
                                    )
                                }
                                append(",NAME=\"${label.replace("\"", "'")}\"")
                                if (synthAudio.isNotEmpty()) {
                                    append(",AUDIO=\"xanyme-audio\"")
                                }
                                if (synthSubs.isNotEmpty() ||
                                    subtitleFile != null
                                ) {
                                    append(",SUBTITLES=\"xanyme-subs-all\"")
                                }
                                append("\n")
                                append(proxyUrl(url, "stream.m3u8"))
                                append("\n")
                            }
                        }
                        val bytes = synthetic.toByteArray(Charsets.UTF_8)
                        // Cache like rewritten playlists:
                        // preflight proved this master;
                        // VLC's first fetch must not
                        // re-consume a signed upstream.
                        cachePlaylist(
                            target, bytes,
                            session.uri.substringAfterLast('/')
                        )
                        return newFixedLengthResponse(
                            Response.Status.OK,
                            "application/vnd.apple.mpegurl",
                            ByteArrayInputStream(bytes),
                            bytes.size.toLong()
                        ).apply {
                            addHeader("Connection", "close")
                            addHeader("Cache-Control", "no-cache")
                        }
                    }
                    val rewritten = rewritePlaylist(
                        textBody, finalUrl,
                        proxyForVariant = {
                            proxyUrl(it, proxyVariantFileName(it))
                        },
                        subtitleRenditionUrl = subtitleFile?.let {
                            "http://127.0.0.1:$listeningPort" +
                                "/s/$token/subtitle.m3u8"
                        },
                        preferredAudioLang = preferredAudioLang,
                        preferredSubLang = preferredSubLang,
                        extraAudio = effAudio,
                        extraSubs = effSubs,
                        proxyForTrack = { proxyUrl(it, "track.m3u8") },
                        proxyForSubTrack = {
                            proxyUrl(it, "subtrack.m3u8")
                        },
                        resumeMs = resumeMs,
                        subtitlesOff = subtitlesOff
                    ) { proxyUrl(it) }
                    val bytes = rewritten.toByteArray(Charsets.UTF_8)
                    cachePlaylist(target, bytes, session.uri.substringAfterLast('/'))
                    return newFixedLengthResponse(
                        Response.Status.OK,
                        "application/vnd.apple.mpegurl",
                        ByteArrayInputStream(bytes),
                        bytes.size.toLong()
                    ).apply {
                        // Close: a held keep-alive playlist
                        // connection must not pin a worker.
                        addHeader("Connection", "close")
                        addHeader("Cache-Control", "no-cache")
                    }
                }
                // Stream the bytes through (sniffed prefix
                // first); never buffer a whole episode in a
                // 2 GB box. Closing the response stream
                // closes the upstream call with it.
                val combined: InputStream = BufferedInputStream(
                    SequenceInputStream(
                        ByteArrayInputStream(prefix), stream
                    ),
                    STREAM_BUFFER_BYTES
                )
                val length = body.contentLength()
                val status = if (upstream.code == 206) {
                    Response.Status.PARTIAL_CONTENT
                } else {
                    Response.Status.OK
                }
                val response = if (length >= 0L) {
                    newFixedLengthResponse(
                        status, sanitizedMime(contentType, target),
                        combined, length
                    )
                } else {
                    newChunkedResponse(
                        status, sanitizedMime(contentType, target), combined
                    )
                }
                upstream.header("Content-Range")?.let {
                    response.addHeader("Content-Range", it)
                }
                response.addHeader("Accept-Ranges", "bytes")
                response.addHeader("Cache-Control", "no-cache")
                return response
            }
        }

        /** Truthful MIME: hosters lie (image/jpeg segments,
         *  text/plain .ts) and some players refuse a segment
         *  typed as a picture. Image/text types are replaced
         *  by the target extension's real type. */
        private fun sanitizedMime(
            contentType: String?,
            target: String
        ): String {
            val declared = contentType?.substringBefore(';')
                ?.trim()?.lowercase()
            if (!declared.isNullOrEmpty() &&
                !declared.startsWith("image/") &&
                !declared.startsWith("text/")
            ) {
                return declared
            }
            val ext = target.substringBefore('?')
                .substringBefore('#')
                .substringAfterLast('.', "").lowercase()
            return when (ext) {
                "ts" -> "video/mp2t"
                "m4s" -> "video/iso.segment"
                "mkv" -> "video/x-matroska"
                "webm" -> "video/webm"
                "vtt" -> "text/vtt; charset=utf-8"
                "srt" -> "application/x-subrip; charset=utf-8"
                "ass", "ssa" -> "text/x-ssa; charset=utf-8"
                "ttml" -> "application/ttml+xml"
                "aac" -> "audio/aac"
                "mp3" -> "audio/mpeg"
                "m4a" -> "audio/mp4"
                "key", "bin" -> "application/octet-stream"
                else -> "video/mp4"
            }
        }

        private fun readUpTo(stream: InputStream, max: Int): ByteArray {
            if (max <= 0) return ByteArray(0)
            val buffer = ByteArray(max)
            var filled = 0
            while (filled < max) {
                val read = stream.read(buffer, filled, max - filled)
                if (read <= 0) break
                filled += read
            }
            return buffer.copyOf(filled)
        }

        private fun text(status: Response.IStatus, msg: String): Response =
            newFixedLengthResponse(status, "text/plain", msg).apply {
                // Errors close: no keep-alive worker pinning.
                addHeader("Connection", "close")
            }

        private companion object {
            const val SNIFF_BYTES = 8 * 1024
            // 2 MB, not 8: a real master/variant playlist is
            // far smaller, and a fake one must not buffer
            // megabytes on a 2 GB box.
            const val MAX_PLAYLIST_BYTES = 2 * 1024 * 1024
            const val MAX_PLAYLIST_CACHE_BYTES = 2 * 1024 * 1024
            const val PLAYLIST_CACHE_TTL_MS = 20_000L
            const val STREAM_BUFFER_BYTES = 32 * 1024

            // NanoHTTPD's Response.Status has no 502, so the
            // gateway status the proxy means is spelled as a
            // custom IStatus instead of borrowing a wrong code.
            val BAD_GATEWAY: Response.IStatus =
                object : Response.IStatus {
                    override fun getRequestStatus(): Int = 502
                    override fun getDescription(): String =
                        "502 Bad Gateway"
                }
        }
    }
}
