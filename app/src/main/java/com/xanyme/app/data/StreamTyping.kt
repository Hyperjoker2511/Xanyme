package com.xanyme.app.data

import androidx.media3.common.MimeTypes

/**
 * Explicit stream typing (1.1.9) — the fix for the 1.1.8 box
 * failure the owner photographed: "Playing the stream" died with
 * ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED /
 * UnrecognizedInputFormatException ("none of the available
 * extractors could read the stream").
 *
 * Convicted with live evidence (2026-12-02): the real 123Anime
 * flow hands the player an HLS master-playlist URL whose path has
 * NO extension (the ".m3u8" lives only in the query, `?t.m3u8`)
 * and whose bytes arrive with a lying `Content-Type: image/jpeg`.
 * The variant URLs inside are likewise extension-less. Media3
 * infers a MediaItem's type from its URI; an extension-less URI
 * infers OTHER, which routes to the progressive extractors — and
 * playlist text is not a container any of them recognises.
 *
 * The rule: when the URL itself declares the format — in its path
 * OR its query — the MediaItem carries that MIME type explicitly,
 * so the HLS/DASH source is built directly and no sniffing is
 * involved. Anything else returns null and keeps Media3's normal
 * inference (real media files sniff fine).
 *
 * Hidden HLS (owner proof: AnimeX and others serve a playlist
 * from an extension-less URL that declares nothing): the first
 * play fails container-unsupported, the player retries the SAME
 * link once typed as HLS — silently, it is our typing miss, not
 * a viewer-facing fault — and when that retry reaches ready the
 * host + path SHAPE is learned here, so the next episode from
 * the same shape is typed HLS up front with no failed first
 * attempt and no extra probe request. The cache is in-memory
 * only, bounded, stores no query/signed token, never overrides
 * an explicit format (a stated .mp4/.mpd/.m3u8 always wins),
 * and an entry is evicted when an HLS-typed attempt fails as a
 * format error, so a wrong lesson costs at most one silent
 * untyped retry before the link walk moves on.
 */
object StreamTyping {

    private val PROGRESSIVE_EXTENSIONS = listOf(
        ".mp4", ".mkv", ".webm", ".avi", ".mov",
        ".mp3", ".m4a", ".aac", ".opus", ".ogg", ".flac", ".wav"
    )

    internal fun hasProgressiveExtension(url: String): Boolean {
        val path = url.lowercase().substringBefore('?').substringBefore('#')
        return PROGRESSIVE_EXTENSIONS.any { path.endsWith(it) }
    }

    fun explicitMime(url: String): String? {
        val u = url.lowercase()
        val path = u.substringBefore('?').substringBefore('#')
        val progressive = PROGRESSIVE_EXTENSIONS.any { path.endsWith(it) }
        return when {
            u.startsWith("rtsp://") || u.startsWith("rtsps://") -> MimeTypes.APPLICATION_RTSP
            path.endsWith(".m3u8") || u.contains(".m3u8") -> MimeTypes.APPLICATION_M3U8
            path.endsWith(".mpd") || u.contains(".mpd") -> MimeTypes.APPLICATION_MPD
            !progressive && (
                path.endsWith(".ism") ||
                    path.endsWith(".isml") ||
                    path.contains(".ism/manifest") ||
                    path.contains(".isml/manifest") ||
                    u.contains("format=smoothstreaming") ||
                    u.contains("mime=ism") ||
                    u.contains("type=ss")
                ) -> MimeTypes.APPLICATION_SS
            !progressive && (
                u.contains("mime=hls") ||
                    u.contains("type=hls") ||
                    u.contains("format=hls") ||
                    u.contains("type=m3u8") ||
                    u.contains("format=m3u8") ||
                    path.contains("/hls/")
                ) -> MimeTypes.APPLICATION_M3U8
            !progressive && (
                u.contains("mime=dash") ||
                    u.contains("type=dash") ||
                    u.contains("format=dash") ||
                    u.contains("type=mpd") ||
                    u.contains("format=mpd") ||
                    path.contains("/dash/")
                ) -> MimeTypes.APPLICATION_MPD
            else -> null
        }
    }

    /**
     * Sniff the real stream container/manifest type from the first bytes
     * (and Content-Type header as backstop). Handles extension-less links,
     * proxied playlists, and lying CDN Content-Type headers.
     */
    fun sniffStreamMime(headBytes: ByteArray, contentType: String? = null): String? {
        if (headBytes.isNotEmpty()) {
            val headText = runCatching {
                String(headBytes, 0, minOf(headBytes.size, 4096), Charsets.UTF_8)
            }.getOrDefault("").trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            val lower = headText.lowercase()
            when {
                lower.startsWith("#extm3u") ||
                    lower.contains("#ext-x-version") ||
                    lower.contains("#ext-x-stream-inf") ||
                    lower.contains("#ext-x-targetduration") ||
                    lower.contains("#ext-x-media-sequence") ->
                    return MimeTypes.APPLICATION_M3U8
                lower.contains("<mpd") || lower.contains("urn:mpeg:dash:schema:mpd") ->
                    return MimeTypes.APPLICATION_MPD
                lower.contains("<smoothstreamingmedia") -> return MimeTypes.APPLICATION_SS
            }
        }
        val type = contentType?.lowercase().orEmpty()
        return when {
            "mpegurl" in type || "application/x-mpegurl" in type -> MimeTypes.APPLICATION_M3U8
            "dash+xml" in type -> MimeTypes.APPLICATION_MPD
            "vnd.ms-sstr+xml" in type -> MimeTypes.APPLICATION_SS
            else -> null
        }
    }

    /** True when the leading bytes or Content-Type indicate an HTML error/challenge page. */
    fun looksLikeHtmlOrError(headBytes: ByteArray, contentType: String? = null): Boolean {
        val type = contentType?.lowercase().orEmpty()
        if ("text/html" in type || "application/xhtml" in type) return true
        if (headBytes.isEmpty()) return false
        val headText = runCatching {
            String(headBytes, 0, minOf(headBytes.size, 512), Charsets.UTF_8)
        }.getOrDefault("").trimStart('\uFEFF', ' ', '\t', '\r', '\n').lowercase()
        return headText.startsWith("<!doctype html") ||
            headText.startsWith("<html") ||
            headText.startsWith("<head") ||
            headText.startsWith("<body") ||
            headText.contains("just a moment...") ||
            headText.contains("cf-challenge")
    }

    /** How a prepare() call should type its MediaItem. */
    enum class MimeOverride { AUTO, FORCE_HLS, FORCE_DASH, FORCE_SS, FORCE_UNTYPED }

    /** The MIME type a MediaItem for [url] should carry under
     *  [override]: AUTO applies [explicitMime], then the
     *  learned hidden-HLS shapes; FORCE_HLS / FORCE_DASH /
     *  FORCE_SS are the recovery retries for a stream whose
     *  bytes defeated the extractors; FORCE_UNTYPED is the
     *  reverse safety for a URL that declared a format it
     *  doesn't actually serve. */
    fun mimeFor(url: String, override: MimeOverride): String? = when (override) {
        MimeOverride.AUTO -> explicitMime(url)
            ?: if (isLearnedHls(url)) {
                MimeTypes.APPLICATION_M3U8
            } else {
                null
            }
        MimeOverride.FORCE_HLS -> MimeTypes.APPLICATION_M3U8
        MimeOverride.FORCE_DASH -> MimeTypes.APPLICATION_MPD
        MimeOverride.FORCE_SS -> MimeTypes.APPLICATION_SS
        MimeOverride.FORCE_UNTYPED -> null
    }

    /**
     * May a container-unsupported failure on [url] retry
     * silently as HLS? Only when the URL declared NO format
     * at all: an explicit progressive file (.mp4/.mkv/…)
     * and an explicit .mpd/.m3u8 are protected — their own
     * recovery (untyped retry / link walk) owns them, and a
     * learned shape never retypes them either.
     */
    fun hiddenHlsRetryEligible(url: String): Boolean =
        explicitMime(url) == null &&
            !hasProgressiveExtension(url) &&
            !isLearnedHls(url)

    // ---- Learned hidden-HLS shapes ---------------------------

    /** Hard cap: a handful of hosts/shapes is the real
     *  population; the eldest lesson ages out first. */
    internal const val LEARNED_HLS_MAX = 64

    private val learnedHls =
        object : LinkedHashMap<String, Boolean>(
            LEARNED_HLS_MAX, 0.75f, true
        ) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Boolean>?
            ): Boolean = size > LEARNED_HLS_MAX
        }

    /**
     * Host + path-shape key for [url], or null when the URL
     * has no usable host. Token-looking segments (digits,
     * long hex, long mixed ids) collapse to "*", short
     * word segments stay, and the query/fragment — signed
     * tokens included — are never part of the key, so the
     * lesson matches the next episode's fresh signed URL
     * and stores nothing secret.
     */
    internal fun learnedHlsKey(url: String): String? {
        val noScheme = url.substringAfter("://", "")
        if (noScheme.isEmpty()) return null
        val host = noScheme.substringBefore('/')
            .substringBefore('?').substringBefore('#')
            .substringAfterLast('@').substringBefore(':')
            .trim().lowercase()
        if (host.isEmpty() || !host.contains('.')) return null
        // A loopback/LAN host is our own proxy or the
        // viewer's network, never a source shape: a lesson
        // keyed there would leak across unrelated sources.
        if (host == "localhost" ||
            host.startsWith("127.") ||
            host.startsWith("192.168.") ||
            host.startsWith("10.")
        ) {
            return null
        }
        val path = noScheme.substringAfter('/', "")
            .substringBefore('?').substringBefore('#')
        val shape = path.split('/').filter { it.isNotEmpty() }
            .joinToString("/") { segment ->
                val seg = segment.lowercase()
                    .substringBefore('.')
                when {
                    seg.isEmpty() -> "*"
                    seg.all { it.isDigit() } -> "*"
                    seg.length >= 5 &&
                        seg.any { it.isDigit() } -> "*"
                    seg.length >= 24 -> "*"
                    else -> seg.take(32)
                }
            }
        return host + "/" + shape
    }

    private fun learnable(url: String): String? {
        // Only an undeclared, non-progressive URL can teach:
        // an explicit format needs no lesson and a stated
        // progressive file must never be retyped by one.
        if (explicitMime(url) != null) return null
        if (hasProgressiveExtension(url)) return null
        return learnedHlsKey(url)
    }

    /** Record that [url] proved to be HLS (its FORCE_HLS
     *  retry reached ready). Returns true when stored. */
    fun learnHls(url: String): Boolean {
        val key = learnable(url) ?: return false
        synchronized(learnedHls) { learnedHls[key] = true }
        return true
    }

    /** True when [url]'s host+shape was learned as HLS.
     *  Explicit formats always win over the lesson. */
    fun isLearnedHls(url: String): Boolean {
        val key = learnable(url) ?: return false
        return synchronized(learnedHls) {
            learnedHls[key] == true
        }
    }

    /** Forget [url]'s lesson (an HLS-typed attempt failed
     *  as a format error — the shape is not HLS, or no
     *  longer is). */
    fun forgetHls(url: String) {
        val key = learnedHlsKey(url) ?: return
        synchronized(learnedHls) { learnedHls.remove(key) }
    }

    internal fun learnedHlsSizeForTest(): Int =
        synchronized(learnedHls) { learnedHls.size }

    internal fun clearLearnedHlsForTest() =
        synchronized(learnedHls) { learnedHls.clear() }
}
