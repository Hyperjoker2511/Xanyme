package eu.kanade.tachiyomi.network

import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.ThreadContextElement
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The ONE URL sanitizer for source-provided URLs (1.1.7,
 * extended 1.23.16 rows 628-630).
 *
 * Convicted failure: scheme-less links scraped from a
 * hoster/embed page ("//host/…", "cdn.host/file", a relative
 * path, "blob:https://…", "https:/host", backslash and
 * &amp; shapes) reached OkHttp raw and killed the whole
 * video-list load with "Expected URL scheme 'http' or
 * 'https' but no scheme was found" — the failed servers
 * (Yuki/Beep/Zuna/Zoro) read as a link the player can't use.
 *
 * Every host door routes through here: Requests GET/POST/
 * PUT/DELETE, the keiyoushi helpers, AnimeHttpSource's
 * defaults, fetchHoster's hoster/returned URLs, and the
 * video/subtitle/audio URLs a link carries. A shape that
 * cannot be made into an http(s) URL is a typed plain
 * failure ([UnusableUrlException], shape class only — never
 * the raw signed URL), never a raw scheme-less string handed
 * to OkHttp.
 *
 * Shapes covered, in order:
 *  - absolute http:// or https:// — byte-identical;
 *  - blob:<inner> — unwrapped to its inner URL (a bare
 *    blob:uuid has no inner URL and is unusable);
 *  - &amp; / &#38; entities and \/ escapes — unescaped;
 *  - backslash separators ("https:\\host\a", "\\host\a",
 *    "cdn.host\a") — read as slashes;
 *  - single-slash / no-slash scheme ("https:/host",
 *    "https:host/path") — repaired to https://;
 *  - protocol-relative "//host/path" (extra slashes too);
 *  - root-relative "/path" — against the base ORIGIN;
 *  - bare host, with or without path/port/query
 *    ("cdn.host", "cdn.host:8443/a.m3u8") — gains https;
 *  - any other relative path — resolved against [baseUrl]
 *    (the source's own base, via [SourceUrlContext] when an
 *    extension helper has no base of its own).
 *
 * Returns null for blank input and for input that cannot be
 * made usable; [requireHttpUrl] turns that into the typed
 * failure. Callers building playable links skip the item.
 */

/** Typed plain failure for a link no door can use. The
 *  message carries the shape class only (Diagnostics-safe:
 *  no host, path or signed query ever rides it). */
class UnusableUrlException(val shape: String) :
    IllegalArgumentException(
        "unusable link shape ($shape): " +
            "link player can't use"
    )

/** Diagnostics shape class of a raw link: what KIND of
 *  address the source handed over, never the address. */
fun urlShapeClass(raw: String?): String {
    val u = raw?.trim().orEmpty()
    return when {
        u.isEmpty() -> "blank"
        u.equals("null", true) ||
            u.equals("about:blank", true) -> "placeholder"
        u.startsWith("blob:", true) -> "blob"
        hasLinkEscapes(u) -> "escaped-link"
        u.contains("\\/") -> "escaped-slash"
        u.contains('\\') -> "backslash"
        u.startsWith("http://", true) -> "http"
        u.startsWith("https://", true) -> "https"
        Regex("(?i)^https?:/[^/]").containsMatchIn(u) ||
            Regex("(?i)^https?:[^/\\s]").containsMatchIn(u) ->
            "single-slash-scheme"
        u.startsWith("//") -> "protocol-relative"
        u.startsWith("/") -> "root-relative"
        u.contains("://") -> "other-scheme"
        isBareHostShape(u) -> "bare-host"
        else -> "relative-path"
    }
}

private fun isBareHostShape(u: String): Boolean {
    val authority = u.substringBefore('/').substringBefore('?')
        .substringBefore('#')
    val host = authority.substringBefore(':')
    if (host.equals("localhost", true)) return true
    // Bare IPv4 host (192.168.1.1:8080/v.m3u8): four
    // numeric labels are a host, never a filename.
    if (isIpv4Host(host)) return true
    // Bracketed IPv6 authority ([::1]:8080/v).
    if (authority.startsWith("[") &&
        authority.contains("]")
    ) {
        return true
    }
    if (!host.contains('.')) return false
    val labels = host.split('.')
    if (labels.any { it.isEmpty() }) return false
    // Last label is a TLD word, not a file extension on a
    // relative filename ("video.mp4" is a path, not a host)
    // — a bare host either has 3+ labels, a port, a path,
    // or a known-shape two-label domain with a path/query.
    val tld = labels.last()
    if (!tld.all { it.isLetter() } || tld.length < 2) return false
    val hasPathOrQuery = u.length > authority.length
    val hasPort = authority.contains(':')
    // Dotted filename stays RELATIVE (second-review
    // P2): "subs.en.vtt" / "english.subs.srt" /
    // "en.vtt?x=1" end in a file extension with no
    // port — a filename beside the page, never the
    // host https://subs.en.vtt. A real host carrying
    // a file ("cdn.example.com/v/1.m3u8") ends its
    // AUTHORITY in a TLD and is untouched.
    if (!hasPort &&
        tld.lowercase() in FILE_EXTENSIONS
    ) {
        return false
    }
    return hasPathOrQuery || hasPort || labels.size >= 3 ||
        tld.lowercase() !in FILE_EXTENSIONS
}

private fun isIpv4Host(host: String): Boolean {
    val parts = host.split('.')
    return parts.size == 4 && parts.all {
        it.isNotEmpty() && it.length <= 3 &&
            it.all { c -> c.isDigit() } &&
            (it.toIntOrNull() ?: 256) in 0..255
    }
}

private val FILE_EXTENSIONS = setOf(
    "mp4", "m3u8", "mkv", "webm", "mpd", "ts", "m4s",
    "mov", "avi", "flv", "vtt", "srt", "ass", "ssa",
    "sbv", "ttml", "dfxp", "json", "xml", "txt",
    "html", "htm", "php", "css", "js", "jpg", "jpeg",
    "png", "webp", "gif", "svg", "mp3", "m4a", "aac",
    "opus", "flac", "wav", "zip"
)

/**
 * Per-source current base for extension helpers that take
 * no base argument (Requests/keiyoushi GET): the bridge
 * sets it around every source call, so a relative link an
 * extension fetches resolves against ITS source, never a
 * neighbour's.
 *
 * Coroutine-context element (fresh-review P1): a bare
 * ThreadLocal is unsafe across suspension — the extension
 * resumes on another IO thread and reads a neighbour's
 * base (or none). The element rides the coroutine context
 * and [ThreadContextElement] re-installs the ThreadLocal
 * on every resume / restores it on suspend, so plain
 * non-suspend helpers (Requests GET) still read it on
 * whatever thread the extension is running on.
 */
object SourceUrlContext {
    @PublishedApi internal val local = ThreadLocal<String?>()

    fun currentBase(): String? = local.get()

    /** Context element carrying [baseUrl], or empty when
     *  there is no base to carry. */
    fun element(baseUrl: String?): CoroutineContext {
        val clean = baseUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: return EmptyCoroutineContext
        return SourceUrlContextElement(clean)
    }

    /** Suspend road: the base survives dispatcher switches
     *  inside [block] (extension code included). */
    suspend fun <T> withBaseSuspend(
        baseUrl: String?,
        block: suspend () -> T
    ): T = withContext(element(baseUrl)) { block() }

    inline fun <T> withBase(baseUrl: String?, block: () -> T): T {
        val previous = local.get()
        val clean = baseUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (clean != null) local.set(clean) else local.remove()
        try {
            return block()
        } finally {
            if (previous != null) local.set(previous)
            else local.remove()
        }
    }
}

internal class SourceUrlContextElement(
    private val baseUrl: String
) : ThreadContextElement<String?>, CoroutineContext.Element {
    companion object Key :
        CoroutineContext.Key<SourceUrlContextElement>

    override val key: CoroutineContext.Key<*> get() = Key

    override fun updateThreadContext(
        context: CoroutineContext
    ): String? {
        val previous = SourceUrlContext.local.get()
        SourceUrlContext.local.set(baseUrl)
        return previous
    }

    override fun restoreThreadContext(
        context: CoroutineContext,
        oldState: String?
    ) {
        if (oldState != null) {
            SourceUrlContext.local.set(oldState)
        } else {
            SourceUrlContext.local.remove()
        }
    }
}


/** JS/HTML escapes embed pages emit inside links:
 *  \u0026 & \u002f / \u003d = &#x26; &. Only these
 *  clearly-escaped forms are repaired; %XX signed bytes
 *  are never touched. */
internal fun unescapeLinkEscapes(u: String): String {
    var out = u
        .replace("&amp;", "&", ignoreCase = true)
        .replace("&#38;", "&")
        .replace("&#x26;", "&", ignoreCase = true)
        .replace("\\/", "/")
    out = Regex("\\\\u([0-9a-fA-F]{4})").replace(out) { m ->
        val code = m.groupValues[1].toIntOrNull(16)
        if (code != null && code in 0x20..0x7e) {
            code.toChar().toString()
        } else {
            m.value
        }
    }
    return out
}

internal fun hasLinkEscapes(u: String): Boolean =
    u.contains("&amp;", true) || u.contains("&#38;") ||
        u.contains("&#x26;", true) || u.contains("\\/") ||
        Regex("\\\\u00(26|2f|3d)", RegexOption.IGNORE_CASE)
            .containsMatchIn(u)

fun normalizeUrlForHttp(raw: String, baseUrl: String? = null): String? =
    normalizeUrlForHttp(raw, baseUrl, depth = 0)

private fun normalizeUrlForHttp(
    raw: String,
    baseUrl: String?,
    depth: Int
): String? {
    if (depth > 4) return null
    var u = raw.trim()
    // Paired wrapping quotes/brackets only: a trailing
    // quote that is part of a signed token stays.
    if (u.length >= 2 &&
        ((u.first() == '"' && u.last() == '"') ||
            (u.first() == '\'' && u.last() == '\'') ||
            (u.first() == '<' && u.last() == '>'))
    ) {
        u = u.substring(1, u.length - 1).trim()
    }
    if (u.isEmpty() ||
        u.equals("null", true) ||
        u.equals("about:blank", true)
    ) {
        return null
    }
    // Absolute signed URL that already parses: byte-
    // identical, always. Only a CLEARLY escaped form
    // (HTML entity / JSON slash escape) is repaired, and
    // only that escape — backslashes, spaces and quotes
    // inside a signed query are the signer's bytes.
    if ((u.startsWith("http://", true) ||
            u.startsWith("https://", true)) &&
        u.toHttpUrlOrNull() != null
    ) {
        if (!hasLinkEscapes(u)) return u
        val repaired = unescapeLinkEscapes(u)
        return repaired.takeIf {
            it.toHttpUrlOrNull() != null
        } ?: u
    }
    // HTML entities scraped from embed pages.
    u = unescapeLinkEscapes(u)
        .replace("&quot;", "\"", ignoreCase = true)
        .trim().trim('"', '\'')
    u = u.replace("\r", "").replace("\n", "")
        .replace("\t", "").trim()
    if (u.isEmpty()) return null
    // blob: wraps the real address (or nothing usable).
    if (u.startsWith("blob:", ignoreCase = true)) {
        val inner = u.substring(5).trim()
        // blob:<uuid> carries NO address: resolving the
        // uuid against the source base invents a URL the
        // source never gave. Only an inner absolute /
        // protocol-relative / bare-host address unwraps.
        val innerIsAddress = inner.startsWith("http://", true) ||
            inner.startsWith("https://", true) ||
            inner.startsWith("//") || isBareHostShape(inner)
        return if (!innerIsAddress) null
        else normalizeUrlForHttp(inner, null, depth + 1)
    }
    // Backslash separators read as slashes when the shape
    // is URL-like (scheme, leading pair, or dotted host).
    if (u.contains('\\')) {
        u = u.replace('\\', '/')
    }
    val base = (baseUrl ?: if (depth == 0) {
        SourceUrlContext.currentBase()
    } else {
        null
    })
        ?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { normalizeUrlForHttp(it, null, depth + 1) }
    val resolved = when {
        u.startsWith("http://", ignoreCase = true) ||
            u.startsWith("https://", ignoreCase = true) -> u
        // Single-slash / no-slash scheme repair.
        Regex("(?i)^https?:/[^/].*").matches(u) ->
            u.replaceFirst(Regex("(?i)^(https?):/"), "$1://")
        Regex("(?i)^https?:[^/\\s].*").matches(u) ->
            u.replaceFirst(Regex("(?i)^(https?):"), "$1://")
        // Protocol-relative, extra slashes included.
        u.startsWith("//") ->
            "https://" + u.trimStart('/')
        u.startsWith("/") -> base?.let { originOf(it) + u }
        u.contains("://") -> null
        isBareHostShape(u) -> "https://$u"
        else -> base?.let { resolveRelative(it, u) }
    } ?: return null
    // Illegal-in-a-path characters from opaque ids /
    // relative shapes (slug|ep|type|provider) encode
    // to a stable path instead of failing the gate:
    // the shape stays distinct and fetchable, never a
    // throw. Absolute signed URLs returned above are
    // untouched (byte-identical rule).
    val cleaned = resolved
        .replace(" ", "%20")
        .replace("|", "%7C")
        .replace("^", "%5E")
        .replace("`", "%60")
        .replace("{", "%7B")
        .replace("}", "%7D")
        .replace("<", "%3C")
        .replace(">", "%3E")
        .replace("\"", "%22")
    // Final gate: only a URL OkHttp itself accepts leaves
    // this door. The string stays byte-identical when it
    // already parsed (working sources feel nothing).
    return cleaned.takeIf { it.toHttpUrlOrNull() != null }
}

private fun originOf(base: String): String {
    val schemeEnd = base.indexOf("://")
    if (schemeEnd < 0) return base.trimEnd('/')
    val pathStart = base.indexOf('/', schemeEnd + 3)
    return if (pathStart < 0) base else base.substring(0, pathStart)
}

private fun resolveRelative(base: String, relative: String): String? =
    runCatching {
        // URI.resolve throws on a raw space ("my file.vtt"
        // is a real relative shape from embed pages) and
        // on opaque-id pipes; encode both to the stable
        // path form.
        java.net.URI(base)
            .resolve(
                relative.replace(" ", "%20")
                    .replace("|", "%7C")
                    .replace("^", "%5E")
                    .replace("`", "%60")
                    .replace("{", "%7B")
                    .replace("}", "%7D")
                    .replace("<", "%3C")
                    .replace(">", "%3E")
                    .replace("\"", "%22")
            )
            .toString()
    }.getOrNull()?.takeIf {
        it.startsWith("http://", true) ||
            it.startsWith("https://", true)
    }

/** Normalize or fail plainly and typed — the door every
 *  request builder uses, so a scheme-less raw string can
 *  never reach OkHttp again. */
fun requireHttpUrl(raw: String, baseUrl: String? = null): String =
    normalizeUrlForHttp(raw, baseUrl)
        ?: throw UnusableUrlException(urlShapeClass(raw))

/**
 * Universal playback URL sanitizer: accepts HTTP(S) (via
 * [normalizeUrlForHttp]) plus non-HTTP schemes Media3 can
 * play natively (`rtsp://`, `rtsps://`, `content://`,
 * `file://`, `data:`), unwraps `blob:` and Android
 * `intent://` fallback URLs. Null only for empty or
 * genuinely unplayable input.
 */
fun normalizeUrlForPlayback(raw: String, baseUrl: String? = null): String? {
    var u = raw.trim()
    if (u.length >= 2 &&
        ((u.first() == '"' && u.last() == '"') ||
            (u.first() == '\'' && u.last() == '\''))
    ) {
        u = u.substring(1, u.length - 1).trim()
    }
    if (u.isEmpty()) return null
    // Signed absolute: normalizeUrlForHttp owns the
    // byte-identical / clearly-escaped rule below.
    if (hasLinkEscapes(u)) u = unescapeLinkEscapes(u)
    u = u.replace("\r", "").replace("\n", "")
        .replace("\t", "").trim()
    if (u.isEmpty()) return null
    if (u.startsWith("blob:", ignoreCase = true)) {
        val inner = u.substring(5).trim()
        val innerIsAddress = inner.startsWith("http://", true) ||
            inner.startsWith("https://", true) ||
            inner.startsWith("//") || isBareHostShape(inner)
        return if (!innerIsAddress) null
        else normalizeUrlForPlayback(inner, null)
    }
    if (u.startsWith("intent://", ignoreCase = true)) {
        val fallback = Regex(
            """S\.browser_fallback_url=([^;#]+)""",
            RegexOption.IGNORE_CASE
        ).find(u)?.groupValues?.get(1)
            ?.let {
                runCatching {
                    java.net.URLDecoder.decode(it, "UTF-8")
                }.getOrNull()
            }
        if (!fallback.isNullOrBlank()) {
            return normalizeUrlForPlayback(fallback, baseUrl)
        }
        val scheme = Regex(
            """scheme=([a-z0-9+.-]+)""", RegexOption.IGNORE_CASE
        ).find(u)?.groupValues?.get(1)?.lowercase()
        val body = u.substringAfter("://")
            .substringBefore("#Intent;")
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
        return if (u.contains(' ') &&
            !u.startsWith("data:", ignoreCase = true)
        ) {
            u.replace(" ", "%20")
        } else {
            u
        }
    }
    return normalizeUrlForHttp(u, baseUrl)
}
