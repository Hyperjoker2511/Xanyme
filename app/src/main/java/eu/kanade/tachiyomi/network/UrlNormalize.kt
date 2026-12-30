package eu.kanade.tachiyomi.network

/**
 * The ONE URL sanitizer for source-provided URLs (1.1.7).
 *
 * Convicted failure (owner's TV photo, 2026-12-01): "Loading videos
 * from 123Anime — IllegalArgumentException: Expected URL scheme
 * 'http' or 'https' but no scheme was found for …". Sources build
 * their requests through the HOST's helpers ([GET], [POST], the
 * keiyoushi get/post helpers), and those parsed the URL strictly
 * with OkHttp — so a scheme-less link scraped from a hoster/embed
 * page (protocol-relative "//host/…", a bare "cdn.host/file", a
 * relative path) killed the whole video-list load inside the
 * source's own fetch, before a single playable link came back.
 * Sources whose links are absolute were never affected ("some
 * sources are working, some not working" — the owner's own split).
 *
 * Shapes covered, in order:
 *  - absolute http:// or https:// — returned BYTE-IDENTICAL (the
 *    working sources must not feel this function at all);
 *  - protocol-relative "//host/path" — gains https;
 *  - root-relative "/path" — resolved against [baseUrl] when given;
 *  - bare host/path ("cdn.host/file.mp4": dotted first segment and
 *    a path) — gains https;
 *  - any other relative path — resolved against [baseUrl].
 *
 * Returns null for blank input, and for relative input with no
 * base to resolve against; callers that must preserve the old
 * strict behaviour fall back to the raw string (which then throws
 * the same OkHttp error it always did), and callers building
 * playable links skip the item instead.
 */
fun normalizeUrlForHttp(raw: String, baseUrl: String? = null): String? {
    var u = raw.trim().trim('"', '\'')
    if (u.isEmpty()) return null
    // Unescape common JSON/JS scraped URL artifacts (e.g. "https:\/\/host\/a.m3u8").
    if (u.contains("\\/")) {
        u = u.replace("\\/", "/")
    }
    if (u.contains('\r') || u.contains('\n') || u.contains('\t')) {
        u = u.replace("\r", "").replace("\n", "").replace("\t", "").trim()
    }
    if (u.isEmpty()) return null
    val base = baseUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
    val resolved = when {
        u.startsWith("http://", ignoreCase = true) ||
            u.startsWith("https://", ignoreCase = true) -> u
        u.startsWith("//") -> "https:$u"
        u.startsWith("/") -> base?.let { "$it$u" }
        u.contains("://") -> null
        u.contains('/') && u.substringBefore('/').contains('.') -> "https://$u"
        else -> base?.let { "$it/$u" }
    } ?: return null
    // Keep already-clean URLs byte-identical; encode raw spaces that break OkHttp/Uri parsing.
    return if (resolved.contains(' ')) resolved.replace(" ", "%20") else resolved
}

/**
 * Universal playback URL sanitizer: accepts HTTP(S) (via [normalizeUrlForHttp])
 * plus non-HTTP schemes that Media3 can play natively (`rtsp://`, `rtsps://`,
 * `content://`, `file://`, `data:`), and unwraps Android `intent://` URLs with
 * an embedded `S.browser_fallback_url` when present. Returns null only for
 * empty or genuinely unplayable input.
 */
fun normalizeUrlForPlayback(raw: String, baseUrl: String? = null): String? {
    var u = raw.trim().trim('"', '\'')
    if (u.isEmpty()) return null
    if (u.contains("\\/")) {
        u = u.replace("\\/", "/")
    }
    u = u.replace("\r", "").replace("\n", "").replace("\t", "").trim()
    if (u.isEmpty()) return null
    if (u.startsWith("intent://", ignoreCase = true)) {
        val fallback = Regex("""S\.browser_fallback_url=([^;#]+)""", RegexOption.IGNORE_CASE)
            .find(u)?.groupValues?.get(1)
            ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
        if (!fallback.isNullOrBlank()) {
            return normalizeUrlForPlayback(fallback, baseUrl)
        }
        val scheme = Regex("""scheme=([a-z0-9+.-]+)""", RegexOption.IGNORE_CASE)
            .find(u)?.groupValues?.get(1)?.lowercase()
        val body = u.substringAfter("://").substringBefore("#Intent;")
        if (!scheme.isNullOrBlank() && body.isNotBlank()) {
            return normalizeUrlForPlayback("$scheme://$body", baseUrl)
        }
        return null
    }
    if (u.startsWith("rtsp://", ignoreCase = true) ||
        u.startsWith("rtsps://", ignoreCase = true) ||
        u.startsWith("content://", ignoreCase = true) ||
        u.startsWith("file://", ignoreCase = true) ||
        u.startsWith("data:", ignoreCase = true)
    ) {
        return if (u.contains(' ') && !u.startsWith("data:", ignoreCase = true)) {
            u.replace(" ", "%20")
        } else {
            u
        }
    }
    return normalizeUrlForHttp(u, baseUrl)
}
