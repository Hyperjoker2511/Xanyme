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
    val u = raw.trim()
    if (u.isEmpty()) return null
    val base = baseUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
    return when {
        u.startsWith("http://", ignoreCase = true) ||
            u.startsWith("https://", ignoreCase = true) -> u
        u.startsWith("//") -> "https:$u"
        u.startsWith("/") -> base?.let { "$it$u" }
        u.contains('/') && u.substringBefore('/').contains('.') -> "https://$u"
        else -> base?.let { "$it/$u" }
    }
}
