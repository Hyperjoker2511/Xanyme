package com.xanyme.app.data

import android.content.Context
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import java.io.File
import java.security.MessageDigest

/**
 * The playback disk cache (1.15.0, spec C-B8): a [SimpleCache] at
 * `cacheDir/playback-cache`, capped at 256 MB with a
 * least-recently-used evictor, shared by every player instance.
 *
 * The player wraps the DataSource factory it already builds (the
 * DefaultDataSource.Factory over the shared OkHttp factory, with
 * the link's own headers/cookies as its default request
 * properties) in a [CacheDataSource] via [factory] — the wrap is
 * at the factory level, so per-source headers ride through the
 * upstream factory untouched and only the bytes are cached.
 * [CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR] is the read-only
 * cache posture media3 recommends for playback: a cache error
 * falls back to the network instead of failing the stream.
 *
 * Header identity: the cache key is NOT the bare URI. The same
 * URL under a different Cookie/Referer/User-Agent is a different
 * stream identity (a signed CDN may answer different bytes, or
 * refuse one identity and serve another), and a bare-URI key
 * served whichever identity cached first to every later one.
 * The key therefore carries a SHA-256 hash of the header set —
 * never the raw values — beside the URI/explicit key. The
 * two-argument [factory] cannot see the upstream factory's
 * default request properties (they are not on the DataSpec),
 * so it hashes only per-request headers; a caller that knows
 * the link's headers passes them to the three-argument
 * [factory] for full identity. Signed/token query params are
 * stripped from the key URI (see [cacheKeyUri]): the same
 * stream under a fresh signature hits one entry, and no live
 * credential sits in the cache database. Entries written
 * under the old bare-URI scheme are cleared once, on first
 * use after the identity version changes (see
 * [CACHE_IDENTITY_VERSION]).
 *
 * Loopback/proxy bypass: a loopback URL is an ephemeral local
 * proxy (extension HttpServer, external-player proxy) whose
 * port and token die with the session. Caching its bytes is
 * useless (the URL never recurs), can serve stale bytes if a
 * port is reused, and a cache hit skips the proxy's own header
 * handling entirely. Loopback — and any non-http(s) scheme —
 * therefore bypasses the cache and rides the upstream factory
 * directly.
 *
 * [sizeBytes] / [clear] back Worker F's Settings → Playback
 * "Playback cache" row (current size + Clear action).
 */
object PlaybackCache {

    const val MAX_BYTES: Long = 256L * 1024 * 1024

    private const val DIR_NAME = "playback-cache"

    /** Cache-key identity scheme version. Bump whenever
     *  the key shape changes: on first use, a stored
     *  marker that differs clears the whole cache once,
     *  so entries keyed under an older scheme (bare URI,
     *  no header identity) can never serve again. They
     *  would also simply never hit under the new keys —
     *  the clear reclaims their space at once instead
     *  of leaving up to 256 MB of dead entries to LRU. */
    // "3": signed/token query params (and userinfo/
    // fragment) are stripped from the key URI — keys
    // written by "2" can carry a live token in the
    // cache database and must clear, not just miss.
    internal const val CACHE_IDENTITY_VERSION = "3"

    private const val VERSION_FILE_NAME =
        "playback-cache.identity-version"

    @Volatile
    private var cache: SimpleCache? = null

    private fun cacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, DIR_NAME)

    private fun versionFile(context: Context): File =
        File(
            context.applicationContext.cacheDir,
            VERSION_FILE_NAME
        )

    /** Pure clear-once decision: any stored marker
     *  other than the current identity version —
     *  including none (every pre-identity install) —
     *  clears once. */
    internal fun shouldClearForVersion(
        storedVersion: String?
    ): Boolean =
        storedVersion?.trim() != CACHE_IDENTITY_VERSION

    /** The one shared [SimpleCache], built on first use.
     *  A stale identity-version marker clears the old
     *  cache directory once, before construction. */
    @Synchronized
    fun simpleCache(context: Context): SimpleCache {
        cache?.let { return it }
        val marker = versionFile(context)
        val stored = runCatching {
            marker.takeIf { it.isFile }?.readText()
        }.getOrNull()
        if (shouldClearForVersion(stored)) {
            runCatching { cacheDir(context).deleteRecursively() }
        }
        val built = SimpleCache(
            cacheDir(context),
            LeastRecentlyUsedCacheEvictor(MAX_BYTES),
            StandaloneDatabaseProvider(context.applicationContext)
        )
        cache = built
        if (shouldClearForVersion(stored)) {
            // Written only after a successful build; if
            // the write fails the next start clears once
            // more — wasteful, never wrong.
            runCatching {
                marker.parentFile?.mkdirs()
                marker.writeText(CACHE_IDENTITY_VERSION)
            }
        }
        return built
    }

    /** SHA-256 of a header set's identity: names
     *  lowercased, entries sorted, values trimmed —
     *  the same set in any order/casing hashes equal,
     *  any value change (a fresh Cookie above all)
     *  hashes different. Stack-owned names and the
     *  app-road marker are excluded: they are not
     *  stream identity. Raw values never leave this
     *  hash. Pure. */
    internal fun headerIdentityHash(
        vararg headerSets: Map<String, String>
    ): String {
        val excluded = setOf(
            "host", "range", "content-length",
            "connection", "accept-encoding",
            "x-xanyme-app-road"
        )
        val lines = headerSets.flatMap { it.entries }
            .map { it.key.trim().lowercase() to it.value.trim() }
            .filter { (name, value) ->
                name.isNotBlank() && value.isNotBlank() &&
                    name !in excluded
            }
            .map { (name, value) -> "$name=$value" }
            .sorted()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(lines.joinToString("\n").toByteArray(
                Charsets.UTF_8
            ))
        return digest.joinToString("") {
            "%02x".format(it.toInt() and 0xff)
        }
    }

    /** Query names that state a credential or a
     *  signature rather than stream identity,
     *  normalised (lowercase, -/_ removed). A name
     *  containing "token" or "signature", or a
     *  cloud-signing prefix (x-amz-…, x-goog-…,
     *  x-oss-…, x-cos-…), counts too. Ambiguous
     *  short names ("e", "h", "sid") deliberately
     *  do NOT: they as often state an episode or
     *  stream id, and stripping those would key
     *  different streams alike. */
    private val signedQueryNames = setOf(
        "token", "accesstoken", "refreshtoken",
        "idtoken", "authtoken", "sessiontoken",
        "jwt", "sig", "signature", "sign", "auth",
        "authorization", "apikey", "key", "secret",
        "password", "passwd", "credential",
        "credentials", "session", "sessionid",
        "expires", "expire", "expiry", "exp", "ttl",
        "policy", "keypairid", "hdnea", "hdnts",
        "awsaccesskeyid", "googleaccessid", "hash",
        "secure"
    )

    private fun isSignedQueryName(rawName: String): Boolean {
        // Percent-decode the name (%74oken) before
        // judging it, then normalise separators.
        val decoded = StringBuilder()
        var i = 0
        while (i < rawName.length) {
            val hex = if (
                rawName[i] == '%' && i + 2 < rawName.length
            ) {
                rawName.substring(i + 1, i + 3)
                    .toIntOrNull(16)
            } else {
                null
            }
            if (hex != null) {
                decoded.append(hex.toChar())
                i += 3
            } else {
                decoded.append(rawName[i])
                i++
            }
        }
        val name = decoded.toString().lowercase()
            .replace("-", "").replace("_", "")
        return name in signedQueryNames ||
            "token" in name || "signature" in name ||
            name.startsWith("xamz") ||
            name.startsWith("xgoog") ||
            name.startsWith("xoss") ||
            name.startsWith("xcos")
    }

    /** The URI as it may appear in a cache key:
     *  signed/token query params stripped (a fresh
     *  signature for the same stream then hits the
     *  same entry, and no live credential is stored
     *  in the cache database), userinfo and
     *  fragment dropped, every other param kept in
     *  stated order — params that state WHICH
     *  stream this is are identity and stay. Pure;
     *  the request URI itself is never touched. */
    internal fun cacheKeyUri(uri: String): String {
        var text = uri.trim().substringBefore('#')
        val schemeEnd = text.indexOf("://")
        if (schemeEnd > 0) {
            val authorityStart = schemeEnd + 3
            val authorityEnd = text.indexOfAny(
                charArrayOf('/', '?'), authorityStart
            ).let { if (it < 0) text.length else it }
            val authority = text.substring(
                authorityStart, authorityEnd
            )
            val at = authority.lastIndexOf('@')
            if (at >= 0) {
                text = text.substring(0, authorityStart) +
                    authority.substring(at + 1) +
                    text.substring(authorityEnd)
            }
        }
        val queryStart = text.indexOf('?')
        if (queryStart < 0) return text
        val kept = text.substring(queryStart + 1)
            .split('&')
            .filter { it.isNotEmpty() }
            .filterNot {
                isSignedQueryName(it.substringBefore('='))
            }
        val base = text.substring(0, queryStart)
        return if (kept.isEmpty()) {
            base
        } else {
            base + "?" + kept.joinToString("&")
        }
    }

    /** The cache key for one request: identity
     *  version + header-identity hash + the explicit
     *  key when the player stated one, else the URI
     *  — either way through [cacheKeyUri], so a
     *  signed explicit key leaks no token either.
     *  Pure. */
    internal fun cacheKeyFor(
        uri: String,
        explicitKey: String?,
        headers: Map<String, String>,
        requestHeaders: Map<String, String> = emptyMap()
    ): String =
        "pb$CACHE_IDENTITY_VERSION|" +
            headerIdentityHash(headers, requestHeaders) +
            "|" + cacheKeyUri(
                explicitKey?.takeIf { it.isNotBlank() }
                    ?: uri
            )

    /** One inet_aton number: decimal, 0x hex, or
     *  leading-0 octal; null for anything else
     *  (signs, blanks, overflow past 32 bits). */
    private fun atonNumber(part: String): Long? {
        if (part.isEmpty()) return null
        val value = when {
            part.startsWith("0x") || part.startsWith("0X") ->
                part.substring(2).takeIf {
                    it.isNotEmpty() && it.all { c ->
                        c.isDigit() || c.lowercaseChar()
                            in 'a'..'f'
                    }
                }?.toLongOrNull(16)
            part.length > 1 && part.startsWith("0") ->
                part.takeIf {
                    it.all { c -> c in '0'..'7' }
                }?.toLongOrNull(8)
            else -> part.takeIf {
                it.all { c -> c.isDigit() }
            }?.toLongOrNull(10)
        }
        return value?.takeIf { it in 0..0xFFFF_FFFFL }
    }

    /** The 32-bit address an inet_aton shorthand
     *  host states ("127.1", "127.0.1", "0x7f.1",
     *  "0177.0.0.1", "2130706433", "0"), or null
     *  when [host] is not that shape. The last part
     *  encodes the remaining bytes, exactly as the
     *  resolver reads it — a proxy URL in shorthand
     *  is the same loopback as 127.0.0.1. */
    private fun atonAddress(host: String): Long? {
        val parts = host.split('.')
        if (parts.size !in 1..4) return null
        val numbers = parts.map { atonNumber(it) }
        if (numbers.any { it == null }) return null
        val values = numbers.filterNotNull()
        if (values.dropLast(1).any { it > 255 }) {
            return null
        }
        val lastLimit = 1L shl (8 * (5 - values.size))
        if (values.last() >= lastLimit) return null
        var address = values.last()
        for ((index, value) in values.dropLast(1)
            .withIndex()) {
            address = address or
                (value shl (24 - 8 * index))
        }
        return address
    }

    /** Loopback/unspecified IPv6: ::1, ::, and the
     *  IPv4-mapped/compatible spellings of a
     *  loopback IPv4 (::ffff:127.0.0.1,
     *  ::ffff:7f00:1, ::127.1). */
    private fun isLoopbackIpv6(host: String): Boolean {
        val text = host.substringBefore('%')
        val tail = text.substringAfterLast(':')
        // An IPv4 tail counts as two groups.
        val ipv4Tail = if ('.' in tail) {
            atonAddress(tail)
        } else {
            null
        }
        if ('.' in tail && ipv4Tail == null) return false
        val body = if (ipv4Tail != null) {
            // The prefix keeps its trailing colon(s):
            // "::" + "0:0" and "::ffff:" + "0:0" are
            // both the two placeholder groups.
            text.dropLast(tail.length) + "0:0"
        } else {
            text
        }
        val halves = body.split("::")
        if (halves.size > 2) return false
        fun groups(side: String): List<Int>? =
            if (side.isEmpty()) {
                emptyList()
            } else {
                side.split(':').map {
                    it.takeIf { g ->
                        g.length in 1..4 && g.all { c ->
                            c.isDigit() ||
                                c.lowercaseChar() in 'a'..'f'
                        }
                    }?.toIntOrNull(16) ?: return null
                }
            }
        val expanded: List<Int> = if (halves.size == 2) {
            val left = groups(halves[0]) ?: return false
            val right = groups(halves[1]) ?: return false
            if (left.size + right.size > 7) return false
            left + List(8 - left.size - right.size) { 0 } +
                right
        } else {
            groups(body)?.takeIf { it.size == 8 }
                ?: return false
        }
        val groups8 = if (ipv4Tail != null) {
            expanded.dropLast(2) + listOf(
                (ipv4Tail shr 16).toInt(),
                (ipv4Tail and 0xFFFF).toInt()
            )
        } else {
            expanded
        }
        if (groups8.dropLast(1).all { it == 0 } &&
            groups8.last() in 0..1
        ) {
            return true
        }
        // ::ffff:a.b.c.d (mapped) and ::a.b.c.d
        // (compatible): judge the embedded IPv4.
        val embedded = (groups8[6].toLong() shl 16) or
            groups8[7].toLong()
        val prefixMapped = groups8.take(5)
            .all { it == 0 } && groups8[5] == 0xFFFF
        val prefixCompatible = groups8.take(6)
            .all { it == 0 }
        return (prefixMapped || prefixCompatible) &&
            isLoopbackIpv4(embedded)
    }

    /** 127.0.0.0/8, plus 0.0.0.0/8 ("this host" —
     *  never a real CDN, and 0 / 0.0.0.0 is how a
     *  local proxy states itself). */
    private fun isLoopbackIpv4(address: Long): Boolean {
        val firstOctet = (address shr 24) and 0xFF
        return firstOctet == 127L || firstOctet == 0L
    }

    private fun isLoopbackHost(rawHost: String): Boolean {
        // Percent-decode once (%31%32%37.1): the
        // resolver may read what the string hides.
        val decoded = StringBuilder()
        var i = 0
        while (i < rawHost.length) {
            val hex = if (
                rawHost[i] == '%' && i + 2 < rawHost.length
            ) {
                rawHost.substring(i + 1, i + 3)
                    .toIntOrNull(16)
            } else {
                null
            }
            if (hex != null) {
                decoded.append(hex.toChar())
                i += 3
            } else {
                decoded.append(rawHost[i])
                i++
            }
        }
        val host = decoded.toString()
        return host == "localhost" ||
            host.endsWith(".localhost") ||
            (if (':' in host) {
                isLoopbackIpv6(host)
            } else {
                atonAddress(host)
                    ?.let { isLoopbackIpv4(it) } == true
            })
    }

    /** True when [uri] must bypass the cache: any
     *  non-http(s) scheme, and every loopback host
     *  (localhost / *.localhost, 127.0.0.0/8 in any
     *  inet_aton shorthand — 127.1, 0x7f.1,
     *  2130706433 — ::1 and its mapped spellings,
     *  0.0.0.0/8) — the ephemeral local-proxy
     *  shape. Pure, on the URI string so it needs
     *  no Android Uri. */
    internal fun playbackCacheBypass(uri: String): Boolean {
        val trimmed = uri.trim()
        val schemeEnd = trimmed.indexOf("://")
        if (schemeEnd <= 0) return true
        val scheme = trimmed.substring(0, schemeEnd)
            .lowercase()
        if (scheme != "http" && scheme != "https") {
            return true
        }
        val authority = trimmed.substring(schemeEnd + 3)
            .substringBefore('/').substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('@')
        val host = if (authority.startsWith("[")) {
            authority.substringBefore(']')
                .removePrefix("[")
        } else {
            authority.substringBefore(':')
        }.trim().lowercase().trimEnd('.')
        return host.isBlank() || isLoopbackHost(host)
    }

    /**
     * A cache-backed [DataSource.Factory] over [upstream] —
     * the factory the player already uses for the playing
     * link — with loopback/proxy requests bypassing to
     * [upstream] directly. This shape cannot see the
     * upstream factory's default request properties, so
     * header identity covers per-request headers only;
     * prefer the [headers] overload when the caller knows
     * the link's header set.
     */
    fun factory(
        context: Context,
        upstream: DataSource.Factory
    ): DataSource.Factory =
        factory(context, upstream, emptyMap())

    /**
     * As [factory], with the link's [headers] folded
     * (hashed, never stored raw) into every cache key,
     * so the same URL under a different Cookie/Referer/
     * User-Agent never serves another identity's bytes.
     */
    fun factory(
        context: Context,
        upstream: DataSource.Factory,
        headers: Map<String, String>
    ): DataSource.Factory {
        val cacheFactory = CacheDataSource.Factory()
            .setCache(simpleCache(context))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(
                CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR
            )
            .setCacheKeyFactory(
                CacheKeyFactory { dataSpec ->
                    cacheKeyFor(
                        uri = dataSpec.uri.toString(),
                        explicitKey = dataSpec.key,
                        headers = headers,
                        requestHeaders =
                            dataSpec.httpRequestHeaders
                    )
                }
            )
        return BypassRoutingFactory(upstream, cacheFactory)
    }

    /** Per-open routing: loopback/proxy (and
     *  non-http(s)) requests ride [upstream] directly,
     *  everything else rides the cache factory. The
     *  delegate is chosen at open(), when the URI is
     *  known; transfer listeners registered before
     *  open are forwarded to it. */
    private class BypassRoutingFactory(
        private val upstream: DataSource.Factory,
        private val cacheFactory: DataSource.Factory
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            BypassRoutingDataSource(upstream, cacheFactory)
    }

    private class BypassRoutingDataSource(
        private val upstream: DataSource.Factory,
        private val cacheFactory: DataSource.Factory
    ) : DataSource {
        private val listeners =
            mutableListOf<TransferListener>()
        private var delegate: DataSource? = null

        override fun addTransferListener(
            transferListener: TransferListener
        ) {
            listeners += transferListener
            delegate?.addTransferListener(transferListener)
        }

        override fun open(
            dataSpec: androidx.media3.datasource.DataSpec
        ): Long {
            val factory = if (
                playbackCacheBypass(dataSpec.uri.toString())
            ) {
                upstream
            } else {
                cacheFactory
            }
            val created = factory.createDataSource()
            listeners.forEach { created.addTransferListener(it) }
            delegate = created
            return created.open(dataSpec)
        }

        override fun read(
            buffer: ByteArray,
            offset: Int,
            length: Int
        ): Int = delegate?.read(buffer, offset, length)
            ?: throw IllegalStateException(
                "PlaybackCache data source read before open"
            )

        override fun getUri(): android.net.Uri? =
            delegate?.uri

        override fun getResponseHeaders():
            Map<String, List<String>> =
            delegate?.responseHeaders ?: emptyMap()

        override fun close() {
            delegate?.close()
            delegate = null
        }
    }

    /** Current on-disk size of the playback cache, in bytes. */
    fun sizeBytes(context: Context): Long {
        cache?.let { runCatching { return it.cacheSpace } }
        val dir = cacheDir(context)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /** Drop the whole playback cache (Settings' Clear
     *  action). The identity-version marker stands:
     *  clearing bytes is not a scheme change, and the
     *  next build must not clear a second time. */
    @Synchronized
    fun clear(context: Context) {
        runCatching { cache?.release() }
        cache = null
        runCatching { cacheDir(context).deleteRecursively() }
    }
}
