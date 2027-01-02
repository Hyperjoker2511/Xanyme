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

    /** One normalization for every typing read: trim,
     *  lowercase, unescape the two escapes sources
     *  actually emit inside URLs (\/ and &amp;), so
     *  "HTTPS:\\/\\/CDN\\/PL.M3U8?A=1&amp;B=2" types
     *  exactly like its plain form. */
    private fun normalized(url: String): String {
        val base = url.trim().lowercase()
            .replace("\\/", "/")
            .replace("&amp;", "&")
        // 1.23.33 link matrix: percent-encoded type
        // tokens (%2Em3u8, type=application%2Fx-mpegurl)
        // type like their plain form. Decode once,
        // typing only — playback URL untouched.
        return Regex("%([0-9a-f]{2})").replace(base) { m ->
            m.groupValues[1].toIntOrNull(16)
                ?.toChar()?.toString() ?: m.value
        }
    }

    internal fun hasProgressiveExtension(url: String): Boolean {
        val path = normalized(url)
            .substringBefore('?').substringBefore('#')
        return PROGRESSIVE_EXTENSIONS.any { path.endsWith(it) }
    }

    /**
     * Explicit format the URL itself declares, or null.
     * Precedence, strictest evidence first:
     *  1. RTSP scheme.
     *  2. A progressive extension in the PATH wins over
     *     every query hint (movie.mp4?x=.m3u8 is a file,
     *     never a playlist) — returns null so Media3
     *     infers/sniffs the container.
     *  3. Path extension: .m3u8/.m3u HLS, .mpd DASH,
     *     .ism/.isml SmoothStreaming, .txt/.text HLS
     *     (disguised playlist text).
     *  4. Query declaration: a .m3u8/.mpd/.ism token in
     *     the query (the convicted ?t.m3u8 shape), or a
     *     format key (mime/type/format/output/container)
     *     naming hls/m3u8/dash/mpd/ss/smoothstreaming.
     *     An unrelated key's value never types a stream.
     *  5. Whole path segments: hls / master / playlist
     *     (extensionless) read HLS, dash reads DASH,
     *     smoothstreaming reads SS. A segment must BE
     *     the word (or start master-/playlist-), never
     *     merely contain it ("masterful", "playlists"
     *     and "hls2" declare nothing).
     * Anything else is null — no format is invented.
     */
    fun explicitMime(url: String): String? {
        val u = normalized(url)
        if (u.isEmpty()) return null
        if (u.startsWith("rtsp://") ||
            u.startsWith("rtsps://")
        ) {
            return MimeTypes.APPLICATION_RTSP
        }
        val noFragment = u.substringBefore('#')
        val path = noFragment.substringBefore('?')
        val query = noFragment.substringAfter('?', "")
        // Progressive path extension wins over the query.
        if (PROGRESSIVE_EXTENSIONS.any { path.endsWith(it) }) {
            return null
        }
        when {
            path.endsWith(".m3u8") || path.endsWith(".m3u") ->
                return MimeTypes.APPLICATION_M3U8
            path.endsWith(".mpd") ->
                return MimeTypes.APPLICATION_MPD
            path.endsWith(".ism") || path.endsWith(".isml") ||
                path.contains(".ism/manifest") ||
                path.contains(".isml/manifest") ->
                return MimeTypes.APPLICATION_SS
            path.endsWith(".txt") || path.endsWith(".text") ->
                return MimeTypes.APPLICATION_M3U8
        }
        // Query declaration.
        if (query.isNotEmpty()) {
            val formatKeys = setOf(
                "mime", "type", "format", "output",
                "container", "streamtype", "stream_type"
            )
            for (pair in query.split('&', ';')) {
                if (pair.isBlank()) continue
                val key = pair.substringBefore('=')
                    .trim()
                val value = pair.substringAfter('=', "")
                    .trim()
                // Bare token (?t.m3u8, ?m3u8): the
                // token itself declares the format.
                val bare = if (value.isEmpty()) key else ""
                when {
                    bare.endsWith(".m3u8") ||
                        bare == "m3u8" || bare == "hls" ->
                        return MimeTypes.APPLICATION_M3U8
                    bare.endsWith(".mpd") || bare == "mpd" ->
                        return MimeTypes.APPLICATION_MPD
                    bare.endsWith(".ism") ||
                        bare.endsWith(".isml") ->
                        return MimeTypes.APPLICATION_SS
                }
                if (key in formatKeys) {
                    when (value) {
                        "hls", "m3u8", "application/x-mpegurl",
                        "application%2fx-mpegurl",
                        "application/vnd.apple.mpegurl",
                        "application%2fvnd.apple.mpegurl" ->
                            return MimeTypes.APPLICATION_M3U8
                        "dash", "mpd", "application/dash+xml",
                        "application%2fdash+xml" ->
                            return MimeTypes.APPLICATION_MPD
                        "ss", "ism", "smoothstreaming",
                        "application/vnd.ms-sstr+xml",
                        "application%2fvnd.ms-sstr+xml" ->
                            return MimeTypes.APPLICATION_SS
                    }
                }
                // A declared playlist/manifest address
                // riding as a value (?file=pl.m3u8):
                // the extension token is the evidence,
                // bounded so ".m3u8x" declares nothing.
                if (Regex("""\.m3u8(?![a-z0-9])""")
                        .containsMatchIn(value)
                ) {
                    return MimeTypes.APPLICATION_M3U8
                }
                if (Regex("""\.mpd(?![a-z0-9])""")
                        .containsMatchIn(value)
                ) {
                    return MimeTypes.APPLICATION_MPD
                }
                if (Regex("""\.isml?(?![a-z0-9])""")
                        .containsMatchIn(value)
                ) {
                    return MimeTypes.APPLICATION_SS
                }
            }
        }
        // Whole-segment path evidence (extensionless
        // master/playlist included). The authority is
        // not a segment: a host named "hls.example"
        // declares nothing.
        val pathOnly = if ("://" in path) {
            path.substringAfter("://")
                .substringAfter('/', "")
        } else {
            path.trimStart('/')
        }
        val segments = pathOnly.split('/')
            .filter { it.isNotEmpty() }
        fun segmentIs(word: String): Boolean =
            segments.any { segment ->
                segment == word ||
                    segment.startsWith("$word-") ||
                    segment.startsWith(word + "_") ||
                    segment.startsWith("$word.")
            }
        return when {
            segmentIs("dash") -> MimeTypes.APPLICATION_MPD
            segmentIs("smoothstreaming") ->
                MimeTypes.APPLICATION_SS
            segmentIs("hls") || segmentIs("master") ||
                segmentIs("playlist") ->
                MimeTypes.APPLICATION_M3U8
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
