package com.xanyme.app.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.jsoup.Jsoup
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest

// ============================================================
// Add site (Beta) — learned source profile + pure parsers
// Owns: learned identity, profile store, HTML/JSON inference
// Must never break: repo sources untouched, no downloaded
// code executes, signed URLs never rewritten, honest legs
// (stream not proven = NotProven, never Working).
// See PLAN-ADD-SITE-LEARNER-2026-12-21.md.
// ============================================================

/** Repo-url marker for a learned source row. The domain
 *  rides in the marker so provenance can name it. */
const val REPO_LEARNED_PREFIX = "learned://"

fun learnedRepoUrl(domain: String): String =
    REPO_LEARNED_PREFIX + domain.lowercase()

fun isLearnedRepoUrl(repoUrl: String?): Boolean =
    repoUrl?.startsWith(REPO_LEARNED_PREFIX) == true

/** Package-shaped identity, same road as Seanime:
 *  learned.kanzentv-com. Twin-safe beside any repo
 *  copy of the same site (different package/origin). */
fun learnedPkg(domain: String): String =
    "learned." + domain.lowercase()
        .replace("-", "--")
        .replace('.', '-')
        .filter { it.isLetterOrDigit() || it == '-' }

fun isLearnedPkg(pkg: String?): Boolean =
    pkg != null && pkg.startsWith("learned.") &&
        pkg.length > "learned.".length

/** Stable numeric id, own namespace (never collides
 *  with a same-named repo/Seanime source). */
fun learnedSourceId(domain: String): Long {
    val key = "learned/" + domain.lowercase()
    val md5 = MessageDigest.getInstance("MD5")
        .digest(key.toByteArray(Charsets.UTF_8))
    var id = 0L
    for (i in 0 until 8) {
        id = (id shl 8) or (md5[i].toLong() and 0xFF)
    }
    return id and Long.MAX_VALUE
}

/** One test-drive leg verdict. */
enum class LearnedLeg { PROVEN, NOT_PROVEN, FAILED }

/**
 * Declarative learned profile — data, not code.
 * The interpreter (LearnedSource) runs it on our
 * network road only. Legs are named evidence, never
 * percentages; [streamProven] gates any Working claim.
 */
data class LearnedProfile(
    val schemaVersion: Int = 1,
    val domain: String = "",
    val displayName: String = "",
    val baseUrl: String = "",
    val catalogUrl: String = "",
    // Search URL with {query} placeholder, "" = the
    // interpreter tries the common templates live.
    val searchTemplate: String = "",
    val archetype: String = "SSR_HTML",
    // Leg name -> PROVEN/NOT_PROVEN/FAILED + count note.
    val legs: Map<String, String> = emptyMap(),
    val verdict: String = "",
    val lastTestedAt: Long = 0L,
    val stageLines: List<String> = emptyList(),
    // Observe-only capture recipe (Patch 3): GET URL
    // shapes with {id}/{slug}/{ep} placeholders and
    // embed hosts only. Never signed URLs, cookies,
    // session values, or POST bodies.
    val apiTemplates: List<String> = emptyList(),
    val embedHosts: List<String> = emptyList(),
    val captureNote: String = ""
) {
    val streamProven: Boolean
        get() = legs["stream"] == LearnedLeg.PROVEN.name
    val catalogProven: Boolean
        get() = legs["catalog"] == LearnedLeg.PROVEN.name
    /** Honest short label everywhere (rows, verdict). */
    val statusLabel: String
        get() = learnedStatusLabel(legs)
    /** Plain provenance: Learned site · domain. */
    val provenance: String
        get() = "Learned site · $domain"
}


/** One honesty function for every surface.
 *  Plain Working only when catalog, details,
 *  episodes, servers and stream are PROVEN.
 *  Search missing is named, never hidden.
 *  Stream missing forbids Working everywhere. Pure. */
fun learnedStatusLabel(legs: Map<String, String>): String {
    fun proven(name: String) =
        legs[name] == LearnedLeg.PROVEN.name
    if (!proven("stream")) return "Stream not proven"
    val core = listOf(
        "catalog", "details", "episodes", "servers"
    ).all { proven(it) }
    if (!core) return "Stream proven · repair needed"
    return if (proven("search")) {
        "Working"
    } else {
        "Working · search not proven"
    }
}

/** Subtitle honesty words, separate from Working. */
fun learnedSubtitleLabel(legs: Map<String, String>): String =
    when (legs["subtitles"]) {
        LearnedLeg.PROVEN.name -> "Subtitles proven"
        "HARD_SUB" -> "Hard sub stated"
        else -> "Subtitles not proven"
    }

private val TITLE_BADGE_RX = listOf(
    Regex("""^\s*(rank|#)\s*\d+\s*[:.\-]?\s*""", RegexOption.IGNORE_CASE),
    Regex("""^\s*watch\s+(ep|episode)\s*\d+\s*[:.\-]?\s*""", RegexOption.IGNORE_CASE),
    Regex("""\s*[\[(]?\b(ep|episode)\s*\d+\b[\])]?\s*$""", RegexOption.IGNORE_CASE),
    Regex("""\s*[\[(]?\b(sub|dub|hard sub|soft sub)\b[\])]?\s*$""", RegexOption.IGNORE_CASE),
    Regex("""\s+\d+\.\d+\s*(★|/10)?\s*$"""),
    Regex("""\s+\d+\s*(★|/10)\s*$"""),
    Regex("""\s+\d+\s*eps?\s*$""", RegexOption.IGNORE_CASE)
)

/** Clean a catalog card title: strip rank, Watch
 *  EP, trailing EP/sub/dub/rating badges. A title
 *  that is only a badge ("Watch EP 1", "Rank 2",
 *  "EP 11") cleans to blank and is rejected by
 *  the catalog parser. Pure. */
fun cleanLearnedTitle(raw: String): String {
    var title = raw.replace(Regex("""\s+"""), " ").trim()
    var changed = true
    var guard = 0
    while (changed && guard++ < 6) {
        changed = false
        for (rx in TITLE_BADGE_RX) {
            val next = rx.replace(title, "").trim()
                .trim('-', '·', ':', '|')
            if (next != title) {
                title = next
                changed = true
            }
        }
    }
    if (title.lowercase() in NAV_WORDS) return ""
    if (title.all { it.isDigit() || it == '.' }) return ""
    return title
}

/** Canonical show identity from a detail or watch
 *  URL: /anime/<id>/<slug> and
 *  /watch/<id>/<slug>/<ep> are one show; distinct
 *  seasons keep distinct ids/slugs. Pure. */
fun learnedShowKey(url: String): String {
    val path = runCatching {
        java.net.URI(url).path.orEmpty().lowercase()
    }.getOrDefault("")
    val segs = path.split('/').filter { it.isNotBlank() }
    if (segs.size >= 3 &&
        segs[0] in setOf("anime", "watch", "series", "title", "show")
    ) {
        return segs[1] + "/" + segs[2]
    }
    if (segs.size >= 2 && segs[0] == "watch") {
        return segs[1]
    }
    return path.trimEnd('/')
}

/** Detail URL for a watch URL, when the shape
 *  states it: /watch/<id>/<slug>/<ep> ->
 *  /anime/<id>/<slug>. Pure. */
fun learnedDetailUrl(url: String): String {
    val uri = runCatching { java.net.URI(url) }
        .getOrNull() ?: return url
    val segs = uri.path.orEmpty()
        .split('/').filter { it.isNotBlank() }
    if (segs.size >= 4 && segs[0] == "watch") {
        return "https://" + uri.host +
            "/anime/" + segs[1] + "/" + segs[2]
    }
    return url
}

private val SECRET_QUERY_KEYS = setOf(
    "token", "sig", "signature", "auth", "key",
    "session", "pass", "password", "expires",
    "exp", "hash", "hmac", "nonce", "hdnea",
    "x-amz-signature", "cf_clearance"
)

/** True when a URL looks signed/single-use: it
 *  must never be stored, replayed as proof, or
 *  rewritten. Pure. */
fun learnedUrlLooksSigned(url: String): Boolean {
    val query = url.substringAfter('?', "")
        .substringBefore('#').lowercase()
    if (query.isBlank()) return false
    return query.split('&').any { part ->
        part.substringBefore('=') in SECRET_QUERY_KEYS ||
            part.substringBefore('=').startsWith("cf_")
    }
}

/** Redact secret query values and credential
 *  words for reports/logs. Presence only. Pure. */
fun redactLearnedReport(text: String): String {
    var out = text
    out = Regex(
        """(?i)\b(cookie|set-cookie|authorization|proxy-authorization|x-api-key)\s*[:=]\s*[^\s,;]+"""
    ).replace(out) { it.groupValues[1] + ": <hidden>" }
    out = Regex(
        """(?i)([?&](?:token|sig|signature|auth|key|session|pass|password|expires|exp|hash|hmac|nonce|hdnea|x-amz-signature|cf_[a-z_]*)=)[^&\s"'<>]+"""
    ).replace(out) { it.groupValues[1] + "<hidden>" }
    return out
}

/** Classify one observed WebView request shape.
 *  Observe-only capture learns shapes; it never
 *  proves a leg. POST is named unobservable,
 *  never invented. Pure. */
enum class LearnedCaptureKind {
    API_GET, MEDIA, SUBTITLE, EMBED, POST_UNOBSERVABLE, OTHER
}

fun classifyCapturedRequest(
    method: String,
    url: String
): LearnedCaptureKind {
    val lower = url.lowercase()
    val path = lower.substringBefore('?')
    if (!method.equals("GET", true)) {
        return if (
            "/api" in path || "server" in path ||
            "stream" in path || "source" in path ||
            "episode" in path || "watch" in path
        ) {
            LearnedCaptureKind.POST_UNOBSERVABLE
        } else {
            LearnedCaptureKind.OTHER
        }
    }
    return when {
        path.endsWith(".m3u8") || path.endsWith(".mp4") ->
            LearnedCaptureKind.MEDIA
        path.endsWith(".vtt") || path.endsWith(".srt") ||
            path.endsWith(".ass") ->
            LearnedCaptureKind.SUBTITLE
        "/api/" in path || path.endsWith(".json") ||
            "servers" in path || "sources" in path ||
            "stream" in path ->
            LearnedCaptureKind.API_GET
        "/embed" in path || "/e/" in path ->
            LearnedCaptureKind.EMBED
        else -> LearnedCaptureKind.OTHER
    }
}

/** Turn one observed GET API URL into a recipe
 *  template for another episode of the same
 *  show: numeric id, slug and episode segments
 *  become placeholders; secret query values are
 *  dropped, never stored. Null when signed or
 *  not a public https URL. Pure. */
fun capturedApiTemplate(
    url: String,
    showId: String,
    slug: String,
    episode: String
): String? {
    if (learnedUrlLooksSigned(url)) return null
    val uri = runCatching { java.net.URI(url) }
        .getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    if (uri.scheme != "https" ||
        UnlockHostMarker.isPrivateOrLoopbackHost(host)
    ) {
        return null
    }
    var path = uri.path.orEmpty()
    // Secret-shaped path segments (JWT/long hex/
    // long opaque) are never stored in a profile.
    for (seg in path.split('/')) {
        val opaque = seg.length >= 24 &&
            seg.all {
                it.isLetterOrDigit() || it in "-_."
            }
        val jwt = seg.count { it == '.' } == 2 &&
            seg.length >= 24
        if (opaque || jwt) return null
    }
    if (showId.isNotBlank()) {
        path = path.replace("/$showId/", "/{id}/")
            .replace("/$showId", "/{id}")
    }
    if (slug.isNotBlank()) {
        path = path.replace("/$slug/", "/{slug}/")
            .replace("/$slug", "/{slug}")
    }
    if (episode.isNotBlank()) {
        path = path.replace("/$episode/", "/{ep}/")
            .let {
                if (it.endsWith("/$episode")) {
                    it.removeSuffix(episode) + "{ep}"
                } else {
                    it
                }
            }
    }
    // Query: keep only non-secret keys with their
    // plain values (category/tier shapes); secret
    // keys were refused above.
    val query = uri.rawQuery.orEmpty()
    val kept = query.split('&').mapNotNull { part ->
        val key = part.substringBefore('=').lowercase()
        when (key) {
            "category", "tier", "type", "lang" ->
                part.takeIf {
                    it.substringAfter('=', "")
                        .all { c ->
                            c.isLetterOrDigit() ||
                                c in "-_"
                        }
                }
            "episode", "ep" -> "$key={ep}"
            else -> null
        }
    }
    val base = "https://$host$path"
    return if (kept.isEmpty()) {
        base
    } else {
        base + "?" + kept.joinToString("&")
    }
}

/** Fill a captured template for one episode.
 *  Pure. */
fun fillCapturedTemplate(
    template: String,
    showId: String,
    slug: String,
    episode: String
): String = template
    .replace("{id}", showId)
    .replace("{slug}", slug)
    .replace("{ep}", episode)

/** Normalise what the viewer pastes: bare domain,
 *  www, full URL. HTTPS only for public hosts;
 *  private/loopback refused before any network.
 *  Returns (domain, baseUrl) or null. Pure. */
fun normalizeSiteInput(raw: String): Pair<String, String>? {
    var text = raw.trim().trim('"', '\'', '<', '>')
    if (text.isBlank() || text.any { it.isWhitespace() }) {
        return null
    }
    if (!text.contains("://")) text = "https://$text"
    // Plain http to a public host upgrades to https;
    // a downgrade is never fetched.
    if (text.startsWith("http://", true)) {
        text = "https://" + text.substring(7)
    }
    if (!text.startsWith("https://", true)) return null
    val authority = text.substring(8)
        .substringBefore('/').substringBefore('?')
        .substringBefore('#')
    if ('@' in authority) return null
    val host = authority.substringBefore(':')
        .lowercase().trimEnd('.')
    if (host.isBlank() || !host.contains('.')) return null
    if (UnlockHostMarker.isPrivateOrLoopbackHost(host)) {
        return null
    }
    val domain = host.removePrefix("www.")
    return domain to "https://$host"
}

/** Display name from domain: kanzentv.com -> Kanzentv. */
fun learnedDisplayName(domain: String, pageTitle: String): String {
    val fromTitle = pageTitle.substringBefore('|')
        .substringBefore('·').substringBefore('-')
        .trim()
    if (fromTitle.length in 2..40 &&
        fromTitle.any { it.isLetter() }
    ) {
        return fromTitle
    }
    val stem = domain.substringBefore('.')
    return stem.replaceFirstChar { it.uppercase() }
}

// ---- Pure parsers (fixture-testable, no network) ----

data class LearnedItem(
    val title: String,
    val url: String,
    val poster: String? = null
)

private val NAV_WORDS = setOf(
    "home", "login", "sign in", "sign up", "register",
    "search", "browse", "popular", "latest", "genres",
    "genre", "schedule", "watch together", "settings",
    "profile", "library", "history", "download",
    "next", "previous", "prev", "more", "view all"
)

private fun absUrl(base: String, href: String): String? {
    val clean = href.trim()
    if (clean.isBlank() || clean.startsWith("#") ||
        clean.startsWith("javascript:", true) ||
        clean.startsWith("mailto:", true)
    ) {
        return null
    }
    return runCatching {
        java.net.URI(base).resolve(clean).toString()
    }.getOrNull()?.takeIf { it.startsWith("https://") }
}

/** Anime-detail link shape: /anime/<id>/<slug>,
 *  /watch/<id>/<slug>/<ep>, /series/, /title/,
 *  /show/, or a slug path with a numeric id segment.
 *  Pure. */
fun looksLikeAnimeLink(url: String): Boolean {
    val path = runCatching {
        java.net.URI(url).path.orEmpty().lowercase()
    }.getOrDefault("")
    if (path.isBlank() || path == "/") return false
    val segments = path.split('/').filter { it.isNotBlank() }
    if (segments.isEmpty()) return false
    val first = segments[0]
    if (first in setOf(
            "anime", "watch", "series", "title",
            "show", "detail", "details"
        ) && segments.size >= 2
    ) {
        return true
    }
    // /<slug>-<id> or /<id>/<slug> shapes.
    return segments.any { seg ->
        seg.all { it.isDigit() } && seg.length >= 3
    } && segments.size >= 2
}

/** Poster URL from an img in any stated variant:
 *  data-src, srcset (largest), picture source,
 *  lazy attributes. Placeholder/spinner/icon
 *  shapes rejected. Pure. */
fun learnedPosterUrl(
    img: org.jsoup.nodes.Element?,
    baseUrl: String
): String? {
    if (img == null) return null
    val candidates = mutableListOf<String>()
    for (attr in listOf(
        "data-src", "data-lazy-src", "data-original",
        "data-poster", "src"
    )) {
        img.attr(attr).takeIf { it.isNotBlank() }
            ?.let { candidates += it }
    }
    val srcset = img.attr("srcset")
        .ifBlank { img.attr("data-srcset") }
    if (srcset.isNotBlank()) {
        // Largest width descriptor wins.
        val best = srcset.split(',')
            .map { it.trim() }
            .maxByOrNull { part ->
                Regex("""(\d+)w\s*$""")
                    .find(part)?.groupValues?.get(1)
                    ?.toIntOrNull() ?: 0
            }
        best?.substringBefore(' ')?.let {
            candidates += it
        }
    }
    img.parent()?.selectFirst(
        "picture source[srcset]"
    )?.attr("srcset")?.substringBefore(',')
        ?.trim()?.substringBefore(' ')?.let {
            candidates += it
        }
    for (candidate in candidates) {
        val lower = candidate.lowercase()
        if ("placeholder" in lower || "spinner" in lower ||
            "loading" in lower || lower.endsWith(".svg") ||
            "data:image" in lower
        ) {
            continue
        }
        absUrl(baseUrl, candidate)?.let { return it }
    }
    return null
}

/** Catalog/search items from a server-rendered page:
 *  detail-shaped anchors, cleaned titles (badge-only
 *  cards rejected), dedupe by canonical show (watch
 *  link folds into its detail page), poster from the
 *  anchor or its single-link parent card. Pure. */
fun parseLearnedCatalog(
    html: String,
    baseUrl: String
): List<LearnedItem> {
    val doc = runCatching { Jsoup.parse(html, baseUrl) }
        .getOrNull() ?: return emptyList()
    val out = LinkedHashMap<String, LearnedItem>()
    for (anchor in doc.select("a[href]")) {
        val rawUrl = absUrl(baseUrl, anchor.attr("href"))
            ?: continue
        if (!looksLikeAnimeLink(rawUrl)) continue
        val url = learnedDetailUrl(rawUrl)
            .substringBefore('?')
        val cardImg = anchor.parent()?.let { parent ->
            val detailLinks = parent.select("a[href]")
                .count { link ->
                    val linkUrl = absUrl(
                        baseUrl, link.attr("href")
                    )
                    linkUrl != null &&
                        looksLikeAnimeLink(linkUrl)
                }
            if (detailLinks == 1) {
                parent.selectFirst("img")
            } else {
                null
            }
        }
        val img = anchor.selectFirst("img") ?: cardImg
        // Title priority: explicit title, heading in
        // card, image alt, then cleaned anchor text.
        val heading = anchor.selectFirst(
            "h1, h2, h3, h4, [class*=title], [class*=name]"
        )?.text().orEmpty()
        val title = listOf(
            anchor.attr("title"),
            heading,
            img?.attr("alt").orEmpty(),
            anchor.text()
        ).map { cleanLearnedTitle(it) }
            .firstOrNull { it.length >= 2 }
            ?: continue
        val poster = learnedPosterUrl(img, baseUrl)
        val key = learnedShowKey(url)
        val existing = out[key]
        if (existing == null ||
            (existing.poster == null && poster != null) ||
            (existing.title.length < title.length &&
                poster != null)
        ) {
            out[key] = LearnedItem(
                title = if (
                    existing != null &&
                    existing.poster != null &&
                    poster == null
                ) {
                    existing.title
                } else {
                    title
                },
                url = url,
                poster = poster ?: existing?.poster
            )
        }
    }
    if (out.isNotEmpty()) return out.values.toList()
    return parseEmbeddedJsonItems(html, baseUrl)
}

/** Embedded-JSON catalog (SPA shells: __NEXT_DATA__
 *  and friends). Objects carrying title/name + an
 *  id/slug become items; posters only when stated.
 *  Invents nothing the page does not state. Pure. */
fun parseEmbeddedJsonItems(
    html: String,
    baseUrl: String
): List<LearnedItem> {
    val out = LinkedHashMap<String, LearnedItem>()
    val scripts = runCatching {
        Jsoup.parse(html, baseUrl)
            .select("script[type*=json], script#__NEXT_DATA__")
    }.getOrNull() ?: return emptyList()
    for (script in scripts) {
        val root = runCatching {
            JsonParser.parseString(script.data())
        }.getOrNull() ?: continue
        collectJsonItems(root, baseUrl, out, 0)
        if (out.size >= 60) break
    }
    return out.values.toList()
}

private fun collectJsonItems(
    el: com.google.gson.JsonElement,
    baseUrl: String,
    out: MutableMap<String, LearnedItem>,
    depth: Int
) {
    if (depth > 8 || out.size >= 60) return
    when {
        el.isJsonArray -> el.asJsonArray.forEach {
            collectJsonItems(it, baseUrl, out, depth + 1)
        }
        el.isJsonObject -> {
            val obj = el.asJsonObject
            fun s(vararg keys: String): String =
                keys.firstNotNullOfOrNull { k ->
                    obj.get(k)?.takeIf {
                        it.isJsonPrimitive
                    }?.asString?.trim()
                        ?.takeIf { v -> v.isNotBlank() }
                }.orEmpty()
            val title = s("title", "name", "romaji")
            val slug = s("slug", "url", "href", "path")
            val id = s("id", "anilistId", "malId")
            if (title.length >= 2 &&
                (slug.isNotBlank() || id.isNotBlank())
            ) {
                val url = when {
                    slug.startsWith("https://") &&
                        !UnlockHostMarker
                            .isPrivateOrLoopbackHost(
                                runCatching {
                                    java.net.URI(slug)
                                        .host.orEmpty()
                                }.getOrDefault("")
                            ) -> slug
                    slug.startsWith("/") ->
                        absUrl(baseUrl, slug)
                    slug.isNotBlank() && id.isNotBlank() ->
                        absUrl(baseUrl, "/anime/$id/$slug")
                    id.isNotBlank() ->
                        absUrl(baseUrl, "/anime/$id")
                    else -> null
                }
                if (url != null) {
                    val poster = s(
                        "cover", "poster", "image",
                        "thumbnail", "coverImage"
                    ).takeIf { it.startsWith("http") }
                    out.putIfAbsent(
                        learnedShowKey(url),
                        LearnedItem(
                            cleanLearnedTitle(title)
                                .ifBlank { title },
                            learnedDetailUrl(url), poster
                        )
                    )
                }
            }
            obj.entrySet().forEach { (_, v) ->
                collectJsonItems(v, baseUrl, out, depth + 1)
            }
        }
    }
}

data class LearnedEpisode(
    val number: Float,
    val name: String,
    val url: String
)

private val EPISODE_PATTERNS = listOf(
    Regex("""/watch/[^/]+/[^/]+/(\d+(?:\.\d+)?)"""),
    Regex("""episode[-_/ ]?(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE),
    Regex("""\bep[-_/ ]?(\d+(?:\.\d+)?)\b""", RegexOption.IGNORE_CASE),
    Regex("""/(\d+(?:\.\d+)?)(?:\?.*)?$""")
)

/** Episode links from a details/watch page. Pure. */
fun parseLearnedEpisodes(
    html: String,
    baseUrl: String
): List<LearnedEpisode> {
    val doc = runCatching { Jsoup.parse(html, baseUrl) }
        .getOrNull() ?: return emptyList()
    val byNumber = LinkedHashMap<Float, LearnedEpisode>()
    for (anchor in doc.select("a[href]")) {
        val url = absUrl(baseUrl, anchor.attr("href"))
            ?: continue
        val path = runCatching {
            java.net.URI(url).path.orEmpty()
        }.getOrDefault("")
        val number = EPISODE_PATTERNS.firstNotNullOfOrNull { rx ->
            rx.find(path)?.groupValues?.getOrNull(1)
                ?.toFloatOrNull()
        } ?: continue
        if (number <= 0f || number > 5000f) continue
        // Only episode-shaped paths, never a bare
        // numeric catalog id mistaken for an episode.
        if (!path.contains("watch", true) &&
            !path.contains("episode", true) &&
            !path.contains("ep-", true) &&
            !path.contains("/ep/", true)
        ) {
            continue
        }
        val name = anchor.text().trim()
            .ifBlank { "Episode ${number.toInt()}" }
        byNumber.putIfAbsent(
            number,
            LearnedEpisode(number, name, url)
        )
    }
    return byNumber.values.sortedBy { it.number }
}

data class LearnedStreamCandidate(
    val url: String,
    val kind: String, // hls | mp4 | embed
    val serverName: String = "",
    val subtitles: List<Pair<String, String>> = emptyList()
)

private val MEDIA_URL_RX = Regex(
    """https?://[^\s"'<>\\]+?\.(?:m3u8|mp4)(?:\?[^\s"'<>\\]*)?""",
    RegexOption.IGNORE_CASE
)
private val SUBTITLE_RX = Regex(
    """https?://[^\s"'<>\\]+?\.(?:vtt|srt|ass)(?:\?[^\s"'<>\\]*)?""",
    RegexOption.IGNORE_CASE
)

/** Stream candidates stated in a page: direct
 *  HLS/MP4 URLs, video/source tags, embed iframes,
 *  subtitle tracks. Signed URLs are carried exactly,
 *  never rewritten. Pure. */
fun parseLearnedStreams(
    html: String,
    baseUrl: String
): List<LearnedStreamCandidate> {
    val out = LinkedHashMap<String, LearnedStreamCandidate>()
    val unescaped = html.replace("\\/", "/")
    val subtitles = SUBTITLE_RX.findAll(unescaped)
        .map { it.value }
        .distinct()
        .map { url ->
            val lang = when {
                url.contains("english", true) ||
                    url.contains("/en", true) ||
                    url.contains("_en", true) -> "English"
                url.contains("hindi", true) ||
                    url.contains("/hi/", true) ||
                    url.contains("_hi.", true) -> "Hindi"
                else -> "Unknown"
            }
            url to lang
        }.distinctBy { it.second }.toList()
    for (match in MEDIA_URL_RX.findAll(unescaped)) {
        val url = match.value
            .replace("\\/", "/")
        val kind = if (url.contains(".m3u8", true)) {
            "hls"
        } else {
            "mp4"
        }
        out.putIfAbsent(
            url,
            LearnedStreamCandidate(
                url, kind, "", subtitles
            )
        )
    }
    val doc = runCatching { Jsoup.parse(html, baseUrl) }
        .getOrNull()
    if (doc != null) {
        for (frame in doc.select(
            "iframe[src], iframe[data-src]"
        )) {
            val src = frame.attr("src")
                .ifBlank { frame.attr("data-src") }
            val url = absUrl(baseUrl, src) ?: continue
            val host = runCatching {
                java.net.URI(url).host.orEmpty()
            }.getOrDefault("")
            if (listOf(
                    "recaptcha", "disqus",
                    "doubleclick", "googlesyndication",
                    "google-analytics", "facebook.com"
                ).any { it in host.lowercase() }
            ) {
                continue
            }
            out.putIfAbsent(
                url,
                LearnedStreamCandidate(
                    url, "embed", host, subtitles
                )
            )
        }
        for (track in doc.select("track[src]")) {
            val url = absUrl(baseUrl, track.attr("src"))
                ?: continue
            val lang = track.attr("label")
                .ifBlank { track.attr("srclang") }
                .ifBlank { "Unknown" }
            // Attach to every candidate found so far.
            for ((key, cand) in out) {
                if (cand.subtitles.none { it.first == url }) {
                    out[key] = cand.copy(
                        subtitles = cand.subtitles +
                            (url to lang)
                    )
                }
            }
        }
    }
    return out.values.toList()
}

/** Page classification for the learner + Unlock
 *  honesty: challenge only on evidence, 429 handled
 *  by status before this is ever called. Pure. */
enum class LearnedPageKind {
    SSR, SPA_SHELL, CHALLENGE, LOGIN, EMPTY
}

fun classifyLearnedPage(
    html: String,
    status: Int
): LearnedPageKind {
    val lower = html.lowercase()
    val challenge = listOf(
        "just a moment", "cf-chl", "challenge-platform",
        "verify you are human", "are you a robot",
        "checking your browser"
    ).any { it in lower }
    if (challenge && html.length < 60_000) {
        return LearnedPageKind.CHALLENGE
    }
    if (status == 401 ||
        (lower.contains("sign in") &&
            lower.contains("password") &&
            html.length < 30_000)
    ) {
        return LearnedPageKind.LOGIN
    }
    val anchors = lower.split("<a ").size - 1
    val scripts = lower.split("<script").size - 1
    return when {
        html.length < 500 -> LearnedPageKind.EMPTY
        anchors < 8 && scripts >= 3 ->
            LearnedPageKind.SPA_SHELL
        else -> LearnedPageKind.SSR
    }
}

/** Common search templates, tried in order live;
 *  the first that returns resolvable items is
 *  learned into the profile. Pure list. */
fun learnedSearchTemplates(baseUrl: String): List<String> =
    listOf(
        "$baseUrl/search?q={query}",
        "$baseUrl/search?keyword={query}",
        "$baseUrl/search?query={query}",
        "$baseUrl/?s={query}",
        "$baseUrl/browse?search={query}",
        "$baseUrl/search/{query}"
    )

fun learnedSearchUrl(template: String, query: String): String =
    template.replace(
        "{query}",
        URLEncoder.encode(query, "UTF-8")
            .replace("+", "%20")
    )

/** Profile store: app-private files, atomic write,
 *  one folder per domain. Never library/history. */
object LearnedStore {
    private fun root(context: Context): File =
        File(context.filesDir, "learned")

    private fun dirFor(
        context: Context,
        domain: String
    ): File = File(
        root(context),
        domain.lowercase()
            .replace("-", "--")
            .replace('.', '-')
            .filter { it.isLetterOrDigit() || it == '-' }
    )

    fun save(context: Context, profile: LearnedProfile) {
        val dir = dirFor(context, profile.domain)
        dir.mkdirs()
        val file = File(dir, "profile.json")
        val bak = File(dir, "profile.json.bak")
        val tmp = File(dir, "profile.json.tmp")
        // Keep last valid commit as .bak before the
        // atomic replace; a torn write never loses
        // the learned site (loophole guard).
        if (file.exists()) {
            runCatching { file.copyTo(bak, overwrite = true) }
        }
        tmp.writeText(Gson().toJson(profile), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(
                Gson().toJson(profile), Charsets.UTF_8
            )
            tmp.delete()
        }
    }

    fun load(
        context: Context,
        domain: String
    ): LearnedProfile? {
        val file = File(dirFor(context, domain), "profile.json")
        if (!file.exists()) return null
        // Load-or-repair: corrupt main falls back to
        // .bak; a newer schema still loads its known
        // fields (Gson ignores unknown), never vanish.
        for (candidate in listOf(
            file,
            File(file.parentFile, "profile.json.bak")
        )) {
            if (!candidate.exists()) continue
            val parsed = runCatching {
                Gson().fromJson(
                    candidate.readText(Charsets.UTF_8),
                    LearnedProfile::class.java
                )
            }.getOrNull()
            if (parsed != null &&
                parsed.domain.isNotBlank()
            ) {
                // Gson bypasses Kotlin defaults:
                // fields added in newer schema can
                // arrive null. Repair, never crash.
                @Suppress("UNNECESSARY_SAFE_CALL")
                return parsed.copy(
                    displayName = parsed.displayName
                        ?: "",
                    baseUrl = parsed.baseUrl ?: "",
                    catalogUrl = parsed.catalogUrl
                        ?: "",
                    searchTemplate =
                        parsed.searchTemplate ?: "",
                    archetype = parsed.archetype
                        ?: "SSR_HTML",
                    legs = parsed.legs ?: emptyMap(),
                    verdict = parsed.verdict ?: "",
                    stageLines = parsed.stageLines
                        ?: emptyList(),
                    apiTemplates = parsed.apiTemplates
                        ?: emptyList(),
                    embedHosts = parsed.embedHosts
                        ?: emptyList(),
                    captureNote = parsed.captureNote
                        ?: ""
                )
            }
        }
        return null
    }

    /** Every saved learned profile on disk, for
     *  the Add site page on entry — no retype,
     *  even if a row was lost. Sorted by name. */
    fun loadAllProfiles(
        context: Context
    ): List<LearnedProfile> {
        val dirs = root(context).listFiles()
            ?.filter { it.isDirectory }
            .orEmpty()
        return dirs.mapNotNull { dir ->
            runCatching {
                    // Folder slug is lossy for dotted
                    // subdomains; read the file direct.
                    Gson().fromJson(
                        File(dir, "profile.json")
                            .readText(Charsets.UTF_8),
                        LearnedProfile::class.java
                    )
                }.getOrNull()?.let { parsed ->
                    if (parsed.domain.isBlank()) {
                        null
                    } else {
                        load(context, parsed.domain)
                            ?: parsed
                    }
                }
        }.filter { it.domain.isNotBlank() }
            .distinctBy { it.domain.lowercase() }
            .sortedBy { it.displayName.lowercase() }
    }

    fun loadAll(
        context: Context,
        rows: List<InstalledSource>
    ): List<LearnedProfile> = rows
        .filter { isLearnedPkg(it.pkg) }
        .mapNotNull { row ->
            val domain = row.repoUrl
                .removePrefix(REPO_LEARNED_PREFIX)
            load(context, domain).also { profile ->
                if (profile == null) {
                    LoadedExtensions.recordLoadError(
                        row.pkg,
                        "Learned site profile is missing " +
                            "— add the site again"
                    )
                }
            }
        }

    fun uninstall(context: Context, pkg: String) {
        if (!isLearnedPkg(pkg)) return
        val slug = pkg.removePrefix("learned.")
        File(root(context), slug).deleteRecursively()
    }
}
