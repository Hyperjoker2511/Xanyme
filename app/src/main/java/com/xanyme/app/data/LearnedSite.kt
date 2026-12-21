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
    val stageLines: List<String> = emptyList()
) {
    val streamProven: Boolean
        get() = legs["stream"] == LearnedLeg.PROVEN.name
    val catalogProven: Boolean
        get() = legs["catalog"] == LearnedLeg.PROVEN.name
    /** Plain provenance: Learned site · domain. */
    val provenance: String
        get() = "Learned site · $domain"
}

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

/** Catalog/search items from a server-rendered page:
 *  detail-shaped anchors, title from text/alt/title,
 *  poster from the anchor or its parent card. Pure. */
fun parseLearnedCatalog(
    html: String,
    baseUrl: String
): List<LearnedItem> {
    val doc = runCatching { Jsoup.parse(html, baseUrl) }
        .getOrNull() ?: return emptyList()
    val out = LinkedHashMap<String, LearnedItem>()
    for (anchor in doc.select("a[href]")) {
        val url = absUrl(baseUrl, anchor.attr("href"))
            ?: continue
        if (!looksLikeAnimeLink(url)) continue
        // Card ancestor poster only when the card
        // holds exactly one detail link, else every
        // item would borrow the first poster.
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
        val title = listOf(
            anchor.attr("title"),
            img?.attr("alt").orEmpty(),
            anchor.text()
        ).map { it.trim() }
            .firstOrNull {
                it.length >= 2 &&
                    it.lowercase() !in NAV_WORDS
            } ?: continue
        val poster = img?.let {
            absUrl(
                baseUrl,
                it.attr("data-src").ifBlank {
                    it.attr("src")
                }
            )
        }
        // Watch-episode links name the show page too:
        // keep the detail URL when both appear.
        val key = url.substringBefore('?')
        val existing = out[key]
        if (existing == null ||
            (existing.poster == null && poster != null)
        ) {
            out[key] = LearnedItem(title, key, poster)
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
                    slug.startsWith("http") -> slug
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
                        url, LearnedItem(title, url, poster)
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
                else -> "Subtitles"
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
                .ifBlank { "Subtitles" }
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
        domain.lowercase().replace('.', '-')
            .filter { it.isLetterOrDigit() || it == '-' }
    )

    fun save(context: Context, profile: LearnedProfile) {
        val dir = dirFor(context, profile.domain)
        dir.mkdirs()
        val file = File(dir, "profile.json")
        val tmp = File(dir, "profile.json.tmp")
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
        return runCatching {
            Gson().fromJson(
                file.readText(Charsets.UTF_8),
                LearnedProfile::class.java
            )
        }.getOrNull()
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
